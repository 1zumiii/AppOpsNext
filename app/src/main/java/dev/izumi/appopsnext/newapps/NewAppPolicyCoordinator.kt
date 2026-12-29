package dev.izumi.appopsnext.newapps

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import dev.izumi.appopsnext.appops.AdaptiveScopeModeChangeExecutor
import dev.izumi.appopsnext.appops.AppOpsRepository
import dev.izumi.appopsnext.appops.changes.AppOpChangeRecord
import dev.izumi.appopsnext.appops.PendingGrantCheck
import dev.izumi.appopsnext.appops.RevokedCompatRetry
import dev.izumi.appopsnext.appops.RevokedCompatWriteMemory
import dev.izumi.appopsnext.appops.model.AppOpIdentifier
import dev.izumi.appopsnext.appops.model.AppOpNames
import dev.izumi.appopsnext.batch.BatchAppOpsExecutor
import dev.izumi.appopsnext.batch.model.BatchOperationReport
import dev.izumi.appopsnext.newapps.model.InstalledPackageFingerprint
import dev.izumi.appopsnext.diagnostics.DiagnosticLogRepository
import dev.izumi.appopsnext.newapps.model.InstalledPackageRecord
import dev.izumi.appopsnext.settings.UserSettingsRepository
import dev.izumi.appopsnext.shizuku.PrivilegedServiceClient
import dev.izumi.appopsnext.shizuku.model.PrivilegedServiceState
import dev.izumi.appopsnext.templates.NewAppPolicyTemplate
import dev.izumi.appopsnext.templates.PermissionTemplateRepository
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

