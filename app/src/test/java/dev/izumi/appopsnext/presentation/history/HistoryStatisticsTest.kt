package dev.izumi.appopsnext.presentation.history

import dev.izumi.appopsnext.apps.model.InstalledApp
import dev.izumi.appopsnext.history.model.AppOpHistoryEvent
import dev.izumi.appopsnext.history.model.HistoryPermission
import java.time.LocalDate
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Test

class HistoryStatisticsTest {
    private val zoneId = ZoneId.of("Asia/Shanghai")
    private val app = InstalledApp(
        label = "Example",
        packageName = "com.example",
        uid = 10_123,
        isSystemApp = false,
    )

    @Test
    fun `daily counts include zero days and ignore older events`() {
        val now = LocalDate.of(2026, 7, 24)
            .atTime(12, 0)
            .atZone(zoneId)
            .toInstant()
            .toEpochMilli()
        val events = listOf(
            event(LocalDate.of(2026, 7, 24)),
            event(LocalDate.of(2026, 7, 24), accessCount = 3),
            event(LocalDate.of(2026, 7, 22)),
            event(LocalDate.of(2026, 7, 17)),
        )

        assertEquals(
            listOf(0, 0, 0, 0, 1, 0, 4),
            HistoryStatistics.dailyCounts(
                events = events,
                nowMillis = now,
                zoneId = zoneId,
            ).map(DailyHistoryCount::count),
        )
    }

    @Test
    fun `accesses by day add up every permission and skip denial-only entries`() {
        val camera = PermissionHistory(
            permission = HistoryPermission("CAMERA"),
            events = listOf(
                event(LocalDate.of(2026, 7, 24), accessCount = 2),
                event(LocalDate.of(2026, 7, 22)),
            ),
        )
        val location = PermissionHistory(
            permission = HistoryPermission("FINE_LOCATION"),
            events = listOf(
                event(LocalDate.of(2026, 7, 24), accessCount = 3),
                event(LocalDate.of(2026, 7, 23), accessCount = 0),
            ),
        )

        assertEquals(
            mapOf(LocalDate.of(2026, 7, 24) to 5, LocalDate.of(2026, 7, 22) to 1),
            HistoryStatistics.accessesByDay(listOf(camera, location), zoneId),
        )
    }

    @Test
    fun `heatmap starts at the system window unless saved records reach further`() {
        val today = LocalDate.of(2026, 12, 7)
        val counts = mapOf(LocalDate.of(2026, 9, 16) to 4)

        assertEquals(LocalDate.of(2026, 11, 8), HistoryStatistics.heatmapStart(today, counts, false))
        assertEquals(LocalDate.of(2026, 9, 16), HistoryStatistics.heatmapStart(today, counts, true))
        assertEquals(LocalDate.of(2026, 11, 8), HistoryStatistics.heatmapStart(today, emptyMap(), true))
    }

    @Test
    fun `day timeline lists the accesses the heatmap counts for that day, newest first`() {
        val day = LocalDate.of(2026, 7, 24)
        val camera = PermissionHistory(
            permission = HistoryPermission("CAMERA"),
            events = listOf(
                event(day, hour = 9),
                event(day, hour = 15, accessCount = 2),
                event(day, hour = 12, accessCount = 0),
                event(LocalDate.of(2026, 7, 23), hour = 23),
            ),
        )
        val clipboard = PermissionHistory(
            permission = HistoryPermission("READ_CLIPBOARD"),
            events = listOf(
                event(day, hour = 18, accessCount = 4, aggregated = true),
                event(day, hour = 11),
            ),
        )
        val permissions = listOf(camera, clipboard)

        val timeline = HistoryStatistics.dayTimeline(permissions, day, zoneId)

        assertEquals(listOf(15, 11, 9), timeline.individual.map { hourOf(it) })
        assertEquals(listOf("CAMERA", "READ_CLIPBOARD", "CAMERA"), timeline.individual.map { it.permission.shellOperationName })
        assertEquals(listOf(18), timeline.intervals.map { hourOf(it) })
        assertEquals(HistoryStatistics.accessesByDay(permissions, zoneId)[day], timeline.accessCount)
    }

    @Test
    fun `day timeline of a day without accesses is empty`() {
        val camera = PermissionHistory(
            permission = HistoryPermission("CAMERA"),
            events = listOf(event(LocalDate.of(2026, 7, 24), accessCount = 0)),
        )

        val timeline = HistoryStatistics.dayTimeline(listOf(camera), LocalDate.of(2026, 7, 24), zoneId)

        assertEquals(true, timeline.isEmpty)
        assertEquals(0, timeline.accessCount)
    }

    private fun hourOf(entry: HistoryDayEntry): Int =
        java.time.Instant.ofEpochMilli(entry.item.event.accessTimeMillis).atZone(zoneId).hour

    private fun event(
        date: LocalDate,
        accessCount: Int = 1,
        hour: Int = 10,
        aggregated: Boolean = false,
    ): ResolvedHistoryEvent =
        ResolvedHistoryEvent(
            event = AppOpHistoryEvent(
                uid = app.uid,
                packageName = app.packageName,
                operationName = "CAMERA",
                attributionTag = null,
                accessTimeMillis = date
                    .atTime(hour, 0)
                    .atZone(zoneId)
                    .toInstant()
                    .toEpochMilli(),
                durationMillis = null,
                uidState = "top",
                flags = "s",
                accessCount = accessCount,
                isAggregated = aggregated,
            ),
            app = app,
        )
}
