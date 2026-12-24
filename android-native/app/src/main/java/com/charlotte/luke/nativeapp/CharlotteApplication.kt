package com.charlotte.luke.nativeapp

import android.app.Application
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ProcessLifecycleOwner
import com.charlotte.luke.nativeapp.data.AppUpdateChecker
import com.charlotte.luke.nativeapp.data.CharlotteRepository
import com.charlotte.luke.nativeapp.data.OfflineStore
import com.charlotte.luke.nativeapp.data.SessionStore
import com.charlotte.luke.nativeapp.data.VaultAutoLock
import com.charlotte.luke.nativeapp.data.createCharlotteApi
import com.charlotte.luke.nativeapp.ui.BingoPayout

/**
 * Holds the app-wide objects once per process. They used to be built
 * in MainActivity.onCreate, so every rotation built a fresh
 * CharlotteRepository with a fresh offline-sync mutex — a flush
 * interrupted by a rotation could then overlap with the next
 * instance's flush and duplicate or lose queued entries. The
 * repository, its stores and its OkHttp client now live exactly once.
 */
class CharlotteApplication : Application() {
    val sessionStore: SessionStore by lazy { SessionStore(applicationContext) }
    val offlineStore: OfflineStore by lazy { OfflineStore(applicationContext) }
    val repository: CharlotteRepository by lazy {
        CharlotteRepository(createCharlotteApi(sessionStore), sessionStore, offlineStore)
    }
    // Bingo token payouts live here, not in the screen, so leaving
    // the bingo screen or rotating the phone can't drop a payment
    // for a line the server already claimed.
    val bingoPayout: BingoPayout by lazy {
        BingoPayout(award = repository::awardTokens)
    }
    val updateChecker: AppUpdateChecker by lazy { AppUpdateChecker() }

    override fun onCreate() {
        super.onCreate()
        // App-wide vault auto-lock: the moment the app goes to the
        // background, the safe locks — even though the vault screen
        // only tracked in-screen idling before. ProcessLifecycleOwner
        // fires on a real backgrounding, not on a screen rotation.
        // Registered once per process, not once per Activity
        // recreation (onCreate used to add another observer each time).
        ProcessLifecycleOwner.get().lifecycle.addObserver(
            object : DefaultLifecycleObserver {
                override fun onStop(owner: LifecycleOwner) {
                    VaultAutoLock.lockNow()
                }
            },
        )
    }
}
