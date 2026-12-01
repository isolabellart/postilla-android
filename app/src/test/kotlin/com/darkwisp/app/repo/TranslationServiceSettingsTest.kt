package com.darkwisp.app.repo

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class TranslationServiceSettingsTest {
    @Test
    fun legacyOnDevicePreferenceMigratesToLibreTranslate() {
        assertEquals(
            InterfacePreferences.TranslationEngine.LIBRETRANSLATE,
            InterfacePreferences.TranslationEngine.fromKey("on_device")
        )
    }

    @Test
    fun missingTranslationPreferenceDefaultsToLibreTranslate() {
        assertEquals(
            InterfacePreferences.TranslationEngine.LIBRETRANSLATE,
            InterfacePreferences.TranslationEngine.fromKey(null)
        )
    }

    @Test
    fun deeplPreferenceIsPreserved() {
        assertEquals(
            InterfacePreferences.TranslationEngine.DEEPL,
            InterfacePreferences.TranslationEngine.fromKey("deepl")
        )
    }

    @Test
    fun libreTranslateEndpointTrimsTrailingSlash() {
        assertEquals(
            "https://translate.example.test",
            LibreTranslateSettingsStore.normalizeServerUrl("  https://translate.example.test///  ")
        )
    }

    @Test
    fun libreTranslateEndpointRejectsPlainHttp() {
        assertThrows(IllegalArgumentException::class.java) {
            LibreTranslateSettingsStore.normalizeServerUrl("http://translate.example.test")
        }
    }
}
