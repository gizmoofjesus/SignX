package com.gizmo.signalwear.data

import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.time.temporal.ChronoUnit
import java.util.Locale

const val MAX_MESSAGE_LENGTH = 1000
const val MAX_CONTACT_NAME_LENGTH = 24

val DISAPPEAR_OPTIONS_MS: LongArray = longArrayOf(
    0L,
    5 * 60_000L,
    60 * 60_000L,
    8 * 60 * 60_000L,
    24 * 60 * 60_000L,
    7 * 24 * 60 * 60_000L,
)

val AVATAR_COLORS: IntArray = intArrayOf(
    0xFF2F6BFF.toInt(),
    0xFF7C4DFF.toInt(),
    0xFF00BFA6.toInt(),
    0xFFFF6D00.toInt(),
    0xFFEC407A.toInt(),
    0xFF26A69A.toInt(),
)

sealed interface ChatTime {
    data class Clock(val text: String) : ChatTime
    data object Yesterday : ChatTime
    data class Weekday(val text: String) : ChatTime
    data class Date(val text: String) : ChatTime
}

fun normalizeOutgoing(raw: String): String? {
    val text = raw.trim().replace(Regex("\\s+"), " ")
    if (text.isEmpty()) return null
    return text.take(MAX_MESSAGE_LENGTH)
}

fun normalizeContactName(raw: String): String? {
    val name = raw.trim().replace(Regex("\\s+"), " ")
    if (name.isEmpty()) return null
    return name.take(MAX_CONTACT_NAME_LENGTH)
}

fun avatarColorFor(name: String): Int {
    val index = (name.hashCode() and Int.MAX_VALUE) % AVATAR_COLORS.size
    return AVATAR_COLORS[index]
}

fun nextDisappear(current: Long): Long {
    val index = DISAPPEAR_OPTIONS_MS.indexOf(current)
    val next = if (index < 0) 0 else (index + 1) % DISAPPEAR_OPTIONS_MS.size
    return DISAPPEAR_OPTIONS_MS[next]
}

fun purgeExpired(snapshot: MessengerSnapshot, nowMs: Long): MessengerSnapshot {
    if (snapshot.disappearAfterMs <= 0L) return snapshot
    val ttl = snapshot.disappearAfterMs
    val kept = snapshot.messages.filter { nowMs - it.sentAtMs < ttl }
    if (kept.size == snapshot.messages.size) return snapshot
    return snapshot.copy(messages = kept)
}

fun messagesFor(snapshot: MessengerSnapshot, conversationId: String): List<ChatMessage> {
    return snapshot.messages
        .filter { it.conversationId == conversationId }
        .sortedBy { it.sentAtMs }
}

fun latestMessage(snapshot: MessengerSnapshot, conversationId: String): ChatMessage? {
    return messagesFor(snapshot, conversationId).lastOrNull()
}

fun classifyTime(
    epochMs: Long,
    nowMs: Long,
    is24Hour: Boolean,
    zone: ZoneId = ZoneId.systemDefault(),
    locale: Locale = Locale.getDefault(),
): ChatTime {
    val time = Instant.ofEpochMilli(epochMs).atZone(zone)
    val now = Instant.ofEpochMilli(nowMs).atZone(zone)
    val days = ChronoUnit.DAYS.between(time.toLocalDate(), now.toLocalDate())
    if (days >= 7) {
        val date = time.format(DateTimeFormatter.ofPattern("MMM d", locale))
        return ChatTime.Date(date)
    }
    if (days >= 2) {
        val weekday = time.dayOfWeek.getDisplayName(TextStyle.SHORT, locale)
        return ChatTime.Weekday(weekday)
    }
    if (days == 1L) return ChatTime.Yesterday
    val pattern = if (is24Hour) "HH:mm" else "h:mm a"
    return ChatTime.Clock(time.format(DateTimeFormatter.ofPattern(pattern, locale)))
}

const val NEARBY_CONTACT_ID = "nearby"
const val NEARBY_CONVERSATION_ID = "c-nearby"

