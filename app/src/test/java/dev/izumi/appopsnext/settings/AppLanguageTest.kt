package dev.izumi.appopsnext.settings

import org.junit.Assert.assertEquals
import org.junit.Test

class AppLanguageTest {
    @Test
    fun `blank language tags follow the system`() {
        assertEquals(
            AppLanguage.SYSTEM,
            AppLanguage.fromLanguageTags(""),
        )
    }

    @Test
    fun `supported language tags map by primary locale`() {
        assertEquals(
            AppLanguage.SIMPLIFIED_CHINESE,
            AppLanguage.fromLanguageTags("zh-CN,en-US"),
        )
        assertEquals(
            AppLanguage.ENGLISH,
            AppLanguage.fromLanguageTags("en-US"),
        )
        assertEquals(
            AppLanguage.RUSSIAN,
            AppLanguage.fromLanguageTags("ru-RU"),
        )
    }

    @Test
    fun `traditional chinese tags map by script or region`() {
        for (tag in listOf("zh-Hant", "zh-Hant-TW", "zh-TW", "zh-HK", "zh-MO,en-US")) {
            assertEquals(tag, AppLanguage.TRADITIONAL_CHINESE, AppLanguage.fromLanguageTags(tag))
        }
        for (tag in listOf("zh-Hans", "zh-CN", "zh-SG", "zh", "zh-Hans-HK")) {
            assertEquals(tag, AppLanguage.SIMPLIFIED_CHINESE, AppLanguage.fromLanguageTags(tag))
        }
    }

    @Test
    fun `unsupported explicit locale fails back to system selection`() {
        assertEquals(
            AppLanguage.SYSTEM,
            AppLanguage.fromLanguageTags("ja-JP"),
        )
    }
}
