package com.darkwisp.app.nostr

import com.darkwisp.app.relay.RelayConfig
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import java.util.Locale
import kotlin.math.PI
import kotlin.math.roundToLong

enum class StoryTextFont(val wireName: String) {
    CLASSIC("classic"),
    BOLD("bold"),
    SERIF("serif"),
    MONO("mono"),
    ITALIC("italic");

    companion object {
        fun fromWire(value: String?): StoryTextFont =
            entries.firstOrNull { it.wireName == value } ?: CLASSIC
    }
}

enum class StoryTextBackground(val wireName: String) {
    NONE("none"),
    SOLID("solid"),
    VEIL("veil");

    companion object {
        fun fromWire(value: String?): StoryTextBackground =
            entries.firstOrNull { it.wireName == value } ?: NONE
    }
}

data class StoryTextOverlay(
    val text: String,
    val x: Double = 0.5,
    val y: Double = 0.5,
    val scale: Double = 1.0,
    val rotation: Double = 0.0,
    val colorRgb: Int = 0xFFFFFF,
    val font: StoryTextFont = StoryTextFont.CLASSIC,
    val background: StoryTextBackground = StoryTextBackground.NONE
) {
    fun toTag(): List<String> {
        val obj = buildJsonObject {
            put("t", JsonPrimitive(cleanText(text)))
            put("x", JsonPrimitive(round4(x.coerceIn(0.0, 1.0))))
            put("y", JsonPrimitive(round4(y.coerceIn(0.0, 1.0))))
            put("s", JsonPrimitive(round4(scale.coerceIn(MIN_SCALE, MAX_SCALE))))
            put("r", JsonPrimitive(round4(rotation.coerceIn(-2 * PI, 2 * PI))))
            put("c", JsonPrimitive(String.format(Locale.US, "%06x", colorRgb and 0xFFFFFF)))
            put("f", JsonPrimitive(font.wireName))
            put("b", JsonPrimitive(background.wireName))
        }
        return listOf(Stories.TAG_TEXT, obj.toString())
    }

    companion object {
        const val MIN_SCALE = 0.4
        const val MAX_SCALE = 5.0
        private val CONTROL_CHARS = Regex("[\\u0000-\\u0009\\u000B-\\u001F\\u007F]")

        fun cleanText(raw: String): String {
            val cleaned = raw.replace(CONTROL_CHARS, "").trim()
            return if (cleaned.length <= Stories.MAX_TEXT_LENGTH) cleaned
            else cleaned.substring(0, Stories.MAX_TEXT_LENGTH).trimEnd()
        }

        private fun round4(value: Double): Double = (value * 10_000.0).roundToLong() / 10_000.0

        fun fromTag(tag: List<String>): StoryTextOverlay? {
            if (tag.size < 2 || tag[0] != Stories.TAG_TEXT) return null
            return runCatching {
                val obj = Json.parseToJsonElement(tag[1]).jsonObject
                val textPrimitive = obj["t"]?.jsonPrimitive ?: return null
                if (!textPrimitive.isString) return null
                val rawText = textPrimitive.contentOrNull ?: return null
                val cleaned = cleanText(rawText)
                if (cleaned.isEmpty()) return null
                fun finiteDouble(key: String, fallback: Double): Double {
                    val v = obj[key]?.jsonPrimitive?.takeIf { !it.isString }?.doubleOrNull ?: return fallback
                    return if (v.isFinite()) v else fallback
                }
                val colorHex = obj["c"]?.jsonPrimitive?.takeIf { it.isString }?.contentOrNull.orEmpty()
                val parsedColor = colorHex.toIntOrNull(16)?.coerceIn(0, 0xFFFFFF) ?: 0xFFFFFF
                StoryTextOverlay(
                    text = cleaned,
                    x = finiteDouble("x", 0.5).coerceIn(0.0, 1.0),
                    y = finiteDouble("y", 0.5).coerceIn(0.0, 1.0),
                    scale = finiteDouble("s", 1.0).coerceIn(MIN_SCALE, MAX_SCALE),
                    rotation = finiteDouble("r", 0.0).coerceIn(-2 * PI, 2 * PI),
                    colorRgb = parsedColor,
                    font = StoryTextFont.fromWire(obj["f"]?.jsonPrimitive?.contentOrNull),
                    background = StoryTextBackground.fromWire(obj["b"]?.jsonPrimitive?.contentOrNull)
                )
            }.getOrNull()
        }

        fun fromTags(tags: List<List<String>>): List<StoryTextOverlay> =
            tags.asSequence().mapNotNull(::fromTag).take(Stories.MAX_TEXT_OVERLAYS).toList()
    }
}

