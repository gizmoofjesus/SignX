package com.gizmo.signx.xrpl

import com.gizmo.signx.data.NETWORK_MAINNET
import com.gizmo.signx.data.VaultSigner
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import java.net.HttpURLConnection
import java.net.URI
import java.net.URLEncoder

data class RemoteSigner(
    val account: String,
    val publicKey: String,
    val signature: String,
)

data class RemotePayment(
    val account: String,
    val destination: String,
    val amountDrops: Long,
    val feeDrops: Long,
    val sequence: Long,
    val hash: String,
    val result: String,
    val signedBy: List<RemoteSigner>,
)

data class RemoteSignerList(
    val quorum: Int,
    val signers: List<VaultSigner>,
)

data class SyncBatch(
    val source: String,
    val payments: List<RemotePayment>,
    val signerLists: Map<String, RemoteSignerList>,
    val signerAccounts: List<String>,
)

class ExplorerSync(
    private val fetch: (String) -> String? = ::fetchJson,
) {
    fun load(network: String, watch: String, extraAccounts: List<String>): SyncBatch? {
        for ((name, url) in transactionSources(network, watch)) {
            val body = fetch(url) ?: continue
            if (!looksLikeFeed(body)) continue
            val payments = parsePayments(body).toMutableList()
            val accounts = (payments.map { it.account } + extraAccounts + signerAccounts(network, watch))
                .map { it.trim() }
                .filter { it.isNotBlank() && it != watch }
                .distinct()
                .take(6)
            val lists = mutableMapOf<String, RemoteSignerList>()
            accounts.forEach { account ->
                val settingsUrl = settingsUrl(network, name, account)
                val settings = fetch(settingsUrl)
                if (settings != null) {
                    parseSignerList(settings)?.let { lists[account] = it }
                }
                val txUrl = transactionsUrl(network, name, account)
                val txBody = fetch(txUrl)
                if (txBody != null && looksLikeFeed(txBody)) {
                    payments += parsePayments(txBody)
                }
            }
            return SyncBatch(
                source = name,
                payments = payments.distinctBy { it.hash },
                signerLists = lists,
                signerAccounts = accounts.filter { account ->
                    lists[account]?.signers?.any { it.address == watch } == true ||
                        payments.any { it.account == account && it.signedBy.any { signer -> signer.account == watch } }
                },
            )
        }
        return null
    }

    private fun signerAccounts(network: String, watch: String): List<String> {
        val encoded = encode(watch)
        val url = if (network == NETWORK_MAINNET) {
            "https://bithomp.com/api/v2/accounts?signer=$encoded&limit=20"
        } else {
            "https://test.bithomp.com/api/v2/accounts?signer=$encoded&limit=20"
        }
        val body = fetch(url) ?: return emptyList()
        return parseAccountAddresses(body)
    }
}

internal fun signRequestsForVaults(
    watch: String,
    payments: List<RemotePayment>,
    vaults: List<com.gizmo.signx.data.Vault>,
): List<Pair<String, RemotePayment>> {
    return payments.mapNotNull { payment ->
        val vault = vaults.find { it.address == payment.account } ?: return@mapNotNull null
        if (vault.signers.none { it.address == watch }) return@mapNotNull null
        if (payment.signedBy.any { it.account == watch }) return@mapNotNull null
        if (payment.result == "tesSUCCESS" || payment.result.startsWith("tec")) return@mapNotNull null
        vault.id to payment
    }.distinctBy { it.second.hash }
}

internal fun signRequests(watch: String, batch: SyncBatch): List<RemotePayment> {
    return batch.payments.filter { payment ->
        val list = batch.signerLists[payment.account] ?: return@filter false
        if (list.signers.none { it.address == watch }) return@filter false
        if (payment.signedBy.any { it.account == watch }) return@filter false
        payment.result != "tesSUCCESS" && !payment.result.startsWith("tec")
    }.distinctBy { it.hash }
}

internal fun transactionSources(network: String, address: String): List<Pair<String, String>> {
    val encoded = encode(address)
    return if (network == NETWORK_MAINNET) {
        listOf(
            "XRPSCAN" to "https://api.xrpscan.com/api/v1/account/$encoded/transactions",
            "Bithomp" to "https://bithomp.com/api/v2/transactions/$encoded?limit=25&includeRawTransactions=true&excludeFailures=false",
            "XRPLWin" to "https://analyzer.xrpl.win/api/v1/account/search/$encoded",
        )
    } else {
        listOf(
            "XRPSCAN" to "https://testnet.xrpscan.com/api/v1/account/$encoded/transactions",
            "Bithomp" to "https://test.bithomp.com/api/v2/transactions/$encoded?limit=25&includeRawTransactions=true&excludeFailures=false",
            "XRPLWin" to "https://analyzer.xrpl.win/api/v1/account/search/$encoded",
        )
    }
}

