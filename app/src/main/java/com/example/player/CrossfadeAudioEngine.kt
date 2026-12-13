package com.example.player

import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import com.example.model.AudioDspSettings
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * Dual-deck Media3 ExoPlayer coordinator:
 * - Pure gapless playback natively via primaryPlayer's queue when crossfadeSeconds == 0.
 * - Equal-power crossfade (1..12s) blending primary & secondary ExoPlayers smoothly, then
 *   seamlessly handing off to primaryPlayer so MediaSession notifications & controls stay unified.
 */
class CrossfadeAudioEngine(
    val primaryPlayer: ExoPlayer,
    private val secondaryPlayer: ExoPlayer,
    private val primaryBalanceProcessor: StereoBalanceAudioProcessor,
    private val secondaryBalanceProcessor: StereoBalanceAudioProcessor,
    private val dspController: AudioDspController
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var monitorJob: Job? = null
    private var fadeJob: Job? = null

    @Volatile
    private var crossfadeSeconds: Int = 0

    @Volatile
    private var isCrossfading: Boolean = false

    private val playerListener = object : Player.Listener {
        override fun onAudioSessionIdChanged(audioSessionId: Int) {
            if (audioSessionId > 0) {
                dspController.attachToSession(audioSessionId)
            }
        }

        override fun onIsPlayingChanged(isPlaying: Boolean) {
            if (isPlaying) {
                val sid = primaryPlayer.audioSessionId
                if (sid > 0) dspController.attachToSession(sid)
                ensureMonitorRunning()
            } else if (!isCrossfading && secondaryPlayer.isPlaying) {
                secondaryPlayer.pause()
            }
        }
    }

    init {
        primaryPlayer.addListener(playerListener)
        val initialSid = primaryPlayer.audioSessionId
        if (initialSid > 0) {
            dspController.attachToSession(initialSid)
        }
    }

    fun applyDspSettings(settings: AudioDspSettings) {
        crossfadeSeconds = settings.crossfadeSeconds.coerceIn(0, 12)
        primaryBalanceProcessor.setBalance(settings.channelBalance)
        secondaryBalanceProcessor.setBalance(settings.channelBalance)
        dspController.applySettings(settings)

        if (crossfadeSeconds == 0) {
            cancelActiveCrossfade()
        } else if (primaryPlayer.isPlaying) {
            ensureMonitorRunning()
        }
    }

    fun cancelActiveCrossfade() {
        fadeJob?.cancel()
        fadeJob = null
        isCrossfading = false
        secondaryPlayer.stop()
        secondaryPlayer.clearMediaItems()
        primaryPlayer.volume = 1f
    }

    private fun ensureMonitorRunning() {
        if (monitorJob?.isActive == true) return
        monitorJob = scope.launch {
            while (isActive) {
                delay(200L)
                val fadeSec = crossfadeSeconds
                if (fadeSec <= 0 || isCrossfading || !primaryPlayer.isPlaying) continue
                if (primaryPlayer.repeatMode == Player.REPEAT_MODE_ONE) continue

                val duration = primaryPlayer.duration
                val position = primaryPlayer.currentPosition
                if (duration <= 0L || position < 0L) continue

                val fadeMs = fadeSec * 1000L
                val remainingMs = duration - position

                if (remainingMs in 350L..fadeMs && primaryPlayer.hasNextMediaItem()) {
                    val nextIndex = primaryPlayer.nextMediaItemIndex
                    if (nextIndex in 0 until primaryPlayer.mediaItemCount) {
                        val nextItem = primaryPlayer.getMediaItemAt(nextIndex)
                        startEqualPowerCrossfade(nextItem, nextIndex, remainingMs.coerceAtMost(fadeMs))
                    }
                }
            }
        }
    }

    private fun startEqualPowerCrossfade(nextItem: MediaItem, nextIndex: Int, fadeDurationMs: Long) {
        isCrossfading = true
        fadeJob?.cancel()

        secondaryPlayer.stop()
        secondaryPlayer.setMediaItem(nextItem)
        secondaryPlayer.volume = 0f
        secondaryPlayer.prepare()
        secondaryPlayer.play()

        fadeJob = scope.launch {
            try {
                val steps = 32
                val stepDelay = (fadeDurationMs / steps).coerceAtLeast(25L)
                for (step in 1..steps) {
                    if (!primaryPlayer.isPlaying) {
                        secondaryPlayer.pause()
                        primaryPlayer.volume = 1f
                        isCrossfading = false
                        return@launch
                    }
                    val t = step / steps.toFloat()
                    // Equal-power crossfade curve
                    primaryPlayer.volume = cos(t * (PI / 2.0)).toFloat().coerceIn(0f, 1f)
                    secondaryPlayer.volume = sin(t * (PI / 2.0)).toFloat().coerceIn(0f, 1f)
                    delay(stepDelay)
                }

                // Hand off cleanly to primaryPlayer at exact secondary playback position
                val handoffPositionMs = secondaryPlayer.currentPosition.coerceAtLeast(0L)
                primaryPlayer.seekTo(nextIndex, handoffPositionMs)
                primaryPlayer.volume = 1f
                if (!primaryPlayer.isPlaying) {
                    primaryPlayer.play()
                }
                secondaryPlayer.stop()
                secondaryPlayer.clearMediaItems()
            } finally {
                primaryPlayer.volume = 1f
                isCrossfading = false
            }
        }
    }

    fun release() {
        cancelActiveCrossfade()
        monitorJob?.cancel()
        primaryPlayer.removeListener(playerListener)
        dspController.releaseEffects()
        secondaryPlayer.release()
        scope.cancel()
    }
}
