package dev.izumi.appopsnext.sensors

import dev.izumi.appopsnext.appops.UserUids
import dev.izumi.appopsnext.appops.command.PackageNameValidator
import dev.izumi.appopsnext.apps.model.InstalledApp
import dev.izumi.appopsnext.privilege.PrivilegedProcessLauncher
import java.util.concurrent.TimeUnit

/** A sensor override applies to the UID. Never replay one for a different installation. */
internal data class SensorTarget(val packageName: String, val uid: Int, val installedAt: Long) {
    val identity: String get() = "$uid:$installedAt"

    companion object {
        /** Reads back a request stored as [packageName] and [identity]. */
        fun fromSaved(packageName: String, identity: String): SensorTarget? {
            val uid = identity.substringBefore(':').toIntOrNull() ?: return null
            val installedAt = identity.substringAfter(':').toLongOrNull() ?: return null
            return SensorTarget(packageName, uid, installedAt)
        }

        /**
         * Only apps of the primary user. SensorService looks the package up there
         * whatever `--user` says, and for an app the primary user does not have it
         * overrides a UID that does not exist and still reports success.
         */
        fun from(app: InstalledApp, ownUid: Int): SensorTarget? {
            val installedAt = app.firstInstallTimeMillis ?: return null
            if (app.isSystemApp || app.uid == ownUid || installedAt <= 0 ||
                UserUids.userIdOf(app.uid) != PRIMARY_USER || UserUids.userIdOf(ownUid) != PRIMARY_USER ||
                UserUids.appIdOf(app.uid) !in 10000..19999 ||
                !PackageNameValidator.isValid(app.packageName)
            ) return null
            return SensorTarget(app.packageName, app.uid, installedAt)
        }

        private const val PRIMARY_USER = 0
    }
}

/**
 * SensorService keeps an in-memory UID override, separate from AppOps. A background
 * UID can already be idle, so get-uid-state alone never tells us who blocked it.
 */
internal class SensorService(private val launcher: PrivilegedProcessLauncher) {
    fun setBlocked(target: SensorTarget, blocked: Boolean) {
        require(PackageNameValidator.isValid(target.packageName))
        val args = if (blocked) {
            listOf("set-uid-state", target.packageName, "idle")
        } else {
            // Forcing "active" would let a background app bypass Android's normal policy.
            listOf("reset-uid-state", target.packageName)
        }
        val user = listOf("--user", UserUids.userIdOf(target.uid).toString())
        execute(args + user)
    }

    private fun execute(args: List<String>) {
        val process = launcher.launch(listOf("/system/bin/cmd", "sensorservice") + args)
        try {
            check(process.waitFor(5, TimeUnit.SECONDS)) { "SensorService timed out" }
            check(process.exitValue() == 0) {
                val reason = runCatching { process.stderr.bufferedReader().readText().trim() }.getOrDefault("")
                "SensorService returned ${process.exitValue()}. ${reason.take(MAX_REASON_LENGTH)}".trim()
            }
        } finally {
            process.destroy()
        }
    }

    private companion object {
        const val MAX_REASON_LENGTH = 200
    }
}
