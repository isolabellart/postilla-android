package com.darkwisp.app.repo

import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import okhttp3.Call
import okhttp3.Callback
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Response
import java.io.IOException
import java.net.URLEncoder
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

data class LibreTranslateResult(
    val text: String,
    val detectedSourceLanguage: String?
)

class LibreTranslateApiException(val statusCode: Int, message: String) : IOException(message)

class LibreTranslateApiClient(
    private val httpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(35, TimeUnit.SECONDS)
        .callTimeout(40, TimeUnit.SECONDS)
        .build()
) {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true; explicitNulls = false }

    suspend fun translate(
        serverUrl: String,
        apiKey: String?,
        sourceText: String,
        targetLanguage: String
    ): LibreTranslateResult {
        require(sourceText.isNotBlank()) { "There is no text to translate." }
        val payload = LibreTranslateRequest(
            q = sourceText,
            source = "auto",
            target = targetLanguage.substringBefore('-').lowercase(),
            format = "text",
            apiKey = apiKey?.trim()?.takeIf { it.isNotEmpty() }
        )
        val request = Request.Builder()
            .url(LibreTranslateSettingsStore.normalizeServerUrl(serverUrl) + "/translate")
            .header("Content-Type", "application/json")
            .post(json.encodeToString(LibreTranslateRequest.serializer(), payload)
                .toRequestBody("application/json; charset=utf-8".toMediaType()))
            .build()
        val body = execute(request)
        val response = try {
            json.decodeFromString<LibreTranslateResponse>(body)
        } catch (e: Exception) {
            throw IOException("LibreTranslate returned an unreadable response.", e)
        }
        if (response.translatedText.isBlank()) {
            throw IOException("LibreTranslate returned an empty translation.")
        }
        return LibreTranslateResult(
            text = response.translatedText,
            detectedSourceLanguage = response.detectedLanguage?.language?.takeIf { it.isNotBlank() }
        )
    }

    suspend fun listLanguages(serverUrl: String, apiKey: String?): List<String> {
        val base = LibreTranslateSettingsStore.normalizeServerUrl(serverUrl)
        val key = apiKey?.trim()?.takeIf { it.isNotEmpty() }
        val url = if (key == null) base + "/languages"
            else base + "/languages?api_key=" + URLEncoder.encode(key, "UTF-8")
        val body = execute(Request.Builder().url(url).get().build())
        return try {
            json.decodeFromString<List<LibreTranslateLanguage>>(body)
                .mapNotNull { it.code.takeIf(String::isNotBlank) }
        } catch (e: Exception) {
            throw IOException("LibreTranslate returned an unreadable language list.", e)
        }
    }

    private suspend fun execute(request: Request): String =
        suspendCancellableCoroutine { continuation ->
            val call = httpClient.newCall(request)
            continuation.invokeOnCancellation { call.cancel() }
            call.enqueue(object : Callback {
                override fun onFailure(call: Call, e: IOException) {
                    if (continuation.isActive) continuation.resumeWithException(e)
                }

                override fun onResponse(call: Call, response: Response) {
                    response.use {
                        val responseBody = it.body?.string().orEmpty()
                        if (!continuation.isActive) return
                        if (it.isSuccessful) continuation.resume(responseBody)
                        else continuation.resumeWithException(
                            LibreTranslateApiException(it.code, errorMessage(it.code))
                        )
                    }
                }
            })
        }

    private fun errorMessage(code: Int): String = when (code) {
        400 -> "LibreTranslate rejected the request. Check the target language."
        401, 403 -> "LibreTranslate requires a valid API key or does not allow this request."
        429 -> "LibreTranslate rate limit reached. Try another server or retry later."
        in 500..599 -> "LibreTranslate is temporarily unavailable (HTTP " + code + ")."
        else -> "LibreTranslate request failed (HTTP " + code + ")."
    }
}

@Serializable
private data class LibreTranslateRequest(
    val q: String,
    val source: String,
    val target: String,
    val format: String = "text",
    @SerialName("api_key") val apiKey: String? = null
)

@Serializable
private data class LibreTranslateResponse(
    val translatedText: String = "",
    val detectedLanguage: LibreTranslateDetectedLanguage? = null
)

@Serializable
private data class LibreTranslateDetectedLanguage(
    val language: String? = null
)

@Serializable
private data class LibreTranslateLanguage(
    val code: String,
    val name: String? = null
)
