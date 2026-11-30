package dev.izumi.appopsnext.shizuku.process

import android.os.ParcelFileDescriptor
import java.io.InputStream
import java.io.OutputStream
import java.util.concurrent.TimeUnit
import dev.izumi.appopsnext.privilege.PrivilegedProcess
import moe.shizuku.server.IRemoteProcess

/**
 * Small ownership wrapper around Shizuku's internal remote-process Binder.
 *
 * Keeping this type in one package prevents the compatibility backend from
 * leaking Shizuku's deprecated process API into AppOps business code.
 */
internal class RemoteProcessHandle(
    private val remoteProcess: IRemoteProcess,
) : PrivilegedProcess {
    override val stdin: OutputStream by lazy {
        ParcelFileDescriptor.AutoCloseOutputStream(
            remoteProcess.outputStream,
        )
    }

    override val stdout: InputStream by lazy {
        ParcelFileDescriptor.AutoCloseInputStream(
            remoteProcess.inputStream,
        )
    }

    override val stderr: InputStream by lazy {
        ParcelFileDescriptor.AutoCloseInputStream(
            remoteProcess.errorStream,
        )
    }

    override fun waitFor(
        timeout: Long,
        unit: TimeUnit,
    ): Boolean = remoteProcess.waitForTimeout(timeout, unit.name)

    override fun exitValue(): Int = remoteProcess.exitValue()

    override fun isAlive(): Boolean = remoteProcess.alive()

    override fun destroy() {
        runCatching { remoteProcess.destroy() }
        runCatching { stdin.close() }
        runCatching { stdout.close() }
        runCatching { stderr.close() }
    }
}
