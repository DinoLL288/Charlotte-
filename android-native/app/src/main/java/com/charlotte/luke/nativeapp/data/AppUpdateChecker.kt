package com.charlotte.luke.nativeapp.data

import com.charlotte.luke.nativeapp.logic.UPDATE_CHECK_URL
import com.charlotte.luke.nativeapp.logic.UpdateCheckOutcome
import com.charlotte.luke.nativeapp.logic.isUpdateAvailable
import com.charlotte.luke.nativeapp.logic.parseBranchHead
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.jsonObject
import okhttp3.OkHttpClient
import okhttp3.Request

/**
 * The in-app update check. The app is sideloaded, so this only
 * detects a newer build and prompts — it never downloads or installs
 * anything. The branch head comes from the public GitHub API (no
 * auth; the repo is public), compared with the SHA baked into this
 * build at build time (BuildConfig.BUILD_COMMIT_SHA). A failed check
 * (offline, API limit) is silent on launch and plain on a manual
 * check — never an error the user has to dismiss.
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
}
