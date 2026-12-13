package com.gizmo.signx.ui

import android.app.Activity
import android.app.KeyguardManager
import android.content.ActivityNotFoundException
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.wear.compose.material3.AlertDialog
import androidx.wear.compose.material3.AlertDialogDefaults
import androidx.wear.compose.material3.Text
import com.gizmo.signx.R

@Composable
fun rememberUnlock(
    title: String = stringResource(R.string.unlock_title),
    body: String = stringResource(R.string.unlock_body),
): (() -> Unit) -> Unit {
    val context = LocalContext.current
    var needsLock by remember { mutableStateOf(false) }
    val pending = remember { mutableStateOf<(() -> Unit)?>(null) }
    val launcher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult(),
    ) { result ->
        val action = pending.value
        pending.value = null
        if (result.resultCode == Activity.RESULT_OK) action?.invoke()
    }
    if (needsLock) {
        AlertDialog(
            visible = true,
            onDismissRequest = { needsLock = false },
            title = { Text(stringResource(R.string.lock_title), textAlign = TextAlign.Center) },
            text = { Text(stringResource(R.string.lock_body), textAlign = TextAlign.Center) },
            confirmButton = {
                AlertDialogDefaults.ConfirmButton(onClick = { needsLock = false })
            },
            dismissButton = {
                AlertDialogDefaults.DismissButton(onClick = { needsLock = false })
            },
        )
    }
    return { action ->
        val keyguard = context.getSystemService(KeyguardManager::class.java)
        @Suppress("DEPRECATION")
        val intent = if (keyguard?.isDeviceSecure == true) {
            keyguard.createConfirmDeviceCredentialIntent(title, body)
        } else {
            null
        }
        if (intent == null) {
            needsLock = true
        } else {
            pending.value = action
            try {
                launcher.launch(intent)
            } catch (_: ActivityNotFoundException) {
                pending.value = null
                needsLock = true
            }
        }
    }
}
