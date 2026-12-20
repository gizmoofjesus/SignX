package com.gizmo.signx

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import com.gizmo.signx.ui.SignXApp
import com.gizmo.signx.ui.SignXSplash

class MainActivity : ComponentActivity() {
    var openVaultId by mutableStateOf<String?>(null)
        private set
    var showSplash by mutableStateOf(true)
        private set

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        openVaultId = intent.getStringExtra(EXTRA_VAULT_ID)
        setContent {
            Box(Modifier.fillMaxSize()) {
                SignXApp(
                    openVaultId = openVaultId,
                    onVaultOpened = { openVaultId = null },
                )
                if (showSplash) {
                    SignXSplash(onFinished = { showSplash = false })
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        openVaultId = intent.getStringExtra(EXTRA_VAULT_ID)
    }

    companion object {
        const val EXTRA_VAULT_ID = "vaultId"
    }
}
