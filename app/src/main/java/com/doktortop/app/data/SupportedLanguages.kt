package com.doktortop.app.data

data class SupportedLanguage(
    val tag: String,
    val nativeName: String,
    val isRtl: Boolean = false
)

/**
 * Authoritative registry of the six supported languages in DoctorTop 5.1.2.
 * English ("en") is always the default language on a fresh installation.
 */
object SupportedLanguages {
    const val DEFAULT_TAG = "en"

    val all: List<SupportedLanguage> = listOf(
        SupportedLanguage(tag = "en", nativeName = "English", isRtl = false),
        SupportedLanguage(tag = "uz", nativeName = "O\u2018zbekcha", isRtl = false),
        SupportedLanguage(tag = "ru", nativeName = "\u0420\u0443\u0441\u0441\u043a\u0438\u0439", isRtl = false),
        SupportedLanguage(tag = "es", nativeName = "Espa\u00f1ol", isRtl = false),
        SupportedLanguage(tag = "ar", nativeName = "\u0627\u0644\u0639\u0631\u0628\u064a\u0629", isRtl = true),
        SupportedLanguage(tag = "zh-CN", nativeName = "\u7b80\u4f53\u4e2d\u6587", isRtl = false)
    )

    fun normalize(rawTag: String?): String {
        val cleaned = rawTag?.trim()?.replace('_', '-') ?: return DEFAULT_TAG
        if (cleaned.isEmpty()) return DEFAULT_TAG
        all.firstOrNull { it.tag.equals(cleaned, ignoreCase = true) }?.let { return it.tag }
        val lower = cleaned.lowercase()
        return when {
            lower.startsWith("zh") -> "zh-CN"
            lower.startsWith("ar") -> "ar"
            lower.startsWith("es") -> "es"
            lower.startsWith("ru") -> "ru"
            lower.startsWith("uz") -> "uz"
            lower.startsWith("en") -> "en"
            else -> DEFAULT_TAG
        }
    }

    fun find(tag: String?): SupportedLanguage {
        val norm = normalize(tag)
        return all.firstOrNull { it.tag == norm } ?: all.first()
    }

    fun isRtl(tag: String?): Boolean = find(tag).isRtl
}
