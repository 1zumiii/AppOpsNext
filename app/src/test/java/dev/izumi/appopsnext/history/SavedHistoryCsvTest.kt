package dev.izumi.appopsnext.history

import dev.izumi.appopsnext.apps.model.InstalledApp
import dev.izumi.appopsnext.history.model.AppOpHistoryEvent
import dev.izumi.appopsnext.presentation.history.ResolvedHistoryEvent
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SavedHistoryCsvTest {
    @Test
    fun `text that starts like a formula is kept as plain text`() {
        for (start in listOf("=", "+", "-", "@", "\t", "\r")) {
            assertEquals("'${start}1+1", SavedHistoryCsv.plainText("${start}1+1"))
        }
        assertEquals("相机 App", SavedHistoryCsv.plainText("相机 App"))
        assertEquals("a=b", SavedHistoryCsv.plainText("a=b"))
        assertEquals("", SavedHistoryCsv.plainText(""))
    }

    @Test
    fun `rows keep Chinese text, quotes and line breaks and guard outside text only`() {
        val csv = SavedHistoryCsv.write(
            mapOf(
                "CAMERA" to ArchivedHistory(
                    events = listOf(
                        event(label = "=HYPERLINK(\"x\")", tag = "@tag"),
                        event(label = "相机, \"Pro\"\n2", tag = null, time = 2_000L),
                    ),
                    coverage = emptyList(),
                ),
            ),
            ZoneId.of("UTC"),
        )
        val lines = csv.removePrefix("\uFEFF").split("\r\n")

        assertEquals("time,package,app,operation,count,duration_ms,uid,uid_state,attribution_tag", lines[0])
        assertEquals(
            "1970-01-01T00:00:01Z,com.example,\"'=HYPERLINK(\"\"x\"\")\",CAMERA,1,,10123,top,'@tag",
            lines[1],
        )
        assertTrue(csv.contains("1970-01-01T00:00:02Z,com.example,\"相机, \"\"Pro\"\"\n2\",CAMERA,1,,10123,top,"))
    }

    private fun event(label: String, tag: String?, time: Long = 1_000L): ResolvedHistoryEvent {
        val app = InstalledApp(label = label, packageName = "com.example", uid = 10_123, isSystemApp = false)
        return ResolvedHistoryEvent(
            event = AppOpHistoryEvent(
                uid = app.uid,
                packageName = app.packageName,
                operationName = "CAMERA",
                attributionTag = tag,
                accessTimeMillis = time,
                durationMillis = null,
                uidState = "top",
                flags = "s",
            ),
            app = app,
        )
    }
}
