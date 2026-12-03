package com.charlotte.luke.nativeapp.data

import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow

/**
 * App-wide vault auto-lock. The vault screen only ever knew about
 * in-screen activity — its 5 idle minutes (assets/js/vault.js
 * bumpIdle) — so leaving the app with the safe open left it open.
 * MainActivity reports the app going to the background here (via
 * ProcessLifecycleOwner, which unlike an Activity callback does not
 * fire on a screen rotation), and VaultScreen locks the moment it
 * hears it. The passphrase and entries are cleared by the screen's
 * own lockNow, exactly as if the idle timer had fired.
 */
object VaultAutoLock {
    private val _lockRequests = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    val lockRequests: SharedFlow<Unit> = _lockRequests.asSharedFlow()

    fun lockNow() {
        _lockRequests.tryEmit(Unit)
    }
}
