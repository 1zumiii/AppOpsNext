package dev.izumi.appopsnext.appops

import dev.izumi.appopsnext.appops.changes.AppOpChangeRecords
import dev.izumi.appopsnext.appops.changes.AppOpModeChange
import dev.izumi.appopsnext.appops.command.AppOpMode
import dev.izumi.appopsnext.appops.model.AppOpIdentifier
import dev.izumi.appopsnext.appops.model.AppOpModeChangePhase
import dev.izumi.appopsnext.appops.model.AppOpModeChangeResult
import dev.izumi.appopsnext.appops.model.AppOpScope
import dev.izumi.appopsnext.appops.model.AppOpsRestorationStatus
import dev.izumi.appopsnext.guard.GuardChecker
import dev.izumi.appopsnext.guard.GuardRule
import dev.izumi.appopsnext.guard.GuardRuleState
import dev.izumi.appopsnext.guard.GuardWriteTarget
import dev.izumi.appopsnext.templates.PermissionTemplateDefaults
import dev.izumi.appopsnext.temporary.TemporaryAllow
import dev.izumi.appopsnext.temporary.TemporaryAllowWriter
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** What a write leaves the system enforcing, on a device that follows the AOSP rules. */
class WriteEffectTest {
    private val clipboard = "READ_CLIPBOARD"

    @Test
    fun `system default lets the clipboard work again`() = runBlocking {
        val device = AospAppOpsDevice()
        device.apply(clipboard, AppOpMode.IGNORE)
        assertEquals("ignore", device.enforced(clipboard))

        assertSuccess(device.apply(clipboard, AppOpMode.DEFAULT))

        assertEquals("allow", device.enforced(clipboard))
        assertTrue(device.packageModes.isEmpty())
    }

    @Test
    fun `the preset rules of a new template change nothing for an app at its defaults`() = runBlocking {
        val device = AospAppOpsDevice()
        device.used += clipboard

        for (rule in PermissionTemplateDefaults.commonRules) {
            assertSuccess(device.apply(rule.stableOperationName.substringAfter(':').uppercase(), rule.mode))
        }

        assertTrue(device.writes.isEmpty())
        assertEquals("allow", device.enforced(clipboard))
    }

    @Test
    fun `a stored MODE_DEFAULT of an earlier version is cleared by allow and by system default`() = runBlocking {
        for (mode in listOf(AppOpMode.ALLOW, AppOpMode.DEFAULT)) {
            val device = AospAppOpsDevice()
            device.packageModes[clipboard] = "default"

            assertSuccess(device.apply(clipboard, mode))

            assertEquals("allow", device.enforced(clipboard))
        }
    }

    @Test
    fun `an operation with MODE_DEFAULT as its own default still resets to it`() = runBlocking {
        val device = AospAppOpsDevice()
        device.apply("MANAGE_EXTERNAL_STORAGE", AppOpMode.IGNORE)

        assertSuccess(device.apply("MANAGE_EXTERNAL_STORAGE", AppOpMode.DEFAULT))

        assertEquals("default", device.enforced("MANAGE_EXTERNAL_STORAGE"))
    }

    @Test
    fun `a controlled operation is refused and its controller stays as it was`() = runBlocking {
        for (scope in AppOpScope.entries) {
            val device = AospAppOpsDevice()

            val failure = device.apply("WIFI_SCAN", AppOpMode.IGNORE, scope).result as AppOpModeChangeResult.Failure

            assertEquals(AppOpModeChangePhase.APPLY_REQUESTED, failure.phase)
            assertEquals(AppOpsRestorationStatus.NOT_REQUIRED, failure.restorationStatus)
            assertTrue(device.writes.isEmpty())
            assertEquals("foreground", device.enforced("COARSE_LOCATION"))
        }
    }

    @Test
    fun `restoring an absent uid mode does not leave the permission revoked`() = runBlocking {
        val device = AospAppOpsDevice()

        // Foreground does not hold for a permission without a while-in-use grant.
        val outcome = device.apply("READ_CONTACTS", AppOpMode.FOREGROUND, AppOpScope.UID)

        assertTrue(outcome.result is AppOpModeChangeResult.Failure)
        assertEquals("allow", device.enforced("READ_CONTACTS"))
    }

    @Test
    fun `a restriction of a granted camera takes effect`() = runBlocking {
        val device = AospAppOpsDevice()

        val outcome = device.apply("CAMERA", AppOpMode.IGNORE)

        assertSuccess(outcome)
        assertEquals(AppOpScope.UID, outcome.appliedScope)
        assertEquals("ignore", device.enforced("CAMERA"))
    }

