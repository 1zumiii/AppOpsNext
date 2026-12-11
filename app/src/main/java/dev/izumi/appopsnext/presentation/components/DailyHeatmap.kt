package dev.izumi.appopsnext.presentation.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import java.time.DayOfWeek
import kotlinx.coroutines.flow.distinctUntilChanged
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import java.time.temporal.TemporalAdjusters
import java.time.temporal.WeekFields

/**
 * A calendar heatmap of daily counts: one column per week, one row per weekday,
 * the current week on the right, its remaining days left empty. A span wider than
 * the screen scrolls sideways and opens on the latest weeks. Days in
 * [dataStart, dataEnd] with accesses are tinted by their share of the busiest day; days
 * without accesses, and days outside that span, stay neutral.
 * Days in [highlight] use the error color, to mark a range picked elsewhere.
 */
@Composable
fun DailyHeatmap(
    counts: Map<LocalDate, Int>,
    dataStart: LocalDate,
    dataEnd: LocalDate,
    modifier: Modifier = Modifier,
    highlight: ClosedRange<LocalDate>? = null,
) {
    val locale = LocalConfiguration.current.locales[0]
    val firstDayOfWeek = remember(locale) { WeekFields.of(locale).firstDayOfWeek }
    val baseColor = MaterialTheme.colorScheme.primary
    val highlightColor = MaterialTheme.colorScheme.error
    val emptyColor = MaterialTheme.colorScheme.surfaceContainerHighest
    BoxWithConstraints(modifier = modifier.fillMaxWidth()) {
        // The cell size fills the width with whole weeks. Longer spans keep that size and scroll.
        val visible = DailyHeatmapLayout.visibleColumns(maxWidth)
        val columns = DailyHeatmapLayout.columnCount(
            visibleColumns = visible,
            weeksNeeded = DailyHeatmapLayout.weeksBetween(dataStart, dataEnd, firstDayOfWeek),
        )
        val cell = (maxWidth - HeatmapGap * (visible - 1)) / visible
        val cells = remember(counts, dataStart, dataEnd, highlight, columns, firstDayOfWeek) {
            DailyHeatmapLayout.cells(counts, dataStart, dataEnd, columns, firstDayOfWeek, highlight)
        }
        val scrollState = rememberScrollState(initial = Int.MAX_VALUE)
        // Opens on the latest weeks, and moves there again when a new week adds a column.
        LaunchedEffect(scrollState) {
            snapshotFlow { scrollState.maxValue }
                .distinctUntilChanged()
                .collect { scrollState.scrollTo(it) }
        }
        Canvas(
            modifier = Modifier
                .horizontalFadingEdges(scrollState)
                .horizontalScroll(scrollState)
                .width(cell * columns + HeatmapGap * (columns - 1))
                .height(cell * DAYS_PER_WEEK + HeatmapGap * (DAYS_PER_WEEK - 1)),
        ) {
            val cellPx = cell.toPx()
            val stepPx = cellPx + HeatmapGap.toPx()
            val radius = CornerRadius(minOf(cellPx / 4f, 3.dp.toPx()))
            cells.forEach { item ->
                val color = when {
                    item.level == null -> emptyColor
                    item.highlighted -> highlightColor.copy(alpha = item.level)
                    else -> baseColor.copy(alpha = item.level)
                }
                drawRoundRect(
                    color = color,
                    topLeft = Offset(item.column * stepPx, item.row * stepPx),
                    size = Size(cellPx, cellPx),
                    cornerRadius = radius,
                )
            }
        }
    }
}

data class HeatmapCell(
    val date: LocalDate,
    val column: Int,
    val row: Int,
    /** Opacity between [DailyHeatmapLayout.MIN_LEVEL] and 1, or null for a day without accesses or data. */
    val level: Float?,
    val highlighted: Boolean,
)

object DailyHeatmapLayout {
    const val MIN_LEVEL = 0.3f

    /** Whole weeks touched by [start]..[end], counted by calendar week. */
    fun weeksBetween(start: LocalDate, end: LocalDate, firstDayOfWeek: DayOfWeek): Int {
        val first = start.with(TemporalAdjusters.previousOrSame(firstDayOfWeek))
        val last = end.with(TemporalAdjusters.previousOrSame(firstDayOfWeek))
        return (ChronoUnit.WEEKS.between(first, last) + 1).toInt().coerceAtLeast(1)
    }

    /** Whole weeks that fit the width at the preferred cell size. */
    fun visibleColumns(availableWidth: Dp): Int =
        ((availableWidth + HeatmapGap) / (PreferredCell + HeatmapGap)).toInt().coerceAtLeast(1)

    /** At least a screenful, so a short span still fills the width, and every week past that. */
    fun columnCount(visibleColumns: Int, weeksNeeded: Int): Int = maxOf(visibleColumns, weeksNeeded)

    /**
     * Null for a day without accesses, which stays grey like a day without data.
     * Otherwise 0.3 for a single access and 1 for the busiest day, linear between.
     */
    fun level(count: Int, max: Int): Float? = when {
        count <= 0 -> null
        max <= 1 -> 1f
        else -> MIN_LEVEL + (1f - MIN_LEVEL) * (count.coerceAtMost(max) - 1) / (max - 1)
    }

    fun cells(
        counts: Map<LocalDate, Int>,
        dataStart: LocalDate,
        dataEnd: LocalDate,
        columns: Int,
        firstDayOfWeek: DayOfWeek,
        highlight: ClosedRange<LocalDate>?,
    ): List<HeatmapCell> {
        val lastWeekStart = dataEnd.with(TemporalAdjusters.previousOrSame(firstDayOfWeek))
        val gridStart = lastWeekStart.minusWeeks(columns - 1L)
        val max = counts.filterKeys { it in dataStart..dataEnd && it >= gridStart }.values.maxOrNull() ?: 0
        return (0 until columns).flatMap { column ->
            (0 until DAYS_PER_WEEK).map { row ->
                val date = gridStart.plusDays(column * 7L + row)
                // Days after today complete the current week as empty cells.
                val hasData = !date.isAfter(dataEnd) && !date.isBefore(dataStart)
                HeatmapCell(
                    date = date,
                    column = column,
                    row = row,
                    level = if (hasData) level(counts[date] ?: 0, max) else null,
                    highlighted = hasData && highlight != null && date in highlight,
                )
            }
        }
    }
}

private const val DAYS_PER_WEEK = 7
private val HeatmapGap = 3.dp
private val PreferredCell = 14.dp
