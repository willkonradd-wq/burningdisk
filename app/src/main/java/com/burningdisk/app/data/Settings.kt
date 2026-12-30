package com.burningdisk.app.data

import android.app.Activity
import android.content.Context
import android.content.pm.ActivityInfo
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import com.burningdisk.app.game.SkinChoice
import com.burningdisk.app.ui.theme.Bd
import com.burningdisk.app.ui.theme.Palette
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

enum class OrientationMode(val label: String) {
    AUTO("Auto-rotate"), LANDSCAPE("Landscape"), PORTRAIT("Portrait");

    fun apply(activity: Activity) {
        activity.requestedOrientation = when (this) {
            AUTO -> ActivityInfo.SCREEN_ORIENTATION_FULL_USER
            LANDSCAPE -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            PORTRAIT -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT
        }
    }
}

enum class ScreenFilter(val label: String) {
    AUTO("Auto"), SHARP("Sharp pixels"), SMOOTH("Smooth"), LCD("LCD grid"), CRT("CRT scanlines")
}

/** Size of the picture sent to a TV. Smaller pictures reach the screen sooner. */
enum class CastQuality(val label: String, val maxWidth: Int, val maxHeight: Int, val bitrate: Int) {
    /** 0×0 = the console's own resolution: tiny frames, the TV scales them up with sharp pixels. */
    FAST("Fastest · pixel-perfect", 0, 0, 2_000_000),
    BALANCED("Balanced", 960, 640, 6_000_000),
    SHARP("Sharpest", 1280, 960, 10_000_000),
}

/** Video format for casting; which one a TV decodes faster varies, so it's a choice. */
enum class CastCodec(val label: String, val sdpName: String) {
    H264("H.264 (hardware)", "H264"),
    VP8("VP8 (low delay)", "VP8"),
}

enum class BackgroundStyle(val label: String) {
    WAVES("Waves"), EMBERS("Embers"), GRADIENT("Gradient"),
    SYNTHWAVE("Retro grid"), STARFIELD("Warp stars"), PIXELS("Pixel rain"),
    AURORA("Aurora"), CRT("CRT glow"), BOKEH("Bokeh"),
    IMAGE("My image")
}

/** How the home shelf is ordered. */
enum class LibrarySort(val label: String) {
    RECENT("Recently played"), AZ("A to Z"), ADDED("Date added"), PLAYTIME("Time played"), CONSOLE("Console")
}

enum class Motion(val label: String, val speed: Float) {
    OFF("Off", 0f), SLOW("Slow", 0.5f), NORMAL("Normal", 1f), FAST("Fast", 1.8f)
}

@Serializable
data class AppSettings(
    // Display
    val menuOrientation: OrientationMode = OrientationMode.LANDSCAPE,
    val gameOrientation: OrientationMode = OrientationMode.AUTO,
    val filter: ScreenFilter = ScreenFilter.AUTO,
    // Gameplay
    val fastForwardSpeed: Int = 2,
    val resumeWhereLeft: Boolean = true,
    val muteAudio: Boolean = false,
    // Audio
    val lowLatencyAudio: Boolean = true,
    val muteWhenFast: Boolean = false,
    val muteOnUnplug: Boolean = true,
    val menuSounds: Boolean = true,
    val menuVolume: Float = 0.6f,
    // Profile
    val profileImage: String? = null,
    val profileName: String = "",
    // Touch controls
    val padOpacity: Float = 0.75f,
    val padScale: Float = 1.0f,
    val haptics: Boolean = true,
    /** The game's own rumble (Rumble Pak, two-motor pads, rumble carts). */
    val rumble: Boolean = true,
    /** 0..1: how strong presses and rumble feel. */
    val vibrationStrength: Float = 0.8f,
    /** The selected cartridge on the home screen follows how you tilt the phone. */
    val tiltCartridges: Boolean = true,
    val autoHidePad: Boolean = true,
    val padSkin: SkinChoice = SkinChoice.AUTO,
    val snesCore: SnesCore = SnesCore.SNES9X,
    // Home background
    val palette: Palette = Palette.CRIMSON,
    val background: BackgroundStyle = BackgroundStyle.WAVES,
    val motion: Motion = Motion.NORMAL,
    val followGameColor: Boolean = true,
    val backgroundImage: String? = null,
    val backgroundDim: Float = 0.45f,
    val backgroundBlur: Boolean = true,
    val showClock: Boolean = true,
    // Box art
    val autoBoxArt: Boolean = true,
    // Library shelf: order, and which consoles to show (empty = all)
    val librarySort: LibrarySort = LibrarySort.RECENT,
    val libraryConsoles: Set<GameSystem> = emptySet(),
    // TV casting (friends edition): the Cast receiver ID from cast.google.com/publish
    val castAppId: String = "",
    val castShowStats: Boolean = true,
    val castQuality: CastQuality = CastQuality.FAST,
    // VP8 measured faster than H.264 on every TV tried (no hardware frame buffering).
    val castCodec: CastCodec = CastCodec.VP8,
    /** How the phone is held while it's only a controller for the TV. */
    val castOrientation: OrientationMode = OrientationMode.LANDSCAPE,
)