    @Test
    fun `a package write under a uid mode reaches the uid`() = runBlocking {
        val device = AospAppOpsDevice()
        device.uidModes["MANAGE_EXTERNAL_STORAGE"] = "allow"

        assertSuccess(device.apply("MANAGE_EXTERNAL_STORAGE", AppOpMode.IGNORE))

        assertEquals("ignore", device.enforced("MANAGE_EXTERNAL_STORAGE"))
    }

    @Test
    fun `allow lifts a restriction set at both scopes`() = runBlocking {
        for (scope in AppOpScope.entries) {
            val device = AospAppOpsDevice()
            device.uidModes["RUN_ANY_IN_BACKGROUND"] = "ignore"
            device.packageModes["RUN_ANY_IN_BACKGROUND"] = "ignore"

            assertSuccess(device.apply("RUN_ANY_IN_BACKGROUND", AppOpMode.ALLOW, scope))

            assertEquals("allow", device.enforced("RUN_ANY_IN_BACKGROUND"))
        }
    }

    @Test
    fun `a shared uid mode is reported instead of a success without effect`() = runBlocking {
        val device = AospAppOpsDevice(packages = listOf(AospAppOpsDevice.PACKAGE, "com.sibling"))
        device.uidModes["MANAGE_EXTERNAL_STORAGE"] = "allow"

        val failure = device.apply("MANAGE_EXTERNAL_STORAGE", AppOpMode.IGNORE).result as AppOpModeChangeResult.Failure

        assertEquals(AppOpModeChangePhase.COVERED_BY_SHARED_UID, failure.phase)
        assertEquals(AppOpMode.ALLOW, failure.observedMode)
        assertTrue(device.writes.isEmpty())
    }

    @Test
    fun `contacts can be restricted and allowed again`() = runBlocking {
        val device = AospAppOpsDevice()

        assertSuccess(device.apply("READ_CONTACTS", AppOpMode.IGNORE))
        assertEquals("ignore", device.enforced("READ_CONTACTS"))

        assertSuccess(device.apply("READ_CONTACTS", AppOpMode.ALLOW, AppOpScope.UID))
        assertEquals("allow", device.enforced("READ_CONTACTS"))
    }

    @Test
    fun `allow lifts the restriction of a camera granted while in use`() = runBlocking {
        for (scope in AppOpScope.entries) {
            val device = AospAppOpsDevice()
            assertSuccess(device.apply("CAMERA", AppOpMode.IGNORE))

            assertSuccess(device.apply("CAMERA", AppOpMode.ALLOW, scope))

            assertEquals("foreground", device.enforced("CAMERA"))
        }
    }

    @Test
    fun `allow is met by a grant that ends at while in use`() = runBlocking {
        for (packages in listOf(listOf(AospAppOpsDevice.PACKAGE), listOf(AospAppOpsDevice.PACKAGE, "com.sibling"))) {
            val device = AospAppOpsDevice(packages = packages)

            val result = device.apply("CAMERA", AppOpMode.ALLOW).result

            assertEquals(AppOpModeChangeResult.Success(AppOpMode.FOREGROUND, AppOpMode.FOREGROUND), result)
            assertEquals("foreground", device.enforced("CAMERA"))
        }
    }

    @Test
    fun `allow of a permission the app does not hold still fails`() = runBlocking {
        val device = AospAppOpsDevice(granted = false)

        assertTrue(device.apply("CAMERA", AppOpMode.ALLOW).result is AppOpModeChangeResult.Failure)
        assertEquals("ignore", device.enforced("CAMERA"))
    }

    @Test
    fun `system default of a template undoes its restriction`() = runBlocking {
        for (dropsDerivedWrites in listOf(false, true)) {
            for ((operation, derived) in listOf("CAMERA" to "foreground", "READ_CONTACTS" to "allow")) {
                val device = AospAppOpsDevice(dropsDerivedWrites = dropsDerivedWrites)
                assertSuccess(device.apply(operation, AppOpMode.IGNORE))
                assertEquals("ignore", device.enforced(operation))

                val outcome = device.apply(operation, AppOpMode.DEFAULT)

                assertSuccess(outcome)
                assertEquals(AppOpScope.UID, outcome.appliedScope)
                assertEquals(derived, device.enforced(operation))
            }
        }
    }

