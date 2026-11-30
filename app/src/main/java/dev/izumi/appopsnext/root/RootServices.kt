package dev.izumi.appopsnext.root

import android.content.Intent
import android.os.Binder
import android.os.IBinder
import android.os.Parcel
import android.system.Os
import com.topjohnwu.superuser.ipc.RootService
import dev.izumi.appopsnext.appops.binder.HiddenApiAccess
import dev.izumi.appopsnext.newapps.NewAppWatcherService
import dev.izumi.appopsnext.shizuku.service.AppOpsUserService

/**
 * Runs in libsu's root process and lends its identity to the app: each system
 * service binder handed out forwards transactions from here, so the system sees
 * root as the caller. The app's binder reads and callbacks use it in root mode
 * as they use Shizuku's binder wrapper otherwise.
 */
class RootBridgeService : RootService() {
    override fun onBind(intent: Intent): IBinder = object : IRootBridge.Stub() {
        override fun systemService(name: String): IBinder {
            HiddenApiAccess.ensureExempted()
            val target = Class.forName("android.os.ServiceManager")
                .getMethod("getService", String::class.java)
                .invoke(null, name) as? IBinder
                ?: throw IllegalStateException("System service $name is unavailable")
            return ForwardingBinder(target)
        }

        override fun getUid(): Int = Os.getuid()
    }
}

/**
 * Copies each incoming transaction, binders included, and sends it on to
 * [target]. The reply goes back unchanged.
 */
private class ForwardingBinder(private val target: IBinder) : Binder() {
    override fun onTransact(code: Int, data: Parcel, reply: Parcel?, flags: Int): Boolean {
        val forwarded = Parcel.obtain()
        return try {
            forwarded.appendFrom(data, 0, data.dataSize())
            target.transact(code, forwarded, reply, flags)
        } finally {
            forwarded.recycle()
        }
    }
}

/** The fallback AppOps service for root mode, the same one Shizuku runs as a UserService. */
class RootAppOpsService : RootService() {
    override fun onBind(intent: Intent): IBinder = AppOpsUserService(this)
}

/**
 * The install watcher for root mode. It is bound in libsu's daemon process, so
 * it outlives the app process as the Shizuku daemon does.
 */
class RootWatcherService : RootService() {
    private var watcher: NewAppWatcherService? = null

    override fun onBind(intent: Intent): IBinder =
        watcher ?: NewAppWatcherService(this).also { watcher = it }

    // Kept for the next bind, which then finds the watcher already running.
    override fun onUnbind(intent: Intent): Boolean = true
}
