package com.ytmultiuploader.app.data.repository

import com.google.common.truth.Truth.assertThat
import com.ytmultiuploader.app.domain.model.UploadErrorType
import kotlinx.serialization.json.Json
import org.junit.Test
import java.net.UnknownHostException

class UploadErrorMapperTest {
    private val mapper = UploadErrorMapper(Json { ignoreUnknownKeys = true })

    @Test
    fun mapsQuotaExceeded() {
        val body = """{"error":{"code":403,"message":"The request cannot be completed because you have exceeded your quota.","errors":[{"reason":"quotaExceeded"}]}}"""
        val mapped = mapper.mapHttpError(403, body)
        assertThat(mapped.type).isEqualTo(UploadErrorType.QUOTA_EXCEEDED)
        assertThat(mapped.isRetryable).isFalse()
    }

    @Test
    fun mapsDailyUploadLimit() {
        val body = """{"error":{"code":400,"message":"The user has exceeded the number of videos they may upload.","errors":[{"reason":"uploadLimitExceeded"}]}}"""
        val mapped = mapper.mapHttpError(400, body)
        assertThat(mapped.type).isEqualTo(UploadErrorType.DAILY_UPLOAD_LIMIT)
        assertThat(mapped.isRetryable).isFalse()
    }

    @Test
    fun mapsUnverifiedLongVideo() {
        val body = """{"error":{"code":403,"message":"Videos longer than 15 minutes require account verification.","errors":[{"reason":"invalidLength"}]}}"""
        val mapped = mapper.mapHttpError(403, body, durationMs = 20L * 60L * 1000L)
        assertThat(mapped.type).isEqualTo(UploadErrorType.UNVERIFIED_CHANNEL_LONG_VIDEO)
        assertThat(mapped.isRetryable).isFalse()
    }

    @Test
    fun mapsTokenExpiredAndSessionExpiredAndNoInternet() {
        assertThat(mapper.mapHttpError(401, null).type).isEqualTo(UploadErrorType.TOKEN_EXPIRED)
        assertThat(mapper.mapHttpError(404, null).type).isEqualTo(UploadErrorType.SESSION_EXPIRED)
        assertThat(mapper.mapHttpError(410, null).isRetryable).isTrue()
        assertThat(mapper.mapException(UnknownHostException("offline")).type).isEqualTo(UploadErrorType.NO_INTERNET)
    }
}
