package com.gizmo.signx.ui

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.wear.compose.foundation.lazy.TransformingLazyColumn
import androidx.wear.compose.foundation.lazy.TransformingLazyColumnItemScope
import androidx.wear.compose.foundation.lazy.items
import androidx.wear.compose.foundation.lazy.rememberTransformingLazyColumnState
import androidx.wear.compose.material3.AlertDialog
import androidx.wear.compose.material3.AlertDialogDefaults
import androidx.wear.compose.material3.Button
import androidx.wear.compose.material3.ButtonDefaults
import androidx.wear.compose.material3.EdgeButton
import androidx.wear.compose.material3.EdgeButtonSize
import androidx.wear.compose.material3.ListHeader
import androidx.wear.compose.material3.LocalTextStyle
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.ScreenScaffold
import androidx.wear.compose.material3.SurfaceTransformation
import androidx.wear.compose.material3.Text
import androidx.wear.compose.material3.TitleCard
import androidx.wear.compose.material3.lazy.TransformationSpec
import androidx.wear.compose.material3.lazy.rememberTransformationSpec
import androidx.wear.compose.material3.lazy.transformedHeight
import com.gizmo.signx.R
import com.gizmo.signx.data.AccountActivity
import com.gizmo.signx.data.NETWORK_MAINNET
import com.gizmo.signx.xrpl.formatDropCount
import com.gizmo.signx.xrpl.formatDrops
import com.gizmo.signx.xrpl.formatDropsExact
import com.gizmo.signx.xrpl.nfcPublic
import com.gizmo.signx.xrpl.reservedHoldDrops
import com.gizmo.signx.xrpl.shortAddress
import com.gizmo.signx.xrpl.spendableDrops
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.net.URLEncoder
import kotlin.math.roundToInt

private val IconBlue = Color(0xFFA8CFF5)
private val YesBlue = Color(0xFF2F6BFF)
private val RemoveRed = Color(0xFFE53935)
private val UnhideGrey = Color(0xFF9AA0A6)
private val UnhideButton = Color(0xFF3C4148)