data class StoryArea(
    val left: Double,
    val top: Double,
    val width: Double,
    val height: Double
) {
    fun encode(): String = String.format(
        Locale.US,
        "%.4f,%.4f,%.4f,%.4f",
        left.coerceIn(0.0, 1.0),
        top.coerceIn(0.0, 1.0),
        width.coerceIn(0.0, 1.0),
        height.coerceIn(0.0, 1.0)
    )

    companion object {
        fun decode(raw: String): StoryArea? {
            val parts = raw.split(',').map { it.trim().toDoubleOrNull() }
            if (parts.size != 4 || parts.any { it == null || !it.isFinite() }) return null
            val l = parts[0]!!
            val t = parts[1]!!
            val w = parts[2]!!
            val h = parts[3]!!
            val slack = 0.001
            if (l < 0.0 || t < 0.0 || w <= 0.0 || h <= 0.0) return null
            if (l + w > 1.0 + slack || t + h > 1.0 + slack) return null
            return StoryArea(l, t, w.coerceAtMost(1.0 - l), h.coerceAtMost(1.0 - t))
        }
    }
}

data class StoryPostLink(
    val eventId: String,
    val relay: String? = null,
    val author: String? = null,
    val area: StoryArea? = null
) {
    fun toTags(): List<List<String>> {
        val qTag = mutableListOf("q", eventId)
        val safeRelay = relay?.takeIf { RelayConfig.isValidUrl(it) }
        val safeAuthor = author?.takeIf { Stories.HEX_64.matches(it) }
        if (safeRelay != null || safeAuthor != null) {
            qTag.add(safeRelay.orEmpty())
            if (safeAuthor != null) qTag.add(safeAuthor)
        }
        return if (area != null) listOf(qTag, listOf(Stories.TAG_CARD_AREA, area.encode()))
        else listOf(qTag)
    }

    companion object {
        fun fromTags(tags: List<List<String>>): StoryPostLink? {
            val qTag = tags.firstOrNull {
                it.size >= 2 && it[0] == "q" && Stories.HEX_64.matches(it[1].lowercase())
            } ?: return null
            val eventId = qTag[1].lowercase()
            val relay = qTag.getOrNull(2)?.takeIf { RelayConfig.isValidUrl(it) }
            val author = qTag.getOrNull(3)?.lowercase()?.takeIf { Stories.HEX_64.matches(it) }
            val area = tags.firstOrNull { it.size >= 2 && it[0] == Stories.TAG_CARD_AREA }
                ?.get(1)?.let(StoryArea::decode)
            return StoryPostLink(eventId = eventId, relay = relay, author = author, area = area)
        }
    }
}

data class StoryMedia(
    val url: String,
    val mimeType: String? = null,
    val sha256: String? = null,
    val dim: String? = null,
    val alt: String? = null,
    val blurhash: String? = null,
    val thumbhash: String? = null,
    val previewUrl: String? = null,
    val durationSeconds: Double? = null,
    val fallbacks: List<String> = emptyList()
) {
    val isVideo: Boolean
        get() {
            val mime = mimeType?.lowercase().orEmpty()
            if (mime.startsWith("video/")) return true
            if (mime.startsWith("image/")) return false
            return VIDEO_EXT_REGEX.containsMatchIn(url)
        }

    fun allMediaUrls(): List<String> =
        (listOfNotNull(url, previewUrl) + fallbacks).distinct()

    fun allSha256Hashes(): Set<String> = buildSet {
        sha256?.lowercase()?.takeIf { Stories.HEX_64.matches(it) }?.let(::add)
        allMediaUrls().mapNotNull { Blossom.extractSha256FromUrl(it) }.forEach(::add)
    }

    fun toImetaEntry(): Nip68.ImetaEntry = Nip68.ImetaEntry(
        url = url,
        mimeType = mimeType,
        thumbhash = thumbhash,
        blurhash = blurhash,
        dim = dim,
        alt = alt,
        hash = sha256,
        fallback = fallbacks
    )

    companion object {
        private val VIDEO_EXT_REGEX = Regex("\\.(mp4|mov|webm|m4v|mkv)(\\?|#|$)", RegexOption.IGNORE_CASE)
    }
}

