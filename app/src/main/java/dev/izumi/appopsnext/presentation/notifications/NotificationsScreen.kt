package dev.izumi.appopsnext.presentation.notifications

import dev.izumi.appopsnext.presentation.app_detail.AppOpChangeElsewhereSheet
import dev.izumi.appopsnext.presentation.app_detail.AppOpChangeElsewhereRow
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.foundation.layout.Box
import dev.izumi.appopsnext.presentation.components.PageListBottomPadding
import android.text.format.DateUtils
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.izumi.appopsnext.AppOpsNextApplication
import dev.izumi.appopsnext.R
import dev.izumi.appopsnext.appops.changes.AppOpChangeDrift
import dev.izumi.appopsnext.appops.model.AppOpNames
import dev.izumi.appopsnext.apps.model.InstalledApp
import dev.izumi.appopsnext.batch.model.BatchOperationReport
import dev.izumi.appopsnext.batch.model.BatchOperationTarget
import dev.izumi.appopsnext.newapps.NewAppResult
import dev.izumi.appopsnext.presentation.app_detail.AppOpDisplayCatalog
import dev.izumi.appopsnext.presentation.components.EmptyStateContent
import dev.izumi.appopsnext.presentation.components.AppIcon
import dev.izumi.appopsnext.presentation.experimental.ExperimentalGroup
import dev.izumi.appopsnext.presentation.experimental.ExperimentalGroupRow
import dev.izumi.appopsnext.presentation.experimental.ExperimentalSectionTitle
import dev.izumi.appopsnext.presentation.experimental.GuardEventRow
import dev.izumi.appopsnext.update.UpdateState
import dev.izumi.appopsnext.presentation.settings.UpdateSheet
import kotlinx.coroutines.launch
import java.util.Locale

