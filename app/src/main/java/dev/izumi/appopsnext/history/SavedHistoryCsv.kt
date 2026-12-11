package dev.izumi.appopsnext.history

import dev.izumi.appopsnext.presentation.history.ResolvedHistoryEvent
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/**
 * The saved records as CSV, oldest first, for reading in a spreadsheet. Times
 * carry the device's offset so they stay unambiguous on another computer. The
 * byte-order mark lets spreadsheet apps detect UTF-8 for app names in any script.
 */
object SavedHistoryCsv {
    private val header = listOf(
        "time",
        "package",
        "app",
        "operation",
        "count",
        "duration_ms",
        "uid",
        "uid_state",
        "attribution_tag",
    )

    fun write(archive: Map<String, ArchivedHistory>, zoneId: ZoneId): String {
        val formatter = DateTimeFormatter.ISO_OFFSET_DATE_TIME
        val rows = archive.values
            .flatMap { it.events }
            .sortedWith(compareBy<ResolvedHistoryEvent> { it.event.accessTimeMillis }.thenBy { it.event.packageName })
            .map { resolved ->
                val event = resolved.event
                listOf(
                    formatter.format(Instant.ofEpochMilli(event.accessTimeMillis).atZone(zoneId)),
                    event.packageName,
                    plainText(resolved.app.label),
                    event.operationName,
                    event.accessCount.toString(),
                    event.durationMillis?.toString().orEmpty(),
                    event.uid.toString(),
                    event.uidState,
                    plainText(event.attributionTag.orEmpty()),
                )
            }
        return buildString {
            append(BYTE_ORDER_MARK)
            (listOf(header) + rows).forEach { row ->
                row.joinTo(this, separator = ",", transform = ::field)
                append("\r\n")
            }
        }
    }

    /**
     * App names and attribution tags come from other apps. Spreadsheet apps read a cell
     * that starts like a formula as one, so such text gets a leading apostrophe, which
     * they show as text and leave out of the cell.
     */
    internal fun plainText(value: String): String =
        if (value.firstOrNull() in FORMULA_STARTS) "'$value" else value

    /** Quotes a field only when it holds a separator, a quote or a line break. */
    internal fun field(value: String): String =
        if (value.any { it == ',' || it == '"' || it == '\n' || it == '\r' }) {
            "\"" + value.replace("\"", "\"\"") + "\""
        } else {
            value
        }

    private const val BYTE_ORDER_MARK = 0xFEFF.toChar()
    private val FORMULA_STARTS = setOf('=', '+', '-', '@', '\t', '\r')
}
