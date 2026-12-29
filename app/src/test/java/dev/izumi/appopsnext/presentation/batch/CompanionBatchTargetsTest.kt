package dev.izumi.appopsnext.presentation.batch

import dev.izumi.appopsnext.appops.CompanionRestriction
import dev.izumi.appopsnext.appops.command.AppOpMode
import dev.izumi.appopsnext.appops.model.AppOpScope
import dev.izumi.appopsnext.batch.model.BatchOperationTarget
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CompanionBatchTargetsTest {
    private val coarse = "android:coarse_location"
    private val fine = "android:fine_location"
    private val camera = "android:camera"

    @Test
    fun `precise location is added before approximate and named`() {
        val resolved = resolve(target(camera), target(coarse))

        assertEquals(listOf(camera to AppOpMode.IGNORE, fine to AppOpMode.IGNORE, coarse to AppOpMode.IGNORE), resolved.modes())
        assertEquals(listOf(coarse), resolved.restrictedAlong)
    }

    @Test
    fun `a batch that restricts both only changes the order`() {
        val resolved = resolve(target(coarse), target(camera), target(fine))

        assertEquals(listOf(fine, coarse, camera), resolved.targets.map { it.stableOperationName })
        assertTrue(resolved.restrictedAlong.isEmpty())
    }

    @Test
    fun `a reset of precise location gives way to the restriction and an allow does not`() {
        val reset = resolve(target(coarse), target(fine, AppOpMode.DEFAULT))
        assertEquals(listOf(fine to AppOpMode.IGNORE, coarse to AppOpMode.IGNORE), reset.modes())
        assertEquals(listOf(coarse), reset.restrictedAlong)

        val allowed = resolve(target(coarse), target(fine, AppOpMode.ALLOW))
        assertEquals(listOf(coarse to AppOpMode.IGNORE, fine to AppOpMode.ALLOW), allowed.modes())
        assertTrue(allowed.restrictedAlong.isEmpty())
    }

    @Test
    fun `apps and users are kept apart`() {
        val resolved = resolve(target(coarse), target(coarse, userId = 10), target(fine, packageName = "com.other"))

        assertEquals(5, resolved.targets.size)
        assertEquals(
            listOf(null, null, 10, 10, null),
            resolved.targets.map { it.userId },
        )
    }

    @Test
    fun `an app without the precise permission is left as it is`() = runBlocking {
        val targets = listOf(target(coarse), target(fine, AppOpMode.DEFAULT))

        assertEquals(targets, CompanionBatchTargets.resolve(targets) { null }.targets)
    }

    private fun resolve(vararg targets: BatchOperationTarget) = runBlocking {
        CompanionBatchTargets.resolve(targets.toList()) {
            CompanionRestriction.companionOf(it.stableOperationName, it.requestedMode, apiLevel = 36)
        }
    }

    private fun CompanionBatchTargets.modes() = targets.map { it.stableOperationName to it.requestedMode }

    private fun target(
        operation: String,
        mode: AppOpMode = AppOpMode.IGNORE,
        packageName: String = "com.example",
        userId: Int? = null,
    ) = BatchOperationTarget(packageName, packageName, 10_123, operation, AppOpScope.PACKAGE, mode, userId)
}
