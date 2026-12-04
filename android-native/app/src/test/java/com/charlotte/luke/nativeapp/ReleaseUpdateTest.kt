package com.charlotte.luke.nativeapp

import com.charlotte.luke.nativeapp.data.siteJson
import com.charlotte.luke.nativeapp.logic.ReleaseAsset
import com.charlotte.luke.nativeapp.logic.formatApkSize
import com.charlotte.luke.nativeapp.logic.isReleaseDownloadUrl
import com.charlotte.luke.nativeapp.logic.isReleaseUpdateAvailable
import com.charlotte.luke.nativeapp.logic.parseReleaseVersionCode
import com.charlotte.luke.nativeapp.logic.parseReleases
import com.charlotte.luke.nativeapp.logic.pickReleaseApk
import kotlinx.serialization.json.JsonArray
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ReleaseUpdateTest {

    @Test
    fun tagParsingOnlyAcceptsNativeV() {
        assertEquals(3, parseReleaseVersionCode("native-v3"))
        assertEquals(12, parseReleaseVersionCode("native-v12"))
        assertEquals(1, parseReleaseVersionCode("native-v01"))
        assertNull(parseReleaseVersionCode("android-v1.2"))
        assertNull(parseReleaseVersionCode("android-v1.0"))
        assertNull(parseReleaseVersionCode("v3"))
        assertNull(parseReleaseVersionCode("native-v"))
        assertNull(parseReleaseVersionCode("native-v3.1"))
        assertNull(parseReleaseVersionCode("native-v0"))
        assertNull(parseReleaseVersionCode(""))
        assertNull(parseReleaseVersionCode("native-v3-beta"))
    }

    @Test
    fun releaseIsAnUpdateOnlyWhenNewer() {
        assertTrue(isReleaseUpdateAvailable(2, 3))
        assertFalse(isReleaseUpdateAvailable(3, 3))
        assertFalse(isReleaseUpdateAvailable(3, 2))
        assertFalse(isReleaseUpdateAvailable(0, 3))
    }

    @Test
    fun downloadUrlMustBeOurOwnRelease() {
        assertTrue(
            "https://github.com/DinoLL288/Charlotte-/releases/download/native-v3/app-release.apk"
                .isReleaseDownloadUrl(),
        )
        assertFalse("https://example.com/app-release.apk".isReleaseDownloadUrl())
        assertFalse("https://github.com/DinoLL288/Charlotte-/releases/tag/native-v3".isReleaseDownloadUrl())
        assertFalse("https://github.com/other/repo/releases/download/native-v3/app-release.apk".isReleaseDownloadUrl())
        assertFalse("".isReleaseDownloadUrl())
    }

    @Test
    fun apkPickingPrefersAppReleaseApk() {
        val apk = ReleaseAsset(
            "app-release.apk",
            "https://github.com/DinoLL288/Charlotte-/releases/download/native-v3/app-release.apk",
            12_582_912,
        )
        val other = ReleaseAsset(
            "app-debug.apk",
            "https://github.com/DinoLL288/Charlotte-/releases/download/native-v3/app-debug.apk",
            9_000_000,
        )
        val foreign = ReleaseAsset(
            "app-release.apk",
            "https://example.com/app-release.apk",
            1,
        )
        assertEquals(apk, pickReleaseApk(listOf(other, apk)))
        assertEquals(other, pickReleaseApk(listOf(other)))
        assertNull(pickReleaseApk(listOf(foreign)))
        assertNull(pickReleaseApk(emptyList()))
    }

    private fun releasesJson(): JsonArray = siteJson.parseToJsonElement(
        """[
          {"tag_name":"native-v4","draft":true,"prerelease":false,"name":"native-v4","published_at":"2026-12-05T10:00:00Z","assets":[{"name":"app-release.apk","browser_download_url":"https://github.com/DinoLL288/Charlotte-/releases/download/native-v4/app-release.apk","size":13000000}]},
          {"tag_name":"native-v3","draft":false,"prerelease":false,"name":"native-v3","published_at":"2026-12-04T10:00:00Z","assets":[{"name":"app-release.apk","browser_download_url":"https://github.com/DinoLL288/Charlotte-/releases/download/native-v3/app-release.apk","size":12582912}]},
          {"tag_name":"native-v3-rc1","draft":false,"prerelease":true,"name":"rc","published_at":"2026-12-04T09:00:00Z","assets":[]},
          {"tag_name":"android-v1.2","draft":false,"prerelease":false,"name":"android-v1.2","published_at":"2026-12-03T10:00:00Z","assets":[{"name":"app-release.apk","browser_download_url":"https://github.com/DinoLL288/Charlotte-/releases/download/android-v1.2/app-release.apk","size":11000000}]},
          {"tag_name":"native-v2","draft":false,"prerelease":false,"name":"native-v2","published_at":"2026-12-03T08:00:00Z","assets":[]}
        ]""",
    ) as JsonArray

    @Test
    fun releaseSelectionSkipsDraftsPrereleasesAndOtherApps() {
        val releases = parseReleases(releasesJson())
        // Draft v4, prerelease v3-rc1 and the Capacitor app's
        // android-v1.2 are all skipped; v3 (with APK) is newest, then
        // v2 (no APK attached).
        assertEquals(listOf("native-v3", "native-v2"), releases.map { it.tag })
        assertEquals(3, releases[0].versionCode)
        assertEquals("app-release.apk", releases[0].apk?.name)
        assertEquals(12_582_912L, releases[0].apk?.size)
        assertNull(releases[1].apk)
    }

    @Test
    fun emptyReleaseListMeansNoReleases() {
        assertTrue(parseReleases(siteJson.parseToJsonElement("[]") as JsonArray).isEmpty())
    }

    @Test
    fun apkSizeFormatsPlainly() {
        assertEquals("512 B", formatApkSize(512))
        assertEquals("1 KB", formatApkSize(1536))
        assertEquals("830 KB", formatApkSize(850_000))
        assertEquals("12.0 MB", formatApkSize(12_582_912))
    }
}
