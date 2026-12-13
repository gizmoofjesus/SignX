package com.gizmo.signalwear.ui

import androidx.lifecycle.ViewModel
import com.gizmo.signalwear.data.MessageRepository
import com.gizmo.signalwear.data.MessengerSnapshot
import com.gizmo.signalwear.mesh.MeshController
import kotlinx.coroutines.flow.StateFlow

class MessengerViewModel(
    private val repository: MessageRepository,
    private val mesh: MeshController,
) : ViewModel() {
    val state: StateFlow<MessengerSnapshot> = repository.state
    val nearbyPeers: StateFlow<Int> = repository.nearbyPeers

    fun ensureMesh() = mesh.start()

    fun send(conversationId: String, body: String): Boolean = repository.send(conversationId, body)

    fun openConversation(contactId: String): String? = repository.openConversation(contactId)

    fun addContact(name: String): String? = repository.addContact(name)

    fun deleteConversation(conversationId: String) = repository.deleteConversation(conversationId)

    fun markRead(conversationId: String) = repository.markRead(conversationId)

    fun cycleDisappear() = repository.cycleDisappear()

    fun setShowStatus(enabled: Boolean) = repository.setShowStatus(enabled)

    fun setHaptics(enabled: Boolean) = repository.setHaptics(enabled)
}
