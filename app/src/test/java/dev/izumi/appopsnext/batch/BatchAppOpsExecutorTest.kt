package dev.izumi.appopsnext.batch

import dev.izumi.appopsnext.appops.command.AppOpMode
import dev.izumi.appopsnext.appops.model.AppOpModeChangePhase
import dev.izumi.appopsnext.appops.model.AppOpModeChangeResult
import dev.izumi.appopsnext.appops.model.AppOpScope
import dev.izumi.appopsnext.appops.model.AppOpsRestorationStatus
import dev.izumi.appopsnext.batch.model.BatchOperationTarget
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test

class BatchAppOpsExecutorTest {
    @Test
    fun `executor retains every success and failure in target order`() =
        runBlocking {
            val targets = listOf(
                target("android:camera"),
                target("android:record_audio"),
            )
            val progress = mutableListOf<Pair<Int, Int>>()
            val executor = BatchAppOpsExecutor { target ->
                if (target == targets.first()) {
                    AppOpModeChangeResult.Success(
                        originalMode = AppOpMode.DEFAULT,
                        appliedMode = AppOpMode.IGNORE,
                    )
                } else {
                    AppOpModeChangeResult.Failure(
                        phase = AppOpModeChangePhase.VERIFY_REQUESTED,
                        originalMode = AppOpMode.DEFAULT,
                        observedMode = AppOpMode.DEFAULT,
                        restorationStatus =
                            AppOpsRestorationStatus.SUCCEEDED,
                    )
                }
            }

            val report = executor.execute(
                title = "Privacy",
                targets = targets,
                onProgress = { completed, total ->
                    progress += completed to total
                },
            )

            assertEquals(targets, report.results.map { it.target })
            assertEquals(1, report.successCount)
            assertEquals(1, report.failureCount)
            assertEquals(listOf(1 to 2, 2 to 2), progress)
        }

    private fun failure(restoration: AppOpsRestorationStatus) = AppOpModeChangeResult.Failure(
        phase = AppOpModeChangePhase.APPLY_REQUESTED,
        originalMode = AppOpMode.ALLOW,
        observedMode = null,
        restorationStatus = restoration,
    )

    private val success = AppOpModeChangeResult.Success(AppOpMode.ALLOW, AppOpMode.IGNORE)

    @Test
    fun `a change cut short by a lost connection runs once more`() = runBlocking {
        var losses = 0
        val runs = mutableListOf<String>()
        val executor = BatchAppOpsExecutor(connectionLosses = { losses }) { target ->
            runs += target.stableOperationName
            if (runs.size == 1) {
                losses++
                failure(AppOpsRestorationStatus.SUCCEEDED)
            } else {
                success
            }
        }

        val report = executor.execute("Privacy", listOf(target("android:camera"), target("android:record_audio")))

        assertEquals(listOf("android:camera", "android:camera", "android:record_audio"), runs)
        assertEquals(2, report.successCount)
    }

    @Test
    fun `a refused change or an original that is not back does not run again`() = runBlocking {
        for ((lost, status) in listOf(0 to AppOpsRestorationStatus.SUCCEEDED, 1 to AppOpsRestorationStatus.FAILED)) {
            var losses = 0
            var runs = 0
            val executor = BatchAppOpsExecutor(connectionLosses = { losses }) {
                runs++
                losses += lost
                failure(status)
            }

            assertEquals(1, executor.execute("Privacy", listOf(target("android:camera"))).failureCount)
            assertEquals(1, runs)
        }
    }

    private fun target(operationName: String) = BatchOperationTarget(
        packageName = "example.app",
        appLabel = "Example",
        uid = 10_123,
        stableOperationName = operationName,
        preferredScope = AppOpScope.UID,
        requestedMode = AppOpMode.IGNORE,
    )
}
