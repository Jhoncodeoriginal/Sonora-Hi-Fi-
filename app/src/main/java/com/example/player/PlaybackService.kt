package com.example.player

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.extractor.DefaultExtractorsFactory
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import com.example.MainActivity
import com.example.data.PreferencesRepository
import com.example.model.AudioDspSettings
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

/**
 * Singleton runtime bridge allowing the UI/ViewModel to push real-time DSP and crossfade
 * settings directly into the active PlaybackService instance without IPC lag.
 */
object PlaybackServiceBridge {
    @Volatile
    private var crossfadeEngine: CrossfadeAudioEngine? = null

    @Volatile
    private var latestSettings: AudioDspSettings = AudioDspSettings()

    fun attach(engine: CrossfadeAudioEngine) {
        crossfadeEngine = engine
        engine.applyDspSettings(latestSettings)
    }

    fun detach() {
        crossfadeEngine = null
    }

    fun updateDspSettings(settings: AudioDspSettings) {
        latestSettings = settings
        crossfadeEngine?.applyDspSettings(settings)
    }

    fun cancelCrossfade() {
        crossfadeEngine?.cancelActiveCrossfade()
    }
}

/**
 * Media3 MediaSessionService managing background audio playback, persistent notification,
 * lock screen controls, and physical headset / Bluetooth media buttons.
 */
class PlaybackService : MediaSessionService() {

    private var mediaSession: MediaSession? = null
    private var crossfadeEngine: CrossfadeAudioEngine? = null
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    @OptIn(UnstableApi::class)
    override fun onCreate() {
        super.onCreate()

        val primaryBalance = StereoBalanceAudioProcessor()
        val secondaryBalance = StereoBalanceAudioProcessor()
        val dspController = AudioDspController()

        val primaryPlayer = buildConfiguredExoPlayer(primaryBalance, handleAudioFocus = true)
        val secondaryPlayer = buildConfiguredExoPlayer(secondaryBalance, handleAudioFocus = false)

        val engine = CrossfadeAudioEngine(
            primaryPlayer = primaryPlayer,
            secondaryPlayer = secondaryPlayer,
            primaryBalanceProcessor = primaryBalance,
            secondaryBalanceProcessor = secondaryBalance,
            dspController = dspController
        )
        crossfadeEngine = engine
        PlaybackServiceBridge.attach(engine)

        // Observe persisted DSP settings immediately so EQ & crossfade apply even on background resumption
        val prefsRepo = PreferencesRepository(applicationContext)
        serviceScope.launch {
            prefsRepo.dspSettingsFlow.collectLatest { settings ->
                PlaybackServiceBridge.updateDspSettings(settings)
            }
        }

        val sessionActivityIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP
            },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        mediaSession = MediaSession.Builder(this, primaryPlayer)
            .setSessionActivity(sessionActivityIntent)
            .build()
    }

    @OptIn(UnstableApi::class)
    private fun buildConfiguredExoPlayer(
        balanceProcessor: StereoBalanceAudioProcessor,
        handleAudioFocus: Boolean
    ): ExoPlayer {
        val renderersFactory = object : DefaultRenderersFactory(this) {
            override fun buildAudioSink(
                context: Context,
                enableFloatOutput: Boolean,
                enableAudioTrackPlaybackParams: Boolean
            ): AudioSink {
                return DefaultAudioSink.Builder(context)
                    .setEnableFloatOutput(enableFloatOutput)
                    .setEnableAudioTrackPlaybackParams(enableAudioTrackPlaybackParams)
                    .setAudioProcessors(arrayOf(balanceProcessor))
                    .build()
            }
        }.setExtensionRendererMode(DefaultRenderersFactory.EXTENSION_RENDERER_MODE_PREFER)

        val extractorsFactory = DefaultExtractorsFactory()
            .setConstantBitrateSeekingEnabled(true)

        val audioAttributes = AudioAttributes.Builder()
            .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
            .setUsage(C.USAGE_MEDIA)
            .build()

        return ExoPlayer.Builder(this, renderersFactory)
            .setMediaSourceFactory(DefaultMediaSourceFactory(this, extractorsFactory))
            .setAudioAttributes(audioAttributes, handleAudioFocus)
            .setHandleAudioBecomingNoisy(handleAudioFocus)
            .setWakeMode(C.WAKE_MODE_LOCAL)
            .build()
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? {
        return mediaSession
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        val player = mediaSession?.player
        if (player == null || !player.playWhenReady || player.mediaItemCount == 0) {
            stopSelf()
        }
    }

    override fun onDestroy() {
        PlaybackServiceBridge.detach()
        serviceScope.cancel()
        crossfadeEngine?.release()
        crossfadeEngine = null
        mediaSession?.run {
            player.release()
            release()
            mediaSession = null
        }
        super.onDestroy()
    }
}
