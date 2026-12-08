package com.darkwisp.app.repo

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.darkwisp.app.relay.ConnectivityFlow

/**
 * Background retry for pending Blossom replicas.
 * WorkManager input contains account identity and preference namespace only;
 * no private key or signed authorization token is persisted.
 */
class BlossomMirrorWorker(
    appContext: Context,
    workerParams: WorkerParameters
) : CoroutineWorker(appContext, workerParams) {

    override suspend fun doWork(): Result {
        val pubkey = inputData.getString(KEY_PUBKEY)
            ?.takeIf { it.matches(Regex("^[0-9a-fA-F]{64}$")) }
            ?: return Result.failure()
        val prefsName = inputData.getString(KEY_PREFS_NAME)
            ?.takeIf { it.startsWith("wisp_prefs") }

        val keyRepository = KeyRepository(applicationContext)
        if (!ConnectivityFlow.isWifiConnected(applicationContext)) return Result.retry()
        if (keyRepository.getPubkeyHex() != pubkey || keyRepository.getKeypair() == null) {
            // A remote signer cannot safely be invoked by a background worker.
            // Keep the queue for an explicit in-app retry.
            return Result.success()
        }

        val repository = BlossomRepository(applicationContext, pubkey, prefsName)
        return try {
            val stillPending = repository.retryPendingMirrorsForWorker(pubkey)
            if (stillPending && runAttemptCount < MAX_ATTEMPTS) Result.retry()
            else Result.success()
        } catch (cancelled: kotlinx.coroutines.CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            if (runAttemptCount < MAX_ATTEMPTS) Result.retry() else Result.failure()
        }
    }

    companion object {
        const val KEY_PUBKEY = "pubkey"
        const val KEY_PREFS_NAME = "prefs_name"
        private const val MAX_ATTEMPTS = 8
    }
}
