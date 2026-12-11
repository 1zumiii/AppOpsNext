package dev.izumi.appopsnext.apps

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

internal sealed interface RequestedPermissions {
    data object Loading : RequestedPermissions
    data object Unavailable : RequestedPermissions
    data class Available(val names: Set<String>, val hasExclusiveUid: Boolean = false) : RequestedPermissions
}

/** The metadata of the installation selected in the app list. */
internal data class RequestedPermissionsKey(
    val userId: Int,
    val packageName: String,
    val uid: Int,
    val firstInstallTimeMillis: Long?,
    val lastUpdateTimeMillis: Long?,
)

internal class RequestedPermissionsCache(
    private val nowMillis: () -> Long,
) {
    private data class Entry(val permissions: RequestedPermissions.Available, val expiresAtMillis: Long?)

    private val entries = LinkedHashMap<RequestedPermissionsKey, Entry>(32, 0.75f, true)
    private val mutableRevision = MutableStateFlow(0L)
    val revision = mutableRevision.asStateFlow()

    @Synchronized
    fun get(key: RequestedPermissionsKey): RequestedPermissions.Available? {
        val entry = entries[key] ?: return null
        if (entry.expiresAtMillis != null && nowMillis() >= entry.expiresAtMillis) {
            entries.remove(key)
            return null
        }
        return entry.permissions
    }

    /** Reject a result read across an install, update or removal event. */
    @Synchronized
    fun put(
        key: RequestedPermissionsKey,
        permissions: RequestedPermissions.Available,
        atRevision: Long,
        crossUser: Boolean,
    ): Boolean {
        if (revision.value != atRevision) return false
        // Package callbacks cover the current user and visible managed profiles.
        // Revalidate other-user entries after a short interval on the next request.
        val expiresAt = if (crossUser) nowMillis() + CROSS_USER_TTL_MILLIS else null
        entries[key] = Entry(permissions, expiresAt)
        if (entries.size > MAX_ENTRIES) entries.remove(entries.keys.first())
        return true
    }

    @Synchronized
    fun invalidate(packageNames: Set<String>) {
        entries.keys.removeAll { it.packageName in packageNames }
        mutableRevision.value += 1
    }

    private companion object {
        const val MAX_ENTRIES = 32
        const val CROSS_USER_TTL_MILLIS = 60_000L
    }
}
