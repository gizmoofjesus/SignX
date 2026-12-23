package com.gizmo.signx.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.gizmo.signx.data.PayAttempt
import com.gizmo.signx.data.WalletRepository
import com.gizmo.signx.data.WalletSnapshot
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class WalletViewModel(private val repository: WalletRepository) : ViewModel() {
    val state: StateFlow<WalletSnapshot> = repository.state

    fun createVault(raw: String): String? = repository.createVault(raw)

    fun deleteVault(vaultId: String) = repository.deleteVault(vaultId)

    fun addSigner(vaultId: String, raw: String) = repository.addSigner(vaultId, raw)

    fun removeSigner(vaultId: String, address: String) = repository.removeSigner(vaultId, address)

    fun cycleQuorum(vaultId: String) = repository.cycleQuorum(vaultId)

    fun setNetwork(network: String) = repository.setNetwork(network)

    fun setHaptics(enabled: Boolean) = repository.setHaptics(enabled)

    fun setLink(link: String) = repository.setLink(link)

    fun signerSecret(): String = repository.signerSecret()

    fun importWallet(raw: String) = io { repository.importWallet(raw) }

    fun vaultSecret(vaultId: String): String? = repository.vaultSecret(vaultId)

    fun prepareSpend(vaultId: String, onReady: (Long?) -> Unit) {
        viewModelScope.launch(Dispatchers.IO) {
            val drops = repository.availableSpend(vaultId)
            withContext(Dispatchers.Main) { onReady(drops) }
        }
    }

    fun isClassicAddress(raw: String): Boolean = repository.isClassicAddress(raw)

    fun saveAddress(nickname: String, address: String, tag: String) {
        repository.saveAddress(nickname, address, tag)
    }

    fun submitPay(
        vaultId: String,
        destination: String,
        amount: String,
        tag: String,
        onResult: (PayAttempt) -> Unit,
    ) {
        viewModelScope.launch(Dispatchers.IO) {
            val result = repository.pay(vaultId, destination, amount, tag)
            withContext(Dispatchers.Main) { onResult(result) }
        }
    }

    fun markKeyNfcSloganSeen() = repository.markKeyNfcSloganSeen()

    fun sign(vaultId: String, proposalId: String) = repository.sign(vaultId, proposalId)

    fun signAndSubmit(vaultId: String, proposalId: String) = io { repository.signAndSubmit(vaultId, proposalId) }

    fun importSignature(vaultId: String, payload: String) = repository.importSignature(vaultId, payload)

    fun exportSignature(vaultId: String, proposalId: String) = repository.exportSignature(vaultId, proposalId)

    fun refresh(vaultId: String) = io { repository.refresh(vaultId) }

    fun refreshAll() = io { repository.refreshAll() }

    fun sync() = io { repository.syncSignRequests() }

    fun loadHistory() = io { repository.loadHistory() }

    fun hideTransaction(hash: String) = repository.hideTransaction(hash)

    fun unhideTransaction(hash: String) = repository.unhideTransaction(hash)

    fun unhideTransactions() = repository.unhideTransactions()

    fun openViewer(raw: String) = io { repository.openViewer(raw) }

    fun loadViewerHistory() = io { repository.loadViewerHistory() }

    fun hideViewerTransaction(hash: String) = repository.hideViewerTransaction(hash)

    fun unhideViewerTransactions() = repository.unhideViewerTransactions()

    fun clearViewer() = repository.clearViewer()

    fun fund(vaultId: String) = io { repository.fund(vaultId) }

    fun publish(vaultId: String) = io { repository.publish(vaultId) }

    fun submit(vaultId: String, proposalId: String) = io { repository.submit(vaultId, proposalId) }

    private fun io(block: () -> Unit) {
        viewModelScope.launch(Dispatchers.IO) { block() }
    }
}
