package com.gizmo.signalwear

import com.gizmo.signalwear.data.MessageRepository
import com.gizmo.signalwear.data.messagesFor
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MessageRepositoryTest {
    @Test
    fun messagesSurviveReloadAndEmptyTextIsIgnored() {
        val directory = File(System.getProperty("java.io.tmpdir"), "signal-wear-${System.nanoTime()}")
        directory.mkdirs()
        val file = File(directory, "messenger.json")
        val repository = MessageRepository(file)
        val conversationId = repository.openConversation("maya")
        assertNotNull(conversationId)
        assertEquals(false, repository.send(conversationId!!, "   "))
        assertEquals(true, repository.send(conversationId, "  Hello   watch "))
        val reloaded = MessageRepository(file)
        val last = messagesFor(reloaded.state.value, conversationId).last()
        assertEquals("Hello watch", last.body)
        assertTrue(last.sentByMe)
        directory.deleteRecursively()
    }

    @Test
    fun deleteRemovesMessagesAndAddContactOpensOneChat() {
        val directory = File(System.getProperty("java.io.tmpdir"), "signal-wear-${System.nanoTime()}")
        directory.mkdirs()
        val repository = MessageRepository(File(directory, "messenger.json"))
        val contactId = repository.addContact("  Nia   Cole ")
        assertNotNull(contactId)
        val first = repository.openConversation(contactId!!)
        val second = repository.openConversation(contactId)
        assertEquals(first, second)
        assertEquals("Nia Cole", repository.state.value.contacts.first { it.id == contactId }.name)
        repository.send(first!!, "Ping")
        repository.deleteConversation(first)
        assertTrue(repository.state.value.conversations.none { it.id == first })
        assertTrue(messagesFor(repository.state.value, first).isEmpty())
        directory.deleteRecursively()
    }

    @Test
    fun corruptFileIsReplacedWithAFreshInbox() {
        val directory = File(System.getProperty("java.io.tmpdir"), "signal-wear-${System.nanoTime()}")
        directory.mkdirs()
        val file = File(directory, "messenger.json")
        file.writeText("{ this is not json")
        val repository = MessageRepository(file)
        assertEquals(6, repository.state.value.contacts.size)
        assertTrue(File(directory, "messenger.json.bak").exists())
        assertNull(repository.openConversation("missing"))
        directory.deleteRecursively()
    }

    @Test
    fun markReadAndDisappearingMessagesChangeStoredState() {
        val directory = File(System.getProperty("java.io.tmpdir"), "signal-wear-${System.nanoTime()}")
        directory.mkdirs()
        val repository = MessageRepository(File(directory, "messenger.json"))
        assertEquals(1, repository.state.value.conversations.first { it.id == "c-maya" }.unread)
        repository.markRead("c-maya")
        assertEquals(0, repository.state.value.conversations.first { it.id == "c-maya" }.unread)
        repository.cycleDisappear()
        assertEquals(5 * 60_000L, repository.state.value.disappearAfterMs)
        repository.setShowStatus(false)
        repository.setHaptics(false)
        assertEquals(false, repository.state.value.showStatus)
        assertEquals(false, repository.state.value.haptics)
        directory.deleteRecursively()
    }
}
