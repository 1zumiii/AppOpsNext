package dev.izumi.appopsnext.presentation.app_detail

import dev.izumi.appopsnext.presentation.components.AppDropdownMenuItem
import dev.izumi.appopsnext.presentation.components.AppDropdownMenu
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.izumi.appopsnext.AppOpsNextApplication
import dev.izumi.appopsnext.R
import dev.izumi.appopsnext.guard.GuardMode
import dev.izumi.appopsnext.guard.guards
import dev.izumi.appopsnext.temporary.TemporaryAllow
import dev.izumi.appopsnext.temporary.TemporaryAllowResult
import dev.izumi.appopsnext.presentation.components.AppBottomSheet
import dev.izumi.appopsnext.presentation.components.PermissionEntryIcon
import dev.izumi.appopsnext.appops.AppOpRuntimePermissionCatalog
import dev.izumi.appopsnext.appops.changes.AppOpChangeStatus
import dev.izumi.appopsnext.appops.command.AppOpMode
import dev.izumi.appopsnext.appops.model.AppOpModeChangePhase
import dev.izumi.appopsnext.appops.model.AppOpsRestorationStatus
import dev.izumi.appopsnext.appops.model.AppOpScope

@Composable
internal fun AppOpListItem(
    item: AppOpDisplayItem,
    isApplying: Boolean,
    editEnabled: Boolean,
    selectedForBatch: Boolean? = null,
    onBatchSelectionChange: (Boolean) -> Unit = {},
    onModeSelected: (AppOpMode, AppOpMode) -> Unit,
    /** Set where AppOpsNext changed this setting. */
    changeStatus: AppOpChangeStatus? = null,
    onRestoreChange: (AppOpChangeStatus.ChangedElsewhere) -> Unit = {},
    onKeepCurrent: () -> Unit = {},
    temporaryAllow: TemporaryAllow? = null,
    onRevokeTemporaryAllow: () -> Unit = {},
    /** The mode the platform gives the operation while none is stored, null when unknown. */
    platformDefault: AppOpMode? = null,
) {
    val currentMode = AppOpMode.fromShellValue(item.mode)
    val temporaryModeLabel = if (
        currentMode == AppOpMode.ALLOW && temporaryAllow != null &&
        (temporaryAllow.scope == item.scope || temporaryAllow.appliedMode == AppOpMode.DEFAULT)
    ) {
        stringResource(R.string.temporary_allow_option)
    } else null
    val context = LocalContext.current
    val title = item.labelRes?.let { stringResource(it) } ?: item.operationName
    var showChangedElsewhere by remember { mutableStateOf(false) }
    val usageDetails = AppOpUsageDetailsFormatter.format(
        rawDetails = item.details,
        stringResolver = { resourceId, arguments ->
            context.getString(resourceId, *arguments.toTypedArray())
        },
    )
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (selectedForBatch != null) {
                    Checkbox(
                        checked = selectedForBatch,
                        onCheckedChange = onBatchSelectionChange,
                    )
                } else {
                    PermissionEntryIcon(item.operationName)
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = title,
                        fontWeight = FontWeight.Medium,
                        style = MaterialTheme.typography.titleMedium,
                    )
                    if (item.labelRes != null) {
                        Text(
                            text = item.operationName,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                }
                if (isApplying) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(20.dp),
                            strokeWidth = 2.dp,
                        )
                        Text(
                            text = stringResource(R.string.app_detail_mode_item_applying),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            style = MaterialTheme.typography.labelSmall,
                        )
                    }
                } else if (currentMode != null && selectedForBatch == null) {
                    EditableModeMenu(
                        currentMode = currentMode,
                        enabled = editEnabled,
                        onModeSelected = onModeSelected,
                        modes = AppOpMode.choicesFor(item.writableOperation, currentMode),
                        displayLabel = temporaryModeLabel,
                    )
                } else {
                    Text(
                        text = temporaryModeLabel ?: currentMode?.let { modeButtonLabel(it) } ?: item.mode,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }
            val hint = when {
                item.controllingOperation != null -> controlledOperationNote(item.operationName)
                item.isImplicitDefault -> stringResource(R.string.app_detail_implicit_default_hint)
                // Written by an earlier version or another tool. Android takes it for a denial.
                currentMode == AppOpMode.DEFAULT && platformDefault == AppOpMode.ALLOW ->
                    stringResource(R.string.app_detail_stored_default_hint)
                else -> null
            }
            if (hint != null) {
                Text(
                    text = hint,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.labelSmall,
                )
            }
            if (temporaryAllow != null) {
                val restoring = temporaryAllow.phase == TemporaryAllow.Phase.RESTORING
                val canRevoke = !restoring && selectedForBatch == null
                val restoreLabel = modeLabel(temporaryAllow.displayedOriginalMode)
                val condition = when (temporaryAllow.phase) {
                    TemporaryAllow.Phase.WAITING_TO_OPEN -> stringResource(R.string.temporary_allow_status_waiting, restoreLabel)
                    TemporaryAllow.Phase.IN_USE -> stringResource(R.string.temporary_allow_status_leaving, restoreLabel)
                    TemporaryAllow.Phase.RESTORING -> stringResource(R.string.temporary_allow_status_restoring, restoreLabel)
                }
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.primaryContainer,
                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = if (canRevoke) 0.dp else 10.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Row(
                            modifier = Modifier.weight(1f),
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                painter = painterResource(R.drawable.ic_ph_clock_counter_clockwise),
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                            )
                            Text(
                                text = condition,
                                style = MaterialTheme.typography.bodySmall,
                            )
                        }
                        if (canRevoke) {
                            TextButton(
                                onClick = onRevokeTemporaryAllow,
                                enabled = editEnabled && !isApplying,
                                contentPadding = PaddingValues(horizontal = 0.dp),
                            ) {
                                Text(
                                    text = stringResource(R.string.temporary_allow_revoke),
                                    fontWeight = FontWeight.Normal,
                                )
                            }
                        }
                    }
                }
            } else changeStatus?.let { status ->
                if (status is AppOpChangeStatus.ChangedElsewhere) {
                    // One line on the card, the choices in a sheet, so no language crowds the buttons.
                    val inBatch = selectedForBatch != null
                    AppOpChangeElsewhereRow(
                        status = status,
                        onClick = if (inBatch) null else ({ showChangedElsewhere = true }),
                    )
                    if (showChangedElsewhere && !inBatch) {
                        AppOpChangeElsewhereSheet(
                            title = title,
                            status = status,
                            enabled = editEnabled && !isApplying,
                            onRestore = {
                                showChangedElsewhere = false
                                onRestoreChange(status)
                            },
                            onKeep = {
                                showChangedElsewhere = false
                                onKeepCurrent()
                            },
                            onDismiss = { showChangedElsewhere = false },
                        )
                    }
                } else {
                    AppOpChangeStatusText(status)
                }
            }
            usageDetails?.let { details ->
                Text(
                    text = details,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.labelSmall,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
internal fun EditableModeMenu(
    currentMode: AppOpMode,
    enabled: Boolean,
    onModeSelected: (AppOpMode, AppOpMode) -> Unit,
    /** Replaces the spoken mode where the button picks a target, not a current value. */
    contentDescription: String? = null,
    modes: List<AppOpMode> = AppOpMode.standard,
    displayLabel: String? = null,
) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        TextButton(
            onClick = { expanded = true },
            enabled = enabled,
            modifier = if (contentDescription != null) {
                Modifier.semantics { this.contentDescription = contentDescription }
            } else {
                Modifier
            },
            contentPadding = PaddingValues(0.dp),
        ) {
            Text(
                text = stringResource(
                    R.string.app_detail_mode_button,
                    displayLabel ?: modeButtonLabel(currentMode),
                ),
                fontWeight = FontWeight.SemiBold,
            )
        }
        AppDropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
        ) {
            modes.forEach { mode ->
                AppDropdownMenuItem(
                    text = modeLabel(mode),
                    selected = mode == currentMode,
                    onClick = {
                        expanded = false
                        if (mode != currentMode) onModeSelected(currentMode, mode)
                    },
                )
            }
        }
    }
}

