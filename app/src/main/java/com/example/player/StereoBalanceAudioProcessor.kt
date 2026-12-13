package com.example.player

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import java.nio.ByteBuffer
import kotlin.math.abs

/**
 * Real-time stereo Left/Right channel balance DSP processor for ExoPlayer's audio pipeline.
 * balance in [-1f, +1f]:
 * -1f = full left (right muted)
 *  0f = centered (unity gain on both channels)
 * +1f = full right (left muted)
 */
@OptIn(UnstableApi::class)
class StereoBalanceAudioProcessor : BaseAudioProcessor() {

    @Volatile
    private var balance: Float = 0f

    fun setBalance(value: Float) {
        balance = value.coerceIn(-1f, 1f)
    }

    override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
        val supportedEncoding = inputAudioFormat.encoding == C.ENCODING_PCM_16BIT ||
            inputAudioFormat.encoding == C.ENCODING_PCM_FLOAT
        if (!supportedEncoding || inputAudioFormat.channelCount != 2) {
            return AudioProcessor.AudioFormat.NOT_SET
        }
        return inputAudioFormat
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val currentBalance = balance
        val remaining = inputBuffer.remaining()
        if (remaining == 0) return

        val outputBuffer = replaceOutputBuffer(remaining)

        // Fast pass-through when centered
        if (abs(currentBalance) < 0.01f) {
            outputBuffer.put(inputBuffer)
            outputBuffer.flip()
            return
        }

        val leftGain = if (currentBalance > 0f) 1f - currentBalance else 1f
        val rightGain = if (currentBalance < 0f) 1f + currentBalance else 1f

        when (inputAudioFormat.encoding) {
            C.ENCODING_PCM_16BIT -> {
                while (inputBuffer.remaining() >= 4) {
                    val leftSample = inputBuffer.short
                    val rightSample = inputBuffer.short
                    val scaledLeft = (leftSample * leftGain).toInt()
                        .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
                    val scaledRight = (rightSample * rightGain).toInt()
                        .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
                    outputBuffer.putShort(scaledLeft)
                    outputBuffer.putShort(scaledRight)
                }
                while (inputBuffer.hasRemaining()) {
                    outputBuffer.put(inputBuffer.get())
                }
            }

            C.ENCODING_PCM_FLOAT -> {
                while (inputBuffer.remaining() >= 8) {
                    val leftSample = inputBuffer.float
                    val rightSample = inputBuffer.float
                    outputBuffer.putFloat((leftSample * leftGain).coerceIn(-1f, 1f))
                    outputBuffer.putFloat((rightSample * rightGain).coerceIn(-1f, 1f))
                }
                while (inputBuffer.hasRemaining()) {
                    outputBuffer.put(inputBuffer.get())
                }
            }

            else -> {
                outputBuffer.put(inputBuffer)
            }
        }

        outputBuffer.flip()
    }
}
