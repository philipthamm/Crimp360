package com.philipthamm.crimp360

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin

internal class Cues {
    private var short: AudioTrack? = null
    private var long: AudioTrack? = null

    fun play(seconds: Int) {
        runCatching {
            val cue = if (seconds == 0) long ?: tone(ZERO_CUE_MILLIS, 523.25).also { long = it }
                else short ?: tone(500, 659.25).also { short = it }
            cue.stop()
            cue.reloadStaticData()
            cue.play()
        }
    }

    fun stop() {
        listOfNotNull(short, long).forEach { runCatching { it.stop() } }
    }

    fun release() {
        listOfNotNull(short, long).forEach(AudioTrack::release)
        short = null
        long = null
    }

    private fun tone(millis: Int, pitch: Double): AudioTrack {
        val sampleRate = 24000
        val samples = ShortArray(sampleRate * millis / 1000) { i ->
            val t = i.toDouble() / sampleRate
            val progress = t / (millis / 1000.0)
            val envelope = minOf(1.0, progress * 18, (1 - progress) * 7) * exp(-2.2 * progress)
            val wave = sin(2 * PI * pitch * t) + 0.16 * sin(4 * PI * pitch * t)
            (wave * envelope * 9200).toInt().toShort()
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
