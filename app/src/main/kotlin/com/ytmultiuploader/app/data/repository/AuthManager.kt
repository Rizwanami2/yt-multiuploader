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
import com.ytmultiuploader.app.data.security.TokenCipher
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
 * Pure PKCE (RFC 7636), client_secret.json parser, and JWT email helper — zero Android framework deps.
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

    /**
     * Parses Google Cloud Console's downloaded `client_secret_*.json` (Desktop `"installed"` or `"web"`).
     * Returns `Pair(clientId, clientSecret)`.
     */
    fun parseClientSecretJson(
        rawJson: String,
        json: Json = Json { ignoreUnknownKeys = true }
    ): Result<Pair<String, String>> = runCatching {
        val root = json.parseToJsonElement(rawJson.trim().removePrefix("\uFEFF")).jsonObject
        val section = (root["installed"] ?: root["web"])?.jsonObject
            ?: error("Not a valid Google OAuth client_secret.json file (expected 'installed' Desktop app section).")
        val clientId = section["client_id"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
        val clientSecret = section["client_secret"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
        require(clientId.endsWith(".apps.googleusercontent.com")) {
            "Invalid client_id in JSON file."
        }
        clientId to clientSecret
    }
}

/**
 * Multi-channel YouTube OAuth manager with ZERO hardcoded secrets in source/Git.
 *
 * Primary (Simplest & Most Reliable — Works for ALL Brand Accounts, NO SHA-1, NO rebuilds):
 *   - `LOCAL_LOOPBACK`: Uses an on-device `127.0.0.1` server running while the app is open.
 *     User imports Google Cloud Desktop `client_secret.json` once (or pastes Client ID/Secret).
 *     Tapping "Connect YouTube Channel" opens Chrome → Account & Brand Account picker → Done!
 *
 * Secondary options kept intact:
 *   - `BROWSER_PKCE`: Custom URI scheme with compile-time `ANDROID_OAUTH_CLIENT_ID`.
 *   - `GIS_DIRECT`: Play Services `AuthorizationClient`.
 *   - `OFFLINE_PROXY`: Optional HTTPS token exchange proxy.
 */
@Singleton
class AuthManager @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val preferences: AppPreferences,
    private val oauthTokenApi: OAuthTokenApi,
    private val tokenCipher: TokenCipher,
    private val loopbackServer: LocalOAuthLoopbackServer,
    private val json: Json
) {
    private val authorizationClient = Identity.getAuthorizationClient(context)

    private val _browserAuthEvent = MutableStateFlow<BrowserAuthEvent>(BrowserAuthEvent.Idle)
    val browserAuthEvent: StateFlow<BrowserAuthEvent> = _browserAuthEvent.asStateFlow()

    val isLoopbackServerOnline: StateFlow<Boolean> = loopbackServer.isRunning
    val loopbackPort: StateFlow<Int> = loopbackServer.activePort

    val isBrowserPkceConfigured: Boolean
        get() = BuildConfig.DEFAULT_ANDROID_CLIENT_ID.endsWith(".apps.googleusercontent.com")

    val oauthRedirectUri: String
        get() = "${BuildConfig.OAUTH_REDIRECT_SCHEME}:/oauth2redirect"

    init {
        loopbackServer.setCallbackHandler { uri ->
            handleBrowserRedirect(uri, AuthMode.LOCAL_LOOPBACK) is BrowserAuthEvent.Success
        }
    }

    fun ensureLocalServerOnline(): Int = loopbackServer.ensureStarted()

    fun stopLocalServer() {
        loopbackServer.stop()
    }

    fun consumeBrowserAuthEvent() {
        _browserAuthEvent.value = BrowserAuthEvent.Idle
    }

    fun isOAuthRedirect(uri: Uri?): Boolean =
        uri != null &&
            uri.scheme.equals(BuildConfig.OAUTH_REDIRECT_SCHEME, ignoreCase = true) &&
            uri.path == "/oauth2redirect"

    suspend fun importClientSecretJsonFromUri(uri: Uri): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val raw = context.contentResolver.openInputStream(uri)?.use {
                it.bufferedReader(Charsets.UTF_8).readText()
            } ?: error("Could not read selected JSON file.")
            val (clientId, clientSecret) = PkceHelper.parseClientSecretJson(raw, json).getOrThrow()
            saveDesktopOAuthCredentials(clientId, clientSecret)
            clientId
        }
    }

    suspend fun saveDesktopOAuthCredentials(clientId: String, clientSecret: String) {
        val cleanId = clientId.trim()
        val cleanSecret = clientSecret.trim()
        require(cleanId.endsWith(".apps.googleusercontent.com")) {
            "Client ID must end with .apps.googleusercontent.com"
        }
        val encryptedSecret = if (cleanSecret.isNotEmpty()) tokenCipher.encrypt(cleanSecret) else ""
        preferences.saveDesktopOAuthConfig(cleanId, encryptedSecret)
    }

    suspend fun clearDesktopOAuthCredentials() {
        preferences.clearDesktopOAuthConfig()
    }

    /**
     * One-tap simple connect via on-device `127.0.0.1` loopback server + Chrome Custom Tab.
     * NO SHA-1 needed, NO package name needed, NO custom URI scheme, NO rebuilds!
     */
    suspend fun startLocalLoopbackAuthorization(
        activity: Activity,
        loginHintEmail: String? = null
    ): String? {
        val settings = preferences.current()
        val clientId = settings.desktopClientId.trim()
        if (!clientId.endsWith(".apps.googleusercontent.com")) {
            return "First import your Google Cloud Desktop client_secret.json (or paste Client ID & Secret)."
        }

        return try {
            val port = loopbackServer.ensureStarted()
            val redirectUri = loopbackServer.callbackUrl(port)
            val verifier = PkceHelper.generateCodeVerifier()
            val challenge = PkceHelper.computeCodeChallengeS256(verifier)
            val state = PkceHelper.generateState()
            val emailHint = loginHintEmail?.trim()?.takeIf { it.contains('@') }.orEmpty()

            preferences.savePendingPkceSession(
                state = state,
                verifier = verifier,
                emailHint = emailHint,
                redirectUri = redirectUri
            )

            launchAuthBrowser(
                activity = activity,
                clientId = clientId,
                redirectUri = redirectUri,
                challenge = challenge,
                state = state,
                emailHint = emailHint
            )
            null
        } catch (e: Exception) {
            preferences.clearPendingPkceSession()
            e.message ?: "Could not start local OAuth server or open browser."
        }
    }

    /**
     * Compile-time Android OAuth Client ID + custom URI scheme PKCE connect.
     */
    suspend fun startBrowserPkceAuthorization(
        activity: Activity,
        loginHintEmail: String? = null
    ): String? {
        if (!isBrowserPkceConfigured) {
            return "Import client_secret.json for instant connect (no SHA-1 or rebuild needed)."
        }
        return try {
            val verifier = PkceHelper.generateCodeVerifier()
            val challenge = PkceHelper.computeCodeChallengeS256(verifier)
            val state = PkceHelper.generateState()
            val emailHint = loginHintEmail?.trim()?.takeIf { it.contains('@') }.orEmpty()

            preferences.savePendingPkceSession(
                state = state,
                verifier = verifier,
                emailHint = emailHint,
                redirectUri = oauthRedirectUri
            )

            launchAuthBrowser(
                activity = activity,
                clientId = BuildConfig.DEFAULT_ANDROID_CLIENT_ID,
                redirectUri = oauthRedirectUri,
                challenge = challenge,
                state = state,
                emailHint = emailHint
            )
            null
        } catch (e: Exception) {
            preferences.clearPendingPkceSession()
            e.message ?: "Could not open browser for Google sign-in."
        }
    }

    private fun launchAuthBrowser(
        activity: Activity,
        clientId: String,
        redirectUri: String,
        challenge: String,
        state: String,
        emailHint: String
    ) {
        val uriBuilder = Uri.parse(GOOGLE_AUTH_ENDPOINT).buildUpon()
            .appendQueryParameter("client_id", clientId)
            .appendQueryParameter("redirect_uri", redirectUri)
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
            putExtras(Bundle().apply {
                putBinder("android.support.customtabs.extra.SESSION", null)
                putInt("android.support.customtabs.extra.TOOLBAR_COLOR", 0xFF09090B.toInt())
                putInt("android.support.customtabs.extra.TITLE_VISIBILITY", 1)
            })
        }
        activity.startActivity(authIntent)
    }

    /**
     * Handles OAuth redirect URI from either local `127.0.0.1` loopback server or custom URI scheme.
     */
    suspend fun handleBrowserRedirect(
        uri: Uri,
        forcedMode: AuthMode? = null
    ): BrowserAuthEvent {
        _browserAuthEvent.value = BrowserAuthEvent.Processing
        val settings = preferences.current()
        val expectedState = settings.pendingPkceState
        val verifier = settings.pendingPkceVerifier
        val fallbackEmail = settings.pendingPkceEmailHint
        val redirectUriUsed = settings.pendingPkceRedirectUri.ifBlank { oauthRedirectUri }
        val mode = forcedMode ?: if (redirectUriUsed.startsWith("http://127.0.0.1:")) {
            AuthMode.LOCAL_LOOPBACK
        } else {
            AuthMode.BROWSER_PKCE
        }
        preferences.clearPendingPkceSession()

        val error = uri.getQueryParameter("error")
        if (!error.isNullOrBlank()) {
            val desc = uri.getQueryParameter("error_description").orEmpty()
            val event = BrowserAuthEvent.Error(
                if (error == "access_denied") {
                    "Access denied or cancelled. If Testing mode is on, add this Gmail under Google Cloud → OAuth Consent Screen → Test users."
                } else {
                    "Google OAuth error ($error): $desc".trim()
                }
            )
            _browserAuthEvent.value = event
            return event
        }

        val returnedState = uri.getQueryParameter("state")
        if (expectedState.isBlank() || returnedState != expectedState) {
            val event = BrowserAuthEvent.Error("OAuth state mismatch. Please tap Connect YouTube Channel again.")
            _browserAuthEvent.value = event
            return event
        }

        val code = uri.getQueryParameter("code")
        if (code.isNullOrBlank() || verifier.isBlank()) {
            val event = BrowserAuthEvent.Error("Google did not return an authorization code.")
            _browserAuthEvent.value = event
            return event
        }

        val clientId = if (mode == AuthMode.LOCAL_LOOPBACK) {
            settings.desktopClientId.trim()
        } else {
            BuildConfig.DEFAULT_ANDROID_CLIENT_ID
        }
        val clientSecret = if (mode == AuthMode.LOCAL_LOOPBACK && settings.encryptedDesktopClientSecret.isNotBlank()) {
            runCatching { tokenCipher.decrypt(settings.encryptedDesktopClientSecret) }.getOrNull()?.takeIf { it.isNotBlank() }
        } else {
            null
        }

        return try {
            val response = oauthTokenApi.exchangePkceAuthCode(
                clientId = clientId,
                clientSecret = clientSecret,
                code = code,
                codeVerifier = verifier,
                redirectUri = redirectUriUsed
            )
            val body = response.body()
            if (!response.isSuccessful || body == null) {
                val errBody = response.errorBody()?.string().orEmpty().take(240)
                val event = BrowserAuthEvent.Error("Token exchange failed (${response.code()}): $errBody")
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
                authMode = mode,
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
                    "Authorization cancelled or blocked. Try the simpler 'Import client_secret.json' Desktop flow above (no SHA-1 required!)."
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
                return AuthRequestOutcome.Failed("Google rejected authorization (resultCode=$resultCode). Check SHA-1 (${getInstalledCertSha1()}) or use Desktop client_secret.json instead.")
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
                    "SHA-1 or package name mismatch! Register package '${context.packageName}' with SHA-1 '${getInstalledCertSha1()}'."
                CommonStatusCodes.NETWORK_ERROR -> "Network error while contacting Google Play Services."
                16 -> "Google API access blocked (code 16). Check OAuth Consent Screen & Test Users."
                12500 -> "Sign-in failed (code 12500). Verify Consent Screen & support email."
                12501 -> "Cancelled by user (code 12501)."
                28444 -> "App not registered on Google Cloud (code 28444). Use Desktop client_secret.json instead!"
                else -> e.message ?: "Google API error."
            }
            return "Auth error (code $code): $hint"
        }
        return e.message ?: "Failed to authorize YouTube access."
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
        val settings = preferences.current()

        // 1. Simple Desktop Loopback refresh_token (works forever in background!).
        if (authMode == AuthMode.LOCAL_LOOPBACK &&
            !refreshToken.isNullOrBlank() &&
            settings.desktopClientId.isNotBlank()
        ) {
            val secret = if (settings.encryptedDesktopClientSecret.isNotBlank()) {
                runCatching { tokenCipher.decrypt(settings.encryptedDesktopClientSecret) }.getOrNull()
            } else {
                null
            }
            return refreshViaOAuthTokenEndpoint(
                clientId = settings.desktopClientId,
                clientSecret = secret,
                refreshToken = refreshToken,
                authMode = AuthMode.LOCAL_LOOPBACK,
                googleAccountEmail = googleAccountEmail
            )
        }

        // 2. Android Browser PKCE refresh_token.
        if (authMode == AuthMode.BROWSER_PKCE && !refreshToken.isNullOrBlank() && isBrowserPkceConfigured) {
            return refreshViaOAuthTokenEndpoint(
                clientId = BuildConfig.DEFAULT_ANDROID_CLIENT_ID,
                clientSecret = null,
                refreshToken = refreshToken,
                authMode = AuthMode.BROWSER_PKCE,
                googleAccountEmail = googleAccountEmail
            )
        }

        // 3. Optional HTTPS token-exchange proxy.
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
                    AuthRequestOutcome.Failed("Refresh token rejected (${response.code()}). Reconnect channel.")
                }
            } catch (e: Exception) {
                AuthRequestOutcome.Failed("Silent refresh failed: ${e.message}")
            }
        }

        // 4. Fallback GIS_DIRECT mode.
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

    private suspend fun refreshViaOAuthTokenEndpoint(
        clientId: String,
        clientSecret: String?,
        refreshToken: String,
        authMode: AuthMode,
        googleAccountEmail: String
    ): AuthRequestOutcome = try {
        val response = oauthTokenApi.refreshPkceToken(
            clientId = clientId,
            clientSecret = clientSecret,
            refreshToken = refreshToken
        )
        val body = response.body()
        if (response.isSuccessful && body != null) {
            AuthRequestOutcome.Ready(
                bundle = GrantedTokenBundle(
                    accessToken = body.accessToken,
                    refreshToken = body.refreshToken ?: refreshToken,
                    expiryEpochMs = System.currentTimeMillis() + (body.expiresInSeconds * 1000L),
                    authMode = authMode,
                    grantedScopes = REQUIRED_SCOPE_STRINGS
                ),
                accountEmailHint = googleAccountEmail
            )
        } else {
            AuthRequestOutcome.Failed("Refresh token expired or revoked (${response.code()}). Reconnect channel.")
        }
    } catch (e: Exception) {
        AuthRequestOutcome.Failed("Silent token refresh failed: ${e.message}")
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
