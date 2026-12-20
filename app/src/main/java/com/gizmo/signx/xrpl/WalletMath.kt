package com.gizmo.signx.xrpl

import java.math.BigDecimal
import java.math.RoundingMode
import java.util.Locale

private val DROPS_PER_XRP = BigDecimal("1000000")

fun parseXrpToDrops(raw: String): Long? {
    val text = raw.trim().removeSuffix("XRP").trim()
    if (text.isEmpty()) return null
    val amount = try {
        BigDecimal(text)
    } catch (_: NumberFormatException) {
        return null
    }
    if (amount.signum() <= 0 || amount.scale() > 6) return null
    return try {
        amount.multiply(DROPS_PER_XRP).setScale(0, RoundingMode.UNNECESSARY).longValueExact()
    } catch (_: ArithmeticException) {
        null
    }
}

fun formatDrops(drops: Long): String {
    if (drops < 0) return "Unknown"
    val whole = drops / 1_000_000
    val fraction = drops % 1_000_000
    if (fraction == 0L) return "$whole XRP"
    val text = String.format(Locale.US, "%d.%06d", whole, fraction).trimEnd('0')
    return "$text XRP"
}

fun formatDropsExact(drops: Long): String {
    if (drops < 0) return "Unknown"
    return formatDropsDigits(drops) + " XRP"
}

fun formatDropsDigits(drops: Long): String {
    if (drops < 0) return "Unknown"
    val whole = drops / 1_000_000
    val fraction = drops % 1_000_000
    return String.format(Locale.US, "%d.%06d", whole, fraction)
}

fun formatDropCount(drops: Long): String {
    if (drops < 0) return "Unknown"
    return String.format(Locale.US, "%,d drops", drops)
}

fun spendableDrops(balance: Long, reserve: Long): Long {
    if (balance < 0) return 0
    return (balance - reserve.coerceAtLeast(0)).coerceAtLeast(0)
}

fun reservedHoldDrops(balance: Long, reserve: Long): Long {
    if (balance < 0) return 0
    return balance - spendableDrops(balance, reserve)
}

fun overSpend(amountDrops: Long, spendable: Long): Boolean = amountDrops > spendable

fun shortAddress(address: String): String {
    if (address.length <= 10) return address
    return address.take(4) + "…" + address.takeLast(4)
}