@Composable
fun HistoryScreen(
    viewModel: WalletViewModel,
    readOnly: Boolean = false,
    onLeave: () -> Unit = {},
    onAddressBook: () -> Unit = {},
) {
    val snapshot by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var viewHash by remember { mutableStateOf<String?>(null) }
    var browserMissing by remember { mutableStateOf(false) }
    var confirmRemove by remember { mutableStateOf(false) }
    var showViewed by remember { mutableStateOf(false) }
    var showFill by remember { mutableStateOf(false) }
    var listenNfc by remember { mutableStateOf(false) }
    var nfcNote by remember { mutableStateOf("") }
    val viewing = readOnly && snapshot.viewerAddress.isNotBlank()
    val keyPrompt = stringResource(R.string.public_key_prompt)
    val askKey = rememberMessageEntry { raw -> viewModel.openViewer(raw) }
    LaunchedEffect(readOnly) {
        if (readOnly) viewModel.loadViewerHistory() else viewModel.loadHistory()
    }
    val hidden = if (readOnly) snapshot.viewerHidden.toSet() else snapshot.hiddenTransactions.toSet()
    val history = if (readOnly) snapshot.viewerHistory else snapshot.history
    val rows = history.filter { it.hash !in hidden }
    val watchedAddress = if (readOnly) snapshot.viewerAddress else snapshot.signerAddress
    val listState = rememberTransformingLazyColumnState()
    val spec = rememberTransformationSpec()
    Box(Modifier.fillMaxSize()) {
        ScreenScaffold(
            scrollState = listState,
            edgeButton = {
                EdgeButton(
                    onClick = { if (readOnly) viewModel.loadViewerHistory() else viewModel.loadHistory() },
                    buttonSize = EdgeButtonSize.ExtraSmall,
                ) {
                    Text(
                        text = stringResource(R.string.refresh),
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
                            text = stringResource(if (readOnly) R.string.viewer else R.string.history),
                            modifier = Modifier.fillMaxWidth(),
                            textAlign = TextAlign.Center,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                item(key = "unhide") {
                    if (viewing) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .transformedHeight(this, spec),
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Button(
                                onClick = { showViewed = true },
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = UnhideButton,
                                    contentColor = UnhideGrey,
                                ),
                                label = {
                                    Text(
                                        text = stringResource(R.string.viewed_wallets),
                                        textAlign = TextAlign.Center,
                                        color = UnhideGrey,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                },
                                modifier = Modifier.weight(1f),
                            )
                            Button(
                                onClick = { confirmRemove = true },
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = RemoveRed,
                                    contentColor = Color.White,
                                ),
                                label = {
                                    Text(
                                        text = stringResource(R.string.remove),
                                        textAlign = TextAlign.Center,
                                        color = Color.White,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                },
                                modifier = Modifier.weight(1f),
                            )
                        }
                    } else {
                        Button(
                            onClick = {
                                if (readOnly) showViewed = true else viewModel.unhideTransactions()
                            },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = UnhideButton,
                                contentColor = UnhideGrey,
                            ),
                            label = {
                                Text(
                                    text = stringResource(if (readOnly) R.string.viewed_wallets else R.string.unhide),
                                    modifier = Modifier.fillMaxWidth(),
                                    textAlign = TextAlign.Center,
                                    color = UnhideGrey,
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
                }
                if (readOnly) {
                    item(key = "public-key") {
                        if (viewing) {
                            val balance = snapshot.viewerBalanceDrops
                            val spendDrops = if (balance < 0) -1 else spendableDrops(balance, snapshot.viewerReserveDrops)
                            val reserveDrops = if (balance < 0) -1 else reservedHoldDrops(balance, snapshot.viewerReserveDrops)
                            SpendReserve(
                                spec = spec,
                                spendable = if (spendDrops < 0) "…" else formatDropsExact(spendDrops),
                                reserved = if (reserveDrops < 0) "…" else formatDrops(reserveDrops),
                                reservedDetail = if (reserveDrops < 0) {
                                    "…"
                                } else {
                                    formatDropsExact(reserveDrops) + "\n" + formatDropCount(reserveDrops)
                                },
                            )
                        } else {
                            Button(
                                onClick = { showFill = true },
                                label = {
                                    Text(
                                        text = stringResource(R.string.public_key_prompt),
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
                    }
                    item(key = "read-only") {
                        Text(
                            text = stringResource(R.string.read_only),
                            modifier = Modifier
                                .fillMaxWidth()
                                .transformedHeight(this, spec)
                                .padding(horizontal = 8.dp),
                            textAlign = TextAlign.Center,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            style = MaterialTheme.typography.bodySmall,
                            maxLines = 1,
                        )
                    }
                }
                item(key = "address") {
                    Text(
                        text = if (watchedAddress.isBlank()) {
                            stringResource(R.string.public_key_prompt)
                        } else {
                            shortAddress(watchedAddress)
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .transformedHeight(this, spec)
                            .padding(horizontal = 8.dp),
                        textAlign = TextAlign.Center,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.bodySmall,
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
                            maxLines = 3,
                            overflow = TextOverflow.Ellipsis,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                }
                if (rows.isEmpty()) {
                    item(key = "empty") {
                        Text(
                            text = stringResource(R.string.no_transactions),
                            modifier = Modifier
                                .fillMaxWidth()
                                .transformedHeight(this, spec),
                            textAlign = TextAlign.Center,
                            maxLines = 2,
                        )
                    }
                }
                items(count = rows.size, key = { index -> rows[index].hash }) { index ->
                    HistoryRow(
                        activity = rows[index],
                        spec = spec,
                        haptics = snapshot.haptics,
                        onView = { viewHash = rows[index].hash },
                        onHide = {
                            if (readOnly) {
                                viewModel.hideViewerTransaction(rows[index].hash)
                            } else {
                                viewModel.hideTransaction(rows[index].hash)
                            }
                        },
                    )
                }
            }
        }
        if (showViewed) {
            ViewedWallets(
                addresses = snapshot.viewedWallets,
                onSelect = { address ->
                    showViewed = false
                    viewModel.openViewer(address)
                },
                onDismiss = { showViewed = false },
            )
        }
        viewHash?.let { hash ->
            ExplorerChoice(
                onXrpscan = {
                    viewHash = null
                    browserMissing = !openExplorer(context, explorerUrl(snapshot.network, "xrpscan", hash))
                },
                onExplore = {
                    viewHash = null
                    browserMissing = !openExplorer(context, explorerUrl(snapshot.network, "explorexrpl", hash))
                },
                onDismiss = { viewHash = null },
            )
        }
        AlertDialog(
            visible = confirmRemove,
            onDismissRequest = { confirmRemove = false },
            title = {
                Text(
                    text = stringResource(R.string.change_address),
                    textAlign = TextAlign.Center,
                )
            },
            confirmButton = {
                Text(
                    text = "✓",
                    color = YesBlue,
                    textAlign = TextAlign.Center,
                    style = MaterialTheme.typography.titleLarge,
                    modifier = Modifier
                        .clickable {
                            confirmRemove = false
                            viewModel.clearViewer()
                            onLeave()
                        }
                        .padding(12.dp),
                )
            },
            dismissButton = {
                Text(
                    text = "✕",
                    color = RemoveRed,
                    textAlign = TextAlign.Center,
                    style = MaterialTheme.typography.titleLarge,
                    modifier = Modifier
                        .clickable { confirmRemove = false }
                        .padding(12.dp),
                )
            },
        )
        if (readOnly && showFill) {
            FillChooser(
                title = keyPrompt,
                onKeyboard = {
                    showFill = false
                    askKey(keyPrompt)
                },
                onNfc = {
                    showFill = false
                    listenNfc = true
                },
                onDismiss = { showFill = false },
                onAddressBook = {
                    showFill = false
                    onAddressBook()
                },
            )
        }
        if (readOnly && listenNfc) {
            NfcListen(
                onPayload = { text ->
                    listenNfc = false
                    val found = nfcPublic(text)
                    if (found == null) nfcNote = context.getString(R.string.nfc_no_public) else viewModel.openViewer(found)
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
            visible = browserMissing,
            onDismissRequest = { browserMissing = false },
            title = { Text(stringResource(R.string.view), textAlign = TextAlign.Center) },
            text = { Text(stringResource(R.string.no_browser), textAlign = TextAlign.Center) },
            confirmButton = {
                AlertDialogDefaults.ConfirmButton(onClick = { browserMissing = false })
            },
        )
    }
}

@Composable
private fun TransformingLazyColumnItemScope.HistoryRow(
    activity: AccountActivity,
    spec: TransformationSpec,
    haptics: Boolean,
    onView: () -> Unit,
    onHide: () -> Unit,
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val reveal = with(density) { 84.dp.toPx() }
    val offset = remember(activity.hash) { Animatable(0f) }
    val scope = rememberCoroutineScope()
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .transformedHeight(this, spec),
    ) {
        Box(
            modifier = Modifier
                .matchParentSize()
                .background(Color(0xFF1B2836)),
        ) {
            Text(
                text = stringResource(R.string.view),
                color = Color.White,
                modifier = Modifier
                    .align(Alignment.CenterStart)
                    .padding(start = 14.dp)
                    .clickable {
                        scope.launch { offset.animateTo(0f) }
                        if (haptics) performClick(context)
                        onView()
                    },
                maxLines = 1,
            )
            Text(
                text = stringResource(R.string.hide_key),
                color = IconBlue,
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .padding(end = 14.dp)
                    .clickable {
                        scope.launch { offset.animateTo(0f) }
                        if (haptics) performClick(context)
                        onHide()
                    },
                maxLines = 1,
            )
        }
        TitleCard(
            onClick = { scope.launch { offset.animateTo(0f) } },
            title = {
                Text(
                    text = activity.type,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            },
            modifier = Modifier
                .fillMaxWidth()
                .offset { IntOffset(offset.value.roundToInt(), 0) }
                .draggable(
                    orientation = Orientation.Horizontal,
                    state = rememberDraggableState { delta ->
                        scope.launch {
                            offset.snapTo((offset.value + delta).coerceIn(-reveal, reveal))
                        }
                    },
                    onDragStopped = {
                        val target = when {
                            offset.value > reveal * 0.45f -> reveal
                            offset.value < -reveal * 0.45f -> -reveal
                            else -> 0f
                        }
                        offset.animateTo(target)
                    },
                ),
            transformation = SurfaceTransformation(spec),
        ) {
            Text(
                text = activity.summary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (activity.result.isNotBlank()) {
                Text(
                    text = activity.result,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun ViewedWallets(
    addresses: List<String>,
    onSelect: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(4.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                text = stringResource(R.string.viewed_wallets),
                color = UnhideGrey,
                textAlign = TextAlign.Center,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (addresses.isEmpty()) {
                Text(
                    text = stringResource(R.string.no_viewed),
                    textAlign = TextAlign.Center,
                    maxLines = 2,
                )
            }
            addresses.take(5).forEach { address ->
                Button(
                    onClick = { onSelect(address) },
                    modifier = Modifier.fillMaxWidth(),
                    label = {
                        Text(
                            text = shortAddress(address),
                            modifier = Modifier.fillMaxWidth(),
                            textAlign = TextAlign.Center,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    },
                )
            }
            Button(
                onClick = onDismiss,
                modifier = Modifier.fillMaxWidth(),
                label = {
                    Text(
                        text = stringResource(R.string.ok),
                        modifier = Modifier.fillMaxWidth(),
                        textAlign = TextAlign.Center,
                        maxLines = 1,
                    )
                },
            )
        }
    }
}

@Composable
private fun ExplorerChoice(
    onXrpscan: () -> Unit,
    onExplore: () -> Unit,
    onDismiss: () -> Unit,
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(6.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                text = stringResource(R.string.view),
                color = Color.White,
                textAlign = TextAlign.Center,
                maxLines = 1,
            )
            Button(
                onClick = onXrpscan,
                modifier = Modifier.fillMaxWidth(),
                label = {
                    Text(
                        text = stringResource(R.string.xrpscan),
                        modifier = Modifier.fillMaxWidth(),
                        textAlign = TextAlign.Center,
                        maxLines = 1,
                    )
                },
            )
            Button(
                onClick = onExplore,
                modifier = Modifier.fillMaxWidth(),
                label = {
                    Text(
                        text = stringResource(R.string.explorexrpl),
                        modifier = Modifier.fillMaxWidth(),
                        textAlign = TextAlign.Center,
                        maxLines = 1,
                    )
                },
            )
            Button(
                onClick = onDismiss,
                modifier = Modifier.fillMaxWidth(),
                label = {
                    Text(
                        text = stringResource(R.string.ok),
                        modifier = Modifier.fillMaxWidth(),
                        textAlign = TextAlign.Center,
                        maxLines = 1,
                    )
                },
            )
        }
    }
}

@Composable
private fun TransformingLazyColumnItemScope.SpendReserve(
    spec: TransformationSpec,
    spendable: String,
    reserved: String,
    reservedDetail: String,
) {
    val density = LocalDensity.current
    var widthPx by remember { mutableFloatStateOf(0f) }
    val offset = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    var holding by remember { mutableStateOf(false) }
    val reveal = widthPx / 2f
    val shown = if (reveal <= 0f) 0f else (-offset.value).coerceIn(0f, reveal)
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .transformedHeight(this, spec)
            .onSizeChanged { widthPx = it.width.toFloat() }
            .clipToBounds(),
    ) {
        Row(modifier = Modifier.fillMaxWidth()) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 48.dp)
                    .background(MaterialTheme.colorScheme.surfaceContainer, RoundedCornerShape(50))
                    .padding(horizontal = 8.dp, vertical = 6.dp)
                    .draggable(
                        orientation = Orientation.Horizontal,
                        state = rememberDraggableState { delta ->
                            scope.launch {
                                val limit = if (widthPx <= 0f) 0f else widthPx / 2f
                                offset.snapTo((offset.value + delta).coerceIn(-limit, 0f))
                            }
                        },
                        onDragStopped = {
                            val limit = if (widthPx <= 0f) 0f else widthPx / 2f
                            val target = if (offset.value < -limit * 0.45f) -limit else 0f
                            offset.animateTo(target)
                        },
                    ),
                contentAlignment = Alignment.Center,
            ) {
                DoubledAmount(spendable)
            }
            if (shown > 1f) {
                Box(
                    modifier = Modifier
                        .padding(start = 4.dp)
                        .width(with(density) { shown.toDp() })
                        .heightIn(min = 48.dp)
                        .background(MaterialTheme.colorScheme.surfaceContainer, RoundedCornerShape(50))
                        .pointerInput(reservedDetail) {
                            detectTapGestures(
                                onPress = {
                                    val show = scope.launch {
                                        delay(400)
                                        holding = true
                                    }
                                    try {
                                        tryAwaitRelease()
                                    } finally {
                                        show.cancel()
                                        holding = false
                                    }
                                },
                            )
                        }
                        .padding(horizontal = 6.dp, vertical = 4.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    if (holding) {
                        Text(
                            text = reservedDetail,
                            modifier = Modifier.fillMaxWidth(),
                            textAlign = TextAlign.Center,
                            color = Color.White,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    } else {
                        DoubledAmount(reserved)
                    }
                }
            }
        }
    }
}

@Composable
private fun DoubledAmount(text: String) {
    val base = LocalTextStyle.current
    val size = if (base.fontSize == TextUnit.Unspecified) 22.sp else base.fontSize * 2
    Text(
        text = text,
        modifier = Modifier.fillMaxWidth(),
        textAlign = TextAlign.Center,
        color = Color.White,
        style = base.copy(fontSize = size, lineHeight = size),
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
    )
}

private fun explorerUrl(network: String, source: String, hash: String): String {
    val encoded = URLEncoder.encode(hash, Charsets.UTF_8.name())
    val mainnet = network == NETWORK_MAINNET
    return when (source) {
        "xrpscan" -> if (mainnet) {
            "https://xrpscan.com/tx/$encoded"
        } else {
            "https://testnet.xrpscan.com/tx/$encoded"
        }
        else -> "https://explorexrpl.com/transaction-detail?hash=$encoded"
    }
}

private fun openExplorer(context: android.content.Context, url: String): Boolean {
    return try {
        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        true
    } catch (_: ActivityNotFoundException) {
        false
    }
}
