package dev.izumi.appopsnext.presentation

import dev.izumi.appopsnext.privilege.WorkingMode
import dev.izumi.appopsnext.apps.AppSortOrder
import android.net.Uri
import dev.izumi.appopsnext.presentation.experimental.GuardScreen
import dev.izumi.appopsnext.presentation.experimental.GuardViewModel
import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.izumi.appopsnext.AppOpsNextApplication
import dev.izumi.appopsnext.R
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import dev.izumi.appopsnext.apps.model.InstalledApp
import dev.izumi.appopsnext.monitor.MonitorLogEntry
import dev.izumi.appopsnext.monitor.MonitorOutcomes
import dev.izumi.appopsnext.presentation.app_detail.appOpDisplayLabel
import dev.izumi.appopsnext.appops.command.AppOpMode
import dev.izumi.appopsnext.appops.model.AppOpScope
import dev.izumi.appopsnext.batch.model.BatchOperationReport
import dev.izumi.appopsnext.batch.model.BatchOperationTarget
import dev.izumi.appopsnext.presentation.app_detail.ModeChangeDialog
import dev.izumi.appopsnext.presentation.notifications.NotificationsScreen
import dev.izumi.appopsnext.presentation.permissions.PermissionBrowserState
import dev.izumi.appopsnext.presentation.permissions.PermissionDetailScreen
import dev.izumi.appopsnext.presentation.permissions.PermissionInfoDialog
import dev.izumi.appopsnext.presentation.permissions.PermissionListContent
import dev.izumi.appopsnext.presentation.app_detail.AppDetailScreen
import dev.izumi.appopsnext.presentation.app_detail.AppDetailUiState
import dev.izumi.appopsnext.presentation.app_detail.AppOpModeChangeUiState
import dev.izumi.appopsnext.presentation.app_list.AppListScreen
import dev.izumi.appopsnext.presentation.app_list.AppListUiState
import dev.izumi.appopsnext.presentation.batch.BatchOperationDialog
import dev.izumi.appopsnext.presentation.batch.BatchOperationUiState
import dev.izumi.appopsnext.presentation.batch.PermissionBatchSelection
import dev.izumi.appopsnext.presentation.components.AppNavigationBar
import dev.izumi.appopsnext.presentation.components.MainDestination
import dev.izumi.appopsnext.presentation.diagnostics.DiagnosticsUiState
import dev.izumi.appopsnext.presentation.experimental.ExperimentalScreen
import dev.izumi.appopsnext.presentation.experimental.WatchersScreen
import dev.izumi.appopsnext.presentation.experimental.WatchersUiState
import dev.izumi.appopsnext.presentation.experimental.ExperimentalUiState
import dev.izumi.appopsnext.presentation.experimental.MonitorOperationsScreen
import dev.izumi.appopsnext.presentation.experimental.MonitorSettingsScreen
import dev.izumi.appopsnext.presentation.experimental.MonitorTargetsScreen
import dev.izumi.appopsnext.presentation.experimental.MonitorTemplatesScreen
import dev.izumi.appopsnext.presentation.experimental.MonitorTemplatesViewModel
import dev.izumi.appopsnext.presentation.experimental.MonitorLogScreen
import dev.izumi.appopsnext.presentation.experimental.MonitorPointDetailScreen
import dev.izumi.appopsnext.presentation.experimental.MonitorPointRow
import dev.izumi.appopsnext.presentation.experimental.MonitorPointsScreen
import dev.izumi.appopsnext.presentation.history.HistoryOverviewScreen
import dev.izumi.appopsnext.presentation.history.HistoryAppStatisticsScreen
import dev.izumi.appopsnext.presentation.history.HistoryFilter
import dev.izumi.appopsnext.presentation.settings.SavedHistoryDateRange
import dev.izumi.appopsnext.presentation.settings.SavedHistoryScreen
import dev.izumi.appopsnext.presentation.history.HistoryTimeRange
import dev.izumi.appopsnext.presentation.history.HistoryUiState
import dev.izumi.appopsnext.presentation.history.PermissionHistoryDetailScreen
import dev.izumi.appopsnext.history.model.HistoryPermission
import dev.izumi.appopsnext.presentation.settings.SettingsScreen
import dev.izumi.appopsnext.presentation.settings.SettingsUiState
import dev.izumi.appopsnext.settings.AppLanguage
import dev.izumi.appopsnext.settings.AppTheme
import dev.izumi.appopsnext.presentation.templates.TemplatesScreen
import dev.izumi.appopsnext.presentation.templates.TemplatesUiState
import dev.izumi.appopsnext.templates.model.PermissionTemplate
import dev.izumi.appopsnext.ui.theme.MainPageTypography
import java.time.ZoneId

