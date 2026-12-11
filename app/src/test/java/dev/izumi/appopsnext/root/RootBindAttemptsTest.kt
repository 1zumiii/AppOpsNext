package dev.izumi.appopsnext.root

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RootBindAttemptsTest {
    @Test
    fun `a bind that never connects stops waiting at its limit`() {
        val binds = RootBindAttempts()
        val attempt = binds.begin()
        assertTrue(binds.pending)
        assertTrue(binds.expire(attempt))
        assertFalse(binds.pending)
        // A second expiry of the same bind changes nothing.
        assertFalse(binds.expire(attempt))
    }

    @Test
    fun `the limit of an earlier bind does not end a later one`() {
        val binds = RootBindAttempts()
        val first = binds.begin()
        binds.finished()
        val second = binds.begin()
        assertFalse(binds.expire(first))
        assertTrue(binds.pending)
        assertTrue(binds.expire(second))
    }

    @Test
    fun `a finished bind is not expired afterwards`() {
        val binds = RootBindAttempts()
        val attempt = binds.begin()
        binds.finished()
        assertFalse(binds.expire(attempt))
        assertFalse(binds.pending)
    }
}
