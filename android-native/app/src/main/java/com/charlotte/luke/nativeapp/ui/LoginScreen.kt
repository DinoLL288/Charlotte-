package com.charlotte.luke.nativeapp.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.fragment.app.FragmentActivity
import com.charlotte.luke.nativeapp.data.BiometricAuth
import com.charlotte.luke.nativeapp.data.BiometricAuth.BiometricResult
import com.charlotte.luke.nativeapp.data.CharlotteRepository
import com.charlotte.luke.nativeapp.ui.theme.SiteBlue
import com.charlotte.luke.nativeapp.ui.theme.SiteCream
import com.charlotte.luke.nativeapp.ui.theme.SiteMuted
import com.charlotte.luke.nativeapp.ui.theme.SiteNavyHeading
import kotlinx.coroutines.launch

/**
 * Sign-in, with an optional fingerprint / face unlock.
 *
 * The password path is unchanged: type the name and password, sign
 * in. After a password sign-in, if this phone can do a strong
 * biometric and fingerprint unlock isn't already on for that person,
 * the screen offers it once ("Unlock with fingerprint / face next
 * time?") — saying yes shows the system prompt and saves the
 * password encrypted under a biometric-bound key. Next time the
 * session has run out, "Unlock with fingerprint / face" signs in
 * without typing anything. Turning it off (here or on the Profile
 * screen) just deletes the saved password; the password form always
 * works.
 */
