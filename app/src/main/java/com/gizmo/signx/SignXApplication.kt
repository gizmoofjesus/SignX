package com.gizmo.signx

import android.app.Application
import com.gizmo.signx.data.WalletRepository

class SignXApplication : Application() {
    lateinit var wallet: WalletRepository
        private set

    override fun onCreate() {
        super.onCreate()
        WatchLink.attach(this)
        val alerts = SignatureAlerts(this)
        wallet = WalletRepository(
            filesDir,
            onSignatureRequested = alerts::request,
            onSignatureCleared = alerts::clear,
        )
        WatchLink.use(wallet.state.value.link)
    }
}
