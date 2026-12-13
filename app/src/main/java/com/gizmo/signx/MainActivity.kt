package com.gizmo.signx

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.gizmo.signx.ui.SignXApp

class MainActivity : ComponentActivity() {
    var openVaultId by mutableStateOf<String?>(null)
        private set

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        openVaultId = intent.getStringExtra(EXTRA_VAULT_ID)
        setContent {
            SignXApp(
                openVaultId = openVaultId,
                onVaultOpened = { openVaultId = null },
            )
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
