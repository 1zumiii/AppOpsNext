package dev.izumi.appopsnext.sensors

import dev.izumi.appopsnext.apps.model.InstalledApp
import dev.izumi.appopsnext.privilege.PrivilegedProcess
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.concurrent.TimeUnit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class SensorServiceTest {
    private val app = InstalledApp("Test", "org.example.test", 10123, false, firstInstallTimeMillis = 123L)
    private val target = requireNotNull(SensorTarget.from(app, 10234))

    @Test
    fun eligibilityIsLimitedToOtherNonSystemAppsOfThePrimaryUser() {
        assertNull(SensorTarget.from(app, app.uid))
        assertNull(SensorTarget.from(app.copy(isSystemApp = true), 10234))
        assertNull(SensorTarget.from(app.copy(uid = 1000), 10234))
        assertNull(SensorTarget.from(app.copy(firstInstallTimeMillis = null), 10234))
        assertNull(SensorTarget.from(app.copy(uid = 1010123), 10234))
        assertNull(SensorTarget.from(app.copy(uid = 1010123), 1010234))
        assertNull(SensorTarget.from(app.copy(packageName = "bad --user 0"), 10234))
    }

    @Test
    fun replayIdentityChangesOnReinstallOrUidChangeButSurvivesUpdates() {
        fun identity(value: InstalledApp) = requireNotNull(SensorTarget.from(value, 10234)).identity
        assertEquals(target.identity, identity(app.copy(lastUpdateTimeMillis = 456L)))
        assertNotEquals(target.identity, identity(app.copy(firstInstallTimeMillis = 456L)))
        assertNotEquals(target.identity, identity(app.copy(uid = 10200)))
    }

    @Test
    fun blockAndResetNameTheUserAndNeverForceActive() {
        val calls = mutableListOf<List<String>>()
        val service = SensorService { args -> calls.add(args); FakeProcess() }
        service.setBlocked(target, true)
        service.setBlocked(target, false)
        val cmd = listOf("/system/bin/cmd", "sensorservice")
        assertEquals(
            listOf(
                cmd + listOf("set-uid-state", app.packageName, "idle", "--user", "0"),
                cmd + listOf("reset-uid-state", app.packageName, "--user", "0"),
            ),
            calls,
        )
    }

    @Test
    fun invalidPackageNeverReachesLauncher() {
        val service = SensorService { error("Unexpected command") }
        assertThrows(IllegalArgumentException::class.java) {
            service.setBlocked(target.copy(packageName = "test; id"), true)
        }
    }

    @Test
    fun failuresAreReportedAndProcessesAreAlwaysReleased() {
        for (process in listOf(FakeProcess(code = 1), FakeProcess(finished = false))) {
            assertThrows(IllegalStateException::class.java) {
                SensorService { process }.setBlocked(target, true)
            }
            assertTrue(process.destroyed)
        }
        val success = FakeProcess()
        SensorService { success }.setBlocked(target, false)
        assertTrue(success.destroyed)
    }

    @Test
    fun failureCarriesTheReasonSensorServiceGave() {
        val error = assertThrows(IllegalStateException::class.java) {
            SensorService { FakeProcess(code = 234, reason = "Unknown package: 'x'\n") }.setBlocked(target, true)
        }
        assertEquals("SensorService returned 234. Unknown package: 'x'", error.message)
    }

    @Test
    fun savedRequestsAreReadBack() {
        assertEquals(target, SensorTarget.fromSaved(target.packageName, target.identity))
        assertNull(SensorTarget.fromSaved(target.packageName, "broken"))
    }

    private class FakeProcess(
        val code: Int = 0,
        reason: String = "",
        val finished: Boolean = true,
    ) : PrivilegedProcess {
        var destroyed = false
        override val stdin = ByteArrayOutputStream()
        override val stdout = ByteArrayInputStream(byteArrayOf())
        override val stderr = ByteArrayInputStream(reason.toByteArray())
        override fun waitFor(timeout: Long, unit: TimeUnit) = finished
        override fun exitValue() = code
        override fun isAlive() = !finished
        override fun destroy() { destroyed = true }
    }
}
