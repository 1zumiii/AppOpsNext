package dev.izumi.appopsnext.monitor

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Brings the monitor back while its switch is on and nothing is watching.
 *
 * A force stop, a reboot, or Shizuku starting later than this app each leave
 * the switch on with no session. The callers ask whenever one of these may have
 * changed, and this decides whether a start makes sense.
 */
internal class MonitorRestorer(
    private val isEnabled: suspend () -> Boolean,
    private val isRunning: () -> Boolean,
    private val isAccessReady: () -> Boolean,
    private val startService: () -> Unit,
    /** The system can refuse a foreground service from the background. The next call tries again. */
    private val onRefused: (Exception) -> Unit,
    private val nowMillis: () -> Long,
) {
    private val mutex = Mutex()
    private var lastStart: Long? = null

    /** With [waitsForAccess] the service starts first and waits for access itself. */
    suspend fun restore(waitsForAccess: Boolean = false) = mutex.withLock {
        if (isRunning() || !isEnabled()) return@withLock
        if (!waitsForAccess && !isAccessReady()) return@withLock
        // Several callers ask at once when access arrives, and a start takes a moment.
        val now = nowMillis()
        if (lastStart?.let { now - it < MIN_INTERVAL_MILLIS } == true) return@withLock
        try {
            startService()
            lastStart = now
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            onRefused(error)
        }
    }

    private companion object {
        const val MIN_INTERVAL_MILLIS = 30_000L
    }
}