internal fun transactionsUrl(network: String, source: String, address: String): String {
    return transactionSources(network, address).first { it.first == source }.second
}

internal fun settingsUrl(network: String, source: String, address: String): String {
    val encoded = encode(address)
    return when (source) {
        "Bithomp" -> if (network == NETWORK_MAINNET) {
            "https://bithomp.com/api/v2/account/$encoded"
        } else {
            "https://test.bithomp.com/api/v2/account/$encoded"
        }
        else -> if (network == NETWORK_MAINNET) {
            "https://api.xrpscan.com/api/v1/account/$encoded/settings"
        } else {
            "https://testnet.xrpscan.com/api/v1/account/$encoded/settings"
        }
    }
}

internal fun parsePayments(json: String): List<RemotePayment> {
    val root = parseRoot(json) ?: return emptyList()
    val rows = when (root) {
        is JsonArray -> root
        is JsonObject -> root["transactions"] as? JsonArray
            ?: (root["result"] as? JsonObject)?.get("transactions") as? JsonArray
            ?: return emptyList()
        else -> return emptyList()
    }
    return rows.mapNotNull { row ->
        val obj = row as? JsonObject ?: return@mapNotNull null
        val raw = (obj["rawTransaction"] as? JsonPrimitive)?.content
        val tx = if (raw != null) parseRoot(raw) as? JsonObject else null
        val source = tx ?: (obj["tx"] as? JsonObject) ?: (obj["tx_json"] as? JsonObject) ?: obj
        val type = text(source, "TransactionType") ?: text(obj, "type") ?: return@mapNotNull null
        if (!type.equals("Payment", ignoreCase = true)) return@mapNotNull null
        val account = text(source, "Account")
            ?: (source["specification"] as? JsonObject)?.let { spec ->
                (spec["source"] as? JsonObject)?.let { text(it, "address") }
            }
            ?: (obj["specification"] as? JsonObject)?.let { spec ->
                (spec["source"] as? JsonObject)?.let { text(it, "address") }
            }
            ?: return@mapNotNull null
        val destination = text(source, "Destination")
            ?: (obj["specification"] as? JsonObject)?.let { spec ->
                (spec["destination"] as? JsonObject)?.let { text(it, "address") }
            }
            ?: return@mapNotNull null
        val drops = dropsOf(source["Amount"] ?: source["DeliverMax"])
            ?: (obj["specification"] as? JsonObject)?.let { spec ->
                xrpValueToDrops((spec["source"] as? JsonObject)?.get("maxAmount"))
            }
            ?: return@mapNotNull null
        val fee = text(source, "Fee")?.toLongOrNull()
            ?: xrpTextToDrops((obj["outcome"] as? JsonObject)?.let { text(it, "fee") })
            ?: 0L
        val sequence = text(source, "Sequence")?.toLongOrNull()
            ?: text(obj, "sequence")?.toLongOrNull()
            ?: return@mapNotNull null
        val hash = text(source, "hash") ?: text(obj, "hash") ?: text(obj, "id") ?: return@mapNotNull null
        val meta = (obj["meta"] as? JsonObject) ?: (source["meta"] as? JsonObject)
        val result = meta?.let { text(it, "TransactionResult") }
            ?: (obj["outcome"] as? JsonObject)?.let { text(it, "result") }
            ?: ""
        RemotePayment(
            account = account,
            destination = destination,
            amountDrops = drops,
            feeDrops = fee,
            sequence = sequence,
            hash = hash,
            result = result,
            signedBy = signersOf(source),
        )
    }
}

