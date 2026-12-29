package dev.izumi.appopsnext.appops

import dev.izumi.appopsnext.appops.command.AppOpMode
import dev.izumi.appopsnext.appops.model.AppOpModeChangePhase
import dev.izumi.appopsnext.appops.model.AppOpModeChangeResult
import dev.izumi.appopsnext.appops.model.AppOpScope
import dev.izumi.appopsnext.appops.model.AppOpsRestorationStatus
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AdaptiveScopeModeChangeExecutorTest {
    @Test
    fun `successful preferred scope is not retried`() = runBlocking {
        val scopes = mutableListOf<AppOpScope>()
        val executor = executorFor("example.app")

        val outcome = executor.execute(
            packageName = "example.app",
            uid = 10_123,
            preferredScope = AppOpScope.PACKAGE,
            requestedMode = AppOpMode.IGNORE,
            readMode = { null },
        ) { scope ->
            scopes += scope
            success()
        }

        assertEquals(listOf(AppOpScope.PACKAGE), scopes)
        assertEquals(AppOpScope.PACKAGE, outcome.appliedScope)
        assertFalse(outcome.fallbackAttempted)
    }

    @Test
    fun `safe package rejection retries unique uid`() = runBlocking {
        val scopes = mutableListOf<AppOpScope>()
        val executor = executorFor("example.app")

        val outcome = executor.execute(
            packageName = "example.app",
            uid = 10_123,
            preferredScope = AppOpScope.PACKAGE,
            requestedMode = AppOpMode.IGNORE,
            readMode = { null },
        ) { scope ->
            scopes += scope
            if (scope == AppOpScope.PACKAGE) rejected() else success()
        }

        assertEquals(
            listOf(AppOpScope.PACKAGE, AppOpScope.UID),
            scopes,
        )
        assertEquals(AppOpScope.UID, outcome.appliedScope)
        assertTrue(outcome.fallbackAttempted)
    }

    @Test
    fun `shared uid prevents transparent uid fallback`() = runBlocking {
        val scopes = mutableListOf<AppOpScope>()
        val executor = AdaptiveScopeModeChangeExecutor {
            listOf("example.app", "sibling.app")
        }

        val outcome = executor.execute(
            packageName = "example.app",
            uid = 10_123,
            preferredScope = AppOpScope.PACKAGE,
            requestedMode = AppOpMode.IGNORE,
            readMode = { null },
        ) { scope ->
            scopes += scope
            rejected()
        }

        assertEquals(listOf(AppOpScope.PACKAGE), scopes)
        assertEquals(AppOpScope.PACKAGE, outcome.appliedScope)
        assertFalse(outcome.fallbackAttempted)
    }

    @Test
    fun `shared uid already at requested mode counts as success`() =
        runBlocking {
            val appliedScopes = mutableListOf<AppOpScope>()
            val readScopes = mutableListOf<AppOpScope>()
            val executor = AdaptiveScopeModeChangeExecutor {
                listOf("example.app", "sibling.app")
            }

            val outcome = executor.execute(
                packageName = "example.app",
                uid = 10_123,
                preferredScope = AppOpScope.PACKAGE,
                requestedMode = AppOpMode.IGNORE,
                readMode = { scope ->
                    readScopes += scope
                    AppOpMode.IGNORE
                },
            ) { scope ->
                appliedScopes += scope
                rejected()
            }

            assertEquals(emptyList<AppOpScope>(), appliedScopes)
            assertEquals(listOf(AppOpScope.UID), readScopes)
            assertEquals(AppOpScope.UID, outcome.appliedScope)
            assertEquals(
                AppOpModeChangeResult.Success(
                    originalMode = AppOpMode.IGNORE,
                    appliedMode = AppOpMode.IGNORE,
                ),
                outcome.result,
            )
            assertTrue(outcome.fallbackAttempted)
        }

    @Test
    fun `uid rejection does not fall back to covered package scope`() =
        runBlocking {
            val scopes = mutableListOf<AppOpScope>()
            val executor = AdaptiveScopeModeChangeExecutor {
                listOf("example.app", "sibling.app")
            }

            val outcome = executor.execute(
                packageName = "example.app",
                uid = 10_123,
                preferredScope = AppOpScope.UID,
                requestedMode = AppOpMode.IGNORE,
                readMode = { null },
            ) { scope ->
                scopes += scope
                if (scope == AppOpScope.UID) rejected() else success()
            }

            assertEquals(
                listOf(AppOpScope.UID),
                scopes,
            )
            assertEquals(AppOpScope.UID, outcome.appliedScope)
            assertEquals(rejected(), outcome.result)
            assertFalse(outcome.fallbackAttempted)
        }

    @Test
    fun `unsafe failure is never retried`() = runBlocking {
        val scopes = mutableListOf<AppOpScope>()
        val executor = executorFor("example.app")
        val unsafeFailure = AppOpModeChangeResult.Failure(
            phase = AppOpModeChangePhase.RESTORE_ORIGINAL,
            originalMode = AppOpMode.DEFAULT,
            observedMode = null,
            restorationStatus = AppOpsRestorationStatus.FAILED,
        )

        val outcome = executor.execute(
            packageName = "example.app",
            uid = 10_123,
            preferredScope = AppOpScope.PACKAGE,
            requestedMode = AppOpMode.IGNORE,
            readMode = { null },
        ) { scope ->
            scopes += scope
            unsafeFailure
        }

        assertEquals(listOf(AppOpScope.PACKAGE), scopes)
        assertEquals(unsafeFailure, outcome.result)
        assertFalse(outcome.fallbackAttempted)
    }

    @Test
    fun `default request resets package record even when uid reads default`() = runBlocking {
        val scopes = mutableListOf<AppOpScope>()
        var packageMode = AppOpMode.IGNORE
        val outcome = executorFor("example.app").execute(
            packageName = "example.app",
            uid = 10_123,
            preferredScope = AppOpScope.PACKAGE,
            requestedMode = AppOpMode.DEFAULT,
            readMode = { AppOpMode.DEFAULT },
        ) { scope ->
            scopes += scope
            val original = packageMode
            packageMode = AppOpMode.DEFAULT
            AppOpModeChangeResult.Success(original, packageMode)
        }
        assertEquals(listOf(AppOpScope.PACKAGE), scopes)
        assertEquals(AppOpMode.DEFAULT, packageMode)
        assertEquals(AppOpScope.PACKAGE, outcome.appliedScope)
        assertFalse(outcome.fallbackAttempted)
    }

    @Test
    fun `failed default reset cannot fall back to an unrelated uid record`() = runBlocking {
        for (packages in listOf(listOf("example.app"), listOf("example.app", "sibling.app"))) {
            val scopes = mutableListOf<AppOpScope>()
            val outcome = AdaptiveScopeModeChangeExecutor { packages }.execute(
                packageName = "example.app",
                uid = 10_123,
                preferredScope = AppOpScope.PACKAGE,
                requestedMode = AppOpMode.DEFAULT,
                readMode = { AppOpMode.DEFAULT },
            ) { scope ->
                scopes += scope
                rejected()
            }
            assertEquals(listOf(AppOpScope.PACKAGE), scopes)
            assertEquals(rejected(), outcome.result)
            assertFalse(outcome.fallbackAttempted)
        }
    }

    @Test
    fun `a blocked write under a uid mode retries through the permission flag`() = runBlocking {
        val scopes = mutableListOf<AppOpScope>()
        val flagPermissions = mutableListOf<String>()
        val executor = executorFor("example.app")

        val outcome = executor.execute(
            packageName = "example.app",
            uid = 10_123,
            preferredScope = AppOpScope.PACKAGE,
            requestedMode = AppOpMode.IGNORE,
            readMode = { AppOpMode.ALLOW },
            revokedCompatRetry = RevokedCompatRetry("android:camera") { permission ->
                flagPermissions += permission
                success()
            },
        ) { scope ->
            scopes += scope
            rejected()
        }

        assertEquals(listOf(AppOpScope.UID), scopes)
        assertEquals(listOf("android.permission.CAMERA"), flagPermissions)
        assertTrue(outcome.result is AppOpModeChangeResult.Success)
        assertEquals(AppOpScope.UID, outcome.appliedScope)
        assertTrue(outcome.permissionFlagApplied)
    }

    @Test
    fun `a permission restriction tries the uid first and the package after a rejection`() = runBlocking {
        val scopes = mutableListOf<AppOpScope>()

        val outcome = executorFor("example.app").execute(
            packageName = "example.app",
            uid = 10_123,
            preferredScope = AppOpScope.PACKAGE,
            requestedMode = AppOpMode.IGNORE,
            readMode = { AppOpMode.DEFAULT },
            revokedCompatRetry = RevokedCompatRetry("android:read_contacts") { error("no flag is needed") },
        ) { scope ->
            scopes += scope
            if (scope == AppOpScope.UID) rejected() else success()
        }

        assertEquals(listOf(AppOpScope.UID, AppOpScope.PACKAGE), scopes)
        assertEquals(AppOpScope.PACKAGE, outcome.appliedScope)
        assertTrue(outcome.result is AppOpModeChangeResult.Success)
    }

    @Test
    fun `shared uid package writes never reach the uid wide flag`() = runBlocking {
        val executor = AdaptiveScopeModeChangeExecutor {
            listOf("example.app", "example.sibling")
        }

        val outcome = executor.execute(
            packageName = "example.app",
            uid = 10_123,
            preferredScope = AppOpScope.PACKAGE,
            requestedMode = AppOpMode.IGNORE,
            readMode = { AppOpMode.ALLOW },
            revokedCompatRetry = RevokedCompatRetry("android:camera") {
                error("flag must not be used")
            },
        ) { error("a covered package write must not run") }

        assertTrue(outcome.result is AppOpModeChangeResult.Failure)
        assertEquals(AppOpScope.PACKAGE, outcome.appliedScope)
        assertFalse(outcome.permissionFlagApplied)
        assertEquals(
            AppOpModeChangePhase.COVERED_BY_SHARED_UID,
            (outcome.result as AppOpModeChangeResult.Failure).phase,
        )
    }

    @Test
    fun `explicit uid writes may use the flag for a shared uid`() = runBlocking {
        val executor = AdaptiveScopeModeChangeExecutor {
            listOf("example.app", "example.sibling")
        }

        val outcome = executor.execute(
            packageName = "example.app",
            uid = 10_123,
            preferredScope = AppOpScope.UID,
            requestedMode = AppOpMode.IGNORE,
            readMode = { AppOpMode.ALLOW },
            revokedCompatRetry = RevokedCompatRetry("CAMERA") { success() },
        ) { rejected() }

        assertTrue(outcome.permissionFlagApplied)
        assertEquals(AppOpScope.UID, outcome.appliedScope)
    }

    private fun executorFor(packageName: String) =
        AdaptiveScopeModeChangeExecutor { listOf(packageName) }

    private fun success() = AppOpModeChangeResult.Success(
        originalMode = AppOpMode.DEFAULT,
        appliedMode = AppOpMode.IGNORE,
    )

    private fun rejected() = AppOpModeChangeResult.Failure(
        phase = AppOpModeChangePhase.VERIFY_REQUESTED,
        originalMode = AppOpMode.DEFAULT,
        observedMode = AppOpMode.ALLOW,
        restorationStatus = AppOpsRestorationStatus.SUCCEEDED,
    )
}
