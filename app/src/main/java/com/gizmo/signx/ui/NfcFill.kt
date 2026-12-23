package com.gizmo.signx.ui

import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.PackageManager
import android.nfc.NdefMessage
import android.nfc.NfcAdapter
import android.nfc.Tag
import android.nfc.cardemulation.CardEmulation
import android.nfc.tech.Ndef
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.wear.compose.material3.Button
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.Text
import com.gizmo.signx.R
import com.gizmo.signx.nfc.NfcInbox
import com.gizmo.signx.nfc.SignXNfcService
import com.gizmo.signx.xrpl.nfcRecordText

private val SloganYellow = Color(0xFFFFEB3B)

@Composable
fun FillChooser(
    title: String,
    onKeyboard: () -> Unit,
    onNfc: () -> Unit,
    onDismiss: () -> Unit,
    onAddressBook: (() -> Unit)? = null,
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .padding(horizontal = 12.dp, vertical = 4.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(2.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(text = title, textAlign = TextAlign.Center, maxLines = 2)
            Button(
                onClick = onKeyboard,
                modifier = Modifier.fillMaxWidth().height(34.dp),
                label = { ChoiceLabel(stringResource(R.string.keyboard)) },
            )
            Button(
                onClick = onNfc,
                modifier = Modifier.fillMaxWidth().height(34.dp),
                label = { ChoiceLabel(stringResource(R.string.nfc)) },
            )
            if (onAddressBook != null) {
                Button(
                    onClick = onAddressBook,
                    modifier = Modifier.fillMaxWidth().height(34.dp),
                    label = { ChoiceLabel(stringResource(R.string.address_book)) },
                )
            }
            Button(
                onClick = onDismiss,
                modifier = Modifier.fillMaxWidth().height(34.dp),
                label = { ChoiceLabel(stringResource(R.string.ok)) },
            )
        }
    }
}

@Composable
fun KeyNfcSlogan(onContinue: () -> Unit) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF1B2836))
            .padding(horizontal = 16.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                text = stringResource(R.string.your_keys),
                color = SloganYellow,
                textAlign = TextAlign.Center,
                style = MaterialTheme.typography.titleMedium,
            )
            Button(
                onClick = onContinue,
                modifier = Modifier.fillMaxWidth(),
                label = { ChoiceLabel(stringResource(R.string.ok)) },
            )
        }
    }
}

@Composable
fun NfcListen(
    onPayload: (String) -> Unit,
    onMissing: () -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val activity = context.findActivity()
    val adapter = activity?.let { NfcAdapter.getDefaultAdapter(it) }
    val present = context.nfcHardwarePresent(adapter)
    LaunchedEffect(present) {
        if (!present) onMissing()
    }
    LaunchedEffect(present) {
        if (!present) return@LaunchedEffect
        NfcInbox.collect { text -> onPayload(text) }
    }
    DisposableEffect(Unit) {
        SignXNfcService.listening = true
        onDispose { SignXNfcService.listening = false }
    }
    DisposableEffect(activity, adapter) {
        if (activity == null || adapter == null) {
            return@DisposableEffect onDispose {}
        }
        val service = ComponentName(activity, SignXNfcService::class.java)
        try {
            CardEmulation.getInstance(adapter).setPreferredService(activity, service)
        } catch (_: RuntimeException) {
        }
        val callback = NfcAdapter.ReaderCallback { tag ->
            val text = readNfcTag(tag)
            activity.runOnUiThread { onPayload(text) }
        }
        val flags = NfcAdapter.FLAG_READER_NFC_A or
            NfcAdapter.FLAG_READER_NFC_B or
            NfcAdapter.FLAG_READER_NFC_F or
            NfcAdapter.FLAG_READER_NFC_V or
            NfcAdapter.FLAG_READER_NFC_BARCODE
        try {
            adapter.enableReaderMode(activity, callback, flags, null)
        } catch (_: RuntimeException) {
        }
        onDispose {
            try {
                adapter.disableReaderMode(activity)
            } catch (_: RuntimeException) {
            }
            try {
                CardEmulation.getInstance(adapter).unsetPreferredService(activity)
            } catch (_: RuntimeException) {
            }
        }
    }
    if (!present) return
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .padding(horizontal = 12.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(6.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                text = stringResource(R.string.hold_tag),
                textAlign = TextAlign.Center,
                maxLines = 2,
            )
            Text(
                text = stringResource(R.string.nfc_other),
                textAlign = TextAlign.Center,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodySmall,
                maxLines = 5,
            )
            Button(
                onClick = { openNfcSettings(context) },
                modifier = Modifier.fillMaxWidth(),
                label = { ChoiceLabel(stringResource(R.string.nfc_settings)) },
            )
            Button(
                onClick = onDismiss,
                modifier = Modifier.fillMaxWidth(),
                label = { ChoiceLabel(stringResource(R.string.ok)) },
            )
        }
    }
}

