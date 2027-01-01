package com.example

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class AppUpdaterTest {

    @Test
    fun `normalizes GitHub repo slugs and full URLs`() {
        assertEquals("rijaz/navbridge", AppUpdater.normalizeRepo("rijaz/navbridge"))
        assertEquals("rijaz/navbridge", AppUpdater.normalizeRepo("https://github.com/rijaz/navbridge/"))
        assertEquals("rijaz/navbridge", AppUpdater.normalizeRepo("https://github.com/rijaz/navbridge.git"))
        assertEquals("rijaz/navbridge", AppUpdater.normalizeRepo("github.com/rijaz/navbridge/releases"))
        assertNull(AppUpdater.normalizeRepo(""))
        assertNull(AppUpdater.normalizeRepo("onlyowner"))
        assertNull(AppUpdater.normalizeRepo("bad slug/repo"))
    }

    @Test
    fun `compares semantic versions accurately`() {
        assertTrue(AppUpdater.compareVersions("v1.0.12", "1.0.2") > 0)
        assertTrue(AppUpdater.compareVersions("1.0.1", "1.0") > 0)
        assertEquals(0, AppUpdater.compareVersions("v1.0.5", "1.0.5"))
        assertTrue(AppUpdater.compareVersions("1.0.3", "1.0.10") < 0)
    }

    @Test
    fun `parses GitHub release JSON and extracts APK asset`() {
        val sampleJson = """
            {
              "tag_name": "v1.0.14",
              "name": "v1.0.14",
              "html_url": "https://github.com/rijaz/navbridge/releases/tag/v1.0.14",
              "body": "Added lane guidance parsing.",
              "assets": [
                {
                  "name": "checksums.txt",
                  "browser_download_url": "https://github.com/rijaz/navbridge/releases/download/v1.0.14/checksums.txt",
                  "size": 128
                },
                {
                  "name": "navbridge 1.0.14.apk",
                  "browser_download_url": "https://github.com/rijaz/navbridge/releases/download/v1.0.14/navbridge%201.0.14.apk",
                  "size": 12582912
                }
              ]
            }
        """.trimIndent()

        val release = AppUpdater.parseReleaseJson(sampleJson)
        assertEquals("v1.0.14", release.tagName)
        assertEquals("1.0.14", release.versionName)
        assertEquals("navbridge 1.0.14.apk", release.apkName)
        assertEquals(12582912L, release.apkSizeBytes)
        assertEquals("12.0 MB", AppUpdater.formatBytes(release.apkSizeBytes))
        assertTrue(release.apkDownloadUrl!!.startsWith("https://"))
    }

    @Test
    fun `picks newest non-draft release with APK asset from releases array fallback`() {
        val releasesJson = """
            [
              {
                "tag_name": "v1.0.9",
                "draft": true,
                "prerelease": false,
                "assets": [
                  {
                    "name": "navbridge 1.0.9.apk",
                    "browser_download_url": "https://github.com/RJBinu/Navi-bridge/releases/download/v1.0.9/navbridge%201.0.9.apk",
                    "size": 1000
                  }
                ]
              },
              {
                "tag_name": "v1.0.8",
                "draft": false,
                "prerelease": true,
                "assets": []
              },
              {
                "tag_name": "v1.0.7",
                "draft": false,
                "prerelease": true,
                "assets": [
                  {
                    "name": "navbridge 1.0.7.apk",
                    "browser_download_url": "https://github.com/RJBinu/Navi-bridge/releases/download/v1.0.7/navbridge%201.0.7.apk",
                    "size": 2048
                  }
                ]
              }
            ]
        """.trimIndent()

        val selected = AppUpdater.parseLatestFromReleasesArray(releasesJson)
        assertEquals("v1.0.7", selected?.tagName)
        assertEquals("navbridge 1.0.7.apk", selected?.apkName)
    }
}
