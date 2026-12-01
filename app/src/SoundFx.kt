package com.partsez.flappykotlin

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import java.util.Random
import kotlin.math.PI
import kotlin.math.sin

/** Ähli sesler kod arkaly döredilýär – hiç hili faýl ýa-da internet gerek däl. */
class SoundFx {

    @Volatile
    var enabled = true

    private val rate = 22050
    private var flapT: AudioTrack? = null
    private var pointT: AudioTrack? = null
    private var hitT: AudioTrack? = null

    init {
        try {
            flapT = track(sweep(380f, 820f, 110, 0.30f))
            pointT = track(concat(sweep(988f, 988f, 70, 0.28f), sweep(1319f, 1319f, 140, 0.28f)))
            hitT = track(concat(noise(120, 0.35f), sweep(220f, 50f, 260, 0.35f)))
        } catch (e: Exception) {
            // ses döredilmese oýun sesiz dowam eder
        }
    }

    fun flap() = play(flapT)
    fun point() = play(pointT)
    fun hit() = play(hitT)

    fun release() {
        try {
            flapT?.release()
            pointT?.release()
            hitT?.release()
        } catch (e: Exception) {
        }
        flapT = null
        pointT = null
        hitT = null
    }

    private fun play(t: AudioTrack?) {
        if (!enabled || t == null) return
        try {
            t.stop()
            t.reloadStaticData()
            t.play()
        } catch (e: Exception) {
        }
    }

    private fun track(data: ShortArray): AudioTrack {
        val t = AudioTrack.Builder()
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_GAME)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build()
            )
            .setAudioFormat(
                AudioFormat.Builder()
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setSampleRate(rate)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                    .build()
            )
            .setBufferSizeInBytes(data.size * 2)
            .setTransferMode(AudioTrack.MODE_STATIC)
            .build()
        t.write(data, 0, data.size)
        return t
    }

    private fun sweep(f0: Float, f1: Float, ms: Int, vol: Float): ShortArray {
        val n = rate * ms / 1000
        val out = ShortArray(n)
        var phase = 0.0
        for (i in 0 until n) {
            val t = i.toFloat() / n
            val f = f0 + (f1 - f0) * t
            phase += 2.0 * PI * f / rate
            val s = if (sin(phase) >= 0.0) 1f else -1f
            out[i] = (s * (1f - t) * vol * Short.MAX_VALUE).toInt().toShort()
        }
        return out
    }

    private fun noise(ms: Int, vol: Float): ShortArray {
        val n = rate * ms / 1000
        val rnd = Random(5)
        val out = ShortArray(n)
        for (i in 0 until n) {
            val t = i.toFloat() / n
            out[i] = ((rnd.nextFloat() * 2f - 1f) * (1f - t) * vol * Short.MAX_VALUE).toInt().toShort()
        }
        return out
    }

    private fun concat(vararg parts: ShortArray): ShortArray {
        val out = ShortArray(parts.sumOf { it.size })
        var o = 0
        for (p in parts) {
            System.arraycopy(p, 0, out, o, p.size)
            o += p.size
        }
        return out
    }
}
