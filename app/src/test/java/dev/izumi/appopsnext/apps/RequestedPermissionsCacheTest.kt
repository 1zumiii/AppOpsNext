package dev.izumi.appopsnext.apps

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RequestedPermissionsCacheTest {
    private val app = RequestedPermissionsKey(0, "test.app", 10_001, 100L, 200L)
    private val noDeclarations = RequestedPermissions.Available(emptySet(), hasExclusiveUid = true)

    @Test
    fun `update and reinstall fingerprints and other users do not reuse the original answer`() {
        val cache = RequestedPermissionsCache { 0L }
        assertTrue(cache.put(app, noDeclarations, cache.revision.value, crossUser = false))

        assertEquals(noDeclarations, cache.get(app))
        assertNull(cache.get(app.copy(lastUpdateTimeMillis = 300L)))
        assertNull(cache.get(app.copy(firstInstallTimeMillis = 300L)))
        assertNull(cache.get(app.copy(userId = 10, uid = 1_010_001)))
    }

    @Test
    fun `invalidation removes cached declarations and rejects late in flight results`() {
        val cache = RequestedPermissionsCache { 0L }
        val before = cache.revision.value
        val other = app.copy(packageName = "test.other")
        val previous = RequestedPermissions.Available(setOf("permission.old"))
        cache.put(app, previous, before, crossUser = false)
        cache.put(other, noDeclarations, before, crossUser = false)

        cache.invalidate(setOf(app.packageName))
        assertFalse(cache.put(app, previous, before, crossUser = false))
        assertNull(cache.get(app))
        assertEquals(noDeclarations, cache.get(other))
        val updated = RequestedPermissions.Available(setOf("permission.new"), hasExclusiveUid = true)
        assertTrue(cache.put(app, updated, cache.revision.value, crossUser = false))
        assertEquals(updated, cache.get(app))
    }

    @Test
    fun `cross user cache expires when package callbacks may not be visible`() {
        var elapsed = 100L
        val cache = RequestedPermissionsCache { elapsed }
        val workApp = app.copy(userId = 10, uid = 1_010_001)
        val permissions = RequestedPermissions.Available(setOf("permission.work"))
        cache.put(workApp, permissions, cache.revision.value, crossUser = true)
        assertEquals(permissions, cache.get(workApp))

        elapsed += 60_000L
        assertNull(cache.get(workApp))
    }
}
