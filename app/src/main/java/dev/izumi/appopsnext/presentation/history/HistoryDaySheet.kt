package dev.izumi.appopsnext.presentation.history

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.izumi.appopsnext.R
import dev.izumi.appopsnext.apps.model.InstalledApp
import dev.izumi.appopsnext.presentation.components.AppBottomSheet
import java.text.NumberFormat
import java.time.LocalDate
import java.time.ZoneId

/** Every access of one day across the shown permissions, the list behind a heatmap cell. */
@Composable
fun HistoryDaySheet(
    day: LocalDate,
    permissions: List<PermissionHistory>,
    onAppSelected: (InstalledApp) -> Unit,
    onDismiss: () -> Unit,
) {
    val locale = LocalConfiguration.current.locales[0]
    val numberFormat = remember(locale) { NumberFormat.getIntegerInstance(locale) }
    val timeline = remember(permissions, day) {
        HistoryStatistics.dayTimeline(permissions, day, ZoneId.systemDefault())
    }
    AppBottomSheet(
        onDismissRequest = onDismiss,
        title = {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(text = formatHeatmapDay(day, withYear = true))
                Text(
                    text = stringResource(
                        R.string.history_heatmap_day_accesses,
                        numberFormat.format(timeline.accessCount),
                    ),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        text = {
            if (timeline.isEmpty) {
                Text(
                    text = stringResource(R.string.history_heatmap_day_empty),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                LazyColumn {
                    itemsIndexed(
                        items = timeline.individual,
                        key = { index, entry -> "individual:${entry.key()}:$index" },
                    ) { index, entry ->
                        DayTimelineItem(
                            entry = entry,
                            isFirst = index == 0,
                            isLast = index == timeline.individual.lastIndex,
                            onAppSelected = onAppSelected,
                        )
                    }
                    if (timeline.intervals.isNotEmpty()) {
                        item(key = "intervals") {
                            Text(
                                text = stringResource(R.string.history_intervals_header),
                                modifier = Modifier.padding(
                                    top = if (timeline.individual.isEmpty()) 0.dp else 8.dp,
                                    bottom = 12.dp,
                                ),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                        itemsIndexed(
                            items = timeline.intervals,
                            key = { index, entry -> "interval:${entry.key()}:$index" },
                        ) { index, entry ->
                            DayTimelineItem(
                                entry = entry,
                                isFirst = index == 0,
                                isLast = index == timeline.intervals.lastIndex,
                                onAppSelected = onAppSelected,
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(onClick = onDismiss) {
                Text(text = stringResource(R.string.action_dismiss))
            }
        },
    )
}

@Composable
private fun DayTimelineItem(
    entry: HistoryDayEntry,
    isFirst: Boolean,
    isLast: Boolean,
    onAppSelected: (InstalledApp) -> Unit,
) {
    TimelineHistoryItem(
        item = entry.item,
        isFirst = isFirst,
        isLast = isLast,
        onClick = { onAppSelected(entry.item.app) },
        permissionLabel = entry.permission.displayName(),
    )
}

private fun HistoryDayEntry.key(): String =
    "${permission.shellOperationName}:${item.event.packageName}:" +
        "${item.event.accessTimeMillis}:${item.event.attributionTag}"
