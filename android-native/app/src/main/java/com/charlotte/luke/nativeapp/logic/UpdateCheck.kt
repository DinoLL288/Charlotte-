package com.charlotte.luke.nativeapp.logic

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

// In-app update check. The app is sideloaded (built on Luke's Windows
// PC, not on Google Play), so there is no Play in-app update and no
// hosted APK to download — the check can only detect a newer build and
// prompt, never install. Every push is a new version, so the check
// compares commit SHAs, not version numbers (versionCode 2,
// versionName "1.0" stay put).

const val UPDATE_CHECK_REPO = "DinoLL288/Charlotte-"
const val UPDATE_CHECK_BRANCH = "feature/android-native"
const val UPDATE_CHECK_URL =
    "https://api.github.com/repos/$UPDATE_CHECK_REPO/branches/$UPDATE_CHECK_BRANCH"

/** What the update check found. */
sealed interface UpdateCheckOutcome {
    /** The embedded build SHA matches the branch head. */
    data object UpToDate : UpdateCheckOutcome

    /** The branch head moved on: its SHA and committer date. */
    data class Available(val headSha: String, val headDate: String) : UpdateCheckOutcome

    /** GitHub could not be reached (offline, or the API said no). */
    data object Unreachable : UpdateCheckOutcome

    /** This build does not know its own SHA (built without git). */
    data object UnknownBuild : UpdateCheckOutcome
}

/** True when the branch head is a different commit than this build. */
fun isUpdateAvailable(currentSha: String, headSha: String): Boolean {
    if (currentSha.isBlank() || currentSha.equals("unknown", ignoreCase = true)) return false
    if (headSha.isBlank()) return false
        // The build embeds a short SHA (`git rev-parse --short HEAD`) while the
    // GitHub API returns the full 40-char SHA, so compare by prefix.
    val a = currentSha.trim().lowercase()
    val b = headSha.trim().lowercase()
    return !(a == b || b.startsWith(a) || a.startsWith(b))
}

/** "979ecd5" from a full SHA. */
fun shortSha(sha: String): String = sha.take(7)

/**
 * The branch head from a GitHub branch API response:
 * {commit: {sha, commit: {committer: {date}}}}.
 * Returns (sha, date) — the date may be blank when GitHub omits it —
 * or null when the shape is not a branch response at all.
 */
fun parseBranchHead(json: JsonObject): Pair<String, String>? {
    val commit = json["commit"]?.jsonObject ?: return null
    val sha = commit["sha"]?.jsonPrimitive?.content?.takeIf { it.isNotBlank() } ?: return null
    val date = commit["commit"]?.jsonObject
        ?.get("committer")?.jsonObject
        ?.get("date")?.jsonPrimitive?.content.orEmpty()
    return sha to date
}
