package dev.izumi.appopsnext.presentation.app_detail

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import dev.izumi.appopsnext.R
import dev.izumi.appopsnext.appops.changes.AppOpChangeStatus
import dev.izumi.appopsnext.presentation.components.AppBottomSheet

/**
 * The one line a permission card shows when its setting was changed outside
 * AppOpsNext. The choices live in [AppOpChangeElsewhereSheet], so they never
 * compete with the card for width in any language.
 */
@Composable
internal fun AppOpChangeElsewhereRow(
    status: AppOpChangeStatus.ChangedElsewhere,
    onClick: (() -> Unit)?,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            painter = painterResource(R.drawable.ic_ph_warning_circle),
            contentDescription = null,
            modifier = Modifier.size(18.dp),
            tint = MaterialTheme.colorScheme.error,
        )
        Text(
            text = stringResource(
                if (status.currentMode == null) R.string.app_op_change_differs_unknown
                else R.string.app_op_change_differs,
            ),
            modifier = Modifier.weight(1f),
            color = MaterialTheme.colorScheme.error,
            style = MaterialTheme.typography.bodyMedium,
        )
        if (onClick != null) {
            Icon(
                painter = painterResource(R.drawable.ic_ph_caret_right),
                contentDescription = null,
                modifier = Modifier.size(18.dp),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/** Compares the mode AppOpsNext set with the current one, then offers each answer on a line of its own. */
@Composable
internal fun AppOpChangeElsewhereSheet(
    title: String,
    status: AppOpChangeStatus.ChangedElsewhere,
    enabled: Boolean,
    onRestore: () -> Unit,
    onKeep: () -> Unit,
    onDismiss: () -> Unit,
) {
    AppBottomSheet(
        onDismissRequest = onDismiss,
        title = {
            Column {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.errorContainer,
                    contentColor = MaterialTheme.colorScheme.onErrorContainer,
                ) {
                    Box(modifier = Modifier.size(48.dp), contentAlignment = Alignment.Center) {
                        Icon(
                            painter = painterResource(R.drawable.ic_ph_warning_circle),
                            contentDescription = null,
                            modifier = Modifier.size(24.dp),
                        )
                    }
                }
                Spacer(Modifier.height(16.dp))
                Text(text = title)
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                Text(
                    text = stringResource(
                        if (status.currentMode == null) R.string.app_op_change_elsewhere_unknown
                        else R.string.app_op_change_elsewhere,
                        modeLabel(status.record.recordedMode),
                    ),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                ) {
                    Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp)) {
                        ModeComparisonLine(
                            label = stringResource(R.string.app_name),
                            value = modeLabel(status.record.recordedMode),
                            highlighted = false,
                        )
                        HorizontalDivider(modifier = Modifier.padding(vertical = 12.dp))
                        ModeComparisonLine(
                            label = stringResource(R.string.app_op_change_current_label),
                            value = status.currentMode?.let { modeLabel(it) }
                                ?: stringResource(R.string.app_op_change_current_unknown),
                            highlighted = true,
                        )
                    }
                }
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (status.currentMode != null) {
                        Button(onClick = onRestore, enabled = enabled, modifier = Modifier.fillMaxWidth()) {
                            Text(text = stringResource(R.string.app_op_change_restore))
                        }
                    }
                    OutlinedButton(onClick = onKeep, enabled = enabled, modifier = Modifier.fillMaxWidth()) {
                        Text(text = stringResource(R.string.app_op_change_keep))
                    }
                    TextButton(onClick = onDismiss, modifier = Modifier.fillMaxWidth()) {
                        Text(text = stringResource(R.string.action_cancel))
                    }
                }
            }
        },
        confirmButton = {},
        showActions = false,
    )
}

@Composable
private fun ModeComparisonLine(label: String, value: String, highlighted: Boolean) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
            text = label,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.labelMedium,
        )
        Text(
            text = value,
            color = if (highlighted) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
            style = MaterialTheme.typography.titleMedium,
        )
    }
}
