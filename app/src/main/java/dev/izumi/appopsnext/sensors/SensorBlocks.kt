package dev.izumi.appopsnext.sensors

import android.content.Context
import android.content.pm.PackageManager
import android.os.Process
import android.util.Log
import androidx.core.content.edit
import dev.izumi.appopsnext.apps.InstalledAppsRepository
import dev.izumi.appopsnext.privilege.PrivilegeAccess
import dev.izumi.appopsnext.privilege.WorkingMode
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import rikka.shizuku.Shizuku

/** A failed replay keeps the saved request visible so the user can still remove it. */
internal enum class SensorBlockState(val requested: Boolean, val failed: Boolean = false) {
    BLOCKING(false),
    UPDATING_SAVED(true),
    BLOCKED(true),
    FAILED_TO_BLOCK(false, failed = true),
    FAILED_WITH_REQUEST(true, failed = true),
}

/** Serializes startup replay and user requests, including when the detail page is closed. */
internal class SensorBlocks(
    private val context: Context,
    private val apps: InstalledAppsRepository,
    private val scope: CoroutineScope,
) {
    private val preferences by lazy {
        context.getSharedPreferences("sensor_blocks", Context.MODE_PRIVATE)
    }
    private val mutex = Mutex()
    private val states = MutableStateFlow<Map<SensorTarget, SensorBlockState>>(emptyMap())
    val state = states.asStateFlow()

    fun start() {
        PrivilegeAccess.addReadyListener(::replay, sticky = true)
        // A Shizuku binder can arrive before the user grants permission.
        if (PrivilegeAccess.mode == WorkingMode.SHIZUKU) {
            Shizuku.addRequestPermissionResultListener { _, result ->
                if (result == PackageManager.PERMISSION_GRANTED) replay()
            }
        }
    }

    private fun replay() {
        scope.launch(Dispatchers.IO) {
            mutex.withLock {
                if (!PrivilegeAccess.isReady()) return@withLock
                for ((name, identity) in preferences.all) {
                    val app = try {
                        apps.loadInstalledApp(name)
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (error: Exception) {
                        // Keep the saved request for the next connection and continue with other apps.
                        Log.w("SensorBlocks", "Could not read app during sensor replay", error)
                        continue
                    }
                    val target = app?.let { SensorTarget.from(it, Process.myUid()) }
                    if (target == null || target.identity != identity) {
                        preferences.edit { remove(name) }
                        continue
                    }
                    applyLocked(target, blocked = true)
                }
            }
        }
    }

    fun setBlocked(target: SensorTarget, blocked: Boolean) {
        scope.launch(Dispatchers.IO) {
            mutex.withLock { applyLocked(target, blocked) }
        }
    }

    @Suppress("DEPRECATION") // sharedUserId also catches a shared UID with only one installed app.
    private fun applyLocked(target: SensorTarget, blocked: Boolean) {
        val saved = preferences.getString(target.packageName, null) == target.identity
        states.value += target to if (saved) SensorBlockState.UPDATING_SAVED else SensorBlockState.BLOCKING
        try {
            check(PrivilegeAccess.isReady())
            val pm = context.packageManager
            val info = pm.getPackageInfo(target.packageName, PackageManager.PackageInfoFlags.of(0))
            check(info.applicationInfo?.uid == target.uid && info.firstInstallTime == target.installedAt)
            check(info.sharedUserId == null && pm.getPackagesForUid(target.uid)?.singleOrNull() == target.packageName)
            SensorService(PrivilegeAccess.processLauncher()).setBlocked(target, blocked)
            if (blocked) {
                preferences.edit { putString(target.packageName, target.identity) }
                states.value += target to SensorBlockState.BLOCKED
            } else {
                preferences.edit { remove(target.packageName) }
                states.value -= target
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            Log.w("SensorBlocks", "Could not change sensor access", error)
            states.value += target to if (saved) {
                SensorBlockState.FAILED_WITH_REQUEST
            } else {
                SensorBlockState.FAILED_TO_BLOCK
            }
        }
    }
}