fun nfcTextFrom(intent: Intent?): String {
    if (intent == null) return ""
    val action = intent.action.orEmpty()
    val fromTag = action == NfcAdapter.ACTION_NDEF_DISCOVERED ||
        action == NfcAdapter.ACTION_TECH_DISCOVERED ||
        action == NfcAdapter.ACTION_TAG_DISCOVERED
    if (!fromTag) return ""
    val messages = intent.getParcelableArrayExtra(NfcAdapter.EXTRA_NDEF_MESSAGES, NdefMessage::class.java)
    val fromMessages = messages?.joinToString("\n") { message ->
        message.records.joinToString("\n") { record ->
            val type = record.type?.toString(Charsets.US_ASCII).orEmpty()
            nfcRecordText(type, record.payload ?: ByteArray(0))
        }
    }.orEmpty()
    if (fromMessages.isNotBlank()) return fromMessages
    val tag = intent.getParcelableExtra(NfcAdapter.EXTRA_TAG, Tag::class.java) ?: return ""
    return readNfcTag(tag)
}

private fun Context.nfcHardwarePresent(adapter: NfcAdapter?): Boolean {
    if (adapter != null) return true
    val manager = packageManager
    return manager.hasSystemFeature(PackageManager.FEATURE_NFC) ||
        manager.hasSystemFeature(PackageManager.FEATURE_NFC_HOST_CARD_EMULATION) ||
        manager.hasSystemFeature("android.hardware.nfc.any") ||
        manager.hasSystemFeature("android.hardware.nfc.hce") ||
        manager.hasSystemFeature("android.hardware.nfc.hcef")
}

private fun openNfcSettings(context: Context) {
    val settings = Intent(Settings.ACTION_NFC_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    try {
        context.startActivity(settings)
    } catch (_: ActivityNotFoundException) {
        try {
            context.startActivity(
                Intent(Settings.ACTION_WIRELESS_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            )
        } catch (_: ActivityNotFoundException) {
        }
    }
}

internal fun readNfcTag(tag: Tag): String {
    val message = try {
        val ndef = Ndef.get(tag) ?: return ""
        ndef.cachedNdefMessage ?: try {
            ndef.connect()
            val read = ndef.ndefMessage
            ndef.close()
            read
        } catch (_: Exception) {
            ndef.cachedNdefMessage
        }
    } catch (_: Exception) {
        null
    } ?: return ""
    return message.records.joinToString("\n") { record ->
        val type = record.type?.toString(Charsets.US_ASCII).orEmpty()
        nfcRecordText(type, record.payload ?: ByteArray(0))
    }
}

private fun Context.findActivity(): ComponentActivity? {
    var current = this
    while (current is ContextWrapper) {
        if (current is ComponentActivity) return current
        current = current.baseContext
    }
    return null
}

@Composable
private fun ChoiceLabel(text: String) {
    Text(
        text = text,
        modifier = Modifier.fillMaxWidth(),
        textAlign = TextAlign.Center,
        maxLines = 1,
    )
}
