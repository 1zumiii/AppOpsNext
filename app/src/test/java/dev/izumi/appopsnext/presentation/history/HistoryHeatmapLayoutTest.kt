package dev.izumi.appopsnext.presentation.history

import java.time.DayOfWeek
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HistoryHeatmapLayoutTest {
    // A Saturday, so the current week has a day left after it.
    private val today = LocalDate.of(2026, 12, 12)
    private val gridStart = HistoryHeatmapLayout.gridStart(today, DayOfWeek.MONDAY)
    private val dataStart = today.minusDays(29)
    private val step = 10f

    @Test
    fun `grid starts on the first weekday twenty weeks before this week`() {
        assertEquals(LocalDate.of(2026, 7, 20), gridStart)
        assertEquals(DayOfWeek.MONDAY, gridStart.dayOfWeek)
        assertEquals(20, HistoryHeatmapLayout.columnOf(today, gridStart))
        assertEquals(5, HistoryHeatmapLayout.rowOf(today, gridStart))
    }

    @Test
    fun `point picks the day of its cell`() {
        val day = dayAt(column = 18, row = 2)

        assertEquals(gridStart.plusDays(18 * 7L + 2), day)
        assertEquals(18, HistoryHeatmapLayout.columnOf(day, gridStart))
        assertEquals(2, HistoryHeatmapLayout.rowOf(day, gridStart))
    }

    @Test
    fun `days after today and before the data hold to the nearest day with data`() {
        assertEquals(today, dayAt(column = 20, row = 6))
        assertEquals(dataStart, dayAt(column = 0, row = 0))
    }

    @Test
    fun `points past the edges stay on the grid`() {
        assertEquals(today, HistoryHeatmapLayout.dayAt(10_000f, 10_000f, step, gridStart, dataStart, today))
        assertEquals(dataStart, HistoryHeatmapLayout.dayAt(-50f, -50f, step, gridStart, dataStart, today))
    }

    @Test
    fun `data older than the grid starts at the grid`() {
        val day = HistoryHeatmapLayout.dayAt(0f, 0f, step, gridStart, today.minusYears(1), today)

        assertEquals(gridStart, day)
    }

    @Test
    fun `accessibility nodes cover the days with data on the grid`() {
        val days = HistoryHeatmapLayout.days(gridStart, dataStart, today)
        assertEquals(30, days.size)
        assertEquals(dataStart, days.first())
        assertEquals(today, days.last())
        assertEquals(gridStart, HistoryHeatmapLayout.days(gridStart, today.minusYears(1), today).first())
        assertEquals(emptyList<LocalDate>(), HistoryHeatmapLayout.days(gridStart, today.plusDays(1), today))
    }

    @Test
    fun `panel sits opposite the picked day and moves only past the margin`() {
        assertTrue(HistoryHeatmapLayout.panelOnStart(column = 15, previousOnStart = false))
        assertFalse(HistoryHeatmapLayout.panelOnStart(column = 5, previousOnStart = true))
        // Column 10 is the middle: the panel keeps its side there.
        assertTrue(HistoryHeatmapLayout.panelOnStart(column = 10, previousOnStart = true))
        assertFalse(HistoryHeatmapLayout.panelOnStart(column = 10, previousOnStart = false))
    }

    @Test
    fun `panel never covers the picked day`() {
        val columns = HistoryHeatmapLayout.COLUMNS
        val panel = HistoryHeatmapLayout.PANEL_WIDTH_FRACTION
        for (column in 0 until columns) {
            for (previous in listOf(true, false)) {
                val onStart = HistoryHeatmapLayout.panelOnStart(column, previous)
                val left = column.toFloat() / columns
                val right = (column + 1f) / columns
                if (onStart) {
                    assertTrue("column $column", left >= panel)
                } else {
                    assertTrue("column $column", right <= 1f - panel)
                }
            }
        }
    }

    private fun dayAt(column: Int, row: Int): LocalDate =
        HistoryHeatmapLayout.dayAt(
            x = column * step + step / 2,
            y = row * step + step / 2,
            stepPx = step,
            gridStart = gridStart,
            dataStart = dataStart,
            dataEnd = today,
        )
}
