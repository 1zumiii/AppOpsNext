package dev.izumi.appopsnext.update

import org.junit.Assert.assertEquals
import org.junit.Test

class ReleaseNotesTest {
    private val notes = """
        ## 简体中文

        AppOpsNext 1.7.3 修复问题。

        ### 修复

        - 修复 **全部权限** 筛选。

        ---

        ## English

        AppOpsNext 1.7.3 fixes an issue.

        ### Fixes

        - Fixed the [All permissions](https://example.com) filter in `AppDetail`.

        ---
    """.trimIndent()

    @Test fun `the section matching the language is shown as plain text`() {
        assertEquals(
            "AppOpsNext 1.7.3 修复问题。\n\n修复\n\n• 修复 全部权限 筛选。",
            ReleaseNotes.forLanguage(notes, chinese = true),
        )
        assertEquals(
            "AppOpsNext 1.7.3 fixes an issue.\n\nFixes\n\n• Fixed the All permissions filter in AppDetail.",
            ReleaseNotes.forLanguage(notes, chinese = false),
        )
    }

    @Test fun `notes without sections are shown whole`() {
        assertEquals("• One\n• Two", ReleaseNotes.forLanguage("- One\n- Two", chinese = false))
    }
}
