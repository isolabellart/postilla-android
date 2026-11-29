package com.darkwisp.app.repo

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class StoryMediaDeletionSafetyTest {
    @Test
    fun mediaDeletionRequiresEveryTargetRelayToAnswer() {
        assertTrue(StoryRepository.mayDeleteStoryMedia(3, 3, 3, 299))
        assertFalse(StoryRepository.mayDeleteStoryMedia(3, 3, 2, 1))
        assertFalse(StoryRepository.mayDeleteStoryMedia(3, 2, 2, 1))
        assertFalse(StoryRepository.mayDeleteStoryMedia(0, 0, 0, 0))
    }

    @Test
    fun saturatedScanNeverAuthorizesMediaDeletion() {
        assertFalse(StoryRepository.mayDeleteStoryMedia(1, 1, 1, 300))
    }
}
