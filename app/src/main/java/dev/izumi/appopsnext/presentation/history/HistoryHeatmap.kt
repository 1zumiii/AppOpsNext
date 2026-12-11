package dev.izumi.appopsnext.presentation.history

import android.text.format.DateUtils
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.izumi.appopsnext.R
import dev.izumi.appopsnext.presentation.components.DailyHeatmapLayout
import java.text.NumberFormat
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import java.time.temporal.TemporalAdjusters
import java.time.temporal.WeekFields

/**
 * The history page's heatmap: a fixed grid of the last [HistoryHeatmapLayout.COLUMNS]
 * weeks that neither scrolls nor lets the page scroll from it. Touching or sliding over
 * it picks the day under the finger, and a panel on the far side names that day, its
 * access count and a button to its timeline. The panel stays after the finger lifts.
 */
@Composable
fun HistoryHeatmap(
    counts: Map<LocalDate, Int>,
    dataStart: LocalDate,
    dataEnd: LocalDate,
    selected: LocalDate?,
    onSelectedChange: (LocalDate?) -> Unit,
    onOpenDay: (LocalDate) -> Unit,
    modifier: Modifier = Modifier,
) {
    val locale = LocalConfiguration.current.locales[0]
    val firstDayOfWeek = remember(locale) { WeekFields.of(locale).firstDayOfWeek }
    val baseColor = MaterialTheme.colorScheme.primary
    val emptyColor = MaterialTheme.colorScheme.surfaceContainerHighest
    val outlineColor = MaterialTheme.colorScheme.onSurface
    val haptics = LocalHapticFeedback.current
    val currentSelected by rememberUpdatedState(selected)
    val currentOnSelectedChange by rememberUpdatedState(onSelectedChange)
    val cells = remember(counts, dataStart, dataEnd, firstDayOfWeek) {
        DailyHeatmapLayout.cells(
            counts = counts,
            dataStart = dataStart,
            dataEnd = dataEnd,
            columns = HistoryHeatmapLayout.COLUMNS,
            firstDayOfWeek = firstDayOfWeek,
            highlight = null,
        )
    }
    val gridStart = remember(dataEnd, firstDayOfWeek) {
        HistoryHeatmapLayout.gridStart(dataEnd, firstDayOfWeek)
    }
    // The panel side only changes past a margin, so it does not flicker near the middle.
    // Plain memory rather than state: it is worked out from the selection on every pass.
    val panelMemory = remember { PanelMemory() }
    selected?.let {
        panelMemory.onStart = HistoryHeatmapLayout.panelOnStart(
            column = HistoryHeatmapLayout.columnOf(it, gridStart),
            previousOnStart = panelMemory.onStart,
        )
        panelMemory.lastDay = it
    }
    val panelOnStart = panelMemory.onStart
    val panelBias by animateFloatAsState(if (panelOnStart) -1f else 1f, label = "panelSide")

    BoxWithConstraints(modifier = modifier.fillMaxWidth()) {
        val gap = HeatmapGap
        val cell = (maxWidth - gap * (HistoryHeatmapLayout.COLUMNS - 1)) / HistoryHeatmapLayout.COLUMNS
        val height = cell * HistoryHeatmapLayout.ROWS + gap * (HistoryHeatmapLayout.ROWS - 1)
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(height)
                .pointerInput(gridStart, dataStart, dataEnd, cell) {
                    val step = (cell + gap).toPx()
                    fun dayAt(position: Offset) = HistoryHeatmapLayout.dayAt(
                        x = position.x,
                        y = position.y,
                        stepPx = step,
                        gridStart = gridStart,
                        dataStart = dataStart,
                        dataEnd = dataEnd,
                    )
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        down.consume()
                        val first = dayAt(down.position)
                        // Touching the day already shown, without sliding off it, closes the panel.
                        val wasShown = first == currentSelected
                        var current = first
                        var moved = false
                        if (!wasShown) {
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            currentOnSelectedChange(first)
                        }
                        while (true) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull { it.id == down.id } ?: break
                            change.consume()
                            if (!change.pressed) break
                            val day = dayAt(change.position)
                            if (day != current) {
                                current = day
                                moved = true
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                currentOnSelectedChange(day)
                            }
                        }
                        if (wasShown && !moved) currentOnSelectedChange(null)
                    }
                },
        ) {
            val cellPx = cell.toPx()
            val stepPx = cellPx + gap.toPx()
            val radius = CornerRadius(minOf(cellPx / 4f, 3.dp.toPx()))
            cells.forEach { item ->
                drawRoundRect(
                    color = item.level?.let { baseColor.copy(alpha = it) } ?: emptyColor,
                    topLeft = Offset(item.column * stepPx, item.row * stepPx),
                    size = Size(cellPx, cellPx),
                    cornerRadius = radius,
                )
            }
            selected?.let { day ->
                val stroke = 2.dp.toPx()
                val column = HistoryHeatmapLayout.columnOf(day, gridStart)
                val row = HistoryHeatmapLayout.rowOf(day, gridStart)
                drawRoundRect(
                    color = outlineColor,
                    topLeft = Offset(column * stepPx - stroke / 2, row * stepPx - stroke / 2),
                    size = Size(cellPx + stroke, cellPx + stroke),
                    cornerRadius = CornerRadius(radius.x + stroke / 2),
                    style = Stroke(width = stroke),
                )
            }
        }
        // The grid is drawn and touched as one canvas. These nodes give each day with data its
        // own entry for TalkBack and other accessibility services, and take no touches.
        HeatmapDayNodes(
            days = remember(gridStart, dataStart, dataEnd) {
                HistoryHeatmapLayout.days(gridStart, dataStart, dataEnd)
            },
            gridStart = gridStart,
            counts = counts,
            cell = cell,
            step = cell + gap,
            onOpenDay = onOpenDay,
        )
        AnimatedVisibility(
            visible = selected != null,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(BiasAlignment(panelBias, 0f))
                .width(maxWidth * HistoryHeatmapLayout.PANEL_WIDTH_FRACTION)
                .height(height),
        ) {
            // Keeps the last day while fading out.
            panelMemory.lastDay?.let { day ->
                HeatmapDayPanel(
                    day = day,
                    count = counts[day] ?: 0,
                    onStart = panelOnStart,
                    onOpen = { onOpenDay(day) },
                )
            }
        }
    }
}

