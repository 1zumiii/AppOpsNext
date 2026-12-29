package dev.izumi.appopsnext

import android.app.Application
import android.content.ComponentName
import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import dev.izumi.appopsnext.privilege.PrivilegeAccess
import dev.izumi.appopsnext.privilege.WorkingMode
import dev.izumi.appopsnext.privilege.WorkingModeStore
import dev.izumi.appopsnext.sensors.PreferencesSensorBlockStore
import dev.izumi.appopsnext.sensors.PrivilegedSensorBlockBackend
import dev.izumi.appopsnext.sensors.SensorBlocks
import dev.izumi.appopsnext.root.RootAccess
import android.os.Process
import android.os.Build
import android.content.pm.PackageManager
import dev.izumi.appopsnext.appops.AppOpRuntimePermissionCatalog
import dev.izumi.appopsnext.appops.AppOpsReadCapabilities
import dev.izumi.appopsnext.appops.CompanionRestriction
import dev.izumi.appopsnext.appops.command.AppOpMode
import dev.izumi.appopsnext.appops.AppOpsReadProbe
import dev.izumi.appopsnext.appops.AppOpsRepository
import dev.izumi.appopsnext.appops.UserUids
import dev.izumi.appopsnext.appops.changes.AppOpChangeDriftMonitor
import dev.izumi.appopsnext.appops.changes.AppOpChangeLog
import dev.izumi.appopsnext.appops.StructuredAppOpsReads
import dev.izumi.appopsnext.appops.model.PackageOpsLoadResult
import dev.izumi.appopsnext.appops.PendingGrantCheck
import dev.izumi.appopsnext.appops.RevokedCompatWriteMemory
import dev.izumi.appopsnext.apps.InstalledAppsRepository
import dev.izumi.appopsnext.apps.UserAppsRepository
import dev.izumi.appopsnext.backup.AppBackupService
import dev.izumi.appopsnext.diagnostics.DiagnosticEnvironmentCollector
import dev.izumi.appopsnext.diagnostics.DiagnosticLogRepository
import dev.izumi.appopsnext.diagnostics.DiagnosticLogTier
import dev.izumi.appopsnext.guard.GuardController
import dev.izumi.appopsnext.guard.GuardMode
import dev.izumi.appopsnext.guard.GuardNotifier
import dev.izumi.appopsnext.guard.GuardRepository
import dev.izumi.appopsnext.temporary.TemporaryAllowController
import dev.izumi.appopsnext.temporary.TemporaryAllowRepository
import dev.izumi.appopsnext.settings.UserSettingsRepository
import dev.izumi.appopsnext.shizuku.PrivilegedServiceClient
import dev.izumi.appopsnext.shizuku.model.PrivilegedServiceState
import dev.izumi.appopsnext.templates.PermissionTemplateRepository
import dev.izumi.appopsnext.history.HistoryPermissionSettingsRepository
import dev.izumi.appopsnext.history.AppOpsHistoryRepository
import dev.izumi.appopsnext.history.HistoryArchiveRecorder
import dev.izumi.appopsnext.history.HistoryArchiveStore
import dev.izumi.appopsnext.history.HistorySnapshotStore
import dev.izumi.appopsnext.monitor.AppOpsMonitorController
import dev.izumi.appopsnext.monitor.AppOpsMonitorService
import dev.izumi.appopsnext.monitor.MonitorEventLog
import dev.izumi.appopsnext.monitor.MonitorRestorer
import dev.izumi.appopsnext.monitor.MonitorTargetsRepository
import dev.izumi.appopsnext.monitor.VendorMonitorOps
import dev.izumi.appopsnext.newapps.NewAppPolicyCoordinator
import dev.izumi.appopsnext.newapps.NewAppPolicyStateRepository
import dev.izumi.appopsnext.presentation.app_detail.AppDetailDisplayCache
import java.io.File
import java.io.IOException
import kotlinx.coroutines.CoroutineScope
import dev.izumi.appopsnext.update.UpdateInstaller
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import dev.izumi.appopsnext.settings.FavoriteSettings
import kotlinx.coroutines.launch

