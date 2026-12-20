package com.gizmo.signx.xrpl

private val classicAddress = Regex("r[1-9A-HJ-NP-Za-km-z]{24,34}")
private val familySeed = Regex("s[1-9A-HJ-NP-Za-km-z]{15,}")
private val accountPublicKey = Regex("ED[0-9A-Fa-f]{64}|[0-9A-Fa-f]{66}")

fun nfcDestination(raw: String): String? = classicAddress.find(raw)?.value

fun nfcSeed(raw: String): String? = familySeed.find(raw)?.value

fun nfcPublic(raw: String): String? {
    return classicAddress.find(raw)?.value ?: accountPublicKey.find(raw)?.value
}

internal fun decodeNdefText(payload: ByteArray): String? {
    if (payload.isEmpty()) return null
    val status = payload[0].toInt() and 0xFF
    val utf16 = status and 0x80 != 0
    val languageLength = status and 0x3F
    val start = 1 + languageLength
    if (start > payload.size) return null
    val charset = if (utf16) Charsets.UTF_16 else Charsets.UTF_8
    return payload.copyOfRange(start, payload.size).toString(charset)
}

fun nfcRecordText(type: String, payload: ByteArray): String {
    val decoded = if (type == "T") decodeNdefText(payload).orEmpty() else ""
    val raw = payload.toString(Charsets.ISO_8859_1)
    return listOf(decoded, raw).filter { it.isNotBlank() }.joinToString("\n")
}
