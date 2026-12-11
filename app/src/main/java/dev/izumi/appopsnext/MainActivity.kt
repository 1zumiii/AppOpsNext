package dev.izumi.appopsnext

import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import dev.izumi.appopsnext.apps.model.InstalledApp
import dev.izumi.appopsnext.guard.GuardNotifier
import dev.izumi.appopsnext.presentation.experimental.GuardViewModel
import android.content.res.Configuration
import android.os.Bundle
import android.os.LocaleList
import android.content.Intent
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch
import dev.izumi.appopsnext.monitor.AppOpsMonitorService
import dev.izumi.appopsnext.newapps.NewAppPolicyNotifier
import kotlinx.coroutines.flow.first
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.izumi.appopsnext.development.DevelopmentWindowPolicy
import dev.izumi.appopsnext.presentation.AppOpsRootScreen
import dev.izumi.appopsnext.presentation.app_detail.AppDetailViewModel
import dev.izumi.appopsnext.presentation.app_list.AppListViewModel
import dev.izumi.appopsnext.presentation.batch.BatchOperationUiState
import dev.izumi.appopsnext.presentation.batch.BatchOperationsViewModel
import dev.izumi.appopsnext.presentation.diagnostics.DiagnosticsViewModel
import dev.izumi.appopsnext.presentation.experimental.ExperimentalViewModel
import dev.izumi.appopsnext.presentation.experimental.MonitorTemplatesViewModel
import dev.izumi.appopsnext.presentation.experimental.WatchersViewModel
import dev.izumi.appopsnext.presentation.history.HistoryViewModel
import dev.izumi.appopsnext.presentation.permissions.PermissionBrowserViewModel
import dev.izumi.appopsnext.presentation.settings.SettingsViewModel
import dev.izumi.appopsnext.presentation.templates.TemplatesViewModel
import dev.izumi.appopsnext.temporary.TemporaryAllowService
import dev.izumi.appopsnext.ui.theme.AppOpsNextTheme

class MainActivity : ComponentActivity() {
    private val diagnosticsViewModel: DiagnosticsViewModel by viewModels()
    private val appListViewModel: AppListViewModel by viewModels()
    private var shownLocales: LocaleList? = null
    private val historyViewModel: HistoryViewModel by viewModels()
    private val appDetailViewModel: AppDetailViewModel by viewModels()
    private val settingsViewModel: SettingsViewModel by viewModels()
    private val templatesViewModel: TemplatesViewModel by viewModels()
    private val batchOperationsViewModel: BatchOperationsViewModel by viewModels()
    private val permissionBrowserViewModel: PermissionBrowserViewModel by viewModels()
    private val experimentalViewModel: ExperimentalViewModel by viewModels()
    private val watchersViewModel: WatchersViewModel by viewModels()
    private val guardViewModel: GuardViewModel by viewModels()
    private val monitorTemplatesViewModel: MonitorTemplatesViewModel by viewModels()
    /** Bumped by a guard notification so the root screen opens the guard page. */
    private val openGuardRequests = mutableIntStateOf(0)
    private val openTemporaryAllowApp = mutableStateOf<InstalledApp?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        (application as AppOpsNextApplication).apply {
            appDetailDisplayCache
            appDetailPermissionMode
        }
        shownLocales = resources.configuration.locales
        DevelopmentWindowPolicy.apply(window)
        restoreBackgroundMonitor()
        showNewAppResult(intent)
        showGuard(intent)
        showTemporaryAllowApp(intent)

