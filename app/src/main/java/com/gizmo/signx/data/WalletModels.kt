package com.gizmo.signx.data

import kotlinx.serialization.Serializable

@Serializable
data class WalletSnapshot(
    val network: String = NETWORK_TESTNET,
    val haptics: Boolean = true,
    val signerAddress: String = "",
    val vaults: List<Vault> = emptyList(),
    val notice: String = "",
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
    val signatures: List<StoredSignature> = emptyList(),
    val status: String = PROPOSAL_OPEN,
    val result: String = "",
    val createdAtMs: Long = 0,
)

@Serializable
data class StoredSignature(
    val account: String,
    val publicKey: String,
    val signature: String,
)

const val NETWORK_TESTNET = "testnet"
const val NETWORK_MAINNET = "mainnet"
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
