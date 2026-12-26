package com.burningdisk.app.players

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.view.KeyEvent
import com.burningdisk.app.data.PadStyle
import com.swordfish.libretrodroid.GLRetroView
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import org.json.JSONObject
import java.net.Inet4Address
import java.net.NetworkInterface
import java.security.SecureRandom

/** Where a remote player's input goes; [port] 0 is Player 1. */
interface PlayerInput {
    fun key(port: Int, keyCode: Int, pressed: Boolean)
    fun motion(port: Int, source: Int, x: Float, y: Float)
}

data class RemotePlayer(
    val id: String,
    val name: String,
    val slot: Int,
    val connected: Boolean,
    /** One-way delay from their phone to this one, measured every few seconds. */
    val lagMs: Int? = null,
)

/** A network friends can join to reach this phone: its Wi-Fi or its own hotspot. */
data class JoinNetwork(val label: String, val address: String)
data class JoinRequest(val id: String, val name: String)

/**
 * Friends' phones as controllers: they open a page served by this phone and
 * send button states over the Wi-Fi. Player 1 is always the host's own
 * touch controls; friends take the next free slots once the host allows them.
 */
class PlayerHub(
    private val context: Context,
    private val style: PadStyle,
    private val gameTitle: String,
    private val input: PlayerInput,
) {
    private val page = context.assets.open("pad/index.html").use { it.readBytes() }

    /** How many players the game's console supports here (Player 1 included). */
    val maxPlayers = when (style) {
        PadStyle.N64 -> 4
        PadStyle.NES, PadStyle.SNES, PadStyle.PSX -> 2
        PadStyle.GB, PadStyle.GBA, PadStyle.NDS -> 1
    }

    private val _players = MutableStateFlow<List<RemotePlayer>>(emptyList())
    val players: StateFlow<List<RemotePlayer>> = _players.asStateFlow()
    private val _requests = MutableStateFlow<List<JoinRequest>>(emptyList())
    val requests: StateFlow<List<JoinRequest>> = _requests.asStateFlow()
    private val _joinUrl = MutableStateFlow<String?>(null)
    val joinUrl: StateFlow<String?> = _joinUrl.asStateFlow()
    private val _networks = MutableStateFlow<List<JoinNetwork>>(emptyList())
    val networks: StateFlow<List<JoinNetwork>> = _networks.asStateFlow()
    private val _network = MutableStateFlow<JoinNetwork?>(null)
    val network: StateFlow<JoinNetwork?> = _network.asStateFlow()
    private var token = ""
    private val _problem = MutableStateFlow<String?>(null)
    val problem: StateFlow<String?> = _problem.asStateFlow()

    private var server: PlayerServer? = null
    private val conns = mutableMapOf<String, WebSocketConn>()          // player id -> live page
    private val pending = mutableMapOf<String, WebSocketConn>()        // waiting for Allow
    private val held = mutableMapOf<String, IntArray>()                // last mask + 4 axes per player
    private val lock = Any()

    val inviting: Boolean get() = server != null

    fun start() {
        if (server != null || maxPlayers < 2) return
        token = randomToken()
        refreshNetworks()
        if (_networks.value.isEmpty()) {
            _problem.value = "Connect to Wi-Fi or turn on your hotspot so friends' phones can reach yours."
            return
        }
        val s = PlayerServer(page, token, ::onSocket)
        runCatching { s.start() }.onFailure {
            _problem.value = "Couldn't open the controller page: ${it.message}"
            return
        }
        server = s
        _problem.value = null
        updateUrl()
    }

    /** Look again for Wi-Fi and hotspot (they can be switched on while inviting). */
    fun refreshNetworks() {
        val found = joinNetworks(context)
        _networks.value = found
        val current = _network.value
        // Keep the user's pick if it's still there; otherwise prefer the hotspot,
        // since many TV and guest networks stop phones from reaching each other.
        _network.value = found.firstOrNull { it.address == current?.address }
            ?: found.firstOrNull { it.label == HOTSPOT } ?: found.firstOrNull()
        updateUrl()
    }

    fun useNetwork(n: JoinNetwork) {
        _network.value = n
        updateUrl()
    }

    private fun updateUrl() {
        val s = server ?: return
        val n = _network.value ?: return
        _joinUrl.value = "http://${n.address}:${s.port}/?k=$token"
    }

    fun stop() {
        server?.stop()
        server = null
        _joinUrl.value = null
        synchronized(lock) {
            (conns.values + pending.values).forEach { it.close() }
            conns.clear(); pending.clear()
            fastLane.closeAll()
            _players.value.forEach { release(it) }
        }
        _players.value = emptyList()
        _requests.value = emptyList()
    }

    // ------------------------------------------------------------ joining

    /** Button presses and pings from a friend's fast lane (see [FastLane]). */
    private val fastLane = FastLane(context) { id, text, reply ->
        val joined = synchronized(lock) { conns.containsKey(id) }
        if (joined) quick(id, text, reply)
    }

    /** Controller state and latency pings; the same on the WebSocket and the fast lane. */
    private fun quick(id: String?, text: String, reply: (String) -> Unit): Boolean {
        when {
            text.startsWith("i,") -> id?.let { applyInput(it, text) }
            text.startsWith("q,") -> reply("Q," + text.substring(2))  // echo at once: the page times the round trip
            text.startsWith("r,") -> {
                val rtt = text.substring(2).toIntOrNull()
                if (id != null && rtt != null) synchronized(lock) {
                    _players.value.firstOrNull { it.id == id }?.let { setPlayer(it.copy(lagMs = rtt / 2)) }
                }
            }
            text == "p" -> {}
            else -> return false
        }
        return true
    }

    private fun onSocket(conn: WebSocketConn) {
        var playerId: String? = null
        conn.onText = { text ->
            if (!quick(playerId, text) { conn.send(it) }) {
                val msg = runCatching { JSONObject(text) }.getOrNull()
                when (msg?.optString("t")) {
                    "hello" -> {
                        val id = msg.optString("id").take(64).ifBlank { null }
                        val name = msg.optString("name").take(16).ifBlank { "Player" }
                        // One identity per connection: a page can't cycle through made-up ids.
                        if (id != null && (playerId == null || playerId == id)) {
                            playerId = id
                            hello(id, name, conn)
                        }
                    }
                    "layout" -> {
                        // A friend saved their controller layout: keep it for them and this console.
                        val id = playerId
                        val layout = msg.optJSONObject("layout")
                        if (id != null && layout != null) saveLayout(id, layout)
                    }
                    "rtc-offer" -> {
                        // Only players the host has let in get a fast lane.
                        val id = playerId
                        val sdp = msg.optString("sdp")
                        val allowed = id != null && synchronized(lock) { conns[id] === conn }
                        if (allowed && sdp.length in 1..20_000) fastLane.offer(id!!, sdp) { conn.send(it) }
                    }
                }
            }
        }
        conn.onClose = { playerId?.let { gone(it, conn) } }
    }

    private fun hello(id: String, name: String, conn: WebSocketConn) = synchronized(lock) {
        val known = _players.value.firstOrNull { it.id == id }
        if (known != null) {
            // Same phone coming back (refresh, Wi-Fi blip): straight back into its slot.
            conns.put(id, conn)?.takeIf { it !== conn }?.close()
            setPlayer(known.copy(name = name, connected = true))
            conn.send(welcome(known.slot, id))
            return@synchronized
        }
        if (freeSlot() == null) {
            conn.send(JSONObject().put("t", "full").toString())
            pending[id] = conn
            return@synchronized
        }
        // At most a few people waiting for Allow at once, so the prompt can't be flooded.
        if (id !in pending && pending.size >= MAX_PENDING) {
            conn.send(JSONObject().put("t", "busy").toString())
            conn.close()
            return@synchronized
        }
        pending.put(id, conn)?.takeIf { it !== conn }?.close()
        _requests.update { list -> list.filterNot { it.id == id } + JoinRequest(id, name) }
        conn.send(JSONObject().put("t", "waiting").toString())
    }

    fun allow(id: String) = synchronized(lock) {
        val request = _requests.value.firstOrNull { it.id == id } ?: return@synchronized
        _requests.update { list -> list.filterNot { it.id == id } }
        val conn = pending.remove(id) ?: return@synchronized
        val slot = freeSlot() ?: run {
            conn.send(JSONObject().put("t", "full").toString())
            return@synchronized
        }
        conns[id] = conn
        setPlayer(RemotePlayer(id, request.name, slot, connected = true))
        conn.send(welcome(slot, id))
    }

    fun deny(id: String) = synchronized(lock) {
        _requests.update { list -> list.filterNot { it.id == id } }
        pending.remove(id)?.let {
            it.send(JSONObject().put("t", "denied").toString())
            it.close()
        }
    }

    fun kick(id: String) = synchronized(lock) {
        val p = _players.value.firstOrNull { it.id == id } ?: return@synchronized
        release(p)
        _players.update { list -> list.filterNot { it.id == id } }
        fastLane.close(id)
        conns.remove(id)?.let {
            it.send(JSONObject().put("t", "kicked").toString())
            it.close()
        }
    }

    /** Swap a player into another slot (and whoever was there into theirs). */
    fun moveTo(id: String, slot: Int) = synchronized(lock) {
        if (slot !in 2..maxPlayers) return@synchronized
        val p = _players.value.firstOrNull { it.id == id } ?: return@synchronized
        val other = _players.value.firstOrNull { it.slot == slot }
        release(p); other?.let(::release)
        _players.update { list ->
            list.map {
                when (it.id) {
                    p.id -> it.copy(slot = slot)
                    other?.id -> it.copy(slot = p.slot)
                    else -> it
                }
            }.sortedBy { it.slot }
        }
        conns[p.id]?.send(welcome(slot, p.id))
        other?.let { o -> conns[o.id]?.send(welcome(p.slot, o.id)) }
    }

    private fun gone(id: String, conn: WebSocketConn) = synchronized(lock) {
        if (pending[id] === conn) {
            pending.remove(id)
            _requests.update { list -> list.filterNot { it.id == id } }
        }
        if (conns[id] === conn) {
            conns.remove(id)
            fastLane.close(id)
            _players.value.firstOrNull { it.id == id }?.let {
                release(it)
                setPlayer(it.copy(connected = false))  // keeps the slot for when they come back
            }
        }
    }

    /** The slot the next allowed player would get, for the join prompt. */
    fun nextFreeSlot(): Int? = synchronized(lock) { freeSlot() }

    private fun freeSlot(): Int? {
        val taken = _players.value.map { it.slot }.toSet()
        return (2..maxPlayers).firstOrNull { it !in taken }
    }

    private fun setPlayer(p: RemotePlayer) {
        _players.update { list -> (list.filterNot { it.id == p.id } + p).sortedBy { it.slot } }
    }

    private fun welcome(slot: Int, id: String? = null): String {
        val m = JSONObject().put("t", "joined").put("player", slot).put("pad", style.name).put("game", gameTitle)
        id?.let { loadLayout(it) }?.let { m.put("layout", it) }
        return m.toString()
    }

    // ------------------------------------------------------------ friends' layouts

    /** Saved per player name (stable across Wi-Fi networks, unlike the browser's storage) and console. */
    private val layouts = context.getSharedPreferences("friend_layouts", Context.MODE_PRIVATE)

    private fun layoutKey(id: String): String? {
        val name = synchronized(lock) { _players.value.firstOrNull { it.id == id }?.name } ?: return null
        return "${style.name}:${name.trim().lowercase()}"
    }

    private fun saveLayout(id: String, raw: JSONObject) {
        val layout = cleanLayout(raw) ?: return
        val text = layout.toString()
        if (text.length > 4000) return
        val key = layoutKey(id) ?: return
        layouts.edit().putString(key, text).apply()
    }

    /**
     * Keep only the layout fields the controller page uses, as plain numbers and true/false
     * within sensible ranges. Anything else a page sends is dropped before it's stored.
     */
    private fun cleanLayout(raw: JSONObject): JSONObject? = runCatching {
        val out = JSONObject()
        out.put("op", raw.optDouble("op", 100.0).coerceIn(10.0, 100.0))
        out.put("lefty", raw.optBoolean("lefty", false))
        if (raw.has("vib")) out.put("vib", raw.optBoolean("vib", true))
        val groups = JSONObject()
        raw.optJSONObject("g")?.let { g ->
            for (name in listOf("left", "right", "center", "lsh", "rsh", "extra")) {
                val v = g.optJSONObject(name) ?: continue
                groups.put(name, JSONObject()
                    .put("x", v.optDouble("x", 0.0).takeIf { it.isFinite() }?.coerceIn(-100.0, 100.0) ?: 0.0)
                    .put("y", v.optDouble("y", 0.0).takeIf { it.isFinite() }?.coerceIn(-100.0, 100.0) ?: 0.0)
                    .put("s", v.optDouble("s", 100.0).takeIf { it.isFinite() }?.coerceIn(30.0, 250.0) ?: 100.0))
            }
        }
        out.put("g", groups)
    }.getOrNull()

    private fun loadLayout(id: String): JSONObject? =
        layoutKey(id)?.let { layouts.getString(it, null) }?.let { runCatching { JSONObject(it) }.getOrNull() }

    // ------------------------------------------------------------ rumble

    private val lastRumble = HashMap<Int, Int>()

    /** Forward the game's rumble for [slot] to that friend's phone (Android browsers can vibrate). */
    fun rumble(slot: Int, weak: Float, strong: Float) {
        val level = (maxOf(strong, weak * 0.55f) * 100).toInt().coerceIn(0, 100)
        val conn = synchronized(lock) {
            if (lastRumble[slot] == level) return
            lastRumble[slot] = level
            val id = _players.value.firstOrNull { it.slot == slot }?.id ?: return
            conns[id]
        } ?: return
        conn.send(JSONObject().put("t", "rumble").put("level", level).put("strong", strong > 0.05f).toString())
    }

    // ------------------------------------------------------------ input

    private val buttonKeys = intArrayOf(
        KeyEvent.KEYCODE_BUTTON_A, KeyEvent.KEYCODE_BUTTON_B, KeyEvent.KEYCODE_BUTTON_X, KeyEvent.KEYCODE_BUTTON_Y,
        KeyEvent.KEYCODE_BUTTON_L1, KeyEvent.KEYCODE_BUTTON_R1, KeyEvent.KEYCODE_BUTTON_L2, KeyEvent.KEYCODE_BUTTON_R2,
        KeyEvent.KEYCODE_BUTTON_START, KeyEvent.KEYCODE_BUTTON_SELECT,
    )
    private val dpadBits = 0xF shl 10  // up, down, left, right

    /** "i,mask,lx,ly,rx,ry": apply only what changed since the last message. */
    private fun applyInput(id: String, text: String) {
        val parts = text.split(',')
        if (parts.size < 6) return
        val mask = parts[1].toIntOrNull() ?: return
        val axes = IntArray(4) { (parts[it + 2].toIntOrNull() ?: 0).coerceIn(-100, 100) }
        val port: Int
        val prev: IntArray
        synchronized(lock) {
            val p = _players.value.firstOrNull { it.id == id } ?: return
            port = p.slot - 1
            prev = held.getOrPut(id) { IntArray(5) }
        }
        val old = prev[0]
        for (bit in buttonKeys.indices) {
            val on = (mask shr bit) and 1
            if (on != (old shr bit) and 1) input.key(port, buttonKeys[bit], on == 1)
        }
        if ((mask and dpadBits) != (old and dpadBits)) {
            val x = ((mask shr 13) and 1) - ((mask shr 12) and 1)
            val y = ((mask shr 11) and 1) - ((mask shr 10) and 1)
            input.motion(port, GLRetroView.MOTION_SOURCE_DPAD, x.toFloat(), y.toFloat())
        }
        if (axes[0] != prev[1] || axes[1] != prev[2]) {
            input.motion(port, GLRetroView.MOTION_SOURCE_ANALOG_LEFT, axes[0] / 100f, axes[1] / 100f)
        }
        if (axes[2] != prev[3] || axes[3] != prev[4]) {
            input.motion(port, GLRetroView.MOTION_SOURCE_ANALOG_RIGHT, axes[2] / 100f, axes[3] / 100f)
        }
        prev[0] = mask
        for (i in 0..3) prev[i + 1] = axes[i]
    }

    /** Let go of everything a player was holding (they left, moved or were removed). */
    private fun release(p: RemotePlayer) {
        val prev = held.remove(p.id) ?: return
        val port = p.slot - 1
        for (bit in buttonKeys.indices) if ((prev[0] shr bit) and 1 == 1) input.key(port, buttonKeys[bit], false)
        input.motion(port, GLRetroView.MOTION_SOURCE_DPAD, 0f, 0f)
        input.motion(port, GLRetroView.MOTION_SOURCE_ANALOG_LEFT, 0f, 0f)
        input.motion(port, GLRetroView.MOTION_SOURCE_ANALOG_RIGHT, 0f, 0f)
    }

    // ------------------------------------------------------------ helpers

    private fun randomToken(): String {
        val alphabet = "abcdefghjkmnpqrstuvwxyz23456789"
        val r = SecureRandom()
        return String(CharArray(10) { alphabet[r.nextInt(alphabet.length)] })
    }

    companion object {
        private const val MAX_PENDING = 4
        const val WIFI = "Wi-Fi / TV"
        const val HOTSPOT = "Your hotspot"

        /**
         * This phone's addresses that friends could reach: the Wi-Fi it's joined
         * (including a TV's guest network) and its own hotspot, if on.
         */
        fun joinNetworks(context: Context): List<JoinNetwork> = runCatching {
            val cm = context.getSystemService(ConnectivityManager::class.java)
            val wifiIfaces = cm.allNetworks.mapNotNull { net ->
                val caps = cm.getNetworkCapabilities(net) ?: return@mapNotNull null
                if (caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) cm.getLinkProperties(net)?.interfaceName else null
            }.toSet()
            NetworkInterface.getNetworkInterfaces().toList()
                .filter { it.isUp && !it.isLoopback }
                .filter { nif -> listOf("wlan", "swlan", "ap", "p2p", "softap").any { nif.name.startsWith(it) } }
                .flatMap { nif ->
                    nif.inetAddresses.toList().filterIsInstance<Inet4Address>().filter { it.isSiteLocalAddress }.map { a ->
                        JoinNetwork(if (nif.name in wifiIfaces) WIFI else HOTSPOT, a.hostAddress ?: "")
                    }
                }
                .filter { it.address.isNotEmpty() }
                .distinctBy { it.address }
                .sortedBy { if (it.label == HOTSPOT) 0 else 1 }
        }.getOrDefault(emptyList())
    }
}
