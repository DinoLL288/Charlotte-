package com.charlotte.luke.nativeapp.data

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import java.io.File

/**
 * Opens a downloaded release APK in the system installer. Android 8+
 * only lets an app install APKs when the user has allowed "Install
 * unknown apps" for it, so the app checks first and, when it is not
 * allowed, sends Luke to that exact setting instead of failing
 * silently — the setting page is opened, the download stays ready,
 * and the Install button works once he comes back.
 *
 * Nothing here downloads anything: the file must already exist (see
 * ReleaseDownloader), and the installer only ever opens a file this
 * app downloaded from our own releases.
 */

/** True when the system will let this app start an APK install. */
fun canInstallUnknownApps(context: Context): Boolean {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return true
    return runCatching { context.packageManager.canRequestPackageInstalls() }
        .getOrDefault(false)
}

/** Opens the "Install unknown apps" setting page for this app. */
fun openUnknownSourcesSettings(context: Context) {
    runCatching {
        val intent = Intent(
            Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
            Uri.parse("package:${context.packageName}"),
        ).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
        context.startActivity(intent)
    }
}

/**
 * Starts the system installer for [file]. Returns false when no app
 * can handle the install (which should not happen on a normal phone)
 * — the caller shows a plain message instead.
 */
fun installApk(context: Context, file: File): Boolean = runCatching {
    val uri = FileProvider.getUriForFile(
        context,
        "${context.packageName}.fileprovider",
        file,
    )
    val intent = Intent(Intent.ACTION_VIEW).apply {
        setDataAndType(uri, "application/vnd.android.package-archive")
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    context.startActivity(intent)
    true
}.getOrDefault(false)
