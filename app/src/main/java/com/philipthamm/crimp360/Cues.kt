package com.philipthamm.crimp360

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.os.Handler
import android.os.HandlerThread
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

internal class Cues {
    private val worker = HandlerThread("Workout audio").apply { start() }
    private val audio = Handler(worker.looper)
    private var short: AudioTrack? = null
    private var long: AudioTrack? = null

    fun prepare() {
        audio.post {
            runCatching { track(3) }
            runCatching { track(0) }
        }
    }

    fun play(seconds: Int) {
        audio.post {
            runCatching {
                val cue = track(seconds)
                cue.stop()
                cue.reloadStaticData()
                cue.play()
            }
        }
    }

    fun stop() {
        audio.removeCallbacksAndMessages(null)
        audio.post { listOfNotNull(short, long).forEach { runCatching { it.stop() } } }
    }

    fun release() {
        audio.removeCallbacksAndMessages(null)
        audio.post {
            listOfNotNull(short, long).forEach(AudioTrack::release)
            worker.quitSafely()
        }
    }

    // Separate tracks let the zero cue finish while the next phase plays a short cue.
    private fun track(seconds: Int): AudioTrack =
        if (seconds == 0) long ?: tone(1000, 523.25).also { long = it }
        else short ?: tone(500, 659.25).also { short = it }

    private fun tone(millis: Int, pitch: Double): AudioTrack {
        val sampleRate = 24000
        val sampleCount = sampleRate * millis / 1000
        val attackSamples = sampleRate * 35 / 1000
        val samples = ShortArray(sampleCount) { i ->
            val t = i.toDouble() / sampleRate
            val envelope = if (i < attackSamples) {
                (1 - cos(PI * i / attackSamples)) / 2
            } else {
                val fade = (i - attackSamples).toDouble() / (sampleCount - 1 - attackSamples)
                (1 + cos(PI * fade)) / 2
            }
            val wave = sin(2 * PI * pitch * t) + 0.16 * sin(4 * PI * pitch * t)
            (wave * envelope * 7600).toInt().toShort()
        }
        return AudioTrack.Builder().setAudioAttributes(AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build())
            .setAudioFormat(AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                .setSampleRate(sampleRate).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
            .setTransferMode(AudioTrack.MODE_STATIC).setBufferSizeInBytes(samples.size * 2).build().apply {
                write(samples, 0, samples.size)
            }
    }
}
