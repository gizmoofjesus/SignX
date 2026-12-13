package com.gizmo.signx

import com.gizmo.signx.data.Vault
import com.gizmo.signx.data.VaultSigner
import com.gizmo.signx.xrpl.RemotePayment
import com.gizmo.signx.xrpl.RemoteSigner
import com.gizmo.signx.xrpl.parsePayments
import com.gizmo.signx.xrpl.parseSignerList
import com.gizmo.signx.xrpl.signRequestsForVaults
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
}
