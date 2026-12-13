package com.gizmo.signalwear.mesh

import java.io.ByteArrayOutputStream
import java.security.MessageDigest
import java.security.PrivateKey
import java.security.PublicKey
import java.security.Signature
import java.util.zip.Deflater
import java.util.zip.Inflater

internal const val TYPE_ANNOUNCE = 0x01
internal const val TYPE_MESSAGE = 0x02
internal const val TYPE_FRAGMENT = 0x20
internal const val MESSAGE_TTL = 7
internal const val MAX_NICKNAME_BYTES = 15

private const val HEADER_V1 = 14
private const val HEADER_V2 = 16
private const val ID_SIZE = 8
private const val SIGNATURE_SIZE = 64
private const val FLAG_RECIPIENT = 0x01
private const val FLAG_SIGNATURE = 0x02
private const val FLAG_COMPRESSED = 0x04
private const val FLAG_ROUTE = 0x08
private const val COMPRESSION_THRESHOLD = 100
private const val MAX_DEFLATE_RATIO = 1032

internal data class MeshPacket(
    val version: Int = 1,
    val type: Int,
    val senderId: ByteArray,
    val recipientId: ByteArray? = null,
    val timestamp: Long,
    val payload: ByteArray,
    val signature: ByteArray? = null,
    val ttl: Int,
    val wirePayload: ByteArray? = null,
    val wireCompressed: Boolean = false,
)

internal data class Announcement(
    val nickname: String,
    val noisePublic: ByteArray,
    val signingPublic: ByteArray,
)

internal fun peerIdOf(noisePublic: ByteArray): ByteArray {
    return MessageDigest.getInstance("SHA-256").digest(noisePublic).copyOf(ID_SIZE)
}

internal fun rawPublicKey(encoded: ByteArray): ByteArray {
    require(encoded.size >= 32) { "public key encoding is too short" }
    return encoded.copyOfRange(encoded.size - 32, encoded.size)
}

internal fun sign(privateKey: PrivateKey, data: ByteArray): ByteArray {
    val signature = Signature.getInstance("Ed25519")
    signature.initSign(privateKey)
    signature.update(data)
    return signature.sign()
}

internal fun verify(publicKey: PublicKey, data: ByteArray, signatureBytes: ByteArray): Boolean {
    return try {
        val signature = Signature.getInstance("Ed25519")
        signature.initVerify(publicKey)
        signature.update(data)
        signature.verify(signatureBytes)
    } catch (_: Exception) {
        false
    }
}

internal fun signingBytes(packet: MeshPacket): ByteArray {
    return encode(packet.copy(signature = null, ttl = 0), pad = true)
}

internal fun signPacket(packet: MeshPacket, privateKey: PrivateKey): MeshPacket {
    val signature = sign(privateKey, signingBytes(packet))
    return packet.copy(signature = signature)
}

internal fun verifyPacket(packet: MeshPacket, publicKey: PublicKey): Boolean {
    val signature = packet.signature ?: return false
    return verify(publicKey, signingBytes(packet), signature)
}

internal fun announcePayload(
    nickname: String,
    noisePublic: ByteArray,
    signingPublic: ByteArray,
    neighbors: List<ByteArray> = emptyList(),
): ByteArray {
    val nick = nickname.toByteArray(Charsets.UTF_8).take(MAX_NICKNAME_BYTES).toByteArray()
    val out = ByteArrayOutputStream()
    writeTlv(out, 0x01, nick)
    writeTlv(out, 0x02, noisePublic.copyOf(32))
    writeTlv(out, 0x03, signingPublic.copyOf(32))
    val hops = neighbors.filter { it.size == ID_SIZE }.take(10)
    if (hops.isNotEmpty()) {
        val packed = ByteArray(hops.size * ID_SIZE)
        hops.forEachIndexed { index, hop -> hop.copyInto(packed, index * ID_SIZE) }
        writeTlv(out, 0x04, packed)
    }
    return out.toByteArray()
}

internal fun parseAnnouncement(payload: ByteArray): Announcement? {
    var nickname: String? = null
    var noise: ByteArray? = null
    var signing: ByteArray? = null
    var index = 0
    while (index + 2 <= payload.size) {
        val type = payload[index].toInt() and 0xFF
        val length = payload[index + 1].toInt() and 0xFF
        index += 2
        if (index + length > payload.size) return null
        val value = payload.copyOfRange(index, index + length)
        index += length
        when (type) {
            0x01 -> if (nickname == null && length in 1..255) nickname = value.toString(Charsets.UTF_8)
            0x02 -> if (length == 32) noise = value
            0x03 -> if (length == 32) signing = value
            0x04 -> if (length == 0 || length % ID_SIZE != 0 || length > 10 * ID_SIZE) return null
        }
    }
    val nick = nickname?.takeIf { it.isNotBlank() } ?: return null
    val noisePublic = noise ?: return null
    val signingPublic = signing ?: return null
    return Announcement(nick, noisePublic, signingPublic)
}

