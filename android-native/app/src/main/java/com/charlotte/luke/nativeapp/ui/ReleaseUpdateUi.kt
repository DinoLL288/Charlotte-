package com.charlotte.luke.nativeapp.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.charlotte.luke.nativeapp.data.DownloadState
import com.charlotte.luke.nativeapp.logic.ReleaseInfo
import com.charlotte.luke.nativeapp.logic.formatApkSize
import com.charlotte.luke.nativeapp.logic.formatShortDate
import com.charlotte.luke.nativeapp.ui.theme.SiteBlue
import com.charlotte.luke.nativeapp.ui.theme.SiteMuted

/**
 * The Download / Install controls for a release update, shared by the
 * Hub banner and the Profile "App updates" card so both stay the
 * same. The download itself runs in MainActivity (it owns the
 * context and the download state); this only renders the buttons.
 */
@Composable
fun ReleaseDownloadControls(
    release: ReleaseInfo,
    downloadState: DownloadState,
    onDownload: (ReleaseInfo) -> Unit,
    onInstall: () -> Unit,
    onOpenUnknownSources: () -> Unit,
) {
    val sizeText = release.apk?.size?.takeIf { it > 0 }?.let { " (${formatApkSize(it)})" }.orEmpty()
    val published = formatShortDate(release.publishedAt).takeIf { it.isNotBlank() }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            "Version ${release.tag} is ready${published?.let { " (published $it)" }.orEmpty()}.$sizeText",
            color = SiteMuted, fontSize = 13.sp,
        )
        when (val state = downloadState) {
            DownloadState.Idle -> {
                Button(
                    onClick = { onDownload(release) },
                    shape = RoundedCornerShape(999.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = SiteBlue),
                ) { Text("Download update") }
            }
            is DownloadState.Downloading -> {
                if (state.progress >= 0f) {
                    LinearProgressIndicator(
                        progress = { state.progress },
                        modifier = Modifier.fillMaxWidth(),
                        color = SiteBlue,
                    )
                    Text(
                        "Downloading… ${(state.progress * 100).toInt()}%",
                        color = SiteMuted, fontSize = 13.sp,
                    )
                } else {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth(), color = SiteBlue)
                    Text("Downloading…", color = SiteMuted, fontSize = 13.sp)
                }
            }
            is DownloadState.Downloaded -> {
                Text("Downloaded — tap Install to update.", color = SiteMuted, fontSize = 13.sp)
                Button(
                    onClick = onInstall,
                    shape = RoundedCornerShape(999.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = SiteBlue),
                ) { Text("Install update") }
            }
            is DownloadState.NeedsPermission -> {
                Text(
                    "To install, allow Charlotte & Luke to install unknown apps in Settings — then tap Install again.",
                    color = SiteMuted, fontSize = 13.sp,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = onInstall,
                        shape = RoundedCornerShape(999.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = SiteBlue),
                    ) { Text("Install update") }
                    TextButton(onClick = onOpenUnknownSources) { Text("Open Settings", color = SiteBlue) }
                }
            }
            is DownloadState.Failed -> {
                Text(state.message, color = SiteMuted, fontSize = 13.sp)
                Button(
                    onClick = { onDownload(release) },
                    shape = RoundedCornerShape(999.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = SiteBlue),
                ) { Text("Try again") }
            }
        }
    }
}
