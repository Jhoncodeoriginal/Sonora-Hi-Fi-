package com.example.player

import android.media.audiofx.BassBoost
import android.media.audiofx.DynamicsProcessing
import android.media.audiofx.Equalizer
import android.media.audiofx.Virtualizer
import android.os.Build
import android.util.Log
import com.example.model.AudioDspSettings
import com.example.model.EqConstants
import kotlin.math.roundToInt

/**
 * Hardware/Android AudioFX DSP controller supporting:
 * - True 10-band Equalizer via DynamicsProcessing (API 28+) with automatic Equalizer fallback (API 24..27)
 * - Bass Boost (0..1000)
 * - Spatial Virtualizer (0..1000)
 */
class AudioDspController {

    private var currentSessionId: Int = -1
    private var dynamicsProcessing: DynamicsProcessing? = null
    private var legacyEqualizer: Equalizer? = null
    private var bassBoost: BassBoost? = null
    private var virtualizer: Virtualizer? = null
    private var lastSettings: AudioDspSettings = AudioDspSettings()

    @Synchronized
    fun attachToSession(audioSessionId: Int) {
        if (audioSessionId <= 0 || audioSessionId == currentSessionId) {
            return
        }
        releaseEffects()
        currentSessionId = audioSessionId

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            initDynamicsProcessing(audioSessionId)
        } else {
            initLegacyEqualizer(audioSessionId)
        }

        initBassBoost(audioSessionId)
        initVirtualizer(audioSessionId)
        applySettings(lastSettings)
    }

    @Synchronized
    fun applySettings(settings: AudioDspSettings) {
        lastSettings = settings

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P && dynamicsProcessing != null) {
            applyDynamicsEq(settings)
        } else {
            applyLegacyEq(settings)
        }

        runCatching {
            bassBoost?.let { bb ->
                val strength = settings.bassBoostStrength.coerceIn(0, 1000).toShort()
                bb.enabled = strength > 0
                if (bb.strengthSupported) {
                    bb.setStrength(strength)
                }
            }
        }.onFailure { Log.w(TAG, "Failed to update BassBoost", it) }

        runCatching {
            virtualizer?.let { virt ->
                val strength = settings.virtualizerStrength.coerceIn(0, 1000).toShort()
                virt.enabled = strength > 0
                if (virt.strengthSupported) {
                    virt.setStrength(strength)
                }
            }
        }.onFailure { Log.w(TAG, "Failed to update Virtualizer", it) }
    }

    private fun initDynamicsProcessing(sessionId: Int) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) return
        runCatching {
            val config = DynamicsProcessing.Config.Builder(
                DynamicsProcessing.VARIANT_FAVOR_FREQUENCY_RESOLUTION,
                2,
                true,
                10,
                false,
                0,
                false,
                0,
                true
            ).build()

            val dp = DynamicsProcessing(0, sessionId, config)
            val eq = DynamicsProcessing.Eq(true, true, 10)
            // Configure 10-band cutoff upper bounds around standard octave centers
            val cutoffFrequencies = floatArrayOf(
                44f, 88f, 177f, 355f, 710f, 1420f, 2840f, 5680f, 11360f, 20000f
            )
            for (i in 0 until 10) {
                eq.setBand(i, DynamicsProcessing.EqBand(true, cutoffFrequencies[i], 0f))
            }
            dp.setPreEqAllChannelsTo(eq)
            dp.enabled = true
            dynamicsProcessing = dp
        }.onFailure {
            Log.w(TAG, "DynamicsProcessing unavailable, falling back to legacy Equalizer", it)
            initLegacyEqualizer(sessionId)
        }
    }

    private fun initLegacyEqualizer(sessionId: Int) {
        runCatching {
            legacyEqualizer = Equalizer(0, sessionId).apply {
                enabled = true
            }
        }.onFailure { Log.w(TAG, "Legacy Equalizer unavailable", it) }
    }

    private fun initBassBoost(sessionId: Int) {
        runCatching {
            bassBoost = BassBoost(0, sessionId).apply {
                enabled = false
            }
        }.onFailure { Log.w(TAG, "BassBoost unavailable", it) }
    }

    private fun initVirtualizer(sessionId: Int) {
        runCatching {
            virtualizer = Virtualizer(0, sessionId).apply {
                enabled = false
            }
        }.onFailure { Log.w(TAG, "Virtualizer unavailable", it) }
    }

    private fun applyDynamicsEq(settings: AudioDspSettings) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) return
        val dp = dynamicsProcessing ?: return
        runCatching {
            dp.enabled = settings.equalizerEnabled
            val cutoffFrequencies = floatArrayOf(
                44f, 88f, 177f, 355f, 710f, 1420f, 2840f, 5680f, 11360f, 20000f
            )
            val eq = DynamicsProcessing.Eq(true, settings.equalizerEnabled, 10)
            for (i in 0 until 10) {
                val gainDb = settings.bandLevelsDb.getOrElse(i) { 0f }.coerceIn(-12f, 12f)
                eq.setBand(i, DynamicsProcessing.EqBand(true, cutoffFrequencies[i], gainDb))
            }
            dp.setPreEqAllChannelsTo(eq)
        }.onFailure { Log.w(TAG, "Failed to apply 10-band DynamicsProcessing EQ", it) }
    }

    private fun applyLegacyEq(settings: AudioDspSettings) {
        val eq = legacyEqualizer ?: return
        runCatching {
            eq.enabled = settings.equalizerEnabled
            val numBands = eq.numberOfBands.toInt().coerceAtLeast(1)
            val range = eq.bandLevelRange
            val minMb = range[0].toInt()
            val maxMb = range[1].toInt()

            for (band in 0 until numBands) {
                val centerHz = eq.getCenterFreq(band.toShort()) / 1000
                val closestUiIndex = EqConstants.BAND_FREQUENCIES_HZ.indices.minByOrNull { idx ->
                    kotlin.math.abs(EqConstants.BAND_FREQUENCIES_HZ[idx] - centerHz)
                } ?: 0
                val gainDb = settings.bandLevelsDb.getOrElse(closestUiIndex) { 0f }
                val millibels = (gainDb * 100f).roundToInt().coerceIn(minMb, maxMb).toShort()
                eq.setBandLevel(band.toShort(), millibels)
            }
        }.onFailure { Log.w(TAG, "Failed to apply legacy Equalizer", it) }
    }

    @Synchronized
    fun releaseEffects() {
        runCatching { dynamicsProcessing?.release() }
        runCatching { legacyEqualizer?.release() }
        runCatching { bassBoost?.release() }
        runCatching { virtualizer?.release() }
        dynamicsProcessing = null
        legacyEqualizer = null
        bassBoost = null
        virtualizer = null
        currentSessionId = -1
    }

    companion object {
        private const val TAG = "AudioDspController"
    }
}