internal fun encode(packet: MeshPacket, pad: Boolean): ByteArray {
    var payload = packet.payload
    var originalSize: Int? = null
    var compressed = false
    if (packet.wirePayload != null) {
        payload = packet.wirePayload
        compressed = packet.wireCompressed
        if (compressed) originalSize = packet.payload.size
    } else if (shouldCompress(payload)) {
        compress(payload)?.let { smaller ->
            originalSize = payload.size
            payload = smaller
            compressed = true
        }
    }
    val version2 = packet.version >= 2
    val headerSize = if (version2) HEADER_V2 else HEADER_V1
    val signature = packet.signature?.copyOf(SIGNATURE_SIZE)
    val recipient = packet.recipientId
    val sizeField = if (compressed) if (version2) 4 else 2 else 0
    val payloadField = payload.size + sizeField
    val unpadded = headerSize + ID_SIZE +
        (if (recipient != null) ID_SIZE else 0) +
        payloadField +
        (if (signature != null) SIGNATURE_SIZE else 0)
    val padded = if (pad) paddedSize(unpadded) else unpadded
    val out = ByteArray(padded)
    var pos = 0
    out[pos++] = packet.version.toByte()
    out[pos++] = packet.type.toByte()
    out[pos++] = packet.ttl.toByte()
    for (shift in intArrayOf(56, 48, 40, 32, 24, 16, 8, 0)) {
        out[pos++] = (packet.timestamp ushr shift).toByte()
    }
    var flags = 0
    if (recipient != null) flags = flags or FLAG_RECIPIENT
    if (signature != null) flags = flags or FLAG_SIGNATURE
    if (compressed) flags = flags or FLAG_COMPRESSED
    out[pos++] = flags.toByte()
    if (version2) {
        out[pos++] = (payloadField ushr 24).toByte()
        out[pos++] = (payloadField ushr 16).toByte()
    }
    out[pos++] = (payloadField ushr 8).toByte()
    out[pos++] = payloadField.toByte()
    packet.senderId.copyInto(out, pos, 0, minOf(packet.senderId.size, ID_SIZE))
    pos += ID_SIZE
    if (recipient != null) {
        recipient.copyInto(out, pos, 0, minOf(recipient.size, ID_SIZE))
        pos += ID_SIZE
    }
    if (compressed && originalSize != null) {
        if (version2) {
            out[pos++] = (originalSize ushr 24).toByte()
            out[pos++] = (originalSize ushr 16).toByte()
        }
        out[pos++] = (originalSize ushr 8).toByte()
        out[pos++] = originalSize.toByte()
    }
    payload.copyInto(out, pos)
    pos += payload.size
    if (signature != null) {
        signature.copyInto(out, pos)
        pos += SIGNATURE_SIZE
    }
    if (padded > pos) {
        val padByte = (padded - pos).toByte()
        out.fill(padByte, pos, padded)
    }
    return out
}

internal fun decode(data: ByteArray): MeshPacket? {
    decodeCore(data)?.let { return it }
    val unpadded = unpad(data)
    if (unpadded.contentEquals(data)) return null
    return decodeCore(unpadded)
}

internal fun fragmentWire(wire: ByteArray, mtu: Int, senderId: ByteArray, timestamp: Long, ttl: Int, type: Int): List<ByteArray> {
    val limit = mtu - 3
    if (wire.size <= limit) return listOf(wire)
    val chunkSize = limit - (HEADER_V1 + ID_SIZE + 13)
    if (chunkSize <= 0) return emptyList()
    val chunks = mutableListOf<ByteArray>()
    var offset = 0
    while (offset < wire.size) {
        val end = minOf(offset + chunkSize, wire.size)
        chunks.add(wire.copyOfRange(offset, end))
        offset = end
    }
    if (chunks.size > 256) return emptyList()
    val fragmentId = ByteArray(ID_SIZE)
    java.security.SecureRandom().nextBytes(fragmentId)
    return chunks.mapIndexed { index, chunk ->
        val payload = ByteArray(13 + chunk.size)
        fragmentId.copyInto(payload)
        payload[8] = (index ushr 8).toByte()
        payload[9] = index.toByte()
        payload[10] = (chunks.size ushr 8).toByte()
        payload[11] = chunks.size.toByte()
        payload[12] = type.toByte()
        chunk.copyInto(payload, 13)
        encode(
            MeshPacket(
                type = TYPE_FRAGMENT,
                senderId = senderId,
                timestamp = timestamp,
                payload = payload,
                ttl = ttl,
            ),
            pad = false,
        )
    }
}

