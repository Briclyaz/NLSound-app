package com.nlsound.app

import com.nlsound.app.ui.resolveAppLanguageTag
import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.Locale

class AppLocaleIsolationTest {

    @Test
    fun `isolatedLocaleTagsFor strips OS locale and keeps English as sole fallback`() {
        assertEquals("en", isolatedLocaleTagsFor("en"))
        assertEquals("en", isolatedLocaleTagsFor("EN"))
        assertEquals("en", isolatedLocaleTagsFor("de"))
        assertEquals("zh-CN,en", isolatedLocaleTagsFor("zh-CN"))
        assertEquals("zh-CN,en", isolatedLocaleTagsFor("zh-cn"))
        assertEquals("ru,en", isolatedLocaleTagsFor("ru"))
        assertEquals("ru,en", isolatedLocaleTagsFor("RU"))
    }

    @Test
    fun `primaryLocaleForTag maps supported tags to expected Locale`() {
        assertEquals(Locale.ENGLISH, primaryLocaleForTag("en"))
        assertEquals(Locale.SIMPLIFIED_CHINESE, primaryLocaleForTag("zh-CN"))
        assertEquals("ru", primaryLocaleForTag("ru").language)
    }

    @Test
    fun `resolveAppLanguageTag honors explicit preference over Russian system locale`() {
        val ruLocale = Locale.forLanguageTag("ru-RU")
        assertEquals("en", resolveAppLanguageTag("en", ruLocale))
        assertEquals("zh-CN", resolveAppLanguageTag("zh-CN", ruLocale))
        assertEquals("ru", resolveAppLanguageTag("ru", Locale.US))
        assertEquals("ru", resolveAppLanguageTag(null, ruLocale))
        assertEquals("en", resolveAppLanguageTag(null, Locale.GERMAN))
    }

    @Test
    fun `selectEffectiveAppLanguageTag respects Android 13+ LocaleManager and live system locale`() {
        val ruOs = Locale.forLanguageTag("ru-RU")
        val enOs = Locale.US

        // API 33+: empty LocaleManager follows live OS locale even if stale pref exists
        assertEquals("ru", selectEffectiveAppLanguageTag(isApi33Plus = true, perAppLocaleTag = null, savedPrefTag = "en", systemLocale = ruOs))
        assertEquals("en", selectEffectiveAppLanguageTag(isApi33Plus = true, perAppLocaleTag = null, savedPrefTag = "ru", systemLocale = enOs))

        // API 33+: Android Settings per-app override wins over stale pref and OS locale
        assertEquals("en", selectEffectiveAppLanguageTag(isApi33Plus = true, perAppLocaleTag = "en", savedPrefTag = "ru", systemLocale = ruOs))
        assertEquals("zh-CN", selectEffectiveAppLanguageTag(isApi33Plus = true, perAppLocaleTag = "zh-CN", savedPrefTag = "ru", systemLocale = ruOs))

        // API 31-32: null pref follows live OS locale; explicit pref wins over OS locale
        assertEquals("ru", selectEffectiveAppLanguageTag(isApi33Plus = false, perAppLocaleTag = null, savedPrefTag = null, systemLocale = ruOs))
        assertEquals("en", selectEffectiveAppLanguageTag(isApi33Plus = false, perAppLocaleTag = null, savedPrefTag = "en", systemLocale = ruOs))
    }
}
