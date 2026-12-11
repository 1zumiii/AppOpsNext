package dev.izumi.appopsnext.root

/**
 * The bind of the root bridge that is still waiting for its connection, if any.
 * Each bind gets its own number, so the time limit of an earlier bind cannot end
 * a later one, and a bind that never connects cannot keep later requests waiting.
 */
internal class RootBindAttempts {
    var pending: Boolean = false
        private set
    private var current = 0

    /** Starts a bind and returns its number for [expire]. */
    fun begin(): Int {
        pending = true
        return ++current
    }

    /** The bind connected, failed or was disconnected. */
    fun finished() {
        pending = false
    }

    /** True when [attempt] is the bind still waiting, which then stops waiting. */
    fun expire(attempt: Int): Boolean {
        if (!pending || attempt != current) return false
        pending = false
        return true
    }
}
