package dev.izumi.appopsnext.monitor

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test

class MonitorRestorerTest {
    private var enabled = true
    private var running = false
    private var ready = true
    private var refusal: Exception? = null
    private var now = 0L
    private var starts = 0
    private var refused = 0

    private val restorer = MonitorRestorer(
        isEnabled = { enabled },
        isRunning = { running },
        isAccessReady = { ready },
        startService = { refusal?.let { throw it }; starts++ },
        onRefused = { refused++ },
        nowMillis = { now },
    )

    @Test
    fun `shizuku started after the app brings the monitor back`() = runBlocking {
        ready = false
        restorer.restore()
        assertEquals(0, starts)

        ready = true
        restorer.restore()
        assertEquals(1, starts)
    }

    @Test
    fun `a monitor that is off or running is left alone`() = runBlocking {
        enabled = false
        restorer.restore()
        enabled = true
        running = true
        restorer.restore()
        assertEquals(0, starts)
    }

    @Test
    fun `root mode starts the service before access is there`() = runBlocking {
        ready = false
        restorer.restore(waitsForAccess = true)
        assertEquals(1, starts)
    }

    @Test
    fun `a start refused in the background is tried again at once in the foreground`() = runBlocking {
        refusal = IllegalStateException("background")
        restorer.restore()
        assertEquals(1, refused)

        refusal = null
        restorer.restore()
        assertEquals(1, starts)
    }

    @Test
    fun `callers that ask together start the service once`() = runBlocking {
        repeat(3) { restorer.restore() }
        assertEquals(1, starts)

        now = 30_000
        restorer.restore()
        assertEquals(2, starts)
    }
}
