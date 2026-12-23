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
import com.gizmo.signx.nfc.NfcInbox
import com.gizmo.signx.ui.SignXApp
import com.gizmo.signx.ui.SignXSplash
import com.gizmo.signx.ui.nfcTextFrom

class MainActivity : ComponentActivity() {
    var openVaultId by mutableStateOf<String?>(null)
        private set
    var openProposalId by mutableStateOf<String?>(null)
        private set
    var showSplash by mutableStateOf(true)
        private set

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        openVaultId = intent.getStringExtra(EXTRA_VAULT_ID)
        openProposalId = intent.getStringExtra(EXTRA_PROPOSAL_ID)
        NfcInbox.offer(nfcTextFrom(intent))
        setContent {
            Box(Modifier.fillMaxSize()) {
                SignXApp(
                    openVaultId = openVaultId,
                    openProposalId = openProposalId,
                    onVaultOpened = {
                        openVaultId = null
                        openProposalId = null
                    },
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
        openProposalId = intent.getStringExtra(EXTRA_PROPOSAL_ID)
        NfcInbox.offer(nfcTextFrom(intent))
    }

    companion object {
        const val EXTRA_VAULT_ID = "vaultId"
        const val EXTRA_PROPOSAL_ID = "proposalId"
    }
}
