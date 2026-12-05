package com.darkwisp.app.nostr

/** Private MiaLuna-compatible Story view receipt carried only inside a NIP-59 Gift Wrap. */
data class ParsedStoryViewReceipt(
    val viewerPubkey: String,
    val authorPubkey: String,
    val storyIds: List<String>,
    val viewedAt: Long
)

/** Kind 1417 is an app convention, not a standardized public Nostr event. */
object StoryViewReceipt {
    const val KIND = 1417
    const val MAX_STORY_IDS = 30
    const val RETENTION_SECONDS = 24L * 60L * 60L
    private const val FUTURE_CLOCK_SKEW_SECONDS = 300L

    fun buildTags(storyIds: List<String>, authorPubkey: String): List<List<String>>? {
        val author = authorPubkey.lowercase()
        if (!Stories.HEX_64.matches(author)) return null
        val ids = storyIds.map { it.lowercase() }.distinct().take(MAX_STORY_IDS)
        if (ids.isEmpty() || ids.any { !Stories.HEX_64.matches(it) }) return null
        return ids.map { listOf("e", it) } + listOf(listOf("p", author))
    }

    fun parse(
        rumor: Nip17.Rumor,
        expectedAuthor: String,
        nowSeconds: Long = System.currentTimeMillis() / 1000L
    ): ParsedStoryViewReceipt? {
        val author = expectedAuthor.lowercase()
        val viewer = rumor.pubkey.lowercase()
        if (rumor.kind != KIND || rumor.content.isNotEmpty()) return null
        if (!Stories.HEX_64.matches(author) || !Stories.HEX_64.matches(viewer) || viewer == author) return null
        if (rumor.createdAt < nowSeconds - RETENTION_SECONDS ||
            rumor.createdAt > nowSeconds + FUTURE_CLOCK_SKEW_SECONDS) return null
        val pTags = rumor.tags.filter { it.size >= 2 && it[0] == "p" }
        if (pTags.size != 1 || pTags.single()[1].lowercase() != author) return null
        val eTags = rumor.tags.filter { it.size >= 2 && it[0] == "e" }
        if (eTags.isEmpty() || eTags.size > MAX_STORY_IDS) return null
        if (rumor.tags.any { it.isNotEmpty() && it[0] !in setOf("e", "p") }) return null
        val ids = eTags.map { it[1].lowercase() }
        if (ids.any { !Stories.HEX_64.matches(it) } || ids.distinct().size != ids.size) return null
        return ParsedStoryViewReceipt(viewer, author, ids, rumor.createdAt)
    }
}
