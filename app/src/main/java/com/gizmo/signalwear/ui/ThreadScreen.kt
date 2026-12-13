package com.gizmo.signalwear.ui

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
import androidx.wear.compose.material3.lazy.rememberTransformationSpec
import androidx.wear.compose.material3.lazy.transformedHeight
import com.gizmo.signalwear.R
import com.gizmo.signalwear.data.messagesFor

@Composable
fun ThreadScreen(
    viewModel: MessengerViewModel,
    conversationId: String,
    onBack: () -> Unit,
) {
    val snapshot by viewModel.state.collectAsStateWithLifecycle()
    val conversation = snapshot.conversations.find { it.id == conversationId }
    if (conversation == null) {
        LaunchedEffect(conversationId) { onBack() }
        Box(Modifier.fillMaxSize())
        return
    }
    LaunchedEffect(conversationId) {
        viewModel.markRead(conversationId)
    }
    val contact = snapshot.contacts.firstOrNull { it.id == conversation.contactId }
    val messages = messagesFor(snapshot, conversationId)
    val now = System.currentTimeMillis()
    val context = LocalContext.current
    val listState = rememberTransformingLazyColumnState(
        initialAnchorItemIndex = messages.size.coerceAtLeast(0),
    )
    val spec = rememberTransformationSpec()
    var confirmDelete by remember { mutableStateOf(false) }
    val prompt = stringResource(R.string.message_prompt)
    val ask = rememberMessageEntry { raw ->
        sendMessage(viewModel, context, conversationId, raw, snapshot.haptics)
    }
    LaunchedEffect(messages.size) {
        if (messages.isNotEmpty()) {
            listState.animateScrollToItem(messages.size)
        }
    }
    Box(Modifier.fillMaxSize()) {
        ScreenScaffold(
            scrollState = listState,
            edgeButton = {
                EdgeButton(onClick = { ask(prompt) }, buttonSize = EdgeButtonSize.ExtraSmall) {
                    Text(
                        text = stringResource(R.string.reply),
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
                            text = contact?.name ?: stringResource(R.string.app_name),
                            modifier = Modifier.fillMaxWidth(),
                            textAlign = TextAlign.Center,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                items(count = messages.size, key = { index -> messages[index].id }) { index ->
                    val message = messages[index]
                    val time = chatTimeLabel(message.sentAtMs, now)
                    val meta = if (message.sentByMe && snapshot.showStatus) {
                        stringResource(R.string.sent) + " · " + time
                    } else {
                        time
                    }
                    val bubbleColor = if (message.sentByMe) {
                        MaterialTheme.colorScheme.primaryContainer
                    } else {
                        MaterialTheme.colorScheme.surfaceContainerHigh
                    }
                    val textColor = if (message.sentByMe) {
                        MaterialTheme.colorScheme.onPrimaryContainer
                    } else {
                        MaterialTheme.colorScheme.onSurface
                    }
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .graphicsLayer {
                                with(spec) { applyContainerTransformation(scrollProgress) }
                            }
                            .transformedHeight(this, spec)
                            .padding(vertical = 2.dp),
                        contentAlignment = if (message.sentByMe) Alignment.CenterEnd else Alignment.CenterStart,
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth(0.9f)
                                .background(bubbleColor, RoundedCornerShape(16.dp))
                                .padding(horizontal = 10.dp, vertical = 6.dp),
                        ) {
                            Text(
                                text = message.body,
                                color = textColor,
                                maxLines = 6,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = meta,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                style = MaterialTheme.typography.bodySmall,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
                item(key = "quick-ok") {
                    QuickButton(stringResource(R.string.quick_ok), spec) {
                        sendMessage(viewModel, context, conversationId, it, snapshot.haptics)
                    }
                }
                item(key = "quick-thanks") {
                    QuickButton(stringResource(R.string.quick_thanks), spec) {
                        sendMessage(viewModel, context, conversationId, it, snapshot.haptics)
                    }
                }
                item(key = "quick-way") {
                    QuickButton(stringResource(R.string.quick_on_my_way), spec) {
                        sendMessage(viewModel, context, conversationId, it, snapshot.haptics)
                    }
                }
                item(key = "quick-later") {
                    QuickButton(stringResource(R.string.quick_later), spec) {
                        sendMessage(viewModel, context, conversationId, it, snapshot.haptics)
                    }
                }
                if (conversationId != com.gizmo.signalwear.data.NEARBY_CONVERSATION_ID) item(key = "delete") {
                    Button(
                        onClick = { confirmDelete = true },
                        label = {
                            Text(
                                text = stringResource(R.string.delete_chat),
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
                        viewModel.deleteConversation(conversationId)
                    },
                )
            },
            dismissButton = {
                AlertDialogDefaults.DismissButton(onClick = { confirmDelete = false })
            },
        )
    }
}

@Composable
private fun androidx.wear.compose.foundation.lazy.TransformingLazyColumnItemScope.QuickButton(
    label: String,
    spec: androidx.wear.compose.material3.lazy.TransformationSpec,
    onSend: (String) -> Unit,
) {
    Button(
        onClick = { onSend(label) },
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

private fun sendMessage(
    viewModel: MessengerViewModel,
    context: Context,
    conversationId: String,
    raw: String,
    haptics: Boolean,
) {
    if (viewModel.send(conversationId, raw) && haptics) {
        performClick(context)
    }
}
