package com.pocketledger

import com.pocketledger.data.Updater
import org.junit.Assert.*
import org.junit.Test

class UpdaterTest {
    @Test fun versionCompare() {
        assertTrue(Updater.compareVersions("0.1.3", "0.1.2") > 0)
        assertTrue(Updater.compareVersions("0.2.0", "0.1.9") > 0)
        assertTrue(Updater.compareVersions("1.0.0", "0.9.9") > 0)
        assertEquals(0, Updater.compareVersions("0.1.2", "0.1.2"))
        assertEquals(0, Updater.compareVersions("v0.1.2", "0.1.2"))
        assertTrue(Updater.compareVersions("0.1.2", "0.1.3") < 0)
        assertTrue(Updater.compareVersions("2.0", "0.1.2") > 0)
        assertFalse(Updater.isNewer("0.1.2", "0.1.2"))
        assertFalse(Updater.isNewer("0.1.1", "0.1.2"))
        assertTrue(Updater.isNewer("0.1.10", "0.1.2"))
    }

    private val fixture = """
        {
          "tag_name": "v0.1.3",
          "name": "PocketLedger 0.1.3",
          "body": "Bug fixes\nand polish.",
          "published_at": "2026-12-20T10:00:00Z",
          "assets": [
            {"name": "pocketledger-0.1.3.apk.sha256", "size": 90,
             "browser_download_url": "https://example.com/pocketledger-0.1.3.apk.sha256"},
            {"name": "pocketledger-0.1.3.apk", "size": 15123456,
             "browser_download_url": "https://example.com/pocketledger-0.1.3.apk"}
          ]
        }
    """.trimIndent()

    @Test fun parseReleasePicksApkAsset() {
        val r = Updater.parseRelease(fixture)!!
        assertEquals("0.1.3", r.version)
        assertEquals("v0.1.3", r.tag)
        assertEquals("pocketledger-0.1.3.apk", r.apkName)
        assertEquals("https://example.com/pocketledger-0.1.3.apk", r.apkUrl)
        assertEquals(15123456L, r.apkSizeBytes)
        assertTrue(r.notes.contains("Bug fixes"))
        assertEquals("2026-12-20T10:00:00Z", r.publishedAt)
    }

    @Test fun parseReleaseNoApkAndGarbage() {
        val noApk = Updater.parseRelease(
            """{"tag_name":"v0.1.3","body":"","assets":[]}"""
        )!!
        assertNull(noApk.apkUrl)
        assertNull(Updater.parseRelease("not json"))
        assertNull(Updater.parseRelease("""{"body":"no tag"}"""))
        assertNull(Updater.parseRelease(""))
    }
}
