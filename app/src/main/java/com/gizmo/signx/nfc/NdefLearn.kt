package com.gizmo.signx.nfc

import java.nio.charset.StandardCharsets

/**
 * Writable NFC Forum Type 4 tag, used only while SignX is asking for NFC.
 *
 * The command sequence follows the same NDEF tag application phones already use
 * to write a sticker. That learn path is adapted from TapDrop 0.3.1
 * (https://github.com/harshtripathi272/tapdrop), Apache License 2.0.
 */
internal class NdefLearnSession(
    private val onLearned: (ByteArray) -> Unit,
) {
    private val file = ByteArray(MAX_FILE)
    private var fileLen = 0
    private var selected = NONE
    private var learning = false
    private var saved = false
    private var written = 0

    fun handle(apdu: ByteArray?, accepting: Boolean): ByteArray {
        if (apdu == null || apdu.size < 4) return NOT_SUPPORTED.copyOf()
        val ins = apdu[1].toInt() and 0xFF
        val p1 = apdu[2].toInt() and 0xFF
        val p2 = apdu[3].toInt() and 0xFF
        when (ins) {
            0xA4 -> {
                val data = body(apdu)
                if (p1 == 0x04) {
                    return if (data.contentEquals(NDEF_AID)) begin(accepting) else NOT_FOUND.copyOf()
                }
                if (fileLen > 0 && data.size == 2 && (data[0].toInt() and 0xFF) == 0xE1) {
                    when (data[1].toInt() and 0xFF) {
                        0x03 -> {
                            selected = CC
                            return OK.copyOf()
                        }
                        0x04 -> {
                            selected = NDEF
                            return OK.copyOf()
                        }
                    }
                }
                return NOT_FOUND.copyOf()
            }
            0xB0 -> {
                if (selected == NONE) return NOT_FOUND.copyOf()
                val source = if (selected == CC) capabilityContainer() else file
                val length = if (selected == CC) source.size else fileLen
                val offset = (p1 shl 8) or p2
                var le = if (apdu.size > 4) apdu[4].toInt() and 0xFF else 0
                if (le == 0) le = 256
                if (offset > length) return WRONG_PARAMS.copyOf()
                val count = minOf(le, length - offset)
                val out = ByteArray(count + 2)
                source.copyInto(out, 0, offset, offset + count)
                out[count] = 0x90.toByte()
                out[count + 1] = 0x00
                return out
            }
            0xD6 -> {
                if (!learning || selected != NDEF) return DENIED.copyOf()
                val data = body(apdu)
                val offset = (p1 shl 8) or p2
                if (data.isEmpty() || offset + data.size > MAX_FILE) return WRONG_LENGTH.copyOf()
                data.copyInto(file, offset)
                if (offset + data.size > 2) written = maxOf(written, offset + data.size)
                val messageLen = ((file[0].toInt() and 0xFF) shl 8) or (file[1].toInt() and 0xFF)
                fileLen = minOf(MAX_FILE, 2 + messageLen)
                if (offset == 0 && messageLen > 0 && written >= 2 + messageLen && !saved) {
                    saved = true
                    onLearned(file.copyOfRange(2, 2 + messageLen))
                }
                return OK.copyOf()
            }
            else -> return NOT_SUPPORTED.copyOf()
        }
    }

    private fun begin(accepting: Boolean): ByteArray {
        selected = NONE
        saved = false
        written = 0
        learning = accepting
        if (!learning) {
            fileLen = 0
            return NOT_FOUND.copyOf()
        }
        file.fill(0)
        fileLen = 2
        return OK.copyOf()
    }

    private fun capabilityContainer(): ByteArray {
        return byteArrayOf(
            0x00, 0x0F, 0x20, 0x00, 0x3B, 0x00, 0x34,
            0x04, 0x06, 0xE1.toByte(), 0x04,
            (MAX_FILE shr 8).toByte(), MAX_FILE.toByte(),
            0x00, if (learning) 0x00 else 0xFF.toByte(),
        )
    }

    private fun body(apdu: ByteArray): ByteArray {
        if (apdu.size < 5) return ByteArray(0)
        val length = apdu[4].toInt() and 0xFF
        if (apdu.size < 5 + length) return ByteArray(0)
        return apdu.copyOfRange(5, 5 + length)
    }

    private companion object {
        const val MAX_FILE = 0x0800
        const val NONE = 0
        const val CC = 1
        const val NDEF = 2
        val NDEF_AID = byteArrayOf(
            0xD2.toByte(), 0x76, 0x00, 0x00, 0x85.toByte(), 0x01, 0x01,
        )
        val OK = byteArrayOf(0x90.toByte(), 0x00)
        val NOT_FOUND = byteArrayOf(0x6A, 0x82.toByte())
        val WRONG_PARAMS = byteArrayOf(0x6B, 0x00)
        val WRONG_LENGTH = byteArrayOf(0x67, 0x00)
        val DENIED = byteArrayOf(0x69, 0x82.toByte())
        val NOT_SUPPORTED = byteArrayOf(0x6D, 0x00)
    }
}

internal fun ndefPlainText(message: ByteArray): String? {
    val parts = mutableListOf<String>()
    var pos = 0
    try {
        while (pos < message.size) {
            val header = message[pos++].toInt() and 0xFF
            val typeLen = message[pos++].toInt() and 0xFF
            val payloadLen = if (header and 0x10 != 0) {
                message[pos++].toInt() and 0xFF
            } else {
                val length = ((message[pos].toInt() and 0xFF) shl 24) or
                    ((message[pos + 1].toInt() and 0xFF) shl 16) or
                    ((message[pos + 2].toInt() and 0xFF) shl 8) or
                    (message[pos + 3].toInt() and 0xFF)
                pos += 4
                length
            }
            val idLen = if (header and 0x08 != 0) message[pos++].toInt() and 0xFF else 0
            if (payloadLen < 0 || pos + typeLen + idLen + payloadLen > message.size) return null
            val type = message.copyOfRange(pos, pos + typeLen).toString(StandardCharsets.US_ASCII)
            pos += typeLen + idLen
            val text = recordText(header and 0x07, type, message, pos, payloadLen)
            if (!text.isNullOrBlank()) parts += text
            pos += payloadLen
            if (header and 0x40 != 0) break
        }
    } catch (_: RuntimeException) {
        return null
    }
    return parts.joinToString("\n").ifBlank { null }
}

private fun recordText(tnf: Int, type: String, message: ByteArray, offset: Int, length: Int): String? {
    if (tnf == 0x01 && type == "T" && length >= 1) {
        val status = message[offset].toInt() and 0xFF
        val language = status and 0x3F
        val start = offset + 1 + language
        if (start > offset + length) return null
        val charset = if (status and 0x80 != 0) Charsets.UTF_16 else Charsets.UTF_8
        return message.copyOfRange(start, offset + length).toString(charset)
    }
    if (tnf == 0x01 && type == "U" && length >= 1) {
        val prefixes = arrayOf(
            "", "http://www.", "https://www.", "http://", "https://", "tel:", "mailto:",
        )
        val code = message[offset].toInt() and 0xFF
        val prefix = if (code < prefixes.size) prefixes[code] else ""
        val rest = message.copyOfRange(offset + 1, offset + length).toString(Charsets.UTF_8)
        return prefix + rest
    }
    if (tnf == 0x02 || tnf == 0x04) {
        return message.copyOfRange(offset, offset + length).toString(Charsets.UTF_8)
    }
    return null
}