/** Persists [AppSettings] as JSON in SharedPreferences and exposes it as a flow. */
class SettingsStore private constructor(private val context: Context) {
    private val prefs = context.getSharedPreferences("settings", Context.MODE_PRIVATE)
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val _state = MutableStateFlow(load())
    val state: StateFlow<AppSettings> = _state.asStateFlow()

    /** Bumped whenever the background image file changes, so it gets reloaded. */
    val imageVersion = MutableStateFlow(0)

    private fun load(): AppSettings {
        val raw = prefs.getString("json", null) ?: return AppSettings()
        return runCatching { json.decodeFromString(AppSettings.serializer(), raw) }.getOrElse {
            // Keep the unreadable copy rather than losing everything on the next save.
            prefs.edit().putString("json.unreadable", raw).apply()
            AppSettings()
        }
    }

    fun update(transform: (AppSettings) -> AppSettings) {
        val next = transform(_state.value)
        _state.value = next
        Bd.palette = next.palette
        prefs.edit().putString("json", json.encodeToString(AppSettings.serializer(), next)).apply()
    }

    /**
     * Picks up settings another process saved: a DS game runs in its own (see DsGameActivity).
     * Without this, the next change made here would also write our old copy over the game's.
     * MODE_MULTI_PROCESS is what makes Android re-read the file if it changed on disk; it
     * does nothing while a write of our own is still on its way there.
     */
    @Suppress("DEPRECATION")
    fun reload() {
        val fresh = context.getSharedPreferences("settings", Context.MODE_MULTI_PROCESS)
        val raw = fresh.getString("json", null) ?: return
        val next = runCatching { json.decodeFromString(AppSettings.serializer(), raw) }.getOrNull() ?: return
        _state.value = next
        Bd.palette = next.palette
    }

    fun reset() = update {
        AppSettings(backgroundImage = it.backgroundImage, profileImage = it.profileImage, profileName = it.profileName)
    }

    /** Copies a picked picture into app storage, scaled down to a sensible size. */
    suspend fun setBackgroundImage(uri: Uri) = withContext(Dispatchers.IO) {
        val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(uri)!!.use { BitmapFactory.decodeStream(it, null, opts) }
        var sample = 1
        while (maxOf(opts.outWidth, opts.outHeight) / sample > 2400) sample *= 2
        val bitmap = context.contentResolver.openInputStream(uri)!!.use {
            BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample })
        } ?: throw IllegalArgumentException("That file isn't a picture BurningDisk can open.")
        val file = File(context.filesDir, "background.jpg")
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG, 90, it) }
        bitmap.recycle()
        update { it.copy(backgroundImage = file.absolutePath, background = BackgroundStyle.IMAGE) }
        imageVersion.value++
    }

    /** Saves a picked picture as the profile picture (square-ish, small). */
    suspend fun setProfileImage(uri: Uri) = withContext(Dispatchers.IO) {
        val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(uri)!!.use { BitmapFactory.decodeStream(it, null, opts) }
        var sample = 1
        while (maxOf(opts.outWidth, opts.outHeight) / sample > 600) sample *= 2
        val bitmap = context.contentResolver.openInputStream(uri)!!.use {
            BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample })
        } ?: throw IllegalArgumentException("That file isn't a picture BurningDisk can open.")
        state.value.profileImage?.let { File(it).delete() }
        // New name each time so the picture reloads everywhere.
        val file = File(context.filesDir, "profile_${System.currentTimeMillis()}.jpg")
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG, 90, it) }
        bitmap.recycle()
        update { it.copy(profileImage = file.absolutePath) }
    }

    fun clearProfileImage() {
        state.value.profileImage?.let { File(it).delete() }
        update { it.copy(profileImage = null) }
    }

    fun clearBackgroundImage() {
        state.value.backgroundImage?.let { File(it).delete() }
        update {
            it.copy(
                backgroundImage = null,
                background = if (it.background == BackgroundStyle.IMAGE) BackgroundStyle.WAVES else it.background,
            )
        }
    }

    companion object {
        @Volatile private var instance: SettingsStore? = null

        fun get(context: Context): SettingsStore =
            instance ?: synchronized(this) {
                instance ?: SettingsStore(context.applicationContext).also {
                    instance = it
                    Bd.palette = it.state.value.palette
                }
            }
    }
}
