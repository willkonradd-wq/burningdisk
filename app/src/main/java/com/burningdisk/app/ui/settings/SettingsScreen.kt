package com.burningdisk.app.ui.settings

import androidx.compose.material.icons.filled.Wallpaper
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material.icons.filled.Cast
import androidx.compose.material.icons.filled.TouchApp
import androidx.compose.material.icons.filled.SportsEsports
import androidx.compose.material.icons.filled.Tv
import androidx.compose.material.icons.filled.Person
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.activity.compose.BackHandler
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Info
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.burningdisk.app.data.AppSettings
import com.burningdisk.app.data.BackgroundStyle
import com.burningdisk.app.data.Motion
import com.burningdisk.app.data.OrientationMode
import com.burningdisk.app.data.ScreenFilter
import com.burningdisk.app.data.SettingsStore
import com.burningdisk.app.data.BoxArt
import com.burningdisk.app.data.SnesCore
import com.burningdisk.app.data.storeEdition
import com.burningdisk.app.data.Library
import com.burningdisk.app.data.GameSystem
import com.burningdisk.app.game.SkinChoice
import com.burningdisk.app.data.UiSounds
import com.burningdisk.app.ui.components.ProfileAvatar
import com.burningdisk.app.ui.components.AppBackground
import com.burningdisk.app.ui.theme.Bd
import com.burningdisk.app.ui.theme.Palette
import kotlinx.coroutines.launch

