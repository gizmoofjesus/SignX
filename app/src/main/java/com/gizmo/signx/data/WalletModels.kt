package com.gizmo.signx.data

import kotlinx.serialization.Serializable

@Serializable
data class WalletSnapshot(
    val network: String = NETWORK_TESTNET,
    val link: String = LINK_AUTO,
    val haptics: Boolean = true,
    val signerAddress: String = "",
    val vaults: List<Vault> = emptyList(),
    val history: List<AccountActivity> = emptyList(),
    val hiddenTransactions: List<String> = emptyList(),
    val viewerAddress: String = "",
    val viewerBalanceDrops: Long = -1,
    val viewerReserveDrops: Long = 0,
    val viewerHistory: List<AccountActivity> = emptyList(),
    val viewerHidden: List<String> = emptyList(),
    val viewedWallets: List<String> = emptyList(),
    val seenKeyNfcSlogan: Boolean = false,
    val addressBook: List<AddressBookEntry> = emptyList(),
    val notice: String = "",
)

@Serializable
data class AddressBookEntry(
    val nickname: String,
    val address: String,
    val destinationTag: String = "",
)

enum class PayOutcome {
    CREATED,
    OVER_SPEND,
    REJECTED,
}

data class PayAttempt(
    val outcome: PayOutcome,
    val proposalId: String = "",
)

@Serializable
data class Vault(
    val id: String,
    val address: String,
    val holdsMaster: Boolean = false,
    val masterDisabled: Boolean = false,
    val quorum: Int = 1,
    val signers: List<VaultSigner> = emptyList(),
    val balanceDrops: Long = -1,
    val sequence: Long = -1,
    val proposals: List<Proposal> = emptyList(),
)

@Serializable
data class VaultSigner(
    val address: String,
    val weight: Int,
)

@Serializable
data class Proposal(
    val id: String,
    val destination: String,
    val amountDrops: Long,
    val feeDrops: Long,
    val sequence: Long,
    val destinationTag: Long? = null,
    val memo: String = "",
    val signatures: List<StoredSignature> = emptyList(),
    val status: String = PROPOSAL_OPEN,
    val result: String = "",
    val createdAtMs: Long = 0,
)

@Serializable
data class AccountActivity(
    val hash: String,
    val type: String,
    val summary: String,
    val result: String = "",
)

@Serializable
data class StoredSignature(
    val account: String,
    val publicKey: String,
    val signature: String,
)

const val NETWORK_TESTNET = "testnet"
const val NETWORK_MAINNET = "mainnet"
const val LINK_AUTO = "auto"
const val LINK_WIFI = "wifi"
const val LINK_CELLULAR = "cellular"
const val LINK_PHONE = "phone"

fun recentAddresses(current: List<String>, address: String): List<String> {
    if (address.isBlank()) return current.take(5)
    return (listOf(address) + current.filterNot { it == address }).take(5)
}

fun nextLink(current: String): String {
    return when (current) {
        LINK_AUTO -> LINK_WIFI
        LINK_WIFI -> LINK_CELLULAR
        LINK_CELLULAR -> LINK_PHONE
        else -> LINK_AUTO
    }
}
const val PROPOSAL_OPEN = "open"
const val PROPOSAL_SUBMITTED = "submitted"
const val PROPOSAL_FAILED = "failed"

fun collectedWeight(vault: Vault, proposal: Proposal): Int {
    val signed = proposal.signatures.map { it.account }.toSet()
    return vault.signers.filter { it.address in signed }.sumOf { it.weight }
}

fun quorumMet(vault: Vault, proposal: Proposal): Boolean {
    return proposal.signatures.isNotEmpty() && collectedWeight(vault, proposal) >= vault.quorum
}
