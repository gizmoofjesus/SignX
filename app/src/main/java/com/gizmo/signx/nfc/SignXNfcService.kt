package com.gizmo.signx.nfc

import android.nfc.cardemulation.HostApduService
import android.os.Bundle

class SignXNfcService : HostApduService() {
    private val session = NdefLearnSession { message ->
        val text = ndefPlainText(message) ?: return@NdefLearnSession
        NfcInbox.offer(text)
    }

    override fun processCommandApdu(commandApdu: ByteArray?, extras: Bundle?): ByteArray {
        return session.handle(commandApdu, listening)
    }

    override fun onDeactivated(reason: Int) = Unit

    companion object {
        @Volatile
        var listening: Boolean = false
    }
}
