package com.gizmo.signx.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.wear.compose.material3.AlertDialog
import androidx.wear.compose.material3.AlertDialogDefaults
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.wear.compose.foundation.lazy.TransformingLazyColumn
import androidx.wear.compose.foundation.lazy.rememberTransformingLazyColumnState
import androidx.wear.compose.material3.Button
import androidx.wear.compose.material3.ListHeader
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.ScreenScaffold
import androidx.wear.compose.material3.SurfaceTransformation
import androidx.wear.compose.material3.Text
import androidx.wear.compose.material3.lazy.rememberTransformationSpec
import androidx.wear.compose.material3.lazy.transformedHeight
import com.gizmo.signx.R
import com.gizmo.signx.data.LINK_CELLULAR
import com.gizmo.signx.data.LINK_PHONE
import com.gizmo.signx.data.LINK_WIFI
import com.gizmo.signx.data.NETWORK_MAINNET
import com.gizmo.signx.data.NETWORK_TESTNET
import com.gizmo.signx.data.nextLink
import com.gizmo.signx.xrpl.nfcSeed
import com.gizmo.signx.xrpl.shortAddress

@Composable
fun SettingsScreen(
    viewModel: WalletViewModel,
    onHistory: () -> Unit,
) {
    val snapshot by viewModel.state.collectAsStateWithLifecycle()
    val listState = rememberTransformingLazyColumnState()
    val spec = rememberTransformationSpec()
    val networkLabel = if (snapshot.network == NETWORK_MAINNET) "Mainnet" else "Testnet"
    val linkLabel = when (snapshot.link) {
        LINK_WIFI -> stringResource(R.string.link_wifi)
        LINK_CELLULAR -> stringResource(R.string.link_cellular)
        LINK_PHONE -> stringResource(R.string.link_phone)
        else -> stringResource(R.string.link_auto)
    }
    var revealedKey by remember { mutableStateOf<String?>(null) }
    var showQr by remember { mutableStateOf(false) }
    val unlockKey = rememberUnlock(
        title = stringResource(R.string.private_key_title),
        body = stringResource(R.string.unlock_body),
    )
    val unlockImport = rememberUnlock(
        title = stringResource(R.string.use_my_key),
        body = stringResource(R.string.unlock_body),
    )
    val context = LocalContext.current
    val seedPrompt = stringResource(R.string.seed_prompt)
    var showFill by remember { mutableStateOf(false) }
    var showSlogan by remember { mutableStateOf(false) }
    var listenNfc by remember { mutableStateOf(false) }
    var nfcNote by remember { mutableStateOf("") }
    val askSeed = rememberMessageEntry { raw -> viewModel.importWallet(raw) }
    Box(Modifier.fillMaxSize()) {
    ScreenScaffold(scrollState = listState) { contentPadding ->
        TransformingLazyColumn(
            state = listState,
            contentPadding = contentPadding,
        ) {
            item(key = "header") {
                ListHeader(
                    modifier = Modifier
                        .fillMaxWidth()
                        .transformedHeight(this, spec),
                    transformation = SurfaceTransformation(spec),
                ) {
                    Text(
                        text = stringResource(R.string.settings_title),
                        modifier = Modifier.fillMaxWidth(),
                        textAlign = TextAlign.Center,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            item(key = "network") {
                SettingButton(
                    label = stringResource(R.string.network) + " · " + networkLabel,
                    spec = spec,
                    onClick = {
                        viewModel.setNetwork(
                            if (snapshot.network == NETWORK_TESTNET) NETWORK_MAINNET else NETWORK_TESTNET,
                        )
                    },
                )
            }
            item(key = "link") {
                SettingButton(
                    label = stringResource(R.string.connection) + " · " + linkLabel,
                    spec = spec,
                    onClick = { viewModel.setLink(nextLink(snapshot.link)) },
                )
            }
            item(key = "watch") {
                SettingButton(
                    label = stringResource(R.string.this_watch) + " · " + shortAddress(snapshot.signerAddress),
                    spec = spec,
                    onClick = { showQr = true },
                )
            }
            item(key = "history") {
                SettingButton(
                    label = stringResource(R.string.history),
                    spec = spec,
                    onClick = onHistory,
                )
            }
            item(key = "address") {
                Text(
                    text = snapshot.signerAddress,
                    modifier = Modifier
                        .fillMaxWidth()
                        .transformedHeight(this, spec)
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                    textAlign = TextAlign.Center,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodySmall,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            item(key = "private-key") {
                SettingButton(
                    label = stringResource(R.string.private_key),
                    spec = spec,
                    onClick = { unlockKey { revealedKey = viewModel.signerSecret() } },
                )
            }
            item(key = "import-key") {
                SettingButton(
                    label = stringResource(R.string.use_my_key),
                    spec = spec,
                    onClick = { unlockImport { showFill = true } },
                )
            }
            item(key = "haptics") {
                SettingButton(
                    label = stringResource(R.string.vibration) + " · " +
                        stringResource(if (snapshot.haptics) R.string.toggle_on else R.string.toggle_off),
                    spec = spec,
                    onClick = { viewModel.setHaptics(!snapshot.haptics) },
                )
            }
            item(key = "note") {
                Text(
                    text = stringResource(R.string.stored_on_watch),
                    modifier = Modifier
                        .fillMaxWidth()
                        .transformedHeight(this, spec)
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                    textAlign = TextAlign.Center,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodySmall,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
        if (showQr) {
            AddressQr(address = snapshot.signerAddress, onDismiss = { showQr = false })
        }
        revealedKey?.let { secret ->
            PrivateKeyReveal(secret = secret, onDismiss = { revealedKey = null })
        }
        if (showFill) {
            FillChooser(
                title = seedPrompt,
                onKeyboard = {
                    showFill = false
                    askSeed(seedPrompt)
                },
                onNfc = {
                    showFill = false
                    if (snapshot.seenKeyNfcSlogan) listenNfc = true else showSlogan = true
                },
                onDismiss = { showFill = false },
            )
        }
        if (showSlogan) {
            KeyNfcSlogan(
                onContinue = {
                    viewModel.markKeyNfcSloganSeen()
                    showSlogan = false
                    listenNfc = true
                },
            )
        }
        if (listenNfc) {
            NfcListen(
                onPayload = { text ->
                    listenNfc = false
                    val seed = nfcSeed(text)
                    if (seed == null) nfcNote = context.getString(R.string.nfc_no_seed) else viewModel.importWallet(seed)
                },
                onMissing = {
                    listenNfc = false
                    nfcNote = context.getString(R.string.nfc_missing)
                },
                onDismiss = { listenNfc = false },
            )
        }
        AlertDialog(
            visible = nfcNote.isNotBlank(),
            onDismissRequest = { nfcNote = "" },
            title = { Text(stringResource(R.string.nfc), textAlign = TextAlign.Center) },
            text = { Text(nfcNote, textAlign = TextAlign.Center) },
            confirmButton = {
                AlertDialogDefaults.ConfirmButton(onClick = { nfcNote = "" })
            },
        )
    }
}

@Composable
private fun androidx.wear.compose.foundation.lazy.TransformingLazyColumnItemScope.SettingButton(
    label: String,
    spec: androidx.wear.compose.material3.lazy.TransformationSpec,
    onClick: () -> Unit,
) {
    Button(
        onClick = onClick,
        label = {
            Text(
                text = label,
                modifier = Modifier.fillMaxWidth(),
                textAlign = TextAlign.Center,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        },
        modifier = Modifier
            .fillMaxWidth()
            .transformedHeight(this, spec),
        transformation = SurfaceTransformation(spec),
    )
}
