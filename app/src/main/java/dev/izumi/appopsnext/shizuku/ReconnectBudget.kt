package dev.izumi.appopsnext.shizuku

/**
 * Limits how often a lost connection is brought back without anyone asking. A
 * backend that connects but then fails every command would otherwise hold each
 * caller for a full connection attempt and a command timeout.
 */
internal class ReconnectBudget(
    private val attempts: Int = ATTEMPTS,
    private val windowMillis: Long = WINDOW_MILLIS,
    private val nowMillis: () -> Long,
) {
    private val taken = ArrayDeque<Long>()

    /** Takes one attempt, or returns false while all of them are used up. */
    @Synchronized
    fun take(): Boolean {
        val now = nowMillis()
        while (taken.isNotEmpty() && now - taken.first() >= windowMillis) taken.removeFirst()
        if (taken.size >= attempts) return false
        taken.addLast(now)
        return true
    }

    /** The user asked for a connection, which starts the count again. */
    @Synchronized
    fun reset() = taken.clear()

    private companion object {
        const val ATTEMPTS = 3
        const val WINDOW_MILLIS = 5 * 60_000L
    }
}