    @Test
    fun `system default clears a restriction at both scopes and keeps an allowed uid`() = runBlocking {
        val background = "RUN_ANY_IN_BACKGROUND"
        val restricted = AospAppOpsDevice()
        restricted.uidModes[background] = "ignore"
        restricted.packageModes[background] = "ignore"
        assertSuccess(restricted.apply(background, AppOpMode.DEFAULT))
        assertTrue(restricted.uidModes[background] == null && restricted.packageModes[background] == null)

        val storage = "MANAGE_EXTERNAL_STORAGE"
        val allowed = AospAppOpsDevice()
        allowed.uidModes[storage] = "allow"
        assertSuccess(allowed.apply(storage, AppOpMode.DEFAULT))
        assertEquals("allow", allowed.enforced(storage))
    }

    @Test
    fun `system default is met by a permission the app does not hold`() = runBlocking {
        for (packages in listOf(listOf(AospAppOpsDevice.PACKAGE), listOf(AospAppOpsDevice.PACKAGE, "com.sibling"))) {
            val device = AospAppOpsDevice(granted = false, packages = packages)

            val result = device.apply("CAMERA", AppOpMode.DEFAULT).result as AppOpModeChangeResult.Success

            assertEquals(AppOpMode.DEFAULT, result.appliedMode)
            assertTrue(device.writes.isEmpty())
        }
    }

    @Test
    fun `system default under a restricted shared uid is reported`() = runBlocking {
        val device = AospAppOpsDevice(packages = listOf(AospAppOpsDevice.PACKAGE, "com.sibling"))
        device.uidModes["RUN_ANY_IN_BACKGROUND"] = "ignore"

        val failure = device.apply("RUN_ANY_IN_BACKGROUND", AppOpMode.DEFAULT).result as AppOpModeChangeResult.Failure

        assertEquals(AppOpModeChangePhase.COVERED_BY_SHARED_UID, failure.phase)
        assertTrue(device.writes.isEmpty())
    }

    @Test
    fun `a write android has no reason to put back is read once`() = runBlocking {
        val id = identifier("READ_CONTACTS")
        suspend fun reads(scope: AppOpScope, mode: AppOpMode): Int {
            val device = AospAppOpsDevice()
            if (mode != AppOpMode.IGNORE) device.packageModes["READ_CONTACTS"] = "ignore"
            device.repository.applyMode(AospAppOpsDevice.PACKAGE, id, scope, mode)
            return device.reads
        }

        // The original and the result.
        assertEquals(2, reads(AppOpScope.PACKAGE, AppOpMode.ALLOW))
        assertEquals(2, reads(AppOpScope.PACKAGE, AppOpMode.DEFAULT))
        assertEquals(2, reads(AppOpScope.UID, AppOpMode.IGNORE))
        assertTrue(reads(AppOpScope.PACKAGE, AppOpMode.IGNORE) > 2)
    }

    @Test
    fun `system default hands a restricted permission back to android`() = runBlocking {
        for ((operation, derived) in listOf("CAMERA" to "foreground", "READ_CONTACTS" to "allow")) {
            val device = AospAppOpsDevice()
            device.apply(operation, AppOpMode.IGNORE)

            assertSuccess(device.apply(operation, AppOpMode.DEFAULT, AppOpScope.UID))

            assertEquals(derived, device.enforced(operation))
        }
    }

    @Test
    fun `a package mode android puts back is not reported as applied`() = runBlocking {
        // The shared UID leaves only the package scope, where the restriction does not last.
        val device = AospAppOpsDevice(packages = listOf(AospAppOpsDevice.PACKAGE, "com.sibling"))

        val outcome = device.apply("READ_CONTACTS", AppOpMode.IGNORE)

        assertTrue(outcome.result is AppOpModeChangeResult.Failure)
        assertEquals("allow", device.enforced("READ_CONTACTS"))
    }

    @Test
    fun `a restriction before the grant is marked and ends with it`() = runBlocking {
        val device = AospAppOpsDevice(granted = false)
        val check = PendingGrantCheck(
            requestedGrants = { mapOf("android.permission.CAMERA" to device.granted) },
            grantedForOtherUser = { _, _, _ -> error("Unused") },
        )
        suspend fun restrict() = check.annotate(
            device.apply("CAMERA", AppOpMode.IGNORE).result, AospAppOpsDevice.PACKAGE, AospAppOpsDevice.UID, "android:camera",
        ) as AppOpModeChangeResult.Success

        assertTrue(restrict().awaitingGrant)
        device.grant()
        assertEquals("foreground", device.enforced("CAMERA"))

        assertFalse(restrict().awaitingGrant)
        assertEquals("ignore", device.enforced("CAMERA"))
    }