@Composable
internal fun ModeChangeDialog(
    state: AppOpModeChangeUiState,
    onConfirm: (guard: Boolean, temporary: Boolean) -> Unit,
    onDismiss: () -> Unit,
    onDenyFallbackNoticeDismiss: (Boolean) -> Unit,
    onPermissionFlagNoticeDismiss: (Boolean) -> Unit,
    onForegroundAlternativeRequested: () -> Unit,
    /** The permission page lists many apps, so its confirmation names the package. */
    showPackageName: Boolean = false,
) {
    val guardRepository = (LocalContext.current.applicationContext as AppOpsNextApplication).guardRepository
    val guardMode by guardRepository.mode.collectAsStateWithLifecycle(GuardMode.OFF)
    val guardRules by guardRepository.rules.collectAsStateWithLifecycle(emptyList())
    // A setting that is already guarded stays guarded at its new mode unless the user unchecks it.
    val alreadyGuarded = (state as? AppOpModeChangeUiState.Confirming)?.request
        ?.let { guardRules.guards(it.packageName, it.operationName) } == true
    var guardChoice by remember(state) { mutableStateOf<Boolean?>(null) }
    var temporary by remember(state) { mutableStateOf(false) }
    val guardRequested = !temporary && (guardChoice ?: alreadyGuarded)
    when (state) {
        is AppOpModeChangeUiState.Confirming -> AppBottomSheet(
            onDismissRequest = onDismiss,
            title = {
                Text(text = stringResource(R.string.app_detail_mode_confirm_title))
            },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(
                        text = stringResource(
                            R.string.app_detail_mode_confirm_operation,
                            state.request.operationName,
                        ),
                    )
                    state.request.controlledOperation?.let { ControlledOperationWarning(it) }
                    state.request.alsoRestricts?.let { CompanionRestrictionWarning(state.request.operationName, it) }
                    if (showPackageName) {
                        Text(
                            text = stringResource(
                                R.string.app_detail_mode_confirm_package,
                                state.request.packageName,
                            ),
                        )
                    }
                    if (
                        state.request.scope == AppOpScope.UID &&
                        state.request.affectedPackages.size > 1
                    ) {
                        Text(
                            text = stringResource(
                                R.string.app_detail_mode_shared_uid_warning,
                                state.request.affectedPackages.joinToString(
                                    separator = "\n",
                                ),
                            ),
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                    Text(
                        text = stringResource(
                            R.string.app_detail_mode_transition,
                            modeLabel(state.request.originalMode),
                            modeLabel(state.request.requestedMode),
                        ),
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        text = stringResource(
                            R.string.app_detail_mode_confirm_warning,
                        ),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (state.request.requestedMode == AppOpMode.DENY) {
                        Text(
                            text = stringResource(
                                R.string.app_detail_mode_deny_fallback_notice,
                            ),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    if (state.request.canAllowTemporarily) {
                        HorizontalDivider()
                        Row(
                            modifier = Modifier.fillMaxWidth().toggleable(
                                value = temporary,
                                role = Role.Checkbox,
                                onValueChange = { temporary = it },
                            ),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Checkbox(checked = temporary, onCheckedChange = null)
                            Column(Modifier.padding(start = 8.dp)) {
                                Text(stringResource(R.string.temporary_allow_option))
                                Text(
                                    text = stringResource(
                                        R.string.temporary_allow_summary,
                                        state.request.appLabel.ifBlank { state.request.packageName },
                                        modeLabel(state.request.originalMode),
                                        stringResource(R.string.app_op_usage_seconds, TemporaryAllow.LEAVE_GRACE_MILLIS / 1_000),
                                    ),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                    if (!temporary && (guardMode != GuardMode.OFF || alreadyGuarded) && state.request.userId == null) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .toggleable(
                                    value = guardRequested,
                                    role = Role.Checkbox,
                                    onValueChange = { guardChoice = it },
                                ),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Checkbox(checked = guardRequested, onCheckedChange = null)
                            Text(
                                text = stringResource(R.string.guard_confirm_option),
                                modifier = Modifier.padding(start = 8.dp),
                            )
                        }
                    }
                }
            },
            confirmButton = {
                Button(onClick = { onConfirm(guardRequested, temporary) }) {
                    Text(text = stringResource(R.string.action_apply))
                }
            },
            dismissButton = {
                OutlinedButton(onClick = onDismiss) {
                    Text(text = stringResource(R.string.action_cancel))
                }
            },
        )

        is AppOpModeChangeUiState.TemporaryAllowUnavailable -> AppBottomSheet(
            onDismissRequest = onDismiss,
            title = { Text(stringResource(R.string.temporary_allow_unavailable)) },
            text = {
                Text(stringResource(when (state.reason) {
                    TemporaryAllowResult.Unavailable.ALREADY_ACTIVE -> R.string.temporary_allow_already_active
                    TemporaryAllowResult.Unavailable.DISCONNECTED -> R.string.temporary_allow_disconnected
                    TemporaryAllowResult.Unavailable.SCOPE_CHANGED -> R.string.temporary_allow_scope_changed
                    TemporaryAllowResult.Unavailable.MONITOR_UNAVAILABLE -> R.string.temporary_allow_monitor_unavailable
                }))
            },
            confirmButton = {
                Button(onClick = onDismiss) { Text(stringResource(R.string.action_dismiss)) }
            },
        )

        is AppOpModeChangeUiState.Failure -> ModeChangeFailureDialog(
            state = state,
            onDismiss = onDismiss,
            onForegroundAlternativeRequested =
                onForegroundAlternativeRequested,
        )

        is AppOpModeChangeUiState.DenyFallbackApplied ->
            DenyFallbackAppliedDialog(
                state = state,
                onDismiss = onDenyFallbackNoticeDismiss,
            )

        is AppOpModeChangeUiState.PermissionFlagApplied ->
            PermissionFlagAppliedDialog(
                state = state,
                onDismiss = onPermissionFlagNoticeDismiss,
            )

        else -> Unit
    }
}

@Composable
private fun DenyFallbackAppliedDialog(
    state: AppOpModeChangeUiState.DenyFallbackApplied,
    onDismiss: (Boolean) -> Unit,
) {
    var dontShowAgain by remember(state.request) {
        mutableStateOf(false)
    }
    val dismiss = { onDismiss(dontShowAgain) }
    AppBottomSheet(
        onDismissRequest = dismiss,
        title = {
            Text(
                text = stringResource(
                    R.string.app_detail_mode_deny_fallback_applied_title,
                ),
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    text = stringResource(
                        R.string.app_detail_mode_deny_fallback_applied,
                    ),
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Checkbox(
                        checked = dontShowAgain,
                        onCheckedChange = { dontShowAgain = it },
                    )
                    Text(
                        text = stringResource(
                            R.string
                                .app_detail_mode_deny_fallback_dont_show,
                        ),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            }
        },
        confirmButton = {
            Button(onClick = dismiss) {
                Text(text = stringResource(R.string.action_dismiss))
            }
        },
    )
}

@Composable
private fun PermissionFlagAppliedDialog(
    state: AppOpModeChangeUiState.PermissionFlagApplied,
    onDismiss: (Boolean) -> Unit,
) {
    var dontShowAgain by remember(state.request) {
        mutableStateOf(false)
    }
    val dismiss = { onDismiss(dontShowAgain) }
    AppBottomSheet(
        onDismissRequest = dismiss,
        title = {
            Text(
                text = stringResource(
                    R.string.app_detail_mode_permission_flag_title,
                ),
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (state.denyFallbackAttempted) {
                    Text(
                        text = stringResource(
                            R.string.app_detail_mode_permission_flag_deny,
                        ),
                    )
                }
                Text(
                    text = stringResource(
                        R.string.app_detail_mode_permission_flag_applied,
                    ),
                )
                Text(
                    text = stringResource(
                        R.string.app_detail_mode_permission_flag_settings,
                    ),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Checkbox(
                        checked = dontShowAgain,
                        onCheckedChange = { dontShowAgain = it },
                    )
                    Text(
                        text = stringResource(
                            R.string
                                .app_detail_mode_permission_flag_dont_show,
                        ),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            }
        },
        confirmButton = {
            Button(onClick = dismiss) {
                Text(text = stringResource(R.string.action_dismiss))
            }
        },
    )
}

@Composable
private fun ModeChangeFailureDialog(
    state: AppOpModeChangeUiState.Failure,
    onDismiss: () -> Unit,
    onForegroundAlternativeRequested: () -> Unit,
) {
    val runtimePermissionBlocksGrant =
        state.request.runtimePermissionDenied &&
            state.request.requestedMode in setOf(
                AppOpMode.ALLOW,
                AppOpMode.FOREGROUND,
            )
    if (runtimePermissionBlocksGrant) {
        RuntimePermissionRequiredDialog(
            packageName = state.request.packageName,
            // The settings page opened from here belongs to the user this app runs in.
            canOpenSettings = state.request.userId == null,
            onDismiss = onDismiss,
        )
        return
    }
    val canTryForeground = !state.temporary &&
        ModeChangeAlternativePolicy.canTryForeground(
            request = state.request,
            result = state.result,
        )
    val temporaryMismatch = state.temporary && state.result.phase == AppOpModeChangePhase.VERIFY_REQUESTED &&
        state.result.observedMode != null
    AppBottomSheet(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = stringResource(
                    if (state.temporary) R.string.temporary_allow_unavailable else R.string.app_detail_mode_change_failure,
                ),
                color = MaterialTheme.colorScheme.error,
                fontWeight = FontWeight.SemiBold,
            )
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (state.denyFallbackAttempted) {
                    Text(
                        text = stringResource(
                            R.string.app_detail_mode_deny_fallback_failed,
                        ),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Text(
                    text = stringResource(
                        R.string.app_detail_mode_change_failure_detail,
                        modeChangePhaseLabel(state.result.phase),
                        restorationStatusLabel(
                            state.result.restorationStatus,
                        ),
                    ),
                )
                if (state.result.phase == AppOpModeChangePhase.COVERED_BY_SHARED_UID) {
                    Text(text = stringResource(R.string.app_op_covered_by_shared_uid_hint))
                } else if (temporaryMismatch) {
                    Text(
                        text = stringResource(
                            R.string.temporary_allow_verify_mismatch,
                            modeLabel(requireNotNull(state.result.observedMode)),
                        ),
                    )
                } else if (state.runtimePermissionManaged) {
                    Text(
                        text = stringResource(
                            R.string.app_detail_mode_runtime_managed_hint,
                        ),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.bodySmall,
                    )
                } else if (
                    state.result.phase ==
                    AppOpModeChangePhase.VERIFY_REQUESTED
                ) {
                    val runtimePermissionOp =
                        AppOpRuntimePermissionCatalog.requiredPermission(
                            state.request.operationName,
                        ) != null
                    Text(
                        text = stringResource(
                            if (runtimePermissionOp) {
                                R.string.app_detail_mode_change_rejected_hint
                            } else {
                                R.string.app_detail_mode_change_rejected_policy_hint
                            },
                        ),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
                if (canTryForeground) {
                    Text(
                        text = stringResource(
                            R.string
                                .app_detail_mode_allow_foreground_hint,
                        ),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
                state.result.observedMode?.takeUnless { temporaryMismatch }?.let { observedMode ->
                    Text(
                        text = stringResource(
                            R.string.app_detail_mode_observed,
                            modeLabel(observedMode),
                        ),
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = if (canTryForeground) {
                    onForegroundAlternativeRequested
                } else {
                    onDismiss
                },
            ) {
                Text(
                    text = stringResource(
                        if (canTryForeground) {
                            R.string
                                .app_detail_mode_try_foreground
                        } else {
                            R.string.action_dismiss
                        },
                    ),
                )
            }
        },
        dismissButton = if (canTryForeground) {
            {
                OutlinedButton(onClick = onDismiss) {
                    Text(text = stringResource(R.string.action_dismiss))
                }
            }
        } else {
            null
        },
    )
}

@Composable
private fun RuntimePermissionRequiredDialog(
    packageName: String,
    canOpenSettings: Boolean,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    AppBottomSheet(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = stringResource(
                    R.string.app_detail_runtime_permission_required_title,
                ),
                fontWeight = FontWeight.SemiBold,
            )
        },
        text = {
            Text(
                text = stringResource(
                    R.string.app_detail_runtime_permission_required_detail,
                ),
            )
        },
        confirmButton = {
            if (canOpenSettings) {
                Button(
                    onClick = {
                        context.startActivity(
                            Intent(
                                Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                Uri.fromParts("package", packageName, null),
                            ),
                        )
                        onDismiss()
                    },
                ) {
                    Text(
                        text = stringResource(
                            R.string.action_open_app_settings,
                        ),
                    )
                }
            } else {
                Button(onClick = onDismiss) {
                    Text(text = stringResource(R.string.action_dismiss))
                }
            }
        },
        dismissButton = if (canOpenSettings) {
            {
                OutlinedButton(onClick = onDismiss) {
                    Text(text = stringResource(R.string.action_cancel))
                }
            }
        } else {
            null
        },
    )
}

/**
 * The mode as a row's button shows it. A long name in some language has a short
 * form here, while the menu that button opens lists every mode by its full name.
 */
@Composable
internal fun modeButtonLabel(mode: AppOpMode): String =
    if (mode == AppOpMode.FOREGROUND) stringResource(R.string.app_op_mode_foreground_short) else modeLabel(mode)

@Composable
internal fun modeLabel(mode: AppOpMode): String =
    stringResource(
        when (mode) {
            AppOpMode.ALLOW -> R.string.app_op_mode_allow
            AppOpMode.IGNORE -> R.string.app_op_mode_ignore
            AppOpMode.DENY -> R.string.app_op_mode_deny
            AppOpMode.DEFAULT -> R.string.app_op_mode_default
            AppOpMode.FOREGROUND -> R.string.app_op_mode_foreground
            AppOpMode.ASK -> R.string.app_op_mode_ask
        },
    )

@Composable
private fun modeChangePhaseLabel(phase: AppOpModeChangePhase): String =
    stringResource(
        when (phase) {
            AppOpModeChangePhase.READ_ORIGINAL ->
                R.string.app_detail_mode_phase_read_original

            AppOpModeChangePhase.CHECK_ORIGINAL ->
                R.string.app_detail_mode_phase_check_original

            AppOpModeChangePhase.COVERED_BY_SHARED_UID ->
                R.string.app_detail_mode_phase_check_uid

            AppOpModeChangePhase.APPLY_REQUESTED ->
                R.string.app_detail_mode_phase_apply

            AppOpModeChangePhase.VERIFY_REQUESTED ->
                R.string.app_detail_mode_phase_verify

            AppOpModeChangePhase.RESTORE_ORIGINAL ->
                R.string.app_detail_mode_phase_restore

            AppOpModeChangePhase.VERIFY_RESTORED ->
                R.string.app_detail_mode_phase_verify_restored
        },
    )

/** Says where the mode of [operationName] comes from and what a change of it writes. */
@Composable
internal fun controlledOperationNote(operationName: String): String = stringResource(
    R.string.app_op_controlled_note,
    appOpDisplayLabel(AppOpRuntimePermissionCatalog.writableOperation(operationName)),
)

/** Names the operation a confirmed change of [operationName] writes, and its reach. */
@Composable
internal fun ControlledOperationWarning(operationName: String) {
    Text(
        text = stringResource(
            R.string.app_op_controlled_confirm,
            appOpDisplayLabel(operationName),
            appOpDisplayLabel(AppOpRuntimePermissionCatalog.writableOperation(operationName)),
        ),
    )
}

/** Says that restricting [operationName] takes [companion] along, and that undoing it does not. */
@Composable
internal fun CompanionRestrictionWarning(operationName: String, companion: String) {
    Text(
        text = stringResource(
            R.string.app_op_companion_confirm,
            appOpDisplayLabel(operationName),
            appOpDisplayLabel(companion),
        ),
    )
}

@Composable
private fun restorationStatusLabel(
    status: AppOpsRestorationStatus,
): String =
    stringResource(
        when (status) {
            AppOpsRestorationStatus.NOT_REQUIRED ->
                R.string.app_detail_mode_restore_not_required

            AppOpsRestorationStatus.SUCCEEDED ->
                R.string.app_detail_mode_restored

            AppOpsRestorationStatus.FAILED ->
                R.string.app_detail_mode_restore_failed
        },
    )
