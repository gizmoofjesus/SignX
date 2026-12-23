package com.gizmo.signx.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.wear.compose.foundation.lazy.rememberTransformingLazyColumnState
import androidx.wear.compose.material3.AlertDialog
import androidx.wear.compose.material3.AlertDialogDefaults
import androidx.wear.compose.material3.Button
import androidx.wear.compose.material3.ButtonDefaults
import androidx.wear.compose.material3.EdgeButton
import androidx.wear.compose.material3.EdgeButtonSize
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.ScreenScaffold
import androidx.wear.compose.material3.Text
import com.gizmo.signx.R
import com.gizmo.signx.data.PROPOSAL_OPEN
import com.gizmo.signx.data.PROPOSAL_SUBMITTED
import com.gizmo.signx.data.PayOutcome
import com.gizmo.signx.data.quorumMet
import com.gizmo.signx.xrpl.appendAmount
import com.gizmo.signx.xrpl.formatDropsDigits
import com.gizmo.signx.xrpl.formatDropsExact
import com.gizmo.signx.xrpl.nfcDestination
import com.gizmo.signx.xrpl.parseXrpToDrops
import com.gizmo.signx.xrpl.shortAddress

private val KeyFill = Color(0xFF1E2430)
private val CheckFill = Color(0xFFA8CFF5)
private val CheckInk = Color(0xFF1B2836)
private val SignBlue = Color(0xFF2F6BFF)

@Composable
fun PayScreen(
    viewModel: WalletViewModel,
    vaultId: String,
    onNext: (String) -> Unit,
) {
    val snapshot by viewModel.state.collectAsStateWithLifecycle()
    val vault = snapshot.vaults.find { it.id == vaultId }
    var amount by remember { mutableStateOf("0") }
    var available by remember { mutableStateOf<Long?>(null) }
    var showIncrease by remember { mutableStateOf(false) }
    LaunchedEffect(vaultId) {
        viewModel.prepareSpend(vaultId) { available = it }
    }
    val drops = parseXrpToDrops(amount.trimEnd('.'))
    val shown = if (amount.endsWith(".")) amount + " XRP" else if (drops != null) formatDropsExact(drops) else "$amount XRP"
    val listState = rememberTransformingLazyColumnState()
    val continueAmount = {
        val spend = available
        val entered = drops
        when {
            entered == null || spend == null -> Unit
            entered > spend -> showIncrease = true
            else -> onNext(formatDropsDigits(entered))
        }
    }
    ScreenScaffold(scrollState = listState) { padding ->
        Column(modifier = Modifier.fillMaxSize()) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(
                        start = 12.dp,
                        top = padding.calculateTopPadding(),
                        end = 12.dp,
                    ),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                Text(
                    text = stringResource(R.string.send),
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                )
                Text(
                    text = stringResource(R.string.from_account) + " " + shortAddress(vault?.address.orEmpty()),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodySmall,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = if (available == null) {
                        stringResource(R.string.available_spend, "…")
                    } else {
                        stringResource(R.string.available_spend, formatDropsExact(available!!))
                    },
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodySmall,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = shown,
                    fontSize = 20.sp,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            AmountKeypad(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(start = 10.dp, end = 10.dp, bottom = 6.dp),
                onKey = { amount = appendAmount(amount, it) },
                onCheck = continueAmount,
            )
        }
    }
    AlertDialog(
        visible = showIncrease,
        onDismissRequest = { showIncrease = false },
        title = { Text(stringResource(R.string.increase_spend), textAlign = TextAlign.Center) },
        text = {
            Text(
                text = if (available == null) "…" else formatDropsExact(available!!),
                textAlign = TextAlign.Center,
            )
        },
        confirmButton = {
            AlertDialogDefaults.ConfirmButton(onClick = { showIncrease = false })
        },
    )
}

