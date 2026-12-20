package com.charlotte.luke.nativeapp.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.charlotte.luke.nativeapp.BuildConfig
import com.charlotte.luke.nativeapp.data.AppUpdateChecker
import com.charlotte.luke.nativeapp.data.BiometricAuth
import com.charlotte.luke.nativeapp.data.CharlotteRepository
import com.charlotte.luke.nativeapp.data.DownloadState
import com.charlotte.luke.nativeapp.data.Preferences
import com.charlotte.luke.nativeapp.data.SharedAccount
import com.charlotte.luke.nativeapp.logic.ReleaseCheckOutcome
import com.charlotte.luke.nativeapp.logic.ReleaseInfo
import com.charlotte.luke.nativeapp.logic.UpdateCheckOutcome
import com.charlotte.luke.nativeapp.logic.formatShortDate
import com.charlotte.luke.nativeapp.logic.shortSha
import com.charlotte.luke.nativeapp.ui.theme.SiteBlue
import com.charlotte.luke.nativeapp.ui.theme.SiteMuted
import com.charlotte.luke.nativeapp.ui.theme.SiteNavyHeading
import java.util.UUID
import kotlinx.coroutines.launch

/**
 * Settings (profile.html + functions/api/profile.js +
 * question-room-worker preferences): profile picture, couple theme
 * and accent, text size, comfort toggles, home page layout,
 * special-day reminder lead + time, our shared accounts, the YouTube
 * upload connection, and sign out. Preferences are saved per person
 * via /api/question-room {action: "preferences"}.
 *
 * Notes from the site: the theme choice only recolours the website
 * (the app keeps its own navy/gold look); browser notifications are
 * a website thing — in-app reminders stay on either way.
 */
