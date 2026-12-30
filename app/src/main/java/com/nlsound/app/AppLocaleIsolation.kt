package com.nlsound.app

import android.app.LocaleManager
import android.content.Context
import android.content.res.Configuration
import android.content.res.Resources
import android.os.Build
import android.os.LocaleList
import com.nlsound.app.ui.resolveAppLanguageTag
import java.util.Locale

/**
 * Builds a strictly isolated BCP-47 locale list whose fallback is ALWAYS English (`en`),
 * never the OS system locale (preventing Russian OS strings from leaking into EN or ZH-CN
 * UI when Android resolves `<default>` resources or AndroidX library strings).
 */
internal fun isolatedLocaleTagsFor(resolvedTag: String): String = when {
    resolvedTag.equals("zh-CN", ignoreCase = true) -> "zh-CN,en"
    resolvedTag.equals("ru", ignoreCase = true) -> "ru,en"
    else -> "en"
}

internal fun primaryLocaleForTag(resolvedTag: String): Locale = when {
    resolvedTag.equals("zh-CN", ignoreCase = true) -> Locale.SIMPLIFIED_CHINESE
    resolvedTag.equals("ru", ignoreCase = true) -> Locale.forLanguageTag("ru")
    else -> Locale.ENGLISH
}

/**
 * Resolves the effective app language tag without breaking system-locale tracking:
 * - On Android 13+ (API 33+), [perAppLocaleTag] from [LocaleManager.getApplicationLocales] is
 *   the single source of truth (`null`/blank = follow live system locale).
 * - On Android 12 (API 31–32), [savedPrefTag] from SharedPreferences is used when explicitly set
 *   (`null`/blank = follow live system locale).
 */
internal fun selectEffectiveAppLanguageTag(
    isApi33Plus: Boolean,
    perAppLocaleTag: String?,
    savedPrefTag: String?,
    systemLocale: Locale,
): String {
    val explicitTag = if (isApi33Plus) perAppLocaleTag else savedPrefTag
    return resolveAppLanguageTag(explicitTag, systemLocale)
}

internal fun Context.resolveEffectiveAppLanguageTag(): String {
    val systemLocale = Resources.getSystem().configuration.locales[0]
        ?: resources.configuration.locales[0]
        ?: Locale.getDefault()
    val isApi33Plus = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
    val perAppTag = if (isApi33Plus) {
        runCatching {
            val locales = getSystemService(LocaleManager::class.java)?.applicationLocales
            if (locales != null && !locales.isEmpty) locales[0]?.toLanguageTag() else null
        }.getOrNull()
    } else {
        null
    }
    val savedPrefTag = if (!isApi33Plus) {
        runCatching {
            getSharedPreferences(AppPreferences.MAIN_PREFS, Context.MODE_PRIVATE)
                .getString("language_tag", null)
        }.getOrNull()
    } else {
        null
    }
    return selectEffectiveAppLanguageTag(
        isApi33Plus = isApi33Plus,
        perAppLocaleTag = perAppTag,
        savedPrefTag = savedPrefTag,
        systemLocale = systemLocale,
    )
}

/**
 * Wraps [this] in a configuration context with an isolated [LocaleList] so resource lookup
 * strictly uses the effective app language with English as the sole fallback across API 31–36.
 */
internal fun Context.withIsolatedAppLocale(): Context {
    val resolvedTag = resolveEffectiveAppLanguageTag()
    val localeList = LocaleList.forLanguageTags(isolatedLocaleTagsFor(resolvedTag))
    Locale.setDefault(primaryLocaleForTag(resolvedTag))
    val cfg = Configuration(resources.configuration)
    cfg.setLocales(localeList)
    return createConfigurationContext(cfg)
}
