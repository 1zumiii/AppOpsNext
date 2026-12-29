package dev.izumi.appopsnext.appops

import dev.izumi.appopsnext.appops.command.AppOpMode
import dev.izumi.appopsnext.appops.model.AppOpModeChangePhase
import dev.izumi.appopsnext.appops.model.AppOpModeChangeResult
import dev.izumi.appopsnext.appops.model.AppOpScope
import dev.izumi.appopsnext.appops.model.AppOpsRestorationStatus
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** On a device that follows what an Android 16 emulator showed on 2026-12-29. */
class CompanionRestrictionTest {
    private val device = AospAppOpsDevice(dropsDerivedWrites = true)
    private val restriction = CompanionRestriction { mode, scope -> device.apply("FINE_LOCATION", mode, scope) }

    private suspend fun restrict(write: suspend () -> AdaptiveScopeModeChangeOutcome) =
        restriction.around(AppOpMode.IGNORE, AppOpScope.UID, write)

    private fun modes() = device.enforced("FINE_LOCATION") to device.enforced("COARSE_LOCATION")

    @Test
    fun `approximate location alone stays available`() = runBlocking {
        val result = device.apply("COARSE_LOCATION", AppOpMode.IGNORE).result

        assertTrue(result is AppOpModeChangeResult.Failure)
        assertEquals("foreground" to "foreground", modes())
    }

    @Test
    fun `precise location is restricted first and both hold`() = runBlocking {
        val outcome = restrict { device.apply("COARSE_LOCATION", AppOpMode.IGNORE, AppOpScope.UID) }

        assertTrue(outcome.result is AppOpModeChangeResult.Success)
        assertEquals("ignore" to "ignore", modes())
        assertEquals(AppOpScope.UID, restriction.applied?.appliedScope)
    }

    @Test
    fun `precise location is put back when approximate cannot be restricted`() = runBlocking {
        val outcome = restrict { outcome(failure) }

        assertEquals(failure, outcome.result)
        assertEquals("foreground" to "foreground", modes())
        assertNull(restriction.applied)
        assertFalse(restriction.failed)
    }

    @Test
    fun `precise location is put back when the change is cancelled`() = runBlocking {
        val cancelled = runCatching { restrict { throw CancellationException("closed") } }

        assertTrue(cancelled.exceptionOrNull() is CancellationException)
        assertEquals("foreground" to "foreground", modes())
    }

    @Test
    fun `a precise location that was restricted before stays so`() = runBlocking {
        device.apply("FINE_LOCATION", AppOpMode.IGNORE)

        restrict { outcome(failure) }

        assertEquals("ignore", device.enforced("FINE_LOCATION"))
    }

    @Test
    fun `approximate location is left alone when precise cannot be restricted`() = runBlocking {
        var written = false
        val refusing = CompanionRestriction { _, _ -> outcome(failure) }

        val result = refusing.around(AppOpMode.IGNORE, AppOpScope.UID) { written = true; outcome(success) }.result

        assertEquals(failure, result)
        assertTrue(refusing.failed)
        assertFalse(written)
    }

    @Test
    fun `a precise location that cannot be put back is reported`() = runBlocking {
        val results = ArrayDeque(listOf(success, failure))
        val stuck = CompanionRestriction { _, _ -> outcome(results.removeFirst()) }

        val result = stuck.around(AppOpMode.IGNORE, AppOpScope.UID) { outcome(failure) }.result

        assertEquals(AppOpsRestorationStatus.FAILED, (result as AppOpModeChangeResult.Failure).restorationStatus)
    }

    @Test
    fun `only a restriction of approximate location on android 16 has a companion`() {
        fun companion(operation: String, mode: AppOpMode, api: Int) = CompanionRestriction.companionOf(operation, mode, api)

        assertEquals("FINE_LOCATION", companion("android:coarse_location", AppOpMode.IGNORE, 36))
        assertEquals("FINE_LOCATION", companion("COARSE_LOCATION", AppOpMode.DENY, 36))
        assertNull(companion("COARSE_LOCATION", AppOpMode.IGNORE, 35))
        assertNull(companion("COARSE_LOCATION", AppOpMode.ALLOW, 36))
        assertNull(companion("COARSE_LOCATION", AppOpMode.DEFAULT, 36))
        assertNull(companion("FINE_LOCATION", AppOpMode.IGNORE, 36))
    }

    private fun outcome(result: AppOpModeChangeResult) =
        AdaptiveScopeModeChangeOutcome(result, AppOpScope.UID, fallbackAttempted = false)

    private val success = AppOpModeChangeResult.Success(AppOpMode.FOREGROUND, AppOpMode.IGNORE)
    private val failure = AppOpModeChangeResult.Failure(
        AppOpModeChangePhase.VERIFY_REQUESTED, AppOpMode.FOREGROUND, AppOpMode.FOREGROUND, AppOpsRestorationStatus.SUCCEEDED,
    )
}
