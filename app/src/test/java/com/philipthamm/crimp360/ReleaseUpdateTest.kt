package com.philipthamm.crimp360

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.URI

class ReleaseUpdateTest {
    @Test
    fun versionsAreOrderedNumericallyWithStableAfterBeta() {
        assertTrue(newerVersion("1.10.0", "1.9.9"))
        assertTrue(newerVersion("1.1.0", "1.0"))
        assertFalse(newerVersion("1.1.0", "1.1.0"))
        assertFalse(newerVersion("1.0.0", "1.1.0"))
        assertFalse(newerVersion("1.2.0-test", "1.1.0"))
        assertTrue(newerVersion("1.1.1-beta.10", "1.1.1-beta.9"))
        assertTrue(newerVersion("1.1.1-beta.1", "1.1.0"))
        assertTrue(newerVersion("1.1.1", "1.1.1-beta.10"))
        assertFalse(newerVersion("1.1.1-beta.10", "1.1.1"))
        assertFalse(newerVersion("1.1.1-beta.01", "1.1.0"))
    }

    @Test
    fun metadataRequiresAnExactPublicApkAndDigest() {
        val url = "$RELEASES/download/v1.1.0/Crimp360.apk"
        val digest = "sha256:" + "a".repeat(64)
        fun candidate(location: String = url, hash: String = digest, size: Long = 1024, preview: Boolean = false) =
            releaseAsset("v1.1.0", false, preview, "Crimp360.apk", location, size, hash, UpdateChannel.STABLE)
        assertNotNull(candidate())
        assertNull(candidate(location = "$url?unexpected=true"))
        assertNull(candidate(hash = ""))
        assertNull(candidate(size = 64L * 1024 * 1024))
        assertNull(candidate(preview = true))
    }

    @Test
    fun channelsUseReleaseVersionInsteadOfApiOrder() {
        fun release(version: String, preview: Boolean = false, draft: Boolean = false) = JSONObject()
            .put("tag_name", "v$version").put("prerelease", preview).put("draft", draft)
            .put("assets", JSONArray().put(JSONObject().put("name", "Crimp360.apk")
                .put("browser_download_url", "$RELEASES/download/v$version/Crimp360.apk")
                .put("size", 1024).put("digest", "sha256:" + "a".repeat(64))))
        val releases = JSONArray()
            .put(release("1.2.1-beta.9", preview = true))
            .put(release("1.2.1-beta.10", preview = true))
            .put(release("1.2.1-beta.11"))
            .put(release("1.2.1-beta.12", preview = true, draft = true))
            .put(release("1.2.0"))
        assertEquals("1.2.0", newestRelease(releases, UpdateChannel.STABLE)?.version)
        assertEquals("1.2.1-beta.10", newestRelease(releases, UpdateChannel.BETA)?.version)
        releases.put(release("1.2.1"))
        assertEquals("1.2.1", newestRelease(releases, UpdateChannel.BETA)?.version)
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
