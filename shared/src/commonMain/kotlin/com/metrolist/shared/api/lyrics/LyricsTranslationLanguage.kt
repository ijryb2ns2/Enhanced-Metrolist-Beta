package com.metrolist.shared.api.lyrics

import com.metrolist.shared.settings.Settings
import com.metrolist.shared.utils.getSystemLanguage

internal fun lyricsTranslationTargetLanguage(configuredLanguage: String = Settings.shared.lyricsAiTargetLanguage): String =
    if (configuredLanguage == "device" || configuredLanguage.isBlank()) {
        runCatching { getSystemLanguage() }.getOrNull().orEmpty()
    } else {
        configuredLanguage
    }

internal fun lyricsTranslationLanguageMatches(
    language: String,
    target: String,
): Boolean {
    if (language.isBlank() || target.isBlank()) return false
    return canonicalTranslationLanguageBucket(language)
        .equals(canonicalTranslationLanguageBucket(target), ignoreCase = true)
}

private fun canonicalTranslationLanguageBucket(code: String): String {
    val normalized = code.trim().replace('_', '-').lowercase()
    return when {
        normalized in setOf("zh-tw", "zh-hk", "zh-mo", "zh-hant") || normalized.startsWith("zh-hant-") -> "zh-hant"
        normalized in setOf("zh-cn", "zh-sg", "zh-hans") || normalized.startsWith("zh-hans-") -> "zh-hans"
        else -> normalized.substringBefore('-')
    }
}
