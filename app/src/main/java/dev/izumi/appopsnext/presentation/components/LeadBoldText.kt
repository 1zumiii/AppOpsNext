package dev.izumi.appopsnext.presentation.components

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle

/**
 * Renders informational text where topic-prefixed paragraphs (`Topic: body` or `主题：正文`)
 * emphasize the short introductory label so dense explanations scan easily.
 */
@Composable
fun LeadBoldText(
    text: String,
    modifier: Modifier = Modifier,
) {
    val leadColor = MaterialTheme.colorScheme.onSurface
    val bodyColor = MaterialTheme.colorScheme.onSurfaceVariant
    Text(
        text = formatColonLeadParagraphs(
            text = text,
            leadColor = leadColor,
            bodyColor = bodyColor,
        ),
        modifier = modifier,
    )
}

internal fun formatColonLeadParagraphs(
    text: String,
    leadColor: Color,
    bodyColor: Color,
): AnnotatedString = buildAnnotatedString {
    val paragraphs = text.split("\n\n")
    paragraphs.forEachIndexed { index, paragraph ->
        if (index > 0) append("\n\n")
        val splitAt = findLeadColonEnd(paragraph)
        if (splitAt != null) {
            withStyle(SpanStyle(fontWeight = FontWeight.SemiBold, color = leadColor)) {
                append(paragraph.substring(0, splitAt))
            }
            withStyle(SpanStyle(color = bodyColor)) {
                append(paragraph.substring(splitAt))
            }
        } else {
            append(paragraph)
        }
    }
}

/** Returns the end index (exclusive of the colon) when [paragraph] starts with a short `Label: body` prefix. */
internal fun findLeadColonEnd(paragraph: String): Int? {
    for (i in 1 until minOf(paragraph.length - 1, MAX_LEAD_CHARS)) {
        val ch = paragraph[i]
        val isTopicColon = ch == '\uFF1A' || (ch == ':' && paragraph[i + 1] == ' ')
        if (!isTopicColon) continue
        val prefix = paragraph.substring(0, i)
        if (prefix.contains('.') || prefix.contains('\n')) return null
        if (paragraph.substring(i + 1).isBlank()) return null
        return i + 1
    }
    return null
}

private const val MAX_LEAD_CHARS = 32
