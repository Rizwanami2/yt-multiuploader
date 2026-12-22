package com.ytmultiuploader.app.data.repository

import com.google.common.truth.Truth.assertThat
import org.junit.Test
import java.util.Base64

class PkceHelperTest {

    @Test
    fun verifierAndChallenge_followRfc7636S256Format() {
        val verifier = PkceHelper.generateCodeVerifier()
        val challenge = PkceHelper.computeCodeChallengeS256(verifier)
        assertThat(verifier.length).isAtLeast(43)
        assertThat(challenge).doesNotContain("=")
        assertThat(challenge).doesNotContain("+")
        assertThat(challenge).doesNotContain("/")
        assertThat(challenge).isEqualTo(PkceHelper.computeCodeChallengeS256(verifier))
    }

    @Test
    fun extractEmailFromIdToken_decodesValidJwtPayload() {
        val header = Base64.getUrlEncoder().withoutPadding().encodeToString("""{"alg":"RS256"}""".toByteArray())
        val payload = Base64.getUrlEncoder().withoutPadding()
            .encodeToString("""{"sub":"123","email":"creator@gmail.com"}""".toByteArray())
        val fakeJwt = "$header.$payload.sig"
        assertThat(PkceHelper.extractEmailFromIdToken(fakeJwt)).isEqualTo("creator@gmail.com")
        assertThat(PkceHelper.extractEmailFromIdToken("invalid")).isNull()
    }

    @Test
    fun parseClientSecretJson_parsesDesktopInstalledAndRejectsBadJson() {
        val desktopJson = """
            {"installed":{"client_id":"12345-abc.apps.googleusercontent.com","client_secret":"GOCSPX-secret123"}}
        """.trimIndent()
        val parsed = PkceHelper.parseClientSecretJson(desktopJson).getOrThrow()
        assertThat(parsed.first).isEqualTo("12345-abc.apps.googleusercontent.com")
        assertThat(parsed.second).isEqualTo("GOCSPX-secret123")

        val bad = PkceHelper.parseClientSecretJson("""{"foo":"bar"}""")
        assertThat(bad.isFailure).isTrue()
    }
}
