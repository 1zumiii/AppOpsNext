package dev.izumi.appopsnext.appops

import dev.izumi.appopsnext.appops.command.AppOpMode
import dev.izumi.appopsnext.appops.model.AppOpModeChangePhase
import dev.izumi.appopsnext.appops.model.AppOpModeChangeResult
import dev.izumi.appopsnext.appops.model.AppOpNames
import dev.izumi.appopsnext.appops.model.AppOpScope
import dev.izumi.appopsnext.appops.model.AppOpsRestorationStatus

data class AdaptiveScopeModeChangeOutcome(
    val result: AppOpModeChangeResult,
    val appliedScope: AppOpScope,
    val fallbackAttempted: Boolean,
    /** The result came from the permission's `REVOKED_COMPAT` flag. */
    val permissionFlagApplied: Boolean = false,
    /** See [RevokedCompatFallbackOutcome.restrictionBlocked]. */
    val restrictionBlocked: Boolean = false,
)

/** Lets a rejected runtime-permission write retry through the permission flag. */
class RevokedCompatRetry(
    val operationName: String,
    val apply: suspend (permissionName: String) -> AppOpModeChangeResult?,
)

/**
 * Writes a mode at the scope where it takes effect, and retries a rejected
 * write through the alternate one.
 *
 * Android ignores the package mode while a UID mode is set, so a package write
 * goes to the UID in that case. A restriction of a runtime-permission operation
 * goes there first too, since Android puts its package mode back on its own.
 *
 * UID fallback is allowed only when the UID belongs exclusively to the target
 * package. This prevents a transparent retry from changing sibling packages
 * that happen to share the same UID. The permission flag retry follows the
 * same rule because the flag also covers the whole UID.
 */
