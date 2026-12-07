package dev.izumi.appopsnext.presentation.components

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LeadBoldTextTest {
    @Test
    fun `detects short ASCII and Chinese topic leads`() {
        assertEquals(6, findLeadColonEnd("Range: an interval belongs to..."))
        assertEquals(9, findLeadColonEnd("Диапазон: интервал относится..."))
        assertEquals(3, findLeadColonEnd("范围：按区间结束时间筛选"))
    }

    @Test
    fun `ignores system operation names URLs and late sentence colons`() {
        assertNull(findLeadColonEnd("android:camera"))
        assertNull(findLeadColonEnd("https://example.com"))
        assertNull(
            findLeadColonEnd(
                "Refreshes every 5 minutes while this screen is visible. Last updated: today",
            ),
        )
    }

    @Test
    fun `formats multi-paragraph warnings with bold lead spans`() {
        val formatted = formatColonLeadParagraphs(
            text = "Noise: frequent.\n\nCompatibility: varies.",
            leadColor = Color.Black,
            bodyColor = Color.Gray,
        )
        val semiBoldSpans = formatted.spanStyles.filter { it.item.fontWeight == FontWeight.SemiBold }
        assertEquals(2, semiBoldSpans.size)
        assertEquals("Noise:", formatted.text.substring(semiBoldSpans[0].start, semiBoldSpans[0].end))
        assertEquals("Compatibility:", formatted.text.substring(semiBoldSpans[1].start, semiBoldSpans[1].end))
    }
}
