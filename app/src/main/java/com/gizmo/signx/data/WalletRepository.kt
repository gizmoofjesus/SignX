package com.gizmo.signx.data

import com.gizmo.signx.xrpl.LedgerGateway
import com.gizmo.signx.xrpl.MultisigEngine
import com.gizmo.signx.WatchLink
import com.gizmo.signx.xrpl.ExplorerSync
import com.gizmo.signx.xrpl.AccountFunds
import com.gizmo.signx.xrpl.VIEWER_HISTORY_PAGE
import com.gizmo.signx.xrpl.fetchAccountFunds
import com.gizmo.signx.xrpl.fetchAccountSnapshot
import com.gizmo.signx.xrpl.fetchNetworkFeeDrops
import com.gizmo.signx.xrpl.fetchValidatedResult
import com.gizmo.signx.xrpl.submitSignedBlob
import com.gizmo.signx.xrpl.fetchXrplWinHistory
import com.gizmo.signx.xrpl.parseHistory
import com.gizmo.signx.xrpl.viewerHistoryLimit
import com.gizmo.signx.xrpl.visibleHistory
import com.gizmo.signx.xrpl.familySeed
import com.gizmo.signx.xrpl.seedFromFamily
import com.gizmo.signx.xrpl.formatDrops
import com.gizmo.signx.xrpl.formatDropsExact
import com.gizmo.signx.xrpl.destinationTagOrMemo
import com.gizmo.signx.xrpl.spendableDrops
import com.gizmo.signx.xrpl.signRequestsForVaults
import com.gizmo.signx.xrpl.loadOrCreateSeed
import com.gizmo.signx.xrpl.parseXrpToDrops
import com.gizmo.signx.xrpl.shortAddress
import com.gizmo.signx.xrpl.readSeed
import com.gizmo.signx.xrpl.writeSeed
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.json.Json
import org.xrpl.xrpl4j.crypto.keys.Seed
import java.io.File
import java.util.UUID