@Composable
fun LoginScreen(
    repository: CharlotteRepository,
    biometricAuth: BiometricAuth,
    onSignedIn: (String) -> Unit,
) {
    var user by remember { mutableStateOf(biometricAuth.storedUser ?: "Luke") }
    var password by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    // The system prompt needs the activity; MainActivity is a
    // FragmentActivity. If the cast ever fails, the biometric buttons
    // simply don't appear and the password form is all there is.
    val activity = LocalContext.current as? FragmentActivity
    // The name waiting on the fingerprint offer, after a password
    // sign-in. While it is set, the offer replaces the sign-in button.
    var offerBiometric by remember { mutableStateOf<String?>(null) }
    // The password from the sign-in that just succeeded. The offer
    // encrypts this, not the live field: the fields stay editable
    // while the offer is up, so reading them then could save an
    // edited (wrong) password and break every later unlock.
    var signedInPassword by remember { mutableStateOf<String?>(null) }
    var biometricBusy by remember { mutableStateOf(false) }
    var biometricError by remember { mutableStateOf<String?>(null) }
    var biometricOn by remember { mutableStateOf(biometricAuth.isEnabled) }

    fun signInWithPassword(name: String) {
        // Offer fingerprint unlock once after a password sign-in,
        // when the phone can do it and it isn't already on for them.
        if (activity != null && biometricAuth.shouldOfferUnlock(name)) {
            offerBiometric = name
        } else {
            onSignedIn(name)
        }
    }

    fun unlockWithBiometric() {
        val act = activity ?: return
        val stored = biometricAuth.storedUser ?: return
        // A double-tap must not open two system prompts.
        if (biometricBusy) return
        biometricBusy = true
        error = null
        biometricError = null
        scope.launch {
            try {
                when (val result = biometricAuth.authenticateToUnlock(act)) {
                    is BiometricResult.Success -> {
                        busy = true
                        try {
                            repository.login(stored, result.value)
                                .onSuccess { onSignedIn(it) }
                                .onFailure { failure ->
                                    val message = failure.message ?: ""
                                    // The saved password is stale (it
                                    // changed on the website): drop the
                                    // credential instead of failing
                                    // every unlock with it.
                                    if (message.contains("Username or password is incorrect") ||
                                        message.contains("Wrong username or password")
                                    ) {
                                        biometricAuth.disable()
                                        biometricOn = false
                                        error = "Your password changed, so fingerprint unlock was turned off. Sign in with your password."
                                    } else {
                                        error = failure.message ?: "Could not sign in."
                                    }
                                }
                        } finally {
                            busy = false
                        }
                    }
                    BiometricResult.Cancelled -> Unit
                    is BiometricResult.Error -> {
                        error = result.message
                        biometricOn = biometricAuth.isEnabled
                    }
                }
            } finally {
                biometricBusy = false
            }
        }
    }

    fun enableBiometric(name: String) {
        val act = activity ?: run { offerBiometric = null; signedInPassword = null; onSignedIn(name); return }
        // The password is the one from the sign-in that just
        // succeeded (see signedInPassword), never the live field. If
        // it is somehow gone, skip the offer rather than encrypting
        // whatever the field holds now — a wrong password saved here
        // would break every later unlock.
        val captured = signedInPassword ?: run { offerBiometric = null; onSignedIn(name); return }
        // A double-tap must not open two system prompts.
        if (biometricBusy) return
        biometricBusy = true
        biometricError = null
        scope.launch {
            try {
                when (val result = biometricAuth.authenticateToEnable(act, name, captured)) {
                    is BiometricResult.Success -> {
                        biometricOn = true
                        offerBiometric = null
                        signedInPassword = null
                        onSignedIn(name)
                    }
                    // Backing out of the prompt leaves the offer up, so
                    // they can retry it or tap "Not now" to continue.
                    BiometricResult.Cancelled -> Unit
                    is BiometricResult.Error -> biometricError = result.message
                }
            } finally {
                biometricBusy = false
            }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(Color(0xFFC8EDFF), SiteCream, SiteCream))),
        contentAlignment = Alignment.Center,
    ) {
        SiteCard(modifier = Modifier.padding(24.dp)) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text("Charlotte & Luke", color = Color(0xFF8A6D2B), fontFamily = FontFamily.Serif, fontStyle = FontStyle.Italic, fontSize = 18.sp)
                Text("Our little universe", color = SiteNavyHeading, fontFamily = FontFamily.Serif, fontSize = 32.sp)
                Text("Sign in with the same password as the website.", color = SiteMuted, fontSize = 14.sp)
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = user,
                    onValueChange = { user = it },
                    label = { Text("Who are you? (Luke or Charlotte)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                    colors = loginFieldColors(),
                )
                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it },
                    label = { Text("Password") },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                    colors = loginFieldColors(),
                )
                if (error != null) Text(error!!, color = Color(0xFFA1443A), fontSize = 13.sp)
                if (offerBiometric != null) {
                    val pendingName = offerBiometric!!
                    Text(
                        "Unlock with fingerprint / face next time?",
                        color = SiteNavyHeading,
                        fontSize = 14.sp,
                    )
                    Text(
                        "Your fingerprint or face will sign you in when the session runs out, instead of typing the password.",
                        color = SiteMuted,
                        fontSize = 13.sp,
                    )
                    if (biometricError != null) Text(biometricError!!, color = Color(0xFFA1443A), fontSize = 13.sp)
                    Button(
                        onClick = { enableBiometric(pendingName) },
                        enabled = !biometricBusy,
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(999.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = SiteBlue),
                    ) {
                        if (biometricBusy) CircularProgressIndicator(color = Color.White, strokeWidth = 2.dp) else Text("Yes, set it up")
                    }
                    TextButton(
                        onClick = {
                            biometricAuth.markOfferDeclined(pendingName)
                            offerBiometric = null
                            signedInPassword = null
                            onSignedIn(pendingName)
                        },
                        enabled = !biometricBusy,
                    ) { Text("Not now", color = SiteBlue) }
                } else {
                    Button(
                        onClick = {
                            val name = user.trim()
                            if (name != "Luke" && name != "Charlotte") { error = "Pick Luke or Charlotte."; return@Button }
                            // Capture the typed password now: the
                            // fields stay live while the request runs,
                            // and the offer must encrypt the password
                            // that actually signed in.
                            val typedPassword = password
                            busy = true
                            error = null
                            scope.launch {
                                try {
                                    repository.login(name, typedPassword)
                                        .onSuccess { signedInPassword = typedPassword; signInWithPassword(it) }
                                        .onFailure { error = it.message ?: "Could not sign in." }
                                } finally {
                                    busy = false
                                }
                            }
                        },
                        // Gated on busy only: a stuck biometric prompt
                        // must never leave the password path dead.
                        enabled = !busy && password.isNotBlank(),
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(999.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = SiteBlue),
                    ) {
                        if (busy) CircularProgressIndicator(color = Color.White, strokeWidth = 2.dp) else Text("Sign in")
                    }
                    if (biometricOn && activity != null) {
                        val stored = biometricAuth.storedUser
                        if (stored != null) {
                            Text(
                                "Fingerprint unlock is on for $stored.",
                                color = SiteMuted,
                                fontSize = 13.sp,
                            )
                        }
                        Button(
                            onClick = { unlockWithBiometric() },
                            enabled = !busy && !biometricBusy,
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(999.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = Color.White, contentColor = SiteBlue),
                        ) {
                            if (biometricBusy) CircularProgressIndicator(color = SiteBlue, strokeWidth = 2.dp) else Text("Unlock with fingerprint / face")
                        }
                        TextButton(
                            onClick = {
                                scope.launch {
                                    biometricAuth.disable()
                                    biometricOn = false
                                }
                            },
                            enabled = !busy && !biometricBusy,
                        ) { Text("Turn off fingerprint unlock", color = SiteMuted) }
                    }
                }
            }
        }
    }
}

@Composable
private fun loginFieldColors() = OutlinedTextFieldDefaults.colors(
    focusedBorderColor = SiteBlue,
    unfocusedBorderColor = Color(0xFFC3D1DA),
    focusedContainerColor = Color.White,
    unfocusedContainerColor = Color.White,
)
