package dev.izumi.appopsnext.presentation.app_detail

import android.os.Process
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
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
import dev.izumi.appopsnext.sensors.SensorBlockState
import dev.izumi.appopsnext.sensors.SensorTarget

@Composable
internal fun SensorBlockControl(app: InstalledApp) {
    val target = SensorTarget.from(app, Process.myUid()) ?: return
    val blocks = (LocalContext.current.applicationContext as AppOpsNextApplication).sensorBlocks
    val states by blocks.state.collectAsStateWithLifecycle()
    val state = states[target]
    val blocked = state?.requested == true
    val enabled = state != SensorBlockState.BLOCKING && state != SensorBlockState.UPDATING_SAVED
    var confirming by rememberSaveable(target) { mutableStateOf(false) }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .toggleable(value = blocked, enabled = enabled, role = Role.Switch) { block ->
                if (block) confirming = true else blocks.setBlocked(target, false)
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
        AlertDialog(
            onDismissRequest = { confirming = false },
            title = { Text(stringResource(R.string.sensor_block)) },
            text = { Text(stringResource(R.string.sensor_block_explanation, app.label)) },
            confirmButton = {
                TextButton(onClick = {
                    confirming = false
                    blocks.setBlocked(target, true)
                }) { Text(stringResource(R.string.action_confirm)) }
            },
            dismissButton = {
                TextButton(onClick = { confirming = false }) { Text(stringResource(R.string.action_cancel)) }
            },
        )
    }
}
