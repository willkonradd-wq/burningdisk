package com.burningdisk.app.data

import android.content.Context
import android.media.AudioAttributes
import android.media.SoundPool
import java.io.File
import java.io.RandomAccessFile
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin

/**
 * Soft PS4-style menu sounds, synthesised on first use (no audio files to
 * ship). Played only when "Menu sounds" is on, at the menu volume setting.
 */
class UiSounds private constructor(context: Context) {

    enum class Sound { MOVE, CONFIRM, BACK }

    private val pool = SoundPool.Builder()
        .setMaxStreams(4)
        .setAudioAttributes(
            AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build(),
        )
        .build()
    private val ids = mutableMapOf<Sound, Int>()
    private val settings = SettingsStore.get(context)

    init {
        val dir = File(context.cacheDir, "ui_sounds").apply { mkdirs() }
        ids[Sound.MOVE] = pool.load(wav(File(dir, "move.wav"), tone(listOf(1760.0 to 0.035), decay = 90.0, level = 0.35)).path, 1)
        ids[Sound.CONFIRM] = pool.load(wav(File(dir, "confirm.wav"), tone(listOf(880.0 to 0.06, 1320.0 to 0.12), decay = 22.0, level = 0.45)).path, 1)
        ids[Sound.BACK] = pool.load(wav(File(dir, "back.wav"), tone(listOf(990.0 to 0.05, 660.0 to 0.09), decay = 30.0, level = 0.4)).path, 1)
    }

    fun play(sound: Sound) {
        val s = settings.state.value
        if (!s.menuSounds || s.menuVolume <= 0f) return
        ids[sound]?.let { pool.play(it, s.menuVolume, s.menuVolume, 1, 0, 1f) }
    }

    /** A chime: each (frequency, seconds) note in turn, with an exponential fade. */
    private fun tone(notes: List<Pair<Double, Double>>, decay: Double, level: Double): ShortArray {
        val rate = 44_100
        val out = ArrayList<Short>()
        for ((freq, secs) in notes) {
            val n = (rate * secs).toInt()
            for (i in 0 until n) {
                val t = i.toDouble() / rate
                val attack = minOf(1.0, i / (rate * 0.003)) // 3 ms fade-in avoids clicks
                val env = attack * exp(-decay * t)
                // A sine plus a quiet octave for a glassy tone.
                val v = (sin(2 * PI * freq * t) + 0.25 * sin(4 * PI * freq * t)) / 1.25
                out += (v * env * level * Short.MAX_VALUE).toInt().toShort()
            }
        }
        return out.toShortArray()
    }

    private fun wav(file: File, pcm: ShortArray): File {
        if (file.exists()) return file
        RandomAccessFile(file, "rw").use { f ->
            f.setLength(0)
            fun le32(v: Int) = f.write(byteArrayOf(v.toByte(), (v shr 8).toByte(), (v shr 16).toByte(), (v shr 24).toByte()))
            fun le16(v: Int) = f.write(byteArrayOf(v.toByte(), (v shr 8).toByte()))
            val dataBytes = pcm.size * 2
            f.write("RIFF".toByteArray()); le32(36 + dataBytes); f.write("WAVE".toByteArray())
            f.write("fmt ".toByteArray()); le32(16); le16(1); le16(1); le32(44_100); le32(44_100 * 2); le16(2); le16(16)
            f.write("data".toByteArray()); le32(dataBytes)
            val bytes = ByteArray(dataBytes)
            pcm.forEachIndexed { i, v -> bytes[2 * i] = v.toInt().toByte(); bytes[2 * i + 1] = (v.toInt() shr 8).toByte() }
            f.write(bytes)
        }
        return file
    }

    companion object {
        @Volatile private var instance: UiSounds? = null

        fun get(context: Context): UiSounds =
            instance ?: synchronized(this) {
                instance ?: UiSounds(context.applicationContext).also { instance = it }
            }
    }
}
