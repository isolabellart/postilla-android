package com.darkwisp.app.nostr

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class Nip29GroupMetadataFlagsTest {
    @Test
    fun editMetadataUsesPositiveTagsAndOmitsDisabledFlags() {
        val tags = Nip29.buildEditMetadataTags(
            groupId = "group-1",
            isPrivate = true,
            isClosed = false,
            isRestricted = true,
            isHidden = false
        )
        assertTrue(tags.contains(listOf("private")))
        assertTrue(tags.contains(listOf("restricted")))
        assertFalse(tags.contains(listOf("public")))
        assertFalse(tags.contains(listOf("open")))
        assertFalse(tags.contains(listOf("unrestricted")))
        assertFalse(tags.contains(listOf("visible")))
    }
}
