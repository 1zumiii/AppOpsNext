package dev.izumi.appopsnext.update

/**
 * Turns the published release notes into plain text for the update sheet.
 *
 * Releases carry a Simplified Chinese section and an English section, each
 * under a level-two heading. The sheet shows the one that matches the app
 * language, and the whole text when the notes have no such sections.
 */
object ReleaseNotes {
    fun forLanguage(markdown: String, chinese: Boolean): String =
        plain(section(markdown, chinese))

    internal fun section(markdown: String, chinese: Boolean): String {
        val sections = mutableListOf<Pair<String, StringBuilder>>()
        markdown.lines().forEach { line ->
            if (line.startsWith("## ")) {
                sections += line.removePrefix("## ").trim() to StringBuilder()
            } else {
                sections.lastOrNull()?.second?.appendLine(line)
            }
        }
        if (sections.isEmpty()) return markdown
        val wanted = sections.firstOrNull { (heading, _) ->
            if (chinese) "中文" in heading else heading.equals("English", ignoreCase = true)
        } ?: sections.first()
        return wanted.second.toString()
    }

    /** Drops headings marks, rules, emphasis and link targets, and turns list marks into bullets. */
    internal fun plain(markdown: String): String =
        markdown.lines()
            .filterNot { it.trim().matches(RULE) }
            .joinToString("\n") { line ->
                line.trimEnd()
                    .replace(HEADING, "")
                    .replace(LIST_ITEM, "$1• ")
                    .replace(LINK, "$1")
                    .replace(BOLD, "$1")
                    .replace(CODE, "$1")
            }
            .replace(BLANK_RUNS, "\n\n")
            .trim()

    private val RULE = Regex("^(-{3,}|\\*{3,}|_{3,})$")
    private val HEADING = Regex("^#{1,6}\\s+")
    private val LIST_ITEM = Regex("^(\\s*)[-*+]\\s+")
    private val LINK = Regex("\\[([^\\]]*)]\\([^)]*\\)")
    private val BOLD = Regex("\\*\\*([^*]+)\\*\\*")
    private val CODE = Regex("`([^`]+)`")
    private val BLANK_RUNS = Regex("\n{3,}")
}
