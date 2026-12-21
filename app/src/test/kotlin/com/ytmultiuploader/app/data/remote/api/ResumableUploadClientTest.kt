package com.ytmultiuploader.app.data.remote.api

import com.google.common.truth.Truth.assertThat
import com.ytmultiuploader.app.data.remote.dto.VideoInsertRequestDto
import com.ytmultiuploader.app.data.remote.dto.VideoSnippetWriteDto
import com.ytmultiuploader.app.data.remote.dto.VideoStatusWriteDto
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Before
import org.junit.Test

class ResumableUploadClientTest {
    private lateinit var server: MockWebServer
    private lateinit var client: ResumableUploadClient

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
        client = ResumableUploadClient(
            okHttpClient = OkHttpClient(),
            json = Json { ignoreUnknownKeys = true; encodeDefaults = true; explicitNulls = false },
            uploadBaseUrl = server.url("/").toString()
        )
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    @Test
    fun initiateVideoSession_sendsRequiredResumableHeaders() {
        val sessionLocation = server.url("/upload/session/abc123").toString()
        server.enqueue(MockResponse().setResponseCode(200).addHeader("Location", sessionLocation))

        val result = client.initiateVideoSession(
            accessToken = "tok_123",
            metadata = VideoInsertRequestDto(
                snippet = VideoSnippetWriteDto(
                    title = "Test",
                    description = "Desc",
                    tags = listOf("a", "b"),
                    categoryId = "22"
                ),
                status = VideoStatusWriteDto(
                    privacyStatus = "private",
                    publishAt = "2027-01-01T00:00:00Z",
                    selfDeclaredMadeForKids = false,
                    containsSyntheticMedia = true
                )
            ),
            totalBytes = 1048576L,
            mimeType = "video/mp4",
            notifySubscribers = true
        )

        assertThat(result).isEqualTo(SessionInitResult.Created(sessionLocation))
        val recorded = server.takeRequest()
        assertThat(recorded.getHeader("Authorization")).isEqualTo("Bearer tok_123")
        assertThat(recorded.getHeader("X-Upload-Content-Length")).isEqualTo("1048576")
        assertThat(recorded.getHeader("X-Upload-Content-Type")).isEqualTo("video/mp4")
        val bodyStr = recorded.body.readUtf8()
        assertThat(bodyStr).contains("\"selfDeclaredMadeForKids\":false")
        assertThat(bodyStr).contains("\"containsSyntheticMedia\":true")
        assertThat(bodyStr).contains("\"publishAt\":\"2027-01-01T00:00:00Z\"")
    }

    @Test
    fun queryOffsetAndUploadChunk_parse308And200Correctly() {
        val sessionUrl = server.url("/upload/session/xyz").toString()
        server.enqueue(MockResponse().setResponseCode(308).addHeader("Range", "bytes=0-262143"))
        server.enqueue(MockResponse().setResponseCode(200).setBody("""{"id":"yt_vid_99"}"""))

        val queryRes = client.queryConfirmedOffset("tok", sessionUrl, 524288L)
        assertThat(queryRes).isEqualTo(RangeQueryResult.Incomplete(262144L))
        assertThat(server.takeRequest().getHeader("Content-Range")).isEqualTo("bytes */524288")

        val chunk = ByteArray(262144) { 7 }
        val uploadRes = client.uploadChunk("tok", sessionUrl, "video/mp4", 524288L, 262144L, chunk.size, chunk)
        assertThat(uploadRes).isInstanceOf(ChunkUploadResult.Completed::class.java)
        assertThat((uploadRes as ChunkUploadResult.Completed).video.id).isEqualTo("yt_vid_99")
        assertThat(server.takeRequest().getHeader("Content-Range")).isEqualTo("bytes 262144-524287/524288")
    }

    @Test
    fun uploadChunk_handles401And410() {
        val sessionUrl = server.url("/upload/session/exp").toString()
        server.enqueue(MockResponse().setResponseCode(401))
        server.enqueue(MockResponse().setResponseCode(410))

        val payload = ByteArray(1024)
        assertThat(client.uploadChunk("tok", sessionUrl, "video/mp4", 1024L, 0L, 1024, payload))
            .isEqualTo(ChunkUploadResult.Unauthorized)
        assertThat(client.uploadChunk("tok", sessionUrl, "video/mp4", 1024L, 0L, 1024, payload))
            .isEqualTo(ChunkUploadResult.SessionExpired)
    }

    @Test
    fun parseRangeHeader_handlesMissingOrValid() {
        assertThat(ResumableUploadClient.parseRangeHeaderEndExclusive(null)).isEqualTo(0L)
        assertThat(ResumableUploadClient.parseRangeHeaderEndExclusive("bytes=0-8388607")).isEqualTo(8388608L)
    }
}
