package dev.izumi.appopsnext.update

import dev.izumi.appopsnext.privilege.PrivilegedProcessLauncher
import java.io.File
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

/**
 * Installs an APK of this app through `pm` in a Shizuku or root process.
 *
 * Android treats this as an adb install, so the user is not asked to confirm
 * and the wait for apps from unverified developers does not apply. On
 * Android 17 and later that exemption is up to the system's verifier, so a
 * caller must be ready for a refusal.
 */
internal class PrivilegedApkInstaller(
    private val launcher: () -> PrivilegedProcessLauncher,
    private val userId: Int,
    /** The activity to open once the update is in place, as `package/class`. */
    private val reopen: String,
    private val timeoutMillis: Long = INSTALL_TIMEOUT_MILLIS,
) {
    sealed interface Result {
        /** Seldom seen when updating: Android ends this process as it replaces the app. */
        data object Installed : Result

        data class Failed(val reason: String) : Result
    }

    /** Blocks until the package manager answers. */
    fun install(apk: File): Result = try {
        run(apk)
    } catch (error: Exception) {
        Result.Failed(error.toString().take(MAX_REASON_LENGTH))
    }

    private fun run(apk: File): Result {
        val size = apk.length()
        if (size <= 0) return Result.Failed("The APK is missing")
        val process = launcher().launch(listOf(SHELL_BINARY, "-c", script(size)))
        try {
            // On its own thread, so that a command that stops reading cannot outlast the timeout.
            // When it ends early this write fails, and its output says why.
            thread(isDaemon = true, name = "update-apk") {
                runCatching { process.stdin.use { output -> apk.inputStream().use { it.copyTo(output) } } }
            }
            if (!process.waitFor(timeoutMillis, TimeUnit.MILLISECONDS)) {
                return Result.Failed("Timed out")
            }
            val code = process.exitValue()
            if (code == 0) return Result.Installed
            val output = process.stdout.bufferedReader().use { it.readText() }.trim()
            return Result.Failed("code=$code $output".trim().take(MAX_REASON_LENGTH))
        } finally {
            process.destroy()
        }
    }

    /**
     * Replacing the app ends its process, and with it Shizuku or `su` ends or
     * disconnects this shell. The shell ignores that, so it can still open the
     * new version. `cat` gives `pm` a pipe that the privileged side made,
     * which the system may read in either working mode.
     */
    private fun script(size: Long): String =
        "trap '' HUP PIPE TERM; " +
            "out=\$(cat | pm install -r --user $userId -S $size 2>&1); code=\$?; " +
            "[ \$code -eq 0 ] && am start --user $userId -n '$reopen' >/dev/null 2>&1; " +
            "echo \"\$out\"; exit \$code"

    private companion object {
        const val SHELL_BINARY = "/system/bin/sh"
        const val MAX_REASON_LENGTH = 600

        /** Long enough for a Play Protect scan, which may also ask the user. */
        const val INSTALL_TIMEOUT_MILLIS = 120_000L
    }
}
