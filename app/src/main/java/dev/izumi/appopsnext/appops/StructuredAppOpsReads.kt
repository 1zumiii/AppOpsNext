package dev.izumi.appopsnext.appops

import android.content.pm.PackageManager
import dev.izumi.appopsnext.appops.binder.BinderAppOpsReader
import dev.izumi.appopsnext.appops.binder.DeviceOp
import dev.izumi.appopsnext.appops.binder.PlatformOpNames
import dev.izumi.appopsnext.appops.binder.StructuredOpsMapper
import dev.izumi.appopsnext.appops.command.AppOpMode
import dev.izumi.appopsnext.appops.model.AppOpNames
import dev.izumi.appopsnext.appops.model.AppOpScope
import dev.izumi.appopsnext.appops.model.MiuiOps
import dev.izumi.appopsnext.appops.model.PackageOpsSnapshot
import dev.izumi.appopsnext.appops.parser.OpStates
import dev.izumi.appopsnext.monitor.AppOpCodes
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext

/** Reads that can come from `IAppOpsService` instead of parsed command output. */
enum class AppOpsReadCapability {
    /** `cmd appops get <package>` and `cmd appops get <package> <op>`. */
    PACKAGE_OPS,

    /** `dumpsys appops --op <op>`, the by-permission view. */
    OP_STATES,

    /** The operation list, which has no text source at all. */
    OP_LIST,
}

/**
 * Binder reads, used only for the capabilities [AppOpsReadProbe] confirmed on
 * this build.
 *
 * Every read returns null when its capability is off or the call fails, and
 * the caller then runs the text command. A failure also turns the capability
 * off for this process and reports it, so the next connection probes again.
 */
