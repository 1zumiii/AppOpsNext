package dev.izumi.appopsnext.settings

enum class AppLanguage(
    val languageTags: String,
) {
    SYSTEM(""),
    SIMPLIFIED_CHINESE("zh-Hans"),
    TRADITIONAL_CHINESE("zh-Hant"),
    ENGLISH("en"),
    RUSSIAN("ru"),
    ;

    companion object {
        fun fromLanguageTags(languageTags: String): AppLanguage {
            if (languageTags.isBlank()) return SYSTEM
            val primaryTag = languageTags
                .substringBefore(',')
                .trim()
                .lowercase()
            return when {
                primaryTag.startsWith("zh") && isTraditionalChinese(primaryTag) -> TRADITIONAL_CHINESE
                primaryTag.startsWith("zh") -> SIMPLIFIED_CHINESE
                primaryTag.startsWith("en") -> ENGLISH
                primaryTag.startsWith("ru") -> RUSSIAN
                else -> SYSTEM
            }
        }

        /** zh-Hant, or a Traditional Chinese region (Taiwan, Hong Kong, Macau) without a script. */
        private fun isTraditionalChinese(tag: String): Boolean {
            val subtags = tag.split('-', '_')
            if ("hant" in subtags) return true
            if ("hans" in subtags) return false
            return subtags.any { it == "tw" || it == "hk" || it == "mo" }
        }
    }
}
