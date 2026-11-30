package dev.izumi.appopsnext.privilege

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.os.IBinder
import com.topjohnwu.superuser.ipc.RootService
import dev.izumi.appopsnext.BuildConfig
import dev.izumi.appopsnext.newapps.NewAppWatcherService
import dev.izumi.appopsnext.root.RootAccess
import dev.izumi.appopsnext.root.RootAppOpsService
import dev.izumi.appopsnext.root.RootWatcherService
import dev.izumi.appopsnext.shizuku.process.ShizukuRemoteProcessLauncher
import dev.izumi.appopsnext.shizuku.service.AppOpsUserService
import java.util.concurrent.ConcurrentHashMap
import rikka.shizuku.Shizuku
import rikka.shizuku.ShizukuBinderWrapper

/** The two privileged services the app binds, in either working mode. */
enum class PrivilegedServiceKind {
    /** The fallback AppOps service, used when the native daemon cannot start. */
    APP_OPS,

    /** The install watcher, which outlives the app process. */
    WATCHER,
}

/**
 * The one place that knows which working mode the process runs in. Everything
 * privileged goes through here instead of calling Shizuku or root directly.
 * The mode is fixed for the life of the process: switching restarts the app.
 */
object PrivilegeAccess {
    /** Shizuku until [init] reads the stored mode, which is also what tests see. */
    @Volatile
    var mode: WorkingMode = WorkingMode.SHIZUKU
        private set

    private lateinit var appContext: Context

    private val shizukuReceived = ConcurrentHashMap<() -> Unit, Shizuku.OnBinderReceivedListener>()
    private val shizukuDead = ConcurrentHashMap<() -> Unit, Shizuku.OnBinderDeadListener>()

    fun init(context: Context) {
        if (::appContext.isInitialized) return
        appContext = context.applicationContext
        mode = WorkingModeStore.read(appContext)
        if (mode == WorkingMode.ROOT) RootAccess.init(appContext)
    }

    /** Whether privileged calls can be made now. */
    fun isReady(): Boolean = runCatching {
        when (mode) {
            WorkingMode.SHIZUKU ->
                Shizuku.pingBinder() && Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED
            WorkingMode.ROOT -> RootAccess.isReady()
        }
    }.getOrDefault(false)

    /** Whether the privileged side is still there, granted or not. */
    fun isAlive(): Boolean = runCatching {
        when (mode) {
            WorkingMode.SHIZUKU -> Shizuku.pingBinder()
            WorkingMode.ROOT -> RootAccess.isReady()
        }
    }.getOrDefault(false)

    /** Waits for root in root mode. Shizuku is not waited for, as before. */
    suspend fun ensureReady(timeoutMillis: Long): Boolean = when (mode) {
        WorkingMode.SHIZUKU -> isReady()
        WorkingMode.ROOT -> RootAccess.ensureReady(timeoutMillis)
    }

    /** The UID privileged calls are made as. */
    fun uid(): Int = when (mode) {
        WorkingMode.SHIZUKU -> Shizuku.getUid()
        WorkingMode.ROOT -> RootAccess.uid()
    }

    /** A binder for the system service [name] whose calls the system sees as privileged. */
    fun systemService(name: String, raw: IBinder): IBinder = when (mode) {
        WorkingMode.SHIZUKU -> ShizukuBinderWrapper(raw)
        WorkingMode.ROOT -> RootAccess.systemService(name)
    }

    internal fun processLauncher(): PrivilegedProcessLauncher = when (mode) {
        WorkingMode.SHIZUKU -> ShizukuRemoteProcessLauncher()
        WorkingMode.ROOT -> SuProcessLauncher
    }

    /** Called when privileges become available, and at once when [sticky] and they already are. */
    fun addReadyListener(listener: () -> Unit, sticky: Boolean = false) {
        when (mode) {
            WorkingMode.SHIZUKU -> {
                val wrapped = Shizuku.OnBinderReceivedListener { listener() }
                shizukuReceived[listener] = wrapped
                if (sticky) {
                    Shizuku.addBinderReceivedListenerSticky(wrapped)
                } else {
                    Shizuku.addBinderReceivedListener(wrapped)
                }
            }
            WorkingMode.ROOT -> RootAccess.addReadyListener(listener, sticky)
        }
    }

    fun removeReadyListener(listener: () -> Unit) {
        when (mode) {
            WorkingMode.SHIZUKU -> shizukuReceived.remove(listener)?.let(Shizuku::removeBinderReceivedListener)
            WorkingMode.ROOT -> RootAccess.removeReadyListener(listener)
        }
    }

    /** Called when the privileged side goes away. */
    fun addLostListener(listener: () -> Unit) {
        when (mode) {
            WorkingMode.SHIZUKU -> {
                val wrapped = Shizuku.OnBinderDeadListener { listener() }
                shizukuDead[listener] = wrapped
                Shizuku.addBinderDeadListener(wrapped)
            }
            WorkingMode.ROOT -> RootAccess.addLostListener(listener)
        }
    }

    fun removeLostListener(listener: () -> Unit) {
        when (mode) {
            WorkingMode.SHIZUKU -> shizukuDead.remove(listener)?.let(Shizuku::removeBinderDeadListener)
            WorkingMode.ROOT -> RootAccess.removeLostListener(listener)
        }
    }

    fun bindService(kind: PrivilegedServiceKind, connection: ServiceConnection) {
        when (mode) {
            WorkingMode.SHIZUKU -> Shizuku.bindUserService(shizukuArgs(kind), connection)
            WorkingMode.ROOT -> RootService.bind(rootIntent(kind), connection)
        }
    }

    /** With [remove], the service's process ends too, which an unbind alone would leave running. */
    fun unbindService(kind: PrivilegedServiceKind, connection: ServiceConnection, remove: Boolean) {
        when (mode) {
            WorkingMode.SHIZUKU -> Shizuku.unbindUserService(shizukuArgs(kind), connection, remove)
            WorkingMode.ROOT -> {
                RootService.unbind(connection)
                if (remove) RootService.stop(rootIntent(kind))
            }
        }
    }

    private fun shizukuArgs(kind: PrivilegedServiceKind): Shizuku.UserServiceArgs = when (kind) {
        PrivilegedServiceKind.APP_OPS ->
            Shizuku.UserServiceArgs(ComponentName(appContext.packageName, AppOpsUserService::class.java.name))
                .daemon(false)
                .processNameSuffix(APP_OPS_PROCESS_SUFFIX)
        PrivilegedServiceKind.WATCHER ->
            Shizuku.UserServiceArgs(ComponentName(appContext.packageName, NewAppWatcherService::class.java.name))
                .daemon(true)
                .processNameSuffix(NewAppWatcherService.PROCESS_SUFFIX)
    }
        .debuggable(BuildConfig.DEBUG)
        .version(BuildConfig.VERSION_CODE)

    private fun rootIntent(kind: PrivilegedServiceKind): Intent = when (kind) {
        PrivilegedServiceKind.APP_OPS -> Intent(appContext, RootAppOpsService::class.java)
        PrivilegedServiceKind.WATCHER -> Intent(appContext, RootWatcherService::class.java)
            .addCategory(RootService.CATEGORY_DAEMON_MODE)
    }

    private const val APP_OPS_PROCESS_SUFFIX = "appops"
}