/** One node per day, placed over its cell, that reads the day and opens it when it has accesses. */
@Composable
private fun HeatmapDayNodes(
    days: List<LocalDate>,
    gridStart: LocalDate,
    counts: Map<LocalDate, Int>,
    cell: Dp,
    step: Dp,
    onOpenDay: (LocalDate) -> Unit,
) {
    val locale = LocalConfiguration.current.locales[0]
    val numberFormat = remember(locale) { NumberFormat.getIntegerInstance(locale) }
    val openLabel = stringResource(R.string.history_heatmap_day_details)
    days.forEach { day ->
        key(day) {
            val count = counts[day] ?: 0
            val description = stringResource(
                R.string.history_heatmap_day_description,
                formatHeatmapDay(day, withYear = false),
                stringResource(R.string.history_heatmap_day_accesses, numberFormat.format(count)),
            )
            Box(
                modifier = Modifier
                    .offset(
                        x = step * HistoryHeatmapLayout.columnOf(day, gridStart),
                        y = step * HistoryHeatmapLayout.rowOf(day, gridStart),
                    )
                    .size(cell)
                    .semantics {
                        contentDescription = description
                        if (count > 0) {
                            onClick(label = openLabel) {
                                onOpenDay(day)
                                true
                            }
                        }
                    },
            )
        }
    }
}

