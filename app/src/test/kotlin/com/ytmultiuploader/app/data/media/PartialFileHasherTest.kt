package com.ytmultiuploader.app.data.media

import android.net.Uri
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.test.runTest
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class PartialFileHasherTest {

    @Test
    fun partialHash_detectsHeadAndTailChangesWithoutReadingMiddle() = runTest {
        val context = RuntimeEnvironment.getApplication()
        val helper = MediaUriHelper(context)
        val hasher = PartialFileHasher(helper)

        val size = 3 * 1024 * 1024 // 3 MB
        val baseFile = File(context.cacheDir, "sample_video.mp4")
        val bytes = ByteArray(size) { (it % 251).toByte() }
        baseFile.writeBytes(bytes)

        val hBase = hasher.computeHash(Uri.fromFile(baseFile).toString(), "sample_video.mp4", size.toLong())

        // Mutate ONLY the middle byte (between 1 MB and 2 MB) -> partial hash stays identical
        val midBytes = bytes.copyOf()
        midBytes[size / 2] = (midBytes[size / 2].toInt() xor 0xFF).toByte()
        baseFile.writeBytes(midBytes)
        val hMid = hasher.computeHash(Uri.fromFile(baseFile).toString(), "sample_video.mp4", size.toLong())
        assertThat(hMid).isEqualTo(hBase)

        // Mutate first 1 MB -> hash changes
        val headBytes = bytes.copyOf()
        headBytes[10] = (headBytes[10].toInt() xor 0xFF).toByte()
        baseFile.writeBytes(headBytes)
        val hHead = hasher.computeHash(Uri.fromFile(baseFile).toString(), "sample_video.mp4", size.toLong())
        assertThat(hHead).isNotEqualTo(hBase)

        // Mutate last 1 MB -> hash changes
        val tailBytes = bytes.copyOf()
        tailBytes[size - 10] = (tailBytes[size - 10].toInt() xor 0xFF).toByte()
        baseFile.writeBytes(tailBytes)
        val hTail = hasher.computeHash(Uri.fromFile(baseFile).toString(), "sample_video.mp4", size.toLong())
        assertThat(hTail).isNotEqualTo(hBase)

        baseFile.delete()
    }
}
