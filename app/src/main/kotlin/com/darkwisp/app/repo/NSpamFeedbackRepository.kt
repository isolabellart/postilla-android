package com.darkwisp.app.repo

import android.content.Context
import android.content.SharedPreferences
import com.darkwisp.app.nostr.NostrEvent
import com.darkwisp.app.ml.NSpamPreprocessor
import org.json.JSONArray
import org.json.JSONObject
import java.net.URI
import java.text.Normalizer
import java.security.MessageDigest
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

/** Reasons chosen by the user when reporting a public note. */
enum class NSpamFeedbackReason(val nip56Type: String) {
    SPAM("spam"),
    SCAM("malware"),
    BOT("spam"),
    IMPERSONATION("impersonation"),
    REPETITIVE("spam")
}

internal data class NSpamFeedbackRule(
    val eventId: String,
    val reason: NSpamFeedbackReason,
    val bodyHash: String? = null,
    val previewPrefixHash: String? = null,
    val previewPrefixLength: Int = 0,
    val urlHashes: Set<String> = emptySet()
)

/**
 * Private, account-local feedback for NSpam.
 *
 * Reports never become public automatically and never block an author. A report
 * suppresses the reported event, exact repeated spam text, or an exact URL
 * previously reported as a scam. A domain alone is deliberately not a blocking
 * rule because that would create too many false positives.
 */
class NSpamFeedbackRepository(context: Context, userPubkey: String?) {
    private val appContext = context.applicationContext
    private val prefsName = if (userPubkey.isNullOrBlank()) {
        PREFS_PREFIX + "default"
    } else {
        PREFS_PREFIX + userPubkey
    }
    private val prefs: SharedPreferences =
        appContext.getSharedPreferences(prefsName, Context.MODE_PRIVATE)
    private val lock = locks.computeIfAbsent(prefsName) { Any() }

    fun report(event: NostrEvent, reason: NSpamFeedbackReason) {
        saveReport(
            eventId = event.id,
            authorPubkey = event.pubkey,
            reason = reason,
            content = event.content,
            previewOnly = false
        )
    }

    /** Used by the Android notification action, which only carries a short preview. */
    fun reportFromNotification(eventId: String, authorPubkey: String, preview: String?) {
        saveReport(
            eventId = eventId,
            authorPubkey = authorPubkey,
            reason = NSpamFeedbackReason.SPAM,
            content = preview.orEmpty(),
            previewOnly = true
        )
    }

    private fun saveReport(
        eventId: String,
        authorPubkey: String,
        reason: NSpamFeedbackReason,
        content: String,
        previewOnly: Boolean
    ) {
        if (eventId.isBlank() || authorPubkey.isBlank()) return
        synchronized(lock) {
            val rules = readRules().filterNot { it.eventId == eventId }.toMutableList()
            val normalized = NSpamFeedbackPolicy.normalize(content)
            val urls = NSpamFeedbackPolicy.urlFingerprints(content)
            val rule = if (previewOnly) {
                val prefix = NSpamFeedbackPolicy.stripPreviewEllipsis(normalized)
                NSpamFeedbackRule(
                    eventId = eventId,
                    reason = reason,
                    previewPrefixHash = prefix.takeIf { it.length >= NSpamFeedbackPolicy.MIN_PATTERN_LENGTH }?.let(NSpamFeedbackPolicy::fingerprint),
                    previewPrefixLength = prefix.length,
                    urlHashes = urls
                )
            } else {
                NSpamFeedbackRule(
                    eventId = eventId,
                    reason = reason,
                    bodyHash = normalized.takeIf { it.length >= NSpamFeedbackPolicy.MIN_PATTERN_LENGTH }
                        ?.let(NSpamFeedbackPolicy::fingerprint),
                    urlHashes = urls
                )
            }
            rules.add(rule)
            writeRules(rules.takeLast(MAX_RULES))
            val falsePositives = readFalsePositives().toMutableSet()
            falsePositives.remove(eventId)
            prefs.edit().putStringSet(KEY_FALSE_POSITIVES, falsePositives).apply()
        }
    }

    /** Undo a report or correct a false positive for this event only. */
    fun markNotSpam(event: NostrEvent) {
        synchronized(lock) {
            writeRules(readRules().filterNot { it.eventId == event.id })
            val falsePositives = readFalsePositives().toMutableSet()
            falsePositives.add(event.id)
            prefs.edit().putStringSet(
                KEY_FALSE_POSITIVES,
                falsePositives.toList().takeLast(MAX_FALSE_POSITIVES).toSet()
            ).apply()
        }
    }

    fun isReported(eventId: String): Boolean = synchronized(lock) {
        readRules().any { it.eventId == eventId }
    }

    fun isFalsePositive(eventId: String): Boolean = synchronized(lock) {
        eventId in readFalsePositives()
    }

    fun hasMatchingReport(event: NostrEvent): Boolean = synchronized(lock) {
        NSpamFeedbackPolicy.matches(
            eventId = event.id,
            content = event.content,
            rules = readRules(),
            falsePositiveIds = readFalsePositives()
        )
    }

    fun shouldSuppress(event: NostrEvent): Boolean = hasMatchingReport(event)