@Composable
fun ProfileScreen(
    repository: CharlotteRepository,
    user: String,
    biometricAuth: BiometricAuth,
    updateChecker: AppUpdateChecker,
    onSignOut: () -> Unit,
    releaseAvailable: ReleaseInfo? = null,
    downloadState: DownloadState = DownloadState.Idle,
    onDownloadRelease: (ReleaseInfo) -> Unit = {},
    onInstallRelease: () -> Unit = {},
    onOpenUnknownSources: () -> Unit = {},
) {
    var loading by remember { mutableStateOf(true) }
    var status by remember { mutableStateOf<String?>(null) }
    var avatarUrl by remember { mutableStateOf<String?>(null) }
    var prefs by remember { mutableStateOf(Preferences()) }
    var accounts by remember { mutableStateOf<List<SharedAccount>>(emptyList()) }
    var youtubeClientId by remember { mutableStateOf("") }
    var updateStatus by remember { mutableStateOf<String?>(null) }
    var updateBusy by remember { mutableStateOf(false) }
    // The release found by a manual check (freshest); the launch
    // check's release (releaseAvailable) is the fallback.
    var checkedRelease by remember { mutableStateOf<ReleaseInfo?>(null) }
    var busy by remember { mutableStateOf(false) }
    var avatarBusy by remember { mutableStateOf(false) }
    var pickedBytes by remember { mutableStateOf<ByteArray?>(null) }
    var pickedType by remember { mutableStateOf("image/jpeg") }
    var pickedName by remember { mutableStateOf("avatar.jpg") }
    // Fingerprint unlock can only be turned off here — turning it on
    // needs the password, so that happens on the login screen after
    // a password sign-in.
    var biometricOn by remember { mutableStateOf(biometricAuth.isEnabled) }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current

    val avatarFallback =
        "https://ui-avatars.com/api/?name=$user&background=e8f6ff&color=2873a6&size=256"

    fun load() {
        loading = true
        scope.launch {
            repository.profileAvatarUrl(user).onSuccess { avatarUrl = it }
            repository.preferences(user).onSuccess { prefs = it }.onFailure { status = "Could not load settings." }
            repository.sharedAccounts().onSuccess { accounts = it }
            repository.youtubeClientId().onSuccess { youtubeClientId = it }
            loading = false
        }
    }

    LaunchedEffect(Unit) { load() }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
            if (bytes == null) {
                status = "Could not read that picture."
                return@launch
            }
            pickedBytes = bytes
            pickedType = context.contentResolver.getType(uri) ?: "image/jpeg"
            pickedName = uri.lastPathSegment?.substringAfterLast("/")?.takeIf { it.contains(".") } ?: "avatar.jpg"
            avatarUrl = uri.toString()
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item {
            Text("Settings", fontFamily = FontFamily.Serif, fontSize = 32.sp, color = SiteNavyHeading)
            Text("Signed in as $user", color = SiteMuted)
        }
        if (loading) {
            item { CircularProgressIndicator(color = SiteBlue) }
        } else {
            item {
                SiteCard {
                    SiteCardInner {
                        SiteSectionTitle("Profile picture")
                        androidx.compose.foundation.layout.Box(
                            modifier = Modifier.fillMaxWidth(),
                            contentAlignment = Alignment.Center,
                        ) {
                            AsyncImage(
                                model = avatarUrl ?: avatarFallback,
                                contentDescription = "$user's profile picture",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.size(120.dp).clip(CircleShape),
                            )
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Button(
                                onClick = { picker.launch("image/*") },
                                shape = RoundedCornerShape(999.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = SiteBlue),
                            ) { Text("Choose a picture") }
                            Button(
                                onClick = {
                                    val bytes = pickedBytes ?: run { status = "Select a picture first."; return@Button }
                                    avatarBusy = true
                                    scope.launch {
                                        repository.uploadAvatar(user, bytes, pickedType, pickedName)
                                            .onSuccess { url ->
                                                if (url != null) avatarUrl = url
                                                pickedBytes = null
                                                status = "Profile picture saved!"
                                            }
                                            .onFailure { status = it.message ?: "Could not save that picture." }
                                        avatarBusy = false
                                    }
                                },
                                enabled = !avatarBusy && pickedBytes != null,
                                shape = RoundedCornerShape(999.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = SiteBlue),
                            ) { Text(if (avatarBusy) "Saving…" else "Save picture") }
                        }
                    }
                }
            }
            item {
                SiteCard {
                    SiteCardInner {
                        SiteSectionTitle("Appearance")
                        ChoiceRow(
                            label = "Site theme",
                            options = listOf("blue" to "Quiet blue (softer)", "midnight" to "Blue dusk", "lavender" to "Lavender cloud", "sage" to "Soft sage", "sunset" to "Warm sunset"),
                            selected = prefs.theme,
                            onSelect = { prefs = prefs.copy(theme = it) },
                        )
                        OutlinedTextField(
                            value = prefs.accent, onValueChange = { prefs = prefs.copy(accent = it) },
                            label = { Text("Custom accent colour (#347fa3)") }, singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                            colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = SiteBlue, unfocusedBorderColor = Color(0xFFC3D1DA), focusedContainerColor = Color.White, unfocusedContainerColor = Color.White),
                            shape = RoundedCornerShape(12.dp),
                        )
                        ChoiceRow(
                            label = "Text size",
                            options = listOf("normal" to "Comfortable", "large" to "Larger text"),
                            selected = prefs.textSize,
                            onSelect = { prefs = prefs.copy(textSize = it) },
                        )
                        ChoiceRow(
                            label = "Home page layout",
                            options = listOf(
                                "calm" to "Calm list (default)",
                                "doors" to "Three doors",
                                "dyslexia-a" to "Layout A · One thing at a time",
                                "dyslexia-b" to "Layout B · Big buttons, big text",
                                "dyslexia-c" to "Layout C · Sections with breathing room",
                                "dyslexia-d" to "Layout D · Today view",
                                "dyslexia-e" to "Layout E · List with icons",
                            ),
                            selected = prefs.homeLayout,
                            onSelect = { prefs = prefs.copy(homeLayout = it) },
                        )
                        Text(
                            "The theme, accent and layout recolour the website — the app keeps its own navy and gold look.",
                            color = SiteMuted, fontSize = 13.sp,
                        )
                    }
                }
            }
            item {
                SiteCard {
                    SiteCardInner {
                        SiteSectionTitle("Comfort and accessibility")
                        ToggleRow("Reduce animations and movement", prefs.reducedMotion) { prefs = prefs.copy(reducedMotion = it) }
                        ToggleRow("Use a more compact layout", prefs.compactLayout) { prefs = prefs.copy(compactLayout = it) }
                        ToggleRow("Show the floating emoji reaction button", prefs.showReactions) { prefs = prefs.copy(showReactions = it) }
                        ToggleRow("Show when the other person is online", prefs.showPresence) { prefs = prefs.copy(showPresence = it) }
                        ToggleRow("Show scattered playful surprises around pages", prefs.playfulExtras) { prefs = prefs.copy(playfulExtras = it) }
                    }
                }
            }
            item {
                SiteCard {
                    SiteCardInner {
                        SiteSectionTitle("Special-day reminders")
                        Text(
                            "These reminders stay on. Charlotte's birthday is 9 March, Luke's is 21 July, and our anniversary is 26 October.",
                            color = SiteMuted, fontSize = 13.sp,
                        )
                        ChoiceRow(
                            label = "Send an extra heads-up",
                            options = listOf("0" to "On the day", "1" to "The day before and on the day", "3" to "3 days before and on the day", "7" to "1 week before and on the day", "14" to "2 weeks before and on the day"),
                            selected = prefs.reminderLeadDays.toString(),
                            onSelect = { prefs = prefs.copy(reminderLeadDays = it.toIntOrNull() ?: 1) },
                        )
                        OutlinedTextField(
                            value = prefs.reminderTime, onValueChange = { prefs = prefs.copy(reminderTime = it) },
                            label = { Text("Reminder time (09:00)") }, singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                            colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = SiteBlue, unfocusedBorderColor = Color(0xFFC3D1DA), focusedContainerColor = Color.White, unfocusedContainerColor = Color.White),
                            shape = RoundedCornerShape(12.dp),
                        )
                        Text(
                            "Browser notifications are a website thing — in-app reminders still appear.",
                            color = SiteMuted, fontSize = 13.sp,
                        )
                    }
                }
            }
            item {
                SiteCard {
                    SiteCardInner {
                        SiteSectionTitle("Our shared accounts")
                        Text(
                            "Keep our account names and profile links together. These notes don't change privacy settings, connect an upload service, or store passwords and login tokens.",
                            color = SiteMuted, fontSize = 13.sp,
                        )
                        if (accounts.isEmpty()) {
                            Text("No accounts saved yet.", color = SiteMuted)
                        }
                        accounts.forEachIndexed { index, account ->
                            AccountEditor(
                                account = account,
                                onChange = { updated ->
                                    accounts = accounts.toMutableList().also { it[index] = updated }
                                },
                                onRemove = {
                                    accounts = accounts.toMutableList().also { it.removeAt(index) }
                                },
                            )
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Button(
                                onClick = {
                                    accounts = accounts + SharedAccount(id = UUID.randomUUID().toString())
                                },
                                shape = RoundedCornerShape(999.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = SiteBlue),
                            ) { Text("Add an account") }
                            Button(
                                onClick = {
                                    busy = true
                                    scope.launch {
                                        repository.saveSharedAccounts(accounts)
                                            .onSuccess { accounts = it; status = "Our shared account details are saved." }
                                            .onFailure { status = it.message ?: "Could not save our accounts." }
                                        busy = false
                                    }
                                },
                                enabled = !busy,
                                shape = RoundedCornerShape(999.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = SiteBlue),
                            ) { Text("Save accounts") }
                        }
                    }
                }
            }
            item {
                SiteCard {
                    SiteCardInner {
                        SiteSectionTitle("YouTube upload connection")
                        Text(
                            "For uploads, save the Google OAuth web client ID here. We'll authorise YouTube in Google's own popup when we upload.",
                            color = SiteMuted, fontSize = 13.sp,
                        )
                        OutlinedTextField(
                            value = youtubeClientId, onValueChange = { youtubeClientId = it },
                            label = { Text("Google OAuth web client ID") }, singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                            colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = SiteBlue, unfocusedBorderColor = Color(0xFFC3D1DA), focusedContainerColor = Color.White, unfocusedContainerColor = Color.White),
                            shape = RoundedCornerShape(12.dp),
                        )
                        Button(
                            onClick = {
                                busy = true
                                scope.launch {
                                    repository.saveYoutubeClientId(youtubeClientId.trim())
                                        .onSuccess { youtubeClientId = it; status = if (it.isBlank()) "YouTube upload setup was cleared." else "YouTube upload setup is saved for both of us." }
                                        .onFailure { status = it.message ?: "Could not save YouTube setup." }
                                    busy = false
                                }
                            },
                            enabled = !busy,
                            shape = RoundedCornerShape(999.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = SiteBlue),
                        ) { Text("Save YouTube connection") }
                    }
                }
            }
            item {
                Button(
                    onClick = {
                        if (!Regex("^#[0-9a-fA-F]{6}$").matches(prefs.accent)) {
                            status = "Choose a valid accent colour, like #347fa3."
                            return@Button
                        }
                        if (!Regex("^([01]\\d|2[0-3]):[0-5]\\d$").matches(prefs.reminderTime)) {
                            status = "Choose a valid reminder time, like 09:00."
                            return@Button
                        }
                        busy = true
                        scope.launch {
                            repository.savePreferences(user, prefs)
                                .onSuccess { prefs = it; status = "Our settings are saved for this profile." }
                                .onFailure { status = it.message ?: "Could not save settings." }
                            busy = false
                        }
                    },
                    enabled = !busy,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(999.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = SiteBlue),
                ) { Text(if (busy) "Saving…" else "Save our settings") }
                if (status != null) Text(status!!, color = SiteMuted)
            }
            item {
                SiteCard {
                    SiteCardInner {
                        SiteSectionTitle("App updates")
                        Text(
                            "This build is version ${BuildConfig.VERSION_CODE} (${shortSha(BuildConfig.BUILD_COMMIT_SHA)}). Updates come as GitHub releases (native-vN): download one here and install it, or pull feature/android-native and rebuild in Android Studio (Ctrl+Shift+B).",
                            color = SiteMuted, fontSize = 13.sp,
                        )
                        val releaseToOffer = checkedRelease ?: releaseAvailable
                        if (releaseToOffer != null) {
                            ReleaseDownloadControls(
                                release = releaseToOffer,
                                downloadState = downloadState,
                                onDownload = onDownloadRelease,
                                onInstall = onInstallRelease,
                                onOpenUnknownSources = onOpenUnknownSources,
                            )
                        }
                        if (updateStatus != null) Text(updateStatus!!, color = SiteMuted, fontSize = 13.sp)
                        Button(
                            onClick = {
                                updateBusy = true
                                scope.launch {
                                    // Releases are the source of truth
                                    // for installable updates; when
                                    // none are published yet, fall
                                    // back to the branch-head check.
                                    when (val release = updateChecker.checkRelease(BuildConfig.VERSION_CODE)) {
                                        is ReleaseCheckOutcome.Available -> {
                                            checkedRelease = release.release
                                            updateStatus = null
                                        }
                                        is ReleaseCheckOutcome.AvailableNoApk -> {
                                            checkedRelease = null
                                            updateStatus = "Version ${release.release.tag} is published but has no APK attached yet. Pull feature/android-native and rebuild in Android Studio (Ctrl+Shift+B)."
                                        }
                                        ReleaseCheckOutcome.NoReleases -> {
                                            checkedRelease = null
                                            updateStatus = when (val result = updateChecker.check(BuildConfig.BUILD_COMMIT_SHA)) {
                                                is UpdateCheckOutcome.Available -> {
                                                    val whenBuilt = formatShortDate(result.headDate).takeIf { it.isNotBlank() } ?: shortSha(result.headSha)
                                                    "No releases are published yet. A newer build is ready on the branch (built $whenBuilt, ${shortSha(result.headSha)}) — pull feature/android-native and rebuild in Android Studio (Ctrl+Shift+B)."
                                                }
                                                UpdateCheckOutcome.UpToDate -> "No releases are published yet, and you're on the latest branch build."
                                                UpdateCheckOutcome.Unreachable -> "Could not reach GitHub. Try again when you're online."
                                                UpdateCheckOutcome.UnknownBuild -> "This build doesn't know its own version — rebuild it to enable update checks."
                                            }
                                        }
                                        ReleaseCheckOutcome.UpToDate -> {
                                            checkedRelease = null
                                            updateStatus = "You're on the latest version."
                                        }
                                        ReleaseCheckOutcome.Unreachable -> {
                                            checkedRelease = null
                                            updateStatus = "Could not reach GitHub. Try again when you're online."
                                        }
                                        ReleaseCheckOutcome.UnknownBuild -> {
                                            checkedRelease = null
                                            updateStatus = "This build doesn't know its own version — rebuild it to enable update checks."
                                        }
                                    }
                                    updateBusy = false
                                }
                            },
                            enabled = !updateBusy,
                            shape = RoundedCornerShape(999.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = SiteBlue),
                        ) { Text(if (updateBusy) "Checking…" else "Check for updates") }
                    }
                }
            }
            item {
                SiteCard {
                    SiteCardInner {
                        SiteSectionTitle("Fingerprint unlock")
                        if (biometricOn) {
                            Text(
                                "On for ${biometricAuth.storedUser ?: user} — your fingerprint or face signs you in when the session runs out.",
                                color = SiteMuted,
                                fontSize = 13.sp,
                            )
                            Button(
                                onClick = {
                                    scope.launch {
                                        biometricAuth.disable()
                                        biometricOn = false
                                        status = "Fingerprint unlock is off."
                                    }
                                },
                                shape = RoundedCornerShape(999.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = Color.White, contentColor = SiteBlue),
                            ) { Text("Turn off") }
                        } else {
                            Text(
                                "Off — sign out and sign in with your password to set it up.",
                                color = SiteMuted,
                                fontSize = 13.sp,
                            )
                        }
                    }
                }
            }
            item {
                SiteSectionTitle("Account")
                Button(
                    onClick = {
                        scope.launch {
                            repository.logoutRemote()
                            repository.signOut()
                            onSignOut()
                        }
                    },
                    shape = RoundedCornerShape(999.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = Color.White, contentColor = SiteBlue),
                ) { Text("Logout") }
                Spacer(Modifier.height(20.dp))
            }
        }
    }
}

