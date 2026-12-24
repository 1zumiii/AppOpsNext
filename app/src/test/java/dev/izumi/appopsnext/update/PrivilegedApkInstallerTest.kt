package dev.izumi.appopsnext.update

import dev.izumi.appopsnext.privilege.PrivilegedProcess
import dev.izumi.appopsnext.privilege.PrivilegedProcessLauncher
import dev.izumi.appopsnext.privilege.SuProcess
import java.io.File
import java.io.IOException
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** Runs the real install script in the local shell, with stand-ins for `pm` and `am`. */
class PrivilegedApkInstallerTest {
    @get:Rule
    val folder = TemporaryFolder()

    private lateinit var apk: File
    private lateinit var received: File
    private lateinit var pmArguments: File
    private lateinit var amArguments: File
    private var process: Process? = null

    @Before
    fun setUp() {
        // Larger than a pipe holds, so a command that stops reading is noticed.
        apk = folder.newFile("update.apk").apply { writeBytes(ByteArray(APK_BYTES) { it.toByte() }) }
        received = File(folder.root, "received")
        pmArguments = File(folder.root, "pm-arguments")
        amArguments = File(folder.root, "am-arguments")
        command("am", "echo \"$@\" > '$amArguments'")
    }

    @Test
    fun `streams the whole APK for this user and reopens the app`() {
        command("pm", "echo \"$@\" > '$pmArguments'; cat > '$received'; echo Success")

        assertEquals(PrivilegedApkInstaller.Result.Installed, installer().install(apk))

        assertArrayEquals(apk.readBytes(), received.readBytes())
        assertEquals("install -r --user 10 -S $APK_BYTES", pmArguments.readText().trim())
        assertEquals("start --user 10 -n $REOPEN", amArguments.readText().trim())
    }

    @Test
    fun `reports a refusal that comes before the APK is read`() {
        command("pm", "echo 'Failure [INSTALL_FAILED_USER_RESTRICTED]' >&2; exit 1")

        val result = installer().install(apk) as PrivilegedApkInstaller.Result.Failed

        assertTrue(result.reason, result.reason.contains("INSTALL_FAILED_USER_RESTRICTED"))
        assertFalse(amArguments.exists())
    }

    @Test
    fun `reopens the app when the shell is told to end during the install`() {
        val started = File(folder.root, "started")
        command("pm", "cat > /dev/null; touch '$started'; sleep 1; echo Success")
        val install = Thread { installer().install(apk) }.apply { start() }
        waitUntil { started.exists() }

        // What Shizuku does to the shell once the replaced app is gone.
        process!!.destroy()

        install.join(WAIT_MILLIS)
        waitUntil { amArguments.exists() && amArguments.length() > 0 }
    }

    @Test
    fun `gives up when the package manager does not answer`() {
        command("pm", "cat > /dev/null; sleep 2")

        assertEquals(PrivilegedApkInstaller.Result.Failed("Timed out"), installer(timeoutMillis = 200).install(apk))
    }

    @Test
    fun `reports a missing APK and a process that cannot start`() {
        val missing = installer().install(File(folder.root, "missing.apk"))
        assertTrue(missing is PrivilegedApkInstaller.Result.Failed)

        val broken = PrivilegedApkInstaller(
            launcher = { PrivilegedProcessLauncher { throw IOException("no shell") } },
            userId = 0,
            reopen = REOPEN,
        ).install(apk) as PrivilegedApkInstaller.Result.Failed
        assertTrue(broken.reason, broken.reason.contains("no shell"))
    }

    private fun installer(timeoutMillis: Long = WAIT_MILLIS) = PrivilegedApkInstaller(
        launcher = { PrivilegedProcessLauncher(::launchLocally) },
        userId = 10,
        reopen = REOPEN,
        timeoutMillis = timeoutMillis,
    )

    private fun launchLocally(arguments: List<String>): PrivilegedProcess {
        assertEquals("/system/bin/sh", arguments.first())
        val builder = ProcessBuilder(listOf("/bin/sh") + arguments.drop(1))
        builder.environment()["PATH"] = "${folder.root}:/usr/bin:/bin"
        return SuProcess(builder.start().also { process = it })
    }

    private fun command(name: String, body: String) {
        File(folder.root, name).apply {
            writeText("#!/bin/sh\n$body\n")
            setExecutable(true)
        }
    }

    private fun waitUntil(condition: () -> Boolean) {
        val deadline = System.nanoTime() + WAIT_MILLIS * 1_000_000
        while (!condition()) {
            assertTrue("Timed out waiting", System.nanoTime() < deadline)
            Thread.sleep(20)
        }
    }

    private companion object {
        const val APK_BYTES = 300_000
        const val WAIT_MILLIS = 10_000L
        const val REOPEN = "dev.izumi.appopsnext/dev.izumi.appopsnext.MainActivity"
    }
}