class AppOpsNextApplication : Application() {
    val revokedCompatWriteMemory = RevokedCompatWriteMemory()
    private val applicationScope =
        CoroutineScope(SupervisorJob() + Dispatchers.Default)
    val diagnosticLogRepository: DiagnosticLogRepository by lazy {
        DiagnosticLogRepository(this)
    }

    val privilegedServiceClient: PrivilegedServiceClient by lazy {
        PrivilegedServiceClient(this, diagnosticLogRepository)
    }

    val historySnapshotStore: HistorySnapshotStore by lazy {
        HistorySnapshotStore(
            File(noBackupFilesDir, "history-snapshots-v1.bin"),
        )
    }
    /** Kept out of backups like the snapshots: it is a record of other apps' accesses. */
    val historyArchiveStore: HistoryArchiveStore by lazy {
        HistoryArchiveStore(File(noBackupFilesDir, "history-archive-v1.bin"))
    }

    val installedAppsRepository: InstalledAppsRepository by lazy {
        InstalledAppsRepository(this)
    }

    internal val sensorBlocks by lazy {
        SensorBlocks(
            store = PreferencesSensorBlockStore(this),
            backend = PrivilegedSensorBlockBackend(this, installedAppsRepository),
            scope = applicationScope,
            onFailure = { message, error -> diagnosticLogRepository.error("SensorBlocks", message, error) },
        )
    }

    val userAppsRepository: UserAppsRepository by lazy {
        UserAppsRepository(this, privilegedServiceClient)
    }

    val structuredAppOpsReads: StructuredAppOpsReads by lazy {
        StructuredAppOpsReads(
            packageManager = packageManager,
            onFailure = { capability, error ->
                applicationScope.launch {
                    appOpsReadCapabilities.invalidate(capability, error)
                }
            },
        )
    }

    val appOpsReadCapabilities: AppOpsReadCapabilities by lazy {
        AppOpsReadCapabilities(
            context = this,
            structured = structuredAppOpsReads,
            probe = AppOpsReadProbe(
                structured = structuredAppOpsReads,
                textPackageOps = { packageName, uid ->
                    (appOpsRepository.loadPackageOpsFromText(packageName, uid)
                        as? PackageOpsLoadResult.Success)?.snapshot
                },
                textOpStates = appOpsRepository::loadOpStatesFromText,
            ),
            installedApps = installedAppsRepository,
            log = diagnosticLogRepository,
        )
    }

    val appOpsRepository: AppOpsRepository by lazy {
        AppOpsRepository(
            privilegedGateway = privilegedServiceClient,
            structuredReads = structuredAppOpsReads,
            onCancelledWrite = { write ->
                diagnosticLogRepository.warning(
                    source = "AppOpsWrite",
                    message = "Cancelled write cleanup. " +
                        "package=${write.packageName}, " +
                        "operation=${write.operation.stableName}, " +
                        "scope=${write.scope.name}, " +
                        "phase=${write.result.phase.name}, " +
                        "restoration=${write.result.restorationStatus.name}",
                )
            },
            onModeChanged = appOpChangeLog::record,
            onWriteFailed = { write ->
                val result = write.result
                diagnosticLogRepository.warning(
                    source = "AppOpsWrite",
                    message = "Write failed. " +
                        "package=${write.packageName}, " +
                        "user=${write.userId ?: "current"}, " +
                        "operation=${write.operation.stableName}, " +
                        "scope=${write.scope.name}, " +
                        "requested=${write.requestedMode.name}, " +
                        "phase=${result.phase.name}, " +
                        "original=${result.originalMode?.name}, " +
                        "observed=${result.observedMode?.name}, " +
                        "restoration=${result.restorationStatus.name}",
                )
            },
        )
    }

    val appOpChangeLog: AppOpChangeLog by lazy {
        AppOpChangeLog(this, currentUserId = UserUids.userIdOf(Process.myUid()))
    }