class WalletRepository(
    private val directory: File,
    private val engine: MultisigEngine = MultisigEngine(),
    private val ledger: LedgerGateway = LedgerGateway(),
    private val onSignatureRequested: (vaultId: String, proposalId: String, summary: String) -> Unit = { _, _, _ -> },
    private val onSignatureCleared: (proposalId: String) -> Unit = {},
) {
    private val json = Json { ignoreUnknownKeys = true; prettyPrint = true }
    private val store = File(directory, "wallet.json")
    private val signerFile = File(directory, "wallet-signer.bin")
    private val masterDir = File(directory, "vault-keys")
    private var signerSeed = loadOrCreateSeed(signerFile)
    private var signerAddress = engine.addressOf(signerSeed)
    private val lock = Any()
    private var noticeToken = 0
    private val mutableState = MutableStateFlow(load())
    val state: StateFlow<WalletSnapshot> = mutableState.asStateFlow()

    fun createVault(raw: String): String? {
        val text = raw.trim()
        if (text.equals("new", ignoreCase = true)) {
            val master = Seed.ed25519Seed()
            val address = engine.addressOf(master)
            val id = newId("v")
            writeSeed(File(masterDir, id), master)
            update { snapshot ->
                snapshot.copy(
                    notice = "Vault created. Fund it, add signers, then publish.",
                    vaults = listOf(
                        Vault(
                            id = id,
                            address = address,
                            holdsMaster = true,
                            quorum = 1,
                            signers = listOf(VaultSigner(signerAddress, 1)),
                        ),
                    ) + snapshot.vaults,
                )
            }
            return id
        }
        if (!engine.isValidAddress(text)) {
            update { it.copy(notice = "Enter a classic address or new.") }
            return null
        }
        val address = engine.canonicalAddress(text)
        val existing = mutableState.value.vaults.find { it.address == address }
        if (existing != null) return existing.id
        val id = newId("v")
        update { snapshot ->
            snapshot.copy(
                notice = "Vault added. Refresh reads its signer list.",
                vaults = listOf(
                    Vault(id = id, address = address, holdsMaster = false),
                ) + snapshot.vaults,
            )
        }
        return id
    }

    fun deleteVault(vaultId: String) {
        File(masterDir, vaultId).delete()
        update { snapshot ->
            snapshot.copy(vaults = snapshot.vaults.filterNot { it.id == vaultId }, notice = "")
        }
    }

    fun addSigner(vaultId: String, raw: String) {
        if (!engine.isValidAddress(raw)) {
            update { it.copy(notice = "That is not a classic address.") }
            return
        }
        val address = engine.canonicalAddress(raw)
        updateVault(vaultId) { vault ->
            if (vault.signers.any { it.address == address }) {
                vault
            } else if (vault.signers.size >= 32) {
                vault
            } else if (address == vault.address) {
                vault
            } else {
                vault.copy(signers = vault.signers + VaultSigner(address, 1))
            }
        }
        val vault = vault(vaultId) ?: return
        val notice = when {
            address == vault.address -> "The vault cannot sign for itself."
            vault.signers.none { it.address == address } -> "That signer is already listed or the list is full."
            else -> "Signer added. Publish to write it on the ledger."
        }
        update { it.copy(notice = notice) }
    }

    fun removeSigner(vaultId: String, address: String) {
        updateVault(vaultId) { vault ->
            val remaining = vault.signers.filterNot { it.address == address }
            val maxQuorum = remaining.sumOf { it.weight }.coerceAtLeast(1)
            vault.copy(signers = remaining, quorum = vault.quorum.coerceAtMost(maxQuorum))
        }
        update { it.copy(notice = "Signer removed locally. Publish to update the ledger.") }
    }

    fun cycleQuorum(vaultId: String) {
        updateVault(vaultId) { vault ->
            val max = vault.signers.sumOf { it.weight }.coerceAtLeast(1)
            val next = if (vault.quorum >= max) 1 else vault.quorum + 1
            vault.copy(quorum = next)
        }
    }

    fun setNetwork(network: String) {
        update { it.copy(network = network, notice = "Network is $network.") }
    }

    fun setHaptics(enabled: Boolean) {
        update { it.copy(haptics = enabled) }
    }

    fun setLink(link: String) {
        WatchLink.use(link)
        val label = when (link) {
            LINK_WIFI -> "Wi-Fi"
            LINK_CELLULAR -> "Cellular"
            LINK_PHONE -> "Phone"
            else -> "Auto"
        }
        update { it.copy(link = link, notice = "Connection is $label.") }
    }

    fun markKeyNfcSloganSeen() {
        update { it.copy(seenKeyNfcSlogan = true) }
    }

    fun availableSpend(vaultId: String): Long? {
        val vault = vault(vaultId) ?: return null
        val funds = fetchAccountFunds(mutableState.value.network, vault.address) ?: return null
        return spendableDrops(funds.balanceDrops, funds.reserveDrops)
    }

    fun signerSecret(): String = familySeed(signerSeed)

    fun importWallet(raw: String) {
        val seed = seedFromFamily(raw)
        if (seed == null) {
            update { it.copy(notice = "Enter a family seed starting with s.") }
            return
        }
        val address = engine.addressOf(seed)
        try {
            writeSeed(signerFile, seed)
        } catch (error: Exception) {
            update { it.copy(notice = explain(error)) }
            return
        }
        signerSeed = seed
        signerAddress = address
        val existing = mutableState.value.vaults.find { it.address == address }
        val vaultId = if (existing == null) {
            val id = newId("v")
            writeSeed(File(masterDir, id), seed)
            update { snapshot ->
                snapshot.copy(
                    signerAddress = address,
                    notice = "This watch now uses your wallet. The previous key was replaced.",
                    vaults = listOf(
                        Vault(
                            id = id,
                            address = address,
                            holdsMaster = true,
                            quorum = 1,
                            signers = listOf(VaultSigner(address, 1)),
                        ),
                    ) + snapshot.vaults,
                )
            }
            id
        } else {
            writeSeed(File(masterDir, existing.id), seed)
            updateVault(existing.id) { vault ->
                val signers = if (vault.signers.isEmpty()) listOf(VaultSigner(address, 1)) else vault.signers
                vault.copy(holdsMaster = true, signers = signers)
            }
            update {
                it.copy(
                    signerAddress = address,
                    notice = "This watch now uses your wallet. The previous key was replaced.",
                )
            }
            existing.id
        }
        refresh(vaultId)
    }

    fun vaultSecret(vaultId: String): String? = synchronized(lock) {
        masterSeed(vaultId)?.let { familySeed(it) }
    }

    fun syncSignRequests() {
        val snapshot = mutableState.value
        val batch = try {
            ExplorerSync().load(
                snapshot.network,
                signerAddress,
                snapshot.vaults.map { it.address },
            )
        } catch (error: Exception) {
            update { it.copy(notice = explain(error)) }
            return
        }
        if (batch == null) {
            update {
                it.copy(notice = WatchLink.lastFailure ?: "Could not reach XRPSCAN or Bithomp.")
            }
            return
        }
        val addresses = (
            batch.signerAccounts + batch.signerLists.filterValues { list ->
                list.signers.any { it.address == signerAddress }
            }.keys
            ).distinct()
        addresses.forEach { address ->
            val list = batch.signerLists[address]
            val existing = mutableState.value.vaults.find { it.address == address }
            if (existing == null) {
                val id = newId("v")
                update { snap ->
                    snap.copy(
                        vaults = listOf(
                            Vault(
                                id = id,
                                address = address,
                                holdsMaster = false,
                                quorum = list?.quorum ?: 1,
                                signers = list?.signers.orEmpty(),
                            ),
                        ) + snap.vaults,
                    )
                }
            } else if (list != null) {
                updateVault(existing.id) {
                    it.copy(quorum = list.quorum, signers = list.signers)
                }
            }
        }
        addresses.mapNotNull { address ->
            mutableState.value.vaults.find { it.address == address }?.id
        }.forEach { refresh(it) }
        var added = 0
        signRequestsForVaults(signerAddress, batch.payments, mutableState.value.vaults).forEach { (vaultId, payment) ->
            val id = "sync-" + payment.hash.take(12)
            val vault = vault(vaultId) ?: return@forEach
            if (vault.proposals.any { it.id == id }) return@forEach
            val proposal = Proposal(
                id = id,
                destination = payment.destination,
                amountDrops = payment.amountDrops,
                feeDrops = payment.feeDrops,
                sequence = payment.sequence,
                createdAtMs = System.currentTimeMillis(),
            )
            updateVault(vaultId) { it.copy(proposals = it.proposals + proposal) }
            onSignatureRequested(
                vaultId,
                proposal.id,
                formatDrops(payment.amountDrops) + " to " + shortAddress(payment.destination),
            )
            added += 1
        }
        val label = if (added == 1) "sign request" else "sign requests"
        val notice = if (added == 0 && batch.note.isNotBlank()) {
            batch.note
        } else {
            "${batch.source}: $added new $label."
        }
        update { it.copy(notice = notice) }
    }

    fun loadHistory() {
        val network = mutableState.value.network
        val body = try {
            fetchXrplWinHistory(network, signerAddress)
        } catch (error: Exception) {
            update { it.copy(notice = explain(error)) }
            return
        }
        if (body == null || !body.trimStart().startsWith("{")) {
            update { it.copy(notice = "Could not reach XRPLWin.") }
            return
        }
        val entries = parseHistory(body)
        val label = if (entries.size == 1) "transaction" else "transactions"
        update { it.copy(history = entries, notice = "XRPLWin: ${entries.size} $label.") }
    }

    fun hideTransaction(hash: String) {
        update { snapshot ->
            snapshot.copy(hiddenTransactions = (snapshot.hiddenTransactions + hash).distinct())
        }
    }

    fun unhideTransaction(hash: String) {
        update { snapshot ->
            snapshot.copy(hiddenTransactions = snapshot.hiddenTransactions.filterNot { it == hash })
        }
    }

    fun unhideTransactions() {
        update { it.copy(hiddenTransactions = emptyList(), notice = "Hidden transactions are visible.") }
    }

    fun openViewer(raw: String) {
        val address = engine.accountFromPublic(raw)
        if (address == null) {
            update { it.copy(notice = "Enter a classic address or account public key.") }
            return
        }
        update {
            it.copy(
                viewerAddress = address,
                viewerHistory = emptyList(),
                viewerHidden = emptyList(),
                viewerBalanceDrops = -1,
                viewerReserveDrops = 0,
                viewedWallets = recentAddresses(it.viewedWallets, address),
                notice = "Read only.",
            )
        }
        loadViewerHistory()
    }

    fun loadViewerHistory() {
        val snapshot = mutableState.value
        val address = snapshot.viewerAddress
        if (address.isBlank()) return
        val funds = fetchAccountFunds(snapshot.network, address)
        val hidden = snapshot.viewerHidden.toSet()
        val body = try {
            fetchXrplWinHistory(snapshot.network, address, viewerHistoryLimit(hidden.size))
        } catch (error: Exception) {
            rememberViewer(address, funds, null, explain(error))
            return
        }
        if (body == null || !body.trimStart().startsWith("{")) {
            rememberViewer(address, funds, null, "Could not reach XRPLWin.")
            return
        }
        val entries = try {
            visibleHistory(parseHistory(body), hidden, VIEWER_HISTORY_PAGE)
        } catch (error: Exception) {
            rememberViewer(address, funds, null, explain(error))
            return
        }
        val label = if (entries.size == 1) "transaction" else "transactions"
        rememberViewer(address, funds, entries, "XRPLWin: ${entries.size} $label.")
    }

    private fun rememberViewer(
        address: String,
        funds: AccountFunds?,
        entries: List<AccountActivity>?,
        notice: String,
    ) {
        update { current ->
            if (current.viewerAddress != address) {
                current
            } else {
                current.copy(
                    viewerBalanceDrops = funds?.balanceDrops ?: current.viewerBalanceDrops,
                    viewerReserveDrops = funds?.reserveDrops ?: current.viewerReserveDrops,
                    viewerHistory = entries ?: current.viewerHistory,
                    notice = notice,
                )
            }
        }
    }

    fun clearViewer() {
        update {
            it.copy(
                viewerAddress = "",
                viewerBalanceDrops = -1,
                viewerReserveDrops = 0,
                viewerHistory = emptyList(),
                viewerHidden = emptyList(),
                notice = "",
            )
        }
    }

    fun hideViewerTransaction(hash: String) {
        update { snapshot ->
            snapshot.copy(viewerHidden = (snapshot.viewerHidden + hash).distinct())
        }
    }

    fun unhideViewerTransactions() {
        update { it.copy(viewerHidden = emptyList(), notice = "Hidden transactions are visible.") }
    }

    fun refresh(vaultId: String) {
        val current = vault(vaultId) ?: return
        val token = synchronized(lock) { noticeToken }
        val account = fetchAccountSnapshot(mutableState.value.network, current.address)
        if (account == null || account.sequence < 0) {
            announce(token, "Could not reach the ledger.")
            return
        }
        updateVault(vaultId) { vault ->
            val fromLedger = account.signers.isNotEmpty()
            vault.copy(
                balanceDrops = account.balanceDrops,
                sequence = account.sequence,
                quorum = account.quorum ?: vault.quorum,
                signers = if (fromLedger) account.signers else vault.signers,
                masterDisabled = account.masterDisabled,
            )
        }
        announce(token, "Ledger updated.")
    }

    fun refreshAll() {
        mutableState.value.vaults.forEach { refresh(it.id) }
    }

    fun fund(vaultId: String) {
        val vault = vault(vaultId) ?: return
        if (mutableState.value.network != NETWORK_TESTNET) {
            update { it.copy(notice = "The faucet is only on testnet.") }
            return
        }
        try {
            ledger.fundTestnet(vault.address)
            update { it.copy(notice = "Testnet faucet accepted the request.") }
            refresh(vaultId)
        } catch (error: Exception) {
            update { it.copy(notice = explain(error)) }
        }
    }

    fun publish(vaultId: String) {
        val vault = vault(vaultId) ?: return
        val master = masterSeed(vaultId)
        if (master == null) {
            update { it.copy(notice = "This watch does not hold the vault master key.") }
            return
        }
        if (vault.signers.isEmpty()) {
            update { it.copy(notice = "Add at least one signer.") }
            return
        }
        val weight = vault.signers.sumOf { it.weight }
        if (vault.quorum !in 1..weight) {
            update { it.copy(notice = "Quorum must be between 1 and $weight.") }
            return
        }
        try {
            val network = mutableState.value.network
            val account = ledger.account(network, vault.address)
            val listResult = ledger.submit(
                network,
                engine.signerList(
                    account = vault.address,
                    feeDrops = 12,
                    sequence = account.sequence,
                    quorum = vault.quorum,
                    signers = vault.signers.map { it.address to it.weight },
                    master = master,
                ),
            )
            if (!listResult.success) {
                update { it.copy(notice = listResult.result) }
                return
            }
            val lockResult = ledger.submit(
                network,
                engine.disableMaster(
                    account = vault.address,
                    feeDrops = 12,
                    sequence = account.sequence + 1,
                    master = master,
                ),
            )
            refresh(vaultId)
            val notice = if (lockResult.success) {
                "Signer list published and master key disabled."
            } else {
                "Signer list published. Master lock: ${lockResult.result}"
            }
            update { it.copy(notice = notice) }
        } catch (error: Exception) {
            update { it.copy(notice = explain(error)) }
        }
    }

    fun isClassicAddress(raw: String): Boolean = engine.isValidAddress(raw.trim())

    fun saveAddress(nickname: String, addressRaw: String, tag: String) {
        val name = nickname.trim()
        if (name.isBlank() || !engine.isValidAddress(addressRaw)) {
            update { it.copy(notice = "Enter a nickname and a classic address.") }
            return
        }
        val address = engine.canonicalAddress(addressRaw)
        val entry = AddressBookEntry(name, address, tag.trim())
        update { snapshot ->
            val rest = snapshot.addressBook.filterNot { it.address == address && it.nickname == name }
            snapshot.copy(addressBook = listOf(entry) + rest, notice = "Address saved.")
        }
    }

    fun pay(
        vaultId: String,
        destinationRaw: String,
        amountRaw: String,
        tagRaw: String = "",
    ): PayAttempt {
        val vault = vault(vaultId) ?: return PayAttempt(PayOutcome.REJECTED)
        if (!engine.isValidAddress(destinationRaw)) {
            update { it.copy(notice = "Destination is not a classic address.") }
            return PayAttempt(PayOutcome.REJECTED)
        }
        val drops = parseXrpToDrops(amountRaw)
        if (drops == null) {
            update { it.copy(notice = "Enter an XRP amount with at most 6 decimals.") }
            return PayAttempt(PayOutcome.REJECTED)
        }
        val funds = fetchAccountFunds(mutableState.value.network, vault.address)
        if (funds == null) {
            update { it.copy(notice = "Could not read the spend amount.") }
            return PayAttempt(PayOutcome.REJECTED)
        }
        val available = spendableDrops(funds.balanceDrops, funds.reserveDrops)
        if (drops > available) {
            return PayAttempt(PayOutcome.OVER_SPEND)
        }
        if (funds.sequence < 0) {
            update { it.copy(notice = "Could not read the account sequence.") }
            return PayAttempt(PayOutcome.REJECTED)
        }
        updateVault(vaultId) { it.copy(balanceDrops = funds.balanceDrops, sequence = funds.sequence) }
        val destination = engine.canonicalAddress(destinationRaw)
        val openFee = fetchNetworkFeeDrops(mutableState.value.network)
        val fee = openFee * (vault.signers.size.coerceAtLeast(1) + 1L)
        val tag = destinationTagOrMemo(tagRaw)
        val proposal = Proposal(
            id = newId("p"),
            destination = destination,
            amountDrops = drops,
            feeDrops = fee,
            sequence = funds.sequence,
            destinationTag = tag.first,
            memo = tag.second,
            createdAtMs = System.currentTimeMillis(),
        )
        updateVault(vaultId) { it.copy(proposals = it.proposals + proposal) }
        val summary = formatDropsExact(drops) + " to " + shortAddress(destination)
        onSignatureRequested(vaultId, proposal.id, summary)
        replaceNotice("Signature requested. Unlock the watch to sign.")
        return PayAttempt(PayOutcome.CREATED, proposal.id)
    }

    fun signAndSubmit(vaultId: String, proposalId: String) {
        sign(vaultId, proposalId)
        val vault = vault(vaultId) ?: return
        val proposal = vault.proposals.find { it.id == proposalId } ?: return
        if (proposal.status == PROPOSAL_OPEN && quorumMet(vault, proposal)) {
            submit(vaultId, proposalId)
        }
    }

    fun sign(vaultId: String, proposalId: String) {
        val vault = vault(vaultId) ?: return
        val proposal = vault.proposals.find { it.id == proposalId } ?: return
        if (proposal.status != PROPOSAL_OPEN) return
        if (vault.signers.none { it.address == signerAddress }) {
            replaceNotice("This watch is not a signer on the vault.")
            return
        }
        if (proposal.signatures.any { it.account == signerAddress }) {
            replaceNotice("This watch already signed.")
            return
        }
        if (ownsWallet(vault)) {
            updateProposal(vaultId, proposalId) {
                it.copy(signatures = it.signatures + StoredSignature(signerAddress, "master", "approved"))
            }
            onSignatureCleared(proposalId)
            replaceNotice("Signed. Sending the payment.")
            return
        }
        val payment = engine.payment(
            account = vault.address,
            destination = proposal.destination,
            amountDrops = proposal.amountDrops,
            feeDrops = proposal.feeDrops,
            sequence = proposal.sequence,
            destinationTag = proposal.destinationTag,
            memo = proposal.memo,
        )
        val signature = engine.sign(signerSeed, payment)
        updateProposal(vaultId, proposalId) { it.copy(signatures = it.signatures + signature) }
        onSignatureCleared(proposalId)
        replaceNotice("Signed. More signatures are needed before it can be sent.")
    }

    fun importSignature(vaultId: String, payload: String) {
        val parts = payload.trim().split("|")
        if (parts.size != 3 || !engine.isValidAddress(parts[0]) || parts[1].isBlank() || parts[2].isBlank()) {
            update { it.copy(notice = "Signature format is address|public key|signature.") }
            return
        }
        val vault = vault(vaultId) ?: return
        val proposal = vault.proposals.lastOrNull { it.status == PROPOSAL_OPEN }
        if (proposal == null) {
            update { it.copy(notice = "There is no open payment.") }
            return
        }
        val stored = StoredSignature(
            account = engine.canonicalAddress(parts[0]),
            publicKey = parts[1].trim(),
            signature = parts[2].trim(),
        )
        if (proposal.signatures.any { it.account == stored.account }) {
            update { it.copy(notice = "That signer already signed.") }
            return
        }
        updateProposal(vaultId, proposal.id) { it.copy(signatures = it.signatures + stored) }
        update { it.copy(notice = "Signature imported.") }
    }

    fun exportSignature(vaultId: String, proposalId: String) {
        val proposal = vault(vaultId)?.proposals?.find { it.id == proposalId } ?: return
        val own = proposal.signatures.find { it.account == signerAddress }
        if (own == null) {
            update { it.copy(notice = "Sign the payment before exporting.") }
            return
        }
        if (own.signature == "approved") {
            update { it.copy(notice = "This wallet signs with its own key.") }
            return
        }
        update { it.copy(notice = "${own.account}|${own.publicKey}|${own.signature}") }
    }

    fun submit(vaultId: String, proposalId: String) {
        val vault = vault(vaultId) ?: return
        val proposal = vault.proposals.find { it.id == proposalId } ?: return
        if (!quorumMet(vault, proposal)) {
            replaceNotice("Quorum is not met yet.")
            return
        }
        replaceNotice("Submitting.")
        try {
            val network = mutableState.value.network
            val account = fetchAccountSnapshot(network, vault.address)
            if (account == null || account.sequence < 0) {
                replaceNotice("Could not reach the ledger.")
                return
            }
            if (account.sequence != proposal.sequence) {
                updateProposal(vaultId, proposalId) {
                    it.copy(status = PROPOSAL_FAILED, result = "Sequence changed. Create the payment again.")
                }
                replaceNotice("Sequence changed. Create the payment again.")
                return
            }
            val fee = if (ownsWallet(vault)) {
                maxOf(proposal.feeDrops, fetchNetworkFeeDrops(network))
            } else {
                proposal.feeDrops
            }
            val payment = engine.payment(
                account = vault.address,
                destination = proposal.destination,
                amountDrops = proposal.amountDrops,
                feeDrops = fee,
                sequence = proposal.sequence,
                destinationTag = proposal.destinationTag,
                memo = proposal.memo,
            )
            val blob = if (ownsWallet(vault)) {
                val master = masterSeed(vaultId)
                if (master == null) {
                    replaceNotice("This watch does not hold the wallet key.")
                    return
                }
                engine.signOwned(master, payment).signedTransactionBytes().hexValue()
            } else {
                engine.combine(payment, proposal.signatures).signedTransactionBytes().hexValue()
            }
            val outcome = submitSignedBlob(network, blob)
            if (outcome == null) {
                replaceNotice("The ledger did not accept the payment.")
                return
            }
            var validated: String? = null
            if (outcome.code == "tesSUCCESS" && outcome.hash.isNotBlank()) {
                repeat(4) {
                    if (validated == null) {
                        Thread.sleep(2_000)
                        validated = fetchValidatedResult(network, outcome.hash)
                    }
                }
            }
            val sent = validated == "tesSUCCESS"
            val note = when {
                sent -> "Sent. " + outcome.hash
                validated != null -> validated + " " + outcome.hash
                outcome.code == "tesSUCCESS" && outcome.hash.isNotBlank() ->
                    "Submitted. The ledger has not validated it yet. " + outcome.hash
                outcome.hash.isNotBlank() -> outcome.code + " " + outcome.message + " " + outcome.hash
                else -> outcome.message
            }
            updateProposal(vaultId, proposalId) {
                it.copy(
                    status = when {
                        sent -> PROPOSAL_SUBMITTED
                        validated != null -> PROPOSAL_FAILED
                        outcome.code == "tesSUCCESS" || outcome.code.startsWith("ter") -> PROPOSAL_OPEN
                        else -> PROPOSAL_FAILED
                    },
                    result = note,
                )
            }
            if (sent) {
                fetchAccountSnapshot(network, vault.address)?.let { latest ->
                    if (latest.sequence >= 0) {
                        updateVault(vaultId) { it.copy(balanceDrops = latest.balanceDrops, sequence = latest.sequence) }
                    }
                }
            }
            replaceNotice(note)
        } catch (error: Exception) {
            replaceNotice(explain(error))
        }
    }

    private fun announce(token: Int, message: String) {
        synchronized(lock) {
            if (noticeToken != token) return
            noticeToken += 1
            update { it.copy(notice = message) }
        }
    }

    private fun replaceNotice(message: String) {
        synchronized(lock) {
            noticeToken += 1
            update { it.copy(notice = message) }
        }
    }

    private fun ownsWallet(vault: Vault): Boolean {
        return vault.holdsMaster && !vault.masterDisabled && vault.address == signerAddress
    }

    private fun masterSeed(vaultId: String): Seed? {
        val file = File(masterDir, vaultId)
        if (!file.exists()) return null
        return readSeed(file)
    }

    private fun vault(id: String): Vault? = mutableState.value.vaults.find { it.id == id }

    private fun updateVault(id: String, block: (Vault) -> Vault) {
        update { snapshot ->
            snapshot.copy(vaults = snapshot.vaults.map { if (it.id == id) block(it) else it })
        }
    }

    private fun updateProposal(vaultId: String, proposalId: String, block: (Proposal) -> Proposal) {
        updateVault(vaultId) { vault ->
            vault.copy(
                proposals = vault.proposals.map { if (it.id == proposalId) block(it) else it },
            )
        }
    }

    private fun update(block: (WalletSnapshot) -> WalletSnapshot) {
        synchronized(lock) {
            val next = block(mutableState.value)
            mutableState.value = next
            persist(next)
        }
    }

    private fun load(): WalletSnapshot {
        val stored = if (!store.exists()) {
            WalletSnapshot()
        } else {
            try {
                json.decodeFromString<WalletSnapshot>(store.readText())
            } catch (_: Exception) {
                WalletSnapshot()
            }
        }
        return stored.copy(signerAddress = signerAddress, notice = "")
    }

    private fun persist(snapshot: WalletSnapshot) {
        directory.mkdirs()
        val tmp = File(directory, "wallet.json.tmp")
        tmp.writeText(json.encodeToString(WalletSnapshot.serializer(), snapshot.copy(notice = "")))
        if (store.exists() && !store.delete()) {
            tmp.delete()
            return
        }
        if (!tmp.renameTo(store)) {
            store.writeText(tmp.readText())
            tmp.delete()
        }
    }

    private fun explain(error: Exception): String {
        val text = error.message?.lineSequence()?.firstOrNull()?.take(120)
        return text?.ifBlank { "Ledger request failed." } ?: "Ledger request failed."
    }

    private fun newId(prefix: String): String = prefix + "-" + UUID.randomUUID().toString().take(8)
}
