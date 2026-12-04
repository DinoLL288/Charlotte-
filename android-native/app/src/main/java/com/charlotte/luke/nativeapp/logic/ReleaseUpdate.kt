package com.charlotte.luke.nativeapp.logic

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

// Updates via GitHub releases. The app is sideloaded (built on Luke's
// Windows PC, not on Google Play), so there is no Play in-app update.
// Instead, a published release is the installable update: the app
// checks the releases on this repo, and when a newer one exists it
// offers a Download button that fetches the APK and opens the system
// installer. See android-native/README.md ("Updates via GitHub
// releases") for the convention Luke follows when publishing.
//
// Release convention: tags `native-v<versionCode>` (e.g. `native-v3`),
// one `.apk` asset per release (the signed release APK). The older
// `android-v1.0` / `android-v1.1` / `android-v1.2` tags belong to the
// Capacitor app and are never offered to this app.

const val RELEASES_URL =
    "https://api.github.com/repos/$UPDATE_CHECK_REPO/releases"
const val RELEASE_TAG_PREFIX = "native-v"

/** What the release check found. */
sealed interface ReleaseCheckOutcome {
    /** A newer release with an APK attached, ready to download. */
    data class Available(val release: ReleaseInfo) : ReleaseCheckOutcome

    /** A newer release exists, but it has no APK attached yet. */
    data class AvailableNoApk(val release: ReleaseInfo) : ReleaseCheckOutcome

    /** The newest native-v release is this build or older. */
    data object UpToDate : ReleaseCheckOutcome

    /** No `native-v*` release has been published yet. */
    data object NoReleases : ReleaseCheckOutcome

    /** GitHub could not be reached (offline, or the API said no). */
    data object Unreachable : ReleaseCheckOutcome

    /** This build does not know its own version code. */
    data object UnknownBuild : ReleaseCheckOutcome
}

/** One asset on a GitHub release. */
data class ReleaseAsset(
    val name: String,
    val downloadUrl: String,
    val size: Long,
)

/** One GitHub release, reduced to what the update check needs. */
data class ReleaseInfo(
    val tag: String,
    val versionCode: Int,
    val name: String,
    val publishedAt: String,
    val apk: ReleaseAsset?,
)

/**
 * The versionCode from a release tag, or null when the tag is not a
 * native-app release tag: `native-v3` → 3; anything else (including
 * the Capacitor app's `android-v1.2`) → null. Tags are exactly
 * `native-v` followed by a positive integer — no dots, no suffixes.
 */
fun parseReleaseVersionCode(tag: String): Int? {
    if (!tag.startsWith(RELEASE_TAG_PREFIX)) return null
    val number = tag.removePrefix(RELEASE_TAG_PREFIX)
    if (number.isEmpty() || !number.all { it.isDigit() }) return null
    val code = number.toIntOrNull() ?: return null
    return code.takeIf { it >= 1 }
}

/** True when the release is newer than the installed build. */
fun isReleaseUpdateAvailable(currentVersionCode: Int, releaseVersionCode: Int): Boolean {
    if (currentVersionCode < 1) return false
    return releaseVersionCode > currentVersionCode
}

/**
 * The APK asset of a release: the asset named `app-release.apk` when
 * there is one, otherwise the first `.apk` asset. Null when the
 * release has no APK at all. Only assets whose download URL is a
 * release download on this repo count — never any other host.
 */
fun pickReleaseApk(assets: List<ReleaseAsset>): ReleaseAsset? {
    val ours = assets.filter { it.downloadUrl.isReleaseDownloadUrl() }
    return ours.firstOrNull { it.name == "app-release.apk" }
        ?: ours.firstOrNull { it.name.endsWith(".apk", ignoreCase = true) }
}

/**
 * True when a URL is a GitHub release download for this repo
 * (`https://github.com/DinoLL288/Charlotte-/releases/download/...`).
 * The app never downloads an update from anywhere else.
 */
fun String.isReleaseDownloadUrl(): Boolean {
    val prefix = "https://github.com/$UPDATE_CHECK_REPO/releases/download/"
    return startsWith(prefix) && length > prefix.length
}

private fun parseReleaseObject(json: JsonObject): ReleaseInfo? {
    if (json["draft"]?.jsonPrimitive?.content == "true") return null
    if (json["prerelease"]?.jsonPrimitive?.content == "true") return null
    val tag = json["tag_name"]?.jsonPrimitive?.content.orEmpty()
    val versionCode = parseReleaseVersionCode(tag) ?: return null
    val assets = json["assets"]?.jsonArray.orEmpty().mapNotNull { element ->
        val asset = element.jsonObject
        val name = asset["name"]?.jsonPrimitive?.content.orEmpty()
        val url = asset["browser_download_url"]?.jsonPrimitive?.content.orEmpty()
        val size = asset["size"]?.jsonPrimitive?.content?.toLongOrNull() ?: 0L
        if (name.isBlank() || url.isBlank()) null else ReleaseAsset(name, url, size)
    }
    return ReleaseInfo(
        tag = tag,
        versionCode = versionCode,
        name = json["name"]?.jsonPrimitive?.content.orEmpty().ifBlank { tag },
        publishedAt = json["published_at"]?.jsonPrimitive?.content.orEmpty(),
        apk = pickReleaseApk(assets),
    )
}

/**
 * Every installable release in a GitHub releases API response, newest
 * first (the API already returns them that way): drafts, prereleases
 * and tags that are not `native-v*` are skipped. An empty list means
 * no native-app release has been published yet.
 */
fun parseReleases(json: JsonArray): List<ReleaseInfo> =
    json.mapNotNull { element ->
        runCatching { parseReleaseObject(element.jsonObject) }.getOrNull()
    }

/** "12.0 MB" / "830 KB" / "512 B" for an APK size. */
fun formatApkSize(bytes: Long): String {
    if (bytes < 1024) return "$bytes B"
    if (bytes < 1024 * 1024) return "${bytes / 1024} KB"
    val mb = bytes / (1024.0 * 1024.0)
    val rounded = (mb * 10).toLong() / 10.0
    return "$rounded MB"
}