@Composable
fun SettingsScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val store = remember { SettingsStore.get(context) }
    val s by store.state.collectAsState()
    val scope = rememberCoroutineScope()
    var imageError by remember { mutableStateOf<String?>(null) }
    fun set(transform: (AppSettings) -> AppSettings) = store.update(transform)

    val imagePicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            imageError = runCatching { store.setBackgroundImage(uri) }.exceptionOrNull()?.let { it.message ?: "Couldn't use that picture." }
        }
    }

    // The settings page sits on the live background, so changes preview instantly.
    AppBackground {
        BoxWithConstraints(Modifier.fillMaxSize().systemBarsPadding()) {
            // Sideways or on a tablet: categories on the left, the chosen one on the right.
            // Upright: a grid of categories, each opening its own short page.
            val wide = maxWidth > 700.dp
            var current by rememberSaveable { mutableStateOf<String?>(null) }
            val shown = current ?: if (wide) categories.first().title else null
            BackHandler(enabled = !wide && current != null) { current = null }
            val version = remember {
                runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName }.getOrNull()
            }

            // Only the chosen category's section is drawn.
            @Composable
            fun Section(title: String, content: @Composable () -> Unit) {
                if (title == shown) SectionPanel(title, content)
            }

            @Composable
            fun Sections() {
                Section("Profile") {
                    ProfileEditor(s, store)
                }

                if (!storeEdition) Section("Box art") {
                    Toggle(
                        "Download box art automatically",
                        "New games get their cover from the free libretro thumbnails library. Hacks use their base game's cover.",
                        s.autoBoxArt,
                    ) { v -> set { it.copy(autoBoxArt = v) } }
                    var boxArtStatus by remember { mutableStateOf<String?>(null) }
                    SmallButton("Find box art for all games", Icons.Filled.Image) {
                        boxArtStatus = "Searching…"
                        scope.launch {
                            val library = Library.get(context)
                            val n = BoxArt.get(context).fetchAll(library)
                            boxArtStatus = if (n == 0) "No new box art found. Games named like the original (e.g. \"Pokemon Emerald\") match best."
                            else "Found box art for $n game(s)."
                        }
                    }
                    boxArtStatus?.let { Hint(it) }
                }

                Section("Display") {
                    Choice("Menu orientation", OrientationMode.entries, s.menuOrientation, { it.label }) { v -> set { it.copy(menuOrientation = v) } }
                    Choice("Game orientation", OrientationMode.entries, s.gameOrientation, { it.label }) { v -> set { it.copy(gameOrientation = v) } }
                    Hint("Portrait puts the game on top and the controls underneath. Auto-rotate follows your phone (and its rotation lock).")
                    Choice("Screen filter", ScreenFilter.entries, s.filter, { it.label }) { v -> set { it.copy(filter = v) } }
                    Hint("Auto keeps 2D games pixel-sharp and smooths 3D games.")
                }

                Section("Gameplay") {
                    if (!storeEdition) {
                        Choice("SNES emulator", SnesCore.entries, s.snesCore, { it.label }) { v -> set { it.copy(snesCore = v) } }
                        Hint("bsnes is more accurate but uses more battery. Save states don't carry over between the two; in-game saves do.")
                    }
                    Toggle(
                        "Resume where you left off",
                        "Saves a quick state when you leave a game and picks up from it next time.",
                        s.resumeWhereLeft,
                    ) { v -> set { it.copy(resumeWhereLeft = v) } }
                }

                Section("TV & friends") {
                    Hint("Pause menu → Cast to TV shows the game on a TV (Google Cast or the TV's web browser); Players lets friends join with their phones. Both stay on your local Wi-Fi.")
                    Choice("Controller orientation", OrientationMode.entries, s.castOrientation, { it.label }) { v -> set { it.copy(castOrientation = v) } }
                    Choice("TV picture", com.burningdisk.app.data.CastQuality.entries, s.castQuality, { it.label }) { v -> set { it.copy(castQuality = v) } }
                    Choice("Video format", com.burningdisk.app.data.CastCodec.entries, s.castCodec, { it.label }) { v -> set { it.copy(castCodec = v) } }
                    Toggle("Speed readout on the TV", "Frame rate and delay in the TV's corner.", s.castShowStats) { v ->
                        set { it.copy(castShowStats = v) }
                    }
                    if (!storeEdition) {
                        var appId by remember { mutableStateOf(s.castAppId) }
                        androidx.compose.material3.OutlinedTextField(
                            value = appId,
                            onValueChange = { v ->
                                appId = v.uppercase().filter { it.isLetterOrDigit() }.take(8)
                                store.update { it.copy(castAppId = appId) }
                            },
                            label = { Text("Custom Cast receiver ID (optional)") },
                            placeholder = { Text("Built-in: 07AAF72B") },
                            singleLine = true,
                            isError = appId.isNotEmpty() && !Regex("[A-Z0-9]{8}").matches(appId),
                        )
                    }
                }

                Section("Audio") {
                    Toggle("Game sound", "Turn off to play silently. You can also add a sound button to any game's controls.", !s.muteAudio) { v ->
                        set { it.copy(muteAudio = !v) }
                    }
                    MediaVolume()
                    Toggle("Low-latency audio", "Less delay between button and sound. Turn off if you hear crackling.", s.lowLatencyAudio) { v ->
                        set { it.copy(lowLatencyAudio = v) }
                    }
                    Toggle("Mute while sped up", "Silence the game at 2× and 3× speed.", s.muteWhenFast) { v -> set { it.copy(muteWhenFast = v) } }
                    Toggle("Mute when headphones disconnect", "So the game doesn't suddenly play out loud.", s.muteOnUnplug) { v ->
                        set { it.copy(muteOnUnplug = v) }
                    }
                    Toggle("Menu sounds", "Soft clicks when you move around the home screen.", s.menuSounds) { v ->
                        set { it.copy(menuSounds = v) }
                        if (v) UiSounds.get(context).play(UiSounds.Sound.CONFIRM)
                    }
                    if (s.menuSounds) {
                        SliderRow("Menu sound volume", s.menuVolume, 0f..1f, "${(s.menuVolume * 100).toInt()}%") { v -> set { it.copy(menuVolume = v) } }
                    }
                }

                Section("Touch controls") {
                    Label("Controller skin")
                    SkinPicker(s.padSkin) { v -> set { it.copy(padSkin = v) } }
                    Hint("Match console picks a look for each system, like a grey handheld body or coloured 16-bit buttons. The skin also fills the space around the game.")
                    SliderRow("Opacity", s.padOpacity, 0.2f..1f, "${(s.padOpacity * 100).toInt()}%") { v -> set { it.copy(padOpacity = v) } }
                    SliderRow("Size", s.padScale, 0.8f..1.3f, "${(s.padScale * 100).toInt()}%") { v -> set { it.copy(padScale = v) } }
                    Toggle("Vibrate on press", "Each console has its own feel: a crisp click, a soft bump or a deep thud.", s.haptics) { v -> set { it.copy(haptics = v) } }
                    Toggle("Game rumble", "Rumble Pak and two-motor pad games shake your phone, and friends' Android phones too.", s.rumble) { v -> set { it.copy(rumble = v) } }
                    SliderRow("Vibration strength", s.vibrationStrength, 0.2f..1f, "${(s.vibrationStrength * 100).toInt()}%") { v -> set { it.copy(vibrationStrength = v) } }
                    Toggle("Hide when a controller is used", "The touch pad disappears as soon as you press a button on a Bluetooth controller.", s.autoHidePad) { v ->
                        set { it.copy(autoHidePad = v) }
                    }
                }

                Section("About") {
                    Label("BurningDisk ${version ?: ""}")
                    Hint("BurningDisk is free software under the GPL-3.0. Its full source, and the source of every emulator inside it, is public at the links below.")
                    openSource.forEach { (name, licence, url) ->
                        Column {
                            Text("$name · $licence", color = Color.White, fontSize = 14.sp)
                            Hint(url)
                        }
                    }
                }

                Section("Home background") {
                    Toggle("Tilt cartridges with your phone", "The selected cartridge turns as you tilt or move your phone.", s.tiltCartridges) { v -> set { it.copy(tiltCartridges = v) } }
                    Label("Theme colour")
                    Swatches(s.palette) { p -> set { it.copy(palette = p) } }
                    Choice("Style", BackgroundStyle.entries, s.background, { it.label }) { v ->
                        if (v == BackgroundStyle.IMAGE && s.backgroundImage == null) {
                            imagePicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                        } else {
                            set { it.copy(background = v) }
                        }
                    }
                    if (s.background == BackgroundStyle.IMAGE || s.backgroundImage != null) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                            SmallButton(if (s.backgroundImage == null) "Choose picture" else "Change picture", Icons.Filled.Image) {
                                imagePicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                            }
                            if (s.backgroundImage != null) SmallButton("Remove picture", null) { store.clearBackgroundImage() }
                        }
                        imageError?.let { Text(it, color = Bd.Gold, fontSize = 12.sp) }
                        if (s.background == BackgroundStyle.IMAGE) {
                            SliderRow("Darken picture", s.backgroundDim, 0f..0.85f, "${(s.backgroundDim * 100).toInt()}%") { v -> set { it.copy(backgroundDim = v) } }
                            Toggle("Blur picture", "Keeps tiles and text easy to read.", s.backgroundBlur) { v -> set { it.copy(backgroundBlur = v) } }
                        }
                    }
                    Choice("Animation", Motion.entries, s.motion, { it.label }) { v -> set { it.copy(motion = v) } }
                    Toggle("Tint with the selected game's colour", null, s.followGameColor) { v -> set { it.copy(followGameColor = v) } }
                    Toggle("Show clock", null, s.showClock) { v -> set { it.copy(showClock = v) } }
                }

            }

            @Composable
            fun Footer() {
                Spacer(Modifier.height(8.dp))
                SmallButton("Reset all settings", null) { store.reset() }
                Spacer(Modifier.height(8.dp))
                Text("BurningDisk ${version ?: ""}", color = Bd.Muted, fontSize = 12.sp)
            }

            @Composable
            fun Header(title: String, back: () -> Unit) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = back) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back", tint = Color.White) }
                    Text(title, style = MaterialTheme.typography.headlineSmall, color = Color.White)
                }
            }

            when {
                wide -> Row(Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    Column(Modifier.width(250.dp).fillMaxHeight().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Header("Settings", onBack)
                        categories.forEach { c -> CategoryRow(c, selected = c.title == shown) { current = c.title } }
                        Footer()
                    }
                    Column(Modifier.weight(1f).fillMaxHeight().verticalScroll(rememberScrollState()).padding(top = 8.dp)) {
                        Sections()
                        Spacer(Modifier.height(24.dp))
                    }
                }
                shown == null -> Column(
                    Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Header("Settings", onBack)
                    categories.chunked(2).forEach { row ->
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            row.forEach { c -> CategoryTile(c, Modifier.weight(1f)) { current = c.title } }
                            if (row.size == 1) Spacer(Modifier.weight(1f))
                        }
                    }
                    Footer()
                }
                else -> Column(
                    Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp),
                ) {
                    Header(shown, { current = null })
                    Spacer(Modifier.height(8.dp))
                    Sections()
                    Spacer(Modifier.height(24.dp))
                }
            }
        }
    }
}

