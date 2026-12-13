package com.gizmo.signalwear.data

import kotlinx.serialization.Serializable

@Serializable
data class Contact(
    val id: String,
    val name: String,
    val colorArgb: Int,
)

@Serializable
data class Conversation(
    val id: String,
    val contactId: String,
    val unread: Int,
)

@Serializable
data class ChatMessage(
    val id: String,
    val conversationId: String,
    val body: String,
    val sentByMe: Boolean,
    val sentAtMs: Long,
)

@Serializable
data class MessengerSnapshot(
    val contacts: List<Contact>,
    val conversations: List<Conversation>,
    val messages: List<ChatMessage>,
    val disappearAfterMs: Long = 0,
    val showStatus: Boolean = true,
    val haptics: Boolean = true,
)
