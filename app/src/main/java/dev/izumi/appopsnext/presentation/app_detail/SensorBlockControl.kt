package dev.izumi.appopsnext.presentation.app_detail

import android.os.Process
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.izumi.appopsnext.AppOpsNextApplication
import dev.izumi.appopsnext.R
import dev.izumi.appopsnext.apps.model.InstalledApp
import dev.izumi.appopsnext.presentation.components.AppBottomSheet
import dev.izumi.appopsnext.sensors.SensorBlockState
import dev.izumi.appopsnext.sensors.SensorTarget
import kotlinx.coroutines.launch

@Composable
internal fun SensorBlockControl(app: InstalledApp) {
    val application = LocalContext.current.applicationContext as AppOpsNextApplication
    // An app opened from saved history comes without its install time.
    val installed by produceState(app, app) {
        if (app.firstInstallTimeMillis == null && app.userId == null) {
            application.installedAppsRepository.loadInstalledApp(app.packageName)
                ?.takeIf { it.uid == app.uid }
                ?.let { value = it }
        }
    }
    val target = SensorTarget.from(installed, Process.myUid()) ?: return
    val blocks = application.sensorBlocks
    val scope = rememberCoroutineScope()
    val settings by application.userSettingsRepository.settings.collectAsStateWithLifecycle(null)
    val states by blocks.state.collectAsStateWithLifecycle()
    val state = states[target]
    val blocked = state?.requested == true
    val enabled = state != SensorBlockState.BLOCKING && state != SensorBlockState.UPDATING_SAVED
    var confirming by rememberSaveable(target) { mutableStateOf(false) }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .toggleable(value = blocked, enabled = enabled, role = Role.Switch) { block ->
                // Until the settings are read, the sheet is shown rather than skipped.
                if (block && settings?.suppressSensorBlockNotice != true) {
                    confirming = true
                } else {
                    blocks.setBlocked(target, block)
                }
            }
            .padding(start = 16.dp, end = 16.dp, bottom = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(Modifier.weight(1f)) {
            Text(stringResource(R.string.sensor_block), style = MaterialTheme.typography.bodyMedium)
            if (state?.failed == true) {
                Text(
                    stringResource(R.string.sensor_block_failed),
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        }
        Switch(checked = blocked, onCheckedChange = null, enabled = enabled)
    }
    if (confirming && enabled && !blocked) {
        SensorBlockSheet(
            appLabel = app.label,
            onDismiss = { confirming = false },
            onConfirm = { dontShowAgain ->
                confirming = false
                if (dontShowAgain) {
                    scope.launch { application.userSettingsRepository.setSensorBlockNoticeSuppressed(true) }
                }
                blocks.setBlocked(target, true)
            },
        )
    }
}

/** The checkbox only counts when the block is confirmed, so canceling changes nothing. */
@Composable
private fun SensorBlockSheet(
    appLabel: String,
    onDismiss: () -> Unit,
    onConfirm: (dontShowAgain: Boolean) -> Unit,
) {
    var dontShowAgain by rememberSaveable { mutableStateOf(false) }
    AppBottomSheet(
        onDismissRequest = onDismiss,
        title = { Text(text = stringResource(R.string.sensor_block_title)) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(text = stringResource(R.string.sensor_block_explanation, appLabel))
                Text(
                    text = stringResource(R.string.sensor_block_replay),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .toggleable(value = dontShowAgain, role = Role.Checkbox) { dontShowAgain = it }
                        .padding(vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Checkbox(checked = dontShowAgain, onCheckedChange = null)
                    Text(text = stringResource(R.string.sensor_block_dont_show))
                }
            }
        },
        confirmButton = {
            Button(onClick = { onConfirm(dontShowAgain) }) {
                Text(text = stringResource(R.string.sensor_block_confirm))
            }
        },
        dismissButton = {
            OutlinedButton(onClick = onDismiss) {
                Text(text = stringResource(R.string.action_cancel))
            }
        },
    )
}
