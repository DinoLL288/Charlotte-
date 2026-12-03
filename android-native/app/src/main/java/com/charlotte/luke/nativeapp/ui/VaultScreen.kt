package com.charlotte.luke.nativeapp.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.charlotte.luke.nativeapp.data.CharlotteRepository
import com.charlotte.luke.nativeapp.data.VaultAutoLock
import com.charlotte.luke.nativeapp.data.siteJson
import com.charlotte.luke.nativeapp.logic.VAULT_MAX_CIPHERTEXT
import com.charlotte.luke.nativeapp.logic.VaultBlob
import com.charlotte.luke.nativeapp.logic.VaultEntry
import com.charlotte.luke.nativeapp.logic.vaultCleanEntry
import com.charlotte.luke.nativeapp.logic.vaultGeneratePassword
import com.charlotte.luke.nativeapp.logic.vaultSeal
import com.charlotte.luke.nativeapp.logic.vaultStrengthLabel
import com.charlotte.luke.nativeapp.logic.vaultUnseal
import com.charlotte.luke.nativeapp.ui.theme.SiteBlue
import com.charlotte.luke.nativeapp.ui.theme.SiteMuted
import com.charlotte.luke.nativeapp.ui.theme.SiteNavyHeading
import java.time.Instant
import java.util.UUID
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

/**
 * Our little safe (vault.html + assets/js/vault.js +
 * functions/api/vault.js).
 *
 * The passphrase and the derived key only ever live in this screen's
 * memory. Everything is encrypted here with AES-GCM (PBKDF2-SHA256,
 * 310,000 iterations) before it is sent to the site, so the server
 * stores an opaque box and nothing readable — the same blob shape the
 * website writes. Setup when there is no safe yet, unlock with the
 * shared passphrase, and it locks itself after 5 idle minutes, like
 * the site — and the moment the app goes to the background, which the
 * site never needed to do. Entries are shared logins: title, username, password,
 * notes, with search, copy, reveal, edit, remove, change passphrase
 * and erase.
 */
