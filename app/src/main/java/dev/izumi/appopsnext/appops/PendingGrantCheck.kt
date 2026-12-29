package dev.izumi.appopsnext.appops

import android.content.pm.PackageManager
import dev.izumi.appopsnext.appops.command.AppOpMode
import dev.izumi.appopsnext.appops.model.AppOpModeChangeResult

/**
 * Tells a restriction that holds from one that ends with the next grant.
 *
 * Android ignores the operation of a permission the app does not hold, so a
 * restriction reads as applied. When the user grants the permission, Android
 * sets the mode again and the restriction is gone.
 */
class PendingGrantCheck internal constructor(
    private val requestedGrants: (packageName: String) -> Map<String, Boolean>?,
    private val grantedForOtherUser: suspend (packageName: String, uid: Int, permission: String) -> Boolean?,
) {
    constructor(
        packageManager: PackageManager,
        grantedForOtherUser: suspend (packageName: String, uid: Int, permission: String) -> Boolean?,
    ) : this(
        requestedGrants = { packageName -> packageManager.requestedGrants(packageName) },
        grantedForOtherUser = grantedForOtherUser,
    )

    /** [userId] null means the user this app runs in, whose grants the package manager shows. */
    suspend fun annotate(
        result: AppOpModeChangeResult,
        packageName: String,
        uid: Int,
        operationName: String,
        userId: Int? = null,
    ): AppOpModeChangeResult {
        if (result !is AppOpModeChangeResult.Success || result.appliedMode !in RESTRICTIONS) return result
        val permission = AppOpRuntimePermissionCatalog.requiredPermission(operationName) ?: return result
        val granted = if (userId == null) {
            requestedGrants(packageName)?.get(permission)
        } else {
            grantedForOtherUser(packageName, uid, permission)
        }
        // Null is an app that never asks for the permission, or a failed read.
        return if (granted == false) result.copy(awaitingGrant = true) else result
    }

    private companion object {
        val RESTRICTIONS = setOf(AppOpMode.IGNORE, AppOpMode.DENY)

        fun PackageManager.requestedGrants(packageName: String): Map<String, Boolean>? = runCatching {
            val info = getPackageInfo(
                packageName,
                PackageManager.PackageInfoFlags.of(PackageManager.GET_PERMISSIONS.toLong()),
            )
            info.requestedPermissions.orEmpty()
                .associateWith { checkPermission(it, packageName) == PackageManager.PERMISSION_GRANTED }
        }.getOrNull()
    }
}
