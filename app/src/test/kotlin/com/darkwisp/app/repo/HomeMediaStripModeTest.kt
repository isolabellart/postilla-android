package com.darkwisp.app.repo

import org.junit.Assert.assertEquals
import org.junit.Test

class HomeMediaStripModeTest {
    @Test
    fun missingOrUnknownPreferenceDefaultsToStories() {
        assertEquals(InterfacePreferences.HomeMediaStripMode.STORIES, InterfacePreferences.HomeMediaStripMode.fromKey(null))
        assertEquals(InterfacePreferences.HomeMediaStripMode.STORIES, InterfacePreferences.HomeMediaStripMode.fromKey("unknown"))
    }

    @Test
    fun allThreeModesHaveDistinctStoredKeys() {
        val modes = InterfacePreferences.HomeMediaStripMode.values().toList()
        assertEquals(3, modes.size)
        assertEquals(listOf("stories", "live_streams", "none"), modes.map { it.key })
    }
}