    val updateInstaller: UpdateInstaller by lazy {
        UpdateInstaller(this, applicationScope, diagnosticLogRepository)
    }
    val appOpChangeDriftMonitor: AppOpChangeDriftMonitor by lazy {
        AppOpChangeDriftMonitor(
            records = appOpChangeLog.records,
            connected = privilegedServiceClient.state
                .map { it is PrivilegedServiceState.Connected }
                .distinctUntilChanged(),
            loadApps = { userId ->
                if (userId == userAppsRepository.currentUserId) {
                    installedAppsRepository.loadInstalledApps()
                } else {
                    userAppsRepository.loadApps(userId)
                }
            },
            loadOpStates = appOpsRepository::loadOpStates,
            markChangedElsewhere = appOpChangeLog::markChangedElsewhere,
            betweenWrites = { action -> appOpsRepository.betweenWrites(action) },
            scope = applicationScope,
            platformDefaultOf = structuredAppOpsReads::defaultMode,
        )
    }

    val pendingGrantCheck: PendingGrantCheck by lazy {
        PendingGrantCheck(packageManager, appOpsRepository::isRuntimePermissionGranted)
    }

    val guardRepository: GuardRepository by lazy { GuardRepository(this) }

    val guardNotifier: GuardNotifier by lazy { GuardNotifier(this) }

    private val temporaryAllowRepository by lazy { TemporaryAllowRepository(this) }

    val guardController: GuardController by lazy {
        GuardController(
            context = this,
            repository = guardRepository,
            appOpsRepository = appOpsRepository,
            privilegedServiceClient = privilegedServiceClient,
            diagnosticLog = diagnosticLogRepository,
            scope = applicationScope,
            writeMemory = revokedCompatWriteMemory,
            temporaryAllows = temporaryAllowRepository,
            notifier = guardNotifier,
        )
    }

    internal val temporaryAllowController by lazy {
        TemporaryAllowController(
            this, temporaryAllowRepository, appOpsRepository, guardController,
            privilegedServiceClient, diagnosticLogRepository, applicationScope,
        )
    }

    val userSettingsRepository: UserSettingsRepository by lazy {
        UserSettingsRepository(this)
    }

    internal val appDetailDisplayCache by lazy {
        AppDetailDisplayCache(
            File(noBackupFilesDir, "app_detail_display_v1.preferences_pb"), applicationScope, Build.FINGERPRINT,
        )
    }

    internal val appDetailPermissionMode: StateFlow<Boolean?> by lazy {
        userSettingsRepository.showRelatedAppPermissions.stateIn(applicationScope, SharingStarted.Eagerly, null)
    }

    /**
     * The frequently used operations, read once for the whole process. A screen
     * that opens again gets the current value at once, so its list is grouped
     * from the first frame instead of moving rows into place each time.
     */
    val favoriteOperationsState: StateFlow<FavoriteSettings?> by lazy {
        userSettingsRepository.settings
            .map { FavoriteSettings(it.favoriteOperations, it.favoriteHintSeen) }
            .distinctUntilChanged()
            .stateIn(applicationScope, SharingStarted.Eagerly, null)
    }

    val permissionTemplateRepository: PermissionTemplateRepository by lazy {
        PermissionTemplateRepository(this)
    }

    val historyPermissionSettingsRepository:
        HistoryPermissionSettingsRepository by lazy {
            HistoryPermissionSettingsRepository(this)
        }

    private val newAppPolicyStateRepository by lazy {
        NewAppPolicyStateRepository(this)
    }

    val newAppPolicyCoordinator by lazy {
        NewAppPolicyCoordinator(
            context = this,
            scope = applicationScope,
            settingsRepository = userSettingsRepository,
            stateRepository = newAppPolicyStateRepository,
            templateRepository = permissionTemplateRepository,
            privilegedServiceClient = privilegedServiceClient,
            diagnosticLog = diagnosticLogRepository,
            appOpsRepository = appOpsRepository,
            pendingGrantCheck = pendingGrantCheck,
            restorableChanges = appOpChangeLog::restorable,
            writeMemory = revokedCompatWriteMemory,
        )
    }

