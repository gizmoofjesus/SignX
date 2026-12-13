package com.gizmo.signalwear.ui

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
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
import com.gizmo.signalwear.R
import com.gizmo.signalwear.mesh.MeshController

@Composable
fun SettingsScreen(viewModel: MessengerViewModel) {
    val snapshot by viewModel.state.collectAsStateWithLifecycle()
    val peers by viewModel.nearbyPeers.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
    ) { granted ->
        if (granted[Manifest.permission.BLUETOOTH_CONNECT] == true &&
            granted[Manifest.permission.BLUETOOTH_SCAN] == true &&
            granted[Manifest.permission.BLUETOOTH_ADVERTISE] == true
        ) {
            viewModel.ensureMesh()
        }
    }
    val listState = rememberTransformingLazyColumnState()
    val spec = rememberTransformationSpec()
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
            item(key = "bluetooth") {
                val running = MeshController.bluetoothGranted(context)
                val detail = if (peers > 0) "$peers nearby" else if (running) "On" else "Off"
                SettingButton(
                    label = stringResource(R.string.bluetooth_mesh) + " · " + detail,
                    spec = spec,
                    onClick = {
                        if (MeshController.bluetoothGranted(context)) {
                            viewModel.ensureMesh()
                        } else {
                            permissionLauncher.launch(
                                arrayOf(
                                    Manifest.permission.BLUETOOTH_SCAN,
                                    Manifest.permission.BLUETOOTH_CONNECT,
                                    Manifest.permission.BLUETOOTH_ADVERTISE,
                                    Manifest.permission.POST_NOTIFICATIONS,
                                ),
                            )
                        }
                    },
                )
            }
            item(key = "disappear") {
                SettingButton(
                    label = stringResource(R.string.disappearing) + " · " + disappearLabel(snapshot.disappearAfterMs),
                    spec = spec,
                    onClick = viewModel::cycleDisappear,
                )
            }
            item(key = "status") {
                SettingButton(
                    label = stringResource(R.string.message_status) + " · " + onOff(snapshot.showStatus),
                    spec = spec,
                    onClick = { viewModel.setShowStatus(!snapshot.showStatus) },
                )
            }
            item(key = "haptics") {
                SettingButton(
                    label = stringResource(R.string.vibration) + " · " + onOff(snapshot.haptics),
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
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun onOff(enabled: Boolean): String {
    return stringResource(if (enabled) R.string.toggle_on else R.string.toggle_off)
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