@Composable
private fun ChoiceRow(
    label: String,
    options: List<Pair<String, String>>,
    selected: String,
    onSelect: (String) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    val selectedLabel = options.firstOrNull { it.first == selected }?.second ?: selected
    Column {
        Text(label, color = SiteNavyHeading, fontWeight = FontWeight.Bold, fontSize = 14.sp)
        androidx.compose.foundation.layout.Box(
            modifier = Modifier.fillMaxWidth().clickable { expanded = true },
        ) {
            OutlinedTextField(
                value = selectedLabel, onValueChange = {},
                enabled = false, singleLine = true,
                modifier = Modifier.fillMaxWidth(),
                colors = OutlinedTextFieldDefaults.colors(
                    disabledBorderColor = Color(0xFFC3D1DA),
                    disabledContainerColor = Color.White,
                    disabledTextColor = SiteNavyHeading,
                ),
                shape = RoundedCornerShape(12.dp),
            )
            DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                options.forEach { (value, optionLabel) ->
                    DropdownMenuItem(
                        text = { Text(optionLabel) },
                        onClick = { onSelect(value); expanded = false },
                    )
                }
            }
        }
    }
}

@Composable
private fun ToggleRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(label, color = SiteNavyHeading, fontSize = 14.sp, modifier = Modifier.weight(1f))
        Switch(
            checked = checked, onCheckedChange = onChange,
            colors = SwitchDefaults.colors(checkedThumbColor = Color.White, checkedTrackColor = SiteBlue),
        )
    }
}

