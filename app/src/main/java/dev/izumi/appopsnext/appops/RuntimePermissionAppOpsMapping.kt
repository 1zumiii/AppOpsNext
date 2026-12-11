package dev.izumi.appopsnext.appops

import android.os.Build
import android.os.SystemClock
import dev.izumi.appopsnext.privilege.PrivilegeAccess
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** Optional platform evidence used only by the app detail filter. */
internal object RuntimePermissionAppOpsMapping {
    private val mutex = Mutex()
    private var enabled = false
    private var validUntil = 0L

    suspend fun isEnabled(): Boolean {
        if (Build.VERSION.SDK_INT < 35) return false
        return withContext(Dispatchers.IO) {
            mutex.withLock {
                if (SystemClock.elapsedRealtime() >= validUntil) {
                    enabled = readFlag()
                    validUntil = SystemClock.elapsedRealtime() + TimeUnit.MINUTES.toMillis(1)
                }
                enabled
            }
        }
    }

    private fun readFlag(): Boolean = runCatching {
        // A fixed, read-only query with a single short output line. Use the same
        // root or Shizuku access as the backend bootstrapper.
        val process = PrivilegeAccess.processLauncher().launch(
            listOf(
                "/system/bin/cmd", "device_config", "get", "permissions",
                "android.permission.flags.runtime_permission_appops_mapping_enabled",
            ),
        )
        try {
            process.waitFor(2, TimeUnit.SECONDS) && process.exitValue() == 0 &&
                process.stdout.bufferedReader().use { it.readLine() }?.trim() == "true"
        } finally {
            process.destroy()
        }
    }.getOrDefault(false)
}
