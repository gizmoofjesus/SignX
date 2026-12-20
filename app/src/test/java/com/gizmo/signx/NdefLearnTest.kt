package com.gizmo.signx

import com.gizmo.signx.nfc.NdefLearnSession
import com.gizmo.signx.nfc.ndefPlainText
import com.gizmo.signx.xrpl.nfcDestination
import com.gizmo.signx.xrpl.nfcSeed
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class NdefLearnTest {
    @Test
    fun learnsATextRecordWrittenByAPhone() {
        val address = "rPT1Sjq2YGrBMTttX4GZHjKu9dyfzbpAYe"
        val message = textRecord(address)
        var learned: ByteArray? = null
        val session = NdefLearnSession { learned = it }
        assertEquals(listOf(0x6A, 0x82), status(session.handle(selectAid(), accepting = false)))
        assertEquals(listOf(0x90, 0x00), status(session.handle(selectAid(), accepting = true)))
        assertEquals(listOf(0x90, 0x00), status(session.handle(selectFile(0x04), accepting = true)))
        assertEquals(listOf(0x90, 0x00), status(session.handle(update(0, byteArrayOf(0, 0)), accepting = true)))
        assertEquals(listOf(0x90, 0x00), status(session.handle(update(2, message), accepting = true)))
        val length = byteArrayOf((message.size shr 8).toByte(), message.size.toByte())
        assertEquals(listOf(0x90, 0x00), status(session.handle(update(0, length), accepting = true)))
        assertEquals(address, ndefPlainText(learned!!))
        assertEquals(address, nfcDestination(ndefPlainText(learned!!)!!))
    }

    @Test
    fun readsAFamilySeedFromLearnedText() {
        val seed = "sEdTM1uX8pu2do5XvTnutH6HsouMaM2"
        assertEquals(seed, nfcSeed(ndefPlainText(textRecord(seed))!!))
        assertNull(ndefPlainText(byteArrayOf(0x01)))
    }

    private fun status(reply: ByteArray): List<Int> = reply.takeLast(2).map { it.toInt() and 0xFF }

    private fun selectAid(): ByteArray {
        val aid = byteArrayOf(0xD2.toByte(), 0x76, 0x00, 0x00, 0x85.toByte(), 0x01, 0x01)
        return byteArrayOf(0x00, 0xA4.toByte(), 0x04, 0x00, aid.size.toByte()) + aid
    }

    private fun selectFile(id: Int): ByteArray {
        return byteArrayOf(0x00, 0xA4.toByte(), 0x00, 0x0C, 0x02, 0xE1.toByte(), id.toByte())
    }

    private fun update(offset: Int, data: ByteArray): ByteArray {
        return byteArrayOf(
            0x00,
            0xD6.toByte(),
            (offset shr 8).toByte(),
            offset.toByte(),
            data.size.toByte(),
        ) + data
    }

    private fun textRecord(text: String): ByteArray {
        val body = "en".toByteArray() + text.toByteArray()
        val payload = byteArrayOf(0x02) + body
        return byteArrayOf(
            0xD1.toByte(),
            0x01,
            payload.size.toByte(),
            'T'.code.toByte(),
        ) + payload
    }
}
