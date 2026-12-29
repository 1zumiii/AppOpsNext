package dev.izumi.appopsnext.presentation.app_detail

import android.app.Application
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
import dev.izumi.appopsnext.appops.model.AppOpsRestorationStatus
import dev.izumi.appopsnext.appops.model.PackageOpsLoadResult
import dev.izumi.appopsnext.apps.model.InstalledApp
import dev.izumi.appopsnext.guard.GuardWriteTarget
import dev.izumi.appopsnext.shizuku.model.PrivilegedServiceState
import dev.izumi.appopsnext.temporary.TemporaryAllowResult
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

class AppDetailViewModel(
    application: Application,
) : AndroidViewModel(application) {
    private val privilegedServiceClient =
        getApplication<AppOpsNextApplication>().privilegedServiceClient
    private val userSettingsRepository =
        getApplication<AppOpsNextApplication>().userSettingsRepository
    private val appContext = getApplication<AppOpsNextApplication>()
    private val repository = appContext.appOpsRepository
    private val adaptiveScopeExecutor =
        AdaptiveScopeModeChangeExecutor(
            writeMemory = getApplication<AppOpsNextApplication>().revokedCompatWriteMemory,
            permissionGrant = repository::isRuntimePermissionGranted,
            packagesForUid = ::packagesForUid,
        )
    private val selectedApp = MutableStateFlow<InstalledApp?>(null)
    private val mutableUiState =
        MutableStateFlow<AppDetailUiState>(AppDetailUiState.Idle)
    val uiState: StateFlow<AppDetailUiState> = mutableUiState.asStateFlow()
    private val mutableModeChangeState =
        MutableStateFlow<AppOpModeChangeUiState>(AppOpModeChangeUiState.Idle)
    val modeChangeState: StateFlow<AppOpModeChangeUiState> =
        mutableModeChangeState.asStateFlow()
    private val mutableSearchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = mutableSearchQuery.asStateFlow()
    private var loadJob: Job? = null
    private var modeChangeJob: Job? = null
    private var permissionCheckJob: Job? = null

    init {
        viewModelScope.launch {
            privilegedServiceClient.state.collectLatest {
                loadSelectedApp()
            }
        }
        viewModelScope.launch {
            merge(appContext.guardController.restores, appContext.temporaryAllowController.restores)
                .collect { refreshIfReady() }
        }
    }

    fun selectApp(app: InstalledApp) {
        if (selectedApp.value == app && uiState.value is AppDetailUiState.Ready) {
            return
        }
        if (selectedApp.value != app) {
            modeChangeJob?.cancel()
            mutableModeChangeState.value = AppOpModeChangeUiState.Idle
            mutableSearchQuery.value = ""
        }
        selectedApp.value = app
        loadSelectedApp()
    }

    fun refresh() {
        loadSelectedApp()
    }

    fun refreshIfReady() {
        if (
            selectedApp.value != null &&
            privilegedServiceClient.state.value is
                PrivilegedServiceState.Connected
        ) {
            loadSelectedApp(quiet = true)
        }
    }

    fun requestModeChange(
        operationName: String,
        scope: AppOpScope,
        originalMode: AppOpMode,
        requestedMode: AppOpMode,
    ) {
        val app = selectedApp.value ?: return
        if (originalMode == requestedMode) return
        if (mutableModeChangeState.value is AppOpModeChangeUiState.Applying) return
        val writtenOperation = AppOpRuntimePermissionCatalog.writableOperation(operationName)

        fun confirm(runtimePermissionDenied: Boolean, alsoRestricts: String?) {
            mutableModeChangeState.value = AppOpModeChangeUiState.Confirming(
                AppOpModeChangeRequest(
                    packageName = app.packageName,
                    appLabel = app.label,
                    operationName = writtenOperation,
                    scope = scope,
                    originalMode = originalMode,
                    requestedMode = requestedMode,
                    affectedPackages = affectedPackages(app, scope),
                    runtimePermissionDenied = runtimePermissionDenied,
                    userId = app.userId,
                    controlledOperation = operationName.takeIf { it != writtenOperation },
                    alsoRestricts = alsoRestricts,
                ),
            )
        }
        permissionCheckJob?.cancel()
        permissionCheckJob = viewModelScope.launch {
            // Another user's grants are not visible to this app's package manager.
            val denied = if (app.userId == null) {
                isRuntimePermissionDenied(app.packageName, writtenOperation)
            } else {
                isRuntimePermissionDeniedForUser(app, writtenOperation)
            }
            val alsoRestricts = appContext.companionRestriction(
                app.packageName, app.uid, app.userId, writtenOperation, requestedMode,
            )
            if (selectedApp.value == app &&
                mutableModeChangeState.value !is AppOpModeChangeUiState.Applying
            ) {
                confirm(denied, alsoRestricts)
            }
        }
    }

    /** False when the grant cannot be read, so an unknown state shows no notice. */
    private suspend fun isRuntimePermissionDeniedForUser(
        app: InstalledApp,
        operationName: String,
    ): Boolean {
        val permission = AppOpRuntimePermissionCatalog.requiredPermission(operationName)
            ?: return false
        return repository.isRuntimePermissionGranted(app.packageName, app.uid, permission) == false
    }

    fun updateSearchQuery(query: String) {
        mutableSearchQuery.value = query
    }

    fun confirmModeChange(guard: Boolean = false, temporary: Boolean = false) {
        val request =
            (mutableModeChangeState.value as? AppOpModeChangeUiState.Confirming)
                ?.request
                ?: return
        if (selectedApp.value?.packageName != request.packageName) return
        if (temporary && !request.canAllowTemporarily) return

        mutableModeChangeState.value = AppOpModeChangeUiState.Applying(request)
        modeChangeJob = viewModelScope.launch {
            val app = selectedApp.value
                ?.takeIf { it.packageName == request.packageName }
                ?: return@launch
            val writeTarget = GuardWriteTarget(request.packageName, app.uid, request.operationName)
            if (temporary) {
                val result = appContext.temporaryAllowController.allow(writeTarget, request.scope, request.originalMode)
                if (result is TemporaryAllowResult.Write) updateDisplayedMode(request.copy(scope = result.scope), result.result)
                mutableModeChangeState.value = result.temporaryAllowUiState(request)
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
            val guardController = appContext.guardController
            val guardTarget = writeTarget.takeIf { app.userId == null }
            val outcome = guardController.withUserWrites(
                listOfNotNull(
                    guardTarget,
                    request.alsoRestricts?.takeIf { guardTarget != null }
                        ?.let { GuardWriteTarget(request.packageName, app.uid, it) },
                ),
            ) {
                repository.withWriteTransaction { transaction ->
                    companion = request.alsoRestricts?.let {
                        CompanionRestriction.of(
                            it, request.packageName, app.uid, app.userId, adaptiveScopeExecutor, repository, transaction,
                        )
                    }
                    DenyFallbackModeChangeExecutor {
                            requestedMode ->
                        val writeOperation: suspend () -> AdaptiveScopeModeChangeOutcome = {
                            adaptiveScopeExecutor.execute(
                                packageName = request.packageName,
                                uid = app.uid,
                                preferredScope = request.scope,
                                requestedMode = requestedMode,
                                readMode = { scope ->
                                    repository.readMode(
                                        packageName = request.packageName,
                                        operation = operation,
                                        scope = scope,
                                        userId = app.userId,
                                        uid = app.uid,
                                    )
                                },
                                revokedCompatRetry = RevokedCompatRetry(
                                    operationName = request.operationName,
                                ) { permissionName ->
                                    transaction.applyRevokedCompat(
                                        packageName = request.packageName,
                                        uid = app.uid,
                                        operation = operation,
                                        permissionName = permissionName,
                                        requestedMode = requestedMode,
                                        userId = app.userId,
                                    )
                                },
                            ) { scope ->
                                if (scope == request.scope) {
                                    transaction.changeMode(
                                        packageName = request.packageName,
                                        operation = operation,
                                        scope = scope,
                                        expectedOriginalMode = request.originalMode,
                                        requestedMode = requestedMode,
                                        userId = app.userId,
                                    )
                                } else {
                                    transaction.applyMode(
                                        packageName = request.packageName,
                                        operation = operation,
                                        scope = scope,
                                        requestedMode = requestedMode,
                                        userId = app.userId,
                                    )
                                }
                            }
                        }
                        val scopeOutcome = companion?.around(requestedMode, request.scope, writeOperation)
                            ?: writeOperation()
                        permissionFlagApplied = scopeOutcome.permissionFlagApplied
                        restrictionBlocked = scopeOutcome.restrictionBlocked
                        appliedScope = scopeOutcome.appliedScope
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
                            uid = app.uid,
                            operationName = request.alsoRestricts,
                            scope = along.appliedScope,
                            mode = alongResult.appliedMode,
                            guard = guard,
                        )
                    }
                    if (guardTarget != null && success != null) {
                        guardController.onUserChange(
                            packageName = request.packageName,
                            uid = app.uid,
                            operationName = request.operationName,
                            scope = appliedScope,
                            mode = success.appliedMode,
                            guard = guard,
                        )
                    }
                }
            }
            val result = outcome.result
            val resolvedRequest = request.copy(
                operationName = request.alsoRestricts?.takeIf { companion?.failed == true } ?: request.operationName,
                scope = appliedScope,
                affectedPackages = affectedPackages(app, appliedScope),
            )

            val along = companion?.applied
            if (along != null && request.alsoRestricts != null) {
                updateDisplayedMode(
                    request.copy(operationName = request.alsoRestricts, scope = along.appliedScope), along.result,
                )
            }
            updateDisplayedMode(resolvedRequest, result)
            mutableModeChangeState.value = when (result) {
                is AppOpModeChangeResult.Success -> {
                    val settings = userSettingsRepository.settings.first()
                    val shouldShowFlagNotice =
                        permissionFlagApplied &&
                            result.appliedMode == AppOpMode.IGNORE &&
                            !settings.suppressPermissionFlagNotice
                    val shouldShowFallbackNotice =
                        outcome.denyFallbackAttempted &&
                            !settings.suppressDenyFallbackNotice
                    if (shouldShowFlagNotice) {
                        AppOpModeChangeUiState.PermissionFlagApplied(
                            request = resolvedRequest,
                            denyFallbackAttempted =
                                outcome.denyFallbackAttempted,
                        )
                    } else if (shouldShowFallbackNotice) {
                        AppOpModeChangeUiState.DenyFallbackApplied(
                            resolvedRequest,
                        )
                    } else {
                        AppOpModeChangeUiState.Idle
                    }
                }

                is AppOpModeChangeResult.Failure ->
                    AppOpModeChangeUiState.Failure(
                        request = resolvedRequest,
                        result = result,
                        denyFallbackAttempted =
                            outcome.denyFallbackAttempted,
                        runtimePermissionManaged = restrictionBlocked,
                    )
            }
        }
    }

    fun dismissDenyFallbackNotice(dontShowAgain: Boolean) {
        if (
            mutableModeChangeState.value
            !is AppOpModeChangeUiState.DenyFallbackApplied
        ) {
            return
        }
        mutableModeChangeState.value = AppOpModeChangeUiState.Idle
        if (dontShowAgain) {
            viewModelScope.launch {
                userSettingsRepository
                    .setDenyFallbackNoticeSuppressed(true)
            }
        }
    }

    fun dismissPermissionFlagNotice(dontShowAgain: Boolean) {
        if (
            mutableModeChangeState.value
            !is AppOpModeChangeUiState.PermissionFlagApplied
        ) {
            return
        }
        mutableModeChangeState.value = AppOpModeChangeUiState.Idle
        if (dontShowAgain) {
            viewModelScope.launch {
                userSettingsRepository
                    .setPermissionFlagNoticeSuppressed(true)
            }
        }
    }

    fun requestForegroundAlternative() {
        val failure =
            mutableModeChangeState.value as?
                AppOpModeChangeUiState.Failure
                ?: return
        if (
            !ModeChangeAlternativePolicy.canTryForeground(
                request = failure.request,
                result = failure.result,
            )
        ) {
            return
        }
        mutableModeChangeState.value = AppOpModeChangeUiState.Confirming(
            failure.request.copy(requestedMode = AppOpMode.FOREGROUND, alsoRestricts = null),
        )
    }

    fun dismissModeChange() {
        if (mutableModeChangeState.value !is AppOpModeChangeUiState.Applying) {
            mutableModeChangeState.value = AppOpModeChangeUiState.Idle
        }
    }

    private fun packagesForUid(uid: Int): List<String> =
        getApplication<AppOpsNextApplication>().userAppsRepository.packagesForUid(uid)

    private fun affectedPackages(
        app: InstalledApp,
        scope: AppOpScope,
    ): List<String> =
        when (scope) {
            AppOpScope.PACKAGE -> listOf(app.packageName)
            AppOpScope.UID ->
                packagesForUid(app.uid)
                    .sorted()
                    .ifEmpty { listOf(app.packageName) }
        }

    private fun isRuntimePermissionDenied(
        packageName: String,
        operationName: String,
    ): Boolean {
        val permission = AppOpRuntimePermissionCatalog.requiredPermission(
            operationName,
        ) ?: return false
        return getApplication<Application>().packageManager.checkPermission(
            permission,
            packageName,
        ) != android.content.pm.PackageManager.PERMISSION_GRANTED
    }

    private fun updateDisplayedMode(
        request: AppOpModeChangeRequest,
        result: AppOpModeChangeResult,
    ) {
        val mode = when (result) {
            is AppOpModeChangeResult.Success -> result.appliedMode
            is AppOpModeChangeResult.Failure ->
                when (result.restorationStatus) {
                    AppOpsRestorationStatus.NOT_REQUIRED ->
                        result.observedMode ?: result.originalMode

                    AppOpsRestorationStatus.SUCCEEDED -> result.originalMode
                    AppOpsRestorationStatus.FAILED -> null
                }
        } ?: return

        val readyState = mutableUiState.value as? AppDetailUiState.Ready
            ?: return
        if (readyState.app.packageName != request.packageName) return

        mutableUiState.value = readyState.copy(
            snapshot = AppOpSnapshotUpdater.updateMode(
                snapshot = readyState.snapshot,
                operationName = request.operationName,
                scope = request.scope,
                mode = mode,
            ),
        )
    }

    /**
     * With [quiet], an app already on screen keeps its rows while it reloads,
     * so returning to the app neither blanks the page nor loses its scroll.
     */
    private fun loadSelectedApp(quiet: Boolean = false) {
        loadJob?.cancel()
        val app = selectedApp.value ?: run {
            mutableUiState.value = AppDetailUiState.Idle
            return
        }
        if (privilegedServiceClient.state.value !is PrivilegedServiceState.Connected) {
            mutableUiState.value = AppDetailUiState.WaitingForBackend(app)
            return
        }

        val shown = mutableUiState.value
        if (!quiet || shown !is AppDetailUiState.Ready || shown.app != app) {
            mutableUiState.value = AppDetailUiState.Loading(app)
        }
        loadJob = viewModelScope.launch {
            mutableUiState.value = when (
                val result = repository.loadPackageOps(
                    packageName = app.packageName,
                    uid = app.uid,
                    userId = app.userId,
                )
            ) {
                is PackageOpsLoadResult.Success -> AppDetailUiState.Ready(
                    app = app,
                    snapshot = result.snapshot,
                )

                is PackageOpsLoadResult.Failure -> AppDetailUiState.Failure(
                    app = app,
                    reason = result.reason,
                )
            }
        }
    }
}
