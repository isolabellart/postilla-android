package com.darkwisp.app.repo

import android.content.Context
import android.os.Build
import com.darkwisp.app.R
import io.github.yinvoker.foxlet.Foxlet
import io.github.yinvoker.foxlet.LanguagePair
import io.github.yinvoker.foxlet.PreparePolicy
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

data class MozillaModelInfo(
    val supported: Boolean,
    val installed: Boolean,
    val requiredModelCount: Int,
    val installedModelCount: Int,
    val installedBytes: Long,
    val totalBytes: Long
)

/**
 * Local Firefox Translations provider backed by Bergamot. Text is never sent
 * over the network; only the official Mozilla model files are downloaded.
 */
class MozillaTranslationProvider(context: Context) {
    private val appContext = context.applicationContext

    companion object {
        // Foxlet enforces one native engine per process. Share it across the feed
        // repository and the standalone text-translation activity.
        private val clientMutex = Mutex()
        @Volatile private var sharedClient: Foxlet? = null
    }

    private suspend fun getClient(): Foxlet {
        check(Build.VERSION.SDK_INT >= 28) {
            appContext.getString(R.string.translation_mozilla_android_requirement)
        }
        sharedClient?.let { return it }
        clientMutex.lock()
        return try {
            sharedClient ?: Foxlet.create(appContext).also { sharedClient = it }
        } finally {
            clientMutex.unlock()
        }
    }

    private fun languageTag(code: String): String = when (code.lowercase()) {
        "zh" -> "zh-Hans"
        else -> code.lowercase()
    }

    private suspend fun requiredPairs(
        engine: Foxlet,
        source: String,
        target: String
    ): List<LanguagePair> {
        val from = languageTag(source)
        val to = languageTag(target)
        require(from.isNotBlank() && to.isNotBlank() && from != "system" && to != "system") {
            "Choose a source and target language."
        }
        require(from != to) { "Source and target languages are the same." }

        val direct = LanguagePair(from, to)
        if (engine.models.findBundled(direct) != null) return listOf(direct)

        // Mozilla's catalog uses English as the bridge for many language pairs.
        val first = LanguagePair(from, "en")
        val second = LanguagePair("en", to)
        if (engine.models.findBundled(first) != null && engine.models.findBundled(second) != null) {
            return listOf(first, second)
        }
        throw IllegalArgumentException(appContext.getString(R.string.translation_mozilla_pair_unsupported))
    }

    suspend fun modelInfo(source: String, target: String): MozillaModelInfo {
        val engine = getClient()
        val pairs = requiredPairs(engine, source, target)
        val descriptors = pairs.mapNotNull { engine.models.findBundled(it) }
        val installed = pairs.map { engine.models.findUsable(it) }
        return MozillaModelInfo(
            supported = descriptors.size == pairs.size,
            installed = installed.all { it != null },
            requiredModelCount = pairs.size,
            installedModelCount = installed.count { it != null },
            installedBytes = installed.filterNotNull().sumOf { it.sizeBytes },
            totalBytes = descriptors.sumOf { it.sizeBytes }
        )
    }

    suspend fun prepareModels(
        source: String,
        target: String,
        onProgress: () -> Unit = {}
    ): MozillaModelInfo {
        val engine = getClient()
        val pairs = requiredPairs(engine, source, target)
        pairs.forEach { pair ->
            engine.models.prepare(pair, PreparePolicy.LocalOrBundled) { progress ->
                if (progress.stage.name == "Downloading" || progress.stage.name == "Verifying") onProgress()
            }
        }
        return modelInfo(source, target)
    }

    suspend fun translate(
        texts: List<String>,
        source: String,
        target: String,
        onModelProgress: () -> Unit = {}
    ): List<String> {
        val engine = getClient()
        val pairs = requiredPairs(engine, source, target)
        val models = pairs.map { pair ->
            engine.models.prepare(pair, PreparePolicy.LocalOrBundled) { progress ->
                if (progress.stage.name == "Downloading" || progress.stage.name == "Verifying") onModelProgress()
            }
        }
        return if (models.size == 1) {
            engine.translator.translate(texts, models.first())
        } else {
            engine.translator.translatePivot(texts, models[0], models[1])
        }
    }

    suspend fun deleteModels(source: String, target: String): Long {
        val engine = getClient()
        val pairs = requiredPairs(engine, source, target)
        engine.translator.unloadModels()
        return pairs.sumOf { engine.models.deleteAll(it).freedBytes }
    }

    /** The process-wide native client is intentionally retained until process death. */
    suspend fun close() = Unit
}
