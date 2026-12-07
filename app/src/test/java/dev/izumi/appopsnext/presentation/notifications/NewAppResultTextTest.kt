package dev.izumi.appopsnext.presentation.notifications

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.SpanStyle
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class NewAppResultTextTest {
    private val red = SpanStyle(color = Color.Red)

    private fun highlighted(template: String, success: Int, failure: Int): String? {
        val text = highlightFailureClause(template, success, failure, Locale.ROOT, red)
        return text.spanStyles.singleOrNull()?.let { text.text.substring(it.start, it.end) }
    }

    @Test
    fun `only the failure clause is colored in every language`() {
        assertEquals("1 条失败", highlighted("权限规则：%1\$d 条成功，%2\$d 条失败", 7, 1))
        assertEquals("12 failed", highlighted("Permission rules: %1\$d succeeded, %2\$d failed", 7, 12))
        assertEquals("1 с ошибкой", highlighted("Правила разрешений: %1\$d успешно, %2\$d с ошибкой", 7, 1))
    }

    @Test
    fun `a failure placed first stops at its comma`() {
        assertEquals("3 failed", highlighted("%2\$d failed, %1\$d succeeded", 10, 3))
    }

    @Test
    fun `nothing is colored without failures`() {
        val text = highlightFailureClause("权限规则：%1\$d 条成功，%2\$d 条失败", 2, 0, Locale.ROOT, red)
        assertEquals("权限规则：2 条成功，0 条失败", text.text)
        assertTrue(text.spanStyles.isEmpty())
    }
}