/** Plain, so a touch on it still reaches the grid below; only its button takes touches. */
@Composable
private fun HeatmapDayPanel(
    day: LocalDate,
    count: Int,
    onStart: Boolean,
    onOpen: () -> Unit,
) {
    // Square on the side flush with the heatmap edge, rounded toward the grid.
    val shape = if (onStart) {
        RoundedCornerShape(topEnd = PanelCorner, bottomEnd = PanelCorner)
    } else {
        RoundedCornerShape(topStart = PanelCorner, bottomStart = PanelCorner)
    }
    val locale = LocalConfiguration.current.locales[0]
    val numberFormat = remember(locale) { NumberFormat.getIntegerInstance(locale) }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .fillMaxHeight()
            .clip(shape)
            .background(MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = PANEL_ALPHA))
            .padding(start = 12.dp, end = 4.dp),
        verticalArrangement = Arrangement.Center,
    ) {
        Text(
            text = formatHeatmapDay(day, withYear = false),
            modifier = Modifier.padding(end = 8.dp),
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        // Holds the button's height even when it is hidden, so the text does not shift.
        Row(
            modifier = Modifier.heightIn(min = 48.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stringResource(R.string.history_heatmap_day_accesses, numberFormat.format(count)),
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            // A day without accesses has no list to open.
            if (count > 0) {
                FilledTonalIconButton(onClick = onOpen) {
                    Icon(
                        painter = painterResource(R.drawable.ic_ph_caret_right),
                        contentDescription = stringResource(R.string.history_heatmap_day_details),
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
        }
    }
}

/** The day with its weekday; the year only when asked for or when it is not this year. */
@Composable
internal fun formatHeatmapDay(day: LocalDate, withYear: Boolean): String {
    val context = LocalContext.current
    val locale = LocalConfiguration.current.locales[0]
    return remember(day, withYear, locale) {
        val millis = day.atTime(12, 0).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        var flags = DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_SHOW_WEEKDAY
        flags = if (withYear) {
            flags or DateUtils.FORMAT_SHOW_YEAR
        } else {
            flags or DateUtils.FORMAT_ABBREV_WEEKDAY or DateUtils.FORMAT_ABBREV_MONTH
        }
        DateUtils.formatDateTime(context, millis, flags)
    }
}

object HistoryHeatmapLayout {
    const val COLUMNS = 21
    const val ROWS = 7

    /** Narrower than the margin [panelOnStart] keeps, so the panel never covers the picked day. */
    const val PANEL_WIDTH_FRACTION = 0.42f
    private const val SWITCH_MARGIN = 0.46f

    fun gridStart(dataEnd: LocalDate, firstDayOfWeek: DayOfWeek): LocalDate =
        dataEnd.with(TemporalAdjusters.previousOrSame(firstDayOfWeek)).minusWeeks(COLUMNS - 1L)

    /** The days the grid shows with data, oldest first. */
    fun days(gridStart: LocalDate, dataStart: LocalDate, dataEnd: LocalDate): List<LocalDate> {
        val first = maxOf(gridStart, dataStart)
        if (first.isAfter(dataEnd)) return emptyList()
        return (0..ChronoUnit.DAYS.between(first, dataEnd)).map(first::plusDays)
    }

    fun columnOf(day: LocalDate, gridStart: LocalDate): Int =
        (ChronoUnit.DAYS.between(gridStart, day) / ROWS).toInt()

    fun rowOf(day: LocalDate, gridStart: LocalDate): Int =
        (ChronoUnit.DAYS.between(gridStart, day) % ROWS).toInt()

    /**
     * The day under a point, held to the grid and to the days with data, so a finger
     * past the edge or over the rest of this week stays on the nearest day that has data.
     */
    fun dayAt(
        x: Float,
        y: Float,
        stepPx: Float,
        gridStart: LocalDate,
        dataStart: LocalDate,
        dataEnd: LocalDate,
    ): LocalDate {
        val column = (x / stepPx).toInt().coerceIn(0, COLUMNS - 1)
        val row = (y / stepPx).toInt().coerceIn(0, ROWS - 1)
        val day = gridStart.plusDays(column * ROWS.toLong() + row)
        val first = maxOf(dataStart, gridStart)
        return when {
            day.isAfter(dataEnd) -> dataEnd
            day.isBefore(first) -> minOf(first, dataEnd)
            else -> day
        }
    }

    /**
     * True to put the panel on the start side. A day right of the middle puts it on the
     * start, and it only moves once the day is past [SWITCH_MARGIN] on the other side.
     */
    fun panelOnStart(column: Int, previousOnStart: Boolean): Boolean {
        val position = (column + 0.5f) / COLUMNS
        return if (previousOnStart) position > SWITCH_MARGIN else position > 1f - SWITCH_MARGIN
    }
}

private class PanelMemory {
    var onStart = true
    var lastDay: LocalDate? = null
}

private val HeatmapGap = 3.dp
private val PanelCorner = 12.dp
private const val PANEL_ALPHA = 0.94f
