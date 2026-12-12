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
    private enum class Tone(val millis: Int, val pitch: Double, val notes: Int = 1) {
        SHORT(500, 440.0), ZERO(1000, 554.37), MIDPOINT(110, 783.99, notes = 3)
    }

    private val worker = HandlerThread("Workout audio").apply { start() }
    private val audio = Handler(worker.looper)
    // Keep the zero cue's fade independent of the next interval's countdown.
    private val tracks = mutableMapOf<Tone, AudioTrack>()

    fun prepare() {
        audio.post {
            Tone.entries.forEach { runCatching { track(it) } }
        }
    }

    fun play(seconds: Int) = play(if (seconds == 0) Tone.ZERO else Tone.SHORT)

    fun playMidpoint() = play(Tone.MIDPOINT)

    private fun play(tone: Tone) {
        audio.post {
            if (tone != Tone.MIDPOINT) tracks[Tone.MIDPOINT]?.let { runCatching { it.stop() } }
            runCatching {
                val cue = track(tone)
                cue.stop()
                cue.reloadStaticData()
                cue.play()
            }
        }
    }

    fun stop() {
        audio.removeCallbacksAndMessages(null)
        audio.post { tracks.values.forEach { runCatching { it.stop() } } }
    }

    fun release() {
        audio.removeCallbacksAndMessages(null)
        audio.post {
            tracks.values.forEach(AudioTrack::release)
            worker.quitSafely()
        }
    }

    private fun track(tone: Tone): AudioTrack = tracks.getOrPut(tone) {
        val sampleRate = 24000
        val noteSamples = sampleRate * tone.millis / 1000
        val gapSamples = sampleRate * 45 / 1000
        val attackSamples = sampleRate * minOf(55, tone.millis / 4) / 1000
        val samples = ShortArray(noteSamples * tone.notes + gapSamples * (tone.notes - 1)) { sample ->
            val i = sample % (noteSamples + gapSamples)
            if (i >= noteSamples) return@ShortArray 0
            val envelope = if (i < attackSamples) {
                (1 - cos(PI * i / attackSamples)) / 2
            } else {
                val fade = (i - attackSamples).toDouble() / (noteSamples - 1 - attackSamples)
                (1 + cos(PI * fade)) / 2
            }
            val angle = 2 * PI * tone.pitch * i / sampleRate
            val wave = sin(angle) + 0.26 * sin(2 * angle) + 0.12 * sin(3 * angle) + 0.04 * sin(4 * angle)
            (wave * envelope * 6300).toInt().toShort()
        }
        AudioTrack.Builder().setAudioAttributes(AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build())
            .setAudioFormat(AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                .setSampleRate(sampleRate).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
            .setTransferMode(AudioTrack.MODE_STATIC).setBufferSizeInBytes(samples.size * 2).build().apply {
                write(samples, 0, samples.size)
            }
    }
}
