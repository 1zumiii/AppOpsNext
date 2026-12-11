package dev.izumi.appopsnext.presentation.components

import androidx.compose.ui.unit.dp
import java.time.DayOfWeek
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DailyHeatmapLayoutTest {
    @Test
    fun `level runs from 30 percent for one access to full for the busiest, and empty days have none`() {
        assertNull(DailyHeatmapLayout.level(0, 10))
        assertNull(DailyHeatmapLayout.level(0, 0))
        assertEquals(0.3f, DailyHeatmapLayout.level(1, 10)!!, 0.0001f)
        assertEquals(0.65f, DailyHeatmapLayout.level(5, 9)!!, 0.0001f)
        assertEquals(1f, DailyHeatmapLayout.level(10, 10)!!, 0.0001f)
        assertEquals(1f, DailyHeatmapLayout.level(1, 1)!!, 0.0001f)
    }

    @Test
    fun `a screenful of weeks fills the width and longer spans add columns`() {
        // 14dp cells and 3dp gaps: (360 + 3) / 17 = 21 weeks on screen.
        assertEquals(21, DailyHeatmapLayout.visibleColumns(360.dp))
        assertEquals(21, DailyHeatmapLayout.columnCount(visibleColumns = 21, weeksNeeded = 5))
        assertEquals(30, DailyHeatmapLayout.columnCount(visibleColumns = 21, weeksNeeded = 30))
    }

    @Test
    fun `cells fill the current week, mark days without data and highlight a range`() {
        val today = LocalDate.of(2026, 12, 7) // Monday
        val start = LocalDate.of(2026, 12, 1)
        val counts = mapOf(LocalDate.of(2026, 12, 3) to 4, LocalDate.of(2026, 12, 7) to 2)
        val cells = DailyHeatmapLayout.cells(
            counts = counts,
            dataStart = start,
            dataEnd = today,
            columns = 2,
            firstDayOfWeek = DayOfWeek.MONDAY,
            highlight = LocalDate.of(2026, 12, 6)..today,
        )

        assertEquals(LocalDate.of(2026, 11, 30), cells.first().date)
        assertEquals(LocalDate.of(2026, 12, 13), cells.last().date)
        assertEquals(14, cells.size)
        assertEquals(6, cells.count { it.date.isAfter(today) && it.level == null })
        assertNull(cells.last().level)
        assertFalse(cells.last().highlighted)
        val byDate = cells.associateBy { it.date }
        assertNull(byDate.getValue(LocalDate.of(2026, 11, 30)).level)
        assertEquals(1f, byDate.getValue(LocalDate.of(2026, 12, 3)).level!!, 0.0001f)
        assertEquals(0.3f + 0.7f / 3, byDate.getValue(today).level!!, 0.0001f)
        assertNull(byDate.getValue(LocalDate.of(2026, 12, 6)).level)
        assertEquals(1, byDate.getValue(today).column)
        assertEquals(0, byDate.getValue(today).row)
        assertTrue(byDate.getValue(LocalDate.of(2026, 12, 6)).highlighted)
        assertFalse(byDate.getValue(LocalDate.of(2026, 12, 5)).highlighted)
    }

    @Test
    fun `weeks between counts calendar weeks`() {
        assertEquals(1, DailyHeatmapLayout.weeksBetween(LocalDate.of(2026, 12, 7), LocalDate.of(2026, 12, 7), DayOfWeek.MONDAY))
        assertEquals(13, DailyHeatmapLayout.weeksBetween(LocalDate.of(2026, 9, 16), LocalDate.of(2026, 12, 7), DayOfWeek.MONDAY))
    }
}
