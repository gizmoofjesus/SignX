package com.gizmo.signx.xrpl

import org.xrpl.xrpl4j.codec.addresses.KeyType
import org.xrpl.xrpl4j.codec.addresses.SeedCodec
import org.xrpl.xrpl4j.crypto.keys.Base58EncodedSecret
import org.xrpl.xrpl4j.crypto.keys.Entropy
import org.xrpl.xrpl4j.crypto.keys.Seed
import java.io.File

internal fun loadOrCreateSeed(file: File): Seed {
    if (file.exists()) {
        val parsed = readSeed(file)
        if (parsed != null) return parsed
        file.delete()
    }
    val created = Seed.ed25519Seed()
    writeSeed(file, created)
    return created
}

internal fun writeSeed(file: File, seed: Seed) {
    val decoded = seed.decodedSeed()
    val type = decoded.type().orElseThrow { IllegalStateException("Unsupported seed") }
    val hex = decoded.bytes().hexValue()
    file.parentFile?.mkdirs()
    val tmp = File(file.parentFile, file.name + ".tmp")
    tmp.writeText(type.name + "\n" + hex + "\n")
    if (file.exists() && !file.delete()) {
        tmp.delete()
        error("Could not replace ${file.name}")
    }
    if (!tmp.renameTo(file)) {
        file.writeText(tmp.readText())
        tmp.delete()
    }
}

internal fun readSeed(file: File): Seed? {
    val lines = file.readLines()
    if (lines.size < 2) return null
    val bytes = hexToBytes(lines[1].trim()) ?: return null
    if (bytes.size != 16) return null
    val entropy = Entropy.of(bytes)
    return when (lines[0].trim()) {
        KeyType.ED25519.name -> Seed.ed25519SeedFromEntropy(entropy)
        KeyType.SECP256K1.name -> Seed.secp256k1SeedFromEntropy(entropy)
        else -> null
    }
}

internal fun seedFromFamily(raw: String): Seed? {
    val text = raw.trim()
    if (!text.startsWith("s") || text.length < 16) return null
    return try {
        Seed.fromBase58EncodedSecret(Base58EncodedSecret.of(text))
    } catch (_: RuntimeException) {
        null
    }
}

internal fun familySeed(seed: Seed): String {
    val decoded = seed.decodedSeed()
    val type = decoded.type().orElseThrow { IllegalStateException("Unsupported seed") }
    return SeedCodec.getInstance().encodeSeed(decoded.bytes(), type)
}

internal fun hexToBytes(hex: String): ByteArray? {
    if (hex.length % 2 != 0) return null
    return try {
        ByteArray(hex.length / 2) { index ->
            hex.substring(index * 2, index * 2 + 2).toInt(16).toByte()
        }
    } catch (_: NumberFormatException) {
        null
    }
}