private class SettingsCategory(val title: String, val summary: String, val icon: ImageVector)

private val categories: List<SettingsCategory> get() = buildList {
    add(SettingsCategory("Profile", "Name and picture", Icons.Filled.Person))
    add(SettingsCategory("Display", "Screen and filters", Icons.Filled.Tv))
    add(SettingsCategory("Gameplay", "Play, saves and speed", Icons.Filled.SportsEsports))
    add(SettingsCategory("Touch controls", "Skins and layout", Icons.Filled.TouchApp))
    add(SettingsCategory("TV & friends", "Casting and players", Icons.Filled.Cast))
    add(SettingsCategory("Audio", "Sound and volume", Icons.Filled.VolumeUp))
    add(SettingsCategory("Home background", "Theme, motion, clock", Icons.Filled.Wallpaper))
    if (!storeEdition) add(SettingsCategory("Box art", "Covers from the web", Icons.Filled.Image))
    add(SettingsCategory("About", "Version and licences", Icons.Filled.Info))
}

/** Open-source parts inside the app, with their licence and where the source lives. */
private val openSource: List<Triple<String, String, String>> get() = buildList {
    add(Triple("BurningDisk", "GPL-3.0", "github.com/willkonradd-wq/burningdisk"))
    add(Triple("LibretroDroid", "GPL-3.0", "github.com/Swordfish90/LibretroDroid"))
    add(Triple("bsnes", "GPL-3.0", "github.com/libretro/bsnes-libretro"))
    add(Triple("mGBA", "MPL-2.0", "github.com/libretro/mgba"))
    add(Triple("Gambatte", "GPL-2.0", "github.com/libretro/gambatte-libretro"))
    add(Triple("FCEUmm", "GPL-2.0", "github.com/libretro/libretro-fceumm"))
    add(Triple("DeSmuME", "GPL-2.0", "github.com/libretro/desmume"))
    add(Triple("Mupen64Plus-Next", "GPL-2.0", "github.com/libretro/mupen64plus-libretro-nx"))
    add(Triple("PCSX ReARMed", "GPL-2.0", "github.com/libretro/pcsx_rearmed"))
    if (!storeEdition) add(Triple("Snes9x", "Non-commercial", "github.com/libretro/snes9x"))
    add(Triple("WebRTC", "BSD-3-Clause", "webrtc.googlesource.com/src"))
    add(Triple("AndroidX and Jetpack Compose", "Apache-2.0", "developer.android.com/jetpack/androidx"))
}

