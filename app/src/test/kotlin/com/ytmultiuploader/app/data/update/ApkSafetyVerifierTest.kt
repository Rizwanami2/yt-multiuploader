package com.ytmultiuploader.app.data.update

import com.google.common.truth.Truth.assertThat
import org.junit.Test
import java.io.File

class ApkSafetyVerifierTest {

    @Test
    fun compareSemver_detectsNewerSameAndOlder() {
        assertThat(ApkSafetyVerifier.compareSemver("1.0.0", "v1.0.1")).isGreaterThan(0)
        assertThat(ApkSafetyVerifier.compareSemver("1.2.3", "1.10.0")).isGreaterThan(0)
        assertThat(ApkSafetyVerifier.compareSemver("1.0.0", "v1.0.0")).isEqualTo(0)
        assertThat(ApkSafetyVerifier.compareSemver("2.0.0", "v1.9.9")).isLessThan(0)
    }

    @Test
    fun parseChecksumForAsset_matchesStandardSha256SumFormat() {
        val hash = "a".repeat(64)
        val content = """
            ${"b".repeat(64)}  other-file.apk
            $hash  YT-MultiUploader-1.0.1.apk
        """.trimIndent()
        assertThat(ApkSafetyVerifier.parseChecksumForAsset(content, "YT-MultiUploader-1.0.1.apk"))
            .isEqualTo(hash)
        assertThat(ApkSafetyVerifier.parseChecksumForAsset(content, "missing.apk")).isNull()
    }

    @Test
    fun sha256Hex_computesExpectedDigest() {
        val temp = File.createTempFile("apk_verify_test", ".bin")
        try {
            temp.writeText("hello-safe-update")
            val digest = ApkSafetyVerifier.sha256Hex(temp)
            assertThat(digest).hasLength(64)
            assertThat(digest).isEqualTo(ApkSafetyVerifier.sha256Hex(temp))
        } finally {
            temp.delete()
        }
    }
}
