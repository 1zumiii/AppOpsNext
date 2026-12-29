package dev.izumi.appopsnext.newapps

import dev.izumi.appopsnext.appops.command.AppOpMode
import dev.izumi.appopsnext.appops.model.AppOpModeChangeResult
import dev.izumi.appopsnext.appops.model.AppOpScope
import dev.izumi.appopsnext.batch.model.BatchOperationItemResult
import dev.izumi.appopsnext.batch.model.BatchOperationReport
import dev.izumi.appopsnext.batch.model.BatchOperationTarget
import dev.izumi.appopsnext.newapps.model.InstalledPackageFingerprint
import org.junit.Assert.assertEquals
import org.junit.Test

class NewAppRuleAwaitingGrantTest {
    private fun progress(awaitingGrant: Boolean) = NewAppRuleProgress(
        InstalledPackageFingerprint("com.example", 1),
        BatchOperationItemResult(
            BatchOperationTarget("com.example", "Example", 10_123, "android:camera", AppOpScope.PACKAGE, AppOpMode.IGNORE),
            AppOpModeChangeResult.Success(AppOpMode.IGNORE, AppOpMode.IGNORE, awaitingGrant),
        ),
    )

    @Test
    fun `a rule that waits for the grant stays marked after a restart`() {
        for (awaitingGrant in listOf(true, false)) {
            val record = progress(awaitingGrant)
            assertEquals(record, NewAppRuleProgressCodec.decode(NewAppRuleProgressCodec.encode(record)))
        }
    }

    @Test
    fun `the report counts them among its successes`() {
        val report = BatchOperationReport("Example", listOf(progress(true).item, progress(false).item))
        assertEquals(2, report.successCount)
        assertEquals(1, report.awaitingGrantCount)
    }
}