data class StoryItem(
    val event: NostrEvent,
    val media: StoryMedia,
    val caption: String,
    val title: String?,
    val hashtags: List<String>,
    val contentWarning: String?,
    val expiresAt: Long?,
    val asksToBeKept: Boolean,
    val overlays: List<StoryTextOverlay> = emptyList(),
    val link: StoryPostLink? = null
) {
    val id: String get() = event.id
    val author: String get() = event.pubkey
    val createdAt: Long get() = event.created_at
    val kind: Int get() = event.kind

    fun isExpired(nowSeconds: Long = System.currentTimeMillis() / 1000L): Boolean {
        if (expiresAt != null && expiresAt <= nowSeconds) return true
        if (createdAt > nowSeconds + Stories.CLOCK_SKEW_SECONDS) return true
        return nowSeconds >= createdAt + Stories.WINDOW_SECONDS
    }

    fun remainingSeconds(nowSeconds: Long = System.currentTimeMillis() / 1000L): Long {
        val windowEnd = createdAt + Stories.WINDOW_SECONDS
        val hardEnd = if (expiresAt != null && expiresAt < windowEnd) expiresAt else windowEnd
        return (hardEnd - nowSeconds).coerceAtLeast(0L)
    }
}

object Stories {
    const val KIND_STORY_VIEW_RECEIPT = 1417
    const val KIND_STORY = 1418
    const val KIND_LEGACY_PHOTO_STORY = 20
    const val KIND_LEGACY_VIDEO_STORY = 22
    val READ_KINDS = listOf(KIND_STORY, KIND_LEGACY_PHOTO_STORY, KIND_LEGACY_VIDEO_STORY)

    const val LABEL_NAMESPACE = "mialuna.story"
    const val LABEL_VALUE = "story"
    const val LEGACY_LABEL_VALUE = "mialuna:story"

    const val TAG_KEEP = "story-keep"
    const val TAG_TEXT = "story-text"
    const val TAG_CARD_AREA = "story-card"
    const val TAG_AUDIENCE = "audience"
    const val AUDIENCE_CLOSE_FRIENDS = "close-friends"

    const val WINDOW_SECONDS = 86_400L
    const val CLOCK_SKEW_SECONDS = 600L
    const val MAX_TEXT_OVERLAYS = 8
    const val MAX_TEXT_LENGTH = 200

    internal val HEX_64 = Regex("^[0-9a-f]{64}$")
    /**
     * Same rule as MiaLuna's `Hashtags.pattern`: letters, marks and digits of any
     * script plus `_` (`#città`, `#東京`), not glued to a previous word (`a#b`).
     */
    private val HASHTAG_REGEX = Regex("(?<![\\p{L}\\p{M}\\p{N}_])#([\\p{L}\\p{M}\\p{N}_]{1,64})")
    private val BLOB_HASH_REGEX = Regex("(?<![0-9a-fA-F])[0-9a-fA-F]{64}(?![0-9a-fA-F])")
    private val PAGE_HOSTS = setOf(
        "youtube.com", "youtu.be", "vimeo.com", "twitter.com", "x.com",
        "instagram.com", "facebook.com", "fb.watch", "tiktok.com",
        "open.spotify.com", "soundcloud.com", "twitch.tv"
    )
    private val LOCAL_SUFFIXES = listOf(".localhost", ".local", ".internal", ".lan", ".home.arpa")

    fun isStoryEvent(event: NostrEvent): Boolean {
        if (event.kind == KIND_STORY) return true
        if (event.kind != KIND_LEGACY_PHOTO_STORY && event.kind != KIND_LEGACY_VIDEO_STORY) return false
        return event.tags.any { tag ->
            tag.size >= 2 && (
                (tag[0] == "L" && tag[1] == LABEL_NAMESPACE) ||
                    (tag[0] == "l" && (tag[1] == LABEL_VALUE || tag[1] == LEGACY_LABEL_VALUE))
                )
        }
    }

    fun isUsableStoryMediaUrl(rawUrl: String): Boolean {
        val parsed = rawUrl.trim().toHttpUrlOrNull() ?: return false
        if (!parsed.isHttps && !(parsed.scheme == "http" && parsed.host.endsWith(".onion", ignoreCase = true))) {
            return false
        }
        val host = parsed.host.lowercase()
        if (isLocalOrPrivateHost(host)) return false
        return PAGE_HOSTS.none { host == it || host.endsWith(".$it") }
    }

