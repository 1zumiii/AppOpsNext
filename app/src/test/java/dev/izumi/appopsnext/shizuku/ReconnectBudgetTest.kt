package dev.izumi.appopsnext.shizuku

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ReconnectBudgetTest {
    private var now = 0L
    private val budget = ReconnectBudget(attempts = 2, windowMillis = 1_000) { now }

    @Test
    fun `attempts run out and return one by one as the window moves on`() {
        assertTrue(budget.take())
        now = 400
        assertTrue(budget.take())
        now = 999
        assertFalse(budget.take())
        now = 1_000
        assertTrue(budget.take())
        assertFalse(budget.take())
        now = 1_400
        assertTrue(budget.take())
    }

    @Test
    fun `a request of the user starts the count again`() {
        repeat(2) { budget.take() }
        assertFalse(budget.take())
        budget.reset()
        assertTrue(budget.take())
    }
}
