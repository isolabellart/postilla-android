package com.darkwisp.app.repo

import org.junit.Assert.assertEquals
import org.junit.Test

class TranslationServiceSettingsTest {
    @Test
    fun legacyOnDevicePreferenceMigratesToMozilla() {
        assertEquals(
            InterfacePreferences.TranslationEngine.MOZILLA,
            InterfacePreferences.TranslationEngine.fromKey("on_device")
        )
    }

    @Test
    fun missingTranslationPreferenceDefaultsToMozilla() {
        assertEquals(
            InterfacePreferences.TranslationEngine.MOZILLA,
            InterfacePreferences.TranslationEngine.fromKey(null)
        )
    }

    @Test
    fun oldLibreTranslatePreferenceMigratesToMozilla() {
        assertEquals(
            InterfacePreferences.TranslationEngine.MOZILLA,
            InterfacePreferences.TranslationEngine.fromKey("libretranslate")
        )
    }

    @Test
    fun deeplPreferenceIsPreserved() {
        assertEquals(
            InterfacePreferences.TranslationEngine.DEEPL,
            InterfacePreferences.TranslationEngine.fromKey("deepl")
        )
    }
}
