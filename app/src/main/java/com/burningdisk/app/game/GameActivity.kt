package com.burningdisk.app.game

import android.os.Bundle
import android.os.SystemClock
import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.burningdisk.app.data.Game
import com.burningdisk.app.data.GameSystem
import com.burningdisk.app.data.Library
import com.burningdisk.app.ui.theme.Bd
import com.burningdisk.app.ui.theme.BurningDiskTheme
import com.swordfish.libretrodroid.GLRetroView
import com.swordfish.libretrodroid.GLRetroViewData
import com.swordfish.libretrodroid.ShaderConfig
import com.swordfish.libretrodroid.Variable
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class GameActivity : ComponentActivity() {

    companion object {
        const val EXTRA_GAME_ID = "game_id"
    }

    private lateinit var library: Library
    private lateinit var game: Game
    private lateinit var retroView: GLRetroView
    private var resumedAt = 0L
    private var ready = false

    private var menuOpen by mutableStateOf(false)
    private var showPad by mutableStateOf(true)
    private var fastForward by mutableStateOf(false)

    private val sink = object : PadSink {
        override fun key(keyCode: Int, pressed: Boolean) {
            retroView.sendKeyEvent(if (pressed) KeyEvent.ACTION_DOWN else KeyEvent.ACTION_UP, keyCode)
        }

        override fun motion(source: Int, x: Float, y: Float) {
            retroView.sendMotionEvent(source, x, y)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        library = Library.get(this)
        val found = intent.getStringExtra(EXTRA_GAME_ID)?.let { library.game(it) }
        if (found == null) {
            Toast.makeText(this, "Game not found", Toast.LENGTH_SHORT).show()
            finish()
            return
        }
        game = found
        hideSystemBars()

        val sram = library.sramFile(game.id).takeIf { it.exists() }?.readBytes()
        val data = GLRetroViewData(this).apply {
            coreFilePath = game.system.coreLibrary
            gameFilePath = game.path
            systemDirectory = library.systemDir.absolutePath
            savesDirectory = library.savesDir.absolutePath
            variables = game.system.options.map { Variable(it.key, it.value) }.toTypedArray()
            saveRAMState = sram
            shader = if (game.system == GameSystem.N64 || game.system == GameSystem.PSX) ShaderConfig.Default else ShaderConfig.Sharp
            rumbleEventsEnabled = true
            preferLowLatencyAudio = true
        }
        retroView = GLRetroView(this, data).apply {
            layoutParams = FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        }
        lifecycle.addObserver(retroView)
        // Added after the view, so on pause this runs first, while the
        // emulator is still running and can hand over its save data.
        lifecycle.addObserver(object : DefaultLifecycleObserver {
            override fun onPause(owner: LifecycleOwner) = persistSram()
        })
        // Also autosave in-game saves every 30 seconds in case of a crash.
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.RESUMED) {
                while (true) {
                    delay(30_000)
                    persistSram()
                }
            }
        }

        lifecycleScope.launch {
            retroView.getGLRetroErrors().collect { code ->
                val msg = when (code) {
                    GLRetroView.ERROR_LOAD_LIBRARY -> "The ${game.system.shortName} emulator core is missing from this build."
                    GLRetroView.ERROR_LOAD_GAME -> "The emulator couldn't load this game. The file may be damaged or need a BIOS."
                    GLRetroView.ERROR_GL_NOT_COMPATIBLE -> "This game needs graphics features your phone doesn't support."
                    else -> "The emulator hit an error ($code)."
                }
                Toast.makeText(this@GameActivity, msg, Toast.LENGTH_LONG).show()
                finish()
            }
        }
        lifecycleScope.launch {
            retroView.getGLRetroEvents().collect { if (it is GLRetroView.GLRetroEvents.FrameRendered) ready = true }
        }

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() { menuOpen = !menuOpen }
        })

        setContent {
            BurningDiskTheme {
                Box(Modifier.fillMaxSize().background(Color.Black)) {
                    AndroidView(factory = { retroView }, modifier = Modifier.fillMaxSize())
                    if (showPad && !menuOpen) TouchPad(game.system.pad, sink)
                    Box(
                        Modifier
                            .align(Alignment.TopCenter)
                            .padding(top = 10.dp)
                            .size(40.dp)
                            .clip(CircleShape)
                            .background(Color.White.copy(alpha = 0.16f))
                            .clickable { menuOpen = true },
                        contentAlignment = Alignment.Center,
                    ) { Icon(Icons.Filled.Menu, "Menu", tint = Color.White.copy(alpha = 0.85f)) }
                    if (menuOpen) PauseMenu()
                }
            }
        }
    }

    @androidx.compose.runtime.Composable
    private fun PauseMenu() {
        Box(
            Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.72f)).clickable { menuOpen = false },
            contentAlignment = Alignment.Center,
        ) {
            Column(
                Modifier
                    .width(300.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(Color(0xFF1E080D))
                    .clickable(interactionSource = null, indication = null) {}
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(game.title, color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                Text(game.system.fullName, color = Bd.Muted, fontSize = 12.sp)
                Spacer(Modifier.height(6.dp))
                MenuItem("Resume") { menuOpen = false }
                MenuItem("Save state") { saveState(); menuOpen = false }
                MenuItem("Load state") { loadState(); menuOpen = false }
                MenuItem(if (fastForward) "Fast-forward: on" else "Fast-forward: off") {
                    fastForward = !fastForward
                    retroView.frameSpeed = if (fastForward) 2 else 1
                }
                MenuItem(if (showPad) "Hide touch controls" else "Show touch controls") { showPad = !showPad }
                MenuItem("Reset") { retroView.reset(); menuOpen = false }
                MenuItem("Quit to home", danger = true) { finish() }
            }
        }
    }

    @androidx.compose.runtime.Composable
    private fun MenuItem(label: String, danger: Boolean = false, onClick: () -> Unit) {
        Text(
            label,
            color = if (danger) Bd.Flame else Color.White,
            fontSize = 15.sp,
            modifier = Modifier
                .clip(RoundedCornerShape(8.dp))
                .clickable(onClick = onClick)
                .background(Color.White.copy(alpha = 0.06f))
                .padding(horizontal = 14.dp, vertical = 11.dp)
                .width(268.dp),
        )
    }

    private fun saveState() {
        if (!ready) return
        lifecycleScope.launch {
            runCatching {
                val bytes = retroView.serializeState()
                withContext(Dispatchers.IO) { library.stateFile(game.id).writeBytes(bytes) }
            }.onSuccess { toast("State saved") }.onFailure { toast("Couldn't save state") }
        }
    }

    private fun loadState() {
        val file = library.stateFile(game.id)
        if (!file.exists()) { toast("No saved state yet"); return }
        lifecycleScope.launch {
            val bytes = withContext(Dispatchers.IO) { file.readBytes() }
            val ok = runCatching { retroView.unserializeState(bytes) }.getOrDefault(false)
            toast(if (ok) "State loaded" else "Couldn't load state")
        }
    }

    private fun toast(msg: String) = Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()

    /** Persist in-game saves (SRAM) whenever the game is paused or closed. */
    private fun persistSram() {
        if (!::retroView.isInitialized || !ready) return
        runCatching {
            val bytes = retroView.serializeSRAM()
            if (bytes.isNotEmpty()) library.sramFile(game.id).writeBytes(bytes)
        }
    }

    override fun onResume() {
        super.onResume()
        resumedAt = SystemClock.elapsedRealtime()
    }

    override fun onPause() {
        if (::game.isInitialized && resumedAt > 0) {
            val seconds = (SystemClock.elapsedRealtime() - resumedAt) / 1000
            val id = game.id
            CoroutineScope(Dispatchers.IO).launch { library.recordSession(id, seconds) }
        }
        super.onPause()
    }

    // ---------------------------------------------------- hardware controllers

    private fun isGamepad(event: android.view.InputEvent): Boolean {
        val s = event.source
        return (s and InputDevice.SOURCE_GAMEPAD) == InputDevice.SOURCE_GAMEPAD ||
            (s and InputDevice.SOURCE_JOYSTICK) == InputDevice.SOURCE_JOYSTICK
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (::retroView.isInitialized && isGamepad(event) && !menuOpen) {
            if (event.keyCode == KeyEvent.KEYCODE_BUTTON_MODE || event.keyCode == KeyEvent.KEYCODE_BACK) {
                if (event.action == KeyEvent.ACTION_UP) menuOpen = true
                return true
            }
            showPad = false // a controller is in use; get the touch pad out of the way
            val handled = if (event.action == KeyEvent.ACTION_DOWN) retroView.onKeyDown(event.keyCode, event)
            else retroView.onKeyUp(event.keyCode, event)
            if (handled) return true
        }
        return super.dispatchKeyEvent(event)
    }

    override fun dispatchGenericMotionEvent(event: MotionEvent): Boolean {
        if (::retroView.isInitialized && isGamepad(event) && !menuOpen) {
            retroView.onGenericMotionEvent(event)
            return true
        }
        return super.dispatchGenericMotionEvent(event)
    }

    private fun hideSystemBars() {
        WindowCompat.setDecorFitsSystemWindows(window, false)
        WindowInsetsControllerCompat(window, window.decorView).apply {
            hide(WindowInsetsCompat.Type.systemBars())
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }
    }
}
