package com.darkwisp.app.ui.component

import android.content.Context
import android.media.AudioManager
import android.media.MediaPlayer
import com.darkwisp.app.R

/**
 * One-shot sound for a confirmed outgoing Zap.
 *
 * It stays silent when Android is in silent/vibrate mode or the media stream
 * is muted. The player is released after completion or any playback error.
 */
object ZapSoundFeedback {
    @Synchronized
    fun play(context: Context) {
        val appContext = context.applicationContext
        val audioManager = appContext.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return
        if (audioManager.ringerMode != AudioManager.RINGER_MODE_NORMAL) return
        if (audioManager.getStreamVolume(AudioManager.STREAM_MUSIC) <= 0) return

        val player = runCatching {
            MediaPlayer.create(appContext, R.raw.zap_thunder)
        }.getOrNull() ?: return

        player.setOnCompletionListener { it.release() }
        player.setOnErrorListener { mediaPlayer, _, _ ->
            mediaPlayer.release()
            true
        }
        runCatching { player.start() }.onFailure { player.release() }
    }
}
