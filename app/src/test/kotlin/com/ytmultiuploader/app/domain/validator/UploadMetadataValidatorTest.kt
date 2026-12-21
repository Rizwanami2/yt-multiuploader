package com.ytmultiuploader.app.domain.validator

import com.google.common.truth.Truth.assertThat
import com.ytmultiuploader.app.domain.model.PrivacyStatus
import org.junit.Test
import java.time.Instant

class UploadMetadataValidatorTest {

    private val now = Instant.parse("2026-12-21T12:00:00Z").toEpochMilli()

    @Test
    fun validMetadata_passes() {
        val result = UploadMetadataValidator.validate(
            title = "How to Upload Multi-Channel Videos",
            description = "Clean description with Bangla: বাংলা বিবরণ",
            rawTags = listOf("kotlin", "android compose", "youtube api"),
            privacyStatus = PrivacyStatus.PUBLIC,
            publishAtIsoUtc = null,
            nowEpochMs = now
        )
        assertThat(result.isValid).isTrue()
    }

    @Test
    fun title_rejectsAngleBracketsAndOver100Chars() {
        val brackets = UploadMetadataValidator.validate(
            title = "Hello <World>",
            description = "",
            rawTags = emptyList(),
            privacyStatus = PrivacyStatus.PRIVATE,
            publishAtIsoUtc = null,
            nowEpochMs = now
        )
        assertThat(brackets.titleError).isNotNull()

        val tooLong = UploadMetadataValidator.validate(
            title = "a".repeat(101),
            description = "",
            rawTags = emptyList(),
            privacyStatus = PrivacyStatus.PRIVATE,
            publishAtIsoUtc = null,
            nowEpochMs = now
        )
        assertThat(tooLong.titleError).isNotNull()
    }

    @Test
    fun description_enforcesUtf8BytesNotCharCount() {
        // Each Bangla character 'ক' is 3 UTF-8 bytes -> 1700 chars = 5100 bytes (> 5000)
        val bangla = "ক".repeat(1700)
        val result = UploadMetadataValidator.validate(
            title = "Valid Title",
            description = bangla,
            rawTags = emptyList(),
            privacyStatus = PrivacyStatus.UNLISTED,
            publishAtIsoUtc = null,
            nowEpochMs = now
        )
        assertThat(result.descriptionBytes).isEqualTo(5100)
        assertThat(result.descriptionError).isNotNull()
    }

    @Test
    fun tags_countsCommasAndQuotesOver500() {
        val tags = List(45) { "tag name $it" } // quoted with spaces + commas > 500
        val result = UploadMetadataValidator.validate(
            title = "Valid",
            description = "",
            rawTags = tags,
            privacyStatus = PrivacyStatus.PRIVATE,
            publishAtIsoUtc = null,
            nowEpochMs = now
        )
        assertThat(result.tagsTotalChars).isGreaterThan(500)
        assertThat(result.tagsError).isNotNull()
    }

    @Test
    fun schedule_requiresFutureAndPrivate() {
        val past = UploadMetadataValidator.validate(
            title = "Valid",
            description = "",
            rawTags = emptyList(),
            privacyStatus = PrivacyStatus.PRIVATE,
            publishAtIsoUtc = "2026-12-21T11:59:00Z",
            nowEpochMs = now
        )
        assertThat(past.scheduleError).isNotNull()

        val notPrivate = UploadMetadataValidator.validate(
            title = "Valid",
            description = "",
            rawTags = emptyList(),
            privacyStatus = PrivacyStatus.PUBLIC,
            publishAtIsoUtc = "2026-12-22T12:00:00Z",
            nowEpochMs = now
        )
        assertThat(notPrivate.scheduleError).isNotNull()

        val valid = UploadMetadataValidator.validate(
            title = "Valid",
            description = "",
            rawTags = emptyList(),
            privacyStatus = PrivacyStatus.PRIVATE,
            publishAtIsoUtc = "2026-12-22T12:00:00Z",
            nowEpochMs = now
        )
        assertThat(valid.isValid).isTrue()
    }
}