fun ensureNearby(snapshot: MessengerSnapshot, nowMs: Long): MessengerSnapshot {
    val hasContact = snapshot.contacts.any { it.id == NEARBY_CONTACT_ID }
    val hasConversation = snapshot.conversations.any { it.id == NEARBY_CONVERSATION_ID }
    if (hasContact && hasConversation) return snapshot
    val contacts = if (hasContact) snapshot.contacts else {
        listOf(Contact(NEARBY_CONTACT_ID, "Nearby", AVATAR_COLORS[0])) + snapshot.contacts
    }
    val conversations = if (hasConversation) snapshot.conversations else {
        listOf(Conversation(NEARBY_CONVERSATION_ID, NEARBY_CONTACT_ID, unread = 0)) + snapshot.conversations
    }
    val messages = if (snapshot.messages.any { it.conversationId == NEARBY_CONVERSATION_ID }) {
        snapshot.messages
    } else {
        listOf(
            ChatMessage(
                id = "m-nearby",
                conversationId = NEARBY_CONVERSATION_ID,
                body = "Public Bluetooth chat with nearby bitchat apps.",
                sentByMe = false,
                sentAtMs = nowMs,
            ),
        ) + snapshot.messages
    }
    return snapshot.copy(contacts = contacts, conversations = conversations, messages = messages)
}

fun initialSnapshot(nowMs: Long): MessengerSnapshot {
    val minute = 60_000L
    val hour = 60 * minute
    val day = 24 * hour
    val contacts = listOf(
        Contact(NEARBY_CONTACT_ID, "Nearby", AVATAR_COLORS[0]),
        Contact("maya", "Maya Chen", AVATAR_COLORS[0]),
        Contact("jordan", "Jordan Lee", AVATAR_COLORS[1]),
        Contact("sam", "Sam Ortiz", AVATAR_COLORS[2]),
        Contact("alex", "Alex Kim", AVATAR_COLORS[3]),
        Contact("priya", "Priya Shah", AVATAR_COLORS[4]),
    )
    val conversations = listOf(
        Conversation(NEARBY_CONVERSATION_ID, NEARBY_CONTACT_ID, unread = 0),
        Conversation("c-maya", "maya", unread = 1),
        Conversation("c-jordan", "jordan", unread = 0),
        Conversation("c-sam", "sam", unread = 2),
        Conversation("c-alex", "alex", unread = 0),
        Conversation("c-priya", "priya", unread = 0),
    )
    val messages = listOf(
        ChatMessage(
            "m-nearby",
            NEARBY_CONVERSATION_ID,
            "Public Bluetooth chat with nearby bitchat apps.",
            sentByMe = false,
            sentAtMs = nowMs,
        ),
        ChatMessage("m1", "c-maya", "Running a few minutes late", sentByMe = true, sentAtMs = nowMs - 20 * minute),
        ChatMessage("m2", "c-maya", "On my way", sentByMe = false, sentAtMs = nowMs - 2 * minute),
        ChatMessage("m3", "c-jordan", "Dinner at 7?", sentByMe = false, sentAtMs = nowMs - 3 * hour),
        ChatMessage("m4", "c-jordan", "Yes, see you then", sentByMe = true, sentAtMs = nowMs - 2 * hour),
        ChatMessage("m5", "c-sam", "Got the tickets", sentByMe = false, sentAtMs = nowMs - 26 * hour),
        ChatMessage("m6", "c-sam", "Gate C is closest", sentByMe = false, sentAtMs = nowMs - 25 * hour),
        ChatMessage("m7", "c-alex", "Are you free tonight?", sentByMe = true, sentAtMs = nowMs - 4 * day),
        ChatMessage("m8", "c-alex", "Call when you're free", sentByMe = false, sentAtMs = nowMs - 3 * day),
        ChatMessage("m9", "c-priya", "Can you review the note?", sentByMe = false, sentAtMs = nowMs - 40 * minute),
        ChatMessage("m10", "c-priya", "Thanks, that works", sentByMe = true, sentAtMs = nowMs - 10 * minute),
    )
    return MessengerSnapshot(
        contacts = contacts,
        conversations = conversations,
        messages = messages,
    )
}