        setContent {
            val diagnosticsUiState =
                diagnosticsViewModel.uiState.collectAsStateWithLifecycle()
            val appListUiState =
                appListViewModel.uiState.collectAsStateWithLifecycle()
            val historyUiState =
                historyViewModel.uiState.collectAsStateWithLifecycle()
            val appDetailUiState =
                appDetailViewModel.uiState.collectAsStateWithLifecycle()
            val appOpModeChangeUiState =
                appDetailViewModel.modeChangeState.collectAsStateWithLifecycle()
            val settingsUiState =
                settingsViewModel.uiState.collectAsStateWithLifecycle()
            val templatesUiState =
                templatesViewModel.uiState.collectAsStateWithLifecycle()
            val batchOperationUiState =
                batchOperationsViewModel.uiState.collectAsStateWithLifecycle()
            val appOpSearchQuery =
                appDetailViewModel.searchQuery.collectAsStateWithLifecycle()
            val permissionBrowserState =
                permissionBrowserViewModel.state.collectAsStateWithLifecycle()
            val permissionModeChangeState =
                permissionBrowserViewModel.change.collectAsStateWithLifecycle()
            val experimentalUiState =
                experimentalViewModel.uiState.collectAsStateWithLifecycle()
            val watchersUiState = watchersViewModel.uiState.collectAsStateWithLifecycle()
            val monitorLogEntries = experimentalViewModel.logEntries.collectAsStateWithLifecycle()

            AppOpsNextTheme {
                AppOpsRootScreen(
                    diagnosticsUiState = diagnosticsUiState.value,
                    historyUiState = historyUiState.value,
                    appListUiState = appListUiState.value,
                    appDetailUiState = appDetailUiState.value,
                    appOpModeChangeUiState = appOpModeChangeUiState.value,
                    settingsUiState = settingsUiState.value,
                    templatesUiState = templatesUiState.value,
                    batchOperationUiState = batchOperationUiState.value,
                    appOpSearchQuery = appOpSearchQuery.value,
                    permissionBrowserState = permissionBrowserState.value,
                    permissionModeChangeState = permissionModeChangeState.value,
                    onPermissionSelected = permissionBrowserViewModel::select,
                    onRefreshPermission = permissionBrowserViewModel::refresh,
                    onPermissionModeChangeRequested = permissionBrowserViewModel::request,
                    onPermissionModeChangeConfirmed = permissionBrowserViewModel::confirm,
                    onPermissionModeChangeDismissed = permissionBrowserViewModel::dismiss,
                    onPermissionDenyNoticeDismissed = permissionBrowserViewModel::dismissDenyNotice,
                    onPermissionFlagNoticeDismissedForBrowser = permissionBrowserViewModel::dismissFlagNotice,
                    onPermissionForegroundRequested = permissionBrowserViewModel::requestForeground,
                    onOperationBatchRequested = batchOperationsViewModel::requestOperationBatch,
                    onSettingsBatchRequested = batchOperationsViewModel::requestSettingsBatch,
                    onBatchReportRequested = batchOperationsViewModel::showReport,
                    experimentalUiState = experimentalUiState.value,
                    // Read only where the log is shown: it changes every couple of seconds
                    // while the monitor is busy, which must not recompose every other page.
                    monitorLogEntries = { monitorLogEntries.value },
                    onClearMonitorLog = experimentalViewModel::clearLog,
                    watchersUiState = watchersUiState.value,
                    onRefreshWatchers = watchersViewModel::refresh,
                    guardViewModel = guardViewModel,
                    monitorTemplatesViewModel = monitorTemplatesViewModel,
                    openGuardRequest = openGuardRequests.intValue,
                    openTemporaryAllowApp = openTemporaryAllowApp.value,
                    onTemporaryAllowAppOpened = { openTemporaryAllowApp.value = null },
                    onMonitorEnabledChange =
                        experimentalViewModel::setMonitorEnabled,
                    onStopBackgroundWork =
                        experimentalViewModel::stopBackgroundWork,
                    onEnableUnconfirmedMonitor =
                        experimentalViewModel::enableUnconfirmedMonitor,
                    onMonitorHeadsUpChange =
                        experimentalViewModel::setHeadsUp,
                    onCheckForUpdate =
                        settingsViewModel::checkForUpdate,
                    onIgnoreUpdate =
                        settingsViewModel::ignoreUpdate,
                    onUpdateSeen =
                        settingsViewModel::markUpdateSeen,
                    onOpenBatterySettings = ::openBatterySettings,
                    onDismissBatteryNotice =
                        experimentalViewModel::dismissBatteryNotice,
                    onRefreshBatteryExemption =
                        experimentalViewModel::refreshBatteryExemption,
                    onMonitorOperationsChange =
                        experimentalViewModel::setOperations,
                    onMonitorThrottleChange =
                        experimentalViewModel::setThrottle,
                    onMonitorPointHeadsUpChange =
                        experimentalViewModel::setPointHeadsUp,
                    onMonitorPointOutcomesChange =
                        experimentalViewModel::setPointOutcomes,
                    onMonitorPointBackgroundOnlyChange =
                        experimentalViewModel::setPointBackgroundOnly,
                    onMonitorShowAllOperationsChange =
                        experimentalViewModel::setShowAllOperations,
                    onMonitorSuppressAllOperationsWarning =
                        experimentalViewModel::suppressAllOperationsWarning,
                    onShizukuAction =
                        diagnosticsViewModel::performShizukuAction,
                    onWorkingModeChange =
                        diagnosticsViewModel::switchWorkingMode,
                    onPrivilegedServiceRetry =
                        diagnosticsViewModel::retryPrivilegedService,
                    onClearDiagnosticLog =
                        diagnosticsViewModel::clearDiagnosticLog,
                    onDiagnosticReportOpened =
                        diagnosticsViewModel::refreshProcesses,
                    onAppSearchQueryChange = appListViewModel::updateSearchQuery,
                    onAppSortOrderChange = appListViewModel::setSortOrder,
                    onRefreshApps = appListViewModel::refresh,
                    onUserSelected = appListViewModel::selectUser,
                    onRefreshHistory = historyViewModel::refresh,
                    onHistoryVisibilityChanged = historyViewModel::setVisible,
                    onHistoryPermissionsChanged =
                        historyViewModel::setPermissions,
                    onHistoryPermissionOrderChanged =
                        historyViewModel::setPermissionOrder,
                    onAppSelected = appDetailViewModel::selectApp,
                    onRefreshAppDetail = appDetailViewModel::refresh,
                    onAppOpSearchQueryChange =
                        appDetailViewModel::updateSearchQuery,
                    onAppOpModeChangeRequested =
                        appDetailViewModel::requestModeChange,
                    onAppOpModeChangeConfirmed =
                        appDetailViewModel::confirmModeChange,
                    onAppOpModeChangeDismissed =
                        appDetailViewModel::dismissModeChange,
                    onDenyFallbackNoticeDismissed =
                        appDetailViewModel::dismissDenyFallbackNotice,
                    onPermissionFlagNoticeDismissed =
                        appDetailViewModel::dismissPermissionFlagNotice,
                    onForegroundAlternativeRequested =
                        appDetailViewModel::requestForegroundAlternative,
                    onHideSystemAppsChange =
                        settingsViewModel::setHideSystemApps,
                    onSaveIndividualHistoryChange =
                        settingsViewModel::setSaveIndividualHistory,
                    onSavedHistoryOperationChange =
                        settingsViewModel::setHistoryOperationSaved,
                    countSavedHistory =
                        settingsViewModel::countSavedHistory,
                    onDeleteSavedHistory =
                        settingsViewModel::deleteSavedHistory,
                    onExportSavedHistory =
                        settingsViewModel::exportSavedHistory,
                    onExportBackup = settingsViewModel::exportBackup,
                    onOpenBackup = settingsViewModel::openBackup,
                    onConfirmBackupImport =
                        settingsViewModel::confirmBackupImport,
                    onDismissBackup = settingsViewModel::dismissBackup,
                    onAppLanguageChange =
                        settingsViewModel::setAppLanguage,
                    onAppThemeChange = settingsViewModel::setAppTheme,
                    onCreateTemplate = templatesViewModel::createTemplate,
                    onSelectTemplate = templatesViewModel::selectTemplate,
                    onCloseTemplateEditor = templatesViewModel::closeEditor,
                    onDeleteTemplate = templatesViewModel::deleteTemplate,
                    onTemplateRuleModeChange =
                        templatesViewModel::setRuleMode,
                    onTemplateRuleSelectionChange =
                        templatesViewModel::setRuleSelection,
                    onTemplateRuleOrderChange =
                        templatesViewModel::setRuleOrder,
                    onAutoApplyNewAppTemplateChange =
                        templatesViewModel::setAutoApplyNewAppTemplate,
                    onInstantNewAppRulesChange =
                        templatesViewModel::setInstantNewAppRules,
                    onRestoreOnReinstallChange =
                        templatesViewModel::setRestoreOnReinstall,
                    onTemplateApplyRequested =
                        batchOperationsViewModel::requestTemplateApplication,
                    onPermissionBatchRequested =
                        batchOperationsViewModel::requestPermissionBatch,
                    onBatchOperationConfirm =
                        batchOperationsViewModel::confirm,
                    onBatchOperationRetryFailures =
                        batchOperationsViewModel::retryFailures,
                    onBatchOperationDismiss = {
                        // Cancelling a confirmation changed nothing, so only
                        // closing a finished report needs a reload.
                        val finished = batchOperationsViewModel.uiState.value is
                            BatchOperationUiState.Finished
                        batchOperationsViewModel.dismiss()
                        if (finished && permissionBrowserState.value.operation == null) {
                            appDetailViewModel.refresh()
                        }
                    },
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        showNewAppResult(intent)
        showGuard(intent)
        showTemporaryAllowApp(intent)
    }

    private fun showGuard(intent: Intent) {
        if (!intent.getBooleanExtra(GuardNotifier.EXTRA_OPEN_GUARD, false)) return
        intent.removeExtra(GuardNotifier.EXTRA_OPEN_GUARD)
        openGuardRequests.intValue++
    }

    private fun showTemporaryAllowApp(intent: Intent) {
        val packageName = intent.getStringExtra(TemporaryAllowService.EXTRA_OPEN_APP) ?: return
        intent.removeExtra(TemporaryAllowService.EXTRA_OPEN_APP)
        lifecycleScope.launch {
            val repository = (application as AppOpsNextApplication).installedAppsRepository
            openTemporaryAllowApp.value = repository.loadInstalledApp(packageName)
        }
    }

    /**
     * A force stop tears the service down and stops the system from restarting
     * it, so the switch would read as on while nothing was being watched. This
     * brings the service back the next time the user opens the app.
     */
    private fun restoreBackgroundMonitor() {
        val application = application as AppOpsNextApplication
        lifecycleScope.launch {
            val enabled = runCatching {
                application.userSettingsRepository.settings.first().backgroundMonitor
            }.getOrDefault(false)
            if (enabled && !application.appOpsMonitorController.isRunning) {
                runCatching {
                    AppOpsMonitorService.start(this@MainActivity)
                }.onFailure { error ->
                    application.diagnosticLogRepository.error(
                        source = "Monitor",
                        message = "Unable to restore the background monitor.",
                        error = error,
                    )
                }
            }
        }
    }

    /**
     * Opens the system's battery-optimisation list rather than requesting the
     * exemption directly: the direct request needs a permission that app stores
     * restrict, and this route works from any app.
     */
    private fun openBatterySettings() {
        runCatching {
            startActivity(
                Intent(android.provider.Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS),
            )
        }
    }

    private fun showNewAppResult(intent: Intent) {
        val packageName = intent.getStringExtra(NewAppPolicyNotifier.EXTRA_PACKAGE) ?: return
        val installedAt = intent.getLongExtra(NewAppPolicyNotifier.EXTRA_INSTALL_TIME, -1)
        intent.removeExtra(NewAppPolicyNotifier.EXTRA_PACKAGE)
        lifecycleScope.launch {
            (application as AppOpsNextApplication).newAppPolicyCoordinator
                .reportFor(packageName, installedAt)?.let(batchOperationsViewModel::showReport)
        }
    }

    override fun onPause() {
        historyViewModel.setForeground(false)
        super.onPause()
    }

    override fun onResume() {
        super.onResume()
        (application as AppOpsNextApplication).apply {
            newAppPolicyCoordinator.onAppForeground()
            guardController.onAppForeground()
            temporaryAllowController.onAppForeground()
            historyArchiveRecorder.onAppForeground()
            appOpChangeDriftMonitor.refresh()
        }
        appListViewModel.refreshAfterResume()
        appDetailViewModel.refreshIfReady()
        historyViewModel.setForeground(true)
    }

    // The manifest keeps this activity through a language change, so nothing
    // would read the app names again until a restart. Names are labelled in the
    // language they were read in, so the list is read again when it changes.
    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        if (newConfig.locales != shownLocales) {
            shownLocales = newConfig.locales
            appListViewModel.reloadForLanguage()
        }
    }
}
