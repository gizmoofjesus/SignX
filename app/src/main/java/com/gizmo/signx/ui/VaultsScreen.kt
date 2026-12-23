package com.gizmo.signx.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.wear.compose.foundation.lazy.TransformingLazyColumn
import androidx.wear.compose.foundation.lazy.items
import androidx.wear.compose.foundation.lazy.rememberTransformingLazyColumnState
import androidx.wear.compose.material3.Button
import androidx.wear.compose.material3.EdgeButton
import androidx.wear.compose.material3.EdgeButtonSize
import androidx.wear.compose.material3.ListHeader
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.ScreenScaffold
import androidx.wear.compose.material3.SurfaceTransformation
import androidx.wear.compose.material3.Text
import androidx.wear.compose.material3.TitleCard
import androidx.wear.compose.material3.lazy.rememberTransformationSpec
import androidx.wear.compose.material3.lazy.transformedHeight
import com.gizmo.signx.R
import com.gizmo.signx.data.PROPOSAL_OPEN
import com.gizmo.signx.xrpl.formatDrops
import com.gizmo.signx.xrpl.shortAddress

@Composable
fun HomeScreen(
    viewModel: WalletViewModel,
    onVaults: () -> Unit,
    onViewer: () -> Unit,
    onAddressBook: () -> Unit,
) {
    val snapshot by viewModel.state.collectAsStateWithLifecycle()
    var showQr by remember { mutableStateOf(false) }
    val listState = rememberTransformingLazyColumnState()
    val spec = rememberTransformationSpec()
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
                            text = stringResource(R.string.app_name),
                            modifier = Modifier.fillMaxWidth(),
                            textAlign = TextAlign.Center,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                item(key = "vaults") {
                    HomeButton(stringResource(R.string.inbox_title), spec, onVaults)
                }
                item(key = "watch") {
                    HomeButton(
                        stringResource(R.string.this_watch) + " · " + shortAddress(snapshot.signerAddress),
                        spec,
                    ) { showQr = true }
                }
                item(key = "viewer") {
                    HomeButton(stringResource(R.string.viewer), spec, onViewer)
                }
                item(key = "address-book") {
                    HomeButton(stringResource(R.string.address_book), spec, onAddressBook)
                }
            }
        }
        if (showQr) {
            AddressQr(address = snapshot.signerAddress, onDismiss = { showQr = false })
        }
    }
}

@Composable
fun VaultsScreen(
    viewModel: WalletViewModel,
    onOpen: (String) -> Unit,
    onSettings: () -> Unit,
) {
    val snapshot by viewModel.state.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { viewModel.refreshAll() }
    val listState = rememberTransformingLazyColumnState()
    val spec = rememberTransformationSpec()
    val context = LocalContext.current
    ScreenScaffold(
        scrollState = listState,
        edgeButton = {
            EdgeButton(
                onClick = {
                    if (snapshot.haptics) performClick(context)
                    viewModel.sync()
                },
                buttonSize = EdgeButtonSize.ExtraSmall,
            ) {
                Text(
                    text = stringResource(R.string.sync),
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
                        text = stringResource(R.string.inbox_title),
                        modifier = Modifier.fillMaxWidth(),
                        textAlign = TextAlign.Center,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            item(key = "settings") {
                HomeButton(stringResource(R.string.settings), spec, onSettings)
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
            if (snapshot.vaults.isEmpty()) {
                item(key = "empty") {
                    Text(
                        text = stringResource(R.string.no_vaults),
                        modifier = Modifier
                            .fillMaxWidth()
                            .transformedHeight(this, spec),
                        textAlign = TextAlign.Center,
                        maxLines = 1,
                    )
                }
            }
            items(count = snapshot.vaults.size, key = { index -> snapshot.vaults[index].id }) { index ->
                val vault = snapshot.vaults[index]
                val open = vault.proposals.count { it.status == PROPOSAL_OPEN }
                val preview = formatDrops(vault.balanceDrops) + " · " + vault.quorum + " of " +
                    vault.signers.sumOf { it.weight }.coerceAtLeast(vault.quorum) +
                    if (open > 0) " · $open open" else ""
                val needsMe = vault.proposals.any { proposal ->
                    proposal.status == PROPOSAL_OPEN &&
                        vault.signers.any { it.address == snapshot.signerAddress } &&
                        proposal.signatures.none { it.account == snapshot.signerAddress }
                }
                TitleCard(
                    onClick = { onOpen(vault.id) },
                    title = {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Avatar(
                                initial = "V",
                                color = Color(0xFF2F6BFF),
                            )
                            Spacer(modifier = Modifier.size(6.dp))
                            Text(
                                text = shortAddress(vault.address),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                color = if (needsMe) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.onSurface
                                },
                            )
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .transformedHeight(this, spec),
                    transformation = SurfaceTransformation(spec),
                ) {
                    Text(
                        text = preview,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

@Composable
private fun androidx.wear.compose.foundation.lazy.TransformingLazyColumnItemScope.HomeButton(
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

@Composable
private fun Avatar(initial: String, color: Color) {
    Box(
        modifier = Modifier
            .size(20.dp)
            .clip(CircleShape)
            .background(color),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = initial,
            style = MaterialTheme.typography.labelSmall,
            color = Color.White,
            maxLines = 1,
        )
    }
}
