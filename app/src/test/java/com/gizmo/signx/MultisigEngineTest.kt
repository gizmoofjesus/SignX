package com.gizmo.signx

import com.gizmo.signx.xrpl.MultisigEngine
import com.gizmo.signx.xrpl.familySeed
import com.gizmo.signx.xrpl.parseXrpToDrops
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.xrpl.xrpl4j.crypto.keys.Base58EncodedSecret
import org.xrpl.xrpl4j.crypto.keys.Seed

class MultisigEngineTest {
    @Test
    fun twoSignersProduceASubmitBlob() {
        val engine = MultisigEngine()
        val alice = Seed.ed25519Seed()
        val bob = Seed.ed25519Seed()
        val vault = Seed.ed25519Seed()
        val destination = Seed.ed25519Seed()
        val payment = engine.payment(
            account = engine.addressOf(vault),
            destination = engine.addressOf(destination),
            amountDrops = 1_500_000,
            feeDrops = 48,
            sequence = 4,
        )
        val first = engine.sign(alice, payment)
        val second = engine.sign(bob, payment)
        assertNotEquals(first.signature, second.signature)
        val signed = engine.combine(payment, listOf(first, second))
        assertTrue(signed.signedTransactionBytes().length() > 0)
        assertEquals(64, signed.hash().value().length)
    }

    @Test
    fun familySeedRestoresTheSameAddress() {
        val engine = MultisigEngine()
        val seed = Seed.ed25519Seed()
        val encoded = familySeed(seed)
        val restored = Seed.fromBase58EncodedSecret(Base58EncodedSecret.of(encoded))
        assertTrue(encoded.startsWith("s"))
        assertEquals(engine.addressOf(seed), engine.addressOf(restored))
    }

    @Test
    fun parsesXrpAmountsToDrops() {
        assertEquals(1_500_000L, parseXrpToDrops("1.5"))
        assertEquals(1L, parseXrpToDrops("0.000001"))
        assertEquals(null, parseXrpToDrops("0"))
        assertEquals(null, parseXrpToDrops("1.0000001"))
    }
}