@Composable
private fun AccountEditor(
    account: SharedAccount,
    onChange: (SharedAccount) -> Unit,
    onRemove: () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        AccountField("Account name", "TikTok", account.name) { onChange(account.copy(name = it)) }
        AccountField("Platform", "TikTok, YouTube…", account.platform) { onChange(account.copy(platform = it)) }
        AccountField("Username or handle", "@name", account.handle) { onChange(account.copy(handle = it)) }
        AccountField("Profile link", "https://…", account.profileUrl) { onChange(account.copy(profileUrl = it)) }
        AccountField("Privacy note", "Public / private videos", account.visibility) { onChange(account.copy(visibility = it)) }
        AccountField("Note (optional)", "Anything we should remember", account.note) { onChange(account.copy(note = it)) }
        if (account.updatedBy.isNotBlank()) {
            Text("Last updated by ${account.updatedBy}", color = SiteMuted, fontSize = 12.sp)
        }
        TextButton(onClick = onRemove) { Text("Remove", color = Color(0xFF8A5238)) }
    }
}

@Composable
private fun AccountField(label: String, placeholder: String, value: String, onChange: (String) -> Unit) {
    OutlinedTextField(
        value = value, onValueChange = onChange,
        label = { Text(label) }, placeholder = { Text(placeholder) }, singleLine = true,
        modifier = Modifier.fillMaxWidth(),
        colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = SiteBlue, unfocusedBorderColor = Color(0xFFC3D1DA), focusedContainerColor = Color.White, unfocusedContainerColor = Color.White),
        shape = RoundedCornerShape(12.dp),
    )
}
