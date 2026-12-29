package dev.izumi.appopsnext.newapps.model

data class InstalledPackageFingerprint(
    val packageName: String,
    val firstInstallTimeMillis: Long,
)

data class InstalledPackageRecord(
    val fingerprint: InstalledPackageFingerprint,
    val label: String,
    val uid: Int,
    /** Hidden by a freezer, for one. Still installed, but its operations cannot be set now. */
    val isHidden: Boolean = false,
)

data class NewAppReconcileResult(
    val initializedBaseline: Boolean,
    val detected: List<InstalledPackageFingerprint>,
)
