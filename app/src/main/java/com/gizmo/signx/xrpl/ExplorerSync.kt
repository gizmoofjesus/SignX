package com.gizmo.signx.xrpl

import com.gizmo.signx.WatchLink
import com.gizmo.signx.data.AccountActivity
import com.gizmo.signx.data.NETWORK_MAINNET
import com.gizmo.signx.data.VaultSigner
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import java.math.BigDecimal
import java.math.RoundingMode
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
    val note: String = "",
)

class ExplorerSync(
    private val fetch: (String) -> String? = ::fetchJson,
    private val ledger: (String, String) -> String? = ::fetchAccountTx,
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
        val fromLedger = ledger(network, watch)
        if (fromLedger != null && (looksLikeFeed(fromLedger) || fromLedger.contains("actNotFound"))) {
            return SyncBatch(
                source = "Ledger",
                payments = parsePayments(fromLedger),
                signerLists = emptyMap(),
                signerAccounts = emptyList(),
                note = "XRPSCAN and Bithomp did not return transactions. Checked the ledger.",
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
        )
    } else {
        listOf(
            "XRPSCAN" to "https://testnet.xrpscan.com/api/v1/account/$encoded/transactions",
            "Bithomp" to "https://test.bithomp.com/api/v2/transactions/$encoded?limit=25&includeRawTransactions=true&excludeFailures=false",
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

internal fun parseHistory(json: String): List<AccountActivity> {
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
        val source = (obj["tx"] as? JsonObject) ?: (obj["tx_json"] as? JsonObject) ?: obj
        val type = text(source, "TransactionType") ?: return@mapNotNull null
        val hash = text(source, "hash") ?: text(obj, "hash") ?: return@mapNotNull null
        val meta = (obj["meta"] as? JsonObject) ?: (source["meta"] as? JsonObject)
        val result = meta?.let { text(it, "TransactionResult") }.orEmpty()
        val destination = text(source, "Destination").orEmpty()
        val drops = dropsOf(source["Amount"] ?: source["DeliverMax"])
        val summary = if (type.equals("Payment", ignoreCase = true) && drops != null && destination.isNotBlank()) {
            formatDrops(drops) + " to " + shortAddress(destination)
        } else {
            type
        }
        AccountActivity(hash = hash, type = type, summary = summary, result = result)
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

internal fun fetchAccountTx(network: String, address: String): String? {
    if (!address.matches(Regex("r[1-9A-HJ-NP-Za-km-z]{24,34}"))) return null
    val endpoint = if (network == NETWORK_MAINNET) {
        "https://xrplcluster.com/"
    } else {
        "https://s.altnet.rippletest.net:51234/"
    }
    return postAccountTx(endpoint, address)
}

internal const val VIEWER_HISTORY_PAGE = 25

internal fun viewerHistoryLimit(hiddenCount: Int): Int {
    return (VIEWER_HISTORY_PAGE + hiddenCount.coerceAtLeast(0)).coerceAtMost(400)
}

internal fun visibleHistory(
    entries: List<AccountActivity>,
    hidden: Set<String>,
    page: Int = VIEWER_HISTORY_PAGE,
): List<AccountActivity> {
    return entries.filter { it.hash !in hidden }.take(page)
}

internal fun fetchXrplWinHistory(network: String, address: String, limit: Int = VIEWER_HISTORY_PAGE): String? {
    if (!address.matches(Regex("r[1-9A-HJ-NP-Za-km-z]{24,34}"))) return null
    val endpoint = if (network == NETWORK_MAINNET) {
        "https://xrplcluster.com/explorer/xrplwin"
    } else {
        "https://s.altnet.rippletest.net:51234/"
    }
    val bounded = limit.coerceIn(1, 400)
    val body = """{"method":"account_tx","params":[{"account":"$address","limit":$bounded,"binary":false}]}"""
    return postLedger(endpoint, body)
}

internal fun fetchAccountBalance(network: String, address: String): Long? {
    if (!address.matches(Regex("r[1-9A-HJ-NP-Za-km-z]{24,34}"))) return null
    val endpoint = if (network == NETWORK_MAINNET) {
        "https://xrplcluster.com/"
    } else {
        "https://s.altnet.rippletest.net:51234/"
    }
    val body = """{"method":"account_info","params":[{"account":"$address","ledger_index":"validated"}]}"""
    val json = postLedger(endpoint, body) ?: return null
    return parseBalanceDrops(json)
}

internal fun parseBalanceDrops(json: String): Long? {
    val result = (parseRoot(json) as? JsonObject)?.get("result") as? JsonObject ?: return null
    if (text(result, "error") == "actNotFound") return 0L
    val data = result["account_data"] as? JsonObject ?: return null
    return text(data, "Balance")?.toLongOrNull()
}

internal data class AccountFunds(
    val balanceDrops: Long,
    val reserveDrops: Long,
    val sequence: Long = -1,
)

internal fun fetchAccountFunds(network: String, address: String): AccountFunds? {
    if (!address.matches(Regex("r[1-9A-HJ-NP-Za-km-z]{24,34}"))) return null
    val endpoint = if (network == NETWORK_MAINNET) {
        "https://xrplcluster.com/"
    } else {
        "https://s.altnet.rippletest.net:51234/"
    }
    val info = postLedger(
        endpoint,
        """{"method":"account_info","params":[{"account":"$address","ledger_index":"validated"}]}""",
    ) ?: return null
    val state = postLedger(endpoint, """{"method":"server_state","params":[{}]}""")
    val rates = state?.let(::parseReserveDrops) ?: (1_000_000L to 200_000L)
    return accountFunds(info, rates.first, rates.second)
}

internal fun accountFunds(infoJson: String, reserveBase: Long, reserveInc: Long): AccountFunds? {
    val result = (parseRoot(infoJson) as? JsonObject)?.get("result") as? JsonObject ?: return null
    if (text(result, "error") == "actNotFound") return AccountFunds(0, 0)
    val data = result["account_data"] as? JsonObject ?: return null
    val balance = text(data, "Balance")?.toLongOrNull() ?: return null
    val owners = (text(data, "OwnerCount")?.toIntOrNull() ?: 0).coerceAtLeast(0)
    val sequence = text(data, "Sequence")?.toLongOrNull() ?: -1L
    val reserve = reserveBase.coerceAtLeast(0) + owners.toLong() * reserveInc.coerceAtLeast(0)
    return AccountFunds(balance, reserve, sequence)
}

internal fun parseAccountSnapshot(json: String): AccountSnapshot? {
    val result = (parseRoot(json) as? JsonObject)?.get("result") as? JsonObject ?: return null
    if (text(result, "error") == "actNotFound") {
        return AccountSnapshot(0, -1, null, emptyList(), false)
    }
    val data = result["account_data"] as? JsonObject ?: return null
    val balance = text(data, "Balance")?.toLongOrNull() ?: return null
    val sequence = text(data, "Sequence")?.toLongOrNull() ?: return null
    val flags = text(data, "Flags")?.toLongOrNull() ?: 0L
    val list = (data["signer_lists"] as? JsonArray)?.firstOrNull() as? JsonObject
    val quorum = list?.let { text(it, "SignerQuorum")?.toIntOrNull() }
    val signers = (list?.get("SignerEntries") as? JsonArray).orEmpty().mapNotNull { row ->
        val entry = ((row as? JsonObject)?.get("SignerEntry") as? JsonObject) ?: return@mapNotNull null
        val address = text(entry, "Account") ?: return@mapNotNull null
        val weight = text(entry, "SignerWeight")?.toIntOrNull() ?: return@mapNotNull null
        VaultSigner(address, weight)
    }
    return AccountSnapshot(
        balanceDrops = balance,
        sequence = sequence,
        quorum = quorum,
        signers = signers,
        masterDisabled = flags and 0x00100000L != 0L,
    )
}

internal fun fetchAccountSnapshot(network: String, address: String): AccountSnapshot? {
    if (!address.matches(Regex("r[1-9A-HJ-NP-Za-km-z]{24,34}"))) return null
    val json = postLedger(ledgerEndpoint(network), accountInfoBody(address)) ?: return null
    return parseAccountSnapshot(json)
}

internal fun networkFeeDrops(json: String): Long {
    val result = (parseRoot(json) as? JsonObject)?.get("result") as? JsonObject ?: return 12L
    val state = result["state"] as? JsonObject ?: return 12L
    val ledger = state["validated_ledger"] as? JsonObject
    val base = ledger?.let { text(it, "base_fee") }?.toLongOrNull() ?: 12L
    val factor = text(state, "load_factor")?.toLongOrNull() ?: 1L
    val loadBase = (text(state, "load_base")?.toLongOrNull() ?: 1L).coerceAtLeast(1L)
    return (base * factor / loadBase).coerceAtLeast(base).coerceAtLeast(12L)
}

internal fun fetchNetworkFeeDrops(network: String): Long {
    val json = postLedger(ledgerEndpoint(network), """{"method":"server_state","params":[{}]}""") ?: return 12L
    return networkFeeDrops(json)
}

internal data class LedgerSubmit(
    val code: String,
    val message: String,
    val hash: String,
)

internal fun parseLedgerSubmit(json: String): LedgerSubmit? {
    val result = (parseRoot(json) as? JsonObject)?.get("result") as? JsonObject ?: return null
    val code = text(result, "engine_result") ?: return null
    val message = text(result, "engine_result_message").orEmpty().ifBlank { code }
    val hash = ((result["tx_json"] as? JsonObject)?.let { text(it, "hash") }).orEmpty()
    return LedgerSubmit(code, message, hash)
}

internal fun submitSignedBlob(network: String, txBlob: String): LedgerSubmit? {
    if (!txBlob.matches(Regex("[0-9A-Fa-f]+"))) return null
    val body = """{"method":"submit","params":[{"tx_blob":"$txBlob"}]}"""
    val json = postLedger(ledgerEndpoint(network), body) ?: return null
    return parseLedgerSubmit(json)
}

internal fun validatedResult(json: String): String? {
    val result = (parseRoot(json) as? JsonObject)?.get("result") as? JsonObject ?: return null
    if (text(result, "validated") != "true") return null
    val meta = result["meta"] as? JsonObject ?: return null
    return text(meta, "TransactionResult")
}

internal fun fetchValidatedResult(network: String, hash: String): String? {
    if (!hash.matches(Regex("[0-9A-Fa-f]{64}"))) return null
    val body = """{"method":"tx","params":[{"transaction":"$hash","binary":false}]}"""
    val json = postLedger(ledgerEndpoint(network), body) ?: return null
    return validatedResult(json)
}

private fun ledgerEndpoint(network: String): String {
    return if (network == NETWORK_MAINNET) {
        "https://xrplcluster.com/"
    } else {
        "https://s.altnet.rippletest.net:51234/"
    }
}

private fun accountInfoBody(address: String): String {
    return """{"method":"account_info","params":[{"account":"$address","ledger_index":"validated"}]}"""
}

internal fun parseOwnerCount(json: String): Int {
    val result = (parseRoot(json) as? JsonObject)?.get("result") as? JsonObject ?: return 0
    val data = result["account_data"] as? JsonObject ?: return 0
    return text(data, "OwnerCount")?.toIntOrNull() ?: 0
}

internal fun parseReserveDrops(json: String): Pair<Long, Long>? {
    val result = (parseRoot(json) as? JsonObject)?.get("result") as? JsonObject ?: return null
    val ledger = (result["state"] as? JsonObject)?.get("validated_ledger") as? JsonObject
        ?: (result["info"] as? JsonObject)?.get("validated_ledger") as? JsonObject
        ?: return null
    val base = text(ledger, "reserve_base") ?: text(ledger, "reserve_base_xrp") ?: return null
    val inc = text(ledger, "reserve_inc") ?: text(ledger, "reserve_inc_xrp") ?: return null
    val baseDrops = dropsFromReserveField(base) ?: return null
    val incDrops = dropsFromReserveField(inc) ?: return null
    return baseDrops to incDrops
}

private fun dropsFromReserveField(raw: String): Long? {
    val amount = try {
        BigDecimal(raw)
    } catch (_: NumberFormatException) {
        return null
    }
    if (amount.signum() < 0) return null
    val drops = if (amount < BigDecimal("10000")) {
        amount.multiply(BigDecimal("1000000"))
    } else {
        amount
    }
    return try {
        drops.setScale(0, RoundingMode.HALF_UP).longValueExact()
    } catch (_: ArithmeticException) {
        null
    }
}

private fun postAccountTx(endpoint: String, address: String): String? {
    val body = """{"method":"account_tx","params":[{"account":"$address","limit":25,"binary":false}]}"""
    return postLedger(endpoint, body)
}

private fun postLedger(endpoint: String, body: String): String? {
    return postLedgerOnce(endpoint, body) ?: postLedgerOnce(endpoint, body)
}

private fun postLedgerOnce(endpoint: String, body: String): String? {
    var connection: HttpURLConnection? = null
    return try {
        connection = WatchLink.open(URI(endpoint).toURL()) as HttpURLConnection
        connection.requestMethod = "POST"
        connection.doOutput = true
        connection.connectTimeout = 20_000
        connection.readTimeout = 20_000
        connection.setRequestProperty("Content-Type", "application/json")
        connection.setRequestProperty("Accept", "application/json")
        connection.outputStream.use { it.write(body.toByteArray()) }
        val code = connection.responseCode
        val stream = if (code in 200..299) connection.inputStream else connection.errorStream
        val text = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
        if (code !in 200..299 && !text.contains("actNotFound")) null else text
    } catch (_: Exception) {
        null
    } finally {
        connection?.disconnect()
    }
}

internal fun fetchJson(url: String): String? {
    var connection: HttpURLConnection? = null
    return try {
        connection = WatchLink.open(URI(url).toURL()) as HttpURLConnection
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
    } finally {
        connection?.disconnect()
    }
}
