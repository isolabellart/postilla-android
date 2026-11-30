package com.darkwisp.app.ui.component

/**
 * Removes direct media URLs from a quoted Story card while preserving ordinary web links.
 * URLs explicitly present in imeta tags are removed even when they have no file extension.
 */
internal fun removeStoryQuoteMediaLinks(content: String, taggedMediaUrls: Set<String>): String {
    val mediaExtensions = setOf(
        "jpg", "jpeg", "png", "gif", "webp", "avif",
        "mp4", "mov", "webm", "m4v", "mkv", "m3u8",
        "mp3", "wav", "ogg", "m4a", "flac", "aac"
    )
    val urlPattern = Regex("""https?://[^\s<>"']+""")
    val withoutMedia = urlPattern.replace(content) { match ->
        val raw = match.value
        val normalized = raw.trimEnd('.', ',', ')', ']', '}')
        val extension = normalized.substringBefore('?').substringBefore('#')
            .substringAfterLast('.', "").lowercase()
        if (normalized in taggedMediaUrls || extension in mediaExtensions) "" else raw
    }
    return withoutMedia
        .replace(Regex("[ \\t]{2,}"), " ")
        .replace(Regex(" *\\n *"), "\n")
        .replace(Regex("\\n{3,}"), "\n\\n")
        .trim()
}
