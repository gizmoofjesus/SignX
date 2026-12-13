package com.gizmo.signalwear.data

import java.io.File
import java.io.IOException
import java.util.UUID
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.json.Json

class MessageRepository(private val file: File) {
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }
    private val lock = Any()
    private val _state = MutableStateFlow(load())
    val state: StateFlow<MessengerSnapshot> = _state.asStateFlow()
    private val _nearbyPeers = MutableStateFlow(0)
    val nearbyPeers: StateFlow<Int> = _nearbyPeers.asStateFlow()
    var meshSink: ((String, Long) -> Unit)? = null

    fun send(conversationId: String, rawBody: String): Boolean {
        val body = normalizeOutgoing(rawBody) ?: return false
        var sent = false
        var meshBody: Pair<String, Long>? = null
        update { snap ->
            if (snap.conversations.none { it.id == conversationId }) return@update snap
            sent = true
            val sentAtMs = System.currentTimeMillis()
            if (conversationId == NEARBY_CONVERSATION_ID) meshBody = body to sentAtMs
            snap.copy(
                messages = snap.messages + ChatMessage(
                    id = UUID.randomUUID().toString(),
                    conversationId = conversationId,
                    body = body,
                    sentByMe = true,
                    sentAtMs = sentAtMs,
                ),
            )
        }
        meshBody?.let { (text, sentAtMs) -> meshSink?.invoke(text, sentAtMs) }
        return sent
    }

    fun receiveNearby(senderPeerId: String, senderName: String, body: String, sentAtMs: Long) {
        val text = normalizeOutgoing(body) ?: return
        val messageId = "mesh-$senderPeerId-$sentAtMs"
        update { snap ->
            val ready = ensureNearby(snap, sentAtMs)
            if (ready.messages.any { it.id == messageId }) return@update ready
            ready.copy(
                messages = ready.messages + ChatMessage(
                    id = messageId,
                    conversationId = NEARBY_CONVERSATION_ID,
                    body = "$senderName: $text",
                    sentByMe = false,
                    sentAtMs = sentAtMs,
                ),
                conversations = ready.conversations.map { conversation ->
                    if (conversation.id == NEARBY_CONVERSATION_ID) {
                        conversation.copy(unread = conversation.unread + 1)
                    } else {
                        conversation
                    }
                },
            )
        }
    }

    fun setNearbyPeers(count: Int) {
        _nearbyPeers.value = count
    }

    fun openConversation(contactId: String): String? {
        var conversationId: String? = null
        update { snap ->
            if (snap.contacts.none { it.id == contactId }) return@update snap
            val existing = snap.conversations.find { it.contactId == contactId }
            if (existing != null) {
                conversationId = existing.id
                snap
            } else {
                val created = "c-${UUID.randomUUID()}"
                conversationId = created
                snap.copy(
                    conversations = snap.conversations + Conversation(
                        id = created,
                        contactId = contactId,
                        unread = 0,
                    ),
                )
            }
        }
        return conversationId
    }

    fun addContact(rawName: String): String? {
        val name = normalizeContactName(rawName) ?: return null
        var contactId: String? = null
        update { snap ->
            val id = UUID.randomUUID().toString()
            contactId = id
            val color = avatarColorFor(name)
            snap.copy(
                contacts = snap.contacts + Contact(id, name, color),
                conversations = snap.conversations + Conversation(
                    id = "c-$id",
                    contactId = id,
                    unread = 0,
                ),
            )
        }
        return contactId
    }

    fun deleteConversation(conversationId: String) {
        if (conversationId == NEARBY_CONVERSATION_ID) return
        update { snap ->
            snap.copy(
                conversations = snap.conversations.filterNot { it.id == conversationId },
                messages = snap.messages.filterNot { it.conversationId == conversationId },
            )
        }
    }

    fun markRead(conversationId: String) {
        update { snap ->
            val current = snap.conversations.find { it.id == conversationId } ?: return@update snap
            if (current.unread == 0) return@update snap
            snap.copy(
                conversations = snap.conversations.map { conversation ->
                    if (conversation.id == conversationId) conversation.copy(unread = 0) else conversation
                },
            )
        }
    }

    fun cycleDisappear() {
        update { snap ->
            snap.copy(disappearAfterMs = nextDisappear(snap.disappearAfterMs))
        }
    }

    fun setShowStatus(enabled: Boolean) {
        update { snap ->
            if (snap.showStatus == enabled) snap else snap.copy(showStatus = enabled)
        }
    }

    fun setHaptics(enabled: Boolean) {
        update { snap ->
            if (snap.haptics == enabled) snap else snap.copy(haptics = enabled)
        }
    }

    private fun update(block: (MessengerSnapshot) -> MessengerSnapshot) {
        synchronized(lock) {
            val current = _state.value
            val next = purgeExpired(block(current), System.currentTimeMillis())
            if (next == current) return
            _state.value = next
            try {
                persist(next)
            } catch (_: IOException) {
                // The in-memory copy stays current and is written again on the next change.
            }
        }
    }

    private fun load(): MessengerSnapshot {
        if (!file.exists() || file.length() == 0L) {
            val seeded = purgeExpired(initialSnapshot(System.currentTimeMillis()), System.currentTimeMillis())
            persist(seeded)
            return seeded
        }
        return try {
            val parsed = json.decodeFromString(MessengerSnapshot.serializer(), file.readText())
            val now = System.currentTimeMillis()
            val restored = ensureNearby(purgeExpired(parsed, now), now)
            if (restored != parsed) persist(restored)
            restored
        } catch (_: Exception) {
            val backup = File(file.parentFile, "${file.name}.bak")
            if (file.exists()) file.copyTo(backup, overwrite = true)
            val seeded = initialSnapshot(System.currentTimeMillis())
            persist(seeded)
            seeded
        }
    }

    private fun persist(snapshot: MessengerSnapshot) {
        val parent = file.parentFile
        if (parent != null && !parent.exists()) parent.mkdirs()
        val temporary = File(parent, "${file.name}.tmp")
        temporary.writeText(json.encodeToString(MessengerSnapshot.serializer(), snapshot))
        if (file.exists() && !file.delete()) {
            file.writeText(temporary.readText())
            temporary.delete()
            return
        }
        if (!temporary.renameTo(file)) {
            file.writeText(temporary.readText())
            temporary.delete()
        }
    }
}
