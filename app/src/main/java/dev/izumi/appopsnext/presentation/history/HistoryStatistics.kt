package dev.izumi.appopsnext.presentation.history

import dev.izumi.appopsnext.history.AppOpsHistoryRepository
import dev.izumi.appopsnext.history.model.HistoryPermission
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

data class HistoryDayEntry(
    val permission: HistoryPermission,
    val item: ResolvedHistoryEvent,
)

data class HistoryDayTimeline(
    val individual: List<HistoryDayEntry>,
    val intervals: List<HistoryDayEntry>,
) {
    val isEmpty: Boolean get() = individual.isEmpty() && intervals.isEmpty()
    val accessCount: Int get() = (individual + intervals).sumOf { it.item.event.accessCount }
}

data class DailyHistoryCount(
    val date: LocalDate,
    val count: Int,
)

object HistoryStatistics {
    fun dailyCounts(
        events: List<ResolvedHistoryEvent>,
        nowMillis: Long,
        zoneId: ZoneId,
        dayCount: Int = DEFAULT_DAY_COUNT,
    ): List<DailyHistoryCount> {
        require(dayCount > 0) { "dayCount must be positive" }
        val today = Instant.ofEpochMilli(nowMillis)
            .atZone(zoneId)
            .toLocalDate()
        val firstDay = today.minusDays(dayCount.toLong() - 1)
        val countsByDate = events
            .mapNotNull {
                val date = Instant.ofEpochMilli(it.event.accessTimeMillis)
                    .atZone(zoneId)
                    .toLocalDate()
                if (date.isBefore(firstDay) || date.isAfter(today)) {
                    null
                } else {
                    date to it.event.accessCount
                }
            }
            .groupBy(
                keySelector = Pair<LocalDate, Int>::first,
                valueTransform = Pair<LocalDate, Int>::second,
            )
            .mapValues { (_, counts) -> counts.sum() }

        return (0 until dayCount).map { dayOffset ->
            val date = firstDay.plusDays(dayOffset.toLong())
            DailyHistoryCount(
                date = date,
                count = countsByDate[date] ?: 0,
            )
        }
    }

    /** Accesses per local day across every permission, for the overview heatmap. */
    fun accessesByDay(
        permissions: List<PermissionHistory>,
        zoneId: ZoneId,
    ): Map<LocalDate, Int> = permissions
        .flatMap { it.events }
        .filter { it.event.accessCount > 0 }
        .groupingBy { Instant.ofEpochMilli(it.event.accessTimeMillis).atZone(zoneId).toLocalDate() }
        .fold(0) { total, event -> total + event.event.accessCount }

    /**
     * The accesses [accessesByDay] counts for [day], newest first, so the day's list adds
     * up to the number its heatmap cell shows. Interval counts are kept apart, as their
     * time is only the end of an interval.
     */
    fun dayTimeline(
        permissions: List<PermissionHistory>,
        day: LocalDate,
        zoneId: ZoneId,
    ): HistoryDayTimeline {
        val entries = permissions
            .flatMap { history -> history.events.map { HistoryDayEntry(history.permission, it) } }
            .filter {
                it.item.event.accessCount > 0 &&
                    Instant.ofEpochMilli(it.item.event.accessTimeMillis).atZone(zoneId).toLocalDate() == day
            }
            .sortedByDescending { it.item.event.accessTimeMillis }
        return HistoryDayTimeline(
            individual = entries.filterNot { it.item.event.isAggregated },
            intervals = entries.filter { it.item.event.isAggregated },
        )
    }

    /**
     * The first day the heatmap has data for: the system's 30-day window, or the
     * oldest saved record when saving reaches further back.
     */
    fun heatmapStart(
        today: LocalDate,
        counts: Map<LocalDate, Int>,
        savingIndividualRecords: Boolean,
    ): LocalDate {
        val window = today.minusDays(AppOpsHistoryRepository.HISTORY_WINDOW_DAYS - 1L)
        val oldest = counts.keys.minOrNull()
        return if (savingIndividualRecords && oldest != null) minOf(window, oldest) else window
    }

    private const val DEFAULT_DAY_COUNT = 7
}
