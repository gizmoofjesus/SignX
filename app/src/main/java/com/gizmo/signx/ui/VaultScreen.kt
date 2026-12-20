package com.gizmo.signx.ui

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.wear.compose.foundation.lazy.TransformingLazyColumn
import androidx.wear.compose.foundation.lazy.TransformingLazyColumnItemScope
import androidx.wear.compose.foundation.lazy.items
import androidx.wear.compose.foundation.lazy.rememberTransformingLazyColumnState
import androidx.wear.compose.material3.AlertDialog
import androidx.wear.compose.material3.AlertDialogDefaults
import androidx.wear.compose.material3.Button
import androidx.wear.compose.material3.EdgeButton
import androidx.wear.compose.material3.EdgeButtonSize
import androidx.wear.compose.material3.ListHeader
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.ScreenScaffold
import androidx.wear.compose.material3.SurfaceTransformation
import androidx.wear.compose.material3.Text
import androidx.wear.compose.material3.lazy.TransformationSpec
import androidx.wear.compose.material3.lazy.rememberTransformationSpec
import androidx.wear.compose.material3.lazy.transformedHeight
import com.gizmo.signx.R
import com.gizmo.signx.data.NETWORK_TESTNET
import com.gizmo.signx.data.PROPOSAL_OPEN
import com.gizmo.signx.data.PayOutcome
import com.gizmo.signx.data.collectedWeight
import com.gizmo.signx.data.quorumMet
import com.gizmo.signx.xrpl.formatDrops
import com.gizmo.signx.xrpl.formatDropsExact
import com.gizmo.signx.xrpl.nfcDestination
import com.gizmo.signx.xrpl.shortAddress

