package dev.izumi.appopsnext.privilege

import java.io.InputStream
import java.io.OutputStream
import java.util.concurrent.TimeUnit

/** A process started with the working mode's privileges, with its three pipes. */
internal interface PrivilegedProcess {
    val stdin: OutputStream
    val stdout: InputStream
    val stderr: InputStream

    fun waitFor(timeout: Long, unit: TimeUnit): Boolean

    fun exitValue(): Int

    fun isAlive(): Boolean

    fun destroy()
}

internal fun interface PrivilegedProcessLauncher {
    fun launch(arguments: List<String>): PrivilegedProcess
}

/** A local `su` client. Its pipes are the root process's own. */
internal class SuProcess(private val process: Process) : PrivilegedProcess {
    override val stdin: OutputStream get() = process.outputStream
    override val stdout: InputStream get() = process.inputStream
    override val stderr: InputStream get() = process.errorStream

    override fun waitFor(timeout: Long, unit: TimeUnit): Boolean = process.waitFor(timeout, unit)

    override fun exitValue(): Int = process.exitValue()

    override fun isAlive(): Boolean = process.isAlive

    override fun destroy() {
        runCatching { stdin.close() }
        runCatching { stdout.close() }
        runCatching { stderr.close() }
        process.destroy()
    }
}

internal object SuProcessLauncher : PrivilegedProcessLauncher {
    override fun launch(arguments: List<String>): PrivilegedProcess {
        require(arguments.isNotEmpty()) { "A root process requires at least one argument" }
        // `exec` lets the command replace the root shell, so its pipes are ours.
        val command = "exec " + arguments.joinToString(" ") { shellQuote(it) }
        return SuProcess(ProcessBuilder("su", "-c", command).start())
    }

    fun shellQuote(value: String): String = "'" + value.replace("'", "'\\''") + "'"
}
