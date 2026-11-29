package com.darkwisp.app.concord

import com.darkwisp.app.relay.HttpClientFactory
import com.vitorpamplona.quartz.concord.cord05Invites.ConcordInviteLink
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException

/** Vector's curated public Concord directory (HTTP, not a Nostr protocol feature). */
data class VectorHubListing(
    val id: Int,
    val inviteUrl: String,
    val linkSigner: String,
    val category: String,
    val memberCount: Int?,
    val official: Boolean,
    val createdAt: Long,
    val rank: Int,
)

class ConcordHubRepository(
    private val endpoint: String = DEFAULT_ENDPOINT,
    private val client: OkHttpClient? = null,
) {
    init {
        require(endpoint.startsWith("https://", ignoreCase = true)) {
            "Concord Hub endpoint must use HTTPS"
        }
    }

    suspend fun fetchListings(): List<VectorHubListing> = withContext(Dispatchers.IO) {
        val activeClient = client ?: HttpClientFactory.createHttpClient(
            connectTimeoutSeconds = 10,
            readTimeoutSeconds = 15,
            callTimeoutSeconds = 20,
            followRedirects = false,
        )
        val bodyBytes = HttpClientFactory.fetchBoundedBytes(
            url = endpoint,
            maxBytes = MAX_RESPONSE_BYTES,
            client = activeClient,
            headers = mapOf(
                "Accept" to "application/json",
                "Cache-Control" to "no-cache",
            ),
            limitErrorMessage = "La risposta Vector Hub supera il limite consentito",
        )
        parseListings(bodyBytes.toString(Charsets.UTF_8))
    }

    companion object {
        const val DEFAULT_ENDPOINT = "https://vectorapp.io/api/hub"
        private const val MAX_RESPONSE_BYTES = 2 * 1024 * 1024
        private const val MAX_LISTINGS = 500
        private const val MAX_CATEGORY_LENGTH = 80

        internal fun parseListings(body: String): List<VectorHubListing> {
            val root = runCatching { Json.parseToJsonElement(body) }.getOrNull() as? JsonArray
                ?: throw IOException("Formato della risposta Vector Hub non valido")
            val seen = HashSet<String>()
            val result = ArrayList<VectorHubListing>()
            for (element in root) {
                if (result.size >= MAX_LISTINGS) break
                val entry = element as? JsonObject ?: continue
                val inviteUrl = runCatching { entry["invite_url"]?.jsonPrimitive?.contentOrNull }
                    .getOrNull()?.trim().orEmpty()
                if (inviteUrl.isBlank()) continue
                val parsed = ConcordInviteLink.parseUrl(inviteUrl) ?: continue
                val linkSigner = parsed.linkSignerPubKey.lowercase()
                if (!seen.add(linkSigner)) continue

                val memberCount = runCatching { entry["member_count"]?.jsonPrimitive?.intOrNull }
                    .getOrNull()?.takeIf { it >= 0 }
                val category = runCatching { entry["category"]?.jsonPrimitive?.contentOrNull }
                    .getOrNull()?.trim()?.take(MAX_CATEGORY_LENGTH).orEmpty()
                val official = runCatching { entry["official"]?.jsonPrimitive?.booleanOrNull }
                    .getOrNull() ?: false
                val createdAt = runCatching { entry["created_at"]?.jsonPrimitive?.longOrNull }
                    .getOrNull()?.takeIf { it >= 0L } ?: 0L
                val id = runCatching { entry["id"]?.jsonPrimitive?.intOrNull }
                    .getOrNull()?.takeIf { it >= 0 } ?: 0

                result += VectorHubListing(
                    id = id,
                    inviteUrl = inviteUrl,
                    linkSigner = linkSigner,
                    category = category,
                    memberCount = memberCount,
                    official = official,
                    createdAt = createdAt,
                    rank = result.size,
                )
            }
            return result
        }
    }
}
