package dev.izumi.appopsnext.appops

import dev.izumi.appopsnext.appops.command.AppOpMode
import dev.izumi.appopsnext.appops.model.AppOpIdentifier
import dev.izumi.appopsnext.appops.model.AppOpNames
import dev.izumi.appopsnext.appops.model.AppOpScope
import dev.izumi.appopsnext.appops.model.ShellCommandResult

/**
 * One app on a device that follows the AppOpsService and PermissionPolicyService
 * rules of AOSP 13 to 15:
 *
 * - A write goes to the operation's switch op, a read answers for the op itself.
 * - A mode equal to the platform's own is dropped instead of stored, while
 *   `MODE_DEFAULT` is stored like any other.
 * - A UID mode hides the package mode.
 * - A UID write marks a granted runtime permission as revoked unless it allows.
 * - The mode of a runtime-permission operation follows the grant a moment later.
 */
internal class AospAppOpsDevice(
    granted: Boolean = true,
    val packages: List<String> = listOf(PACKAGE),
    /**
     * Android 16 builds that derive runtime-permission operations: AppOps writes
     * for them have no effect, and precise location keeps approximate available.
     */
    private val dropsDerivedWrites: Boolean = false,
) : PrivilegedAppOpsGateway {
    var granted = granted
        private set
    val packageModes = mutableMapOf<String, String>()
    val uidModes = mutableMapOf<String, String>()
    val writes = mutableListOf<String>()

    /** Operations with an access on record, which `cmd appops get` lists without a stored mode. */
    val used = mutableSetOf<String>()
    var reads = 0
        private set
    private val revokedCompat = mutableSetOf<String>()
    private var readsUntilSync = -1

    val repository = AppOpsRepository(
        privilegedGateway = this,
        defaultModeOf = ::defaultMode,
        settleMillis = 1,
    )

    init {
        sync()
    }

    fun defaultMode(operation: String): AppOpMode = when (operation) {
        "MANAGE_EXTERNAL_STORAGE" -> AppOpMode.DEFAULT
        else -> AppOpMode.ALLOW
    }

    /** What the system enforces, `noteOperation` in AppOpsService. */
    fun enforced(operation: String): String {
        val op = switchOf(operation)
        return uidModes[op] ?: packageModes[op] ?: defaultMode(op).shellValue
    }

    fun grant() {
        granted = true
        revokedCompat.clear()
        sync()
    }

    suspend fun apply(
        operation: String,
        mode: AppOpMode,
        scope: AppOpScope = AppOpScope.PACKAGE,
    ): AdaptiveScopeModeChangeOutcome = repository.withWriteTransaction { transaction ->
        val id = AppOpIdentifier(AppOpNames.stableName(operation), operation)
        AdaptiveScopeModeChangeExecutor(
            permissionGrant = repository::isRuntimePermissionGranted,
        ) { packages }.execute(
            packageName = PACKAGE,
            uid = UID,
            preferredScope = scope,
            requestedMode = mode,
            readMode = { repository.readMode(PACKAGE, id, it) },
            revokedCompatRetry = RevokedCompatRetry(id.stableName) { permission ->
                transaction.applyRevokedCompat(PACKAGE, UID, id, permission, mode)
            },
        ) { transaction.applyMode(PACKAGE, id, it, mode) }
            // The system catches up after the last read of a write, too.
            .also { sync() }
    }

    override suspend fun getPackageOps(packageName: String) = error("Unused")

    override suspend fun getPackageOp(packageName: String, operationName: String): ShellCommandResult {
        reads++
        if (readsUntilSync == 0) sync()
        readsUntilSync--
        val lines = buildList {
            uidModes[operationName]?.let { add("Uid mode: $operationName: $it") }
            if (operationName in packageModes || operationName in used) {
                add("$operationName: ${packageModes[operationName] ?: defaultMode(operationName).shellValue}")
            }
            if (isEmpty()) add("No operations.")
        }
        return success(lines.joinToString("\n"))
    }

    override suspend fun setPackageOpMode(packageName: String, operationName: String, mode: AppOpMode): ShellCommandResult {
        val op = switchOf(operationName)
        writes += "package $op ${mode.shellValue}"
        if (dropsDerivedWrites && op in GRANTED_MODES) return success()
        used += op
        store(packageModes, op, mode)
        readsUntilSync = 1
        return success()
    }

    override suspend fun setUidOpMode(packageName: String, operationName: String, mode: AppOpMode): ShellCommandResult {
        val op = switchOf(operationName)
        writes += "uid $op ${mode.shellValue}"
        if (dropsDerivedWrites && op in GRANTED_MODES) return success()
        if (granted && op in GRANTED_MODES) {
            if (mode == AppOpMode.ALLOW || mode.shellValue == GRANTED_MODES[op]) revokedCompat -= op else revokedCompat += op
        }
        store(uidModes, op, mode)
        readsUntilSync = 1
        return success()
    }

    override suspend fun getPackagePermissions(packageName: String): ShellCommandResult {
        val permissions = PERMISSIONS.entries.joinToString("\n") { (op, permission) ->
            val flags = if (op in revokedCompat) "REVOKED_COMPAT|USER_SET" else "USER_SET"
            "        $permission: granted=$granted, flags=[ $flags]"
        }
        return success(
            "Packages:\n  Package [$packageName] (1a2b3c):\n" +
                "    User 0: ceDataInode=0 installed=true\n      runtime permissions:\n$permissions",
        )
    }

    override suspend fun setRevokedCompat(
        userId: Int,
        packageName: String,
        permissionName: String,
        revoked: Boolean,
    ): ShellCommandResult {
        val op = PERMISSIONS.entries.single { it.value == permissionName }.key
        if (revoked) revokedCompat += op else revokedCompat -= op
        readsUntilSync = 1
        return success()
    }

    private fun sync() {
        for ((op, grantedMode) in GRANTED_MODES) {
            val keptByFine = dropsDerivedWrites && op == "COARSE_LOCATION" && "FINE_LOCATION" !in revokedCompat
            val mode = if (!granted || (op in revokedCompat && !keptByFine)) "ignore" else grantedMode
            if (enforced(op) == mode) continue
            if (mode == defaultMode(op).shellValue) uidModes -= op else uidModes[op] = mode
            if (enforced(op) != mode) packageModes -= op
        }
    }

    private fun store(modes: MutableMap<String, String>, op: String, mode: AppOpMode) {
        if (mode == defaultMode(op)) modes -= op else modes[op] = mode.shellValue
    }

    private fun switchOf(operation: String) = if (operation == "WIFI_SCAN") "COARSE_LOCATION" else operation

    private fun success(output: String = "") = ShellCommandResult(0, output, "", timedOut = false)

    companion object {
        const val PACKAGE = "com.example.app"
        const val UID = 10_123

        /** The mode Android derives from the grant of each runtime permission. */
        private val GRANTED_MODES = mapOf(
            "CAMERA" to "foreground",
            "COARSE_LOCATION" to "foreground",
            "FINE_LOCATION" to "foreground",
            "READ_CONTACTS" to "allow",
        )
        private val PERMISSIONS = mapOf(
            "CAMERA" to "android.permission.CAMERA",
            "COARSE_LOCATION" to "android.permission.ACCESS_COARSE_LOCATION",
            "FINE_LOCATION" to "android.permission.ACCESS_FINE_LOCATION",
            "READ_CONTACTS" to "android.permission.READ_CONTACTS",
        )
    }
}