class NewAppPolicyCoordinator(
    private val context: Context,
    private val scope: CoroutineScope,
    private val settingsRepository: UserSettingsRepository,
    private val stateRepository: NewAppPolicyStateRepository,
    private val templateRepository: PermissionTemplateRepository,
    private val privilegedServiceClient: PrivilegedServiceClient,
    private val diagnosticLog: DiagnosticLogRepository,
    private val appOpsRepository: AppOpsRepository,
    private val pendingGrantCheck: PendingGrantCheck,
    /** The settings a package had in an earlier installation, by package name and install time. */
    private val restorableChanges: suspend (String, Long) -> List<AppOpChangeRecord>,
    writeMemory: RevokedCompatWriteMemory = RevokedCompatWriteMemory(),
    private val scanner: InstalledPackageScanner =
        InstalledPackageScanner(context),
    private val notifier: NewAppPolicyNotifier =
        NewAppPolicyNotifier(context),
    private val watcher: NewAppWatcherClient =
        NewAppWatcherClient(context, diagnosticLog),
) {
    private val workMutex = Mutex()
    private val adaptiveScopeExecutor = AdaptiveScopeModeChangeExecutor(
        writeMemory = writeMemory,
        permissionGrant = appOpsRepository::isRuntimePermissionGranted,
    ) { uid ->
        context.packageManager.getPackagesForUid(uid)?.toList().orEmpty()
    }
    private val executor = BatchAppOpsExecutor(
        connectionLosses = { privilegedServiceClient.lossCount },
    ) { target ->
        val operation = AppOpIdentifier(
            stableName = target.stableOperationName,
            shellName = AppOpNames.shellName(target.stableOperationName),
        )
        val outcome = appOpsRepository.withWriteTransaction { transaction ->
            adaptiveScopeExecutor.execute(
                packageName = target.packageName,
                uid = target.uid,
                preferredScope = target.preferredScope,
                requestedMode = target.requestedMode,
                readMode = { scope ->
                    appOpsRepository.readMode(
                        packageName = target.packageName,
                        operation = operation,
                        scope = scope,
                        uid = target.uid,
                    )
                },
                revokedCompatRetry = RevokedCompatRetry(
                    operationName = target.stableOperationName,
                ) { permissionName ->
                    transaction.applyRevokedCompat(
                        packageName = target.packageName,
                        uid = target.uid,
                        operation = operation,
                        permissionName = permissionName,
                        requestedMode = target.requestedMode,
                    )
                },
            ) { scope ->
                transaction.applyMode(
                    packageName = target.packageName,
                    operation = operation,
                    scope = scope,
                    requestedMode = target.requestedMode,
                )
            }
        }
        val failure = NewAppRuleLog.failureLine(target, outcome)
        if (failure != null) {
            diagnosticLog.warning(source = LOG_SOURCE, message = failure)
        } else {
            NewAppRuleLog.appliedEntry(target, outcome)?.let(appliedRules::add)
        }
        pendingGrantCheck.annotate(
            outcome.result, target.packageName, target.uid, target.stableOperationName,
        )
    }

    /**
     * The rules that worked for the package being processed, for its summary
     * line. Only touched under [workMutex], which runs one package at a time.
     */
    private val appliedRules = mutableListOf<String>()
    private var started = false

    private val packageAddedReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (
                intent?.action != Intent.ACTION_PACKAGE_ADDED ||
                intent.getBooleanExtra(Intent.EXTRA_REPLACING, false)
            ) {
                return
            }
            val packageName = intent.data?.schemeSpecificPart ?: return
            scope.launch {
                delay(NEW_PACKAGE_SETTLE_DELAY_MS)
                runSafely("package_added:$packageName") {
                    reconcileAndProcess("package_added:$packageName")
                }
            }
        }
    }

    fun start() {
        if (started) return
        started = true
        runCatching {
            context.registerReceiver(
                packageAddedReceiver,
                IntentFilter(Intent.ACTION_PACKAGE_ADDED).apply {
                    addDataScheme("package")
                },
                Context.RECEIVER_EXPORTED,
            )
        }.onFailure { error ->
            diagnosticLog.error(
                source = LOG_SOURCE,
                message =
                    "Unable to register the live package-added receiver. " +
                        "Foreground reconciliation remains available.",
                error = error,
            )
        }
        scope.launch {
            settingsRepository.settings
                .map { it.watchesNewApps }
                .distinctUntilChanged()
                .collect { enabled ->
                    schedulePeriodicCheck(enabled)
                    runSafely("setting_changed") {
                        workMutex.withLock {
                            if (enabled) {
                                reconcileAndProcessLocked("setting_enabled")
                            } else {
                                stateRepository.reset()
                            }
                        }
                    }
                }
        }
        scope.launch {
            settingsRepository.settings
                .map { it.watchesNewApps && it.instantNewAppRules }
                .distinctUntilChanged()
                .collect(watcher::setWanted)
        }
        scope.launch {
            privilegedServiceClient.state
                .filterIsInstance<PrivilegedServiceState.Connected>()
                .collect {
                    watcher.bindIfMissing()
                    runSafely("backend_connected") {
                        processPendingIfEnabled()
                    }
                }
        }
    }

    fun onAppForeground() {
        scope.launch {
            runSafely("app_foreground") {
                reconcileAndProcess("app_foreground")
            }
        }
    }

    /** The periodic check of [NewAppWorker], which also covers installs while the process was not running. */
    suspend fun runPeriodicCheck() {
        runSafely("periodic") {
            reconcileAndProcess("periodic")
        }
    }

    private fun schedulePeriodicCheck(enabled: Boolean) {
        val workManager = WorkManager.getInstance(context)
        if (enabled) {
            workManager.enqueueUniquePeriodicWork(
                WORK_NAME,
                ExistingPeriodicWorkPolicy.KEEP,
                PeriodicWorkRequestBuilder<NewAppWorker>(PERIODIC_CHECK_MINUTES, TimeUnit.MINUTES).build(),
            )
        } else {
            workManager.cancelUniqueWork(WORK_NAME)
        }
    }

    private suspend fun reconcileAndProcess(reason: String) {
        if (!isEnabled()) return
        workMutex.withLock {
            reconcileAndProcessLocked(reason)
        }
    }

    private suspend fun reconcileAndProcessLocked(reason: String) {
        val installedApps = scanner.scanUserApps()
        val (hidden, visible) = installedApps.partition { it.isHidden }
        val result = stateRepository.reconcile(
            installed = visible.map { it.fingerprint },
            hidden = hidden.map { it.fingerprint },
        )
        if (result.initializedBaseline) {
            diagnosticLog.info(
                source = LOG_SOURCE,
                message =
                    "Initialized new-app baseline. " +
                        "count=${installedApps.size}, reason=$reason",
            )
        }
        if (result.detected.isNotEmpty()) {
            val detectedPackages = result.detected.joinToString { item ->
                item.packageName
            }
            diagnosticLog.info(
                source = LOG_SOURCE,
                message =
                    "Detected new user apps. count=${result.detected.size}, " +
                        "packages=$detectedPackages, " +
                        "reason=$reason",
            )
        }
        processPendingLocked(installedApps)
    }

    private suspend fun processPendingIfEnabled() {
        if (!isEnabled()) return
        workMutex.withLock {
            processPendingLocked(scanner.scanUserApps())
        }
    }

    private suspend fun processPendingLocked(
        installedApps: List<InstalledPackageRecord>,
    ) {
        // A hidden app keeps waiting until it is shown again.
        val hidden = installedApps.filter { it.isHidden }.mapTo(HashSet()) { it.fingerprint }
        val pending = stateRepository.pending().filterNot { it in hidden }
        if (pending.isEmpty()) return
        // Installs seen from the background connect the backend themselves,
        // so the rules do not wait for the app to be opened.
        if (!privilegedServiceClient.ensureConnected()) {
            diagnosticLog.info(
                source = LOG_SOURCE,
                message = "New-app rules wait for the backend. pending=${pending.size}",
            )
            return
        }
        val appsByFingerprint = installedApps.associateBy { it.fingerprint }
        val template = templateRepository.templates.first().first {
            NewAppPolicyTemplate.isBuiltIn(it.id)
        }

        for (fingerprint in pending) {
            if (!isEnabled()) return
            val app = appsByFingerprint[fingerprint]
            if (app == null) {
                diagnosticLog.warning(
                    source = LOG_SOURCE,
                    message =
                        "Skipping pending package because it is no longer " +
                            "installed. package=${fingerprint.packageName}",
                )
                stateRepository.markProcessed(fingerprint)
                continue
            }
            val settings = settingsRepository.settings.first()
            // An app installed again gets what it had, which was chosen for it,
            // and not the template, which is a guess for apps never seen.
            val restorable = if (settings.restoreOnReinstall) {
                restorableChanges(fingerprint.packageName, fingerprint.firstInstallTimeMillis)
            } else {
                emptyList()
            }
            val targets = when {
                restorable.isNotEmpty() -> NewAppPolicyTargetFactory.restore(app, restorable)
                settings.autoApplyNewAppTemplate -> NewAppPolicyTargetFactory.create(app, template)
                else -> emptyList()
            }
            if (targets.isEmpty()) {
                diagnosticLog.info(
                    source = LOG_SOURCE,
                    message =
                        "Nothing to apply to the new app. " +
                            "package=${fingerprint.packageName}",
                )
                stateRepository.markProcessed(fingerprint)
                continue
            }

            val previous = stateRepository.progress(fingerprint)
            appliedRules.clear()
            val results = NewAppPolicyRuleRunner(
                apply = { target ->
                    executor.execute(
                        title = NewAppPolicyTemplate.INTERNAL_NAME,
                        targets = listOf(target),
                    ).results.single().result
                },
                save = stateRepository::recordProgress,
                canContinue = {
                    isEnabled() && privilegedServiceClient.state.value is PrivilegedServiceState.Connected
                },
            ).run(fingerprint, targets, previous)
            val complete = targets.all { target ->
                results[target.stableOperationName]?.retryable == false
            }
            val report = BatchOperationReport(app.label, targets.mapNotNull { results[it.stableOperationName]?.item })
            if (complete) stateRepository.markProcessed(fingerprint)
            // A rule that keeps waiting is retried by every periodic check. Only a
            // run that changed an outcome is worth another heads-up notification.
            val outcomeChanged = previous.associate { it.item.target.stableOperationName to it.item.result } !=
                results.mapValues { it.value.item.result }
            if (report.results.isNotEmpty() && outcomeChanged) {
                notifier.notifyCompleted(
                    packageName = fingerprint.packageName,
                    firstInstallTimeMillis = fingerprint.firstInstallTimeMillis,
                    appLabel = app.label,
                    successCount = report.successCount,
                    failureCount = report.failureCount,
                    awaitingGrantCount = report.awaitingGrantCount,
                    pendingCount = targets.count { target ->
                        results[target.stableOperationName]?.retryable != false
                    },
                )
            }
            diagnosticLog.info(
                source = LOG_SOURCE,
                message = NewAppRuleLog.progressLine(
                    packageName = fingerprint.packageName,
                    restored = restorable.isNotEmpty(),
                    successCount = report.successCount,
                    failureCount = report.failureCount,
                    complete = complete,
                    applied = appliedRules.toList(),
                ),
            )

        }
    }

    private suspend fun isEnabled(): Boolean =
        settingsRepository.settings.first().watchesNewApps

    private suspend fun runSafely(
        reason: String,
        action: suspend () -> Unit,
    ) {
        try {
            action()
        } catch (error: CancellationException) {
            throw error
        } catch (error: Throwable) {
            diagnosticLog.error(
                source = LOG_SOURCE,
                message = "New-app policy work failed. reason=$reason",
                error = error,
            )
        }
    }

    /** See [NewAppWatcherClient.settling]. */
    val watcherSettling: StateFlow<Boolean> get() = watcher.settling

    /** Ends the install watcher of the current working mode, before the app switches to another. */
    fun endWatcherForModeSwitch() = watcher.endForModeSwitch()

    /** See [NewAppPolicyStateRepository.results]. */
    val results: Flow<List<NewAppResult>> get() = stateRepository.results

    /** See [NewAppPolicyStateRepository.clearResults]. */
    suspend fun clearResults() {
        // A notification left behind would open a result that no longer exists.
        // One notification stands for a package, so a package still waiting keeps it.
        val cleared = stateRepository.clearResults().map { it.packageName }.toSet()
        val waiting = stateRepository.pending().map { it.packageName }.toSet()
        (cleared - waiting).forEach(notifier::cancel)
    }

    suspend fun reportFor(packageName: String, installedAt: Long): BatchOperationReport? {
        val records = stateRepository.progress(InstalledPackageFingerprint(packageName, installedAt))
        if (records.isEmpty()) return null
        return BatchOperationReport(records.first().item.target.appLabel, records.map { it.item })
    }

    private companion object {
        const val LOG_SOURCE = "NewAppPolicy"
        const val NEW_PACKAGE_SETTLE_DELAY_MS = 2_000L
        const val WORK_NAME = "new_app_periodic_check"

        /** The shortest interval WorkManager allows; a scan of installed packages costs little. */
        const val PERIODIC_CHECK_MINUTES = 15L
    }
}
