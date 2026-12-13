package com.gizmo.signalwear.ui

import android.app.RemoteInput
import android.content.ActivityNotFoundException
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import androidx.wear.compose.material3.AlertDialog
import androidx.wear.compose.material3.AlertDialogDefaults
import androidx.wear.compose.material3.Text
import androidx.wear.input.RemoteInputIntentHelper
import com.gizmo.signalwear.R

private const val MESSAGE_ENTRY_KEY = "signal_wear_text"

@Composable
fun rememberMessageEntry(onText: (String) -> Unit): (String) -> Unit {
    var unavailable by remember { mutableStateOf(false) }
    val launcher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult(),
    ) { result ->
        val raw = RemoteInput.getResultsFromIntent(result.data)
            ?.getCharSequence(MESSAGE_ENTRY_KEY)
            ?.toString()
            .orEmpty()
        if (raw.isNotBlank()) onText(raw)
    }
    if (unavailable) {
        AlertDialog(
            visible = true,
            onDismissRequest = { unavailable = false },
            title = { Text(stringResource(R.string.keyboard_title)) },
            text = { Text(stringResource(R.string.keyboard_body)) },
            confirmButton = {
                AlertDialogDefaults.ConfirmButton(onClick = { unavailable = false })
            },
            dismissButton = {
                AlertDialogDefaults.DismissButton(onClick = { unavailable = false })
            },
        )
    }
    return { prompt ->
        val remoteInput = RemoteInput.Builder(MESSAGE_ENTRY_KEY)
            .setLabel(prompt)
            .build()
        val intent = RemoteInputIntentHelper.createActionRemoteInputIntent()
        RemoteInputIntentHelper.putRemoteInputsExtra(intent, listOf(remoteInput))
        try {
            launcher.launch(intent)
        } catch (_: ActivityNotFoundException) {
            unavailable = true
        }
    }
}