internal data class FragmentPiece(
    val id: ByteArray,
    val index: Int,
    val total: Int,
    val chunk: ByteArray,
)

internal fun parseFragment(payload: ByteArray): FragmentPiece? {
    if (payload.size < 13) return null
    val total = u16(payload, 10)
    val index = u16(payload, 8)
    if (total !in 1..256 || index >= total) return null
    return FragmentPiece(
        id = payload.copyOfRange(0, 8),
        index = index,
        total = total,
        chunk = payload.copyOfRange(13, payload.size),
    )
}

internal class FragmentAssembler {
    private data class Bucket(val total: Int, val parts: MutableMap<Int, ByteArray>, var updatedAtMs: Long)
    private val buckets = linkedMapOf<String, Bucket>()

    fun add(senderId: ByteArray, piece: FragmentPiece, nowMs: Long): ByteArray? {
        evict(nowMs)
        if (piece.chunk.isEmpty()) return null
        val key = senderId.toHex() + piece.id.toHex()
        val existing = buckets[key]
        val bucket = if (existing == null || existing.total != piece.total) {
            Bucket(piece.total, mutableMapOf(), nowMs).also { buckets[key] = it }
        } else {
            existing
        }
        bucket.parts[piece.index] = piece.chunk
        bucket.updatedAtMs = nowMs
        if (bucket.parts.size != bucket.total) return null
        val assembled = ByteArrayOutputStream()
        for (index in 0 until bucket.total) {
            val part = bucket.parts[index] ?: return null
            assembled.write(part)
        }
        buckets.remove(key)
        return assembled.toByteArray()
    }

    private fun evict(nowMs: Long) {
        val stale = buckets.filterValues { nowMs - it.updatedAtMs > 30_000L }.keys
        stale.forEach { buckets.remove(it) }
        while (buckets.size > 64) {
            val oldest = buckets.keys.firstOrNull() ?: break
            buckets.remove(oldest)
        }
    }
}

private fun decodeCore(raw: ByteArray): MeshPacket? {
    return try {
        if (raw.size < HEADER_V1 + ID_SIZE) return null
        val cursor = Cursor(raw)
        val version = cursor.u8()
        if (version != 1 && version != 2) return null
        val headerSize = if (version == 1) HEADER_V1 else HEADER_V2
        if (raw.size < headerSize + ID_SIZE) return null
        val type = cursor.u8()
        val ttl = cursor.u8()
        val timestamp = cursor.i64()
        val flags = cursor.u8()
        val hasRecipient = flags and FLAG_RECIPIENT != 0
        val hasSignature = flags and FLAG_SIGNATURE != 0
        val isCompressed = flags and FLAG_COMPRESSED != 0
        val hasRoute = version >= 2 && flags and FLAG_ROUTE != 0
        val payloadLength = if (version >= 2) cursor.i32() else cursor.u16()
        if (payloadLength < 0 || payloadLength > maxPayload(type)) return null
        var expected = headerSize + ID_SIZE + payloadLength
        if (hasRecipient) expected += ID_SIZE
        if (hasRoute) {
            val routeAt = headerSize + ID_SIZE + if (hasRecipient) ID_SIZE else 0
            if (raw.size < routeAt + 1) return null
            val hops = raw[routeAt].toInt() and 0xFF
            expected += 1 + hops * ID_SIZE
        }
        if (hasSignature) expected += SIGNATURE_SIZE
        if (raw.size < expected) return null
        val senderId = cursor.bytes(ID_SIZE)
        val recipientId = if (hasRecipient) cursor.bytes(ID_SIZE) else null
        if (hasRoute) {
            val hops = cursor.u8()
            cursor.bytes(hops * ID_SIZE)
        }
        val payload = if (isCompressed) {
            val lengthBytes = if (version >= 2) 4 else 2
            if (payloadLength < lengthBytes) return null
            val originalSize = if (version >= 2) cursor.i32() else cursor.u16()
            val compressedSize = payloadLength - lengthBytes
            if (originalSize <= 0 || originalSize > maxPayload(type)) return null
            if (compressedSize <= 0 || originalSize.toLong() > compressedSize.toLong() * MAX_DEFLATE_RATIO) return null
            val compressedBytes = cursor.bytes(compressedSize)
            inflate(compressedBytes, originalSize) ?: return null
        } else {
            cursor.bytes(payloadLength)
        }
        val signature = if (hasSignature) cursor.bytes(SIGNATURE_SIZE) else null
        val wirePayload = if (isCompressed) {
            val lengthBytes = if (version >= 2) 4 else 2
            raw.copyOfRange(headerSize + ID_SIZE + (if (hasRecipient) ID_SIZE else 0) + routeSkip(raw, version, hasRecipient, hasRoute) + lengthBytes, headerSize + ID_SIZE + (if (hasRecipient) ID_SIZE else 0) + routeSkip(raw, version, hasRecipient, hasRoute) + payloadLength)
        } else {
            null
        }
        MeshPacket(
            version = version,
            type = type,
            senderId = senderId,
            recipientId = recipientId,
            timestamp = timestamp,
            payload = payload,
            signature = signature,
            ttl = ttl,
            wirePayload = wirePayload,
            wireCompressed = isCompressed,
        )
    } catch (_: Exception) {
        null
    }
}

