package com.burningdisk.app.game

import com.burningdisk.app.data.discImportTip
import com.burningdisk.app.data.supportedSystemsText
import com.burningdisk.app.data.longLabel
import com.burningdisk.app.data.label
import com.burningdisk.app.data.castSize
import com.burningdisk.app.ui.components.TileMenu
import com.burningdisk.app.ui.components.TileMenuEntry
import android.content.res.Configuration
import android.opengl.GLSurfaceView
import android.os.Bundle
import android.os.SystemClock
import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.enableEdgeToEdge
import androidx.activity.OnBackPressedCallback
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.input.pointer.pointerInput
import com.burningdisk.app.data.Placement
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.FastForward
import androidx.compose.material.icons.filled.VolumeOff
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Cast
import androidx.compose.material.icons.filled.CastConnected
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.ExitToApp
import androidx.compose.material3.Icon
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.min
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
import com.burningdisk.app.cast.CastPhase
import com.burningdisk.app.players.JoinRequests
import com.burningdisk.app.players.PlayerHub
import com.burningdisk.app.players.PlayerInput
import com.burningdisk.app.players.PlayersPanel
import com.burningdisk.app.cast.TvCaster
import com.burningdisk.app.cast.createTvCaster
import com.burningdisk.app.data.AppSettings
import com.burningdisk.app.data.storeEdition
import com.burningdisk.app.data.ControlLayouts
import com.burningdisk.app.data.PadLayout
import com.burningdisk.app.data.Game
import com.burningdisk.app.data.GameSystem
import com.burningdisk.app.data.Library
import com.burningdisk.app.data.ScreenFilter
import com.burningdisk.app.data.SettingsStore
import com.burningdisk.app.data.aspect
import com.burningdisk.app.data.coreFor
import com.burningdisk.app.data.coreOptions
import com.burningdisk.app.ui.theme.Bd
import com.burningdisk.app.ui.theme.BurningDiskTheme
import com.swordfish.libretrodroid.GLRetroView
import com.swordfish.libretrodroid.GLRetroViewData
import com.swordfish.libretrodroid.ShaderConfig
import com.swordfish.libretrodroid.Variable
import com.swordfish.libretrodroid.ViewportAlignment
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class GameActivity : ComponentActivity() {

    companion object {
        const val EXTRA_GAME_ID = "game_id"
        private const val SCREEN_ID = "screen"
    }

    private lateinit var library: Library
    private lateinit var settings: AppSettings
    /** Press feel and rumble for this console. */
    private val gameHaptics by lazy { GameHaptics(this, game.system) }
    private lateinit var game: Game
    private lateinit var retroView: GLRetroView
    private var resumedAt = 0L
    private var ready = false
    private var lastPortrait: Boolean? = null

    private var menuOpen by mutableStateOf(false)
    private var showPad by mutableStateOf(true)
    private var gameSpeed by mutableStateOf(1)
    private var gameMuted by mutableStateOf(false)
    private var skinChoice by mutableStateOf(SkinChoice.AUTO)
    private var filter by mutableStateOf(ScreenFilter.AUTO)

    // TV casting (friends edition): null until the receiver ID is set in Settings.
    private var caster: TvCaster? = null
    private var castPicker by mutableStateOf(false)

    // Friends' phones as controllers (friends edition for now). Created on first use.
    private var hub by mutableStateOf<PlayerHub?>(null)
    private val lowLatencyWifi by lazy { com.burningdisk.app.net.LowLatencyWifi(this) }
    private var playersOpen by mutableStateOf(false)
    private val remoteInput = object : PlayerInput {
        override fun key(port: Int, keyCode: Int, pressed: Boolean) {
            if (::retroView.isInitialized) retroView.sendKeyEvent(if (pressed) KeyEvent.ACTION_DOWN else KeyEvent.ACTION_UP, keyCode, port)
        }

        override fun motion(port: Int, source: Int, x: Float, y: Float) {
            if (::retroView.isInitialized) retroView.sendMotionEvent(source, x, y, port)
        }
    }
    /** True while the TV controller layouts are in use. */
    private var castLayout by mutableStateOf(false)
    private var castQuality by mutableStateOf(com.burningdisk.app.data.CastQuality.FAST)
    private var castCodec by mutableStateOf(com.burningdisk.app.data.CastCodec.VP8)

    // Touch-control layout: the one in use, and a working copy while editing.
    private lateinit var layouts: ControlLayouts
    private var padLayout by mutableStateOf<PadLayout>(emptyMap())
    private var editing by mutableStateOf(false)
    private var draft by mutableStateOf<PadLayout>(emptyMap())
    private var selectedControl by mutableStateOf<String?>(null)
    private val controlInfo by lazy { padControls(game.system.pad, sink).associateBy { it.id } }

    private val sink = object : PadSink {
        override fun key(keyCode: Int, pressed: Boolean) {
            retroView.sendKeyEvent(if (pressed) KeyEvent.ACTION_DOWN else KeyEvent.ACTION_UP, keyCode)
        }

        override fun motion(source: Int, x: Float, y: Float) {
            retroView.sendMotionEvent(source, x, y)
        }

        override val speed: Int get() = gameSpeed

        override fun cycleSpeed() = setSpeed(if (gameSpeed >= 3) 1 else gameSpeed + 1)

        override val muted: Boolean get() = gameMuted

        override fun toggleAudio() = setMuted(!gameMuted)
    }

    private fun setSpeed(value: Int) {
        gameSpeed = value
        retroView.frameSpeed = value
        applyAudio()
    }

    private fun setMuted(value: Boolean) {
        gameMuted = value
        applyAudio()
    }

    /** Sound plays unless muted, paused, or sped up with "Mute while sped up" on. */
    private fun applyAudio() {
        if (!::retroView.isInitialized) return
        retroView.audioEnabled = !gameMuted && !paused && !(settings.muteWhenFast && gameSpeed > 1)
    }

    private var paused = false

    /**
     * Freezes the game while the pause menu or layout editor is open. The
     * emulator advances one frame per screen redraw, so switching the view to
     * redraw only on request stops the game without touching the emulator.
     * Save states still work while paused (they run as queued GL events).
     */
    private fun setPaused(value: Boolean) {
        if (!::retroView.isInitialized || paused == value) return
        paused = value
        retroView.renderMode = if (value) GLSurfaceView.RENDERMODE_WHEN_DIRTY else GLSurfaceView.RENDERMODE_CONTINUOUSLY
        applyAudio()
    }

    /** Headphones unplugged: mute rather than suddenly play out loud. */
    private val noisyReceiver = object : android.content.BroadcastReceiver() {
        override fun onReceive(context: android.content.Context, intent: android.content.Intent) {
            if (settings.muteOnUnplug && !gameMuted) {
                setMuted(true)
                toast("Sound off: headphones disconnected")
            }
        }
    }

    /** Where the game picture sits before the user moves it. */
    private fun defaultScreen(portrait: Boolean) = if (portrait) Placement(0.5f, 0f) else Placement(0.5f, 0.5f)

    private fun isPortrait() = resources.configuration.orientation == Configuration.ORIENTATION_PORTRAIT

    override fun onCreate(savedInstanceState: Bundle?) {
        // Draw behind the system bars on every Android version (Android 15 does this by default).
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        library = Library.get(this)
        settings = SettingsStore.get(this).state.value
        settings.gameOrientation.apply(this)
        filter = settings.filter
        skinChoice = settings.padSkin
        gameMuted = settings.muteAudio
        volumeControlStream = android.media.AudioManager.STREAM_MUSIC
        androidx.core.content.ContextCompat.registerReceiver(
            this,
            noisyReceiver,
            android.content.IntentFilter(android.media.AudioManager.ACTION_AUDIO_BECOMING_NOISY),
            androidx.core.content.ContextCompat.RECEIVER_NOT_EXPORTED,
        )

        val found = intent.getStringExtra(EXTRA_GAME_ID)?.let { library.game(it) }
        if (found == null) {
            Toast.makeText(this, "Game not found", Toast.LENGTH_SHORT).show()
            finish()
            return
        }
        game = found
        hideSystemBars()

        val portrait = isPortrait()
        lastPortrait = portrait
        layouts = ControlLayouts.get(this)
        padLayout = layouts.resolve(game, portrait)
        val sram = library.sramFile(game.id).takeIf { it.exists() }?.readBytes()
        val data = GLRetroViewData(this).apply {
            coreFilePath = freshCore(game.system.coreFor(settings.snesCore))
            gameFilePath = game.path
            systemDirectory = library.systemDir.absolutePath
            savesDirectory = library.savesDir.absolutePath
            variables = game.system.coreOptions(settings.snesCore, portrait).map { Variable(it.key, it.value) }.toTypedArray()
            saveRAMState = sram
            shader = shaderFor(filter)
            viewportAlignment = if (portrait) ViewportAlignment.TOP else ViewportAlignment.CENTER
            rumbleEventsEnabled = true
            preferLowLatencyAudio = settings.lowLatencyAudio
        }
        retroView = GLRetroView(this, data).apply {
            layoutParams = FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
            audioEnabled = !gameMuted
        }
        lifecycle.addObserver(retroView)
        // The game's rumble: player 1's goes to this phone, players 2+ to their own phones.
        lifecycleScope.launch {
            retroView.getRumbleEvents().collect { e ->
                if (e.port == 0) {
                    if (settings.rumble) gameHaptics.rumble(e.strengthWeak, e.strengthStrong)
                } else if (settings.rumble) {
                    hub?.rumble(slot = e.port + 1, weak = e.strengthWeak, strong = e.strengthStrong)
                }
            }
        }
        caster = createTvCaster(this, settings.castAppId)?.also {
            it.attach(retroView)
            it.setTvStats(settings.castShowStats)
            castQuality = settings.castQuality
            castCodec = settings.castCodec
            applyCastVideo(restart = false)
        }
        // Added after the view, so on pause this runs first, while the emulator
        // is still running and can hand over its save data.
        lifecycle.addObserver(object : DefaultLifecycleObserver {
            override fun onPause(owner: LifecycleOwner) = persist(includeResumeState = true)
        })
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.RESUMED) {
                while (true) {
                    delay(30_000)
                    persist(includeResumeState = false)
                }
            }
        }

        lifecycleScope.launch {
            retroView.getGLRetroErrors().collect { code ->
                val msg = when (code) {
                    GLRetroView.ERROR_LOAD_LIBRARY -> "The ${game.system.label} emulator core is missing from this build."
                    GLRetroView.ERROR_LOAD_GAME -> "The emulator couldn't load this game. The file may be damaged or need a BIOS."
                    GLRetroView.ERROR_GL_NOT_COMPATIBLE -> "This game needs graphics features your phone doesn't support."
                    else -> "The emulator hit an error ($code)."
                }
                Toast.makeText(this@GameActivity, msg, Toast.LENGTH_LONG).show()
                finish()
            }
        }
        lifecycleScope.launch {
            retroView.getGLRetroEvents().collect {
                if (it is GLRetroView.GLRetroEvents.FrameRendered) {
                    caster?.onFrame()
                    if (!ready) {
                        ready = true
                        maybeResume()
                    }
                }
            }
        }

        lifecycleScope.launch {
            snapshotFlow { menuOpen || editing }.collect { setPaused(it) }
        }

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (editing) editing = false else menuOpen = !menuOpen
            }
        })

        setContent {
            BurningDiskTheme {
                GameScreen()
            }
        }
    }

    @Composable
    private fun GameScreen() {
        val portrait = LocalConfiguration.current.orientation == Configuration.ORIENTATION_PORTRAIT
        LaunchedEffect(portrait) { onOrientationChanged(portrait) }

        val skin = skinChoice.resolve(game.system)
        val layout = if (editing) draft else padLayout

        // While a TV shows the game, the phone becomes just the controller:
        // held upright, controls across the whole screen, no picture.
        val castPhase = caster?.status?.collectAsState()?.value?.phase
        val casting = castPhase == CastPhase.STREAMING || castPhase == CastPhase.CONNECTING
        // Keep Wi-Fi awake (no power-save naps) while a TV or a friend's phone is connected.
        val friendsHere = (hub?.players?.collectAsState()?.value?.size ?: 0) > 0
        val needFastWifi = casting || friendsHere
        DisposableEffect(needFastWifi) {
            lowLatencyWifi.hold(needFastWifi)
            onDispose { lowLatencyWifi.hold(false) }
        }
        LaunchedEffect(casting) {
            val orientation = if (casting) SettingsStore.get(this@GameActivity).state.value.castOrientation else settings.gameOrientation
            orientation.apply(this@GameActivity)
            if (castLayout != casting) {
                castLayout = casting
                reloadLayout(isPortrait())
            }
        }

        BoxWithConstraints(Modifier.fillMaxSize().background(Brush.verticalGradient(skin.backdrop))) {
            // Portrait: game on top, controls in the space below. The user can
            // shrink and move the picture (handy for one-handed play).
            val gameHeight = if (portrait) min(maxWidth / game.system.aspect(true), maxHeight * 0.62f) else maxHeight
            val screen = layout["screen"] ?: defaultScreen(portrait)
            val aspect = game.system.aspect(portrait)
            val boxW = maxWidth * screen.scale
            val boxH = gameHeight * screen.scale
            val fitW = if (boxW / boxH > aspect) boxH * aspect else boxW
            val fitH = if (boxW / boxH > aspect) boxH else boxW / aspect
            val screenModifier = if (casting) {
                // Exactly the size sent to the TV, whatever the one-hand layout
                // says: the phone draws and copies no extra pixels. It's hidden
                // under the controller backdrop.
                val density = LocalDensity.current
                val (pxW, pxH) = game.system.castSize(castQuality, portrait)
                with(density) { Modifier.align(Alignment.Center).size(pxW.toDp(), pxH.toDp()) }
            } else {
                Modifier
                    .align(BiasAlignment(screen.x * 2 - 1, screen.y * 2 - 1))
                    .size(fitW, fitH)
            }
            AndroidView(factory = { retroView }, modifier = screenModifier)

            if (casting) {
                // The emulator keeps drawing (the TV needs its frames); this covers it on the phone.
                Box(
                    Modifier
                        .fillMaxSize()
                        .background(Color.Black)
                        .background(Brush.verticalGradient(skin.backdrop)),
                ) {
                    Text(
                        "Playing on the TV",
                        color = Color.White.copy(alpha = 0.35f),
                        fontSize = 13.sp,
                        modifier = Modifier.align(Alignment.TopCenter).padding(top = 22.dp),
                    )
                }
            }

            if (editing && !casting) {
                val density = LocalDensity.current
                val freeW = with(density) { (maxWidth - fitW).toPx() }.coerceAtLeast(1f)
                val freeH = with(density) { (maxHeight - fitH).toPx() }.coerceAtLeast(1f)
                val current by rememberUpdatedState(screen)
                val free by rememberUpdatedState(freeW to freeH)
                val selected = selectedControl == SCREEN_ID
                Box(
                    screenModifier
                        .background(if (selected) Bd.Flame.copy(alpha = 0.18f) else Color.Transparent)
                        .border(if (selected) 3.dp else 1.5.dp, if (selected) Bd.Flame else Color.White.copy(alpha = 0.7f))
                        .pointerInput(Unit) { detectTapGestures { selectedControl = SCREEN_ID } }
                        .pointerInput(Unit) {
                            detectDragGestures(onDragStart = { selectedControl = SCREEN_ID }) { change, drag ->
                                change.consume()
                                val p = current
                                draft = draft + (
                                    SCREEN_ID to p.copy(
                                        x = (p.x + drag.x / free.first).coerceIn(0f, 1f),
                                        y = (p.y + drag.y / free.second).coerceIn(0f, 1f),
                                    )
                                )
                            }
                        },
                ) {
                    Text(
                        "Game screen",
                        color = Color.White,
                        fontSize = 11.sp,
                        modifier = Modifier
                            .align(Alignment.Center)
                            .clip(RoundedCornerShape(4.dp))
                            .background(Color.Black.copy(alpha = 0.6f))
                            .padding(horizontal = 6.dp, vertical = 2.dp),
                    )
                }
            }

            if ((showPad && !menuOpen) || editing) {
                val padModifier = if (casting) {
                    Modifier.fillMaxSize()
                } else if (portrait) {
                    Modifier.fillMaxWidth().height(maxHeight - gameHeight).align(Alignment.BottomCenter)
                } else {
                    Modifier.fillMaxSize()
                }
                val d = LocalDensity.current
                CompositionLocalProvider(
                    LocalDensity provides Density(d.density * settings.padScale, d.fontScale),
                    LocalPadLook provides PadLook(
                        settings.padOpacity, settings.haptics,
                        gameHaptics.also { it.strength = settings.vibrationStrength },
                    ),
                    LocalPadSkin provides skin,
                ) {
                    TouchPad(
                        game.system.pad,
                        sink,
                        padModifier,
                        layout = layout,
                        editor = if (editing) PadEditor(
                            selected = selectedControl,
                            onSelect = { selectedControl = it },
                            onChange = { id, p -> draft = draft + (id to p) },
                        ) else null,
                    )
                }
            }

            if (editing) {
                EditorBar(portrait, Modifier.align(Alignment.TopCenter))
            } else {
                Box(
                    Modifier
                        .align(if (portrait) Alignment.TopEnd else Alignment.TopCenter)
                        .padding(top = 10.dp, end = if (portrait) 10.dp else 0.dp)
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.16f))
                        .clickable { menuOpen = true },
                    contentAlignment = Alignment.Center,
                ) { Icon(Icons.Filled.Menu, "Menu", tint = Color.White.copy(alpha = 0.85f)) }

                caster?.let { CastBadge(it, Modifier.align(Alignment.TopStart).padding(10.dp)) }
                if (menuOpen) PauseMenu()
                if (castPicker) CastPicker()
                if (playersOpen) hub?.let { PlayersPanel(it) { playersOpen = false } }
                hub?.let { JoinRequests(it) }  // last: shows over everything
            }
        }
    }

    private fun onOrientationChanged(portrait: Boolean) {
        if (!::retroView.isInitialized || lastPortrait == portrait) return
        lastPortrait = portrait
        reloadLayout(portrait)
        applyCastVideo(restart = false)  // the TV picture follows the new shape
        retroView.viewportAlignment = if (portrait) ViewportAlignment.TOP else ViewportAlignment.CENTER
        if (game.system == GameSystem.NDS) {
            retroView.updateVariables(*game.system.coreOptions(settings.snesCore, portrait).map { Variable(it.key, it.value) }.toTypedArray())
        }
    }

    private fun reloadLayout(portrait: Boolean) {
        padLayout = layouts.resolve(game, portrait, castLayout)
        if (editing) draft = padLayout
    }

    private fun shaderFor(f: ScreenFilter): ShaderConfig = when (f) {
        ScreenFilter.AUTO -> if (game.system == GameSystem.N64 || game.system == GameSystem.PSX) ShaderConfig.Default else ShaderConfig.Sharp
        ScreenFilter.SHARP -> ShaderConfig.Sharp
        ScreenFilter.SMOOTH -> ShaderConfig.Default
        ScreenFilter.LCD -> ShaderConfig.LCD
        ScreenFilter.CRT -> ShaderConfig.CRT
    }

    @Composable
    private fun PauseMenu() {
        val casting = caster?.status?.collectAsState()?.value?.phase.let { it == CastPhase.STREAMING || it == CastPhase.CONNECTING }
        val joined = hub?.players?.collectAsState()?.value?.size ?: 0
        val entries = listOf(
            TileMenuEntry("Resume", Icons.Filled.PlayArrow) { menuOpen = false },
            TileMenuEntry("Save state", Icons.Filled.Save) { saveState(); menuOpen = false },
            TileMenuEntry("Load state", Icons.Filled.Restore) { loadState(); menuOpen = false },
            TileMenuEntry("Speed ${gameSpeed}×", Icons.Filled.FastForward) { setSpeed(if (gameSpeed >= 3) 1 else gameSpeed + 1) },
            TileMenuEntry(if (gameMuted) "Sound off" else "Sound on", if (gameMuted) Icons.Filled.VolumeOff else Icons.Filled.VolumeUp) { setMuted(!gameMuted) },
            TileMenuEntry(filter.label, Icons.Filled.Tune) {
                filter = ScreenFilter.entries[(filter.ordinal + 1) % ScreenFilter.entries.size]
                retroView.shader = shaderFor(filter)
            },
            TileMenuEntry(if (casting) "TV connected" else "Cast to TV", if (casting) Icons.Filled.CastConnected else Icons.Filled.Cast, highlight = casting) {
                menuOpen = false; castPicker = true
            },
            TileMenuEntry(if (joined > 0) "Players (${joined + 1})" else "Players", Icons.Filled.Groups, highlight = joined > 0) {
                if (hub == null) hub = PlayerHub(this@GameActivity, game.system.pad, game.title, remoteInput)
                menuOpen = false
                playersOpen = true
            },
            TileMenuEntry("Edit layout", Icons.Filled.Edit) {
                draft = padLayout
                selectedControl = null
                menuOpen = false
                editing = true
            },
            TileMenuEntry(if (showPad) "Hide controls" else "Show controls", if (showPad) Icons.Filled.VisibilityOff else Icons.Filled.Visibility) { showPad = !showPad },
            TileMenuEntry("Reset game", Icons.Filled.RestartAlt) { retroView.reset(); menuOpen = false },
            TileMenuEntry("Quit", Icons.Filled.ExitToApp, danger = true) { finish() },
        )
        TileMenu(game.title, "Paused · ${game.system.longLabel}", entries) { menuOpen = false }
    }

    @Composable
    private fun CastPicker() = CastPickerDialog(
        caster,
        castQuality,
        castCodec,
        onQuality = { q ->
            castQuality = q
            SettingsStore.get(this).update { it.copy(castQuality = q) }
            applyCastVideo(restart = true)
        },
        onCodec = { c ->
            castCodec = c
            SettingsStore.get(this).update { it.copy(castCodec = c) }
            applyCastVideo(restart = true)
        },
        onClose = { castPicker = false },
    )

    private fun applyCastVideo(restart: Boolean) {
        val c = caster ?: return
        val (w, h) = game.system.castSize(castQuality, lastPortrait ?: isPortrait())
        c.configure(w, h, castQuality.bitrate, castCodec.sdpName)
        if (restart) c.restartVideo()
    }

    /** Toolbar shown while moving controls around. */
    @OptIn(ExperimentalLayoutApi::class)
    @Composable
    private fun EditorBar(portrait: Boolean, modifier: Modifier) {
        val id = selectedControl
        val isScreen = id == SCREEN_ID
        val current = id?.let { draft[it] ?: if (isScreen) defaultScreen(portrait) else controlInfo[it]?.default }
        Column(
            modifier
                .padding(top = 8.dp)
                .width(if (portrait) 340.dp else 430.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(Bd.Night.copy(alpha = 0.92f))
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(
                "Editing ${if (castLayout) "TV controller" else ""} ${if (portrait) "portrait" else "landscape"} layout".replace("  ", " "),
                color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.SemiBold,
            )
            if (id == null || current == null) {
                Text(
                    if (castLayout) "The TV shows the game, so this layout is just controls. Drag any control to move it; tap one to resize it."
                    else "Drag the game screen or any control to move it. Tap one to resize it.",
                    color = Bd.Muted, fontSize = 12.sp,
                )
            } else {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(if (isScreen) "Game screen" else controlInfo[id]?.label ?: id, color = Bd.Flame, fontSize = 13.sp, modifier = Modifier.weight(1f))
                    Text("Size ${(current.scale * 100).toInt()}%", color = Bd.Muted, fontSize = 12.sp)
                }
                Slider(
                    value = current.scale,
                    onValueChange = { v -> draft = draft + (id to current.copy(scale = v)) },
                    valueRange = if (isScreen) 0.4f..1f else 0.6f..1.8f,
                    colors = SliderDefaults.colors(thumbColor = Color.White, activeTrackColor = Bd.Flame, inactiveTrackColor = Bd.Glass),
                )
                if (!isScreen) {
                    EditorChip(if (current.hidden) "Show this control" else "Hide this control") {
                        draft = draft + (id to current.copy(hidden = !current.hidden))
                    }
                }
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                EditorChip("Save for this game", primary = true) {
                    layouts.saveForGame(game, portrait, draft, castLayout)
                    padLayout = draft
                    editing = false
                    toast("Layout saved for ${game.title}")
                }
                EditorChip("Save for all ${game.system.label} games") {
                    layouts.saveForSystem(game, portrait, draft, castLayout)
                    padLayout = draft
                    editing = false
                    toast("Layout saved for every ${game.system.label} game")
                }
                EditorChip("Skin: ${skinChoice.label}") {
                    val next = SkinChoice.entries[(skinChoice.ordinal + 1) % SkinChoice.entries.size]
                    skinChoice = next
                    SettingsStore.get(this@GameActivity).update { it.copy(padSkin = next) }
                }
                EditorChip("Reset") { draft = emptyMap(); selectedControl = null }
                EditorChip("Cancel") { editing = false }
            }
        }
    }

    @Composable
    private fun EditorChip(label: String, primary: Boolean = false, onClick: () -> Unit) {
        Text(
            label,
            color = if (primary) Bd.Ember else Color.White,
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium,
            modifier = Modifier
                .clip(RoundedCornerShape(50))
                .clickable(onClick = onClick)
                .background(if (primary) Color.White else Color.White.copy(alpha = 0.14f))
                .padding(horizontal = 12.dp, vertical = 7.dp),
        )
    }



    // ------------------------------------------------------------ saving

    /**
     * The resume point is tied to the exact emulator that made it (name + size of the core
     * file): a state from an older core, or from the DS core's broken fast mode, loads as a
     * black screen with sound. When the core changes, old resume points are simply ignored.
     */
    private fun resumeFile(): File {
        val lib = game.system.coreFor(settings.snesCore)
        val size = runCatching { File(applicationInfo.nativeLibraryDir, lib).length() }.getOrDefault(0L)
        return File(library.statesDir, "${game.id}.${lib.removeSuffix(".so")}-$size.resume.state")
    }

    /** DS can't resume from a snapshot reliably with the current core: it boots fresh instead. */
    private val resumeSupported get() = game.system != GameSystem.NDS

    private fun maybeResume() {
        // Clear the old untagged resume point (it may come from a previous core).
        runCatching { File(library.statesDir, "${game.id}.resume.state").delete() }
        if (!settings.resumeWhereLeft || !resumeSupported) return
        val file = resumeFile()
        if (!file.exists()) return
        lifecycleScope.launch {
            val bytes = withContext(Dispatchers.IO) { file.readBytes() }
            if (runCatching { retroView.unserializeState(bytes) }.getOrDefault(false)) {
                toast("Resumed where you left off")
            }
        }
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

    /** Saves in-game saves (SRAM), plus the resume point when leaving the game. */
    private fun persist(includeResumeState: Boolean) {
        if (!::retroView.isInitialized || !ready) return
        runCatching {
            val bytes = retroView.serializeSRAM()
            if (bytes.isNotEmpty()) library.sramFile(game.id).writeBytes(bytes)
        }
        if (includeResumeState && settings.resumeWhereLeft && resumeSupported) {
            runCatching { resumeFile().writeBytes(retroView.serializeState()) }
        }
    }

    /**
     * The current DS core keeps leftovers in memory after a game closes, so the next DS
     * game in the same session starts on a black screen. Android only loads a library
     * once per path, so for that core we load a fresh private copy each time (copies of
     * our own bundled file, nothing downloaded). Old copies are cleared on the next launch.
     */
    private fun freshCore(lib: String): String {
        if (!lib.contains("desmume")) return lib
        return runCatching {
            val src = java.io.File(applicationInfo.nativeLibraryDir, lib)
            val dir = java.io.File(codeCacheDir, "cores").apply { mkdirs() }
            dir.listFiles()?.forEach { it.delete() }   // still-mapped old copies are safe to unlink
            val copy = java.io.File(dir, "${lib.removeSuffix(".so")}-${System.nanoTime()}.so")
            src.inputStream().use { input -> copy.outputStream().use { input.copyTo(it) } }
            copy.setReadOnly()
            copy.absolutePath
        }.getOrElse { lib }
    }

    override fun onDestroy() {
        runCatching { unregisterReceiver(noisyReceiver) }
        caster?.release()
        caster = null
        hub?.stop()
        super.onDestroy()
    }

    override fun onResume() {
        super.onResume()
        resumedAt = SystemClock.elapsedRealtime()
    }

    override fun onPause() {
        if (::game.isInitialized) gameHaptics.stop()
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
            if (settings.autoHidePad) showPad = false // a controller is in use; get the touch pad out of the way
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