    @Test
    fun `a temporary allow of a restricted permission is put back`() = runBlocking {
        val device = AospAppOpsDevice()
        device.apply("READ_CONTACTS", AppOpMode.IGNORE)
        val target = GuardWriteTarget(AospAppOpsDevice.PACKAGE, AospAppOpsDevice.UID, "READ_CONTACTS")
        val id = identifier("READ_CONTACTS")
        val repository = device.repository
        suspend fun packageMode() =
            repository.readResolvedMode(target.packageName, id, AppOpScope.PACKAGE, effective = false)
        var saved: TemporaryAllow? = null

        repository.withWriteTransaction { transaction ->
            TemporaryAllowWriter(packagesForUid = { device.packages }).allow(
                target, AppOpScope.UID, AppOpMode.IGNORE,
                readMode = { repository.readMode(target.packageName, id, it) },
                packageAllows = { packageMode() == AppOpMode.ALLOW },
                stage = { saved = it; true },
                clear = { saved = null },
                save = { saved = it },
            ) { scope, original, acceptUidDefault ->
                transaction.changeMode(
                    target.packageName, id, scope, original, AppOpMode.ALLOW,
                    requireExactOriginalMode = true, acceptUidDefaultForAllow = acceptUidDefault,
                )
            }
        }
        assertEquals("allow", device.enforced("READ_CONTACTS"))

        val entry = requireNotNull(saved)
        val observed = repository.readMode(target.packageName, id, entry.scope)
        val finished = repository.withWriteTransaction { transaction ->
            entry.restoreIfStillAllowed(observed, { packageMode() }) { scope, original ->
                transaction.changeMode(
                    target.packageName, id, scope, requireNotNull(observed), original, requireExactOriginalMode = true,
                ) is AppOpModeChangeResult.Success
            }
        }
        assertTrue(finished)
        assertEquals("ignore", device.enforced("READ_CONTACTS"))
    }

    @Test
    fun `a change back to system default leaves no change record`() {
        fun change(original: AppOpMode, applied: AppOpMode) = AppOpModeChange(
            AospAppOpsDevice.PACKAGE, null, identifier(clipboard), AppOpScope.PACKAGE, original, applied,
            platformDefault = AppOpMode.ALLOW,
        )
        val restricted = AppOpChangeRecords.merge(emptyList(), change(AppOpMode.DEFAULT, AppOpMode.IGNORE), 0, 1)
        assertEquals(1, restricted.size)

        assertTrue(AppOpChangeRecords.merge(restricted, change(AppOpMode.IGNORE, AppOpMode.ALLOW), 0, 2).isEmpty())
    }

    @Test
    fun `a guarded package rule met by a uid mode is not restored again`() = runBlocking {
        val device = AospAppOpsDevice()
        device.uidModes["RUN_ANY_IN_BACKGROUND"] = "ignore"

        val result = guard(device, "RUN_ANY_IN_BACKGROUND", AppOpMode.IGNORE)

        assertTrue(result.events.isEmpty())
    }

    @Test
    fun `a guarded default holds without a record but not with a stored MODE_DEFAULT`() = runBlocking {
        val device = AospAppOpsDevice()
        assertTrue(guard(device, clipboard, AppOpMode.DEFAULT).events.isEmpty())
        assertTrue(guard(device, clipboard, AppOpMode.ALLOW).events.isEmpty())

        device.packageModes[clipboard] = "default"
        assertEquals(1, guard(device, clipboard, AppOpMode.ALLOW).events.size)
    }

    private suspend fun guard(device: AospAppOpsDevice, operation: String, expected: AppOpMode): GuardChecker.Result {
        val rule = GuardRule(
            AospAppOpsDevice.PACKAGE, AospAppOpsDevice.UID, identifier(operation).stableName,
            AppOpScope.PACKAGE, expected, autoRestore = false,
        )
        return GuardChecker(
            readMode = {
                device.repository.readResolvedMode(
                    it.packageName, identifier(operation), it.scope, effective = it.expectedMode != AppOpMode.DEFAULT,
                )
            },
            restore = { false },
            platformDefaultOf = { device.defaultMode(operation) },
        ).check(listOf(rule), emptyMap<String, GuardRuleState>())
    }

    private fun identifier(operation: String) = AppOpIdentifier("android:${operation.lowercase()}", operation)

    private fun assertSuccess(outcome: AdaptiveScopeModeChangeOutcome) =
        assertTrue("${outcome.result}", outcome.result is AppOpModeChangeResult.Success)
}
