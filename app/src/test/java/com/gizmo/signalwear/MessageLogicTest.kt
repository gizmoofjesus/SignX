package com.gizmo.signalwear

import com.gizmo.signalwear.data.AVATAR_COLORS
import com.gizmo.signalwear.data.ChatTime
import com.gizmo.signalwear.data.avatarColorFor
import com.gizmo.signalwear.data.classifyTime
import com.gizmo.signalwear.data.latestMessage
import com.gizmo.signalwear.data.nextDisappear
import com.gizmo.signalwear.data.normalizeContactName
import com.gizmo.signalwear.data.normalizeOutgoing
import com.gizmo.signalwear.data.purgeExpired
import java.time.Instant
import java.time.ZoneOffset
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MessageLogicTest {
    private val zone = ZoneOffset.UTC
    private val locale = Locale.US
    private val now = Instant.parse("2026-12-12T18:00:00Z").toEpochMilli()

    @Test
    fun clockUsesSystemHourCycle() {
        val earlier = Instant.parse("2026-12-12T17:05:00Z").toEpochMilli()
        assertEquals(
            ChatTime.Clock("5:05 PM"),
            classifyTime(earlier, now, is24Hour = false, zone = zone, locale = locale),
        )
        assertEquals(
            ChatTime.Clock("17:05"),
            classifyTime(earlier, now, is24Hour = true, zone = zone, locale = locale),
        )
    }

    @Test
    fun olderMessagesUseYesterdayWeekdayAndDate() {
        val yesterday = Instant.parse("2026-12-11T09:00:00Z").toEpochMilli()
        val wednesday = Instant.parse("2026-12-09T09:00:00Z").toEpochMilli()
        val older = Instant.parse("2026-11-20T09:00:00Z").toEpochMilli()
        assertEquals(ChatTime.Yesterday, classifyTime(yesterday, now, is24Hour = false, zone = zone, locale = locale))
        assertEquals(
            ChatTime.Weekday("Wed"),
            classifyTime(wednesday, now, is24Hour = false, zone = zone, locale = locale),
        )
        assertEquals(
            ChatTime.Date("Nov 20"),
            classifyTime(older, now, is24Hour = false, zone = zone, locale = locale),
        )
    }

    @Test
    fun outgoingTextAndNamesAreTrimmed() {
        assertNull(normalizeOutgoing("   "))
        assertEquals("Hello there", normalizeOutgoing("  Hello   there \n"))
        assertEquals("A".repeat(1000), normalizeOutgoing("A".repeat(1200)))
        assertNull(normalizeContactName(" "))
        assertEquals("Ada Lovelace", normalizeContactName("  Ada   Lovelace  "))
        assertEquals(24, normalizeContactName("A".repeat(40))?.length)
        assertTrue(avatarColorFor("A") in AVATAR_COLORS.asList())
        assertTrue(avatarColorFor("\u0000".repeat(80)) in AVATAR_COLORS.asList())
    }

    @Test
    fun disappearCycleWrapsAndPurgesOnlyExpiredMessages() {
        assertEquals(5 * 60_000L, nextDisappear(0L))
        assertEquals(0L, nextDisappear(7 * 24 * 60 * 60_000L))
        val snapshot = com.gizmo.signalwear.data.initialSnapshot(now).copy(disappearAfterMs = 60_000L)
        val purged = purgeExpired(snapshot, now + 120_000L)
        assertTrue(purged.messages.isEmpty())
        assertEquals(snapshot.messages.size, purgeExpired(snapshot.copy(disappearAfterMs = 0L), now + 120_000L).messages.size)
    }

    @Test
    fun seedInboxHasUnreadAndLatestPreview() {
        val snapshot = com.gizmo.signalwear.data.initialSnapshot(now)
        assertEquals(1, snapshot.conversations.first { it.id == "c-maya" }.unread)
        assertEquals("On my way", latestMessage(snapshot, "c-maya")?.body)
        assertEquals("Thanks, that works", latestMessage(snapshot, "c-priya")?.body)
    }
}
