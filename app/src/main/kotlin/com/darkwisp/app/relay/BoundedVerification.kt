package com.darkwisp.app.relay

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch

/** Equal payloads always use one worker, so verification is single-flight even across relays.
 * Queues and per-worker LRU caches are bounded; admission suspends rather than skipping checks.
 * Keys must be immutable and include every field being verified, including the signature. */
internal class BoundedVerification<K : Any>(
    scope: CoroutineScope,
    workerCount: Int = 4,
    queueCapacity: Int = 32,
    cacheSize: Int = 256,
    maxCacheWeightBytes: Long = Long.MAX_VALUE,
    cacheWeightOf: (K) -> Long = { 1L },
    verify: (K) -> Boolean
) {
    private data class Request<K>(val key: K, val result: CompletableDeferred<Boolean>)
    private data class CacheEntry(val valid: Boolean, val weightBytes: Long)

    init {
        require(workerCount > 0 && queueCapacity >= 0 && cacheSize > 0)
        require(maxCacheWeightBytes > 0)
    }

    private val queues = List(workerCount) {
        Channel<Request<K>>(queueCapacity).also { queue ->
            scope.launch(Dispatchers.Default) {
                val cache = LinkedHashMap<K, CacheEntry>(cacheSize, 0.75f, true)
                var cacheWeightBytes = 0L

                for (request in queue) {
                    val cached = cache[request.key]
                    val valid = cached?.valid ?: try {
                        verify(request.key)
                    } catch (e: CancellationException) {
                        request.result.cancel(e)
                        throw e
                    } catch (_: Throwable) {
                        false
                    }

                    if (cached == null) {
                        // A single large event should be verified normally, but must not
                        // pin its complete payload in the verifier's long-lived LRU cache.
                        val weight = try {
                            cacheWeightOf(request.key).takeIf { it > 0L }
                        } catch (_: Throwable) {
                            null
                        }
                        if (weight != null && weight <= maxCacheWeightBytes) {
                            // Make room before adding so weight arithmetic cannot overflow.
                            while (cache.isNotEmpty() &&
                                (cache.size >= cacheSize || cacheWeightBytes > maxCacheWeightBytes - weight)
                            ) {
                                val iterator = cache.entries.iterator()
                                val eldest = iterator.next()
                                cacheWeightBytes = (cacheWeightBytes - eldest.value.weightBytes).coerceAtLeast(0L)
                                iterator.remove()
                            }
                            cache[request.key] = CacheEntry(valid, weight)
                            cacheWeightBytes += weight
                        }
                    }

                    request.result.complete(valid)
                }
            }
        }
    }

    suspend fun verify(key: K): Boolean {
        val result = CompletableDeferred<Boolean>()
        queues[Math.floorMod(key.hashCode(), queues.size)].send(Request(key, result))
        return result.await()
    }
}
