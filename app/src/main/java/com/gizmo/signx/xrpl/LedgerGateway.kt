package com.gizmo.signx.xrpl

import com.gizmo.signx.WatchLink
import com.gizmo.signx.data.NETWORK_MAINNET
import com.gizmo.signx.data.VaultSigner
import okhttp3.HttpUrl.Companion.toHttpUrl
import org.xrpl.xrpl4j.client.XrplClient
import org.xrpl.xrpl4j.crypto.signing.SingleSignedTransaction
import org.xrpl.xrpl4j.model.client.accounts.AccountInfoRequestParams
import org.xrpl.xrpl4j.model.client.common.LedgerSpecifier
import org.xrpl.xrpl4j.model.transactions.Address
import org.xrpl.xrpl4j.model.transactions.Transaction
import java.net.HttpURLConnection
import java.net.URI

data class AccountSnapshot(
    val balanceDrops: Long,
    val sequence: Long,
    val quorum: Int?,
    val signers: List<VaultSigner>,
    val masterDisabled: Boolean,
)

data class SubmitOutcome(
    val success: Boolean,
    val result: String,
    val hash: String,
)

class LedgerGateway {
    fun account(network: String, classicAddress: String): AccountSnapshot {
        val info = client(network).accountInfo(
            AccountInfoRequestParams.builder()
                .account(Address.of(classicAddress))
                .ledgerSpecifier(LedgerSpecifier.VALIDATED)
                .build(),
        )
        val data = info.accountData()
        val list = data.signerLists().firstOrNull()
        return AccountSnapshot(
            balanceDrops = data.balance().value().toLong(),
            sequence = data.sequence().toLong(),
            quorum = list?.signerQuorum()?.toInt(),
            signers = list?.signerEntries()?.map { entry ->
                VaultSigner(
                    address = entry.signerEntry().account().value(),
                    weight = entry.signerEntry().signerWeight().toInt(),
                )
            }.orEmpty(),
            masterDisabled = data.flags().lsfDisableMaster(),
        )
    }

    fun <T : Transaction> submit(network: String, signed: SingleSignedTransaction<T>): SubmitOutcome {
        val result = client(network).submit(signed)
        val code = result.engineResult()
        return SubmitOutcome(
            success = code == "tesSUCCESS",
            result = result.engineResultMessage().ifBlank { code },
            hash = result.transactionResult().hash().value(),
        )
    }

    fun submitMultisigned(
        network: String,
        signed: org.xrpl.xrpl4j.crypto.signing.MultiSignedTransaction<*>,
    ): SubmitOutcome {
        val result = client(network).submitMultisigned(signed)
        val code = result.engineResult()
        return SubmitOutcome(
            success = code == "tesSUCCESS",
            result = result.engineResultMessage().ifBlank { code },
            hash = result.transaction().hash().value(),
        )
    }

    fun fundTestnet(address: String): String {
        val connection = WatchLink.open(URI("https://faucet.altnet.rippletest.net/accounts").toURL()) as HttpURLConnection
        try {
            connection.requestMethod = "POST"
            connection.connectTimeout = 20_000
            connection.readTimeout = 20_000
            connection.doOutput = true
            connection.setRequestProperty("Content-Type", "application/json")
            val body = """{"destination":"$address"}"""
            connection.outputStream.use { it.write(body.toByteArray()) }
            val stream = if (connection.responseCode in 200..299) connection.inputStream else connection.errorStream
            val text = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
            if (connection.responseCode !in 200..299) {
                error(text.ifBlank { "Faucet returned ${connection.responseCode}" })
            }
            return text
        } finally {
            connection.disconnect()
        }
    }

    private fun client(network: String): XrplClient {
        val url = if (network == NETWORK_MAINNET) {
            "https://xrplcluster.com/"
        } else {
            "https://s.altnet.rippletest.net:51234/"
        }
        WatchLink.prepare()
        return XrplClient(url.toHttpUrl())
    }

    }
