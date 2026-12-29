package dev.izumi.appopsnext.presentation.permissions

import android.app.Application
import android.content.pm.PackageManager
import android.os.Process
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import dev.izumi.appopsnext.AppOpsNextApplication
import dev.izumi.appopsnext.appops.AdaptiveScopeModeChangeExecutor
import dev.izumi.appopsnext.appops.AdaptiveScopeModeChangeOutcome
import dev.izumi.appopsnext.appops.AppOpRuntimePermissionCatalog
import dev.izumi.appopsnext.appops.CompanionRestriction
import dev.izumi.appopsnext.appops.RevokedCompatRetry
import dev.izumi.appopsnext.appops.command.AppOpMode
import dev.izumi.appopsnext.appops.model.AppOpIdentifier
import dev.izumi.appopsnext.appops.model.AppOpModeChangeResult
import dev.izumi.appopsnext.appops.model.AppOpScope
import dev.izumi.appopsnext.apps.model.InstalledApp
import dev.izumi.appopsnext.guard.GuardWriteTarget
import dev.izumi.appopsnext.presentation.app_detail.AppOpModeChangeRequest
import dev.izumi.appopsnext.presentation.app_detail.AppOpModeChangeUiState
import dev.izumi.appopsnext.presentation.app_detail.DenyFallbackModeChangeExecutor
import dev.izumi.appopsnext.presentation.app_detail.ModeChangeAlternativePolicy
import dev.izumi.appopsnext.presentation.app_detail.temporaryAllowUiState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class PermissionBrowserViewModel(
    application: Application,
) : AndroidViewModel(application) {
    private val app = getApplication<AppOpsNextApplication>()
    private val repository = app.appOpsRepository
    private val executor = AdaptiveScopeModeChangeExecutor(
        writeMemory = app.revokedCompatWriteMemory,
        permissionGrant = repository::isRuntimePermissionGranted,
        packagesForUid = ::packagesForUid,
    )
    private val mutableState = MutableStateFlow(PermissionBrowserState())
    val state = mutableState.asStateFlow()
    private val mutableChange =
        MutableStateFlow<AppOpModeChangeUiState>(AppOpModeChangeUiState.Idle)
    val change = mutableChange.asStateFlow()
    private var loadJob: Job? = null
    private var pendingApp: InstalledApp? = null

    init {
        viewModelScope.launch {
            merge(app.guardController.restores, app.temporaryAllowController.restores).collect { refresh() }
        }
    }

    fun select(operation: String?) {
        if (mutableChange.value is AppOpModeChangeUiState.Applying) return
        loadJob?.cancel()
        mutableState.value = PermissionBrowserState(operation = operation)
        dismiss()
        if (operation != null) refresh()
    }

    fun refresh() {
        val operation = mutableState.value.operation ?: return
        val writtenOperation = AppOpRuntimePermissionCatalog.writableOperation(operation)
        loadJob?.cancel()
        mutableState.value = mutableState.value.copy(loading = true, failed = false)
        loadJob = viewModelScope.launch {
            try {
                val states = withContext(Dispatchers.IO) {
                    repository.loadOpStates(
                        operationName = writtenOperation,
                        userId = app.userAppsRepository.selectedUserId.value
                            ?: app.userAppsRepository.currentUserId,
                        uids = loadedApps().map { it.uid },
                    )
                }
                mutableState.value = PermissionBrowserState(
                    operation = operation,
                    states = states,
                    runtimeGrants = readRuntimeGrants(writtenOperation),
                )
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                app.diagnosticLogRepository.error(
                    source = "PermissionBrowser",
                    message = "Unable to load $operation",
                    error = error,
                )
                mutableState.value = PermissionBrowserState(
                    operation = operation,
                    failed = true,
                )
            }
        }
    }

    fun request(appRow: InstalledApp, mode: AppOpMode) {
        if (mutableChange.value !is AppOpModeChangeUiState.Idle) return
        val current = mutableState.value
        if (current.loading || current.failed) return
        val operation = current.operation ?: return
        val writtenOperation = AppOpRuntimePermissionCatalog.writableOperation(operation)
        val effective = current.states?.effective(appRow.uid, appRow.packageName) ?: return
        val originalMode = effective.mode ?: return
        if (originalMode == mode) return
        viewModelScope.launch {
            val alsoRestricts = app.companionRestriction(
                appRow.packageName, appRow.uid, appRow.userId, writtenOperation, mode,
            )
            if (mutableChange.value !is AppOpModeChangeUiState.Idle || mutableState.value.operation != operation) {
                return@launch
            }
            pendingApp = appRow
            mutableChange.value = AppOpModeChangeUiState.Confirming(
                AppOpModeChangeRequest(
                    packageName = appRow.packageName,
                    appLabel = appRow.label,
                    operationName = writtenOperation,
                    scope = effective.scope,
                    originalMode = originalMode,
                    requestedMode = mode,
                    affectedPackages = affectedPackages(appRow, effective.scope),
                    runtimePermissionDenied = appRow.userId == null &&
                        isRuntimePermissionDenied(appRow, writtenOperation),
                    userId = appRow.userId,
                    controlledOperation = operation.takeIf { it != writtenOperation },
                    alsoRestricts = alsoRestricts,
                ),
            )
        }
    }

    fun confirm(guard: Boolean = false, temporary: Boolean = false) {
        val request =
            (mutableChange.value as? AppOpModeChangeUiState.Confirming)?.request
                ?: return
        val target = pendingApp ?: return
        if (temporary && !request.canAllowTemporarily) return
        mutableChange.value = AppOpModeChangeUiState.Applying(request)
        viewModelScope.launch {
            val writeTarget = GuardWriteTarget(request.packageName, target.uid, request.operationName)
            if (temporary) {
                val result = app.temporaryAllowController.allow(writeTarget, request.scope, request.originalMode)
                mutableChange.value = result.temporaryAllowUiState(request)
                refresh()
                return@launch
            }
            val operation = AppOpIdentifier(
                stableName = request.operationName,
                shellName = request.operationName,
            )
            var appliedScope = request.scope
            var permissionFlagApplied = false
            var restrictionBlocked = false
            var companion: CompanionRestriction? = null
            val guardController = app.guardController
            val guardTarget = writeTarget.takeIf { target.userId == null }
            val outcome = guardController.withUserWrites(
                listOfNotNull(
                    guardTarget,
                    request.alsoRestricts?.takeIf { guardTarget != null }
                        ?.let { GuardWriteTarget(request.packageName, target.uid, it) },
                ),
            ) {
                repository.withWriteTransaction { transaction ->
                    companion = request.alsoRestricts?.let {
                        CompanionRestriction.of(
                            it, request.packageName, target.uid, target.userId, executor, repository, transaction,
                        )
                    }
                    DenyFallbackModeChangeExecutor { mode ->
                        val writeOperation: suspend () -> AdaptiveScopeModeChangeOutcome = {
                            executor.execute(
                                packageName = target.packageName,
                                uid = target.uid,
                                preferredScope = request.scope,
                                requestedMode = mode,
                                readMode = { scope ->
                                    repository.readMode(
                                        packageName = target.packageName,
                                        operation = operation,
                                        scope = scope,
                                        userId = target.userId,
                                        uid = target.uid,
                                    )
                                },
                                revokedCompatRetry = RevokedCompatRetry(
                                    operationName = request.operationName,
                                ) { permission ->
                                    transaction.applyRevokedCompat(
                                        packageName = target.packageName,
                                        uid = target.uid,
                                        operation = operation,
                                        permissionName = permission,
                                        requestedMode = mode,
                                        userId = target.userId,
                                    )
                                },
                            ) { scope ->
                                if (scope == request.scope) {
                                    transaction.changeMode(
                                        packageName = target.packageName,
                                        operation = operation,
                                        scope = scope,
                                        expectedOriginalMode = request.originalMode,
                                        requestedMode = mode,
                                        userId = target.userId,
                                    )
                                } else {
                                    transaction.applyMode(
                                        packageName = target.packageName,
                                        operation = operation,
                                        scope = scope,
                                        requestedMode = mode,
                                        userId = target.userId,
                                    )
                                }
                            }
                        }
                        val scopeOutcome = companion?.around(mode, request.scope, writeOperation)
                            ?: writeOperation()
                        appliedScope = scopeOutcome.appliedScope
                        permissionFlagApplied = scopeOutcome.permissionFlagApplied
                        restrictionBlocked = scopeOutcome.restrictionBlocked
                        scopeOutcome.result
                    }.execute(request.requestedMode)
                }.also { outcome ->
                    val success = outcome.result as? AppOpModeChangeResult.Success
                    val along = companion?.applied
                    val alongResult = along?.result as? AppOpModeChangeResult.Success
                    // First, as it has to be restored first as well.
                    if (guardTarget != null && request.alsoRestricts != null && alongResult != null) {
                        guardController.onUserChange(
                            packageName = request.packageName,
                            uid = target.uid,
                            operationName = request.alsoRestricts,
                            scope = along.appliedScope,
                            mode = alongResult.appliedMode,
                            guard = guard,
                        )
                    }
                    if (guardTarget != null && success != null) {
                        guardController.onUserChange(
                            packageName = request.packageName,
                            uid = target.uid,
                            operationName = request.operationName,
                            scope = appliedScope,
                            mode = success.appliedMode,
                            guard = guard,
                        )
                    }
                }
            }
            val resolvedRequest = request.copy(
                operationName = request.alsoRestricts?.takeIf { companion?.failed == true } ?: request.operationName,
                scope = appliedScope,
                affectedPackages = affectedPackages(target, appliedScope),
            )
            val settings = app.userSettingsRepository.settings.first()
            mutableChange.value = when (val result = outcome.result) {
                is AppOpModeChangeResult.Success -> when {
                    permissionFlagApplied &&
                        result.appliedMode == AppOpMode.IGNORE &&
                        !settings.suppressPermissionFlagNotice ->
                        AppOpModeChangeUiState.PermissionFlagApplied(
                            request = resolvedRequest,
                            denyFallbackAttempted = outcome.denyFallbackAttempted,
                        )
                    outcome.denyFallbackAttempted && !settings.suppressDenyFallbackNotice ->
                        AppOpModeChangeUiState.DenyFallbackApplied(resolvedRequest)
                    else -> AppOpModeChangeUiState.Idle
                }
                is AppOpModeChangeResult.Failure -> AppOpModeChangeUiState.Failure(
                    request = resolvedRequest,
                    result = result,
                    denyFallbackAttempted = outcome.denyFallbackAttempted,
                    runtimePermissionManaged = restrictionBlocked,
                )
            }
            refresh()
        }
    }

    fun dismiss() {
        if (mutableChange.value !is AppOpModeChangeUiState.Applying) {
            mutableChange.value = AppOpModeChangeUiState.Idle
        }
    }

    fun requestForeground() {
        val failure = mutableChange.value as? AppOpModeChangeUiState.Failure ?: return
        if (
            !ModeChangeAlternativePolicy.canTryForeground(
                request = failure.request,
                result = failure.result,
            )
        ) {
            return
        }
        mutableChange.value = AppOpModeChangeUiState.Confirming(
            failure.request.copy(requestedMode = AppOpMode.FOREGROUND, alsoRestricts = null),
        )
    }

    fun dismissFlagNotice(suppress: Boolean) {
        dismiss()
        if (suppress) {
            viewModelScope.launch {
                app.userSettingsRepository.setPermissionFlagNoticeSuppressed(true)
            }
        }
    }

    fun dismissDenyNotice(suppress: Boolean) {
        dismiss()
        if (suppress) {
            viewModelScope.launch {
                app.userSettingsRepository.setDenyFallbackNoticeSuppressed(true)
            }
        }
    }

    private fun packagesForUid(uid: Int): List<String> =
        app.userAppsRepository.packagesForUid(uid)

    /** The apps of the user on screen, which is also what the screen lists. */
    private suspend fun loadedApps(): List<InstalledApp> {
        val userId = app.userAppsRepository.selectedUserId.value
        return if (userId == null) {
            app.installedAppsRepository.loadInstalledApps()
        } else {
            app.userAppsRepository.loadApps(userId)
        }
    }

    private fun affectedPackages(target: InstalledApp, scope: AppOpScope): List<String> =
        if (scope == AppOpScope.UID) packagesForUid(target.uid)
        else listOf(target.packageName)

    private fun isRuntimePermissionDenied(target: InstalledApp, operation: String): Boolean {
        val permission = AppOpRuntimePermissionCatalog.requiredPermission(operation) ?: return false
        return app.packageManager.checkPermission(permission, target.packageName) !=
            PackageManager.PERMISSION_GRANTED
    }

    private suspend fun readRuntimeGrants(operation: String): Map<String, Boolean> =
        withContext(Dispatchers.IO) {
            // Grants are read from the current user's package manager only.
            if (app.userAppsRepository.selectedUserId.value != null) {
                return@withContext emptyMap()
            }
            val permission = AppOpRuntimePermissionCatalog.requiredPermission(operation)
                ?: return@withContext emptyMap()
            // PackageManager reads do not issue one AppOps shell command per app.
            val installed = app.installedAppsRepository.loadInstalledApps()
            buildMap {
                installed.forEach { target ->
                    try {
                        put(target.packageName, app.packageManager.checkPermission(
                            permission, target.packageName,
                        ) == PackageManager.PERMISSION_GRANTED)
                    } catch (_: RuntimeException) {
                        // An unavailable grant must not be presented as denied.
                    }
                }
            }
        }
}
