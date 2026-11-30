package com.darkwisp.app.ui.component

import com.darkwisp.app.nostr.NostrEvent

private val storyQuoteUrlPattern = Regex("""https?://[^\\s<>"']+""")
private val storyQuoteMediaExtensions = setOf(
    "jpg", "jpeg", "png", "gif", "webp", "avif", "heic", "bmp",
    "mp4", "m4v", "mov", "webm", "m3u8", "mkv", "avi",
    "mp3", "m4a", "aac", "ogg", "wav", "flac"
)

/**
 * The image/video itself is already represented by the visual preview on a
 * Story quote card. Remove media URLs from the printed note text, including
 * extension-less URLs whose imeta tag declares an image/video/audio MIME type.
 * Ordinary web links remain part of the quoted note.
 */
internal fun stripStoryMediaLinksForQuoteCard(event: NostrEvent): String {
    val taggedMediaUrls = buildSet {
        event.tags.asSequence()
            .filter { it.firstOrNull() == "imeta" }
            .forEach { tag ->
                val fields = mutableMapOf<String, String>()
                tag.drop(1).forEach { field ->
                    val separator = field.indexOf(' ')
                    if (separator > 0) {
                        fields[field.substring(0, separator)] = field.substring(separator + 1)
                    }
                }
                val mime = fields["m"].orEmpty()
                if (mime.startsWith("image/", true) ||
                    mime.startsWith("video/", true) ||
                    mime.startsWith("audio/", true)
                ) {
                    listOf("url", "image", "thumb").mapNotNullTo(this) { fields[it] }
                }
            }
    }

    val withoutMedia = storyQuoteUrlPattern.replace(event.content) { match ->
        val url = match.value.trimEnd('.', ',', ')', ']', '"', '\\'', ';', '!')
        val extension = url.substringBefore('?').substringBefore('#')
            .substringAfterLast('.', "").lowercase()
        if (url in taggedMediaUrls || extension in storyQuoteMediaExtensions) "" else match.value
    }

    return withoutMedia
        .replace(Regex("""[ \\t]+([.,;:!?])"""), "$1")
        .replace(Regex("""[ \\t]{2,}"""), " ")
        .replace(Regex("""[ \\t]*\\n[ \\t]*"""), "\\n")
        .replace(Regex("""\\n{3,}"""), "\\n\\n")
        .trim()
}