    /**
     * True for hosts an event must never make the app fetch: loopback, LAN,
     * link-local, CGNAT, multicast and IPv6 local ranges, plus local-only names.
     * Only literal addresses are checked (no DNS lookup), like MiaLuna's
     * `isPublicHost`. Numeric hosts that are not a plain dotted quad
     * (`2130706433`, `0x7f.1`) are refused too, since resolvers read them as IPs.
     */
    internal fun isLocalOrPrivateHost(rawHost: String): Boolean {
        val host = rawHost.lowercase().trim('[', ']').trimEnd('.')
        if (host.isEmpty()) return true
        if (host == "localhost" || LOCAL_SUFFIXES.any { host.endsWith(it) }) return true
        if (':' in host) {
            return host == "::" || host == "::1" ||
                host.startsWith("fe8") || host.startsWith("fe9") || host.startsWith("fea") || host.startsWith("feb") ||
                host.startsWith("fc") || host.startsWith("fd") ||
                host.startsWith("::ffff:") || host.startsWith("ff")
        }
        val octets = host.split('.')
        val numeric = octets.map { it.toIntOrNull() }
        if (octets.size == 4 && numeric.all { it != null && it in 0..255 }) {
            val a = numeric[0]!!
            val b = numeric[1]!!
            return a == 0 || a == 10 || a == 127 || a >= 224 ||
                (a == 169 && b == 254) ||
                (a == 172 && b in 16..31) ||
                (a == 192 && b == 168) ||
                (a == 100 && b in 64..127)
        }
        // Any other all-numeric / hex-looking host is an alternate IP spelling.
        return host.all { it.isDigit() || it == '.' || it == 'x' } || host.startsWith("0x")
    }

    /**
     * Every 64-hex token an event mentions (content and tag values). Used before a
     * BUD-02 delete: Blossom addresses files by hash, so a hash another post still
     * mentions must not be deleted. Over-matching (event ids, pubkeys) is harmless,
     * it can only keep a file, never delete one.
     */
    fun blobHashesReferencedBy(event: NostrEvent): Set<String> = buildSet {
        BLOB_HASH_REGEX.findAll(event.content).forEach { add(it.value.lowercase()) }
        event.tags.forEach { tag ->
            tag.forEach { value -> BLOB_HASH_REGEX.findAll(value).forEach { add(it.value.lowercase()) } }
        }
    }

    fun extractHashtags(text: String): List<String> =
        HASHTAG_REGEX.findAll(text).map { it.groupValues[1].lowercase() }.distinct().toList()

    /** Character ranges of the hashtags in [text], `#` included. */
    fun hashtagRanges(text: String): List<IntRange> =
        HASHTAG_REGEX.findAll(text).map { it.range }.toList()

    fun tryParse(event: NostrEvent): StoryItem? {
        if (!isStoryEvent(event)) return null
        val claimsCloseFriends = event.tags.any {
            it.size >= 2 && it[0] == TAG_AUDIENCE && it[1] == AUDIENCE_CLOSE_FRIENDS
        }
        if (claimsCloseFriends) return null

        val rawImeta = event.tags.filter { it.firstOrNull() == "imeta" && it.size > 1 }
        var media: StoryMedia? = null
        if (rawImeta.isNotEmpty()) {
            val fields = mutableMapOf<String, String>()
            val fallbacks = mutableListOf<String>()
            val firstTag = rawImeta.first()
            for (i in 1 until firstTag.size) {
                val part = firstTag[i]
                val spaceIdx = part.indexOf(' ')
                if (spaceIdx > 0) {
                    val key = part.substring(0, spaceIdx)
                    val value = part.substring(spaceIdx + 1).trim()
                    if (key == "fallback") fallbacks.add(value) else fields[key] = value
                }
            }
            val url = fields["url"]?.takeIf(::isUsableStoryMediaUrl)
            if (url != null) {
                val topImage = event.tags.firstOrNull {
                    it.size >= 2 && (it[0] == "image" || it[0] == "thumb")
                }?.get(1)?.takeIf(::isUsableStoryMediaUrl)
                val previewUrl = fields["image"]?.takeIf(::isUsableStoryMediaUrl)
                    ?: fields["thumb"]?.takeIf(::isUsableStoryMediaUrl)
                    ?: topImage
                val duration = fields["duration"]?.toDoubleOrNull()
                    ?: event.tags.firstOrNull { it.size >= 2 && it[0] == "duration" }?.get(1)?.toDoubleOrNull()
                media = StoryMedia(
                    url = url,
                    mimeType = fields["m"],
                    sha256 = fields["x"],
                    dim = fields["dim"],
                    alt = fields["alt"],
                    blurhash = fields["blurhash"],
                    thumbhash = fields["thumbhash"],
                    previewUrl = previewUrl,
                    durationSeconds = duration,
                    fallbacks = fallbacks.filter(::isUsableStoryMediaUrl)
                )
            }
        }
        if (media == null) {
            val bareUrl = event.tags.firstOrNull { it.size >= 2 && it[0] == "url" }?.get(1)
                ?.takeIf(::isUsableStoryMediaUrl) ?: return null
            media = StoryMedia(url = bareUrl)
        }

        if (event.kind == KIND_LEGACY_PHOTO_STORY && media.isVideo) return null
        if (event.kind == KIND_LEGACY_VIDEO_STORY && !media.isVideo && media.mimeType?.startsWith("image/") == true) {
            return null
        }

        val title = event.tags.firstOrNull { it.size >= 2 && it[0] == "title" }?.get(1)?.takeIf { it.isNotBlank() }
        val hashtags = event.tags.filter { it.size >= 2 && it[0] == "t" }.map { it[1] }.distinct()
        val cw = event.tags.firstOrNull { it.size >= 2 && it[0] == "content-warning" }?.get(1)
        val expiresAt = event.tags.firstOrNull { it.size >= 2 && it[0] == "expiration" }?.get(1)?.toLongOrNull()
        val keep = event.tags.any { it.size >= 2 && it[0] == TAG_KEEP && it[1] == "true" }
        val overlays = StoryTextOverlay.fromTags(event.tags)
        val link = StoryPostLink.fromTags(event.tags)

        return StoryItem(
            event = event,
            media = media,
            caption = event.content,
            title = title,
            hashtags = hashtags,
            contentWarning = cw,
            expiresAt = expiresAt,
            asksToBeKept = keep,
            overlays = overlays,
            link = link
        )
    }

