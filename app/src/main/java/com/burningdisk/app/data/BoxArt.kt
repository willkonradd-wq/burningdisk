package com.burningdisk.app.data

import android.content.Context
import android.net.Uri
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLDecoder
import java.net.URLEncoder
import java.text.Normalizer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Finds box art on the free libretro thumbnails server
 * (thumbnails.libretro.com), which names covers after the standard
 * No-Intro / Redump game names. Each console's list of covers is downloaded
 * once and cached; games are matched by their words, so "Pokemon Emerald"
 * finds "Pokemon - Emerald Version (USA, Europe)". Hacks use their base
 * game's cover.
 */
class BoxArt private constructor(private val context: Context) {

    private val cacheDir = File(context.filesDir, "boxart_index").apply { mkdirs() }
    private val lock = Mutex()

    private fun folder(system: GameSystem) = when (system) {
        GameSystem.NES -> "Nintendo - Nintendo Entertainment System"
        GameSystem.SNES -> "Nintendo - Super Nintendo Entertainment System"
        GameSystem.GB -> "Nintendo - Game Boy"
        GameSystem.GBC -> "Nintendo - Game Boy Color"
        GameSystem.GBA -> "Nintendo - Game Boy Advance"
        GameSystem.N64 -> "Nintendo - Nintendo 64"
        GameSystem.NDS -> "Nintendo - Nintendo DS"
        GameSystem.PSX -> "Sony - PlayStation"
    }

    private fun enc(s: String) = URLEncoder.encode(s, "UTF-8").replace("+", "%20")

    private fun baseUrl(system: GameSystem) = "https://thumbnails.libretro.com/${enc(folder(system))}/Named_Boxarts/"

    private fun get(url: String): ByteArray {
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = 10_000
        c.readTimeout = 30_000
        c.setRequestProperty("User-Agent", "BurningDisk")
        try {
            if (c.responseCode != 200) throw IllegalStateException("HTTP ${c.responseCode}")
            return c.inputStream.use { it.readBytes() }
        } finally {
            c.disconnect()
        }
    }

    /** All cover names (without .png) for a console, cached for 30 days. */
    private suspend fun index(system: GameSystem): List<String> = lock.withLock {
        val file = File(cacheDir, "${system.name}.txt")
        val fresh = file.exists() && System.currentTimeMillis() - file.lastModified() < 30L * 24 * 3600 * 1000
        if (fresh) return@withLock file.readLines().filter { it.isNotBlank() }
        val html = String(get(baseUrl(system)))
        val names = Regex("""href="([^"?/][^"]*\.png)"""").findAll(html)
            .map { URLDecoder.decode(it.groupValues[1], "UTF-8").removeSuffix(".png") }
            .distinct()
            .toList()
        if (names.isNotEmpty()) file.writeText(names.joinToString("\n"))
        names
    }

    /**
     * Downloads and sets box art for [game] if it has none. Returns true when
     * a cover was found. Network or match failures just return false.
     */
    suspend fun fetchFor(game: Game, library: Library): Boolean = withContext(Dispatchers.IO) {
        if (game.coverPath != null || storeEdition) return@withContext false
        runCatching {
            val names = index(game.system)
            val title = if (game.isHack) game.baseGame ?: game.title else game.title
            val match = bestMatch(title, names) ?: return@runCatching false
            // The server replaces characters that can't be in file names with "_".
            val png = get(baseUrl(game.system) + enc(match.replace(Regex("""[&*/:`<>?\\|]"""), "_")) + ".png")
            val tmp = File(context.cacheDir, "cover_${game.id}.png").apply { writeBytes(png) }
            try {
                library.setCover(game.id, Uri.fromFile(tmp))
            } finally {
                tmp.delete()
            }
            true
        }.getOrDefault(false)
    }

    private val scope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + Dispatchers.IO)

    /** Looks up covers for newly added games without holding up the screen. */
    fun fetchInBackground(games: List<Game>, library: Library) {
        if (storeEdition || !SettingsStore.get(context).state.value.autoBoxArt || games.isEmpty()) return
        scope.launch { games.forEach { fetchFor(it, library) } }
    }

    /** Fetches covers for every game that has none. Returns how many were found. */
    suspend fun fetchAll(library: Library): Int {
        var found = 0
        for (g in library.data.value.games) if (fetchFor(g, library)) found++
        return found
    }

    companion object {
        @Volatile private var instance: BoxArt? = null

        fun get(context: Context): BoxArt =
            instance ?: synchronized(this) {
                instance ?: BoxArt(context.applicationContext).also { instance = it }
            }

        /** The best-matching cover name for [title], or null. */
        fun bestMatch(title: String, names: List<String>): String? {
            val query = words(title)
            if (query.isEmpty()) return null
            return names
                .map { it to words(it) }
                .filter { (_, w) -> w.containsAll(query) && w.size - query.size <= 3 }
                .minWithOrNull(compareBy<Pair<String, Set<String>>> { it.second.size - query.size }.thenBy { regionRank(it.first) }.thenBy { it.first.length })
                ?.first
        }

        /** Lower is better: retail USA covers first; alternates, demos, kiosks and hacks last. */
        private fun regionRank(name: String): Int {
            val region = when {
                "(USA" in name -> 0
                "(World" in name -> 1
                "(Europe" in name || "Europe)" in name -> 2
                "(Japan" in name -> 4
                else -> 3
            }
            val odd = listOf("(Alternate", "(Beta", "(Proto", "(Kiosk", "(Demo", "(Sample", "Hack", "(Debug", "(Rev")
                .count { it in name }
            return odd * 10 + region
        }

        /** Lowercase words without accents, regions, versions or filler punctuation. */
        fun words(s: String): Set<String> {
            val plain = Normalizer.normalize(s, Normalizer.Form.NFD).replace(Regex("\\p{M}+"), "")
            return plain.lowercase()
                .replace(Regex("""[(\[][^)\]]*[)\]]"""), " ")
                .replace("&", " and ")
                .replace(Regex("""\bv\d+(\.\d+)*\b"""), " ")
                .replace(Regex("[^a-z0-9]+"), " ")
                .split(' ')
                .filter { it.isNotBlank() }
                .toSet()
        }
    }
}
