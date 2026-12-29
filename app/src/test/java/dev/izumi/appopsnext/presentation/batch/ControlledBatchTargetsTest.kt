package dev.izumi.appopsnext.presentation.batch

import dev.izumi.appopsnext.appops.command.AppOpMode
import dev.izumi.appopsnext.appops.model.AppOpScope
import dev.izumi.appopsnext.batch.model.BatchOperationTarget
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ControlledBatchTargetsTest {
    @Test
    fun `controlled operations are written once at their controller and named`() {
        val resolved = ControlledBatchTargets.resolve(
            listOf(
                target("android:wifi_scan"), target("android:coarse_location"),
                target("android:monitor_location"), target("android:camera"),
            ),
        )

        assertEquals(
            listOf("android:coarse_location", "android:camera"),
            resolved.targets.map { it.stableOperationName },
        )
        assertEquals(listOf("android:wifi_scan", "android:monitor_location"), resolved.controlledOperations)
    }

    @Test
    fun `each app and user keeps its own target`() {
        val resolved = ControlledBatchTargets.resolve(
            listOf(
                target("android:wifi_scan", "com.a"), target("android:wifi_scan", "com.b"),
                target("android:wifi_scan", "com.a", userId = 10),
            ),
        )

        assertEquals(3, resolved.targets.size)
        assertEquals(listOf("android:wifi_scan"), resolved.controlledOperations)
    }

    @Test
    fun `other operations are left as they are`() {
        val targets = listOf(target("android:camera"), target("android:fine_location"))

        val resolved = ControlledBatchTargets.resolve(targets)

        assertEquals(targets, resolved.targets)
        assertTrue(resolved.controlledOperations.isEmpty())
    }

    private fun target(operation: String, packageName: String = "com.example", userId: Int? = null) =
        BatchOperationTarget(packageName, packageName, 10_123, operation, AppOpScope.PACKAGE, AppOpMode.IGNORE, userId)
}
