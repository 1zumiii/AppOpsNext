package dev.izumi.appopsnext.newapps

import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import dev.izumi.appopsnext.apps.HiddenPackages
import dev.izumi.appopsnext.newapps.model.InstalledPackageFingerprint
import dev.izumi.appopsnext.newapps.model.InstalledPackageRecord
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class InstalledPackageScanner(
    context: Context,
) {
    private val packageManager = context.packageManager
    private val ownPackageName = context.packageName

    suspend fun scanUserApps(): List<InstalledPackageRecord> =
        withContext(Dispatchers.IO) {
            // Read before the visible ones, so an app installed in between is not taken for hidden.
            val all = packageManager.getInstalledPackages(HiddenPackages.QUERY)
            val visible = packageManager.getInstalledPackages(
                PackageManager.PackageInfoFlags.of(0),
            )
            val visibleNames = visible.mapTo(HashSet()) { it.packageName }
            val hidden = all.filter { it.packageName !in visibleNames && HiddenPackages.isInstalled(it) }
            (visible + hidden).mapNotNull { packageInfo ->
                val applicationInfo = packageInfo.applicationInfo
                    ?: return@mapNotNull null
                if (
                    packageInfo.packageName == ownPackageName ||
                    applicationInfo.isSystemApplication()
                ) {
                    return@mapNotNull null
                }
                val label = runCatching {
                    applicationInfo.loadLabel(packageManager).toString()
                }.getOrDefault(packageInfo.packageName)
                InstalledPackageRecord(
                    fingerprint = InstalledPackageFingerprint(
                        packageName = packageInfo.packageName,
                        firstInstallTimeMillis = packageInfo.firstInstallTime,
                    ),
                    label = label.ifBlank { packageInfo.packageName },
                    uid = applicationInfo.uid,
                    isHidden = packageInfo.packageName !in visibleNames,
                )
            }
        }

    private fun ApplicationInfo.isSystemApplication(): Boolean =
        flags and (
            ApplicationInfo.FLAG_SYSTEM or
                ApplicationInfo.FLAG_UPDATED_SYSTEM_APP
            ) != 0
}