@Composable
fun AppOpsRootScreen(
    diagnosticsUiState: DiagnosticsUiState,
    historyUiState: HistoryUiState,
    appListUiState: AppListUiState,
    appDetailUiState: AppDetailUiState,
    appOpModeChangeUiState: AppOpModeChangeUiState,
    settingsUiState: SettingsUiState,
    templatesUiState: TemplatesUiState,
    batchOperationUiState: BatchOperationUiState,
    appOpSearchQuery: String,
    permissionBrowserState: PermissionBrowserState,
    permissionModeChangeState: AppOpModeChangeUiState,
    onPermissionSelected: (String?) -> Unit,
    onRefreshPermission: () -> Unit,
    onPermissionModeChangeRequested: (InstalledApp, AppOpMode) -> Unit,
    onPermissionModeChangeConfirmed: (guard: Boolean, temporary: Boolean) -> Unit,
    onPermissionModeChangeDismissed: () -> Unit,
    onPermissionDenyNoticeDismissed: (Boolean) -> Unit,
    onPermissionFlagNoticeDismissedForBrowser: (Boolean) -> Unit,
    onPermissionForegroundRequested: () -> Unit,
    onOperationBatchRequested: (String, List<BatchOperationTarget>) -> Unit,
    onSettingsBatchRequested: (String, List<BatchOperationTarget>) -> Unit,
    onBatchReportRequested: (BatchOperationReport) -> Unit,
    onShizukuAction: () -> Unit,
    onWorkingModeChange: (WorkingMode) -> Unit,
    onPrivilegedServiceRetry: () -> Unit,
    onClearDiagnosticLog: () -> Unit,
    onDiagnosticReportOpened: () -> Unit,
    onAppSearchQueryChange: (String) -> Unit,
    onAppSortOrderChange: (AppSortOrder) -> Unit,
    onRefreshApps: () -> Unit,
    onUserSelected: (Int?) -> Unit,
    onRefreshHistory: () -> Unit,
    onHistoryVisibilityChanged: (Boolean) -> Unit,
    onHistoryPermissionsChanged: (List<String>) -> Unit,
    onHistoryPermissionOrderChanged: (List<String>) -> Unit,
    onAppSelected: (InstalledApp) -> Unit,
    onRefreshAppDetail: () -> Unit,
    onAppOpSearchQueryChange: (String) -> Unit,
    onAppOpModeChangeRequested: (
        String,
        AppOpScope,
        AppOpMode,
        AppOpMode,
    ) -> Unit,
    onAppOpModeChangeConfirmed: (guard: Boolean, temporary: Boolean) -> Unit,
    onAppOpModeChangeDismissed: () -> Unit,
    onDenyFallbackNoticeDismissed: (Boolean) -> Unit,
    onPermissionFlagNoticeDismissed: (Boolean) -> Unit,
    onForegroundAlternativeRequested: () -> Unit,
    onHideSystemAppsChange: (Boolean) -> Unit,
    onSaveIndividualHistoryChange: (Boolean) -> Unit,
    onSavedHistoryOperationChange: (String, Boolean) -> Unit,
    countSavedHistory: (SavedHistoryDateRange?) -> Int,
    onDeleteSavedHistory: (SavedHistoryDateRange?) -> Unit,
    onExportSavedHistory: (Uri, (Boolean) -> Unit) -> Unit,
    onExportBackup: (Uri) -> Unit,
    onOpenBackup: (Uri) -> Unit,
    onConfirmBackupImport: () -> Unit,
    onDismissBackup: () -> Unit,
    experimentalUiState: ExperimentalUiState,
    monitorLogEntries: () -> List<MonitorLogEntry>,
    onClearMonitorLog: () -> Unit,
    watchersUiState: WatchersUiState,
    onRefreshWatchers: () -> Unit,
    guardViewModel: GuardViewModel,
    monitorTemplatesViewModel: MonitorTemplatesViewModel,
    openGuardRequest: Int,
    openTemporaryAllowApp: InstalledApp?,
    onTemporaryAllowAppOpened: () -> Unit,
    onMonitorEnabledChange: (Boolean) -> Unit,
    onStopBackgroundWork: () -> Unit,
    onEnableUnconfirmedMonitor: () -> Unit,
    onMonitorHeadsUpChange: (Boolean) -> Unit,
    onCheckForUpdate: () -> Unit,
    onIgnoreUpdate: (String) -> Unit,
    onUpdateSeen: (String) -> Unit,
    onOpenBatterySettings: () -> Unit,
    onDismissBatteryNotice: () -> Unit,
    onRefreshBatteryExemption: () -> Unit,
    onMonitorOperationsChange: (String, Set<String>) -> Unit,
    onMonitorThrottleChange: (String, String, Int?) -> Unit,
    onMonitorPointHeadsUpChange: (String, String, Boolean?) -> Unit,
    onMonitorPointOutcomesChange: (String, String, MonitorOutcomes) -> Unit,
    onMonitorPointBackgroundOnlyChange: (String, String, Boolean) -> Unit,
    onMonitorShowAllOperationsChange: (Boolean) -> Unit,
    onMonitorSuppressAllOperationsWarning: () -> Unit,
    onAppLanguageChange: (AppLanguage) -> Unit,
    onAppThemeChange: (AppTheme) -> Unit,
    onCreateTemplate: (String) -> Unit,
    onSelectTemplate: (String) -> Unit,
    onCloseTemplateEditor: () -> Unit,
    onDeleteTemplate: (String) -> Unit,
    onTemplateRuleModeChange: (String, AppOpMode) -> Unit,
    onTemplateRuleSelectionChange: (List<String>) -> Unit,
    onTemplateRuleOrderChange: (List<String>) -> Unit,
    onAutoApplyNewAppTemplateChange: (Boolean) -> Unit,
    onInstantNewAppRulesChange: (Boolean) -> Unit,
    onRestoreOnReinstallChange: (Boolean) -> Unit,
    onTemplateApplyRequested:
        (PermissionTemplate, List<InstalledApp>) -> Unit,
    onPermissionBatchRequested: (
        InstalledApp,
        List<PermissionBatchSelection>,
        AppOpMode,
    ) -> Unit,
    onBatchOperationConfirm: (guard: Boolean) -> Unit,
    onBatchOperationDismiss: () -> Unit,
    onBatchOperationRetryFailures: () -> Unit,
) {
    val destinationStates = rememberSaveableStateHolder()
    var selectedDestination by rememberSaveable {
        mutableStateOf(MainDestination.APPS)
    }
    var selectedApp by rememberSaveable(stateSaver = InstalledAppStateSaver) {
        mutableStateOf<InstalledApp?>(null)
    }
    // Set while an app's details were opened from a permission's page, which
    // stays underneath and comes back when they close.
    var appOverPermission by rememberSaveable { mutableStateOf(false) }
    var permissionTab by rememberSaveable { mutableStateOf(false) }
    var permissionSearchQuery by rememberSaveable { mutableStateOf("") }
    var showPermissionInfo by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(batchOperationUiState) {
        if (batchOperationUiState is BatchOperationUiState.Finished &&
            permissionBrowserState.operation != null
        ) {
            onRefreshPermission()
        }
    }
    var selectedHistoryPermissionName by rememberSaveable {
        mutableStateOf<String?>(null)
    }
    var showHistoryAppStatistics by rememberSaveable {
        mutableStateOf(false)
    }
    // The range is shared across permissions; the app filter belongs to one.
    var historyTimeRange by rememberSaveable {
        mutableStateOf(HistoryTimeRange.WEEK)
    }
    var historyAppFilter by rememberSaveable {
        mutableStateOf<String?>(null)
    }
    var showSavedHistory by rememberSaveable { mutableStateOf(false) }
    var showNotifications by rememberSaveable { mutableStateOf(false) }
    val changeDrifts by (LocalContext.current.applicationContext as AppOpsNextApplication)
        .appOpChangeDriftMonitor.drifts.collectAsStateWithLifecycle()
    var experimentalRoute by rememberSaveable {
        mutableStateOf<String?>(null)
    }
    LaunchedEffect(openGuardRequest) {
        if (openGuardRequest > 0) experimentalRoute = ROUTE_GUARD
    }
    var monitorPointKey by rememberSaveable { mutableStateOf<String?>(null) }
    var monitorAppPackage by rememberSaveable {
        mutableStateOf<String?>(null)
    }
    val selectedHistoryPermission = selectedHistoryPermissionName?.let {
        HistoryPermission(it)
    }
    // "All" disappears when saving is switched off, leaving the longest real range.
    val effectiveHistoryRange = historyTimeRange.takeIf {
        it in HistoryTimeRange.available(historyUiState.saveIndividualHistory)
    } ?: HistoryTimeRange.MONTH
    // The detail view model starts empty after the process is recreated, so a
    // restored selection is re-applied once. Later selections notify it directly.
    LaunchedEffect(Unit) {
        selectedApp?.let(onAppSelected)
    }
    LaunchedEffect(openTemporaryAllowApp) {
        val app = openTemporaryAllowApp ?: return@LaunchedEffect
        selectedDestination = MainDestination.APPS
        showPermissionInfo = false
        onPermissionModeChangeDismissed()
        appOverPermission = permissionBrowserState.operation != null
        selectedApp = app
        onAppSelected(app)
        onAppOpSearchQueryChange("")
        onTemporaryAllowAppOpened()
    }
    val historyVisible = selectedDestination == MainDestination.HISTORY && selectedApp == null
    DisposableEffect(historyVisible) {
        onHistoryVisibilityChanged(historyVisible)
        onDispose { onHistoryVisibilityChanged(false) }
    }
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val navigateBackFromDetail = {
        focusManager.clearFocus()
        keyboardController?.hide()
        onAppOpModeChangeDismissed()
        selectedApp = null
        if (appOverPermission) {
            appOverPermission = false
            // Modes may have changed in the app's details.
            onRefreshPermission()
        }
    }
    var openConnectionDetails by rememberSaveable { mutableStateOf(false) }
    // Leaves the app for the connection status the way the Settings tab is reached,
    // closing every page that would otherwise be shown over the Settings tab.
    val openConnectionSettings = {
        navigateBackFromDetail()
        experimentalRoute = null
        monitorAppPackage = null
        monitorPointKey = null
        showSavedHistory = false
        showNotifications = false
        selectedHistoryPermissionName = null
        showHistoryAppStatistics = false
        onUserSelected(null)
        selectedDestination = MainDestination.SETTINGS
        openConnectionDetails = true
    }
    val navigationBar: @Composable () -> Unit = {
        AppNavigationBar(
            selectedDestination = selectedDestination,
            onDestinationSelected = {
                focusManager.clearFocus()
                keyboardController?.hide()
                selectedApp = null
                appOverPermission = false
                selectedHistoryPermissionName = null
                showHistoryAppStatistics = false
                // Every page outside the app list works on the current user only.
                if (it != MainDestination.APPS) onUserSelected(null)
                selectedDestination = it
            },
        )
    }

    BackHandler(enabled = selectedApp == null && monitorPointKey != null) {
        monitorPointKey = null
    }
    BackHandler(
        enabled = selectedApp == null && monitorPointKey == null && monitorAppPackage != null,
    ) {
        monitorAppPackage = null
    }
    BackHandler(
        enabled = selectedApp == null &&
            monitorPointKey == null &&
            monitorAppPackage == null &&
            (
                experimentalRoute == ROUTE_MONITOR_TARGETS ||
                    experimentalRoute == ROUTE_MONITOR_POINTS
                ),
    ) {
        experimentalRoute = ROUTE_MONITOR_SETTINGS
    }
    BackHandler(
        enabled = selectedApp == null &&
            monitorPointKey == null &&
            monitorAppPackage == null &&
            (
                experimentalRoute == ROUTE_MONITOR_SETTINGS ||
                    experimentalRoute == ROUTE_WATCHERS ||
                    experimentalRoute == ROUTE_GUARD ||
                    experimentalRoute == ROUTE_MONITOR_LOG ||
                    experimentalRoute == ROUTE_MONITOR_TEMPLATES
                ),
    ) {
        experimentalRoute = ROUTE_EXPERIMENTAL
    }
    BackHandler(
        enabled = selectedApp == null &&
            monitorPointKey == null &&
            monitorAppPackage == null &&
            experimentalRoute == ROUTE_EXPERIMENTAL,
    ) {
        experimentalRoute = null
    }

    BackHandler(enabled = selectedApp == null && showNotifications) {
        showNotifications = false
    }
    BackHandler(enabled = selectedApp != null) {
        navigateBackFromDetail()
    }
    BackHandler(
        enabled = selectedApp == null &&
            selectedHistoryPermission != null &&
            showHistoryAppStatistics,
    ) {
        showHistoryAppStatistics = false
    }
    BackHandler(
        enabled = selectedApp == null &&
            selectedHistoryPermission != null &&
            !showHistoryAppStatistics,
    ) {
        selectedHistoryPermissionName = null
    }

    val monitorApp = monitorAppPackage?.let { packageName ->
        appListUiState.allApps.firstOrNull { it.packageName == packageName }
    }
    val monitorPointRows = monitorPointRows(
        uiState = experimentalUiState,
        apps = appListUiState.allApps,
    )
    val monitorPoint = monitorPointKey?.let { key ->
        monitorPointRows.firstOrNull { "${it.packageName}\n${it.operationName}" == key }
    }
    BackHandler(enabled = selectedApp == null && showSavedHistory) {
        showSavedHistory = false
    }
    if (selectedApp == null && showSavedHistory) {
        SavedHistoryScreen(
            uiState = settingsUiState,
            onBack = { showSavedHistory = false },
            onSaveIndividualHistoryChange = onSaveIndividualHistoryChange,
            onSavedHistoryOperationChange = onSavedHistoryOperationChange,
            countSavedHistory = countSavedHistory,
            onDeleteSavedHistory = onDeleteSavedHistory,
            onExportSavedHistory = onExportSavedHistory,
        )
        return
    }
    if (selectedApp == null && experimentalRoute != null) {
        // Opening an app or a monitor point replaces these pages, so their lists
        // and search fields are saved the same way as the main pages below.
        val experimentalKey = listOfNotNull(
            experimentalRoute,
            monitorAppPackage,
            monitorPointKey,
        ).joinToString("/")
        destinationStates.SaveableStateProvider(experimentalKey) {
            when {
                // The detail page belongs to a row of the points list, so it takes
                // precedence over the route that opened that list.

                monitorApp != null -> MonitorOperationsScreen(
                    title = monitorApp.label,
                    stateKey = monitorApp.packageName,
                    hint = stringResource(R.string.monitor_operations_hint),
                    selected = experimentalUiState
                        .selectionByPackage[monitorApp.packageName]
                        .orEmpty(),
                    showAll = experimentalUiState.showAllOperations,
                    warningSuppressed = experimentalUiState.allOperationsWarningSuppressed,
                    onBack = { monitorAppPackage = null },
                    onSelectionChange = { operations ->
                        onMonitorOperationsChange(monitorApp.packageName, operations)
                    },
                    onShowAllChange = onMonitorShowAllOperationsChange,
                    onSuppressWarning = onMonitorSuppressAllOperationsWarning,
                    probePackages = listOf(monitorApp.packageName),
                )

                experimentalRoute == ROUTE_MONITOR_TARGETS -> MonitorTargetsScreen(
                    apps = appListUiState.allApps,
                    selectionByPackage = experimentalUiState.selectionByPackage,
                    sortOrder = appListUiState.sortOrder,
                    onSortOrderChange = onAppSortOrderChange,
                    onBack = { experimentalRoute = ROUTE_MONITOR_SETTINGS },
                    onAppSelected = { app -> monitorAppPackage = app.packageName },
                )

                monitorPoint != null -> MonitorPointDetailScreen(
                    point = monitorPoint,
                    onBack = { monitorPointKey = null },
                    onThrottleChange = { seconds ->
                        onMonitorThrottleChange(
                            monitorPoint.packageName,
                            monitorPoint.operationName,
                            seconds,
                        )
                    },
                    onHeadsUpChange = { headsUp ->
                        onMonitorPointHeadsUpChange(
                            monitorPoint.packageName,
                            monitorPoint.operationName,
                            headsUp,
                        )
                    },
                    onOutcomesChange = { outcomes ->
                        onMonitorPointOutcomesChange(
                            monitorPoint.packageName,
                            monitorPoint.operationName,
                            outcomes,
                        )
                    },
                    onBackgroundOnlyChange = { backgroundOnly ->
                        onMonitorPointBackgroundOnlyChange(
                            monitorPoint.packageName,
                            monitorPoint.operationName,
                            backgroundOnly,
                        )
                    },
                )

                experimentalRoute == ROUTE_MONITOR_TEMPLATES -> MonitorTemplatesScreen(
                    viewModel = monitorTemplatesViewModel,
                    uiState = experimentalUiState,
                    apps = appListUiState.allApps,
                    sortOrder = appListUiState.sortOrder,
                    onSortOrderChange = onAppSortOrderChange,
                    onShowAllOperationsChange = onMonitorShowAllOperationsChange,
                    onSuppressAllOperationsWarning = onMonitorSuppressAllOperationsWarning,
                    onBack = { experimentalRoute = ROUTE_EXPERIMENTAL },
                )

                experimentalRoute == ROUTE_MONITOR_POINTS -> MonitorPointsScreen(
                    points = monitorPointRows,
                    onBack = { experimentalRoute = ROUTE_MONITOR_SETTINGS },
                    onPointSelected = { row ->
                        monitorPointKey = "${row.packageName}\n${row.operationName}"
                    },
                )

                experimentalRoute == ROUTE_MONITOR_SETTINGS -> MonitorSettingsScreen(
                    uiState = experimentalUiState,
                    onBack = { experimentalRoute = ROUTE_EXPERIMENTAL },
                    onOpenTargets = { experimentalRoute = ROUTE_MONITOR_TARGETS },
                    onOpenPoints = { experimentalRoute = ROUTE_MONITOR_POINTS },
                    onHeadsUpChange = onMonitorHeadsUpChange,
                )

                experimentalRoute == ROUTE_MONITOR_LOG -> MonitorLogScreen(
                    entries = monitorLogEntries(),
                    apps = appListUiState.allApps,
                    onBack = { experimentalRoute = ROUTE_EXPERIMENTAL },
                    // The detail page opens over the log, and back returns to it.
                    onOpenApp = { app ->
                        selectedApp = app
                        onAppSelected(app)
                    },
                    onClear = onClearMonitorLog,
                )

                experimentalRoute == ROUTE_GUARD -> GuardScreen(
                    viewModel = guardViewModel,
                    onBack = { experimentalRoute = ROUTE_EXPERIMENTAL },
                    // A setting is guarded from the confirmation of a change, which starts in the app list.
                    onChooseApp = {
                        experimentalRoute = null
                        onUserSelected(null)
                        selectedDestination = MainDestination.APPS
                    },
                )

                experimentalRoute == ROUTE_WATCHERS -> WatchersScreen(
                    uiState = watchersUiState,
                    onRefresh = onRefreshWatchers,
                    onBack = { experimentalRoute = ROUTE_EXPERIMENTAL },
                )

                else -> ExperimentalScreen(
                    uiState = experimentalUiState,
                    onBack = { experimentalRoute = null },
                    onMonitorChange = onMonitorEnabledChange,
                    onEnableUnconfirmedMonitor = onEnableUnconfirmedMonitor,
                    onOpenWatchers = { experimentalRoute = ROUTE_WATCHERS },
                    onStopBackgroundWork = onStopBackgroundWork,
                    onOpenGuard = { experimentalRoute = ROUTE_GUARD },
                    onOpenSettings = { experimentalRoute = ROUTE_MONITOR_SETTINGS },
                    onOpenTemplates = { experimentalRoute = ROUTE_MONITOR_TEMPLATES },
                    logCount = monitorLogEntries().size,
                    onOpenLog = { experimentalRoute = ROUTE_MONITOR_LOG },
                    onOpenBatterySettings = onOpenBatterySettings,
                    onDismissBatteryNotice = onDismissBatteryNotice,
                    onRefreshBatteryExemption = onRefreshBatteryExemption,
                )
            }
        }
        return
    }

    val permissionBusy = permissionModeChangeState is AppOpModeChangeUiState.Applying ||
        batchOperationUiState is BatchOperationUiState.Running
    val closePermissionDetail = {
        if (!permissionBusy) {
            focusManager.clearFocus()
            keyboardController?.hide()
            onPermissionSelected(null)
        }
    }
    val showPermissionDetail = permissionBrowserState.operation != null &&
        !(appOverPermission && selectedApp != null)
    BackHandler(enabled = showPermissionDetail) {
        closePermissionDetail()
    }
    if (showPermissionDetail) {
        MainPageTypography {
            PermissionDetailScreen(
                uiState = permissionBrowserState,
                appListState = appListUiState,
                modeChangeState = permissionModeChangeState,
                batchState = batchOperationUiState,
                onBack = closePermissionDetail,
                onRefresh = onRefreshPermission,
                onRefreshApps = onRefreshApps,
                onShowInfo = { showPermissionInfo = true },
                onModeChangeRequested = onPermissionModeChangeRequested,
                onBatchRequested = onOperationBatchRequested,
                onSortOrderChange = onAppSortOrderChange,
                onAppSelected = { app ->
                    focusManager.clearFocus()
                    keyboardController?.hide()
                    appOverPermission = true
                    selectedApp = app
                    onAppSelected(app)
                },
            )
        }
    } else if (selectedApp != null) {
        MainPageTypography {
            AppDetailScreen(
                uiState = appDetailUiState,
                batchState = batchOperationUiState,
                modeChangeState = appOpModeChangeUiState,
                searchQuery = appOpSearchQuery,
                onBack = navigateBackFromDetail,
                onRefresh = onRefreshAppDetail,
                onSearchQueryChange = onAppOpSearchQueryChange,
                onModeChangeRequested = onAppOpModeChangeRequested,
                onModeChangeConfirmed = onAppOpModeChangeConfirmed,
                onModeChangeDismissed = onAppOpModeChangeDismissed,
                onDenyFallbackNoticeDismissed =
                    onDenyFallbackNoticeDismissed,
                onPermissionFlagNoticeDismissed =
                    onPermissionFlagNoticeDismissed,
                onForegroundAlternativeRequested =
                    onForegroundAlternativeRequested,
                templates = templatesUiState.templates,
                onTemplateApplyRequested = { template, app ->
                    onTemplateApplyRequested(template, listOf(app))
                },
                onPermissionBatchRequested = onPermissionBatchRequested,
                onOpenConnectionSettings = openConnectionSettings,
            )
        }
    } else if (showNotifications) {
        MainPageTypography {
            NotificationsScreen(
                busy = batchOperationUiState !is BatchOperationUiState.Idle,
                updateNotice = settingsUiState.updateNotice,
                onIgnoreUpdate = onIgnoreUpdate,
                onUpdateSeen = onUpdateSeen,
                onBack = { showNotifications = false },
                onAppSelected = { app ->
                    selectedApp = app
                    onAppSelected(app)
                },
                onRestoreRequested = onSettingsBatchRequested,
                onReportRequested = onBatchReportRequested,
            )
        }
    } else {
        val destinationContent: @Composable () -> Unit = {
            when (selectedDestination) {
                MainDestination.APPS -> AppListScreen(
                    uiState = appListUiState,
                    batchState = batchOperationUiState,
                    permissionTab = permissionTab,
                    onPermissionTabChange = { permissionTab = it },
                    onPermissionInfo = { showPermissionInfo = true },
                    permissionContent = {
                        PermissionListContent(
                            searchQuery = permissionSearchQuery,
                            onSearchQueryChange = { permissionSearchQuery = it },
                            onPermissionSelected = { operation ->
                                focusManager.clearFocus()
                                keyboardController?.hide()
                                onPermissionSelected(operation)
                            },
                        )
                    },
                    onSearchQueryChange = onAppSearchQueryChange,
                    onSortOrderChange = onAppSortOrderChange,
                    onRefresh = onRefreshApps,
                    onUserSelected = onUserSelected,
                    onAppSelected = { app ->
                        focusManager.clearFocus()
                        keyboardController?.hide()
                        selectedApp = app
                        onAppSelected(app)
                    },
                    templates = templatesUiState.templates,
                    onTemplateApplyRequested = onTemplateApplyRequested,
                    notificationCount = changeDrifts.size +
                        if (settingsUiState.updateUnseen) 1 else 0,
                    onOpenNotifications = {
                        focusManager.clearFocus()
                        keyboardController?.hide()
                        showNotifications = true
                    },
                    bottomBar = navigationBar,
                )

                MainDestination.TEMPLATES -> TemplatesScreen(
                    uiState = templatesUiState,
                    onCreateTemplate = onCreateTemplate,
                    onSelectTemplate = onSelectTemplate,
                    onCloseEditor = onCloseTemplateEditor,
                    onDeleteTemplate = onDeleteTemplate,
                    onRuleModeChange = onTemplateRuleModeChange,
                    onRuleSelectionChange = onTemplateRuleSelectionChange,
                    onRuleOrderChange = onTemplateRuleOrderChange,
                    onAutoApplyNewAppTemplateChange =
                        onAutoApplyNewAppTemplateChange,
                    onInstantNewAppRulesChange = onInstantNewAppRulesChange,
                    onRestoreOnReinstallChange = onRestoreOnReinstallChange,
                    bottomBar = navigationBar,
                )

                MainDestination.HISTORY -> {
                    if (selectedHistoryPermission == null) {
                        HistoryOverviewScreen(
                            uiState = historyUiState,
                            timeRange = effectiveHistoryRange,
                            onTimeRangeChange = { historyTimeRange = it },
                            onRefresh = onRefreshHistory,
                            onPermissionSelected = { permission ->
                                selectedHistoryPermissionName =
                                    permission.shellOperationName
                                showHistoryAppStatistics = false
                                historyAppFilter = null
                            },
                            onPermissionsChanged = onHistoryPermissionsChanged,
                            onPermissionOrderChanged =
                                onHistoryPermissionOrderChanged,
                            onAppSelected = { app ->
                                selectedApp = app
                                onAppSelected(app)
                            },
                            bottomBar = navigationBar,
                        )
                    } else if (showHistoryAppStatistics) {
                        HistoryAppStatisticsScreen(
                            permission = selectedHistoryPermission,
                            timeRange = effectiveHistoryRange,
                            history = historyUiState.permissions.firstOrNull {
                                it.permission == selectedHistoryPermission
                            }?.let {
                                // The same apps the detail page counted, so its app count
                                // and this list cannot disagree while a filter is active.
                                HistoryFilter.apply(
                                    it, effectiveHistoryRange, historyAppFilter,
                                    System.currentTimeMillis(), ZoneId.systemDefault(),
                                )
                            },
                            onBack = {
                                showHistoryAppStatistics = false
                            },
                            onAppSelected = { app ->
                                selectedApp = app
                                onAppSelected(app)
                            },
                        )
                    } else {
                        PermissionHistoryDetailScreen(
                            permission = selectedHistoryPermission,
                            history = historyUiState.permissions.firstOrNull {
                                it.permission == selectedHistoryPermission
                            },
                            isLoading = historyUiState.isLoading,
                            savingIndividualRecords = historyUiState.saveIndividualHistory,
                            timeRange = effectiveHistoryRange,
                            onTimeRangeChange = { historyTimeRange = it },
                            appFilter = historyAppFilter,
                            onAppFilterChange = { historyAppFilter = it },
                            onBack = {
                                selectedHistoryPermissionName = null
                            },
                            onAppsSelected = {
                                showHistoryAppStatistics = true
                            },
                            onAppSelected = { app ->
                                selectedApp = app
                                onAppSelected(app)
                            },
                        )
                    }
                }

                MainDestination.SETTINGS -> SettingsScreen(
                    uiState = settingsUiState,
                    diagnosticsUiState = diagnosticsUiState,
                    onHideSystemAppsChange = onHideSystemAppsChange,
                    onOpenSavedHistory = { showSavedHistory = true },
                    onOpenExperimental = { experimentalRoute = ROUTE_EXPERIMENTAL },
                    onCheckForUpdate = onCheckForUpdate,
                    onAppLanguageChange = onAppLanguageChange,
                    onAppThemeChange = onAppThemeChange,
                    onShizukuAction = onShizukuAction,
                    onWorkingModeChange = onWorkingModeChange,
                    onPrivilegedServiceRetry = onPrivilegedServiceRetry,
                    onClearDiagnosticLog = onClearDiagnosticLog,
                    onDiagnosticReportOpened = onDiagnosticReportOpened,
                    onExportBackup = onExportBackup,
                    onOpenBackup = onOpenBackup,
                    onConfirmBackupImport = onConfirmBackupImport,
                    onDismissBackup = onDismissBackup,
                    bottomBar = navigationBar,
                    openConnectionDetails = openConnectionDetails,
                    onConnectionDetailsOpened = { openConnectionDetails = false },
                )
            }
        }
        val useSharedTypography = when (selectedDestination) {
            MainDestination.APPS, MainDestination.SETTINGS -> true
            MainDestination.TEMPLATES -> true
            MainDestination.HISTORY -> selectedHistoryPermission == null
        }
        // A detail page replaces the main page, so each page's lists save their
        // scroll here instead of starting from the top on return.
        val pageKey = when (selectedDestination) {
            // History opens a permission and its app statistics in place.
            MainDestination.HISTORY -> listOfNotNull(
                selectedDestination.name,
                selectedHistoryPermissionName,
                "apps".takeIf { showHistoryAppStatistics },
            ).joinToString("/")
            else -> selectedDestination.name
        }
        destinationStates.SaveableStateProvider(pageKey) {
            if (useSharedTypography) {
                MainPageTypography(content = destinationContent)
            } else {
                destinationContent()
            }
        }
    }

    if (showPermissionInfo) {
        PermissionInfoDialog(onDismiss = { showPermissionInfo = false })
    }
    ModeChangeDialog(
        state = permissionModeChangeState,
        onConfirm = onPermissionModeChangeConfirmed,
        onDismiss = onPermissionModeChangeDismissed,
        onDenyFallbackNoticeDismiss = onPermissionDenyNoticeDismissed,
        onPermissionFlagNoticeDismiss = onPermissionFlagNoticeDismissedForBrowser,
        onForegroundAlternativeRequested = onPermissionForegroundRequested,
        showPackageName = true,
    )
    BatchOperationDialog(
        state = batchOperationUiState,
        onConfirm = onBatchOperationConfirm,
        onDismiss = onBatchOperationDismiss,
        onRetryFailures = onBatchOperationRetryFailures,
    )
}

