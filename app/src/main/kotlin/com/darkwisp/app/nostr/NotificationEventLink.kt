package com.darkwisp.app.nostr

/**
 * Destination used by the native Android notification tap action.
 *
 * For ordinary replies, [focusEventId] identifies the reply while [nostrUri]
 * opens the root thread. Addressable roots open their owning article/listing.
 */
data class NotificationEventTarget(
    val nostrUri: String,
    val focusEventId: String? = null,
    val referencedEventId: String? = null
)

/** Resolve social notification events to a safe NIP-19 destination. */
object NotificationEventLink {
    private val eventIdPattern = Regex("^[0-9a-f]{64}$")
    private val coordinatePattern = Regex("^([0-9]+):([0-9a-f]{64}):(.+)$")

    fun resolve(
        event: NostrEvent,
        relayUrl: String,
        zapRequest: NostrEvent? = null
    ): NotificationEventTarget? {
        if (!eventIdPattern.matches(event.id)) return null

        return when (event.kind) {
            1 -> {
                val root = Nip10.getRootIdWithHint(event)
                if (root != null && root.first != event.id) {
                    noteTarget(root.first, root.second, relayUrl, event.id)
                } else {
                    val quote = event.tags.firstOrNull {
                        it.size >= 2 && it[0] == "q" && eventIdPattern.matches(it[1])
                    }
                    if (quote != null) {
                        noteTarget(quote[1], quote.getOrNull(2), relayUrl)
                    } else {
                        noteTarget(event.id, fallbackRelay = relayUrl)
                    }
                }
            }

            Nip22.KIND_COMMENT -> {
                val address = Nip22.addressableRootCoordinate(event)
                if (!address.isNullOrBlank()) {
                    addressTarget(address, fallbackRelay = relayUrl)
                } else {
                    val rootId = Nip22.getRootScopeId(event)
                        ?.takeIf { eventIdPattern.matches(it) }
                    val parentId = Nip22.getParentCommentId(event)
                        ?.takeIf { eventIdPattern.matches(it) }
                    val targetId = rootId ?: parentId
                    if (targetId != null && targetId != event.id) {
                        noteTarget(targetId, fallbackRelay = relayUrl, focusEventId = event.id)
                    } else {
                        noteTarget(event.id, fallbackRelay = relayUrl)
                    }
                }
            }

            6, 16, 7, 9735 -> {
                val referenceSource = zapRequest ?: event
                referenceTarget(referenceSource.tags, relayUrl)
                    ?: noteTarget(event.id, fallbackRelay = relayUrl)
            }

            else -> noteTarget(event.id, fallbackRelay = relayUrl)
        }
    }

    private fun referenceTarget(
        tags: List<List<String>>,
        relayUrl: String
    ): NotificationEventTarget? {
        val address = tags.firstOrNull {
            it.size >= 2 && it[0] in setOf("a", "A") && coordinatePattern.matches(it[1])
        }
        if (address != null) {
            addressTarget(address[1], address.getOrNull(2), relayUrl)?.let { return it }
        }

        val eventTag = tags.firstOrNull {
            it.size >= 2 && it[0] in setOf("e", "E") &&
                it.getOrNull(3) != "mention" && eventIdPattern.matches(it[1])
        }
        return eventTag?.let { tag ->
            noteTarget(tag[1], tag.getOrNull(2), relayUrl)
                ?.copy(referencedEventId = tag[1])
        }
    }

    private fun addressTarget(
        coordinate: String,
        relayHint: String? = null,
        fallbackRelay: String
    ): NotificationEventTarget? {
        val match = coordinatePattern.matchEntire(coordinate) ?: return null
        val kind = match.groupValues[1].toIntOrNull() ?: return null
        val author = match.groupValues[2]
        val dTag = match.groupValues[3]
        if (dTag.isBlank()) return null
        return runCatching {
            NotificationEventTarget(
                "nostr:" + Nip19.naddrEncode(dTag, author, kind, safeRelayHints(relayHint, fallbackRelay))
            )
        }.getOrNull()
    }

    private fun noteTarget(
        eventId: String,
        relayHint: String? = null,
        fallbackRelay: String,
        focusEventId: String? = null
    ): NotificationEventTarget? {
        if (!eventIdPattern.matches(eventId)) return null
        return runCatching {
            NotificationEventTarget(
                nostrUri = "nostr:" + Nip19.neventEncode(
                    eventId.hexToByteArray(),
                    safeRelayHints(relayHint, fallbackRelay)
                ),
                focusEventId = focusEventId?.takeIf { eventIdPattern.matches(it) }
            )
        }.getOrNull()
    }

    private fun safeRelayHints(vararg candidates: String?): List<String> =
        candidates.mapNotNull { it?.trim() }
            .filter { value ->
                // java.net.URI keeps this resolver testable on the local JVM without Android stubs.
                val uri = runCatching { java.net.URI(value) }.getOrNull()
                uri != null && (uri.scheme == "wss" || uri.scheme == "ws") && !uri.host.isNullOrBlank()
            }
            .distinct()
            .take(3)
}