@Composable
fun VaultScreen(repository: CharlotteRepository) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var phase by remember { mutableStateOf(VaultPhase.LOADING) }
    var blob by remember { mutableStateOf<VaultBlob?>(null) }
    var entries by remember { mutableStateOf<List<VaultEntry>>(emptyList()) }
    var status by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var query by remember { mutableStateOf("") }
    var revealed by remember { mutableStateOf<Set<String>>(emptySet()) }
    var idleTick by remember { mutableStateOf(0) }

    // Setup / unlock / change-passphrase fields.
    var setupPass by remember { mutableStateOf("") }
    var setupConfirm by remember { mutableStateOf("") }
    var unlockPass by remember { mutableStateOf("") }
    var newPass by remember { mutableStateOf("") }
    var newConfirm by remember { mutableStateOf("") }
    var showSettings by remember { mutableStateOf(false) }

    // Entry dialog fields.
    var entryDialogOpen by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<VaultEntry?>(null) }
    var entryTitle by remember { mutableStateOf("") }
    var entryUsername by remember { mutableStateOf("") }
    var entryPassword by remember { mutableStateOf("") }
    var entryPasswordShown by remember { mutableStateOf(false) }
    var entryNotes by remember { mutableStateOf("") }
    var confirmDelete by remember { mutableStateOf<VaultEntry?>(null) }
    var confirmErase by remember { mutableStateOf(false) }

    // The passphrase currently in use lives only here while the safe is
    // open; the key itself is re-derived per seal.
    var openPassphrase by remember { mutableStateOf("") }

    fun bumpIdle() { idleTick += 1 }

    // Lock itself after 5 idle minutes, like the website.
    LaunchedEffect(idleTick, phase) {
        if (phase != VaultPhase.SAFE) return@LaunchedEffect
        delay(5 * 60 * 1000)
        entries = emptyList()
        revealed = emptySet()
        phase = VaultPhase.LOCK
        status = "It locked itself while we were away. Type our passphrase to carry on."
    }

    fun blobToJson(b: VaultBlob): JsonObject = buildJsonObject {
        put("version", b.version)
        put("kdf", b.kdf)
        put("iterations", b.iterations)
        put("salt", b.salt)
        put("iv", b.iv)
        put("ciphertext", b.ciphertext)
    }

    fun jsonToBlob(json: JsonObject): VaultBlob? = runCatching {
        VaultBlob(
            version = json["version"]?.jsonPrimitive?.content?.toIntOrNull() ?: 1,
            kdf = json["kdf"]?.jsonPrimitive?.content ?: "PBKDF2-SHA256",
            iterations = json["iterations"]?.jsonPrimitive?.content?.toIntOrNull() ?: 0,
            salt = json["salt"]?.jsonPrimitive?.content ?: "",
            iv = json["iv"]?.jsonPrimitive?.content ?: "",
            ciphertext = json["ciphertext"]?.jsonPrimitive?.content ?: "",
        )
    }.getOrNull()

    fun entriesToJson(list: List<VaultEntry>): String {
        val now = Instant.now().toString()
        return buildJsonObject {
            put("version", 1)
            put("entries", buildJsonArray {
                for (e in list) {
                    add(buildJsonObject {
                        put("id", e.id)
                        put("title", e.title)
                        put("username", e.username)
                        put("password", e.password)
                        put("notes", e.notes)
                        put("createdAt", e.createdAt.ifBlank { now })
                        put("updatedAt", e.updatedAt.ifBlank { now })
                    })
                }
            })
            put("updatedAt", now)
        }.toString()
    }

    fun parseEntries(plaintext: String): List<VaultEntry> {
        return runCatching {
            val json = siteJson.parseToJsonElement(plaintext).jsonObject
            if ((json["version"]?.jsonPrimitive?.content?.toIntOrNull() ?: 0) != 1) return emptyList()
            json["entries"]?.jsonArray?.mapNotNull { el ->
                runCatching {
                    val o = el.jsonObject
                    VaultEntry(
                        id = o["id"]?.jsonPrimitive?.content ?: "",
                        title = o["title"]?.jsonPrimitive?.content ?: "",
                        username = o["username"]?.jsonPrimitive?.content ?: "",
                        password = o["password"]?.jsonPrimitive?.content ?: "",
                        notes = o["notes"]?.jsonPrimitive?.content ?: "",
                        createdAt = o["createdAt"]?.jsonPrimitive?.content ?: "",
                        updatedAt = o["updatedAt"]?.jsonPrimitive?.content ?: "",
                    )
                }.getOrNull()
            } ?: emptyList()
        }.getOrDefault(emptyList())
    }

    fun load() {
        phase = VaultPhase.LOADING
        scope.launch {
            repository.vaultBlob()
                .onSuccess { json ->
                    val b = json?.let(::jsonToBlob)
                    blob = b
                    phase = if (b == null) VaultPhase.SETUP else VaultPhase.LOCK
                    status = if (b == null) "No safe yet. Choose a passphrase we’ll both remember to make one." else null
                }
                .onFailure { status = it.message ?: "Our little safe couldn’t be reached just now."; phase = VaultPhase.LOCK }
        }
    }

    LaunchedEffect(Unit) { load() }

    fun persist(list: List<VaultEntry>, passphrase: String, onDone: (String?) -> Unit) {
        val sealed = runCatching { vaultSeal(entriesToJson(list), passphrase) }.getOrNull()
        if (sealed == null) {
            onDone("That safe could not be sealed just now.")
            return
        }
        if (sealed.ciphertext.length > VAULT_MAX_CIPHERTEXT) {
            onDone("Our little safe is full. Remove a login or shorten a note, then try again.")
            return
        }
        scope.launch {
            repository.saveVaultBlob(blobToJson(sealed))
                .onSuccess { blob = sealed; onDone(null) }
                .onFailure { onDone(it.message ?: "Could not save our little safe right now.") }
        }
    }

    // The passphrase currently in use lives only in these two fields
    // while the safe is open; the key itself is re-derived per seal.

    fun createSafe() {
        if (setupPass.length < 10) { status = "Make it at least 10 characters so it’s worth keeping."; return }
        if (setupPass != setupConfirm) { status = "Those two don’t match yet — try the second one again."; return }
        busy = true
        status = "Scrambling everything on this phone…"
        val pass = setupPass
        scope.launch {
            val sealed = runCatching { vaultSeal(entriesToJson(emptyList()), pass) }.getOrNull()
            if (sealed == null) {
                status = "Our safe couldn’t be made just now. Please try again."
                busy = false
                return@launch
            }
            repository.saveVaultBlob(blobToJson(sealed))
                .onSuccess {
                    blob = sealed
                    entries = emptyList()
                    openPassphrase = pass
                    setupPass = ""
                    setupConfirm = ""
                    phase = VaultPhase.SAFE
                    status = "Our safe is ready. Add the first login whenever we like."
                    bumpIdle()
                }
                .onFailure { status = it.message ?: "Our safe couldn’t be made just now." }
            busy = false
        }
    }

    fun unlockSafe() {
        val b = blob ?: run { phase = VaultPhase.SETUP; return }
        if (unlockPass.isBlank()) return
        busy = true
        status = "Unscrambling on this phone only…"
        val pass = unlockPass
        scope.launch {
            val opened = runCatching { vaultUnseal(b, pass) }.getOrNull()
            if (opened == null) {
                status = "That passphrase didn’t open it. Take a breath and try again."
                busy = false
                return@launch
            }
            val list = parseEntries(opened)
            if (list.isEmpty() && opened.contains("entries").not()) {
                status = "Our safe has an unexpected shape. Try again, or start it over if it stays stuck."
                busy = false
                return@launch
            }
            entries = list
            openPassphrase = pass
            unlockPass = ""
            revealed = emptySet()
            query = ""
            phase = VaultPhase.SAFE
            status = "Unlocked for a little while. It will lock itself when we wander off."
            bumpIdle()
            busy = false
        }
    }

    fun lockNow(message: String = "Locked. Type our passphrase when we’re ready to peek inside.") {
        entries = emptyList()
        revealed = emptySet()
        openPassphrase = ""
        phase = VaultPhase.LOCK
        status = message
    }

    // App-wide auto-lock: leaving the app locks the safe at once, on
    // top of the 5 idle minutes above. The site only ever had the idle
    // timer — a tab going to the background is still the same page,
    // but an app left open on a phone is not.
    LaunchedEffect(Unit) {
        VaultAutoLock.lockRequests.collect {
            if (phase == VaultPhase.SAFE) {
                lockNow("It locked itself when we left the app. Type our passphrase to carry on.")
            }
        }
    }

    fun saveEntries(list: List<VaultEntry>) {
        val pass = openPassphrase
        if (pass.isBlank()) { status = "Our safe locked itself. Unlock it again to save changes."; return }
        busy = true
        persist(list, pass) { error ->
            if (error == null) {
                entries = list
                bumpIdle()
            } else {
                status = error
            }
            busy = false
        }
    }

    fun openEntryDialog(entry: VaultEntry?) {
        editing = entry
        entryDialogOpen = true
        entryTitle = entry?.title ?: ""
        entryUsername = entry?.username ?: ""
        entryPassword = entry?.password ?: ""
        entryPasswordShown = false
        entryNotes = entry?.notes ?: ""
    }

    fun saveEntryDialog() {
        if (entryTitle.trim().isBlank()) { status = "Give it a name so we know what it’s for."; return }
        val now = Instant.now().toString()
        val base = editing ?: VaultEntry(id = UUID.randomUUID().toString(), title = "", createdAt = now)
        val cleaned = vaultCleanEntry(
            base.copy(
                title = entryTitle,
                username = entryUsername.trim(),
                password = entryPassword,
                notes = entryNotes.trim(),
                updatedAt = now,
            ),
            now,
            UUID.randomUUID().toString(),
        )
        val list = if (editing == null) entries + cleaned
        else entries.map { if (it.id == cleaned.id) cleaned else it }
        val wasEditing = editing != null
        editing = null
        entryDialogOpen = false
        saveEntries(list)
        status = if (wasEditing) "Login updated" else "Added to our safe"
    }

    fun copyValue(value: String, label: String) {
        if (value.isBlank()) { status = "No ${label.lowercase()} saved for this one"; return }
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.setPrimaryClip(ClipData.newPlainText(label, value))
        status = "$label copied"
        bumpIdle()
    }

    fun changePassphrase() {
        if (newPass.length < 10) { status = "Make the new one at least 10 characters."; return }
        if (newPass != newConfirm) { status = "Those two don’t match yet — try the second one again."; return }
        val pass = newPass
        busy = true
        scope.launch {
            val sealed = runCatching { vaultSeal(entriesToJson(entries), pass) }.getOrNull()
            if (sealed == null) {
                status = "The passphrase couldn’t be changed just now."
                busy = false
                return@launch
            }
            repository.saveVaultBlob(blobToJson(sealed))
                .onSuccess {
                    blob = sealed
                    openPassphrase = pass
                    newPass = ""
                    newConfirm = ""
                    showSettings = false
                    status = "New passphrase saved. Keep it somewhere safe — we can’t recover it."
                    bumpIdle()
                }
                .onFailure { status = it.message ?: "The passphrase couldn’t be changed just now." }
            busy = false
        }
    }

    fun eraseSafe() {
        busy = true
        scope.launch {
            repository.eraseVault()
                .onSuccess {
                    blob = null
                    entries = emptyList()
                    openPassphrase = ""
                    phase = VaultPhase.SETUP
                    status = "Our safe is empty and ready to start again with a fresh passphrase."
                }
                .onFailure { status = it.message ?: "Our safe couldn’t be erased just now." }
            busy = false
        }
    }

    val visibleEntries = entries
        .filter { query.isBlank() || listOf(it.title, it.username, it.notes).any { v -> v.contains(query, ignoreCase = true) } }
        .sortedBy { it.title.lowercase() }

    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item {
            Text("Our little safe", fontFamily = FontFamily.Serif, fontSize = 32.sp, color = SiteNavyHeading)
            Text("Shared logins, locked with a passphrase only we know. The server never sees a readable word.", color = SiteMuted)
            if (status != null) Text(status!!, color = SiteNavyHeading)
        }
        when (phase) {
            VaultPhase.LOADING -> item {
                Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                    CircularProgressIndicator(color = SiteBlue)
                }
            }
            VaultPhase.SETUP -> item {
                SiteCard {
                    SiteCardInner {
                        Text("Make our safe", fontFamily = FontFamily.Serif, fontSize = 20.sp, color = SiteNavyHeading)
                        OutlinedTextField(
                            value = setupPass, onValueChange = { setupPass = it },
                            label = { Text("Shared passphrase (at least 10 characters)") },
                            singleLine = true, visualTransformation = PasswordVisualTransformation(),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                            modifier = Modifier.fillMaxWidth(),
                            colors = vaultFieldColors(), shape = RoundedCornerShape(12.dp),
                        )
                        OutlinedTextField(
                            value = setupConfirm, onValueChange = { setupConfirm = it },
                            label = { Text("Type it again") },
                            singleLine = true, visualTransformation = PasswordVisualTransformation(),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                            modifier = Modifier.fillMaxWidth(),
                            colors = vaultFieldColors(), shape = RoundedCornerShape(12.dp),
                        )
                        if (setupPass.isNotEmpty()) Text(vaultStrengthLabel(setupPass), color = SiteMuted, fontSize = 13.sp)
                        Button(
                            onClick = ::createSafe, enabled = !busy,
                            colors = ButtonDefaults.buttonColors(containerColor = SiteBlue),
                            shape = RoundedCornerShape(999.dp),
                        ) { Text("Create our safe") }
                    }
                }
            }
            VaultPhase.LOCK -> item {
                SiteCard {
                    SiteCardInner {
                        Text("Our safe is locked", fontFamily = FontFamily.Serif, fontSize = 20.sp, color = SiteNavyHeading)
                        Text("Type our shared passphrase to see what’s inside.", color = SiteMuted)
                        OutlinedTextField(
                            value = unlockPass, onValueChange = { unlockPass = it },
                            label = { Text("Passphrase") },
                            singleLine = true, visualTransformation = PasswordVisualTransformation(),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                            modifier = Modifier.fillMaxWidth(),
                            colors = vaultFieldColors(), shape = RoundedCornerShape(12.dp),
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(
                                onClick = ::unlockSafe, enabled = !busy,
                                colors = ButtonDefaults.buttonColors(containerColor = SiteBlue),
                                shape = RoundedCornerShape(999.dp),
                            ) { Text("Open our safe") }
                            TextButton(onClick = { confirmErase = true }) { Text("Start over", color = SiteMuted) }
                        }
                    }
                }
            }
            VaultPhase.SAFE -> {
                item {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = { openEntryDialog(null); bumpIdle() },
                            colors = ButtonDefaults.buttonColors(containerColor = SiteBlue),
                            shape = RoundedCornerShape(999.dp),
                        ) { Text("Add a login") }
                        TextButton(onClick = { lockNow(); }) { Text("Lock", color = SiteBlue) }
                        TextButton(onClick = { showSettings = !showSettings; bumpIdle() }) { Text("Settings", color = SiteBlue) }
                    }
                    Text(
                        if (entries.isEmpty()) "Our safe is empty and waiting."
                        else if (entries.size == 1) "1 login" else "${entries.size} logins",
                        color = SiteMuted, fontSize = 13.sp,
                    )
                    OutlinedTextField(
                        value = query, onValueChange = { query = it; bumpIdle() },
                        label = { Text("Search logins") }, singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                        colors = vaultFieldColors(), shape = RoundedCornerShape(12.dp),
                    )
                }
                if (showSettings) {
                    item {
                        SiteCard {
                            SiteCardInner {
                                Text("Change passphrase", fontFamily = FontFamily.Serif, fontSize = 20.sp, color = SiteNavyHeading)
                                OutlinedTextField(
                                    value = newPass, onValueChange = { newPass = it },
                                    label = { Text("New passphrase (at least 10 characters)") },
                                    singleLine = true, visualTransformation = PasswordVisualTransformation(),
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                                    modifier = Modifier.fillMaxWidth(),
                                    colors = vaultFieldColors(), shape = RoundedCornerShape(12.dp),
                                )
                                OutlinedTextField(
                                    value = newConfirm, onValueChange = { newConfirm = it },
                                    label = { Text("Type it again") },
                                    singleLine = true, visualTransformation = PasswordVisualTransformation(),
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                                    modifier = Modifier.fillMaxWidth(),
                                    colors = vaultFieldColors(), shape = RoundedCornerShape(12.dp),
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Button(
                                        onClick = ::changePassphrase, enabled = !busy,
                                        colors = ButtonDefaults.buttonColors(containerColor = SiteBlue),
                                        shape = RoundedCornerShape(999.dp),
                                    ) { Text("Save new passphrase") }
                                    TextButton(onClick = { confirmErase = true }) { Text("Erase everything", color = Color(0xFF8A4B2D)) }
                                }
                            }
                        }
                    }
                }
                if (visibleEntries.isEmpty()) {
                    item {
                        Text(
                            if (entries.isEmpty()) "Our safe is empty and waiting. Add the first shared login with “Add a login”."
                            else "Nothing matches that search just yet.",
                            color = SiteMuted,
                        )
                    }
                }
                items(visibleEntries, key = { it.id }) { entry ->
                    SiteCard {
                        SiteCardInner {
                            Text(entry.title, fontWeight = FontWeight.Bold, color = SiteNavyHeading, fontSize = 17.sp)
                            if (entry.notes.isNotBlank()) Text(entry.notes, color = SiteMuted, fontSize = 14.sp)
                            vaultFieldRow(
                                label = "Username",
                                value = entry.username.ifBlank { "not saved" },
                                onCopy = if (entry.username.isNotBlank()) ({ copyValue(entry.username, "Username") }) else null,
                            )
                            val passwordShown = revealed.contains(entry.id)
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column {
                                    Text("Password", color = SiteMuted, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                    Text(
                                        when {
                                            entry.password.isBlank() -> "not saved"
                                            passwordShown -> entry.password
                                            else -> "••••••••••"
                                        },
                                        color = SiteNavyHeading,
                                    )
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                    if (entry.password.isNotBlank()) {
                                        TextButton(onClick = { copyValue(entry.password, "Password") }) { Text("Copy", color = SiteBlue) }
                                        TextButton(onClick = {
                                            revealed = if (passwordShown) revealed - entry.id else revealed + entry.id
                                            bumpIdle()
                                        }) { Text(if (passwordShown) "Hide" else "Show", color = SiteBlue) }
                                    }
                                }
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                TextButton(onClick = { openEntryDialog(entry); bumpIdle() }) { Text("Edit", color = SiteBlue) }
                                TextButton(onClick = { confirmDelete = entry; bumpIdle() }) { Text("Remove", color = Color(0xFF8A4B2D)) }
                            }
                        }
                    }
                }
            }
        }
    }

    if (entryDialogOpen) {
        val isNew = editing == null
        AlertDialog(
            onDismissRequest = { if (!busy) entryDialogOpen = false },
            title = { Text(if (isNew) "Add to our safe" else "Edit this login", fontFamily = FontFamily.Serif, color = SiteNavyHeading) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = entryTitle, onValueChange = { entryTitle = it },
                        label = { Text("Name") }, singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                        colors = vaultFieldColors(), shape = RoundedCornerShape(12.dp),
                    )
                    OutlinedTextField(
                        value = entryUsername, onValueChange = { entryUsername = it },
                        label = { Text("Username") }, singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                        colors = vaultFieldColors(), shape = RoundedCornerShape(12.dp),
                    )
                    OutlinedTextField(
                        value = entryPassword, onValueChange = { entryPassword = it },
                        label = { Text("Password") }, singleLine = true,
                        visualTransformation = if (entryPasswordShown) VisualTransformation.None else PasswordVisualTransformation(),
                        modifier = Modifier.fillMaxWidth(),
                        colors = vaultFieldColors(), shape = RoundedCornerShape(12.dp),
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TextButton(onClick = { entryPasswordShown = !entryPasswordShown }) {
                            Text(if (entryPasswordShown) "Hide" else "Show", color = SiteBlue)
                        }
                        TextButton(onClick = {
                            entryPassword = vaultGeneratePassword(20)
                            entryPasswordShown = true
                        }) { Text("Generate a password", color = SiteBlue) }
                    }
                    OutlinedTextField(
                        value = entryNotes, onValueChange = { entryNotes = it },
                        label = { Text("Notes (optional)") }, minLines = 2,
                        modifier = Modifier.fillMaxWidth(),
                        colors = vaultFieldColors(), shape = RoundedCornerShape(12.dp),
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = ::saveEntryDialog, enabled = !busy,
                    colors = ButtonDefaults.buttonColors(containerColor = SiteBlue),
                    shape = RoundedCornerShape(999.dp),
                ) { Text(if (isNew) "Save it" else "Save changes") }
            },
            dismissButton = {
                TextButton(onClick = { if (!busy) entryDialogOpen = false }) { Text("Cancel", color = SiteMuted) }
            },
        )
    }

    confirmDelete?.let { entry ->
        AlertDialog(
            onDismissRequest = { confirmDelete = null },
            title = { Text("Remove this login?", fontFamily = FontFamily.Serif, color = SiteNavyHeading) },
            text = { Text("“${entry.title}” will be removed from our safe for both of us.", color = SiteNavyHeading) },
            confirmButton = {
                TextButton(onClick = {
                    confirmDelete = null
                    revealed = revealed - entry.id
                    saveEntries(entries.filter { it.id != entry.id })
                    status = "Removed from our safe"
                }) { Text("Remove it", color = Color(0xFF8A4B2D)) }
            },
            dismissButton = {
                TextButton(onClick = { confirmDelete = null }) { Text("Keep it", color = SiteMuted) }
            },
        )
    }

    if (confirmErase) {
        AlertDialog(
            onDismissRequest = { confirmErase = false },
            title = { Text("Empty our safe?", fontFamily = FontFamily.Serif, color = SiteNavyHeading) },
            text = { Text("Every login inside our safe will be deleted for both of us, and the passphrase lock goes with it. This can’t be undone.", color = SiteNavyHeading) },
            confirmButton = {
                TextButton(onClick = { confirmErase = false; eraseSafe() }) { Text("Erase everything", color = Color(0xFF8A4B2D)) }
            },
            dismissButton = {
                TextButton(onClick = { confirmErase = false }) { Text("Keep it", color = SiteMuted) }
            },
        )
    }
}

private enum class VaultPhase { LOADING, SETUP, LOCK, SAFE }

@Composable
private fun vaultFieldColors() = OutlinedTextFieldDefaults.colors(
    focusedBorderColor = SiteBlue,
    unfocusedBorderColor = Color(0xFFC3D1DA),
    focusedContainerColor = Color.White,
    unfocusedContainerColor = Color.White,
)

@Composable
private fun vaultFieldRow(label: String, value: String, onCopy: (() -> Unit)?) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column {
            Text(label, color = SiteMuted, fontSize = 12.sp, fontWeight = FontWeight.Bold)
            Text(value, color = SiteNavyHeading)
        }
        if (onCopy != null) {
            TextButton(onClick = onCopy) { Text("Copy", color = SiteBlue) }
        }
    }
}
