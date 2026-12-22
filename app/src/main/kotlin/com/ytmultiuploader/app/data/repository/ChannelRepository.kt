package com.ytmultiuploader.app.data.repository

import com.ytmultiuploader.app.data.local.db.dao.ChannelDao
import com.ytmultiuploader.app.data.local.db.entity.ChannelEntity
import com.ytmultiuploader.app.data.remote.api.YouTubeApiService
import com.ytmultiuploader.app.data.security.TokenCipher
import com.ytmultiuploader.app.domain.model.ChannelAuthState
import com.ytmultiuploader.app.domain.model.ChannelInfo
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class ChannelRepository @Inject constructor(
    private val channelDao: ChannelDao,
    private val tokenCipher: TokenCipher,
    private val youTubeApi: YouTubeApiService,
    private val authManager: AuthManager,
    private val quotaRepository: QuotaRepository
) {
    private val refreshMutex = Mutex()

    fun observeChannels(query: String = ""): Flow<List<ChannelInfo>> =
        channelDao.search(query.trim()).map { list -> list.map(::toDomain) }

    suspend fun getAllChannels(): List<ChannelInfo> =
        channelDao.getAll().map(::toDomain)

    suspend fun getChannelInfo(channelId: String): ChannelInfo? =
        channelDao.getById(channelId)?.let(::toDomain)

    /**
     * Fetches the YouTube channel associated with the freshly authorized token (including Brand Accounts),
     * encrypts both access & refresh tokens with Android Keystore AES-GCM, and saves independently in Room.
     */
    suspend fun registerAuthorizedChannel(
        bundle: GrantedTokenBundle,
        googleAccountEmail: String
    ): Result<ChannelInfo> = try {
        val response = youTubeApi.getMyChannels(authHeader = "Bearer ${bundle.accessToken}")
        quotaRepository.recordApiUnits(QuotaRepository.COST_CHANNELS_LIST)

        if (!response.isSuccessful) {
            error("Failed to fetch YouTube channel profile (${response.code()}). Ensure this Google account has a YouTube channel.")
        }
        val channelDto = response.body()?.items?.firstOrNull()
            ?: error("No YouTube channel found for this selection.")

        val normalizedEmail = googleAccountEmail.trim().takeIf { it.contains('@') }.orEmpty()
        val existing = channelDao.getById(channelDto.id)
        val existingChannelsForEmail = if (normalizedEmail.isNotEmpty()) {
            channelDao.getAll().count {
                it.googleAccountEmail.equals(normalizedEmail, ignoreCase = true) && it.channelId != channelDto.id
            }
        } else {
            0
        }
        val now = System.currentTimeMillis()
        val encryptedAccess = tokenCipher.encrypt(bundle.accessToken)
        val encryptedRefresh = bundle.refreshToken?.let(tokenCipher::encrypt)
            ?: existing?.encryptedRefreshToken.orEmpty()

        val entity = ChannelEntity(
            channelId = channelDto.id,
            title = channelDto.snippet?.title?.ifBlank { channelDto.id } ?: channelDto.id,
            handle = channelDto.snippet?.customUrl,
            avatarUrl = channelDto.snippet?.thumbnails?.bestUrl(),
            googleAccountEmail = normalizedEmail.ifBlank {
                existing?.googleAccountEmail?.takeIf { it.contains('@') }.orEmpty()
            },
            isBrandAccount = existing?.isBrandAccount == true || existingChannelsForEmail > 0,
            authMode = bundle.authMode,
            authState = ChannelAuthState.ACTIVE,
            encryptedAccessToken = encryptedAccess,
            encryptedRefreshToken = encryptedRefresh,
            tokenExpiryEpochMs = bundle.expiryEpochMs,
            grantedScopes = bundle.grantedScopes.joinToString(" "),
            subscriberCount = channelDto.statistics?.subscriberCount?.toLongOrNull(),
            isLongUploadsAllowed = when (channelDto.status?.longUploadsStatus?.lowercase()) {
                "allowed", "eligible" -> true
                "disallowed", "ineligible" -> false
                else -> null
            },
            addedAtEpochMs = existing?.addedAtEpochMs ?: now,
            updatedAtEpochMs = now
        )
        channelDao.upsert(entity)
        Result.success(toDomain(entity))
    } catch (ce: CancellationException) {
        throw ce
    } catch (t: Throwable) {
        Result.failure(t)
    }

    /**
     * Returns a decrypted, valid access token for [channelId]. Silently refreshes if near expiry or [forceRefresh] is true.
     */
    suspend fun getValidAccessToken(channelId: String, forceRefresh: Boolean = false): String? =
        refreshMutex.withLock {
            val entity = channelDao.getById(channelId) ?: return null
            val currentAccess = runCatching { tokenCipher.decrypt(entity.encryptedAccessToken) }.getOrNull()
            val currentRefresh = runCatching { tokenCipher.decrypt(entity.encryptedRefreshToken) }.getOrNull()

            val isExpiringSoon = System.currentTimeMillis() >= (entity.tokenExpiryEpochMs - TOKEN_EXPIRY_SKEW_MS)
            if (!forceRefresh && !currentAccess.isNullOrBlank() && !isExpiringSoon) {
                return currentAccess
            }

            when (
                val refreshed = authManager.refreshTokenSilently(
                    googleAccountEmail = entity.googleAccountEmail,
                    authMode = entity.authMode,
                    previousAccessToken = currentAccess,
                    refreshToken = currentRefresh
                )
            ) {
                is AuthRequestOutcome.Ready -> {
                    val encAccess = tokenCipher.encrypt(refreshed.bundle.accessToken)
                    val encRefresh = refreshed.bundle.refreshToken?.let(tokenCipher::encrypt)
                    channelDao.updateTokens(
                        channelId = channelId,
                        encryptedAccessToken = encAccess,
                        encryptedRefreshToken = encRefresh,
                        expiryEpochMs = refreshed.bundle.expiryEpochMs,
                        authState = ChannelAuthState.ACTIVE
                    )
                    refreshed.bundle.accessToken
                }
                is AuthRequestOutcome.ResolutionRequired, is AuthRequestOutcome.Failed -> {
                    channelDao.updateAuthState(channelId, ChannelAuthState.NEEDS_REAUTH)
                    null
                }
            }
        }

    suspend fun markChannelNeedsReauth(channelId: String) {
        channelDao.updateAuthState(channelId, ChannelAuthState.NEEDS_REAUTH)
    }

    /**
     * Revokes the OAuth token with Google and removes the channel from Room DB.
     */
    suspend fun removeChannel(channelId: String) {
        val entity = channelDao.getById(channelId) ?: return
        val access = runCatching { tokenCipher.decrypt(entity.encryptedAccessToken) }.getOrNull()
        val refresh = runCatching { tokenCipher.decrypt(entity.encryptedRefreshToken) }.getOrNull()
        authManager.revokeAndClear(accessToken = access, refreshToken = refresh)
        channelDao.deleteById(channelId)
    }

    private fun toDomain(e: ChannelEntity) = ChannelInfo(
        channelId = e.channelId,
        title = e.title,
        handle = e.handle,
        avatarUrl = e.avatarUrl,
        googleAccountEmail = e.googleAccountEmail,
        isBrandAccount = e.isBrandAccount,
        authMode = e.authMode,
        authState = e.authState,
        tokenExpiryEpochMs = e.tokenExpiryEpochMs,
        hasRefreshToken = e.encryptedRefreshToken.isNotBlank(),
        subscriberCount = e.subscriberCount,
        isLongUploadsAllowed = e.isLongUploadsAllowed,
        addedAtEpochMs = e.addedAtEpochMs
    )

    companion object {
        private const val TOKEN_EXPIRY_SKEW_MS = 2L * 60L * 1000L
    }
}
