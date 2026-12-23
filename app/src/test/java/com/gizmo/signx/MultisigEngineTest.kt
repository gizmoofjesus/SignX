package com.gizmo.signx

import com.gizmo.signx.data.LINK_AUTO
import com.gizmo.signx.data.LINK_CELLULAR
import com.gizmo.signx.data.LINK_PHONE
import com.gizmo.signx.data.LINK_WIFI
import com.gizmo.signx.data.nextLink
import com.gizmo.signx.data.recentAddresses
import com.gizmo.signx.xrpl.MultisigEngine
import com.gizmo.signx.xrpl.familySeed
import com.gizmo.signx.xrpl.seedFromFamily
import com.gizmo.signx.xrpl.appendAmount
import com.gizmo.signx.xrpl.formatDropsExact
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
        val imported = seedFromFamily(encoded)
        assertEquals(engine.addressOf(seed), imported?.let { engine.addressOf(it) })
        assertEquals(null, seedFromFamily("not-a-seed"))
    }

    @Test
    fun publicKeyResolvesWithoutTheSecret() {
        val engine = MultisigEngine()
        val seed = Seed.ed25519Seed()
        val address = engine.addressOf(seed)
        val publicKey = seed.deriveKeyPair().publicKey().base16Value()
        assertEquals(address, engine.accountFromPublic(publicKey))
        assertEquals(address, engine.accountFromPublic(address))
        assertEquals(null, engine.accountFromPublic(familySeed(seed)))
    }

    @Test
    fun ownedWalletSignsWithItsOwnKey() {
        val engine = MultisigEngine()
        val wallet = Seed.ed25519Seed()
        val destination = Seed.ed25519Seed()
        val payment = engine.payment(
            account = engine.addressOf(wallet),
            destination = engine.addressOf(destination),
            amountDrops = 1_000_000,
            feeDrops = 12,
            sequence = 1,
        )
        val signed = engine.signOwned(wallet, payment)
        assertTrue(signed.signedTransactionBytes().length() > 0)
        assertEquals(engine.addressOf(wallet), signed.signedTransaction().account().value())
    }

    @Test
    fun connectionCyclesThroughWifiCellularAndPhone() {
        assertEquals(LINK_WIFI, nextLink(LINK_AUTO))
        assertEquals(LINK_CELLULAR, nextLink(LINK_WIFI))
        assertEquals(LINK_PHONE, nextLink(LINK_CELLULAR))
        assertEquals(LINK_AUTO, nextLink(LINK_PHONE))
        assertEquals(listOf("r3", "r2", "r1"), recentAddresses(listOf("r2", "r1"), "r3"))
        assertEquals(listOf("r2", "r1"), recentAddresses(listOf("r1", "r2"), "r2"))
        assertEquals(
            listOf("r6", "r5", "r4", "r3", "r2"),
            recentAddresses(listOf("r5", "r4", "r3", "r2", "r1"), "r6"),
        )
    }

    @Test
    fun parsesXrpAmountsToDrops() {
        assertEquals("1.500000 XRP", formatDropsExact(1_500_000))
        assertEquals("0.000001 XRP", formatDropsExact(1))
        assertEquals(1_500_000L, parseXrpToDrops("1.5"))
        assertEquals(1L, parseXrpToDrops("0.000001"))
        assertEquals(null, parseXrpToDrops("0"))
        assertEquals(null, parseXrpToDrops("1.0000001"))
        assertEquals("1.25", appendAmount(appendAmount(appendAmount("0", "1"), "."), "2").let { appendAmount(it, "5") })
        assertEquals("1.250000", appendAmount("1.250000", "1"))
        assertEquals("1.25", appendAmount("1.250", "⌫"))
    }
}
