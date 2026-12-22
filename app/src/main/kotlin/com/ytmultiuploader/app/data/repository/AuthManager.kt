package com.ytmultiuploader.app.data.repository

import android.accounts.Account
import android.app.Activity
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import com.google.android.gms.auth.GoogleAuthUtil
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.AuthorizationResult
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.common.api.ApiException
import com.google.android.gms.common.api.CommonStatusCodes
import com.google.android.gms.common.api.Scope
import com.ytmultiuploader.app.BuildConfig
import com.ytmultiuploader.app.data.local.prefs.AppPreferences
import com.ytmultiuploader.app.data.remote.api.OAuthTokenApi
import com.ytmultiuploader.app.data.remote.dto.TokenExchangeRequestDto
import com.ytmultiuploader.app.data.remote.dto.TokenRefreshRequestDto
import com.ytmultiuploader.app.domain.model.AuthMode
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import javax.inject.Inject
import javax.inject.Singleton

data class GrantedTokenBundle(
    val accessToken: String,
    val refreshToken: String?,
    val expiryEpochMs: Long,
    val authMode: AuthMode,
    val grantedScopes: List<String>
)

sealed interface AuthRequestOutcome {
    data class Ready(val bundle: GrantedTokenBundle, val accountEmailHint: String?) : AuthRequestOutcome
    data class ResolutionRequired(val pendingIntent: PendingIntent) : AuthRequestOutcome
    data class Failed(val message: String) : AuthRequestOutcome
}

sealed interface BrowserAuthEvent {
    data object Idle : BrowserAuthEvent
    data object Processing : BrowserAuthEvent
    data class Success(val bundle: GrantedTokenBundle, val email: String) : BrowserAuthEvent
    data class Error(val message: String) : BrowserAuthEvent
}

/**
 * Pure PKCE (RFC 7636) and JWT email helper — zero Android framework deps so it unit-tests cleanly.
 */
object PkceHelper {
    private val secureRandom = SecureRandom()

    fun generateCodeVerifier(): String {
        val bytes = ByteArray(64)
        secureRandom.nextBytes(bytes)
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)
    }

    fun generateState(): String {
        val bytes = ByteArray(24)
        secureRandom.nextBytes(bytes)
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)
    }

    fun computeCodeChallengeS256(verifier: String): String {
        val hash = MessageDigest.getInstance("SHA-256").digest(verifier.toByteArray(Charsets.US_ASCII))
        return Base64.getUrlEncoder().withoutPadding().encodeToString(hash)
    }

    fun extractEmailFromIdToken(idToken: String?, json: Json = Json { ignoreUnknownKeys = true }): String? {
        if (idToken.isNullOrBlank()) return null
        val parts = idToken.split('.')
        if (parts.size < 2) return null
        return runCatching {
            val payloadBytes = Base64.getUrlDecoder().decode(parts[1])
            val obj = json.parseToJsonElement(String(payloadBytes, Charsets.UTF_8)).jsonObject
            obj["email"]?.jsonPrimitive?.contentOrNull?.takeIf { it.contains('@') }
        }.getOrNull()
    }
}

/**
 * Multi-channel YouTube OAuth manager with ZERO hardcoded client secrets.
 *
 * Primary (VidIQ-style): Chrome Custom Tab + OAuth 2.0 Authorization Code + PKCE (`S256`)
 *   - Uses the app's Android OAuth Client ID (`ANDROID_OAUTH_CLIENT_ID`).
 *   - Opens Google's real web account + Brand Account / YouTube Channel picker.
 *   - Returns both `access_token` and persistent `refresh_token` directly on device (no backend!).
 *   - Automatically extracts the signed-in email from `id_token`.
 *
 * Fallbacks kept intact:
 *   - `GIS_DIRECT`: Play Services `AuthorizationClient`.
 *   - `OFFLINE_PROXY`: Optional user-configured HTTPS token exchange proxy.
 */
