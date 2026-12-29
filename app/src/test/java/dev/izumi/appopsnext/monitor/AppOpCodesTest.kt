package dev.izumi.appopsnext.monitor

import dev.izumi.appopsnext.appops.binder.DeviceOp
import org.junit.Assert.assertEquals
import org.junit.Test

class AppOpCodesTest {
    @Test fun `every monitored operation resolves to a code`() {
        val missing = AppOpCodes.MONITORED_NAMES.filter { AppOpCodes.codeOf(it) == null }
        assertEquals(emptyList<String>(), missing)
        assertEquals(
            AppOpCodes.MONITORED_NAMES.size,
            AppOpCodes.MONITORED_CODES.size,
        )
    }

    @Test fun `operation codes and names agree in both directions`() {
        AppOpCodes.MONITORED_NAMES.forEach { name ->
            val code = AppOpCodes.codeOf(name)
            assertEquals(name, code?.let(AppOpCodes::nameOf))
        }
        assertEquals(29, AppOpCodes.codeOf("android:read_clipboard"))
    }

    /** Values read from an Android 15 framework's AppOpsManager. */
    @Test fun `codes after the unnamed deprecated operation keep their platform values`() {
        assertEquals(null, AppOpCodes.nameOf(96))
        assertEquals(97, AppOpCodes.codeOf("android:auto_revoke_permissions_if_unused"))
        assertEquals(107, AppOpCodes.codeOf("android:schedule_exact_alarm"))
        assertEquals(131, AppOpCodes.codeOf("android:capture_consentless_bugreport_on_userdebug_build"))
        assertEquals(148, AppOpCodes.codeOf("android:receive_sensitive_notifications"))
    }

    @Test fun `registry names use the platform's internal spelling`() {
        assertEquals("CAMERA", AppOpCodes.registryNameOf(26))
        assertEquals("MONITOR_HIGH_POWER_LOCATION", AppOpCodes.registryNameOf(42))
        assertEquals("RECEIVE_SOUNDTRIGGER_AUDIO", AppOpCodes.registryNameOf(120))
        assertEquals("UNARCHIVAL_CONFIRMATION", AppOpCodes.registryNameOf(146))
    }

    @Test fun `the platform table answers first and adds operations newer than the built-in one`() {
        val platform = AppOpCodes.builtIn.map { (code, name) ->
            DeviceOp(code, AppOpCodes.registryNameOf(code)!!, name)
        } + DeviceOp(149, "FUTURE_OP", "android:future_op")
        AppOpCodes.useDeviceTable(platform)
        try {
            assertEquals(149, AppOpCodes.codeOf("android:future_op"))
            assertEquals(149, AppOpCodes.codeOf("FUTURE_OP"))
            assertEquals("android:future_op", AppOpCodes.nameOf(149))
            assertEquals("FUTURE_OP", AppOpCodes.registryNameOf(149))
            assertEquals(true, "android:future_op" in AppOpCodes.ALL_NAMES)
            assertEquals(26, AppOpCodes.codeOf("CAMERA"))
        } finally {
            AppOpCodes.useDeviceTable(null)
        }
        assertEquals(null, AppOpCodes.codeOf("android:future_op"))
    }

    /** Values read from the Android 16 framework's AppOpsManager. */
    @Test fun `the codes android 16 added are listed there only`() {
        val android16 = AppOpCodes.builtInFor(36)
        assertEquals("android:read_heart_rate", android16[149])
        assertEquals("android:ranging", android16[151])
        assertEquals("android:scene_understanding_fine", android16[162])
        assertEquals(AppOpCodes.builtInFor(35) + (149..162).associateWith { android16.getValue(it) }, android16)
        assertEquals(null, AppOpCodes.builtInFor(35)[149])
    }

    @Test fun `a code past the end of the platform table is unknown`() {
        val android14 = AppOpCodes.builtIn.filterKeys { it <= 134 }.map { (code, name) ->
            DeviceOp(code, AppOpCodes.registryNameOf(code)!!, name)
        }
        AppOpCodes.useDeviceTable(android14)
        try {
            assertEquals(null, AppOpCodes.codeOf("android:receive_sensitive_notifications"))
            assertEquals(26, AppOpCodes.codeOf("android:camera"))
        } finally {
            AppOpCodes.useDeviceTable(null)
        }
    }

    @Test fun `an operation without a code is left out and the others are still watched`() {
        val targets = listOf(
            MonitorTarget("com.a", setOf("android:camera", "android:future_op")),
            MonitorTarget("com.b", setOf("android:future_op")),
        )
        val split = MonitorOpCodes.split(targets.flatMap { it.operationNames }, emptySet())

        assertEquals(listOf(26), split.standard.toList())
        assertEquals(listOf("android:future_op"), split.unknown)
        assertEquals(
            listOf(MonitorTarget("com.a", setOf("android:camera"))),
            MonitorOpCodes.watchable(targets, split.unknown),
        )
    }
}
