package dev.izumi.appopsnext.apps

import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.content.pm.PackageManager

/** Finds packages that are hidden from the user but still installed. */
internal object HiddenPackages {
    /** Also returns hidden packages, and removed ones whose data was kept. */
    val QUERY: PackageManager.PackageInfoFlags =
        PackageManager.PackageInfoFlags.of(PackageManager.MATCH_UNINSTALLED_PACKAGES.toLong())

    /** Tells a hidden package from a removed one in the result of [QUERY]. */
    fun isInstalled(info: PackageInfo): Boolean =
        (info.applicationInfo?.flags ?: 0) and ApplicationInfo.FLAG_INSTALLED != 0
}
