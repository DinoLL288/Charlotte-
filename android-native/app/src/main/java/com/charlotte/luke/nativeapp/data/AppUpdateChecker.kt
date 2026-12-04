package com.charlotte.luke.nativeapp.data

import com.charlotte.luke.nativeapp.logic.RELEASES_URL
import com.charlotte.luke.nativeapp.logic.ReleaseCheckOutcome
import com.charlotte.luke.nativeapp.logic.UPDATE_CHECK_URL
import com.charlotte.luke.nativeapp.logic.UpdateCheckOutcome
import com.charlotte.luke.nativeapp.logic.isReleaseUpdateAvailable
import com.charlotte.luke.nativeapp.logic.isUpdateAvailable
import com.charlotte.luke.nativeapp.logic.parseBranchHead
import com.charlotte.luke.nativeapp.logic.parseReleases
import kotlinx.serialization.json.JsonArray
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.jsonObject
import okhttp3.OkHttpClient
import okhttp3.Request

/**
 * The in-app update checks. The app is sideloaded, so the branch-head
 * check only detects a newer build and prompts a pull + rebuild. The
 * release check goes further: when a newer `native-v*` GitHub release
 * exists, the app offers to download its APK and open the system
 * installer (see ReleaseDownloader + ApkInstaller). Both checks use
 * the public GitHub API (no auth; the repo is public) and compare
 * against this build — the branch check by the SHA baked in at build
 * time (BuildConfig.BUILD_COMMIT_SHA), the release check by
 * BuildConfig.VERSION_CODE. A failed check (offline, API limit) is
 * silent on launch and plain on a manual check — never an error the
 * user has to dismiss.
 */
class AppUpdateChecker {
    private val client = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(10, TimeUnit.SECONDS)
        .build()

    suspend fun check(currentSha: String): UpdateCheckOutcome = withContext(Dispatchers.IO) {
        if (currentSha.isBlank() || currentSha.equals("unknown", ignoreCase = true)) {
            return@withContext UpdateCheckOutcome.UnknownBuild
        }
        try {
            val request = Request.Builder()
                .url(UPDATE_CHECK_URL)
                .header("Accept", "application/vnd.github+json")
                .header("User-Agent", "Charlotte-Luke-App")
                .build()
            val response = client.newCall(request).execute()
            val body = response.body?.string().orEmpty()
            if (!response.isSuccessful) return@withContext UpdateCheckOutcome.Unreachable
            val (headSha, headDate) = runCatching {
                parseBranchHead(siteJson.parseToJsonElement(body).jsonObject)
            }.getOrNull() ?: return@withContext UpdateCheckOutcome.Unreachable
            if (isUpdateAvailable(currentSha, headSha)) {
                UpdateCheckOutcome.Available(headSha, headDate)
            } else {
                UpdateCheckOutcome.UpToDate
            }
        } catch (_: Exception) {
            UpdateCheckOutcome.Unreachable
        }
    }

    /**
     * The release check: the latest `native-v*` release on GitHub
     * against this build's versionCode. Releases are the source of
     * truth for installable updates — a newer release with an APK is
     * offered as a download; anything else falls back to the
     * branch-head check. A failed check (offline, API limit) is
     * Unreachable, never an error the user has to dismiss.
     */
    suspend fun checkRelease(currentVersionCode: Int): ReleaseCheckOutcome =
        withContext(Dispatchers.IO) {
            if (currentVersionCode < 1) return@withContext ReleaseCheckOutcome.UnknownBuild
            try {
                val request = Request.Builder()
                    .url(RELEASES_URL)
                    .header("Accept", "application/vnd.github+json")
                    .header("User-Agent", "Charlotte-Luke-App")
                    .build()
                val response = client.newCall(request).execute()
                val body = response.body?.string().orEmpty()
                if (!response.isSuccessful) return@withContext ReleaseCheckOutcome.Unreachable
                val releases = runCatching {
                    val element = siteJson.parseToJsonElement(body)
                    parseReleases(element as JsonArray)
                }.getOrNull() ?: return@withContext ReleaseCheckOutcome.Unreachable
                if (releases.isEmpty()) return@withContext ReleaseCheckOutcome.NoReleases
                val latest = releases.first()
                if (!isReleaseUpdateAvailable(currentVersionCode, latest.versionCode)) {
                    return@withContext ReleaseCheckOutcome.UpToDate
                }
                // Newer release, but no APK attached to it: an older
                // release with an APK is still installable.
                val withApk = releases.firstOrNull {
                    it.apk != null && isReleaseUpdateAvailable(currentVersionCode, it.versionCode)
                }
                if (withApk != null) return@withContext ReleaseCheckOutcome.Available(withApk)
                ReleaseCheckOutcome.AvailableNoApk(latest)
            } catch (_: Exception) {
                ReleaseCheckOutcome.Unreachable
            }
        }
}
