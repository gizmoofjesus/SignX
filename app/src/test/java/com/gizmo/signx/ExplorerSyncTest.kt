package com.gizmo.signx

import com.gizmo.signx.data.AccountActivity
import com.gizmo.signx.data.Vault
import com.gizmo.signx.data.VaultSigner
import com.gizmo.signx.xrpl.AccountFunds
import com.gizmo.signx.xrpl.RemotePayment
import com.gizmo.signx.xrpl.RemoteSigner
import com.gizmo.signx.xrpl.ExplorerSync
import com.gizmo.signx.xrpl.accountFunds
import com.gizmo.signx.xrpl.networkFeeDrops
import com.gizmo.signx.xrpl.parseLedgerSubmit
import com.gizmo.signx.xrpl.validatedResult
import com.gizmo.signx.xrpl.formatDropCount
import com.gizmo.signx.xrpl.formatDrops
import com.gizmo.signx.xrpl.formatDropsDigits
import com.gizmo.signx.xrpl.formatDropsExact
import com.gizmo.signx.xrpl.parseBalanceDrops
import com.gizmo.signx.xrpl.parseHistory
import com.gizmo.signx.xrpl.parsePayments
import com.gizmo.signx.xrpl.parseReserveDrops
import com.gizmo.signx.xrpl.parseSignerList
import com.gizmo.signx.xrpl.reservedHoldDrops
import com.gizmo.signx.xrpl.signRequestsForVaults
import com.gizmo.signx.xrpl.spendableDrops
import com.gizmo.signx.xrpl.viewerHistoryLimit
import com.gizmo.signx.xrpl.visibleHistory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ExplorerSyncTest {
    @Test
    fun readsAnXrpscanPaymentThatStillNeedsThisWatch() {
        val json = """
            {
              "transactions": [
                {
                  "Account": "rVault",
                  "Destination": "rDest",
                  "Amount": {"value": "1500000", "currency": "XRP"},
                  "Fee": "48",
                  "Sequence": 4,
                  "TransactionType": "Payment",
                  "hash": "ABCDEF1234567890",
                  "validated": false,
                  "Signers": [
                    {"Signer": {"Account": "rOther", "SigningPubKey": "ED", "TxnSignature": "SIG"}}
                  ],
                  "meta": {"TransactionResult": "tefBAD_QUORUM"}
                }
              ]
            }
        """.trimIndent()
        val payments = parsePayments(json)
        assertEquals(1, payments.size)
        assertEquals(1_500_000L, payments[0].amountDrops)
        assertEquals("rOther", payments[0].signedBy.single().account)
        val list = parseSignerList(
            """
            {"signers":{"threshold":2,"weights":[{"address":"rWatch","weight":1},{"address":"rOther","weight":1}]}}
            """.trimIndent(),
        )
        assertEquals(2, list?.quorum)
        val open = signRequestsForVaults(
            watch = "rWatch",
            payments = payments,
            vaults = listOf(
                Vault(
                    id = "v1",
                    address = "rVault",
                    quorum = 2,
                    signers = listOf(VaultSigner("rWatch", 1), VaultSigner("rOther", 1)),
                ),
            ),
        )
        assertEquals("v1", open.single().first)
    }

    @Test
    fun skipsAPaymentThisWatchAlreadySigned() {
        val payment = RemotePayment(
            account = "rVault",
            destination = "rDest",
            amountDrops = 10,
            feeDrops = 12,
            sequence = 1,
            hash = "abc",
            result = "tefBAD_QUORUM",
            signedBy = listOf(RemoteSigner("rWatch", "ED", "SIG")),
        )
        val open = signRequestsForVaults(
            watch = "rWatch",
            payments = listOf(payment),
            vaults = listOf(
                Vault(
                    id = "v1",
                    address = "rVault",
                    signers = listOf(VaultSigner("rWatch", 1)),
                ),
            ),
        )
        assertTrue(open.isEmpty())
    }

    @Test
    fun readsTheLedgerWhenTheExplorersDoNotAnswer() {
        val ledger = """
            {"result":{"status":"success","transactions":[
              {"tx":{"Account":"rVault","Destination":"rDest","Amount":"1500000","Fee":"48","Sequence":4,"TransactionType":"Payment","hash":"ABCDEF1234567890"},
               "meta":{"TransactionResult":"tefBAD_QUORUM"},"validated":false}
            ]}}
        """.trimIndent()
        val batch = ExplorerSync(fetch = { null }, ledger = { _, _ -> ledger })
            .load("testnet", "rWatch111111111111111111111", emptyList())
        assertEquals("Ledger", batch?.source)
        assertEquals(1, batch?.payments?.size)
        assertEquals(1_500_000L, batch?.payments?.single()?.amountDrops)
        assertTrue(batch?.note?.contains("XRPSCAN") == true)
        assertTrue(batch?.note?.contains("XRPLWin") != true)
    }

    @Test
    fun signRequestsAskXrpscanThenBithomp() {
        val urls = mutableListOf<String>()
        ExplorerSync(
            fetch = { url ->
                urls += url
                null
            },
            ledger = { _, _ -> """{"result":{"status":"success","transactions":[]}}""" },
        ).load("mainnet", "rPT1Sjq2YGrBMTttX4GZHjKu9dyfzbpAYe", emptyList())
        assertEquals(
            listOf(
                "https://api.xrpscan.com/api/v1/account/rPT1Sjq2YGrBMTttX4GZHjKu9dyfzbpAYe/transactions",
                "https://bithomp.com/api/v2/transactions/rPT1Sjq2YGrBMTttX4GZHjKu9dyfzbpAYe?limit=25&includeRawTransactions=true&excludeFailures=false",
            ),
            urls,
        )
    }

    @Test
    fun readsXrplWinHistoryAndKeepsEveryTransactionType() {
        val json = """
            {"result":{"transactions":[
              {"tx":{"Account":"rWatch","Destination":"rDestxxxxxxxxxxxxxxxxxxxx","Amount":"2500000","TransactionType":"Payment","hash":"PAYHASH"},
               "meta":{"TransactionResult":"tesSUCCESS"}},
              {"tx":{"Account":"rWatch","TransactionType":"TrustSet","hash":"TRUSTHASH"},
               "meta":{"TransactionResult":"tesSUCCESS"}}
            ]}}
        """.trimIndent()
        val history = parseHistory(json)
        assertEquals(2, history.size)
        assertEquals("2.5 XRP to rDes…xxxx", history[0].summary)
        assertEquals("TrustSet", history[1].summary)
        assertEquals(
            1_250_000L,
            parseBalanceDrops("""{"result":{"account_data":{"Balance":"1250000"},"status":"success"}}"""),
        )
        assertEquals(0L, parseBalanceDrops("""{"result":{"error":"actNotFound","status":"error"}}"""))
        val hidden = setOf("PAYHASH")
        assertEquals(listOf("TRUSTHASH"), history.filter { it.hash !in hidden }.map { it.hash })
        assertEquals(listOf("PAYHASH"), history.filter { it.hash in hidden }.map { it.hash })
    }

    @Test
    fun viewerRefreshFillsTheSpotsHiddenTransactionsLeft() {
        assertEquals(25, viewerHistoryLimit(0))
        assertEquals(28, viewerHistoryLimit(3))
        assertEquals(50, viewerHistoryLimit(25))
        assertEquals(400, viewerHistoryLimit(500))
        val entries = (1..6).map { AccountActivity(hash = "h$it", type = "Payment", summary = "x") }
        assertEquals(
            listOf("h1", "h4", "h5"),
            visibleHistory(entries, setOf("h2", "h3"), page = 3).map { it.hash },
        )
        assertEquals(
            listOf("h4", "h5", "h6"),
            visibleHistory(entries, setOf("h1", "h2", "h3"), page = 3).map { it.hash },
        )
    }

    @Test
    fun splitsTheBalanceIntoSpendableAndReserve() {
        val info = """{"result":{"account_data":{"Balance":"12500000","OwnerCount":2,"Sequence":"42"},"status":"success"}}"""
        val funds = accountFunds(info, 1_000_000, 200_000)
        assertEquals(42L, funds?.sequence)
        assertEquals(12_500_000L, funds?.balanceDrops)
        assertEquals(1_400_000L, funds?.reserveDrops)
        assertEquals(11_100_000L, spendableDrops(funds!!.balanceDrops, funds.reserveDrops))
        assertEquals(1_400_000L, reservedHoldDrops(funds.balanceDrops, funds.reserveDrops))
        assertEquals("11.100000", formatDropsDigits(11_100_000))
        assertEquals("11.100000 XRP", formatDropsExact(11_100_000))
        assertEquals("1.4 XRP", formatDrops(1_400_000))
        assertEquals("1.400000 XRP\n1,400,000 drops", formatDropsExact(1_400_000) + "\n" + formatDropCount(1_400_000))
        assertEquals(0L, spendableDrops(500_000, 1_000_000))
        assertEquals(500_000L, reservedHoldDrops(500_000, 1_000_000))
        assertEquals(
            AccountFunds(0, 0),
            accountFunds("""{"result":{"error":"actNotFound","status":"error"}}""", 1_000_000, 200_000),
        )
        assertEquals(
            1_000_000L to 200_000L,
            parseReserveDrops("""{"result":{"state":{"validated_ledger":{"reserve_base":1000000,"reserve_inc":200000}}}}"""),
        )
        assertEquals(
            1_000_000L to 200_000L,
            parseReserveDrops("""{"result":{"info":{"validated_ledger":{"reserve_base_xrp":1,"reserve_inc_xrp":0.2}}}}"""),
        )
        assertEquals(
            12L,
            networkFeeDrops("""{"result":{"state":{"load_factor":256,"load_base":256,"validated_ledger":{"base_fee":12}}}}"""),
        )
        val submitted = parseLedgerSubmit(
            """{"result":{"engine_result":"tesSUCCESS","engine_result_message":"The transaction was applied.","tx_json":{"hash":"ABCDEF"}}}""",
        )
        assertEquals("tesSUCCESS", submitted?.code)
        assertEquals("ABCDEF", submitted?.hash)
        assertEquals(
            "tesSUCCESS",
            validatedResult("""{"result":{"validated":true,"meta":{"TransactionResult":"tesSUCCESS"}}}"""),
        )
        assertEquals(
            null,
            validatedResult("""{"result":{"error":"txnNotFound"}}"""),
        )
    }
}