class AdaptiveScopeModeChangeExecutor(
    private val writeMemory: RevokedCompatWriteMemory = RevokedCompatWriteMemory(),
    /** Off for a temporary Allow, which can put back one scope only. */
    private val liftsPackageMode: Boolean = true,
    /**
     * Whether the app holds a permission, null when unknown. With it, a reset
     * at package scope also clears a UID restriction that would keep the app
     * blocked. Without it, the reset stays in its own scope.
     */
    private val permissionGrant: (suspend (packageName: String, uid: Int, permission: String) -> Boolean?)? = null,
    private val packagesForUid: (Int) -> List<String>,
) {
    private val revokedCompatExecutor = RevokedCompatFallbackExecutor()

    suspend fun execute(
        packageName: String,
        uid: Int,
        preferredScope: AppOpScope,
        requestedMode: AppOpMode,
        readMode: suspend (AppOpScope) -> AppOpMode?,
        revokedCompatRetry: RevokedCompatRetry? = null,
        applyMode: suspend (AppOpScope) -> AppOpModeChangeResult,
    ): AdaptiveScopeModeChangeOutcome {
        val canAffectUid = preferredScope == AppOpScope.UID ||
            canUseScope(packageName, uid, AppOpScope.UID)
        val retry = revokedCompatRetry
        val permission = retry?.let {
            AppOpRuntimePermissionCatalog.requiredPermission(it.operationName)
        }
        if (retry != null && permission != null && canAffectUid &&
            requestedMode in FlagModes &&
            writeMemory.contains(packageName, uid, retry.operationName)
        ) {
            if (readMode(AppOpScope.UID) == requestedMode) {
                return alreadySatisfied(requestedMode, AppOpScope.UID)
            }
            // This callback retains the repository's readback and restoration checks.
            val directResult = retry.apply(permission)
            if (directResult != null) {
                if (directResult is AppOpModeChangeResult.Failure) {
                    writeMemory.forget(packageName, uid, retry.operationName)
                }
                // Never start another write after a flag failure, especially failed recovery.
                return AdaptiveScopeModeChangeOutcome(
                    result = directResult,
                    appliedScope = AppOpScope.UID,
                    fallbackAttempted = false,
                    permissionFlagApplied = directResult is AppOpModeChangeResult.Success,
                    restrictionBlocked = true,
                )
            }
            // Grant or flag state changed. Re-evaluate the normal write path.
            writeMemory.forget(packageName, uid, retry.operationName)
        }
        val derivingPermission = retry?.let {
            AppOpRuntimePermissionCatalog.permissionForDerivedUidMode(AppOpNames.shellName(it.operationName))
        }
        val scopeOutcome = executeScopes(
            packageName, uid, preferredScope, requestedMode, derivingPermission, readMode, applyMode,
        )
        revokedCompatRetry ?: return scopeOutcome

        val flagOutcome = revokedCompatExecutor.execute(
            operationName = revokedCompatRetry.operationName,
            requestedMode = requestedMode,
            // A reset at package scope that failed there must not lift the UID restriction.
            canAffectUid = canAffectUid &&
                (requestedMode != AppOpMode.DEFAULT || scopeOutcome.appliedScope == AppOpScope.UID),
            appOpsResult = scopeOutcome.result,
            applyFlag = revokedCompatRetry.apply,
        )
        val failure = scopeOutcome.result as? AppOpModeChangeResult.Failure
        if (requestedMode == AppOpMode.IGNORE && flagOutcome.flagApplied &&
            failure?.phase == AppOpModeChangePhase.VERIFY_REQUESTED &&
            failure.observedMode in setOf(AppOpMode.ALLOW, AppOpMode.FOREGROUND) &&
            failure.restorationStatus == AppOpsRestorationStatus.SUCCEEDED
        ) {
            writeMemory.record(packageName, uid, revokedCompatRetry.operationName)
        }
        return scopeOutcome.copy(
            result = flagOutcome.result,
            appliedScope = if (flagOutcome.flagApplied) {
                AppOpScope.UID
            } else {
                scopeOutcome.appliedScope
            },
            permissionFlagApplied = flagOutcome.flagApplied,
            restrictionBlocked = flagOutcome.restrictionBlocked,
        )
    }

    private suspend fun executeScopes(
        packageName: String,
        uid: Int,
        preferredScope: AppOpScope,
        requestedMode: AppOpMode,
        derivingPermission: String?,
        readMode: suspend (AppOpScope) -> AppOpMode?,
        applyMode: suspend (AppOpScope) -> AppOpModeChangeResult,
    ): AdaptiveScopeModeChangeOutcome {
        val alternateScope = preferredScope.alternate()
        if (preferredScope == AppOpScope.PACKAGE && requestedMode == AppOpMode.DEFAULT) {
            resetUidRestriction(packageName, uid, derivingPermission, readMode, applyMode)?.let { return it }
        }
        if (preferredScope == AppOpScope.PACKAGE && requestedMode != AppOpMode.DEFAULT) {
            val uidMode = readMode(AppOpScope.UID)
            if (uidMode == requestedMode) {
                return alreadySatisfied(
                    mode = requestedMode,
                    scope = AppOpScope.UID,
                )
            }
            val covered = uidMode != null && uidMode != AppOpMode.DEFAULT
            val canUseUid = canUseScope(packageName, uid, AppOpScope.UID)
            if (covered && !canUseUid) {
                // Granted while in use, the permission is allowed as far as Android goes.
                val allowed = derivingPermission != null &&
                    requestedMode == AppOpMode.ALLOW && uidMode == AppOpMode.FOREGROUND
                return if (allowed) alreadySatisfied(uidMode, AppOpScope.UID) else coveredBySharedUid(uidMode)
            }
            val restricts = requestedMode != AppOpMode.ALLOW
            if (covered || (derivingPermission != null && restricts && canUseUid)) {
                val outcome = applyAtUid(requestedMode, readMode, applyMode, fallbackAttempted = true)
                // Nothing at package scope can take effect under a UID mode.
                if (covered || !outcome.result.isSafeScopeRejection()) return outcome
                return AdaptiveScopeModeChangeOutcome(
                    result = applyMode(AppOpScope.PACKAGE),
                    appliedScope = AppOpScope.PACKAGE,
                    fallbackAttempted = true,
                )
            }
        }
        if (preferredScope == AppOpScope.UID) {
            // An explicit UID mode takes precedence over the package mode. If a
            // UID write is rejected, changing the covered package record cannot
            // satisfy the requested effective state.
            return applyAtUid(requestedMode, readMode, applyMode, fallbackAttempted = false)
        }

        val initialResult = applyMode(preferredScope)
        if (!initialResult.isSafeScopeRejection()) {
            return AdaptiveScopeModeChangeOutcome(
                result = initialResult,
                appliedScope = preferredScope,
                fallbackAttempted = false,
            )
        }

        // DEFAULT clears a record in the requested scope. An absent/default
        // alternate record cannot prove that this reset succeeded.
        if (requestedMode == AppOpMode.DEFAULT) {
            return AdaptiveScopeModeChangeOutcome(
                result = initialResult,
                appliedScope = preferredScope,
                fallbackAttempted = false,
            )
        }

        if (!canUseScope(packageName, uid, alternateScope)) {
            val alternateMode = readMode(alternateScope)
            if (alternateMode == requestedMode) {
                return alreadySatisfied(
                    mode = alternateMode,
                    scope = alternateScope,
                )
            }
            return AdaptiveScopeModeChangeOutcome(
                result = initialResult,
                appliedScope = preferredScope,
                fallbackAttempted = false,
            )
        }

        return AdaptiveScopeModeChangeOutcome(
            result = applyMode(alternateScope),
            appliedScope = alternateScope,
            fallbackAttempted = true,
        )
    }

    /**
     * Allow at UID scope leaves no UID mode behind where Allow is the
     * platform's own mode, and the package mode decides again. A restriction
     * still set there is lifted first, while the UID mode covers it.
     */
    private suspend fun applyAtUid(
        requestedMode: AppOpMode,
        readMode: suspend (AppOpScope) -> AppOpMode?,
        applyMode: suspend (AppOpScope) -> AppOpModeChangeResult,
        fallbackAttempted: Boolean,
    ): AdaptiveScopeModeChangeOutcome {
        if (requestedMode == AppOpMode.ALLOW && liftsPackageMode) {
            val packageMode = readMode(AppOpScope.PACKAGE)
            if (packageMode != null && packageMode != AppOpMode.DEFAULT && packageMode != AppOpMode.ALLOW) {
                val lifted = applyMode(AppOpScope.PACKAGE)
                if (lifted is AppOpModeChangeResult.Failure) {
                    return AdaptiveScopeModeChangeOutcome(lifted, AppOpScope.PACKAGE, fallbackAttempted)
                }
            }
        }
        return AdaptiveScopeModeChangeOutcome(applyMode(AppOpScope.UID), AppOpScope.UID, fallbackAttempted)
    }

    /**
     * Clears a UID restriction that covers the package mode being reset. Null
     * when there is none, or when it is Android's own answer to a permission
     * the app does not hold, which is the system default already.
     */
    private suspend fun resetUidRestriction(
        packageName: String,
        uid: Int,
        derivingPermission: String?,
        readMode: suspend (AppOpScope) -> AppOpMode?,
        applyMode: suspend (AppOpScope) -> AppOpModeChangeResult,
    ): AdaptiveScopeModeChangeOutcome? {
        val isGranted = permissionGrant ?: return null
        val uidMode = readMode(AppOpScope.UID)
        if (uidMode != AppOpMode.IGNORE && uidMode != AppOpMode.DENY) return null
        if (derivingPermission != null && isGranted(packageName, uid, derivingPermission) == false) return null
        if (!canUseScope(packageName, uid, AppOpScope.UID)) return coveredBySharedUid(uidMode)
        // The package record goes first, while the UID mode still covers it.
        val packageReset = applyMode(AppOpScope.PACKAGE)
        if (packageReset is AppOpModeChangeResult.Failure) {
            return AdaptiveScopeModeChangeOutcome(packageReset, AppOpScope.PACKAGE, fallbackAttempted = false)
        }
        return AdaptiveScopeModeChangeOutcome(applyMode(AppOpScope.UID), AppOpScope.UID, fallbackAttempted = true)
    }

    private fun coveredBySharedUid(uidMode: AppOpMode) = AdaptiveScopeModeChangeOutcome(
        result = AppOpModeChangeResult.Failure(
            phase = AppOpModeChangePhase.COVERED_BY_SHARED_UID,
            originalMode = uidMode,
            observedMode = uidMode,
            restorationStatus = AppOpsRestorationStatus.NOT_REQUIRED,
        ),
        appliedScope = AppOpScope.PACKAGE,
        fallbackAttempted = false,
    )

    private fun alreadySatisfied(
        mode: AppOpMode,
        scope: AppOpScope,
    ) = AdaptiveScopeModeChangeOutcome(
        result = AppOpModeChangeResult.Success(
            originalMode = mode,
            appliedMode = mode,
        ),
        appliedScope = scope,
        fallbackAttempted = true,
    )

    private fun canUseScope(
        packageName: String,
        uid: Int,
        scope: AppOpScope,
    ): Boolean = when (scope) {
        AppOpScope.PACKAGE -> true
        AppOpScope.UID -> packagesForUid(uid)
            .distinct()
            .singleOrNull() == packageName
    }

    private fun AppOpScope.alternate(): AppOpScope = when (this) {
        AppOpScope.PACKAGE -> AppOpScope.UID
        AppOpScope.UID -> AppOpScope.PACKAGE
    }

    private fun AppOpModeChangeResult.isSafeScopeRejection(): Boolean =
        this is AppOpModeChangeResult.Failure &&
            phase in ScopeRejectionPhases &&
            restorationStatus == AppOpsRestorationStatus.SUCCEEDED

    private companion object {
        val FlagModes = setOf(AppOpMode.IGNORE, AppOpMode.ALLOW, AppOpMode.FOREGROUND)
        val ScopeRejectionPhases = setOf(
            AppOpModeChangePhase.APPLY_REQUESTED,
            AppOpModeChangePhase.VERIFY_REQUESTED,
        )
    }
}
