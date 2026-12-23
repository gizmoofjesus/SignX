package com.gizmo.signx.ui

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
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
import androidx.wear.compose.material3.lazy.rememberTransformationSpec
import androidx.wear.compose.material3.lazy.transformedHeight
import com.gizmo.signx.R
import com.gizmo.signx.data.AddressBookEntry
import com.gizmo.signx.xrpl.shortAddress

@Composable
fun AddressBookScreen(
    viewModel: WalletViewModel,
    pick: Boolean,
    onPick: (AddressBookEntry) -> Unit,
) {
    val snapshot by viewModel.state.collectAsStateWithLifecycle()
    var adding by remember { mutableStateOf(false) }
    var nickname by remember { mutableStateOf("") }
    var address by remember { mutableStateOf("") }
    var tag by remember { mutableStateOf("") }
    val nicknamePrompt = stringResource(R.string.nickname)
    val addressPrompt = stringResource(R.string.address)
    val tagPrompt = stringResource(R.string.destination_tag)
    val askNickname = rememberMessageEntry { nickname = it.trim() }
    val askAddress = rememberMessageEntry { address = it.trim() }
    val askTag = rememberMessageEntry { tag = it.trim() }
    val listState = rememberTransformingLazyColumnState()
    val spec = rememberTransformationSpec()
    ScreenScaffold(
        scrollState = listState,
        edgeButton = {
            if (adding) {
                EdgeButton(
                    onClick = {
                        viewModel.saveAddress(nickname, address, tag)
                        if (viewModel.isClassicAddress(address) && nickname.isNotBlank()) {
                            adding = false
                            nickname = ""
                            address = ""
                            tag = ""
                        }
                    },
                    buttonSize = EdgeButtonSize.ExtraSmall,
                ) {
                    Text(stringResource(R.string.save), maxLines = 1)
                }
            }
        },
    ) { padding ->
        TransformingLazyColumn(
            state = listState,
            contentPadding = padding,
        ) {
            item(key = "header") {
                ListHeader(
                    modifier = Modifier
                        .fillMaxWidth()
                        .transformedHeight(this, spec),
                    transformation = SurfaceTransformation(spec),
                ) {
                    Text(
                        text = stringResource(R.string.address_book),
                        modifier = Modifier.fillMaxWidth(),
                        textAlign = TextAlign.Center,
                        maxLines = 1,
                    )
                }
            }
            if (!pick && !adding) {
                item(key = "add") {
                    Button(
                        onClick = { adding = true },
                        label = {
                            Text(
                                text = stringResource(R.string.add_address),
                                modifier = Modifier.fillMaxWidth(),
                                textAlign = TextAlign.Center,
                                maxLines = 1,
                            )
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .transformedHeight(this, spec),
                        transformation = SurfaceTransformation(spec),
                    )
                }
            }
            if (adding) {
                item(key = "nickname") {
                    FieldButton(nicknamePrompt, nickname, spec) {
                        askNickname(nicknamePrompt)
                    }
                }
                item(key = "address") {
                    FieldButton(addressPrompt, address, spec) {
                        askAddress(addressPrompt)
                    }
                }
                item(key = "tag") {
                    FieldButton(tagPrompt, tag, spec) {
                        askTag(tagPrompt)
                    }
                }
            } else if (snapshot.addressBook.isEmpty()) {
                item(key = "empty") {
                    Text(
                        text = stringResource(R.string.no_addresses),
                        modifier = Modifier
                            .fillMaxWidth()
                            .transformedHeight(this, spec),
                        textAlign = TextAlign.Center,
                    )
                }
            } else {
                items(snapshot.addressBook, key = { it.nickname + it.address }) { entry ->
                    Button(
                        onClick = { if (pick) onPick(entry) },
                        label = {
                            Text(
                                text = entry.nickname + "\n" + shortAddress(entry.address),
                                modifier = Modifier.fillMaxWidth(),
                                textAlign = TextAlign.Center,
                                maxLines = 2,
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
            if (snapshot.notice.isNotBlank() && !pick) {
                item(key = "notice") {
                    Text(
                        text = snapshot.notice,
                        modifier = Modifier
                            .fillMaxWidth()
                            .transformedHeight(this, spec)
                            .padding(horizontal = 8.dp),
                        textAlign = TextAlign.Center,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.bodySmall,
                        maxLines = 2,
                    )
                }
            }
        }
    }
}

@Composable
private fun androidx.wear.compose.foundation.lazy.TransformingLazyColumnItemScope.FieldButton(
    label: String,
    value: String,
    spec: androidx.wear.compose.material3.lazy.TransformationSpec,
    onClick: () -> Unit,
) {
    Button(
        onClick = onClick,
        label = {
            Text(
                text = if (value.isBlank()) label else value,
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
