package dev.izumi.appopsnext.batch.model

import dev.izumi.appopsnext.appops.command.AppOpMode
import dev.izumi.appopsnext.appops.model.AppOpModeChangeResult
import dev.izumi.appopsnext.appops.model.AppOpScope

data class BatchOperationTarget(
    val packageName: String,
    val appLabel: String,
    val uid: Int,
    val stableOperationName: String,
    val preferredScope: AppOpScope,
    val requestedMode: AppOpMode,
    /** Null for the user this app runs in. */
    val userId: Int? = null,
) {
    /** Tells the changes of one batch apart, which can reach the same app in several users. */
    val key: String
        get() = "$userId:$packageName:$stableOperationName:${preferredScope.name}"
}

data class BatchOperationItemResult(
    val target: BatchOperationTarget,
    val result: AppOpModeChangeResult,
)

data class BatchOperationReport(
    val title: String,
    val results: List<BatchOperationItemResult>,
) {
    val successCount: Int
        get() = results.count {
            it.result is AppOpModeChangeResult.Success
        }

    val failureCount: Int
        get() = results.size - successCount

    /** The successes that end once the user grants the permission. */
    val awaitingGrantCount: Int
        get() = results.count {
            (it.result as? AppOpModeChangeResult.Success)?.awaitingGrant == true
        }
}