@Singleton
class AuthManager @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val preferences: AppPreferences,
    private val oauthTokenApi: OAuthTokenApi,
    private val json: Json
) {
    private val authorizationClient = Identity.getAuthorizationClient(context)

    private val _browserAuthEvent = MutableStateFlow<BrowserAuthEvent>(BrowserAuthEvent.Idle)
    val browserAuthEvent: StateFlow<BrowserAuthEvent> = _browserAuthEvent.asStateFlow()

    val isBrowserPkceConfigured: Boolean
        get() = BuildConfig.DEFAULT_ANDROID_CLIENT_ID.endsWith(".apps.googleusercontent.com")

    val oauthRedirectUri: String
        get() = "${BuildConfig.OAUTH_REDIRECT_SCHEME}:/oauth2redirect"

    fun consumeBrowserAuthEvent() {
        _browserAuthEvent.value = BrowserAuthEvent.Idle
    }

    fun isOAuthRedirect(uri: Uri?): Boolean =
        uri != null &&
            uri.scheme.equals(BuildConfig.OAUTH_REDIRECT_SCHEME, ignoreCase = true) &&
            uri.path == "/oauth2redirect"

    /**
     * VidIQ-style direct Google Account & Brand Account channel connect via Chrome Custom Tab + PKCE.
     */
    suspend fun startBrowserPkceAuthorization(
        activity: Activity,
        loginHintEmail: String? = null
    ): String? {
        if (!isBrowserPkceConfigured) {
            return "Android OAuth Client ID is not configured in this build yet. " +
                "Add ANDROID_OAUTH_CLIENT_ID in local.properties / GitHub Secrets and enable 'Custom URI scheme' in Google Cloud Console."
        }
        return try {
            val verifier = PkceHelper.generateCodeVerifier()
            val challenge = PkceHelper.computeCodeChallengeS256(verifier)
            val state = PkceHelper.generateState()
            val emailHint = loginHintEmail?.trim()?.takeIf { it.contains('@') }.orEmpty()

            // Persist PKCE session in DataStore so Activity recreation while Chrome is open never breaks callback.
            preferences.savePendingPkceSession(state = state, verifier = verifier, emailHint = emailHint)

            val uriBuilder = Uri.parse(GOOGLE_AUTH_ENDPOINT).buildUpon()
                .appendQueryParameter("client_id", BuildConfig.DEFAULT_ANDROID_CLIENT_ID)
                .appendQueryParameter("redirect_uri", oauthRedirectUri)
                .appendQueryParameter("response_type", "code")
                .appendQueryParameter("scope", BROWSER_SCOPE_STRING)
                .appendQueryParameter("code_challenge", challenge)
                .appendQueryParameter("code_challenge_method", "S256")
                .appendQueryParameter("state", state)
                .appendQueryParameter("access_type", "offline")
                .appendQueryParameter("prompt", "select_account consent")
                .appendQueryParameter("include_granted_scopes", "true")

            if (emailHint.isNotEmpty()) {
                uriBuilder.appendQueryParameter("login_hint", emailHint)
            }

            val authIntent = Intent(Intent.ACTION_VIEW, uriBuilder.build()).apply {
                // Opens cleanly as a Chrome Custom Tab (with automatic fallback to system browser).
                putExtras(Bundle().apply {
                    putBinder("android.support.customtabs.extra.SESSION", null)
                    putInt("android.support.customtabs.extra.TOOLBAR_COLOR", 0xFF09090B.toInt())
                    putInt("android.support.customtabs.extra.TITLE_VISIBILITY", 1)
                })
            }
            activity.startActivity(authIntent)
            null
        } catch (e: Exception) {
            preferences.clearPendingPkceSession()
            e.message ?: "Could not open browser for Google sign-in."
        }
    }

    /**
     * Handles the OAuth redirect URI returning from Chrome Custom Tab and exchanges `code` + PKCE verifier
     * directly at `https://oauth2.googleapis.com/token` (zero client secret!).
     */
    suspend fun handleBrowserRedirect(uri: Uri): BrowserAuthEvent {
        _browserAuthEvent.value = BrowserAuthEvent.Processing
        val settings = preferences.current()
        val expectedState = settings.pendingPkceState
        val verifier = settings.pendingPkceVerifier
        val fallbackEmail = settings.pendingPkceEmailHint
        preferences.clearPendingPkceSession()

        val error = uri.getQueryParameter("error")
        if (!error.isNullOrBlank()) {
            val desc = uri.getQueryParameter("error_description").orEmpty()
            val event = BrowserAuthEvent.Error(
                if (error == "access_denied") {
                    "Google access denied or cancelled. If Testing mode is on, make sure this Gmail is added under OAuth Test Users."
                } else {
                    "Google OAuth error ($error): $desc".trim()
                }
            )
            _browserAuthEvent.value = event
            return event
        }

        val returnedState = uri.getQueryParameter("state")
        if (expectedState.isBlank() || returnedState != expectedState) {
            val event = BrowserAuthEvent.Error("OAuth security state mismatch. Please try connecting again.")
            _browserAuthEvent.value = event
            return event
        }

        val code = uri.getQueryParameter("code")
        if (code.isNullOrBlank() || verifier.isBlank()) {
            val event = BrowserAuthEvent.Error("Google did not return an authorization code.")
            _browserAuthEvent.value = event
            return event
        }

        return try {
            val response = oauthTokenApi.exchangePkceAuthCode(
                clientId = BuildConfig.DEFAULT_ANDROID_CLIENT_ID,
                code = code,
                codeVerifier = verifier,
                redirectUri = oauthRedirectUri
            )
            val body = response.body()
            if (!response.isSuccessful || body == null) {
                val errBody = response.errorBody()?.string().orEmpty().take(240)
                val event = BrowserAuthEvent.Error(
                    "Token exchange failed (${response.code()}): $errBody. " +
                        "Verify 'Enable custom URI scheme' is checked on your Android OAuth Client ID."
                )
                _browserAuthEvent.value = event
                return event
            }

            val email = PkceHelper.extractEmailFromIdToken(body.idToken, json) ?: fallbackEmail
            val scopes = body.scope?.split(' ')?.filter { it.isNotBlank() }.orEmpty()
                .ifEmpty { REQUIRED_SCOPE_STRINGS }

            val bundle = GrantedTokenBundle(
                accessToken = body.accessToken,
                refreshToken = body.refreshToken,
                expiryEpochMs = System.currentTimeMillis() + (body.expiresInSeconds * 1000L),
                authMode = AuthMode.BROWSER_PKCE,
                grantedScopes = scopes
            )
            val event = BrowserAuthEvent.Success(bundle = bundle, email = email)
            _browserAuthEvent.value = event
            event
        } catch (e: Exception) {
            val event = BrowserAuthEvent.Error("Network error during token exchange: ${e.message}")
            _browserAuthEvent.value = event
            event
        }
    }

    suspend fun startChannelAuthorization(
        activity: Activity? = null,
        accountEmailHint: String? = null
    ): AuthRequestOutcome {
        return try {
            val client = activity?.let { Identity.getAuthorizationClient(it) } ?: authorizationClient
            val settings = preferences.current()
            val useProxy = settings.webClientId.isNotBlank() &&
                settings.tokenExchangeEndpoint.startsWith("https://")

            val builder = AuthorizationRequest.builder()
                .setRequestedScopes(REQUIRED_SCOPES)
                .apply {
                    if (!accountEmailHint.isNullOrBlank() && accountEmailHint.contains('@')) {
                        setAccount(Account(accountEmailHint, GOOGLE_ACCOUNT_TYPE))
                    }
                    if (useProxy) {
                        requestOfflineAccess(settings.webClientId)
                    }
                }

            val result = client.authorize(builder.build()).await()
            if (result.hasResolution()) {
                val pendingIntent = result.pendingIntent
                    ?: return AuthRequestOutcome.Failed("Google authorization required resolution but returned no PendingIntent.")
                AuthRequestOutcome.ResolutionRequired(pendingIntent)
            } else {
                processAuthorizationResult(result, accountEmailHint, useProxy)
            }
        } catch (e: Exception) {
            AuthRequestOutcome.Failed(formatAuthError(e))
        }
    }

    suspend fun handleActivityResult(
        activity: Activity? = null,
        data: Intent?,
        accountEmailHint: String? = null,
        resultCode: Int = Activity.RESULT_OK
    ): AuthRequestOutcome {
        if (data == null) {
            return if (resultCode != Activity.RESULT_OK) {
                AuthRequestOutcome.Failed(
                    "Authorization cancelled or blocked by Google (no result data). " +
                        "Check Google Cloud Console: package=${context.packageName}, SHA-1=${getInstalledCertSha1()}, " +
                        "YouTube Data API v3 enabled, and add your email under OAuth Test Users."
                )
            } else {
                AuthRequestOutcome.Failed("Authorization returned empty data.")
            }
        }
        return try {
            val client = activity?.let { Identity.getAuthorizationClient(it) } ?: authorizationClient
            val settings = preferences.current()
            val useProxy = settings.webClientId.isNotBlank() &&
                settings.tokenExchangeEndpoint.startsWith("https://")
            val result = client.getAuthorizationResultFromIntent(data)
            if (resultCode != Activity.RESULT_OK && result.accessToken.isNullOrBlank() && result.serverAuthCode.isNullOrBlank()) {
                return AuthRequestOutcome.Failed(
                    "Google rejected authorization (resultCode=$resultCode). " +
                        "Verify SHA-1 (${getInstalledCertSha1()}) & Test Users in Google Cloud Console."
                )
            }
            processAuthorizationResult(result, accountEmailHint, useProxy)
        } catch (e: Exception) {
            AuthRequestOutcome.Failed(formatAuthError(e))
        }
    }

    @Suppress("DEPRECATION")
    fun getInstalledCertSha1(): String = runCatching {
        val pm = context.packageManager
        val info = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            pm.getPackageInfo(context.packageName, PackageManager.GET_SIGNING_CERTIFICATES)
        } else {
            pm.getPackageInfo(context.packageName, PackageManager.GET_SIGNATURES)
        }
        val sig = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val si = info.signingInfo ?: return@runCatching "unknown"
            if (si.hasMultipleSigners()) si.apkContentsSigners.firstOrNull()
            else si.signingCertificateHistory.firstOrNull()
        } else {
            info.signatures?.firstOrNull()
        } ?: return@runCatching "unknown"
        MessageDigest.getInstance("SHA-1").digest(sig.toByteArray())
            .joinToString(":") { "%02X".format(it) }
    }.getOrDefault("unknown")

    private fun formatAuthError(e: Exception): String {
        if (e is ApiException) {
            val code = e.statusCode
            val hint = when (code) {
                CommonStatusCodes.DEVELOPER_ERROR ->
                    "SHA-1 or package name mismatch! Register package '${context.packageName}' with SHA-1 '${getInstalledCertSha1()}' in Google Cloud Android OAuth Client ID."
                CommonStatusCodes.NETWORK_ERROR ->
                    "Network error while contacting Google Play Services."
                16 ->
                    "Google API access blocked or unconfigured (code 16). Check OAuth Consent Screen, Test Users, and YouTube Data API v3."
                12500 ->
                    "Sign-in failed (code 12500). Verify Google Cloud OAuth Consent Screen & support email."
                12501 ->
                    "Authorization was cancelled by the user (code 12501)."
                28444 ->
                    "App is not registered on Google Cloud API Console (code 28444). Create an Android OAuth Client ID with SHA-1 '${getInstalledCertSha1()}'."
                else -> e.message ?: "Google API error."
            }
            return "Auth error (code $code): $hint"
        }
        return e.message ?: "Failed to authorize YouTube access. Check OAuth Client ID and SHA-1 in Google Cloud Console."
    }

    /**
     * Silent refresh used during background chunked uploads or post-upload edits.
     */
    suspend fun refreshTokenSilently(
        googleAccountEmail: String,
        authMode: AuthMode,
        previousAccessToken: String?,
        refreshToken: String?
    ): AuthRequestOutcome {
        // 1. VidIQ-style direct PKCE refresh token (zero backend, zero client secret!)
        if (authMode == AuthMode.BROWSER_PKCE && !refreshToken.isNullOrBlank() && isBrowserPkceConfigured) {
            return try {
                val response = oauthTokenApi.refreshPkceToken(
                    clientId = BuildConfig.DEFAULT_ANDROID_CLIENT_ID,
                    refreshToken = refreshToken
                )
                val body = response.body()
                if (response.isSuccessful && body != null) {
                    AuthRequestOutcome.Ready(
                        bundle = GrantedTokenBundle(
                            accessToken = body.accessToken,
                            refreshToken = body.refreshToken ?: refreshToken,
                            expiryEpochMs = System.currentTimeMillis() + (body.expiresInSeconds * 1000L),
                            authMode = AuthMode.BROWSER_PKCE,
                            grantedScopes = REQUIRED_SCOPE_STRINGS
                        ),
                        accountEmailHint = googleAccountEmail
                    )
                } else {
                    AuthRequestOutcome.Failed("Refresh token expired or revoked (${response.code()}). Reconnect channel.")
                }
            } catch (e: Exception) {
                AuthRequestOutcome.Failed("Silent PKCE refresh failed: ${e.message}")
            }
        }

        // 2. Optional user-configured HTTPS token-exchange proxy.
        val settings = preferences.current()
        if (authMode == AuthMode.OFFLINE_PROXY &&
            !refreshToken.isNullOrBlank() &&
            settings.tokenExchangeEndpoint.startsWith("https://")
        ) {
            return try {
                val url = "${settings.tokenExchangeEndpoint.trimEnd('/')}/refresh"
                val response = oauthTokenApi.refreshTokenViaProxy(
                    fullUrl = url,
                    body = TokenRefreshRequestDto(refreshToken = refreshToken)
                )
                val body = response.body()
                if (response.isSuccessful && body != null) {
                    AuthRequestOutcome.Ready(
                        bundle = GrantedTokenBundle(
                            accessToken = body.accessToken,
                            refreshToken = body.refreshToken ?: refreshToken,
                            expiryEpochMs = System.currentTimeMillis() + (body.expiresInSeconds * 1000L),
                            authMode = AuthMode.OFFLINE_PROXY,
                            grantedScopes = REQUIRED_SCOPE_STRINGS
                        ),
                        accountEmailHint = googleAccountEmail
                    )
                } else {
                    AuthRequestOutcome.Failed("Refresh token rejected (${response.code()}). Re-authenticate channel.")
                }
            } catch (e: Exception) {
                AuthRequestOutcome.Failed("Silent refresh failed: ${e.message}")
            }
        }

        // 3. Fallback GIS_DIRECT mode.
        return try {
            if (!previousAccessToken.isNullOrBlank()) {
                runCatching {
                    withContext(Dispatchers.IO) {
                        GoogleAuthUtil.clearToken(context, previousAccessToken)
                    }
                }
            }
            val request = AuthorizationRequest.builder()
                .setRequestedScopes(REQUIRED_SCOPES)
                .apply {
                    if (googleAccountEmail.contains('@')) {
                        setAccount(Account(googleAccountEmail, GOOGLE_ACCOUNT_TYPE))
                    }
                }
                .build()
            val result = authorizationClient.authorize(request).await()
            if (result.hasResolution()) {
                val pi = result.pendingIntent
                if (pi != null) AuthRequestOutcome.ResolutionRequired(pi)
                else AuthRequestOutcome.Failed("Re-authentication required.")
            } else {
                processAuthorizationResult(result, googleAccountEmail, useProxy = false)
            }
        } catch (e: Exception) {
            AuthRequestOutcome.Failed("Silent token refresh failed: ${e.message}")
        }
    }

    suspend fun revokeAndClear(accessToken: String?, refreshToken: String?) {
        val tokenToRevoke = refreshToken?.takeIf { it.isNotBlank() } ?: accessToken?.takeIf { it.isNotBlank() }
        if (!tokenToRevoke.isNullOrBlank()) {
            runCatching { oauthTokenApi.revokeToken(tokenToRevoke) }
        }
        if (!accessToken.isNullOrBlank()) {
            runCatching {
                withContext(Dispatchers.IO) {
                    GoogleAuthUtil.clearToken(context, accessToken)
                }
            }
        }
    }

    private suspend fun processAuthorizationResult(
        result: AuthorizationResult,
        accountEmailHint: String?,
        useProxy: Boolean
    ): AuthRequestOutcome {
        val settings = preferences.current()
        if (useProxy) {
            val serverCode = result.serverAuthCode
                ?: return AuthRequestOutcome.Failed("Proxy mode enabled, but Google did not return a serverAuthCode.")
            val exchangeUrl = "${settings.tokenExchangeEndpoint.trimEnd('/')}/exchange"
            val response = oauthTokenApi.exchangeAuthCodeViaProxy(
                fullUrl = exchangeUrl,
                body = TokenExchangeRequestDto(serverAuthCode = serverCode)
            )
            val body = response.body()
                ?: return AuthRequestOutcome.Failed("Token exchange proxy failed (${response.code()}).")
            return AuthRequestOutcome.Ready(
                bundle = GrantedTokenBundle(
                    accessToken = body.accessToken,
                    refreshToken = body.refreshToken,
                    expiryEpochMs = System.currentTimeMillis() + (body.expiresInSeconds * 1000L),
                    authMode = AuthMode.OFFLINE_PROXY,
                    grantedScopes = result.grantedScopes.ifEmpty { REQUIRED_SCOPE_STRINGS }
                ),
                accountEmailHint = accountEmailHint
            )
        }

        val accessToken = result.accessToken
            ?: return AuthRequestOutcome.Failed("Google returned no access token. Ensure YouTube scopes are enabled.")
        return AuthRequestOutcome.Ready(
            bundle = GrantedTokenBundle(
                accessToken = accessToken,
                refreshToken = null,
                expiryEpochMs = System.currentTimeMillis() + DEFAULT_TOKEN_TTL_MS,
                authMode = AuthMode.GIS_DIRECT,
                grantedScopes = result.grantedScopes.ifEmpty { REQUIRED_SCOPE_STRINGS }
            ),
            accountEmailHint = accountEmailHint
        )
    }

    companion object {
        const val GOOGLE_AUTH_ENDPOINT = "https://accounts.google.com/o/oauth2/v2/auth"
        const val GOOGLE_ACCOUNT_TYPE = "com.google"
        const val SCOPE_YOUTUBE_UPLOAD = "https://www.googleapis.com/auth/youtube.upload"
        const val SCOPE_YOUTUBE_FORCE_SSL = "https://www.googleapis.com/auth/youtube.force-ssl"
        val REQUIRED_SCOPE_STRINGS = listOf(SCOPE_YOUTUBE_UPLOAD, SCOPE_YOUTUBE_FORCE_SSL)
        val REQUIRED_SCOPES = REQUIRED_SCOPE_STRINGS.map(::Scope)
        val BROWSER_SCOPE_STRING = "openid email $SCOPE_YOUTUBE_UPLOAD $SCOPE_YOUTUBE_FORCE_SSL"
        private const val DEFAULT_TOKEN_TTL_MS = 55L * 60L * 1000L
    }
}