    private fun readRules(): List<NSpamFeedbackRule> {
        val raw = prefs.getString(KEY_RULES, "[]") ?: "[]"
        val json = runCatching { JSONArray(raw) }.getOrNull() ?: return emptyList()
        return buildList {
            for (index in 0 until json.length()) {
                val item = json.optJSONObject(index) ?: continue
                val reason = runCatching {
                    NSpamFeedbackReason.valueOf(item.optString("reason"))
                }.getOrNull() ?: continue
                val urls = item.optJSONArray("urls")
                val urlHashes = buildSet {
                    if (urls != null) for (urlIndex in 0 until urls.length()) {
                        urls.optString(urlIndex).takeIf { it.isNotBlank() }?.let(::add)
                    }
                }
                add(
                    NSpamFeedbackRule(
                        eventId = item.optString("eventId"),
                        reason = reason,
                        bodyHash = item.optString("bodyHash").takeIf { it.isNotBlank() },
                        previewPrefixHash = item.optString("previewPrefixHash").takeIf { it.isNotBlank() },
                        previewPrefixLength = item.optInt("previewPrefixLength"),
                        urlHashes = urlHashes
                    )
                )
            }
        }
    }

    private fun writeRules(rules: List<NSpamFeedbackRule>) {
        val json = JSONArray()
        rules.forEach { rule ->
            val urls = JSONArray()
            rule.urlHashes.forEach(urls::put)
            json.put(
                JSONObject()
                    .put("eventId", rule.eventId)
                    .put("reason", rule.reason.name)
                    .put("bodyHash", rule.bodyHash ?: "")
                    .put("previewPrefixHash", rule.previewPrefixHash ?: "")
                    .put("previewPrefixLength", rule.previewPrefixLength)
                    .put("urls", urls)
            )
        }
        prefs.edit().putString(KEY_RULES, json.toString()).apply()
    }

    private fun readFalsePositives(): Set<String> =
        prefs.getStringSet(KEY_FALSE_POSITIVES, emptySet())?.toSet().orEmpty()

    companion object {
        private const val PREFS_PREFIX = "nspam_feedback_"
        private const val KEY_RULES = "rules_v1"
        private const val KEY_FALSE_POSITIVES = "false_positive_event_ids"
        private const val MAX_RULES = 250
        private const val MAX_FALSE_POSITIVES = 500
        private val locks = ConcurrentHashMap<String, Any>()
    }
}

internal object NSpamFeedbackPolicy {
    const val MIN_PATTERN_LENGTH = 64
    private val urlRegex = Regex("""https?://[^\s<>()]+""", RegexOption.IGNORE_CASE)

    fun normalize(content: String): String =
        Normalizer.normalize(content, Normalizer.Form.NFKC)
            .filter { it !in NSpamPreprocessor.INVISIBLE_CHARS }
            .lowercase(Locale.ROOT)
            .replace(Regex("""\s+"""), " ")
            .trim()

    fun stripPreviewEllipsis(value: String): String =
        value.removeSuffix("…").removeSuffix("...").trimEnd()

    fun fingerprint(value: String): String =
        MessageDigest.getInstance("SHA-256")
            .digest(value.toByteArray(Charsets.UTF_8))
            .joinToString("") { byte -> "%02x".format(byte) }

    fun urlFingerprints(content: String): Set<String> =
        urlRegex.findAll(normalize(content))
            .map { it.value.trimEnd('.', ',', ';', ':', '!', '?', ')', ']', '}') }
            .mapNotNull { canonicalUrl(it) }
            .map(::fingerprint)
            .toSet()

    private fun canonicalUrl(value: String): String? = runCatching {
        val uri = URI(value)
        val scheme = uri.scheme?.lowercase(Locale.ROOT) ?: return null
        val host = uri.host?.lowercase(Locale.ROOT) ?: return null
        URI(scheme, uri.userInfo, host, uri.port, uri.path, uri.query, null)
            .toASCIIString()
    }.getOrNull()

    fun matches(
        eventId: String,
        content: String,
        rules: List<NSpamFeedbackRule>,
        falsePositiveIds: Set<String>
    ): Boolean {
        if (eventId in falsePositiveIds) return false
        if (rules.any { it.eventId == eventId }) return true

        val normalized = normalize(content)
        if (normalized.isBlank()) return false
        val bodyHash = normalized.takeIf { it.length >= MIN_PATTERN_LENGTH }?.let(::fingerprint)
        val urls = urlFingerprints(content)

        return rules.any { rule ->
            val exactSpamText = rule.reason in setOf(
                NSpamFeedbackReason.SPAM,
                NSpamFeedbackReason.BOT,
                NSpamFeedbackReason.REPETITIVE,
                NSpamFeedbackReason.IMPERSONATION
            ) && bodyHash != null && bodyHash == rule.bodyHash

            val reportedPreviewPrefix = rule.previewPrefixHash != null &&
                rule.previewPrefixLength in 1..normalized.length &&
                fingerprint(normalized.take(rule.previewPrefixLength)) == rule.previewPrefixHash

            val reportedScamUrl = rule.reason == NSpamFeedbackReason.SCAM &&
                rule.urlHashes.isNotEmpty() && urls.any { it in rule.urlHashes }

            exactSpamText || reportedPreviewPrefix || reportedScamUrl
        }
    }
}
