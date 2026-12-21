package com.ytmultiuploader.app.domain.validator

import com.ytmultiuploader.app.domain.model.MetadataValidationResult
import com.ytmultiuploader.app.domain.model.PrivacyStatus
import java.time.Instant
import java.time.format.DateTimeParseException

object UploadMetadataValidator {
    const val MAX_TITLE_CHARS = 100
    const val MAX_DESCRIPTION_BYTES = 5000
    const val MAX_TAGS_TOTAL_CHARS = 500
    private const val MIN_SCHEDULE_LEAD_SECONDS = 60L

    fun validate(
        title: String,
        description: String,
        rawTags: List<String>,
        privacyStatus: PrivacyStatus,
        publishAtIsoUtc: String?,
        nowEpochMs: Long = System.currentTimeMillis()
    ): MetadataValidationResult {
        val trimmedTitle = title.trim()
        val titleError = when {
            trimmedTitle.isEmpty() -> "Title is required."
            trimmedTitle.length > MAX_TITLE_CHARS ->
                "Title exceeds $MAX_TITLE_CHARS characters (${trimmedTitle.length}/$MAX_TITLE_CHARS)."
            trimmedTitle.contains('<') || trimmedTitle.contains('>') ->
                "Title cannot contain '<' or '>' characters."
            else -> null
        }

        val descriptionBytes = description.toByteArray(Charsets.UTF_8).size
        val descriptionError = when {
            descriptionBytes > MAX_DESCRIPTION_BYTES ->
                "Description exceeds $MAX_DESCRIPTION_BYTES bytes ($descriptionBytes/$MAX_DESCRIPTION_BYTES)."
            description.contains('<') || description.contains('>') ->
                "Description cannot contain '<' or '>' characters."
            else -> null
        }

        val cleanedTags = parseCleanTags(rawTags)
        val tagsTotalChars = calculateTagsTotalLength(cleanedTags)
        val tagsError = when {
            tagsTotalChars > MAX_TAGS_TOTAL_CHARS ->
                "Tags exceed $MAX_TAGS_TOTAL_CHARS total characters including commas/spaces ($tagsTotalChars/$MAX_TAGS_TOTAL_CHARS)."
            cleanedTags.any { it.contains('<') || it.contains('>') } ->
                "Tags cannot contain '<' or '>' characters."
            else -> null
        }

        val scheduleError = if (!publishAtIsoUtc.isNullOrBlank()) {
            try {
                val scheduled = Instant.parse(publishAtIsoUtc)
                val earliest = Instant.ofEpochMilli(nowEpochMs).plusSeconds(MIN_SCHEDULE_LEAD_SECONDS)
                when {
                    scheduled.isBefore(earliest) ->
                        "Scheduled publish time must be at least 1 minute in the future (UTC)."
                    privacyStatus != PrivacyStatus.PRIVATE ->
                        "Scheduled videos must be uploaded as Private (publishAt applies automatically)."
                    else -> null
                }
            } catch (_: DateTimeParseException) {
                "Invalid ISO-8601 UTC schedule timestamp."
            }
        } else {
            null
        }

        return MetadataValidationResult(
            titleError = titleError,
            descriptionError = descriptionError,
            tagsError = tagsError,
            scheduleError = scheduleError,
            descriptionBytes = descriptionBytes,
            tagsTotalChars = tagsTotalChars
        )
    }

    fun parseTagsFromText(input: String): List<String> =
        parseCleanTags(input.split(','))

    fun parseCleanTags(rawTags: List<String>): List<String> =
        rawTags
            .map { it.trim().replace(Regex("\\s+"), " ") }
            .filter { it.isNotEmpty() }
            .distinctBy { it.lowercase() }

    /**
     * YouTube Data API v3 counts tag length as the sum of characters across all tags
     * plus separators (commas, and quotes when a tag contains spaces).
     */
    fun calculateTagsTotalLength(tags: List<String>): Int {
        if (tags.isEmpty()) return 0
        return tags.joinToString(separator = ",") { tag ->
            if (tag.contains(' ')) "\"$tag\"" else tag
        }.length
    }
}
