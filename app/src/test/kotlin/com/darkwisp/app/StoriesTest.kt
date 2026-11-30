package com.darkwisp.app

import com.darkwisp.app.nostr.Blossom
import com.darkwisp.app.nostr.Filter
import com.darkwisp.app.nostr.NostrClientTag
import com.darkwisp.app.nostr.NostrEvent
import com.darkwisp.app.nostr.Stories
import com.darkwisp.app.nostr.StoryArea
import com.darkwisp.app.nostr.StoryMedia
import com.darkwisp.app.nostr.StoryPostLink
import com.darkwisp.app.nostr.StoryTextBackground
import com.darkwisp.app.nostr.StoryTextFont
import com.darkwisp.app.nostr.StoryTextOverlay
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class StoriesTest {

    private val authorHex = "11".repeat(32)
    private val noteIdHex = "ab".repeat(32)
    private val blobHash = "cd".repeat(32)

    private fun makeEvent(
        kind: Int = Stories.KIND_STORY,
        createdAt: Long = 1_800_000_000L,
        tags: List<List<String>> = emptyList(),
        content: String = "Ciao da Postilla #nostr #Mialuna",
        pubkey: String = authorHex
    ): NostrEvent {
        val id = NostrEvent.computeId(pubkey, createdAt, kind, tags, content)
        return NostrEvent(
            id = id,
            pubkey = pubkey,
            created_at = createdAt,
            kind = kind,
            tags = tags,
            content = content,
            sig = "aa".repeat(64)
        )
    }

    @Test
    fun isStoryEventDistinguishesKind1418AndLabeledLegacyKinds() {
        assertTrue(Stories.isStoryEvent(makeEvent(kind = 1418)))
        assertTrue(
            Stories.isStoryEvent(
                makeEvent(
                    kind = 20,
                    tags = listOf(listOf("L", Stories.LABEL_NAMESPACE), listOf("l", Stories.LABEL_VALUE, Stories.LABEL_NAMESPACE))
                )
            )
        )
        assertTrue(
            Stories.isStoryEvent(
                makeEvent(
                    kind = 22,
                    tags = listOf(listOf("l", Stories.LEGACY_LABEL_VALUE))
                )
            )
        )
        // Regular NIP-68 picture / NIP-71 video without MiaLuna story label stay in normal feed
        assertFalse(Stories.isStoryEvent(makeEvent(kind = 20, tags = listOf(listOf("imeta", "url https://cdn.example.com/a.jpg")))))
        assertFalse(Stories.isStoryEvent(makeEvent(kind = 22, tags = listOf(listOf("imeta", "url https://cdn.example.com/v.mp4")))))
        assertFalse(Stories.isStoryEvent(makeEvent(kind = 1)))
    }

    @Test
    fun tryParseParsesFullKind1418PayloadWithOverlayAndQuoteCard() {
        val now = 1_800_000_000L
        val media = StoryMedia(
            url = "https://blossom.azzamo.media/$blobHash.jpg",
            mimeType = "image/jpeg",
            sha256 = blobHash,
            dim = "1080x1920",
            alt = "Tramonto",
            previewUrl = "https://blossom.azzamo.media/$blobHash-thumb.jpg",
            fallbacks = listOf("https://blossom.band/$blobHash.jpg")
        )
        val overlay = StoryTextOverlay(
            text = "Buonasera Nostr #cinema",
            x = 0.25,
            y = 0.72,
            scale = 1.4,
            rotation = 0.15,
            colorRgb = 0xFF9800,
            font = StoryTextFont.SERIF,
            background = StoryTextBackground.SOLID
        )
        val link = StoryPostLink(
            eventId = noteIdHex,
            relay = "wss://relay.damus.io",
            author = authorHex,
            area = StoryArea(0.1, 0.2, 0.8, 0.35)
        )
        val tags = Stories.buildStoryTags(
            media = media,
            caption = "Stasera proiezione #Indie",
            createdAtSeconds = now,
            title = "Anteprima",
            contentWarning = "spoiler",
            overlays = listOf(overlay),
            link = link,
            keepStory = true,
            includeClientTag = true
        )

        val event = makeEvent(kind = 1418, createdAt = now, tags = tags, content = "Stasera proiezione #Indie")
        val item = Stories.tryParse(event)
        assertNotNull(item)
        item!!

        assertEquals("https://blossom.azzamo.media/$blobHash.jpg", item.media.url)
        assertEquals("image/jpeg", item.media.mimeType)
        assertEquals(blobHash, item.media.sha256)
        assertEquals("1080x1920", item.media.dim)
        assertEquals(listOf("https://blossom.band/$blobHash.jpg"), item.media.fallbacks)
        assertEquals(setOf(blobHash), item.media.allSha256Hashes())
        assertFalse(item.media.isVideo)

        assertEquals("Anteprima", item.title)
        assertEquals("spoiler", item.contentWarning)
        assertEquals(now + 86_400L, item.expiresAt)
        assertTrue(item.asksToBeKept)
        assertEquals(listOf("indie", "cinema"), item.hashtags)
        assertTrue(tags.any { it == NostrClientTag.tag })
        assertTrue(tags.any { it == listOf("L", "mialuna.story") })
        assertTrue(tags.any { it == listOf("l", "story", "mialuna.story") })

        assertEquals(1, item.overlays.size)
        val parsedOverlay = item.overlays.first()
        assertEquals("Buonasera Nostr #cinema", parsedOverlay.text)
        assertEquals(0xFF9800, parsedOverlay.colorRgb)
        assertEquals(StoryTextFont.SERIF, parsedOverlay.font)
        assertEquals(StoryTextBackground.SOLID, parsedOverlay.background)
        assertEquals(0.25, parsedOverlay.x, 0.001)

        assertNotNull(item.link)
        assertEquals(noteIdHex, item.link!!.eventId)
        assertEquals("wss://relay.damus.io", item.link!!.relay)
        assertEquals(authorHex, item.link!!.author)
        assertNotNull(item.link!!.area)
        assertEquals(0.8, item.link!!.area!!.width, 0.001)
    }

    @Test
    fun tryParseRejectsCloseFriendsSpoofAndUnsafeUrlsAndWrongLegacyKinds() {
        val now = 1_800_000_000L

        val spoofedCloseFriends = makeEvent(
            kind = 1418,
            createdAt = now,
            tags = listOf(
                listOf("imeta", "url https://blossom.band/$blobHash.jpg", "m image/jpeg"),
                listOf("audience", "close-friends")
            )
        )
        assertNull(Stories.tryParse(spoofedCloseFriends))

        val webpageUrl = makeEvent(
            kind = 1418,
            createdAt = now,
            tags = listOf(listOf("imeta", "url https://youtu.be/dQw4w9WgXcQ"))
        )
        assertNull(Stories.tryParse(webpageUrl))

        val localhostUrl = makeEvent(
            kind = 1418,
            createdAt = now,
            tags = listOf(listOf("imeta", "url https://127.0.0.1/media.jpg"))
        )
        assertNull(Stories.tryParse(localhostUrl))

        val cleartextHttp = makeEvent(
            kind = 1418,
            createdAt = now,
            tags = listOf(listOf("imeta", "url http://cdn.example.com/$blobHash.jpg"))
        )
        assertNull(Stories.tryParse(cleartextHttp))

        // Onion over HTTP is valid under Tor policy
        val onionMedia = makeEvent(
            kind = 1418,
            createdAt = now,
            tags = listOf(listOf("imeta", "url http://exampleonionaddressv3.onion/$blobHash.jpg", "m image/jpeg"))
        )
        assertNotNull(Stories.tryParse(onionMedia))

        // Legacy kind 20 (photo) must not contain video
        val legacyPhotoWithVideo = makeEvent(
            kind = 20,
            createdAt = now,
            tags = listOf(
                listOf("L", Stories.LABEL_NAMESPACE),
                listOf("imeta", "url https://blossom.band/$blobHash.mp4", "m video/mp4")
            )
        )
        assertNull(Stories.tryParse(legacyPhotoWithVideo))
    }

    @Test
    fun expirationEnforces24HoursEarlierExpirationTagAndClockSkew() {
        val createdAt = 1_800_000_000L
        val event = makeEvent(
            kind = 1418,
            createdAt = createdAt,
            tags = listOf(
                listOf("imeta", "url https://blossom.band/$blobHash.jpg", "m image/jpeg"),
                listOf("expiration", (createdAt + 86_400L).toString())
            )
        )
        val item = Stories.tryParse(event)!!

        assertFalse(item.isExpired(createdAt + 86_399L))
        assertTrue(item.isExpired(createdAt + 86_400L))
        // Future clock skew > 10m treated as invalid/expired
        assertTrue(item.isExpired(createdAt - 601L))
        assertFalse(item.isExpired(createdAt - 500L))

        val earlierExpire = makeEvent(
            kind = 1418,
            createdAt = createdAt,
            tags = listOf(
                listOf("imeta", "url https://blossom.band/$blobHash.jpg", "m image/jpeg"),
                listOf("expiration", (createdAt + 3_600L).toString())
            )
        )
        val earlyItem = Stories.tryParse(earlierExpire)!!
        assertTrue(earlyItem.isExpired(createdAt + 3_600L))
        assertEquals(600L, earlyItem.remainingSeconds(createdAt + 3_000L))
    }

    @Test
    fun overlayClampsAndSanitizesAndAreaRejectsOutOfBounds() {
        val dirty = StoryTextOverlay(
            text = "  ciao\u0000\u0007 mondo  ",
            x = -5.0,
            y = 3.0,
            scale = 99.0,
            rotation = 50.0,
            colorRgb = 0x123456
        )
        val roundtrip = StoryTextOverlay.fromTag(dirty.toTag())!!
        assertEquals("ciao mondo", roundtrip.text)
        assertEquals(0.0, roundtrip.x, 0.0001)
        assertEquals(1.0, roundtrip.y, 0.0001)
        assertEquals(StoryTextOverlay.MAX_SCALE, roundtrip.scale, 0.0001)

        // Malicious non-string / NaN fields are safely handled
        assertNull(StoryTextOverlay.fromTag(listOf(Stories.TAG_TEXT, """{"t":123,"x":0.5,"y":0.5}""")))
        val withBadCoords = StoryTextOverlay.fromTag(
            listOf(Stories.TAG_TEXT, """{"t":"ok","x":"not-a-num","y":0.25}""")
        )!!
        assertEquals(0.5, withBadCoords.x, 0.0001)
        assertEquals(0.25, withBadCoords.y, 0.0001)

        assertNull(StoryArea.decode("0.8,0.8,0.5,0.5"))
        assertNull(StoryArea.decode("-0.1,0.1,0.2,0.2"))
        assertNotNull(StoryArea.decode("0.1000,0.2000,0.8000,0.7000"))
    }

    @Test
    fun privateAndAlternateIpHostsAreRefusedForStoryMedia() {
        listOf(
            "localhost", "media.localhost", "nas.local", "printer.lan", "box.home.arpa",
            "127.0.0.1", "10.1.2.3", "172.16.0.1", "172.31.255.255", "192.168.1.10",
            "169.254.169.254", "100.64.0.1", "0.0.0.0", "224.0.0.1",
            "::1", "::", "fe80::1", "fd12:3456::1", "::ffff:127.0.0.1",
            "2130706433", "0x7f.1"
        ).forEach { host ->
            assertTrue("$host must be refused", Stories.isLocalOrPrivateHost(host))
        }
        listOf(
            "blossom.band", "blossom.azzamo.media", "8.8.8.8", "172.32.0.1",
            "100.128.0.1", "2001:4860:4860::8888", "fcbarcelona.example"
        ).forEach { host ->
            assertFalse("$host must be allowed", Stories.isLocalOrPrivateHost(host))
        }
        assertFalse(Stories.isUsableStoryMediaUrl("https://172.20.0.5/$blobHash.jpg"))
        assertFalse(Stories.isUsableStoryMediaUrl("https://[::1]/$blobHash.jpg"))
        assertTrue(Stories.isUsableStoryMediaUrl("https://blossom.band/$blobHash.jpg"))
    }

    @Test
    fun hashtagsFollowMialunaUnicodeRule() {
        assertEquals(
            listOf("città", "東京", "perché_sì", "nostr"),
            Stories.extractHashtags("#città e #東京 #Perché_sì, #nostr a#glued")
        )
    }

    @Test
    fun blobHashesReferencedByScansContentAndTags() {
        val other = "ef".repeat(32)
        val event = makeEvent(
            kind = 1,
            content = "guarda https://blossom.band/$blobHash.jpg",
            tags = listOf(
                listOf("imeta", "url https://cdn.example.com/${other.uppercase()}.png", "x $other"),
                listOf("t", "foto")
            )
        )
        assertEquals(setOf(blobHash, other), Stories.blobHashesReferencedBy(event))
        // A 65-hex run is not a hash.
        assertTrue(Stories.blobHashesReferencedBy(makeEvent(kind = 1, content = "a" + blobHash + "f")).isEmpty())
    }

    @Test
    fun buildBatchDeletionTagsAndBlossomDeleteAndFilterBigLWorkCorrectly() {
        val now = 1_800_000_000L
        val s1 = Stories.tryParse(
            makeEvent(
                kind = 1418,
                createdAt = now,
                tags = listOf(listOf("imeta", "url https://blossom.band/$blobHash.jpg", "m image/jpeg"))
            )
        )!!
        val s2 = Stories.tryParse(
            makeEvent(
                kind = 20,
                createdAt = now + 1,
                tags = listOf(
                    listOf("L", Stories.LABEL_NAMESPACE),
                    listOf("imeta", "url https://blossom.azzamo.media/$blobHash.jpg", "m image/jpeg")
                )
            )
        )!!

        val delTags = Stories.buildBatchDeletionTags(listOf(s1, s2, s1))
        assertEquals(listOf("e", s1.id), delTags[0])
        assertEquals(listOf("e", s2.id), delTags[1])
        assertTrue(delTags.contains(listOf("k", "1418")))
        assertTrue(delTags.contains(listOf("k", "20")))

        assertEquals(blobHash, Blossom.extractSha256FromUrl("https://blossom.band/${blobHash.uppercase()}.mp4?w=1080"))
        assertNull(Blossom.extractSha256FromUrl("https://blossom.band/avatar.png"))

        val filterJson = Filter(
            kinds = Stories.READ_KINDS,
            bigLTags = listOf(Stories.LABEL_NAMESPACE),
            since = now - 86_400L
        ).toJsonObject()
        assertEquals(Stories.LABEL_NAMESPACE, filterJson["#L"]?.toString()?.let { it.trim('[', ']', '"') })
    }

    @Test
    fun storiesCanReferenceOtherStoriesByTheirOriginalEventId() {
        val originalStory = makeEvent(kind = Stories.KIND_STORY, content = "Original story")
        val media = StoryMedia(
            url = "https://blossom.azzamo.media/$blobHash.jpg",
            mimeType = "image/jpeg",
            sha256 = blobHash,
            dim = "1080x1920"
        )
        val sharedTags = Stories.buildStoryTags(
            media = media,
            caption = "Condivido questa storia",
            createdAtSeconds = 1_800_000_001L,
            link = StoryPostLink(
                eventId = originalStory.id,
                relay = "wss://relay.damus.io",
                author = originalStory.pubkey
            )
        )
        val sharedStory = makeEvent(
            kind = Stories.KIND_STORY,
            createdAt = 1_800_000_001L,
            tags = sharedTags,
            content = "Condivido questa storia"
        )

        val parsed = Stories.tryParse(sharedStory)
        assertTrue(Stories.isStoryEvent(originalStory))
        assertNotNull(parsed)
        assertEquals(originalStory.id, parsed!!.link!!.eventId)
    }

}