@Composable
fun PayDestinationScreen(
    viewModel: WalletViewModel,
    onAddress: (String) -> Unit,
    onAddressBook: () -> Unit,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    var listenNfc by remember { mutableStateOf(false) }
    var nfcNote by remember { mutableStateOf("") }
    val prompt = stringResource(R.string.destination_prompt)
    val invalid = stringResource(R.string.destination_invalid)
    val askDestination = rememberMessageEntry { raw ->
        if (viewModel.isClassicAddress(raw)) onAddress(raw.trim()) else nfcNote = invalid
    }
    Box(Modifier.fillMaxSize()) {
        if (listenNfc) {
            NfcListen(
                onPayload = { text ->
                    listenNfc = false
                    val address = nfcDestination(text)
                    if (address == null) nfcNote = context.getString(R.string.nfc_no_address) else onAddress(address)
                },
                onMissing = {
                    listenNfc = false
                    nfcNote = context.getString(R.string.nfc_missing)
                },
                onDismiss = { listenNfc = false },
            )
        } else {
            FillChooser(
                title = prompt,
                onKeyboard = { askDestination(prompt) },
                onNfc = { listenNfc = true },
                onDismiss = onBack,
                onAddressBook = onAddressBook,
            )
        }
        AlertDialog(
            visible = nfcNote.isNotBlank(),
            onDismissRequest = { nfcNote = "" },
            title = { Text(prompt, textAlign = TextAlign.Center) },
            text = { Text(nfcNote, textAlign = TextAlign.Center) },
            confirmButton = {
                AlertDialogDefaults.ConfirmButton(onClick = { nfcNote = "" })
            },
        )
    }
}

