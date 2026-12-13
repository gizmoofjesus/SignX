package com.gizmo.signalwear.ui

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.wear.compose.foundation.lazy.TransformingLazyColumn
import androidx.wear.compose.foundation.lazy.items
import androidx.wear.compose.foundation.lazy.rememberTransformingLazyColumnState
import androidx.wear.compose.material3.EdgeButton
import androidx.wear.compose.material3.EdgeButtonSize
import androidx.wear.compose.material3.ListHeader
import androidx.wear.compose.material3.ScreenScaffold
import androidx.wear.compose.material3.SurfaceTransformation
import androidx.wear.compose.material3.Text
import androidx.wear.compose.material3.TitleCard
import androidx.wear.compose.material3.lazy.rememberTransformationSpec
import androidx.wear.compose.material3.lazy.transformedHeight
import com.gizmo.signalwear.R

@Composable
fun ContactsScreen(
    viewModel: MessengerViewModel,
    onOpen: (String) -> Unit,
) {
    val snapshot by viewModel.state.collectAsStateWithLifecycle()
    val listState = rememberTransformingLazyColumnState()
    val spec = rememberTransformationSpec()
    val askName = rememberMessageEntry { raw ->
        val contactId = viewModel.addContact(raw) ?: return@rememberMessageEntry
        val conversationId = viewModel.openConversation(contactId) ?: return@rememberMessageEntry
        onOpen(conversationId)
    }
    val namePrompt = stringResource(R.string.name_prompt)
    ScreenScaffold(
        scrollState = listState,
        edgeButton = {
            EdgeButton(
                onClick = { askName(namePrompt) },
                buttonSize = EdgeButtonSize.ExtraSmall,
            ) {
                Text(
                    text = stringResource(R.string.add_contact),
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
                        text = stringResource(R.string.contacts_title),
                        modifier = Modifier.fillMaxWidth(),
                        textAlign = TextAlign.Center,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            items(count = snapshot.contacts.size, key = { index -> snapshot.contacts[index].id }) { index ->
                val contact = snapshot.contacts[index]
                TitleCard(
                    onClick = {
                        val conversationId = viewModel.openConversation(contact.id) ?: return@TitleCard
                        onOpen(conversationId)
                    },
                    title = {
                        Text(
                            text = contact.name,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .transformedHeight(this, spec),
                    transformation = SurfaceTransformation(spec),
                ) {}
            }
        }
    }
}
