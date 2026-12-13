package com.gizmo.signalwear.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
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
import com.gizmo.signalwear.R
import com.gizmo.signalwear.data.latestMessage
import com.gizmo.signalwear.mesh.MeshController

@Composable
fun InboxScreen(
    viewModel: MessengerViewModel,
    onOpen: (String) -> Unit,
    onNewChat: () -> Unit,
    onSettings: () -> Unit,
) {
    val snapshot by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    LaunchedEffect(Unit) {
        if (MeshController.bluetoothGranted(context)) viewModel.ensureMesh()
    }
    val now = System.currentTimeMillis()
    val listState = rememberTransformingLazyColumnState()
    val spec = rememberTransformationSpec()
    val chats = snapshot.conversations.sortedByDescending { conversation ->
        latestMessage(snapshot, conversation.id)?.sentAtMs ?: 0L
    }
    ScreenScaffold(
        scrollState = listState,
        edgeButton = {
            EdgeButton(onClick = onNewChat, buttonSize = EdgeButtonSize.ExtraSmall) {
                Text(
                    text = stringResource(R.string.new_chat),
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
                Button(
                    onClick = onSettings,
                    label = {
                        Text(
                            text = stringResource(R.string.settings),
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
            if (chats.isEmpty()) {
                item(key = "empty") {
                    Text(
                        text = stringResource(R.string.no_chats),
                        modifier = Modifier
                            .fillMaxWidth()
                            .transformedHeight(this, spec),
                        textAlign = TextAlign.Center,
                        maxLines = 1,
                    )
                }
            }
            items(count = chats.size, key = { index -> chats[index].id }) { index ->
                val conversation = chats[index]
                val contact = snapshot.contacts.firstOrNull { it.id == conversation.contactId }
                val name = contact?.name ?: conversation.contactId
                val preview = latestMessage(snapshot, conversation.id)?.let { message ->
                    val time = chatTimeLabel(message.sentAtMs, now)
                    "$time · ${message.body}"
                } ?: stringResource(R.string.no_messages)
                TitleCard(
                    onClick = { onOpen(conversation.id) },
                    title = {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Avatar(
                                initial = name.firstOrNull()?.uppercaseChar()?.toString().orEmpty(),
                                color = Color(contact?.colorArgb ?: 0xFF2F6BFF.toInt()),
                            )
                            Spacer(modifier = Modifier.size(6.dp))
                            Text(
                                text = name,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                color = if (conversation.unread > 0) {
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