private fun routeSkip(raw: ByteArray, version: Int, hasRecipient: Boolean, hasRoute: Boolean): Int {
    if (!hasRoute || version < 2) return 0
    val headerSize = if (version == 1) HEADER_V1 else HEADER_V2
    val routeAt = headerSize + ID_SIZE + if (hasRecipient) ID_SIZE else 0
    if (raw.size < routeAt + 1) return 0
    val hops = raw[routeAt].toInt() and 0xFF
    return 1 + hops * ID_SIZE
}

private fun maxPayload(type: Int): Int {
    return when (type) {
        TYPE_MESSAGE -> 128 * 1024
        TYPE_FRAGMENT -> 1280
        TYPE_ANNOUNCE -> 4 * 1024
        else -> 128 * 1024
    }
}

private fun shouldCompress(data: ByteArray): Boolean {
    if (data.size < COMPRESSION_THRESHOLD) return false
    val seen = BooleanArray(256)
    var unique = 0
    val denominator = minOf(data.size, 256).toDouble()
    for (byte in data) {
        val value = byte.toInt() and 0xFF
        if (!seen[value]) {
            seen[value] = true
            unique++
            if (unique / denominator >= 0.9) return false
        }
    }
    return true
}

private fun compress(data: ByteArray): ByteArray? {
    val deflater = Deflater(Deflater.DEFAULT_COMPRESSION, true)
    return try {
        deflater.setInput(data)
        deflater.finish()
        val output = ByteArrayOutputStream(data.size)
        val buffer = ByteArray(1024)
        while (!deflater.finished()) {
            val count = deflater.deflate(buffer)
            if (count == 0 && deflater.finished()) break
            output.write(buffer, 0, count)
        }
        val compressed = output.toByteArray()
        if (compressed.isNotEmpty() && compressed.size < data.size) compressed else null
    } catch (_: Exception) {
        null
    } finally {
        deflater.end()
    }
}

private fun inflate(compressed: ByteArray, originalSize: Int): ByteArray? {
    val inflater = Inflater(true)
    return try {
        inflater.setInput(compressed)
        val output = ByteArray(originalSize)
        var written = 0
        while (written < originalSize) {
            val count = inflater.inflate(output, written, originalSize - written)
            if (count == 0) break
            written += count
        }
        if (written != originalSize || !inflater.finished() || inflater.remaining != 0) null else output
    } catch (_: Exception) {
        null
    } finally {
        inflater.end()
    }
}

private fun paddedSize(unpadded: Int): Int {
    val needed = unpadded + 16
    val block = intArrayOf(256, 512, 1024, 2048).firstOrNull { it >= needed } ?: return unpadded
    val pad = block - unpadded
    return if (pad in 1..255) block else unpadded
}

private fun unpad(data: ByteArray): ByteArray {
    if (data.isEmpty()) return data
    val padding = data.last().toInt() and 0xFF
    if (padding == 0 || padding > data.size) return data
    val start = data.size - padding
    for (index in start until data.size) {
        if (data[index] != data.last()) return data
    }
    return data.copyOf(start)
}

private fun writeTlv(out: ByteArrayOutputStream, type: Int, value: ByteArray) {
    out.write(type)
    out.write(value.size)
    out.write(value)
}

private fun u16(data: ByteArray, offset: Int): Int {
    return ((data[offset].toInt() and 0xFF) shl 8) or (data[offset + 1].toInt() and 0xFF)
}

private class Cursor(val raw: ByteArray) {
    var pos = 0
    fun u8(): Int {
        if (pos >= raw.size) error("truncated")
        return raw[pos++].toInt() and 0xFF
    }
    fun u16(): Int = (u8() shl 8) or u8()
    fun i32(): Int = (u8() shl 24) or (u8() shl 16) or (u8() shl 8) or u8()
    fun i64(): Long {
        var value = 0L
        repeat(8) { value = (value shl 8) or u8().toLong() }
        return value
    }
    fun bytes(count: Int): ByteArray {
        if (count < 0 || pos + count > raw.size) error("truncated")
        return raw.copyOfRange(pos, pos + count).also { pos += count }
    }
}

internal fun ByteArray.toHex(): String = joinToString("") { "%02x".format(it) }