    fun buildStoryTags(
        media: StoryMedia,
        caption: String,
        createdAtSeconds: Long,
        title: String? = null,
        extraHashtags: List<String> = emptyList(),
        contentWarning: String? = null,
        overlays: List<StoryTextOverlay> = emptyList(),
        link: StoryPostLink? = null,
        keepStory: Boolean = false,
        includeClientTag: Boolean = true
    ): List<List<String>> {
        val tags = mutableListOf<List<String>>()
        val imeta = mutableListOf("imeta", "url ${media.url}")
        media.mimeType?.takeIf { it.isNotBlank() }?.let { imeta.add("m $it") }
        media.sha256?.takeIf { it.isNotBlank() }?.let { imeta.add("x $it") }
        media.dim?.takeIf { it.isNotBlank() }?.let { imeta.add("dim $it") }
        media.alt?.takeIf { it.isNotBlank() }?.let { imeta.add("alt $it") }
        media.blurhash?.takeIf { it.isNotBlank() }?.let { imeta.add("blurhash $it") }
        media.thumbhash?.takeIf { it.isNotBlank() }?.let { imeta.add("thumbhash $it") }
        media.previewUrl?.takeIf { it.isNotBlank() }?.let { imeta.add("image $it") }
        media.fallbacks.forEach { imeta.add("fallback $it") }
        tags.add(imeta)

        title?.trim()?.takeIf { it.isNotEmpty() }?.let { tags.add(listOf("title", it)) }
        tags.add(listOf("published_at", createdAtSeconds.toString()))
        media.durationSeconds?.takeIf { it > 0.0 }?.let {
            tags.add(listOf("duration", it.roundToLong().toString()))
        }
        contentWarning?.takeIf { it.isNotBlank() }?.let { tags.add(listOf("content-warning", it)) }

        tags.add(listOf("L", LABEL_NAMESPACE))
        tags.add(listOf("l", LABEL_VALUE, LABEL_NAMESPACE))

        val trimmedOverlays = overlays.take(MAX_TEXT_OVERLAYS)
        trimmedOverlays.forEach { tags.add(it.toTag()) }
        link?.toTags()?.let { tags.addAll(it) }
        if (keepStory) tags.add(listOf(TAG_KEEP, "true"))
        tags.add(listOf("expiration", (createdAtSeconds + WINDOW_SECONDS).toString()))

        val allTags = (
            extraHashtags.map { it.trim().removePrefix("#").lowercase() }.filter { it.isNotEmpty() } +
                extractHashtags(caption) +
                trimmedOverlays.flatMap { extractHashtags(it.text) }
            ).distinct()
        allTags.forEach { tags.add(listOf("t", it)) }

        if (includeClientTag) tags.add(NostrClientTag.tag)
        return tags
    }

    fun buildBatchDeletionTags(stories: List<StoryItem>): List<List<String>> {
        if (stories.isEmpty()) return emptyList()
        val tags = mutableListOf<List<String>>()
        stories.distinctBy { it.id }.forEach { story ->
            tags.add(listOf("e", story.id))
        }
        stories.map { it.kind }.distinct().forEach { kind ->
            tags.add(listOf("k", kind.toString()))
        }
        return tags
    }
}