package com.ytmultiuploader.app.data.repository

import android.accounts.Account
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import com.google.android.gms.auth.GoogleAuthUtil
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.AuthorizationResult
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.common.api.Scope
import com.ytmultiuploader.app.data.local.prefs.AppPreferences
import com.ytmultiuploader.app.data.remote.api.OAuthTokenApi
import com.ytmultiuploader.app.data.remote.dto.TokenExchangeRequestDto
import com.ytmultiuploader.app.data.remote.dto.TokenRefreshRequestDto
import com.ytmultiuploader.app.domain.model.AuthMode
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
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

/**
 * Handles Google Identity Services (`AuthorizationClient`) multi-channel authorization
 * with NO hardcoded client secrets.
 *
 * - Default mode (`GIS_DIRECT`): Uses the project's Android OAuth Client ID + signing SHA-1.
 *   Returns short-lived access tokens directly and silently refreshes via `AuthorizationClient`.
 * - Optional mode (`OFFLINE_PROXY`): When user configures a Web Client ID + self-hosted HTTPS
 *   token-exchange proxy, requests offline `serverAuthCode` to receive & encrypt a refresh token.
 */
@Singleton
class AuthManager @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val preferences: AppPreferences,
    private val oauthTokenApi: OAuthTokenApi
) {
    private val authorizationClient = Identity.getAuthorizationClient(context)

    suspend fun startChannelAuthorization(accountEmailHint: String? = null): AuthRequestOutcome {
        return try {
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

            val result = authorizationClient.authorize(builder.build()).await()
            if (result.hasResolution()) {
                val pendingIntent = result.pendingIntent
                    ?: return AuthRequestOutcome.Failed("Google authorization required resolution but returned no PendingIntent.")
                AuthRequestOutcome.ResolutionRequired(pendingIntent)
            } else {
                processAuthorizationResult(result, accountEmailHint, useProxy)
            }
        } catch (e: Exception) {
            AuthRequestOutcome.Failed(
                e.message ?: "Failed to authorize YouTube access. Check OAuth Client ID and SHA-1 in Google Cloud Console."
            )
        }
    }

    suspend fun handleActivityResult(data: Intent?, accountEmailHint: String? = null): AuthRequestOutcome {
        if (data == null) return AuthRequestOutcome.Failed("Authorization cancelled.")
        return try {
            val settings = preferences.current()
            val useProxy = settings.webClientId.isNotBlank() &&
                settings.tokenExchangeEndpoint.startsWith("https://")
            val result = authorizationClient.getAuthorizationResultFromIntent(data)
            processAuthorizationResult(result, accountEmailHint, useProxy)
        } catch (e: Exception) {
            AuthRequestOutcome.Failed(e.message ?: "Could not read authorization result.")
        }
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

        // Preferred when user enabled their own HTTPS token-exchange proxy.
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

        // Default GIS_DIRECT mode: clear expired token from cache, then silently request fresh token.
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
                // Google access tokens expire in ~1 hour; refresh proactively at ~55 minutes.
                expiryEpochMs = System.currentTimeMillis() + DEFAULT_TOKEN_TTL_MS,
                authMode = AuthMode.GIS_DIRECT,
                grantedScopes = result.grantedScopes.ifEmpty { REQUIRED_SCOPE_STRINGS }
            ),
            accountEmailHint = accountEmailHint
        )
    }

    companion object {
        const val GOOGLE_ACCOUNT_TYPE = "com.google"
        const val SCOPE_YOUTUBE_UPLOAD = "https://www.googleapis.com/auth/youtube.upload"
        const val SCOPE_YOUTUBE_FORCE_SSL = "https://www.googleapis.com/auth/youtube.force-ssl"
        val REQUIRED_SCOPE_STRINGS = listOf(SCOPE_YOUTUBE_UPLOAD, SCOPE_YOUTUBE_FORCE_SSL)
        val REQUIRED_SCOPES = REQUIRED_SCOPE_STRINGS.map(::Scope)
        private const val DEFAULT_TOKEN_TTL_MS = 55L * 60L * 1000L
    }
}
