package com.charlotte.luke.nativeapp.data

import android.content.Context
import com.charlotte.luke.nativeapp.logic.ReleaseInfo
import com.charlotte.luke.nativeapp.logic.isReleaseDownloadUrl
import java.io.File
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request

/** The state of a release APK download. */
sealed interface DownloadState {
    /** Nothing downloading. */
    data object Idle : DownloadState

    /** Downloading; progress is 0..1, or -1 when the size is unknown. */
    data class Downloading(val progress: Float) : DownloadState

    /** Downloaded and ready to install. */
    data class Downloaded(val file: File, val release: ReleaseInfo) : DownloadState

    /** Downloaded, but the system won't install yet — "Install unknown
     * apps" is off for this app. The file stays ready; the user opens
     * the setting, then taps Install again. */
    data class NeedsPermission(val file: File, val release: ReleaseInfo) : DownloadState

    /** The download failed; the message is shown as-is. */
    data class Failed(val message: String) : DownloadState
}

/**
 * Downloads a release APK into the app's private files dir
 * (`files/updates/app-release-<tag>.apk`) — never a shared folder,
 * so no other app can read or replace it. Only ever downloads from a
 * `native-v*` release asset on this repo (see
 * [isReleaseDownloadUrl]): any other URL is refused outright.
 * A file already downloaded for the same tag at the expected size is
 * reused instead of downloading again.
 */
class ReleaseDownloader(
    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .build(),
) {
    fun updateFile(context: Context, release: ReleaseInfo): File {
        val dir = File(context.filesDir, "updates").apply { mkdirs() }
        return File(dir, "app-release-${release.tag}.apk")
    }

    /**
     * Downloads [release]'s APK, reporting progress 0..1 (-1 while the
     * total size is still unknown). Returns the file on success, or
     * throws [IOException] with a plain message on failure; a partial
     * file is deleted so a later retry starts clean.
     */
    suspend fun download(
        context: Context,
        release: ReleaseInfo,
        onProgress: (Float) -> Unit,
    ): File = withContext(Dispatchers.IO) {
        val asset = release.apk
            ?: throw IOException("That release has no APK attached yet.")
        val url = asset.downloadUrl
        if (!url.isReleaseDownloadUrl()) {
            throw IOException("That download does not come from our releases.")
        }
        val file = updateFile(context, release)
        if (file.exists() && asset.size > 0 && file.length() == asset.size) {
            onProgress(1f)
            return@withContext file
        }
        val request = Request.Builder()
            .url(url)
            .header("Accept", "application/octet-stream")
            .header("User-Agent", "Charlotte-Luke-App")
            .build()
        try {
            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    throw IOException("GitHub said no (HTTP ${response.code}). Try again when you're online.")
                }
                val body = response.body ?: throw IOException("GitHub sent an empty download.")
                val total = body.contentLength().takeIf { it > 0 } ?: asset.size.takeIf { it > 0 } ?: -1L
                var written = 0L
                onProgress(if (total > 0) 0f else -1f)
                file.outputStream().use { out ->
                    val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                    var read: Int
                    val stream = body.byteStream()
                    while (stream.read(buffer).also { read = it } != -1) {
                        out.write(buffer, 0, read)
                        written += read
                        if (total > 0) onProgress((written.toFloat() / total).coerceIn(0f, 1f))
                    }
                    out.flush()
                }
                if (total > 0 && written != total) {
                    throw IOException("The download stopped part-way. Try again.")
                }
                onProgress(1f)
                file
            }
        } catch (e: IOException) {
            file.delete()
            throw e
        } catch (e: Exception) {
            file.delete()
            throw IOException("The download failed. Try again when you're online.")
        }
    }
}