/**
 * What the app found while the user was elsewhere: settings it changed that
 * were changed again since, and what the guard did about its rules.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NotificationsScreen(
    busy: Boolean,
    /** The available version unless the user ignored it. */
    updateNotice: UpdateState.Available?,
    onIgnoreUpdate: (String) -> Unit,
    onUpdateSeen: (String) -> Unit,
    onBack: () -> Unit,
    onAppSelected: (InstalledApp) -> Unit,
    onRestoreRequested: (title: String, targets: List<BatchOperationTarget>) -> Unit,
    onReportRequested: (BatchOperationReport) -> Unit,
    modifier: Modifier = Modifier,
) {
    val application = LocalContext.current.applicationContext as AppOpsNextApplication
    val drifts by application.appOpChangeDriftMonitor.drifts.collectAsStateWithLifecycle()
    val guardEvents by application.guardRepository.events.collectAsStateWithLifecycle(emptyList())
    val newAppResults by application.newAppPolicyCoordinator.results.collectAsStateWithLifecycle(emptyList())
    val changeLog = application.appOpChangeLog
    val currentUserId = application.userAppsRepository.currentUserId
    val scope = rememberCoroutineScope()
    val restoreTitle = stringResource(R.string.notifications_restore_title)
    val restorable = drifts.filter { it.status.currentMode != null }

    LaunchedEffect(updateNotice?.versionName) {
        updateNotice?.let { onUpdateSeen(it.versionName) }
    }

    Scaffold(
        modifier = modifier,
        topBar = {
            TopAppBar(
                title = {
                    Text(stringResource(R.string.notifications_title), fontWeight = FontWeight.SemiBold)
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            painter = painterResource(R.drawable.ic_ph_arrow_left),
                            contentDescription = stringResource(R.string.action_back),
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface,
                ),
            )
        },
    ) { contentPadding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(contentPadding),
            contentPadding = PageListBottomPadding,
        ) {
            val update = updateNotice
            if (update == null && drifts.isEmpty() && guardEvents.isEmpty() && newAppResults.isEmpty()) {
                item {
                    EmptyStateContent(
                        icon = R.drawable.ic_ph_bell,
                        title = stringResource(R.string.notifications_empty),
                        detail = stringResource(R.string.notifications_empty_detail),
                        modifier = Modifier.fillParentMaxSize(),
                    )
                }
            }
            if (update != null) {
                item {
                    ExperimentalSectionTitle(stringResource(R.string.notifications_update_section))
                    ExperimentalGroup {
                        UpdateRow(update, onIgnore = { onIgnoreUpdate(update.versionName) })
                    }
                }
            }
            if (drifts.isNotEmpty()) {
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(end = 16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            ExperimentalSectionTitle(stringResource(R.string.notifications_changed_section))
                        }
                        if (restorable.size > 1) {
                            // The title has more space above than below, so the button
                            // moves down by the difference to line up with its text.
                            TextButton(
                                onClick = { onRestoreRequested(restoreTitle, restorable.map { it.restoreTarget() }) },
                                enabled = !busy,
                                modifier = Modifier.padding(top = 12.dp),
                            ) {
                                Text(stringResource(R.string.notifications_restore_all))
                            }
                        }
                    }
                    Text(
                        text = stringResource(R.string.notifications_changed_summary),
                        modifier = Modifier.padding(start = 24.dp, end = 24.dp, bottom = 8.dp),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
                items(
                    items = drifts,
                    key = { drift ->
                        val record = drift.status.record
                        "${record.userId}/${record.packageName}/${record.stableOperationName}"
                    },
                ) { drift ->
                    ChangedSettingCard(
                        drift = drift,
                        showUser = drift.status.record.userId != currentUserId,
                        busy = busy,
                        onOpen = { onAppSelected(drift.app) },
                        onRestore = { onRestoreRequested(restoreTitle, listOf(drift.restoreTarget())) },
                        onKeep = {
                            scope.launch {
                                changeLog.forget(
                                    drift.app.userId,
                                    drift.app.packageName,
                                    drift.status.record.stableOperationName,
                                )
                            }
                        },
                    )
                }
            }
            if (newAppResults.isNotEmpty()) {
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(end = 16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            ExperimentalSectionTitle(stringResource(R.string.new_app_policy_notification_channel))
                        }
                        // Only the record of what happened goes; the rules and the
                        // settings they applied stay.
                        TextButton(
                            onClick = { scope.launch { application.newAppPolicyCoordinator.clearResults() } },
                            modifier = Modifier.padding(top = 12.dp),
                        ) {
                            Text(stringResource(R.string.notifications_new_app_clear))
                        }
                    }
                    ExperimentalGroup {
                        newAppResults.take(MAX_NEW_APP_RESULTS).forEachIndexed { index, result ->
                            if (index > 0) HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                            NewAppResultRow(
                                result = result,
                                onOpen = { onReportRequested(BatchOperationReport(result.appLabel, result.items)) },
                            )
                        }
                    }
                }
            }
            if (guardEvents.isNotEmpty()) {
                item {
                    ExperimentalSectionTitle(stringResource(R.string.notifications_guard_section))
                    ExperimentalGroup {
                        guardEvents.take(MAX_GUARD_EVENTS).forEachIndexed { index, event ->
                            if (index > 0) HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                            GuardEventRow(event = event, notifier = application.guardNotifier)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ChangedSettingCard(
    drift: AppOpChangeDrift,
    showUser: Boolean,
    busy: Boolean,
    onOpen: () -> Unit,
    onRestore: () -> Unit,
    onKeep: () -> Unit,
) {
    val record = drift.status.record
    val shellName = AppOpNames.shellName(record.stableOperationName)
    val operationLabel = AppOpDisplayCatalog.labelResOf(shellName)?.let { stringResource(it) } ?: shellName
    var showChoices by remember { mutableStateOf(false) }
    Surface(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Column(modifier = Modifier.clickable(onClick = onOpen).padding(16.dp)) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                AppIcon(
                    packageName = drift.app.packageName,
                    appLabel = drift.app.label,
                    size = 40.dp,
                    userId = drift.app.userId,
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = drift.app.label,
                        style = MaterialTheme.typography.titleMedium,
                    )
                    Text(
                        text = if (showUser) {
                            stringResource(
                                R.string.notifications_operation_in_user,
                                operationLabel,
                                record.userId,
                            )
                        } else {
                            operationLabel
                        },
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            }
            // One line on the card, the choices in a sheet, as on the app's own page.
            Box(modifier = Modifier.padding(top = 8.dp)) {
                AppOpChangeElsewhereRow(status = drift.status, onClick = { showChoices = true })
            }
            if (showChoices) {
                AppOpChangeElsewhereSheet(
                    title = operationLabel,
                    status = drift.status,
                    enabled = !busy,
                    onRestore = {
                        showChoices = false
                        onRestore()
                    },
                    onKeep = {
                        showChoices = false
                        onKeep()
                    },
                    onDismiss = { showChoices = false },
                )
            }
        }
    }
}

/** Opens [UpdateSheet], which shows the release notes and installs the update. */
@Composable
private fun UpdateRow(update: UpdateState.Available, onIgnore: () -> Unit) {
    val context = LocalContext.current
    var showSheet by remember { mutableStateOf(false) }
    if (showSheet) {
        UpdateSheet(update = update, onDismiss = { showSheet = false })
    }
    ExperimentalGroupRow(
        modifier = Modifier.clickable { showSheet = true },
        leadingContent = {
            AppIcon(
                packageName = context.packageName,
                appLabel = stringResource(R.string.app_name),
                size = 32.dp,
            )
        },
        headlineContent = { Text(stringResource(R.string.update_available, update.versionName)) },
        supportingContent = {
            Text(
                text = stringResource(R.string.notifications_update_detail),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        },
        trailingContent = {
            TextButton(onClick = onIgnore) {
                Text(stringResource(R.string.notifications_update_ignore))
            }
        },
    )
}

@Composable
private fun NewAppResultRow(result: NewAppResult, onOpen: () -> Unit) {
    ExperimentalGroupRow(
        modifier = Modifier.clickable(onClick = onOpen),
        leadingContent = {
            AppIcon(
                packageName = result.installation.packageName,
                appLabel = result.appLabel,
                size = 32.dp,
            )
        },
        headlineContent = { Text(result.appLabel) },
        supportingContent = {
            val template = LocalContext.current.resources.getString(R.string.new_app_policy_notification_result)
            val locale = LocalConfiguration.current.locales[0]
            val errorColor = MaterialTheme.colorScheme.error
            Text(
                text = highlightFailureClause(
                    template = template,
                    successCount = result.successCount,
                    failureCount = result.failureCount,
                    locale = locale,
                    highlight = SpanStyle(color = errorColor),
                ),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        },
        trailingContent = {
            Text(
                text = DateUtils.getRelativeTimeSpanString(
                    result.installation.firstInstallTimeMillis,
                    System.currentTimeMillis(),
                    DateUtils.MINUTE_IN_MILLIS,
                    DateUtils.FORMAT_ABBREV_RELATIVE,
                ).toString(),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        },
    )
}

/** Writes back the mode this app last set, at the scope it set it. */
private fun AppOpChangeDrift.restoreTarget() = BatchOperationTarget(
    packageName = app.packageName,
    appLabel = app.label,
    uid = app.uid,
    stableOperationName = status.record.stableOperationName,
    preferredScope = status.record.scope,
    requestedMode = status.record.recordedMode,
    userId = app.userId,
)

/**
 * Formats "%1$d succeeded, %2$d failed" and colors only the failure clause: from
 * the second argument to the next comma, in whatever order the language puts them.
 */
internal fun highlightFailureClause(
    template: String,
    successCount: Int,
    failureCount: Int,
    locale: Locale,
    highlight: SpanStyle,
): AnnotatedString {
    fun format(part: String) = String.format(locale, part, successCount, failureCount)
    val full = format(template)
    val argument = template.indexOf(FAILURE_ARGUMENT)
    if (failureCount <= 0 || argument < 0) return AnnotatedString(full)
    val clauseEnd = template.indexOfAny(CLAUSE_SEPARATORS, startIndex = argument)
        .takeIf { it >= 0 } ?: template.length
    val start = format(template.substring(0, argument)).length
    val end = start + format(template.substring(argument, clauseEnd)).length
    return buildAnnotatedString {
        append(full)
        addStyle(highlight, start, end)
    }
}

private const val FAILURE_ARGUMENT = "%2${'$'}d"
private val CLAUSE_SEPARATORS = charArrayOf(',', '，', '、', ';', '；')

private const val MAX_GUARD_EVENTS = 20
private const val MAX_NEW_APP_RESULTS = 10