/** Keeps the opened app across activity recreation, such as a rotation. */
private val InstalledAppStateSaver = listSaver<InstalledApp?, Any>(
    save = { app ->
        app?.let {
            listOf(it.label, it.packageName, it.uid, it.isSystemApp, it.userId ?: NO_USER)
        }.orEmpty()
    },
    restore = { values ->
        values.takeIf { it.size == SAVED_APP_FIELD_COUNT }?.let {
            InstalledApp(
                label = it[0] as String,
                packageName = it[1] as String,
                uid = it[2] as Int,
                isSystemApp = it[3] as Boolean,
                userId = (it[4] as Int).takeIf { id -> id != NO_USER },
            )
        }
    },
)

private const val SAVED_APP_FIELD_COUNT = 5
private const val NO_USER = -1
private const val ROUTE_EXPERIMENTAL = "experimental"
private const val ROUTE_WATCHERS = "watchers"
private const val ROUTE_GUARD = "guard"
private const val ROUTE_MONITOR_SETTINGS = "monitor_settings"
private const val ROUTE_MONITOR_TARGETS = "monitor_targets"
private const val ROUTE_MONITOR_POINTS = "monitor_points"
private const val ROUTE_MONITOR_TEMPLATES = "monitor_templates"
private const val ROUTE_MONITOR_LOG = "monitor_log"

/**
 * Orders the points so the ones that can act come first, and names them with
 * labels rather than package names.
 */
@Composable
private fun monitorPointRows(
    uiState: ExperimentalUiState,
    apps: List<InstalledApp>,
): List<MonitorPointRow> {
    val labels = apps.associate { it.packageName to it.label }
    return uiState.configurablePoints
        .map { settings ->
            MonitorPointRow(
                settings = settings,
                appLabel = labels[settings.packageName] ?: settings.packageName,
                operationLabel = appOpDisplayLabel(settings.operationName),
                watched = uiState.isWatched(settings.packageName, settings.operationName),
            )
        }
        .sortedWith(
            compareByDescending(MonitorPointRow::watched)
                .thenBy(MonitorPointRow::appLabel)
                .thenBy(MonitorPointRow::operationLabel),
        )
}
