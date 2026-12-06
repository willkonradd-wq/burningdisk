package com.burningdisk.app.data

import java.io.File
import java.security.MessageDigest
import java.util.zip.CRC32

object Checksums {
    fun crc32(bytes: ByteArray): Long = CRC32().apply { update(bytes) }.value

    fun crc32Hex(value: Long): String = "%08X".format(value)

    fun sha1Hex(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-1").digest(bytes).joinToString("") { "%02x".format(it) }

    data class Result(val crc32: String, val sha1: String, val size: Long)

    fun of(file: File): Result {
        val crc = CRC32()
        val sha = MessageDigest.getInstance("SHA-1")
        val buf = ByteArray(1 shl 16)
        file.inputStream().use { input ->
            while (true) {
                val n = input.read(buf)
                if (n < 0) break
                crc.update(buf, 0, n)
                sha.update(buf, 0, n)
            }
        }
        return Result(
            crc32Hex(crc.value),
            sha.digest().joinToString("") { "%02x".format(it) },
            file.length(),
        )
    }
}

/**
 * CRC32s of the clean retail dumps that most Pokémon and Zelda hacks are
 * built on. Used only to label base ROMs; a miss just shows "Unknown".
 */
object KnownBases {
    private val byCrc = mapOf(
        "9F7FDD53" to "Pokémon Red (USA)",
        "D6DA8A1A" to "Pokémon Blue (USA)",
        "7D527D62" to "Pokémon Yellow (USA)",
        "6BDE3C3E" to "Pokémon Gold (USA)",
        "8AD48636" to "Pokémon Silver (USA)",
        "EE6F5188" to "Pokémon Crystal (USA) v1.0",
        "F0815EE7" to "Pokémon Ruby (USA) v1.0",
        "554DEDC4" to "Pokémon Sapphire (USA) v1.0",
        "DD88761C" to "Pokémon FireRed (USA) v1.0",
        "D69C96CC" to "Pokémon LeafGreen (USA) v1.0",
        "1F1C08FB" to "Pokémon Emerald (USA)",
        "777AAC2F" to "Zelda: A Link to the Past (USA)",
        "CD16C529" to "Zelda: Ocarina of Time (USA) v1.0",
    )

    /** No game names in the Play Store edition. */
    fun nameFor(crc32: String): String? =
        if (com.burningdisk.app.BuildConfig.STORE_EDITION) null else byCrc[crc32.uppercase()]
}