@Composable
fun VaultScreen(
    viewModel: WalletViewModel,
    vaultId: String,
    onSigners: () -> Unit,
    onBack: () -> Unit,
) {
    val snapshot by viewModel.state.collectAsStateWithLifecycle()
    val vault = snapshot.vaults.find { it.id == vaultId }
    if (vault == null) {
        LaunchedEffect(vaultId) { onBack() }
        Box(Modifier.fillMaxSize())
        return
    }
    LaunchedEffect(vaultId) { viewModel.refresh(vaultId) }
    val context = LocalContext.current
    val listState = rememberTransformingLazyColumnState()
    val spec = rememberTransformationSpec()
    var confirmDelete by remember { mutableStateOf(false) }
    var revealedKey by remember { mutableStateOf<String?>(null) }
    val unlock = rememberUnlock()
    val unlockKey = rememberUnlock(
        title = stringResource(R.string.private_key_title),
        body = stringResource(R.string.unlock_body),
    )
    var destination by remember { mutableStateOf("") }
    var showFill by remember { mutableStateOf(false) }
    var listenNfc by remember { mutableStateOf(false) }
    var nfcNote by remember { mutableStateOf("") }
    var showIncrease by remember { mutableStateOf(false) }
    var availableText by remember { mutableStateOf("") }
    val amountPrompt = stringResource(R.string.amount_prompt)
    val availablePattern = stringResource(R.string.available_spend)
    val askAmount = rememberMessageEntry { raw ->
        viewModel.submitPay(vaultId, destination, raw) { result ->
            when (result) {
                PayOutcome.CREATED -> if (snapshot.haptics) performClick(context)
                PayOutcome.OVER_SPEND -> showIncrease = true
                PayOutcome.REJECTED -> Unit
            }
        }
    }
    val openAmount = { address: String ->
        destination = address
        viewModel.prepareSpend(vaultId) { drops ->
            availableText = if (drops == null) "" else availablePattern.format(formatDropsExact(drops))
            askAmount(availableText.ifBlank { amountPrompt })
        }
    }
    val askDestination = rememberMessageEntry { raw -> openAmount(raw) }
    val askSignature = rememberMessageEntry { raw -> viewModel.importSignature(vaultId, raw) }
    val destinationPrompt = stringResource(R.string.destination_prompt)
    val signaturePrompt = stringResource(R.string.signature_prompt)
    Box(Modifier.fillMaxSize()) {
        ScreenScaffold(
            scrollState = listState,
            edgeButton = {
                EdgeButton(
                    onClick = { showFill = true },
                    buttonSize = EdgeButtonSize.ExtraSmall,
                ) {
                    Text(
                        text = stringResource(R.string.pay),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            },
        ) { contentPadding ->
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
                            text = shortAddress(vault.address),
                            modifier = Modifier.fillMaxWidth(),
                            textAlign = TextAlign.Center,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                item(key = "balance") {
                    Text(
                        text = formatDrops(vault.balanceDrops) + " · " + vault.quorum + " of " +
                            vault.signers.sumOf { it.weight }.coerceAtLeast(vault.quorum),
                        modifier = Modifier
                            .fillMaxWidth()
                            .transformedHeight(this, spec)
                            .padding(horizontal = 8.dp),
                        textAlign = TextAlign.Center,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (snapshot.notice.isNotBlank()) {
                    item(key = "notice") {
                        Text(
                            text = snapshot.notice,
                            modifier = Modifier
                                .fillMaxWidth()
                                .transformedHeight(this, spec)
                                .padding(horizontal = 8.dp),
                            textAlign = TextAlign.Center,
                            maxLines = 8,
                            overflow = TextOverflow.Ellipsis,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                }
                items(count = vault.proposals.size, key = { index -> vault.proposals[index].id }) { index ->
                    val proposal = vault.proposals[index]
                    val weight = collectedWeight(vault, proposal)
                    val body = formatDropsExact(proposal.amountDrops) + "\n" +
                        shortAddress(proposal.destination) + "\n" +
                        "$weight/${vault.quorum} · " + proposal.status +
                        if (proposal.result.isBlank()) "" else "\n" + proposal.result
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .graphicsLayer {
                                with(spec) { applyContainerTransformation(scrollProgress) }
                            }
                            .transformedHeight(this, spec)
                            .padding(vertical = 2.dp),
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(
                                    MaterialTheme.colorScheme.surfaceContainerHigh,
                                    RoundedCornerShape(16.dp),
                                )
                                .padding(horizontal = 10.dp, vertical = 6.dp),
                        ) {
                            Text(
                                text = body,
                                maxLines = 6,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
                item(key = "refresh") {
                    ActionButton(stringResource(R.string.refresh), spec) {
                        click(context, snapshot.haptics)
                        viewModel.refresh(vaultId)
                    }
                }
                item(key = "signers") {
                    ActionButton(stringResource(R.string.signers), spec, onSigners)
                }
                if (vault.holdsMaster) {
                    item(key = "private-key") {
                        ActionButton(stringResource(R.string.private_key), spec) {
                            unlockKey {
                                viewModel.vaultSecret(vaultId)?.let { revealedKey = it }
                            }
                        }
                    }
                }
                item(key = "quorum") {
                    ActionButton(stringResource(R.string.quorum) + " · " + vault.quorum, spec) {
                        viewModel.cycleQuorum(vaultId)
                    }
                }
                if (vault.holdsMaster && !vault.masterDisabled && vault.address != snapshot.signerAddress) {
                    item(key = "publish") {
                        ActionButton(stringResource(R.string.publish), spec) {
                            click(context, snapshot.haptics)
                            viewModel.publish(vaultId)
                        }
                    }
                }
                if (snapshot.network == NETWORK_TESTNET) {
                    item(key = "fund") {
                        ActionButton(stringResource(R.string.fund), spec) {
                            click(context, snapshot.haptics)
                            viewModel.fund(vaultId)
                        }
                    }
                }
                item(key = "import") {
                    ActionButton(stringResource(R.string.import_sig), spec) { askSignature(signaturePrompt) }
                }
                vault.proposals.filter { it.status == PROPOSAL_OPEN }.forEach { proposal ->
                    item(key = "sign-" + proposal.id) {
                        ActionButton(stringResource(R.string.sign) + " " + shortAddress(proposal.destination), spec) {
                            unlock { viewModel.sign(vaultId, proposal.id) }
                        }
                    }
                    item(key = "export-" + proposal.id) {
                        ActionButton(stringResource(R.string.export_sig), spec) {
                            viewModel.exportSignature(vaultId, proposal.id)
                        }
                    }
                    if (quorumMet(vault, proposal)) {
                        item(key = "submit-" + proposal.id) {
                            ActionButton(stringResource(R.string.submit), spec) {
                                unlock {
                                    click(context, snapshot.haptics)
                                    viewModel.submit(vaultId, proposal.id)
                                }
                            }
                        }
                    }
                }
                item(key = "delete") {
                    ActionButton(stringResource(R.string.delete_vault), spec) { confirmDelete = true }
                }
            }
        }
        AlertDialog(
            visible = confirmDelete,
            onDismissRequest = { confirmDelete = false },
            title = { Text(stringResource(R.string.delete_title), textAlign = TextAlign.Center) },
            text = { Text(stringResource(R.string.delete_body), textAlign = TextAlign.Center) },
            confirmButton = {
                AlertDialogDefaults.ConfirmButton(
                    onClick = {
                        confirmDelete = false
                        viewModel.deleteVault(vaultId)
                    },
                )
            },
            dismissButton = {
                AlertDialogDefaults.DismissButton(onClick = { confirmDelete = false })
            },
        )
        revealedKey?.let { secret ->
            PrivateKeyReveal(secret = secret, onDismiss = { revealedKey = null })
        }
        if (showFill) {
            FillChooser(
                title = destinationPrompt,
                onKeyboard = {
                    showFill = false
                    askDestination(destinationPrompt)
                },
                onNfc = {
                    showFill = false
                    listenNfc = true
                },
                onDismiss = { showFill = false },
            )
        }
        if (listenNfc) {
            NfcListen(
                onPayload = { text ->
                    listenNfc = false
                    val address = nfcDestination(text)
                    if (address == null) nfcNote = context.getString(R.string.nfc_no_address) else openAmount(address)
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
        AlertDialog(
            visible = showIncrease,
            onDismissRequest = { showIncrease = false },
            title = { Text(stringResource(R.string.increase_spend), textAlign = TextAlign.Center) },
            text = {
                Text(
                    text = availableText.ifBlank { stringResource(R.string.amount_prompt) },
                    textAlign = TextAlign.Center,
                )
            },
            confirmButton = {
                AlertDialogDefaults.ConfirmButton(onClick = { showIncrease = false })
            },
        )
    }
}

@Composable
private fun TransformingLazyColumnItemScope.ActionButton(
    label: String,
    spec: TransformationSpec,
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

private fun click(context: Context, haptics: Boolean) {
    if (haptics) performClick(context)
}
