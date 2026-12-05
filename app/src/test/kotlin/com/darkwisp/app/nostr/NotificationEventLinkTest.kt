package com.darkwisp.app.nostr

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class NotificationEventLinkTest {
    private val relay = "wss://relay.example"

    @Test
    fun replyOpensRootThreadAndKeepsReplyAsFocus() {
        val rootId = "a".repeat(64)
        val replyId = "b".repeat(64)
        val event = NostrEvent.createUnsigned(
            pubkeyHex = "c".repeat(64),
            kind = 1,
            content = "A reply",
            tags = listOf(
                listOf("e", rootId, relay, "root"),
                listOf("e", "d".repeat(64), relay, "reply")
            )
        ).copy(id = replyId)
        val target = NotificationEventLink.resolve(event, relay)

        assertNotNull(target)
        val decoded = Nip19.decodeNostrUri(target!!.nostrUri) as NostrUriData.NoteRef
        assertEquals(rootId, decoded.eventId)
        assertEquals(listOf(relay), decoded.relays)
        assertEquals(replyId, target.focusEventId)
    }

    @Test
    fun nip22CommentOpensRootEventAndFocusesComment() {
        val rootId = "a".repeat(64)
        val commentId = "b".repeat(64)
        val event = NostrEvent.createUnsigned(
            pubkeyHex = "c".repeat(64),
            kind = Nip22.KIND_COMMENT,
            content = "A comment",
            tags = listOf(
                listOf("E", rootId),
                listOf("K", "1"),
                listOf("P", "d".repeat(64)),
                listOf("e", rootId),
                listOf("k", "1")
            )
        ).copy(id = commentId)
        val target = NotificationEventLink.resolve(event, relay)

        assertNotNull(target)
        val decoded = Nip19.decodeNostrUri(target!!.nostrUri) as NostrUriData.NoteRef
        assertEquals(rootId, decoded.eventId)
        assertEquals(commentId, target.focusEventId)
    }

    @Test
    fun addressableNip22CommentOpensItsNaddrRoot() {
        val author = "a".repeat(64)
        val event = NostrEvent.createUnsigned(
            pubkeyHex = "b".repeat(64),
            kind = Nip22.KIND_COMMENT,
            content = "Article comment",
            tags = listOf(
                listOf("A", "30023:$author:my-article"),
                listOf("K", "30023"),
                listOf("P", author)
            )
        )
        val target = NotificationEventLink.resolve(event, relay)

        assertNotNull(target)
        val decoded = Nip19.decodeNostrUri(target!!.nostrUri) as NostrUriData.AddressRef
        assertEquals(30023, decoded.kind)
        assertEquals(author, decoded.author)
        assertEquals("my-article", decoded.dTag)
    }

    @Test
    fun reactionRepostAndZapOpenTheirReferencedEvent() {
        val referencedId = "f".repeat(64)
        val user = "e".repeat(64)
        for (kind in listOf(6, 7, 16, 9735)) {
            val reference = if (kind == 9735) {
                NostrEvent.createUnsigned(
                    pubkeyHex = user,
                    kind = 9734,
                    content = "Zap note",
                    tags = listOf(
                        listOf("p", user),
                        listOf("e", referencedId, relay)
                    )
                )
            } else null
            val event = NostrEvent.createUnsigned(
                pubkeyHex = user,
                kind = kind,
                content = if (kind == 9735) "" else "+",
                tags = if (kind == 9735) {
                    listOf(listOf("p", "1".repeat(64)))
                } else {
                    listOf(listOf("e", referencedId, relay))
                }
            )
            val target = NotificationEventLink.resolve(event, relay, reference)
            assertNotNull("kind=$kind", target)
            val decoded = Nip19.decodeNostrUri(target!!.nostrUri) as NostrUriData.NoteRef
            assertEquals("kind=$kind", referencedId, decoded.eventId)
            assertEquals("kind=$kind", referencedId, target.referencedEventId)
        }
    }

    @Test
    fun addressableReactionOpensNaddr() {
        val author = "a".repeat(64)
        val event = NostrEvent.createUnsigned(
            pubkeyHex = "b".repeat(64),
            kind = 7,
            content = "+",
            tags = listOf(listOf("a", "30402:$author:painting"))
        )
        val target = NotificationEventLink.resolve(event, relay)
        assertNotNull(target)
        val decoded = Nip19.decodeNostrUri(target!!.nostrUri) as NostrUriData.AddressRef
        assertEquals(30402, decoded.kind)
        assertEquals(author, decoded.author)
        assertEquals("painting", decoded.dTag)
        assertNull(target.referencedEventId)
    }

    @Test
    fun invalidEventIdDoesNotProduceNotificationTarget() {
        val event = NostrEvent.createUnsigned(
            pubkeyHex = "a".repeat(64),
            kind = 7,
            content = "+",
            tags = emptyList()
        ).copy(id = "not-valid")
        assertNull(NotificationEventLink.resolve(event, relay))
    }
}
