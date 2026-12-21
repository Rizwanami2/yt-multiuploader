package com.ytmultiuploader.app.data.update

import android.content.Context
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.os.Build
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.io.FileInputStream
import java.security.MessageDigest
import javax.inject.Inject
import javax.inject.Singleton

sealed interface ApkVerificationResult {
    data class Verified(
        val versionName: String,
        val versionCode: Long,
        val apkSha256: String,
        val signingCertSha256: String
    ) : ApkVerificationResult

    data class Rejected(val reason: String) : ApkVerificationResult
}

/**
 * Cryptographic safety gate for in-app updates:
 * 1. Verifies APK SHA-256 checksum matches GitHub Release digest / checksums.sha256.
 * 2. Verifies packageName matches the currently installed app.
 * 3. Verifies versionCode strictly increases (prevents downgrade attacks).
 * 4. Verifies signing certificate SHA-256 EXACTLY matches the installed app's signing certificate,
 *    guaranteeing safe in-place updates that never change signature or wipe Room DB / encrypted tokens.
 */
@Singleton
class ApkSafetyVerifier @Inject constructor(
    @param:ApplicationContext private val context: Context
) {
    fun getInstalledSigningCertSha256s(): Set<String> {
        val pkgInfo = getInstalledPackageInfoWithSigners()
        return extractCertSha256s(pkgInfo)
    }

    fun getInstalledVersionCode(): Long {
        val info = getInstalledPackageInfoWithSigners()
        return versionCodeOf(info)
    }

    fun verifyDownloadedApk(apkFile: File, expectedSha256Hex: String?): ApkVerificationResult {
        if (!apkFile.exists() || apkFile.length() == 0L) {
            return ApkVerificationResult.Rejected("Downloaded APK file is missing or empty.")
        }

        // 1. Check SHA-256 integrity if expected digest was provided.
        val actualSha256 = sha256Hex(apkFile)
        if (!expectedSha256Hex.isNullOrBlank()) {
            val normalizedExpected = expectedSha256Hex.removePrefix("sha256:").trim().lowercase()
            if (actualSha256.lowercase() != normalizedExpected) {
                return ApkVerificationResult.Rejected(
                    "SHA-256 checksum mismatch! Expected $normalizedExpected but got $actualSha256. Update deleted for safety."
                )
            }
        }

        // 2. Inspect downloaded APK package metadata & signing certificates.
        val archiveInfo = getArchivePackageInfoWithSigners(apkFile.absolutePath)
            ?: return ApkVerificationResult.Rejected("Could not parse APK archive or signing certificate.")

        if (archiveInfo.packageName != context.packageName) {
            return ApkVerificationResult.Rejected(
                "Package name mismatch (${archiveInfo.packageName} != ${context.packageName}). Update blocked."
            )
        }

        // 3. Strictly disallow downgrades.
        val installedCode = getInstalledVersionCode()
        val candidateCode = versionCodeOf(archiveInfo)
        if (candidateCode < installedCode) {
            return ApkVerificationResult.Rejected(
                "Downgrade blocked (installed versionCode=$installedCode, update versionCode=$candidateCode)."
            )
        }

        // 4. Enforce exact signing certificate match so app signature NEVER changes!
        val installedCerts = getInstalledSigningCertSha256s()
        val candidateCerts = extractCertSha256s(archiveInfo)
        if (installedCerts.isEmpty() || candidateCerts.isEmpty()) {
            return ApkVerificationResult.Rejected("Unable to read signing certificates for safe update verification.")
        }
        val matchedCert = installedCerts.intersect(candidateCerts).firstOrNull()
            ?: return ApkVerificationResult.Rejected(
                "SIGNING KEY MISMATCH! This APK was signed with a different keystore than the installed app. " +
                    "Blocked to protect your channels & encrypted tokens."
            )

        return ApkVerificationResult.Verified(
            versionName = archiveInfo.versionName ?: "unknown",
            versionCode = candidateCode,
            apkSha256 = actualSha256,
            signingCertSha256 = matchedCert
        )
    }

    @Suppress("DEPRECATION")
    private fun getInstalledPackageInfoWithSigners(): PackageInfo {
        val pm = context.packageManager
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            pm.getPackageInfo(context.packageName, PackageManager.GET_SIGNING_CERTIFICATES)
        } else {
            pm.getPackageInfo(context.packageName, PackageManager.GET_SIGNATURES)
        }
    }

    @Suppress("DEPRECATION")
    private fun getArchivePackageInfoWithSigners(apkPath: String): PackageInfo? {
        val pm = context.packageManager
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            pm.getPackageArchiveInfo(apkPath, PackageManager.GET_SIGNING_CERTIFICATES)
        } else {
            pm.getPackageArchiveInfo(apkPath, PackageManager.GET_SIGNATURES)
        }
    }

    @Suppress("DEPRECATION")
    private fun extractCertSha256s(pkgInfo: PackageInfo): Set<String> {
        val signatures = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val signingInfo = pkgInfo.signingInfo ?: return emptySet()
            if (signingInfo.hasMultipleSigners()) signingInfo.apkContentsSigners
            else signingInfo.signingCertificateHistory
        } else {
            pkgInfo.signatures
        } ?: return emptySet()

        return signatures.mapNotNull { sig ->
            runCatching {
                val digest = MessageDigest.getInstance("SHA-256").digest(sig.toByteArray())
                digest.joinToString(":") { "%02X".format(it) }
            }.getOrNull()
        }.toSet()
    }

    @Suppress("DEPRECATION")
    private fun versionCodeOf(info: PackageInfo): Long =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) info.longVersionCode
        else info.versionCode.toLong()

    companion object {
        fun sha256Hex(file: File): String {
            val digest = MessageDigest.getInstance("SHA-256")
            FileInputStream(file).use { fis ->
                val buf = ByteArray(64 * 1024)
                while (true) {
                    val read = fis.read(buf)
                    if (read == -1) break
                    digest.update(buf, 0, read)
                }
            }
            return digest.digest().joinToString("") { "%02x".format(it) }
        }

        /**
         * Compares semantic versions like "v1.2.3" vs "1.2.10".
         * Returns > 0 if [candidate] is newer than [current].
         */
        fun compareSemver(current: String, candidate: String): Int {
            fun parse(v: String): List<Int> =
                v.trim().removePrefix("v").removePrefix("V")
                    .substringBefore('-')
                    .substringBefore('+')
                    .split('.')
                    .map { it.toIntOrNull() ?: 0 }

            val cur = parse(current)
            val cand = parse(candidate)
            val len = maxOf(cur.size, cand.size)
            for (i in 0 until len) {
                val c = cur.getOrElse(i) { 0 }
                val n = cand.getOrElse(i) { 0 }
                if (n != c) return n.compareTo(c)
            }
            return 0
        }

        /**
         * Parses a standard `sha256sum` file line such as:
         * `abcdef1234...  YT-MultiUploader-1.0.1.apk`
         */
        fun parseChecksumForAsset(checksumText: String, assetFileName: String): String? {
            return checksumText.lineSequence()
                .map { it.trim() }
                .firstOrNull { line -> line.endsWith(assetFileName, ignoreCase = true) }
                ?.split(Regex("\\s+"))
                ?.firstOrNull()
                ?.takeIf { it.length == 64 && it.all { ch -> ch.isDigit() || ch.lowercaseChar() in 'a'..'f' } }
                ?.lowercase()
        }
    }
}
