package com.gizmo.signx

import com.gizmo.signx.xrpl.nfcDestination
import com.gizmo.signx.xrpl.nfcPublic
import com.gizmo.signx.xrpl.nfcRecordText
import com.gizmo.signx.xrpl.nfcSeed
import com.gizmo.signx.xrpl.overSpend
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NfcPayloadTest {
    private val address = "rPT1Sjq2YGrBMTttX4GZHjKu9dyfzbpAYe"
    private val seed = "sEdTM1uX8pu2do5XvTnutH6HsouMaM2"

    @Test
    fun readsAnAddressFromNfcText() {
        val payload = byteArrayOf(0x02) + "en$address".toByteArray()
        val text = nfcRecordText("T", payload)
        assertEquals(address, nfcDestination(text))
        assertEquals(address, nfcPublic("https://xrpscan.com/account/$address"))
        assertEquals(
            "ED" + "ab".repeat(32),
            nfcPublic("key ED" + "ab".repeat(32)),
        )
        assertNull(nfcDestination("no address here"))
        assertNull(nfcPublic(seed))
    }

    @Test
    fun readsAFamilySeedAndComparesTheSpendAmount() {
        assertEquals(seed, nfcSeed("wallet $seed"))
        assertNull(nfcSeed(address))
        assertFalse(overSpend(1_000_000, 1_000_000))
        assertTrue(overSpend(1_000_001, 1_000_000))
    }
}