    val historyArchiveRecorder: HistoryArchiveRecorder by lazy {
        HistoryArchiveRecorder(
            scope = applicationScope,
            settingsRepository = userSettingsRepository,
            panelRepository = historyPermissionSettingsRepository,
            historyRepository = AppOpsHistoryRepository(privilegedServiceClient),
            loadInstalledApps = { installedAppsRepository.loadInstalledApps() },
            snapshotStore = historySnapshotStore,
            archiveStore = historyArchiveStore,
            privilegedState = privilegedServiceClient.state,
        )
    }

    val monitorTargetsRepository: MonitorTargetsRepository by lazy {
        MonitorTargetsRepository(this)
    }

    val appBackupService: AppBackupService by lazy {
        AppBackupService(
            templateRepository = permissionTemplateRepository,
            settingsRepository = userSettingsRepository,
            monitorTargetsRepository = monitorTargetsRepository,
            guardRepository = guardRepository,
            appVersion = BuildConfig.VERSION_NAME,
            packageUid = { packageName ->
                runCatching {
                    packageManager.getPackageUid(packageName, PackageManager.PackageInfoFlags.of(0))
                }.getOrNull()
            },
        )
    }

    /** Kept out of backups like the history: it is a record of other apps' accesses. */
    val monitorEventLog: MonitorEventLog by lazy {
        MonitorEventLog(File(noBackupFilesDir, "monitor-events-v1.bin"), applicationScope)
    }

    val appOpsMonitorController: AppOpsMonitorController by lazy {
        AppOpsMonitorController(
            context = this,
            scope = applicationScope,
            installedAppsRepository = installedAppsRepository,
            gateway = privilegedServiceClient,
            targetsRepository = monitorTargetsRepository,
            settingsRepository = userSettingsRepository,
            diagnosticLog = diagnosticLogRepository,
            eventLog = monitorEventLog,
            probeVendorOps = ::probeVendorOps,
            loadOpTable = {
                if (privilegedServiceClient.ensureConnected()) appOpsReadCapabilities.resolve()
            },
        )
    }

    private val monitorRestorer by lazy {
        MonitorRestorer(
            isEnabled = { userSettingsRepository.settings.first().backgroundMonitor },
            isRunning = { appOpsMonitorController.isRunning },
            isAccessReady = PrivilegeAccess::isReady,
            startService = { AppOpsMonitorService.start(this) },
            onRefused = { error ->
                diagnosticLogRepository.info(
                    source = "Monitor",
                    message = "Monitor not restored from the background; tried again when the app is opened. " +
                        "${error::class.java.simpleName}: ${error.message}",
                )
            },
            nowMillis = SystemClock::elapsedRealtime,
        )
    }

    private fun restoreMonitor(waitsForAccess: Boolean = false) {
        applicationScope.launch {
            try {
                monitorRestorer.restore(waitsForAccess)
            } catch (error: IOException) {
                diagnosticLogRepository.error("Monitor", "Unable to read the monitor settings.", error)
            }
        }
    }

    /**
     * The operation that has to be restricted along with [operationName] for
     * [mode] to hold, null where there is none or the app lacks its permission.
     */
    internal suspend fun companionRestriction(
        packageName: String,
        uid: Int,
        userId: Int?,
        operationName: String,
        mode: AppOpMode,
    ): String? {
        val companion = CompanionRestriction.companionOf(operationName, mode) ?: return null
        val permission = AppOpRuntimePermissionCatalog.requiredPermission(companion) ?: return null
        val granted = if (userId == null) {
            packageManager.checkPermission(permission, packageName) == PackageManager.PERMISSION_GRANTED
        } else {
            appOpsRepository.isRuntimePermissionGranted(packageName, uid, permission) == true
        }
        return companion.takeIf { granted }
    }

    fun onAppForeground() {
        privilegedServiceClient.onAppForeground()
        restoreMonitor()
        // An app that was hidden when the saved requests were applied may be back.
        sensorBlocks.replay(onlyMissing = true)
    }

    /** Called when the last screen closes. */
    fun releaseBackendWhenIdle() {
        privilegedServiceClient.releaseWhenIdle(
            inUse = {
                appOpsMonitorController.isRunning ||
                    (guardRepository.mode.first() == GuardMode.REALTIME && guardRepository.rules.first().isNotEmpty()) ||
                    temporaryAllowRepository.entries().isNotEmpty()
            },
            betweenWrites = { action -> appOpsRepository.betweenWrites { action() } },
        )
    }

