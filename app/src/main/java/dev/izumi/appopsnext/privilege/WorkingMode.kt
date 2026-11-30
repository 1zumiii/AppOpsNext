package dev.izumi.appopsnext.privilege

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager

/** Where AppOpsNext gets its privileges from. Sui is reached through the Shizuku API. */
enum class WorkingMode {
    SHIZUKU,
    ROOT,
}

/**
 * Kept in plain shared preferences because it is read synchronously at process
 * start, before anything privileged is touched.
 */
object WorkingModeStore {
    private const val PREFERENCES = "working_mode"
    private const val KEY_MODE = "mode"

    fun read(context: Context): WorkingMode {
        val stored = context.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)
            .getString(KEY_MODE, null)
        return WorkingMode.entries.firstOrNull { it.name == stored } ?: WorkingMode.SHIZUKU
    }

    fun write(context: Context, mode: WorkingMode) {
        context.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_MODE, mode.name)
            .commit()
        // Only root mode has nothing that starts the app after a reboot.
        context.packageManager.setComponentEnabledSetting(
            ComponentName(context, RootBootReceiver::class.java),
            if (mode == WorkingMode.ROOT) {
                PackageManager.COMPONENT_ENABLED_STATE_ENABLED
            } else {
                PackageManager.COMPONENT_ENABLED_STATE_DISABLED
            },
            PackageManager.DONT_KILL_APP,
        )
    }
}
