package dev.izumi.appopsnext.nativebackend

import android.content.Context
import android.os.Build
import dev.izumi.appopsnext.BuildConfig
import dev.izumi.appopsnext.privilege.PrivilegeAccess
import dev.izumi.appopsnext.privilege.PrivilegedProcess
import dev.izumi.appopsnext.privilege.PrivilegedProcessLauncher
import dev.izumi.appopsnext.privilege.WorkingMode
import java.io.IOException
import java.security.SecureRandom
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Installs and launches the native daemon from a Shizuku shell process, or
 * from `su` in root mode.
 *
 * Shizuku or `su` is used only to create the process and hand over its pipe
 * file descriptors. Runtime requests flow through those private kernel pipes,
 * avoiding UserService callbacks and cross-domain sockets.
 */
internal class NativeDaemonBootstrapper(
    context: Context,
    private val secureRandom: SecureRandom = SecureRandom(),
    private val supportedAbis: Array<String> = Build.SUPPORTED_ABIS,
) {
    private val applicationContext = context.applicationContext

    // Read per launch, so the bootstrapper follows the mode the process runs in.
    private val processLauncher: PrivilegedProcessLauncher
        get() = PrivilegeAccess.processLauncher()

    // A root install would leave files the shell user cannot replace after a
    // switch back to Shizuku, so each mode keeps its own directory.
    private val installRoot: String
        get() = if (PrivilegeAccess.mode == WorkingMode.ROOT) ROOT_INSTALL_ROOT else INSTALL_ROOT

    internal suspend fun launch(): NativeDaemonConnection =
        withContext(Dispatchers.IO) {
            val instanceId = createInstanceId()
            installDaemon(instanceId)
            val process = launchDaemon()
            try {
                openConnection(process)
            } catch (error: Throwable) {
                val daemonDetails = readDaemonFailure(process)
                process.destroy()
                throw IOException(
                    buildString {
                        append(error.message ?: "Native daemon startup failed")
                        if (daemonDetails.isNotBlank()) {
                            append("; daemon=")
                            append(daemonDetails)
                        }
                    },
                    error,
                )
            }
        }

    private fun openConnection(
        process: PrivilegedProcess,
    ): NativeDaemonConnection {
        val executor = Executors.newSingleThreadExecutor()
        return try {
            executor.submit<NativeDaemonConnection> {
                NativeDaemonConnection.open(process)
            }.get(HANDSHAKE_TIMEOUT_SECONDS, TimeUnit.SECONDS)
        } finally {
            executor.shutdownNow()
        }
    }

    private fun installDaemon(
        instanceId: String,
    ) {
        val daemonAssetPath = resolveDaemonAssetPath(supportedAbis)
            ?: throw IOException(
                "No native daemon binary for device ABIs: " +
                    supportedAbis.joinToString().ifBlank { "unknown" },
            )
        val installDirectory =
            "$installRoot/${BuildConfig.VERSION_CODE}"
        val executablePath = "$installDirectory/$DAEMON_FILE_NAME"
        val temporaryPath =
            "$installDirectory/$DAEMON_FILE_NAME.$instanceId.tmp"
        // Installation is gated by `|| exit 1`, so the sweep that follows only runs
        // once the current daemon is in place. Its own failures are not fatal:
        // leaving a stale directory behind must not block a working install.
        val installScript = buildString {
            append("umask 077; ")
            append("mkdir -p ")
            append(installDirectory)
            append(" && cat > ")
            append(temporaryPath)
            append(" && chmod 700 ")
            append(temporaryPath)
            append(" && mv -f ")
            append(temporaryPath)
            append(' ')
            append(executablePath)
            append(" || exit 1; ")
            append("for stale in ")
            append(installRoot)
            append("/*; do [ \"\$stale\" = \"")
            append(installDirectory)
            append("\" ] || rm -rf \"\$stale\"; done; ")
            append("exit 0")
        }
        val process = processLauncher.launch(
            arguments = listOf(
                SHELL_BINARY,
                "-c",
                installScript,
            ),
        )

        try {
            applicationContext.assets
                .open(daemonAssetPath)
                .use { daemonAsset ->
                    process.stdin.use { remoteStdin ->
                        daemonAsset.copyTo(remoteStdin)
                    }
                }
        } catch (error: Throwable) {
            process.destroy()
            throw error
        }
        check(
            process.waitFor(
                INSTALL_TIMEOUT_SECONDS,
                TimeUnit.SECONDS,
            ),
        ) {
            process.destroy()
            "Timed out installing the native daemon"
        }
        val stderr = process.stderr
            .bufferedReader()
            .use { it.readText() }
            .trim()
        val exitCode = process.exitValue()
        process.destroy()
        check(exitCode == 0) {
            "Native daemon installation failed with code=$exitCode: $stderr"
        }
    }

    private fun launchDaemon(): PrivilegedProcess {
        val executablePath =
            "$installRoot/${BuildConfig.VERSION_CODE}/$DAEMON_FILE_NAME"
        return processLauncher.launch(
            arguments = listOf(
                executablePath,
            ),
        )
    }

    private fun readDaemonFailure(
        process: PrivilegedProcess,
    ): String {
        if (process.isAlive()) return ""
        return runCatching {
            process.stderr
                .bufferedReader()
                .use { it.readText() }
                .trim()
                .take(MAX_DAEMON_ERROR_LENGTH)
        }.getOrDefault("")
    }

    private fun createInstanceId(): String {
        val instanceBytes = ByteArray(INSTANCE_ID_BYTE_LENGTH)
        secureRandom.nextBytes(instanceBytes)
        val instanceId = instanceBytes.joinToString(separator = "") { byte ->
            "%02x".format(byte.toInt() and 0xff)
        }
        return instanceId
    }

    internal companion object {
        const val INSTANCE_ID_BYTE_LENGTH = 8
        const val MAX_DAEMON_ERROR_LENGTH = 600
        const val INSTALL_TIMEOUT_SECONDS = 10L
        const val HANDSHAKE_TIMEOUT_SECONDS = 5L
        const val INSTALL_ROOT = "/data/local/tmp/appopsnext"
        const val ROOT_INSTALL_ROOT = "/data/local/tmp/appopsnext-root"
        const val DAEMON_FILE_NAME = "appopsnextd"
        const val SHELL_BINARY = "/system/bin/sh"
        private val SUPPORTED_DAEMON_ABIS = setOf("arm64-v8a", "armeabi-v7a")

        internal fun resolveDaemonAssetPath(supportedAbis: Array<String>): String? {
            val abi = supportedAbis.firstOrNull { it in SUPPORTED_DAEMON_ABIS }
                ?: return null
            return "$abi/$DAEMON_FILE_NAME"
        }
    }
}