internal fun parseSignerList(json: String): RemoteSignerList? {
    val root = parseRoot(json) as? JsonObject ?: return null
    val xrpscan = root["signers"] as? JsonObject
    if (xrpscan != null) {
        val weights = xrpscan["weights"] as? JsonArray ?: return null
        val signers = weights.mapNotNull { row ->
            val obj = row as? JsonObject ?: return@mapNotNull null
            val address = text(obj, "address") ?: return@mapNotNull null
            val weight = text(obj, "weight")?.toIntOrNull() ?: return@mapNotNull null
            VaultSigner(address, weight)
        }
        val quorum = text(xrpscan, "threshold")?.toIntOrNull() ?: return null
        if (signers.isEmpty()) return null
        return RemoteSignerList(quorum, signers)
    }
    val list = root["signerList"] as? JsonObject
        ?: ((root["account"] as? JsonObject)?.get("signerList") as? JsonObject)
        ?: return null
    val entries = list["signerEntries"] as? JsonArray ?: return null
    val signers = entries.mapNotNull { row ->
        val obj = row as? JsonObject ?: return@mapNotNull null
        val entry = (obj["signerEntry"] as? JsonObject) ?: obj
        val address = text(entry, "account") ?: text(entry, "address") ?: return@mapNotNull null
        val weight = text(entry, "signerWeight")?.toIntOrNull()
            ?: text(entry, "weight")?.toIntOrNull()
            ?: return@mapNotNull null
        VaultSigner(address, weight)
    }
    val quorum = text(list, "signerQuorum")?.toIntOrNull() ?: return null
    if (signers.isEmpty()) return null
    return RemoteSignerList(quorum, signers)
}

internal fun parseAccountAddresses(json: String): List<String> {
    val root = parseRoot(json) as? JsonObject ?: return emptyList()
    val rows = root["accounts"] as? JsonArray ?: return emptyList()
    return rows.mapNotNull { row ->
        val obj = row as? JsonObject ?: return@mapNotNull null
        text(obj, "account") ?: text(obj, "address")
    }
}

internal fun looksLikeFeed(json: String): Boolean {
    val trimmed = json.trimStart()
    if (!trimmed.startsWith("{") && !trimmed.startsWith("[")) return false
    return parsePayments(json).isNotEmpty() ||
        trimmed.contains("\"transactions\"") ||
        trimmed.startsWith("[")
}

private fun signersOf(tx: JsonObject): List<RemoteSigner> {
    val rows = tx["Signers"] as? JsonArray ?: return emptyList()
    return rows.mapNotNull { row ->
        val wrapped = row as? JsonObject ?: return@mapNotNull null
        val signer = (wrapped["Signer"] as? JsonObject) ?: wrapped
        val account = text(signer, "Account") ?: return@mapNotNull null
        RemoteSigner(
            account = account,
            publicKey = text(signer, "SigningPubKey").orEmpty(),
            signature = text(signer, "TxnSignature").orEmpty(),
        )
    }
}

private fun dropsOf(element: JsonElement?): Long? {
    return when (element) {
        is JsonPrimitive -> element.content.toLongOrNull() ?: parseXrpToDrops(element.content)
        is JsonObject -> {
            val currency = text(element, "currency") ?: return null
            if (!currency.equals("XRP", ignoreCase = true)) return null
            val value = text(element, "value") ?: return null
            if (value.contains('.')) parseXrpToDrops(value) else value.toLongOrNull()
        }
        else -> null
    }
}

private fun xrpValueToDrops(element: JsonElement?): Long? {
    val obj = element as? JsonObject ?: return null
    val currency = text(obj, "currency") ?: return null
    if (!currency.equals("XRP", ignoreCase = true)) return null
    return xrpTextToDrops(text(obj, "value"))
}

private fun xrpTextToDrops(value: String?): Long? {
    if (value.isNullOrBlank()) return null
    return parseXrpToDrops(value)
}

private fun text(obj: JsonObject, key: String): String? {
    val primitive = obj[key] as? JsonPrimitive ?: return null
    return primitive.content
}

private fun parseRoot(json: String): JsonElement? {
    return try {
        Json.parseToJsonElement(json)
    } catch (_: Exception) {
        null
    }
}

private fun encode(address: String): String = URLEncoder.encode(address, Charsets.UTF_8.name())

internal fun fetchJson(url: String): String? {
    return try {
        val connection = URI(url).toURL().openConnection() as HttpURLConnection
        connection.requestMethod = "GET"
        connection.connectTimeout = 15_000
        connection.readTimeout = 15_000
        connection.setRequestProperty("Accept", "application/json")
        connection.setRequestProperty("User-Agent", "SignX")
        val code = connection.responseCode
        val stream = if (code in 200..299) connection.inputStream else connection.errorStream
        val text = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
        if (code !in 200..299) null else text
    } catch (_: Exception) {
        null
    }
}
