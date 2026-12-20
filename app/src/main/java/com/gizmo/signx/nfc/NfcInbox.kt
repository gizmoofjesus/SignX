package com.gizmo.signx.nfc

import kotlinx.coroutines.flow.MutableSharedFlow

object NfcInbox {
    private val flow = MutableSharedFlow<String>(replay = 1, extraBufferCapacity = 1)

    fun offer(text: String) {
        if (text.isBlank()) return
        flow.tryEmit(text)
    }

    suspend fun collect(block: (String) -> Unit) {
        flow.collect { text ->
            flow.resetReplayCache()
            if (text.isNotBlank()) block(text)
        }
    }
}