/** A big tile in the upright category grid, styled like the pause menu's tiles. */
@Composable
private fun CategoryTile(c: SettingsCategory, modifier: Modifier, onClick: () -> Unit) {
    Column(
        modifier
            .clip(RoundedCornerShape(14.dp))
            .background(Bd.Panel)
            .border(1.dp, Color.White.copy(alpha = 0.08f), RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Icon(c.icon, null, tint = Bd.Flame, modifier = Modifier.size(26.dp))
        Text(c.title, color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
        Text(c.summary, color = Bd.Muted, fontSize = 12.sp, maxLines = 1)
    }
}

/** A row in the sideways category list. */
@Composable
private fun CategoryRow(c: SettingsCategory, selected: Boolean, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(if (selected) Bd.Flame.copy(alpha = 0.25f) else Bd.Panel)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(c.icon, null, tint = if (selected) Color.White else Bd.Flame, modifier = Modifier.size(22.dp))
        Spacer(Modifier.width(10.dp))
        Column {
            Text(c.title, color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
            Text(c.summary, color = Bd.Muted, fontSize = 11.sp, maxLines = 1)
        }
    }
}

// ------------------------------------------------------------------ building blocks

@Composable
private fun SectionPanel(title: String, content: @Composable () -> Unit) {
    Column(
        Modifier
            .fillMaxWidth()
            .padding(bottom = 12.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(Bd.Panel)
            .border(1.dp, Color.White.copy(alpha = 0.08f), RoundedCornerShape(14.dp))
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(title.uppercase(), style = MaterialTheme.typography.labelSmall, color = Bd.Flame)
        content()
    }
}

@Composable
private fun Label(text: String) = Text(text, color = Color.White, fontSize = 15.sp)

@Composable
private fun Hint(text: String) = Text(text, color = Bd.Muted, fontSize = 12.sp)

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun <T> Choice(label: String, options: List<T>, selected: T, name: (T) -> String, onSelect: (T) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Label(label)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            options.forEach { o ->
                val on = o == selected
                Text(
                    name(o),
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .clickable { onSelect(o) }
                        .background(if (on) Color.White else Bd.Glass)
                        .padding(horizontal = 14.dp, vertical = 7.dp),
                    color = if (on) Bd.Ember else Color.White,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                )
            }
        }
    }
}

@Composable
private fun Toggle(label: String, description: String?, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).clickable { onChange(!checked) },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f).padding(end = 12.dp)) {
            Label(label)
            if (description != null) Hint(description)
        }
        Switch(
            checked = checked,
            onCheckedChange = onChange,
            colors = SwitchDefaults.colors(checkedTrackColor = Bd.Flame, checkedThumbColor = Color.White),
        )
    }
}

