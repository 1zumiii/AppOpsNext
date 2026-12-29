package dev.izumi.appopsnext.sensors

import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.os.Process
import androidx.core.content.edit
import dev.izumi.appopsnext.apps.InstalledAppsRepository
import dev.izumi.appopsnext.privilege.PrivilegeAccess

internal class PrivilegedSensorBlockBackend(
    context: Context,
    private val apps: InstalledAppsRepository,
) : SensorBlockBackend {
    private val packageManager = context.packageManager

    override fun isReady(): Boolean = PrivilegeAccess.isReady()

    override suspend fun find(packageName: String): SensorTarget? =
        apps.loadInstalledApp(packageName)?.let { SensorTarget.from(it, Process.myUid()) }

    override suspend fun isHidden(packageName: String): Boolean = apps.isHidden(packageName)

    @Suppress("DEPRECATION") // sharedUserId also catches a shared UID with only one installed app.
    override fun verify(target: SensorTarget) {
        val info = packageManager.getPackageInfo(target.packageName, PackageManager.PackageInfoFlags.of(0))
        check(info.applicationInfo?.uid == target.uid && info.firstInstallTime == target.installedAt) {
            "The app was reinstalled or its UID changed"
        }
        check(
            info.sharedUserId == null &&
                packageManager.getPackagesForUid(target.uid)?.singleOrNull() == target.packageName,
        ) { "The app shares its UID" }
    }

    override fun setBlocked(target: SensorTarget, blocked: Boolean) =
        SensorService(PrivilegeAccess.processLauncher()).setBlocked(target, blocked)
}

internal class PreferencesSensorBlockStore(private val context: Context) : SensorBlockStore {
    private val preferences by lazy {
        context.getSharedPreferences("sensor_blocks", Context.MODE_PRIVATE)
    }

    override fun load(): Map<String, String> =
        preferences.all.mapNotNull { (name, identity) -> (identity as? String)?.let { name to it } }.toMap()

    /** Written to disk before returning, as the block follows at once. */
    @SuppressLint("UseKtx") // The extension drops the result of commit().
    override fun save(target: SensorTarget) {
        check(preferences.edit().putString(target.packageName, target.identity).commit()) {
            "The request could not be saved"
        }
    }

    override fun remove(packageName: String) {
        preferences.edit { remove(packageName) }
    }
}
