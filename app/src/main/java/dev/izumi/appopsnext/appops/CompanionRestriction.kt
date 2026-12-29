package dev.izumi.appopsnext.appops

import android.os.Build
import dev.izumi.appopsnext.appops.command.AppOpMode
import dev.izumi.appopsnext.appops.model.AppOpIdentifier
import dev.izumi.appopsnext.appops.model.AppOpModeChangeResult
import dev.izumi.appopsnext.appops.model.AppOpNames
import dev.izumi.appopsnext.appops.model.AppOpScope
import dev.izumi.appopsnext.appops.model.AppOpsRestorationStatus
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext

/**
 * Restricts the operation that would keep another one available.
 *
 * Android 16 derives approximate location from the precise permission too, so
 * it stays available until both are restricted. The companion goes first, and
 * is put back when the operation itself cannot be restricted after all.
 */
internal class CompanionRestriction(
    private val write: suspend (AppOpMode, AppOpScope) -> AdaptiveScopeModeChangeOutcome,
) {
    /** The change of the companion, null while the restriction as a whole does not hold. */
    var applied: AdaptiveScopeModeChangeOutcome? = null
        private set

    /** The result returned by [around] is the companion's own failure. */
    var failed = false
        private set

    suspend fun around(
        mode: AppOpMode,
        scope: AppOpScope,
        writeOperation: suspend () -> AdaptiveScopeModeChangeOutcome,
    ): AdaptiveScopeModeChangeOutcome {
        applied = null
        failed = false
        val companion = write(mode, scope)
        val change = companion.result as? AppOpModeChangeResult.Success
        if (change == null) {
            failed = true
            return companion
        }
        suspend fun undo(): Boolean = change.originalMode == change.appliedMode ||
            write(change.originalMode, companion.appliedScope).result is AppOpModeChangeResult.Success

        val outcome = try {
            writeOperation()
        } catch (cancelled: CancellationException) {
            withContext(NonCancellable) { undo() }
            throw cancelled
        }
        val failure = outcome.result as? AppOpModeChangeResult.Failure
        if (failure == null) {
            applied = companion
            return outcome
        }
        return if (undo()) {
            outcome
        } else {
            outcome.copy(result = failure.copy(restorationStatus = AppOpsRestorationStatus.FAILED))
        }
    }

    companion object {
        /** The operation to restrict along with [operationName] on [apiLevel], as a shell name. */
        fun companionOf(
            operationName: String,
            mode: AppOpMode,
            apiLevel: Int = Build.VERSION.SDK_INT,
        ): String? = "FINE_LOCATION".takeIf {
            apiLevel >= Build.VERSION_CODES.BAKLAVA && restricts(mode) &&
                AppOpNames.shellName(operationName) == "COARSE_LOCATION"
        }

        fun restricts(mode: AppOpMode): Boolean = mode == AppOpMode.IGNORE || mode == AppOpMode.DENY

        /** Writes [operationName] the way a change of its own does. */
        fun of(
            operationName: String,
            packageName: String,
            uid: Int,
            userId: Int?,
            executor: AdaptiveScopeModeChangeExecutor,
            repository: AppOpsRepository,
            transaction: AppOpsRepository.WriteTransaction,
        ): CompanionRestriction {
            val operation = AppOpIdentifier(AppOpNames.stableName(operationName), AppOpNames.shellName(operationName))
            return CompanionRestriction { mode, scope ->
                executor.execute(
                    packageName = packageName,
                    uid = uid,
                    preferredScope = scope,
                    requestedMode = mode,
                    readMode = { repository.readMode(packageName, operation, it, userId, uid) },
                    revokedCompatRetry = RevokedCompatRetry(operation.stableName) { permission ->
                        transaction.applyRevokedCompat(packageName, uid, operation, permission, mode, userId)
                    },
                ) { transaction.applyMode(packageName, operation, it, mode, userId) }
            }
        }
    }
}