@Composable
private fun SliderRow(label: String, value: Float, range: ClosedFloatingPointRange<Float>, valueText: String, onChange: (Float) -> Unit) {
    Column {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Label(label)
            Spacer(Modifier.weight(1f))
            Text(valueText, color = Bd.Muted, fontSize = 13.sp)
        }
        Slider(
            value = value,
            onValueChange = onChange,
            valueRange = range,
            colors = SliderDefaults.colors(thumbColor = Color.White, activeTrackColor = Bd.Flame, inactiveTrackColor = Bd.Glass),
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Swatches(selected: Palette, onSelect: (Palette) -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Palette.entries.forEach { p ->
            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.clickable { onSelect(p) }) {
                Box(
                    Modifier
                        .size(44.dp)
                        .clip(CircleShape)
                        .background(Brush.linearGradient(listOf(p.flame, p.ember, p.deep)))
                        .border(if (p == selected) 2.dp else 1.dp, if (p == selected) Color.White else Color.White.copy(alpha = 0.25f), CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    if (p == selected) Icon(Icons.Filled.Check, null, tint = Color.White, modifier = Modifier.size(20.dp))
                }
                Spacer(Modifier.height(4.dp))
                Text(p.label, color = if (p == selected) Color.White else Bd.Muted, fontSize = 11.sp)
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SkinPicker(selected: SkinChoice, onSelect: (SkinChoice) -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        SkinChoice.entries.forEach { choice ->
            // Preview using a typical console for "Match console".
            val skin = choice.resolve(GameSystem.SNES)
            val on = choice == selected
            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.clickable { onSelect(choice) }) {
                Box(
                    Modifier
                        .size(width = 70.dp, height = 46.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(Brush.verticalGradient(skin.backdrop))
                        .border(if (on) 2.dp else 1.dp, if (on) Color.White else Color.White.copy(alpha = 0.25f), RoundedCornerShape(10.dp)),
                    contentAlignment = Alignment.Center,
                ) {
                    if (choice == SkinChoice.AUTO) {
                        Text("Auto", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    } else {
                        Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                            listOf("Y", "A").forEach { b ->
                                Box(
                                    Modifier.size(16.dp).clip(CircleShape).background(skin.fillFor(b)).border(1.dp, skin.edge, CircleShape),
                                )
                            }
                        }
                    }
                }
                Spacer(Modifier.height(4.dp))
                Text(choice.label, color = if (on) Color.White else Bd.Muted, fontSize = 11.sp)
            }
        }
    }
}

/** Phone media volume (games play on the media stream). */
@Composable
private fun MediaVolume() {
    val context = LocalContext.current
    val audio = remember { context.getSystemService(android.content.Context.AUDIO_SERVICE) as android.media.AudioManager }
    val max = remember { audio.getStreamMaxVolume(android.media.AudioManager.STREAM_MUSIC).coerceAtLeast(1) }
    var level by remember { mutableStateOf(audio.getStreamVolume(android.media.AudioManager.STREAM_MUSIC).toFloat()) }
    SliderRow("Volume (phone media volume)", level, 0f..max.toFloat(), "${(level / max * 100).toInt()}%") { v ->
        level = v
        audio.setStreamVolume(android.media.AudioManager.STREAM_MUSIC, v.toInt(), 0)
    }
}

@Composable
private fun ProfileEditor(s: AppSettings, store: SettingsStore) {
    val scope = rememberCoroutineScope()
    var error by remember { mutableStateOf<String?>(null) }
    var name by remember { mutableStateOf(s.profileName) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri: Uri? ->
        if (uri != null) scope.launch {
            error = runCatching { store.setProfileImage(uri) }.exceptionOrNull()?.let { it.message ?: "Couldn't use that picture." }
        }
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        ProfileAvatar(s.profileImage, 64.dp) {
            picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
        }
        Spacer(Modifier.width(14.dp))
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SmallButton(if (s.profileImage == null) "Choose picture" else "Change picture", Icons.Filled.Image) {
                    picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                }
                if (s.profileImage != null) SmallButton("Remove", null) { store.clearProfileImage() }
            }
            androidx.compose.material3.OutlinedTextField(
                value = name,
                onValueChange = { v -> name = v.take(20); store.update { it.copy(profileName = name.trim()) } },
                label = { Text("Name (shown next to your picture)") },
                singleLine = true,
            )
        }
    }
    error?.let { Text(it, color = Bd.Gold, fontSize = 12.sp) }
}

@Composable
private fun SmallButton(label: String, icon: androidx.compose.ui.graphics.vector.ImageVector?, onClick: () -> Unit) {
    Row(
        Modifier
            .clip(RoundedCornerShape(50))
            .clickable(onClick = onClick)
            .background(Bd.Glass)
            .padding(horizontal = 14.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            Icon(icon, null, tint = Color.White, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(6.dp))
        }
        Text(label, color = Color.White, fontSize = 13.sp)
    }
}
