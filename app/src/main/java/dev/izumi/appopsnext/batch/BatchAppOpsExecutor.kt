package dev.izumi.appopsnext.batch

import dev.izumi.appopsnext.appops.model.AppOpModeChangeResult
import dev.izumi.appopsnext.appops.model.AppOpsRestorationStatus
import dev.izumi.appopsnext.batch.model.BatchOperationItemResult
import dev.izumi.appopsnext.batch.model.BatchOperationReport
import dev.izumi.appopsnext.batch.model.BatchOperationTarget

/**
 * Applies the targets one after another. A change cut short by a lost
 * connection says nothing about the change itself, so it runs once more after
 * the connection is back.
 */
class BatchAppOpsExecutor(
    /** Grows each time the privileged connection is lost. */
    private val connectionLosses: () -> Int = { 0 },
    private val applyTarget:
        suspend (BatchOperationTarget) -> AppOpModeChangeResult,
) {
    suspend fun execute(
        title: String,
        targets: List<BatchOperationTarget>,
        onProgress: (completed: Int, total: Int) -> Unit = { _, _ -> },
    ): BatchOperationReport {
        val results = mutableListOf<BatchOperationItemResult>()
        targets.forEachIndexed { index, target ->
            val lossesBefore = connectionLosses()
            var result = applyTarget(target)
            if (result.canRunAgain() && connectionLosses() != lossesBefore) result = applyTarget(target)
            results += BatchOperationItemResult(target, result)
            onProgress(index + 1, targets.size)
        }
        return BatchOperationReport(title, results)
    }

    /** An original that may not be back would be taken for the setting to return to. */
    private fun AppOpModeChangeResult.canRunAgain(): Boolean =
        this is AppOpModeChangeResult.Failure && restorationStatus != AppOpsRestorationStatus.FAILED
}