class StructuredAppOpsReads internal constructor(
    private val uidOf: (String) -> Int?,
    private val reader: BinderAppOpsReader,
    private val loadOpTable: () -> List<DeviceOp>?,
    private val onFailure: (AppOpsReadCapability, Throwable) -> Unit,
    private val clock: () -> Long = System::currentTimeMillis,
    private val defaultModeOf: (Int) -> Int? = PlatformOpNames::defaultMode,
    private val permissionOf: (Int) -> String? = PlatformOpNames::permission,
    private val switchCodeOf: (Int) -> Int? = PlatformOpNames::switchCode,
) {
    constructor(
        packageManager: PackageManager,
        onFailure: (AppOpsReadCapability, Throwable) -> Unit,
    ) : this(
        uidOf = { packageName ->
            kotlin.runCatching {
                packageManager.getPackageUid(packageName, PackageManager.PackageInfoFlags.of(0))
            }.getOrNull()
        },
        reader = BinderAppOpsReader(),
        loadOpTable = PlatformOpNames::read,
        onFailure = onFailure,
    )

    private val mutableEnabled = MutableStateFlow<Set<AppOpsReadCapability>>(emptySet())
    val enabled: StateFlow<Set<AppOpsReadCapability>> = mutableEnabled.asStateFlow()

    private val opTable by lazy { loadOpTable() }
    private val nameByCode by lazy { opTable?.associate { it.code to it.shellName } }
    private val codeByName by lazy { opTable?.associate { it.shellName to it.code } }

    /** The entries of [opTable] that can be addressed by name; binder records still use the whole table. */
    private val listedOps by lazy {
        opTable?.let { AppOpsReadComparison.usableOpTable(it, AppOpCodes.builtIn)?.ops }
    }

    fun enable(capabilities: Set<AppOpsReadCapability>) {
        mutableEnabled.value = capabilities
        AppOpCodes.useDeviceTable(listedOps.takeIf { AppOpsReadCapability.OP_LIST in capabilities })
    }

    /** The platform's operation table, or null to use the built-in one. */
    fun deviceOps(): List<DeviceOp>? =
        listedOps.takeIf { AppOpsReadCapability.OP_LIST in mutableEnabled.value }

    internal fun opTableForProbe(): List<DeviceOp>? = opTable

    /**
     * The mode [operationName] has while none is stored. It comes from the
     * platform's table, not from a binder call, so it needs no capability.
     */
    fun defaultMode(operationName: String): AppOpMode? {
        val code = codeByName?.get(AppOpNames.shellName(operationName)) ?: return null
        return defaultModeOf(code)
            ?.let(StructuredOpsMapper::modeName)
            ?.let(AppOpMode::fromShellValue)
    }

    /**
     * The operation whose mode decides [operationName], itself for most. Null
     * when the platform's table cannot be read or lacks the operation.
     */
    fun controllingOperation(operationName: String): String? {
        val code = codeByName?.get(AppOpNames.shellName(operationName)) ?: return null
        return switchCodeOf(code)?.let { nameByCode?.get(it) }
    }

    /** Resolve platform defaults once, on demand, for filtering the detail list. */
    internal val detailDefaultModes: Map<String, AppOpMode> by lazy {
        buildMap {
            for (operation in opTable.orEmpty()) {
                defaultMode(operation.shellName)?.let { put(operation.shellName, it) }
            }
        }
    }

    /** Resolve platform permission-to-op mappings once, on demand, for detail declarations. */
    internal val operationsByPermission: Map<String, List<String>> by lazy {
        buildMap<String, MutableList<String>> {
            for (operation in opTable.orEmpty()) {
                val permission = permissionOf(operation.code)?.takeIf(String::isNotBlank) ?: continue
                getOrPut(permission) { mutableListOf() }.add(operation.shellName)
            }
        }
    }

    suspend fun packageOps(
        packageName: String,
        uid: Int?,
        userId: Int? = null,
        force: Boolean = false,
    ): PackageOpsSnapshot? = attempt(AppOpsReadCapability.PACKAGE_OPS, force) {
        val appUid = uid ?: uidFor(packageName, userId)
            ?: throw UnknownTarget("Unknown package $packageName")
        val names = checkNotNull(nameByCode) { "Operation names are unavailable" }
        reader.session {
            StructuredOpsMapper.packageSnapshot(
                packageName = packageName,
                uidOps = uidOps(appUid),
                packageOps = opsForPackage(appUid, packageName),
                nameOf = { code -> names[code] ?: MiuiOps.nameOf(code) },
                nowMillis = clock(),
            )
        } ?: error("Unnamed operation or mode in $packageName")
    }

    suspend fun mode(
        packageName: String,
        operationName: String,
        scope: AppOpScope,
        userId: Int? = null,
        uid: Int? = null,
        force: Boolean = false,
    ): AppOpMode? = storedMode(packageName, operationName, scope, userId, uid, force)?.mode

    /** As [mode], telling an absent record from a stored `MODE_DEFAULT`. */
    suspend fun storedMode(
        packageName: String,
        operationName: String,
        scope: AppOpScope,
        userId: Int? = null,
        uid: Int? = null,
        force: Boolean = false,
    ): StoredAppOpMode? = attempt(AppOpsReadCapability.PACKAGE_OPS, force) {
        val appUid = uid ?: uidFor(packageName, userId)
            ?: throw UnknownTarget("Unknown package $packageName")
        val code = codeOf(operationName)
        val ops = intArrayOf(code)
        val records = reader.session {
            when (scope) {
                AppOpScope.UID -> uidOps(appUid, ops)
                AppOpScope.PACKAGE -> opsForPackage(appUid, packageName, ops)
            }
        }
        StructuredOpsMapper.storedMode(records, code) ?: error("Unknown mode for $operationName")
    }

    /** UID modes are per UID calls, so [uids] should be the apps the caller shows. */
    suspend fun opStates(
        operationName: String,
        userId: Int,
        uids: Collection<Int>,
        force: Boolean = false,
    ): OpStates? = attempt(AppOpsReadCapability.OP_STATES, force) {
        val code = codeOf(operationName)
        val ops = intArrayOf(code)
        reader.session {
            StructuredOpsMapper.opStates(
                code = code,
                userId = userId,
                packages = packagesForOps(ops),
                uidRecords = uids.distinct().flatMap { uidOps(it, ops) },
            )
        } ?: error("Unknown mode for $operationName")
    }

    /**
     * A package keeps one app id on every user, so another user's uid is that
     * user's range plus the app id seen here. Null when this user lacks the app.
     */
    private fun uidFor(packageName: String, userId: Int?): Int? {
        val own = uidOf(packageName) ?: return null
        return if (userId == null) own else UserUids.forUser(userId, own)
    }

    private fun codeOf(operationName: String): Int {
        val table = codeByName
        return table?.get(AppOpNames.shellName(operationName))
            ?: MiuiOps.codeOf(operationName)
            ?: if (table == null) {
                error("Operation names are unavailable")
            } else {
                throw UnknownTarget("Unknown operation $operationName")
            }
    }

    /**
     * The request names a package this user lacks or an operation this device
     * lacks. That says nothing about the binder, so the capability stays on.
     */
    private class UnknownTarget(message: String) : IllegalStateException(message)

    /** With [force], used by the probe, a failure is thrown instead of absorbed. */
    private suspend fun <T> attempt(
        capability: AppOpsReadCapability,
        force: Boolean,
        block: () -> T,
    ): T? {
        if (!force && capability !in mutableEnabled.value) return null
        return withContext(Dispatchers.IO) {
            try {
                block()
            } catch (error: CancellationException) {
                throw error
            } catch (error: UnknownTarget) {
                if (force) throw error
                null
            } catch (error: Throwable) {
                // Reflection on a changed platform throws errors, not only exceptions.
                if (force || error is VirtualMachineError) throw error
                mutableEnabled.update { it - capability }
                onFailure(capability, error)
                null
            }
        }
    }
}
