package com.partsez.flappykotlin

import android.content.Context
import android.media.MediaPlayer

/** Arka fon sazy: assets/bg.mp3, hiç wagt gutarman aýlanyp çalýar. */
class MusicFx(private val context: Context) {

    @Volatile
    var enabled = true

    private var player: MediaPlayer? = null

    fun start() {
        if (!enabled) return
        try {
            if (player == null) {
                val fd = context.assets.openFd("bg.mp3")
                val p = MediaPlayer()
                p.setDataSource(fd.fileDescriptor, fd.startOffset, fd.length)
                fd.close()
                p.isLooping = true
                p.setVolume(0.6f, 0.6f)
                p.prepare()
                player = p
            }
            player?.start()
        } catch (e: Exception) {
        }
    }

    fun pause() {
        try {
            if (player?.isPlaying == true) player?.pause()
        } catch (e: Exception) {
        }
    }

    fun release() {
        try {
            player?.release()
        } catch (e: Exception) {
        }
        player = null
    }
}
