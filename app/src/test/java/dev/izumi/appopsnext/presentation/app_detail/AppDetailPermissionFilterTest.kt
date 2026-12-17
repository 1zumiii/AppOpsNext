package dev.izumi.appopsnext.presentation.app_detail

import android.Manifest
import dev.izumi.appopsnext.appops.command.AppOpMode
import dev.izumi.appopsnext.appops.model.AppOpEntry
import dev.izumi.appopsnext.appops.model.AppOpScope
import dev.izumi.appopsnext.apps.RequestedPermissions
import dev.izumi.appopsnext.apps.model.InstalledApp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AppDetailPermissionFilterTest {
    private val unknownPlatform = AppDetailPermissionFilter.PlatformEvidence()

    @Test
    fun `opening a detail waits for the preference and applicable relevance inputs`() {
        val filter = AppDetailPermissionFilter
        assertTrue(filter.rowsAreLoading(null, null, false, ""))
        assertTrue(filter.rowsAreLoading(true, RequestedPermissions.Loading, false, ""))
        assertTrue(filter.rowsAreLoading(true, RequestedPermissions.Available(emptySet()), false, ""))
        assertFalse(filter.rowsAreLoading(true, RequestedPermissions.Available(emptySet()), true, ""))
    }

    @Test
    fun `all permissions search and failed declaration reads never wait for a related result`() {
        val filter = AppDetailPermissionFilter
        assertFalse(filter.rowsAreLoading(false, null, false, ""))
        assertFalse(filter.rowsAreLoading(null, null, false, "camera"))
        assertFalse(filter.rowsAreLoading(true, RequestedPermissions.Loading, false, "camera"))
        assertFalse(filter.rowsAreLoading(true, RequestedPermissions.Unavailable, false, ""))
    }

    @Test
    fun `combines declarations real entries and management on an otherwise implicit list`() {
        val entries = listOf(
            AppOpEntry("RECORD_AUDIO", "default", "time=+1m ago", false),
            AppOpEntry("VENDOR_PRIVATE_OP", "ignore", null, true),
        )
        val related = AppDetailPermissionFilter.relatedOperations(
            declarations = setOf(Manifest.permission.CAMERA),
            snapshotEntries = entries,
            managedOperations = listOf("android:run_in_background", "android:post_notification"),
            permissionToOp = { null },
            platform = unknownPlatform,
        ).orEmpty()
        val allItems = AppOpDisplayCatalog.build(entries, "", Int::toString)

        assertEquals(
            setOf(
                "CAMERA", "READ_CLIPBOARD", "WRITE_CLIPBOARD", "RECORD_AUDIO",
                "VENDOR_PRIVATE_OP", "RUN_IN_BACKGROUND", "RUN_ANY_IN_BACKGROUND", "POST_NOTIFICATION",
            ),
            allItems.map { it.operationName }.filter { it in related }.toSet(),
        )
        assertTrue(allItems.single { it.operationName == "CAMERA" }.isImplicitDefault)
    }

    @Test
    fun `declared permissions do not expand to unrelated operations that share a control`() {
        val related = AppDetailPermissionFilter.relatedOperations(
            declarations = setOf(Manifest.permission.READ_SMS, Manifest.permission.ACCESS_WIFI_STATE, "test.custom"),
            snapshotEntries = emptyList(),
            managedOperations = emptyList(),
            permissionToOp = { if (it == "test.custom") "android:custom_op" else null },
            platform = unknownPlatform,
        ).orEmpty()

        assertTrue(related.containsAll(listOf("READ_SMS", "READ_ICC_SMS", "WIFI_SCAN", "COARSE_LOCATION", "CUSTOM_OP")))
        assertFalse("GPS" in related)
        assertFalse("MONITOR_LOCATION" in related)
        assertFalse("FINE_LOCATION" in related)
    }

    @Test
    fun `a recorded operation keeps its controller without expanding to siblings`() {
        val related = AppDetailPermissionFilter.relatedOperations(
            declarations = emptySet(),
            snapshotEntries = listOf(AppOpEntry("GPS", "allow", "rejectTime=+2m ago", false)),
            managedOperations = emptyList(),
            permissionToOp = { null },
            platform = unknownPlatform,
        ).orEmpty()

        assertEquals(
            setOf("GPS", "COARSE_LOCATION", "READ_CLIPBOARD", "WRITE_CLIPBOARD", "RUN_ANY_IN_BACKGROUND", "RUN_IN_BACKGROUND"),
            related,
        )
    }

    @Test
    fun `only confirmed and otherwise unsupported system UID denials are hidden`() {
        val entries = listOf(
            AppOpEntry("CAMERA", "ignore", null, true),
            AppOpEntry("RECORD_AUDIO", "ignore", null, true),
            AppOpEntry("READ_CONTACTS", "ignore", null, true),
            AppOpEntry("SEND_SMS", "ignore", null, true),
            AppOpEntry("SEND_SMS", "allow", null, false),
            AppOpEntry("FINE_LOCATION", "ignore", null, true),
            AppOpEntry("FINE_LOCATION", "default", "rejectTime=+2m ago", false),
            AppOpEntry("WRITE_CALENDAR", "ignore", null, false),
            AppOpEntry("POST_NOTIFICATION", "allow", null, false),
            AppOpEntry("SYSTEM_ALERT_WINDOW", "default", null, false),
            AppOpEntry("VENDOR_PRIVATE_OP", "ignore", null, true),
        )
        val permissions = mapOf(
            Manifest.permission.CAMERA to "CAMERA",
            Manifest.permission.RECORD_AUDIO to "RECORD_AUDIO",
            Manifest.permission.READ_CONTACTS to "READ_CONTACTS",
            Manifest.permission.SEND_SMS to "SEND_SMS",
            Manifest.permission.ACCESS_FINE_LOCATION to "FINE_LOCATION",
        )
        val defaults = entries.filter { it.name != "VENDOR_PRIVATE_OP" }.associate { it.name to AppOpMode.ALLOW }
        fun resolve(exclusiveUid: Boolean) = AppDetailPermissionFilter.relatedOperations(
            declarations = setOf(Manifest.permission.RECORD_AUDIO),
            snapshotEntries = entries,
            managedOperations = listOf("android:read_contacts"),
            permissionToOp = permissions::get,
            platform = AppDetailPermissionFilter.PlatformEvidence(defaults, exclusiveUid),
        ).orEmpty()

        assertEquals(
            setOf(
                "RECORD_AUDIO", "READ_CONTACTS", "SEND_SMS", "FINE_LOCATION", "WRITE_CALENDAR",
                "VENDOR_PRIVATE_OP", "READ_CLIPBOARD", "WRITE_CLIPBOARD",
                "RUN_ANY_IN_BACKGROUND", "RUN_IN_BACKGROUND",
            ),
            resolve(exclusiveUid = true),
        )
        assertTrue("CAMERA" in resolve(exclusiveUid = false))
    }

    @Test
    fun `successful empty declarations are distinct from a failed query`() {
        fun resolve(declarations: Set<String>?) =
            AppDetailPermissionFilter.relatedOperations(declarations, emptyList(), emptyList(), { null }, unknownPlatform)

        assertNull(resolve(null))
        assertEquals(
            setOf("READ_CLIPBOARD", "WRITE_CLIPBOARD", "RUN_ANY_IN_BACKGROUND", "RUN_IN_BACKGROUND"),
            resolve(emptySet()),
        )
    }

    @Test
    fun `declared special and platform-mapped ops appear as default rows even when snapshot is empty`() {
        val declarations = setOf(
            Manifest.permission.MANAGE_EXTERNAL_STORAGE,
            Manifest.permission.REQUEST_DELETE_PACKAGES,
            "android.permission.TURN_SCREEN_ON",
        )
        val platform = AppDetailPermissionFilter.PlatformEvidence(
            operationsByPermission = mapOf(
                "android.permission.TURN_SCREEN_ON" to listOf("TURN_SCREEN_ON"),
            ),
        )
        val declaredOps = dev.izumi.appopsnext.appops.AppOpRuntimePermissionCatalog.operationsForDeclarations(
            permissions = declarations,
            permissionToOp = { null },
            platformOperationsByPermission = platform.operationsByPermission,
        ).toList()
        val related = AppDetailPermissionFilter.relatedOperations(
            declarations = declarations,
            snapshotEntries = emptyList(),
            managedOperations = emptyList(),
            permissionToOp = { null },
            platform = platform,
        ).orEmpty()
        val items = AppOpDisplayCatalog.build(
            entries = emptyList(),
            query = "",
            labelResolver = Int::toString,
            extraOperations = declaredOps,
        )
        val visible = items.filter { it.operationName in related }.associateBy { it.operationName }

        for (op in listOf("MANAGE_EXTERNAL_STORAGE", "REQUEST_DELETE_PACKAGES", "TURN_SCREEN_ON")) {
            assertTrue("Expected $op in visible detail rows", op in visible)
            assertTrue("Expected $op to be implicit default", visible.getValue(op).isImplicitDefault)
        }
    }

    @Test
    fun `only UID scoped management is shared with sibling packages in the same user`() {
        val app = InstalledApp("Target", "test.target", 1_010_025, false, userId = 10)
        fun matches(packageName: String, uid: Int, scope: AppOpScope) =
            AppDetailPermissionFilter.matchesManagedTarget(app, packageName, uid, scope)

        assertTrue(matches("test.target", app.uid, AppOpScope.PACKAGE))
        assertFalse(matches("test.sibling", app.uid, AppOpScope.PACKAGE))
        assertTrue(matches("test.sibling", app.uid, AppOpScope.UID))
        assertFalse(matches("test.target", 10_025, AppOpScope.UID))
    }

    @Test
    fun `all permissions never filters rows even when a related set is known or cached`() {
        val related = setOf("CAMERA", "RUN_IN_BACKGROUND")
        for (showRelated in listOf(false, null)) {
            assertNull(AppDetailPermissionFilter.visibleRelatedOperations(showRelated, null, false, related))
            assertNull(AppDetailPermissionFilter.visibleRelatedOperations(showRelated, related, true, related))
        }
        assertEquals(related, AppDetailPermissionFilter.visibleRelatedOperations(true, null, false, related))
        val cached = setOf("CAMERA")
        assertEquals(cached, AppDetailPermissionFilter.visibleRelatedOperations(true, cached, true, related))
    }
}