    /**
     * Whether this device has MIUI private operations the monitor can offer,
     * see [VendorMonitorOps]. [packages] are read first, then this app and a
     * few user apps, which the security center is most likely to have set.
     */
    suspend fun probeVendorOps(packages: Collection<String> = emptyList()): Set<Int> {
        VendorMonitorOps.codes.value?.takeIf { it.isNotEmpty() }?.let { return it }
        val userApps = installedAppsRepository.loadInstalledApps()
            .filterNot { it.isSystemApp }
            .map { it.packageName }
        return VendorMonitorOps.discovery.probe(packages.toList() + packageName + userApps) { target ->
            (appOpsRepository.loadPackageOps(target) as? PackageOpsLoadResult.Success)
                ?.snapshot?.entries?.map { it.name }
        }
    }

    /**
     * Ends what runs with the current mode's privileges, saves [mode] and starts
     * the app again, so every part of it picks the new mode up from the start.
     */
    fun switchWorkingMode(mode: WorkingMode) {
        if (mode == PrivilegeAccess.mode) return
        diagnosticLogRepository.info(
            source = "Application",
            message = "Switching working mode. from=${PrivilegeAccess.mode}, to=$mode",
            tier = DiagnosticLogTier.IMPORTANT,
        )
        runCatching { newAppPolicyCoordinator.endWatcherForModeSwitch() }
        runCatching { privilegedServiceClient.shutDown() }
        WorkingModeStore.write(this, mode)
        // A moment for the unbind transactions to leave before the process ends.
        Handler(Looper.getMainLooper()).postDelayed({
            startActivity(
                Intent.makeRestartActivityTask(ComponentName(this, MainActivity::class.java)),
            )
            Runtime.getRuntime().exit(0)
        }, MODE_SWITCH_RESTART_DELAY_MILLIS)
    }

    override fun onCreate() {
        super.onCreate()
        PrivilegeAccess.init(this)
        if (PrivilegeAccess.mode == WorkingMode.ROOT) RootAccess.start()
        val environment = DiagnosticEnvironmentCollector.collect(this)
        diagnosticLogRepository.info(
            source = "Application",
            message =
                "Process started. app=${environment.appVersionName}" +
                    "(${environment.appVersionCode}), " +
                    "device=${environment.manufacturer} " +
                    "${environment.model}, " +
                    "android=${environment.androidVersion}" +
                    "(API ${environment.apiLevel}), " +
                    "user=${environment.userHandle}, " +
                    "processUid=${environment.processUid}, " +
                    "shizukuManager=${environment.shizukuManagerVersion}, " +
                    "workingMode=${PrivilegeAccess.mode}",
            tier = DiagnosticLogTier.IMPORTANT,
        )
        sensorBlocks.loadSaved()
        PrivilegeAccess.addReadyListener({ sensorBlocks.replay() }, sticky = true)
        PrivilegeAccess.addReadyListener({ restoreMonitor() }, sticky = true)
        // After a reboot a foreground service may only start for a moment, which
        // the root manager's answer can outlast.
        if (PrivilegeAccess.mode == WorkingMode.ROOT) restoreMonitor(waitsForAccess = true)
        newAppPolicyCoordinator.start()
        // Read early, so the first list that groups by it is already grouped.
        favoriteOperationsState
        historyArchiveRecorder.start()
        guardController.start()
        temporaryAllowController.start()
        applicationScope.launch {
            privilegedServiceClient.state
                .filterIsInstance<PrivilegedServiceState.Connected>()
                .collect {
                    // Shizuku can grant access after its binder arrived, which only shows here.
                    sensorBlocks.replay(onlyMissing = true)
                    appOpsReadCapabilities.resolve()
                    // Shizuku access granted while the app is open only shows here.
                    restoreMonitor()
                }
        }
    }

    private companion object {
        const val MODE_SWITCH_RESTART_DELAY_MILLIS = 300L
    }
}
