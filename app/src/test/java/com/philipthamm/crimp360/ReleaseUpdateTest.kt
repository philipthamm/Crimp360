package com.philipthamm.crimp360

import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.URI

class ReleaseUpdateTest {
    @Test
    fun onlyNewStableVersionsAreDownloaded() {
        assertTrue(newerVersion("1.10.0", "1.9.9"))
        assertTrue(newerVersion("1.1.0", "1.0"))
        assertFalse(newerVersion("1.1.0", "1.1.0"))
        assertFalse(newerVersion("1.0.0", "1.1.0"))
        assertFalse(newerVersion("1.2.0-test", "1.1.0"))
    }

    @Test
    fun metadataRequiresAnExactPublicApkAndDigest() {
        val url = "$RELEASES/download/v1.1.0/Crimp360.apk"
        val digest = "sha256:" + "a".repeat(64)
        fun candidate(location: String = url, hash: String = digest, size: Long = 1024, preview: Boolean = false) =
            releaseAsset("v1.1.0", false, preview, "Crimp360.apk", location, size, hash)
        assertNotNull(candidate())
        assertNull(candidate(location = "$url?unexpected=true"))
        assertNull(candidate(hash = ""))
        assertNull(candidate(size = 64L * 1024 * 1024))
        assertNull(candidate(preview = true))
    }

    @Test
    fun onlyExpectedHttpsDownloadHostsCanRedirect() {
        assertTrue(trustedDownloadRedirect(URI("https://release-assets.githubusercontent.com/path?q=1")))
        assertFalse(trustedDownloadRedirect(URI("http://release-assets.githubusercontent.com/path")))
        assertFalse(trustedDownloadRedirect(URI("https://release-assets.githubusercontent.com.example/path")))
        assertFalse(trustedDownloadRedirect(URI("https://release-assets.githubusercontent.com:8443/path")))
        assertFalse(trustedDownloadRedirect(URI("https://account@objects.githubusercontent.com/path")))
    }
    @Test
    fun payloadMustMatchThePublishedSizeAndDigest() {
        val content = "test".toByteArray()
        val known = ReleaseUpdate("1.1.0", URI("$RELEASES/download/v1.1.0/Crimp360.apk"), 4,
            "9f86d081884c7d659a2feaa0c55ad015a3bf4f1b2b0b822cd15d6c15b0f00a08")
        val output = java.io.ByteArrayOutputStream()
        copyVerifiedApk(content.inputStream(), output, known) { true }
        org.junit.Assert.assertArrayEquals(content, output.toByteArray())
        for (invalid in listOf("fail", "shorter", "t")) {
            assertTrue(runCatching {
                copyVerifiedApk(invalid.byteInputStream(), java.io.ByteArrayOutputStream(), known) { true }
            }.isFailure)
        }
        assertTrue(runCatching {
            copyVerifiedApk(content.inputStream(), java.io.ByteArrayOutputStream(), known) { false }
        }.isFailure)
    }
}