@Composable
fun PayTagScreen(
    initial: String,
    onDone: (String) -> Unit,
) {
    var text by remember { mutableStateOf(initial) }
    var warn by remember { mutableStateOf(false) }
    val prompt = stringResource(R.string.destination_tag)
    val ask = rememberMessageEntry { text = it.trim() }
    Box(Modifier.fillMaxSize().padding(horizontal = 12.dp, vertical = 16.dp)) {
        Text(
            text = prompt,
            modifier = Modifier.align(Alignment.TopCenter),
            textAlign = TextAlign.Center,
            maxLines = 1,
        )
        Row(
            modifier = Modifier
                .align(Alignment.Center)
                .fillMaxWidth()
                .background(KeyFill, RoundedCornerShape(12.dp))
                .clickable { ask(prompt) }
                .padding(horizontal = 8.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = text.ifBlank { prompt },
                modifier = Modifier.weight(1f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (text.isBlank()) {
                Text(
                    text = stringResource(R.string.na),
                    color = SignBlue,
                    modifier = Modifier
                        .clickable { warn = true }
                        .padding(start = 6.dp),
                    maxLines = 1,
                )
            }
        }
        if (text.isNotBlank()) {
            Button(
                onClick = { onDone(text) },
                colors = ButtonDefaults.buttonColors(
                    containerColor = SignBlue,
                    contentColor = Color.White,
                ),
                label = {
                    Text(
                        text = stringResource(R.string.next),
                        modifier = Modifier.fillMaxWidth(),
                        textAlign = TextAlign.Center,
                    )
                },
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth(),
            )
        }
        AlertDialog(
            visible = warn,
            onDismissRequest = { warn = false },
            title = {
                Text(
                    text = stringResource(R.string.exchange_tag),
                    color = Color(0xFFFFEB3B),
                    textAlign = TextAlign.Center,
                )
            },
            confirmButton = {
                Text(
                    text = "✓",
                    color = SignBlue,
                    textAlign = TextAlign.Center,
                    style = MaterialTheme.typography.titleLarge,
                    modifier = Modifier
                        .clickable {
                            warn = false
                            onDone("")
                        }
                        .padding(12.dp),
                )
            },
            dismissButton = {
                Text(
                    text = "✕",
                    color = Color(0xFFE53935),
                    textAlign = TextAlign.Center,
                    style = MaterialTheme.typography.titleLarge,
                    modifier = Modifier
                        .clickable { warn = false }
                        .padding(12.dp),
                )
            },
        )
    }
}

@Composable
fun PayConfirmScreen(
    viewModel: WalletViewModel,
    vaultId: String,
    amount: String,
    destination: String,
    tag: String,
    onCreated: (String) -> Unit,
) {
    val snapshot by viewModel.state.collectAsStateWithLifecycle()
    var showIncrease by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    val drops = parseXrpToDrops(amount)
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp, vertical = 18.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Text(
                text = if (drops == null) amount else formatDropsExact(drops),
                fontSize = 20.sp,
                textAlign = TextAlign.Center,
                maxLines = 1,
            )
            Text(
                text = stringResource(R.string.to_address),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
            Text(
                text = shortAddress(destination),
                textAlign = TextAlign.Center,
                maxLines = 1,
            )
            Text(
                text = destination,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (tag.isNotBlank()) {
                Text(
                    text = tag,
                    style = MaterialTheme.typography.bodySmall,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (snapshot.notice.isNotBlank() && snapshot.notice != "Ledger updated.") {
                Text(
                    text = snapshot.notice,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    maxLines = 3,
                )
            }
        }
        Button(
            onClick = {
                if (busy || drops == null) return@Button
                busy = true
                viewModel.submitPay(vaultId, destination, amount, tag) { attempt ->
                    busy = false
                    when (attempt.outcome) {
                        PayOutcome.CREATED -> onCreated(attempt.proposalId)
                        PayOutcome.OVER_SPEND -> showIncrease = true
                        PayOutcome.REJECTED -> Unit
                    }
                }
            },
            enabled = drops != null && !busy,
            colors = ButtonDefaults.buttonColors(
                containerColor = SignBlue,
                contentColor = Color.White,
                disabledContainerColor = SignBlue,
                disabledContentColor = Color.White,
            ),
            label = {
                Text(
                    text = stringResource(R.string.confirm),
                    modifier = Modifier.fillMaxWidth(),
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                )
            },
            modifier = Modifier.fillMaxWidth(),
        )
    }
    AlertDialog(
        visible = showIncrease,
        onDismissRequest = { showIncrease = false },
        title = { Text(stringResource(R.string.increase_spend), textAlign = TextAlign.Center) },
        confirmButton = {
            AlertDialogDefaults.ConfirmButton(onClick = { showIncrease = false })
        },
    )
}

@Composable
fun PaySignScreen(
    viewModel: WalletViewModel,
    vaultId: String,
    proposalId: String,
    onDone: () -> Unit,
) {
    val snapshot by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val vault = snapshot.vaults.find { it.id == vaultId }
    val proposal = vault?.proposals?.find { it.id == proposalId }
    val unlock = rememberUnlock()
    val signed = proposal?.signatures?.any { it.account == snapshot.signerAddress } == true
    val ready = vault != null && proposal != null && quorumMet(vault, proposal)
    val finished = proposal?.status == PROPOSAL_SUBMITTED
    val canSign = proposal != null && proposal.status == PROPOSAL_OPEN && (!signed || ready)
    val notice = snapshot.notice.takeUnless { it == "Ledger updated." }.orEmpty()
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp, vertical = 18.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Text(text = stringResource(R.string.sign), textAlign = TextAlign.Center)
            Text(
                text = if (proposal == null) "…" else formatDropsExact(proposal.amountDrops),
                fontSize = 20.sp,
                textAlign = TextAlign.Center,
                maxLines = 1,
            )
            Text(
                text = stringResource(R.string.to_address) + " " + shortAddress(proposal?.destination.orEmpty()),
                textAlign = TextAlign.Center,
                maxLines = 1,
            )
            if (notice.isNotBlank()) {
                Text(
                    text = notice,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    maxLines = 4,
                )
            }
        }
        Button(
            onClick = {
                if (finished) {
                    onDone()
                    return@Button
                }
                if (!canSign) return@Button
                unlock {
                    if (snapshot.haptics) performClick(context)
                    if (!signed) {
                        viewModel.signAndSubmit(vaultId, proposalId)
                    } else {
                        viewModel.submit(vaultId, proposalId)
                    }
                }
            },
            enabled = finished || canSign,
            colors = ButtonDefaults.buttonColors(
                containerColor = SignBlue,
                contentColor = Color.White,
                disabledContainerColor = SignBlue,
                disabledContentColor = Color.White,
            ),
            label = {
                Text(
                    text = when {
                        finished -> stringResource(R.string.done)
                        !signed || !ready -> stringResource(R.string.sign)
                        else -> stringResource(R.string.submit)
                    },
                    modifier = Modifier.fillMaxWidth(),
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                )
            },
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
private fun AmountKeypad(
    modifier: Modifier = Modifier,
    onKey: (String) -> Unit,
    onCheck: () -> Unit,
) {
    val rows = listOf(
        listOf("1", "2", "3"),
        listOf("4", "5", "6"),
        listOf("7", "8", "9"),
        listOf(".", "0", "⌫"),
    )
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        rows.forEach { row ->
            Row(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                row.forEach { key ->
                    KeyCap(key, Modifier.weight(1f)) { onKey(key) }
                }
            }
        }
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .background(CheckFill, RoundedCornerShape(10.dp))
                .clickable(onClick = onCheck),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = "✓",
                color = CheckInk,
                fontSize = 18.sp,
                textAlign = TextAlign.Center,
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun KeyCap(label: String, modifier: Modifier, onClick: () -> Unit) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(KeyFill, RoundedCornerShape(8.dp))
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(text = label, textAlign = TextAlign.Center, maxLines = 1)
    }
}
