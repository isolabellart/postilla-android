package com.darkwisp.app.repo

import android.content.Context
import com.darkwisp.app.R
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

enum class TranslationStatus {
    IDLE,
    IDENTIFYING_LANGUAGE,
    DOWNLOADING_MODEL,
    TRANSLATING,
    DONE,
    ERROR,
    SAME_LANGUAGE
}

data class TranslationState(
    val status: TranslationStatus = TranslationStatus.IDLE,
    val translatedText: String = "",
    val sourceLanguage: String = "",
    val targetLanguage: String = "",
    val errorMessage: String = ""
)

class TranslationRepository(context: Context) {
    private val appContext = context.applicationContext
    private val interfacePrefs = InterfacePreferences(appContext)
    private val deepLKeyStore by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        DeepLKeyStore(appContext)
    }
    private val deepLClient = DeepLApiClient()
    private val libreTranslateSettings by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        LibreTranslateSettingsStore(appContext)
    }
    private val libreTranslateClient = LibreTranslateApiClient()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val states = ConcurrentHashMap<String, TranslationState>()
    private val observations = KeyedObservation<String, TranslationState>(this, ::getState)

    /** Coarse global counter for screens that re-snapshot all visible translations. */
    private val _version = MutableStateFlow(0)
    val version: StateFlow<Int> = _version

    fun stateFor(eventId: String): Flow<TranslationState> =
        observations.observe(eventId).distinctUntilChanged()

    fun getState(eventId: String): TranslationState =
        states[eventId] ?: TranslationState()

    /** Separates cached results by the active engine and resolved target language. */
    fun getCacheNamespace(): String =
        "${interfacePrefs.getTranslationEngine().key}:${interfacePrefs.getResolvedTranslationTargetLanguage()}"

    fun currentEngine(): InterfacePreferences.TranslationEngine =
        interfacePrefs.getTranslationEngine()

    fun close() {
        scope.cancel()
    }

    fun translate(eventId: String, content: String) = translateInternal(eventId, content)

    /** Private-message translation follows the engine selected in settings. */
    fun translateWithDeepL(messageId: String, content: String) = translateInternal(messageId, content)

    private fun translateInternal(eventId: String, content: String) {
        fun publish(state: TranslationState) = synchronized(this) {
            states[eventId] = state
            observations.publish(eventId)
            _version.value++
        }

        synchronized(this) {
            val current = getState(eventId)
            if (current.status != TranslationStatus.IDLE && current.status != TranslationStatus.ERROR) return
            publish(TranslationState(status = TranslationStatus.IDENTIFYING_LANGUAGE))
        }

        val targetLanguage = interfacePrefs.getResolvedTranslationTargetLanguage()
        val targetDisplayName = displayName(targetLanguage)
        val engine = interfacePrefs.getTranslationEngine()

        scope.launch {
            try {
                when (engine) {
                    InterfacePreferences.TranslationEngine.DEEPL -> {
                        // DeepL detects the source language itself. This avoids requiring
                        // an on-device language model before a cloud translation request.
                        val apiKey = deepLKeyStore.getApiKey()?.takeIf { it.isNotBlank() }
                            ?: throw IllegalStateException(
                                appContext.getString(R.string.translation_deepl_key_missing)
                            )

                        publish(
                            TranslationState(
                                status = TranslationStatus.TRANSLATING,
                                targetLanguage = targetDisplayName
                            )
                        )
                        val result = deepLClient.translate(
                            apiKey = apiKey,
                            sourceText = content,
                            targetLanguage = targetLanguage
                        )
                        publish(
                            TranslationState(
                                status = TranslationStatus.DONE,
                                translatedText = result.text,
                                sourceLanguage = result.detectedSourceLanguage
                                    ?.takeIf { it.isNotBlank() }
                                    ?.let(::displayName)
                                    .orEmpty(),
                                targetLanguage = targetDisplayName
                            )
                        )
                    }

                    InterfacePreferences.TranslationEngine.LIBRETRANSLATE -> {
                        val document = TranslationTextProtector.protectDocument(
                            content,
                            preserveCustomEmojiShortcodes = true
                        )
                        if (document.texts.isEmpty() || document.languageIdentificationText.isBlank()) {
                            publish(
                                TranslationState(
                                    status = TranslationStatus.ERROR,
                                    errorMessage = "There is no text to translate."
                                )
                            )
                            return@launch
                        }

                        publish(
                            TranslationState(
                                status = TranslationStatus.TRANSLATING,
                                targetLanguage = targetDisplayName
                            )
                        )
                        val translatedLines = ArrayList<String>(document.texts.size)
                        var detectedLanguage: String? = null
                        for (line in document.texts) {
                            val result = libreTranslateClient.translate(
                                serverUrl = libreTranslateSettings.getServerUrl(),
                                apiKey = libreTranslateSettings.getApiKey(),
                                sourceText = line,
                                targetLanguage = targetLanguage
                            )
                            translatedLines += result.text
                            if (detectedLanguage == null) detectedLanguage = result.detectedSourceLanguage
                        }

                        if (detectedLanguage != null && sameLanguage(detectedLanguage, targetLanguage)) {
                            publish(
                                TranslationState(
                                    status = TranslationStatus.SAME_LANGUAGE,
                                    sourceLanguage = displayName(detectedLanguage),
                                    targetLanguage = targetDisplayName
                                )
                            )
                            return@launch
                        }

                        publish(
                            TranslationState(
                                status = TranslationStatus.DONE,
                                translatedText = document.restore(translatedLines),
                                sourceLanguage = detectedLanguage?.let(::displayName).orEmpty(),
                                targetLanguage = targetDisplayName
                            )
                        )
                    }
                }
            } catch (e: CancellationException) {
                publish(TranslationState())
                throw e
            } catch (e: Exception) {
                publish(
                    TranslationState(
                        status = TranslationStatus.ERROR,
                        errorMessage = e.message ?: "Translation failed"
                    )
                )
            }
        }
    }

    private fun sameLanguage(source: String, target: String): Boolean =
        source.substringBefore('-').equals(target.substringBefore('-'), ignoreCase = true)

    private fun displayName(languageTag: String): String =
        Locale.forLanguageTag(languageTag).displayLanguage
}
