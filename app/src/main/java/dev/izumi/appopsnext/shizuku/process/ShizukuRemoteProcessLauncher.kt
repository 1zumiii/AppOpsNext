package dev.izumi.appopsnext.shizuku.process

import dev.izumi.appopsnext.privilege.PrivilegedProcess
import dev.izumi.appopsnext.privilege.PrivilegedProcessLauncher
import moe.shizuku.server.IShizukuService
import rikka.shizuku.Shizuku

/**
 * Isolates the deprecated Shizuku remote-process protocol used only to
 * bootstrap the native privileged backend.
 */
internal class ShizukuRemoteProcessLauncher : PrivilegedProcessLauncher {
    override fun launch(arguments: List<String>): PrivilegedProcess = launch(arguments, emptyMap())

    fun launch(
        arguments: List<String>,
        environment: Map<String, String>,
        workingDirectory: String? = null,
    ): RemoteProcessHandle {
        require(arguments.isNotEmpty()) {
            "A remote process requires at least one argument"
        }
        check(Shizuku.pingBinder()) {
            "Shizuku Binder is unavailable"
        }

        val service = IShizukuService.Stub.asInterface(
            requireNotNull(Shizuku.getBinder()) {
                "Shizuku Binder is unavailable"
            },
        )
        val remoteProcess = service.newProcess(
            arguments.toTypedArray(),
            environment
                .map { (name, value) -> "$name=$value" }
                .toTypedArray()
                .takeIf { it.isNotEmpty() },
            workingDirectory,
        )
        return RemoteProcessHandle(remoteProcess)
    }
}
