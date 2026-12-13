package com.gizmo.signx.ui

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.wear.compose.foundation.lazy.TransformingLazyColumn
import androidx.wear.compose.foundation.lazy.items
import androidx.wear.compose.foundation.lazy.rememberTransformingLazyColumnState
import androidx.wear.compose.material3.AlertDialog
import androidx.wear.compose.material3.AlertDialogDefaults
import androidx.wear.compose.material3.EdgeButton
import androidx.wear.compose.material3.EdgeButtonSize
import androidx.wear.compose.material3.ListHeader
import androidx.wear.compose.material3.ScreenScaffold
import androidx.wear.compose.material3.SurfaceTransformation
import androidx.wear.compose.material3.Text
import androidx.wear.compose.material3.TitleCard
import androidx.wear.compose.material3.lazy.rememberTransformationSpec
import androidx.wear.compose.material3.lazy.transformedHeight
import com.gizmo.signx.R
import com.gizmo.signx.xrpl.shortAddress

@Composable
fun SignersScreen(
    viewModel: WalletViewModel,
    vaultId: String,
) {
    val snapshot by viewModel.state.collectAsStateWithLifecycle()
    val vault = snapshot.vaults.find { it.id == vaultId }
    val listState = rememberTransformingLazyColumnState()
    val spec = rememberTransformationSpec()
    var pendingRemoval by remember { mutableStateOf<String?>(null) }
    val askAddress = rememberMessageEntry { raw -> viewModel.addSigner(vaultId, raw) }
    val prompt = stringResource(R.string.signer_prompt)
    ScreenScaffold(
        scrollState = listState,
        edgeButton = {
            EdgeButton(
                onClick = { askAddress(prompt) },
                buttonSize = EdgeButtonSize.ExtraSmall,
            ) {
                Text(
                    text = stringResource(R.string.add_signer),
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
                        text = stringResource(R.string.signers_title),
                        modifier = Modifier.fillMaxWidth(),
                        textAlign = TextAlign.Center,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            if (vault == null || vault.signers.isEmpty()) {
                item(key = "empty") {
                    Text(
                        text = stringResource(R.string.no_signers),
                        modifier = Modifier
                            .fillMaxWidth()
                            .transformedHeight(this, spec),
                        textAlign = TextAlign.Center,
                        maxLines = 1,
                    )
                }
            }
            val signers = vault?.signers.orEmpty()
            items(count = signers.size, key = { index -> signers[index].address }) { index ->
                val signer = signers[index]
                val mine = signer.address == snapshot.signerAddress
                TitleCard(
                    onClick = { pendingRemoval = signer.address },
                    title = {
                        Text(
                            text = shortAddress(signer.address),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .transformedHeight(this, spec),
                    transformation = SurfaceTransformation(spec),
                ) {
                    Text(
                        text = "Weight ${signer.weight}" + if (mine) " · This watch" else "",
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
    AlertDialog(
        visible = pendingRemoval != null,
        onDismissRequest = { pendingRemoval = null },
        title = { Text(stringResource(R.string.remove_signer), textAlign = TextAlign.Center) },
        text = { Text(stringResource(R.string.remove_body), textAlign = TextAlign.Center) },
        confirmButton = {
            AlertDialogDefaults.ConfirmButton(
                onClick = {
                    pendingRemoval?.let { viewModel.removeSigner(vaultId, it) }
                    pendingRemoval = null
                },
            )
        },
        dismissButton = {
            AlertDialogDefaults.DismissButton(onClick = { pendingRemoval = null })
        },
    )
}
