package com.burningdisk.app.ui.settings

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
        Column(
            Modifier
                .fillMaxSize()
                .systemBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Column(Modifier.widthIn(max = 820.dp).fillMaxWidth()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back", tint = Color.White) }
                    Text("Settings", style = MaterialTheme.typography.headlineSmall, color = Color.White)
                }
                Spacer(Modifier.height(8.dp))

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
                    Hint("Auto keeps 2D games pixel-sharp and smooths N64 and PS1.")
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

                if (!storeEdition) Section("TV casting") {
                    var appId by remember { mutableStateOf(s.castAppId) }
                    val valid = Regex("[A-Z0-9]{8}").matches(appId)
                    Hint("Play on a TV with Google Cast built in while your phone stays the controller. Pick Cast to TV from a game's pause menu.")
                    androidx.compose.material3.OutlinedTextField(
                        value = appId,
                        onValueChange = { v ->
                            appId = v.uppercase().filter { it.isLetterOrDigit() }.take(8)
                            store.update { it.copy(castAppId = appId) }
                        },
                        label = { Text("Cast receiver ID") },
                        placeholder = { Text("e.g. A1B2C3D4") },
                        singleLine = true,
                        isError = appId.isNotEmpty() && !valid,
                    )
                    Hint(
                        when {
                            appId.isEmpty() -> "The 8-character Application ID from cast.google.com/publish (receiver URL willkonradd-wq.github.io/burningdisk/cast/)."
                            !valid -> "Should be 8 letters or numbers."
                            else -> "Ready. If casting was already used since the app opened, close and reopen BurningDisk once."
                        },
                    )
                    Choice("Controller orientation", OrientationMode.entries, s.castOrientation, { it.label }) { v -> set { it.copy(castOrientation = v) } }
                    Hint("While casting, the phone shows only the controls, with their own layout. Change it from the pause menu → Edit control layout while connected.")
                    Choice("TV picture", com.burningdisk.app.data.CastQuality.entries, s.castQuality, { it.label }) { v -> set { it.copy(castQuality = v) } }
                    Hint("Fastest sends a smaller picture that the TV decodes sooner, for the quickest controls. Sharpest looks best on big TVs.")
                    Choice("Video format", com.burningdisk.app.data.CastCodec.entries, s.castCodec, { it.label }) { v -> set { it.copy(castCodec = v) } }
                    Hint("Some TVs decode one faster than the other. Compare the delay readout on your TV. You can also switch both from the Cast to TV panel while playing.")
                    Toggle("Show speed readout on the TV", "Frame rate and delay in the corner of the TV, for testing.", s.castShowStats) { v ->
                        set { it.copy(castShowStats = v) }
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
                    Hint("Match console picks a look for each system, like the Game Boy's grey body or coloured Super buttons. The skin also fills the space around the game.")
                    SliderRow("Opacity", s.padOpacity, 0.2f..1f, "${(s.padOpacity * 100).toInt()}%") { v -> set { it.copy(padOpacity = v) } }
                    SliderRow("Size", s.padScale, 0.8f..1.3f, "${(s.padScale * 100).toInt()}%") { v -> set { it.copy(padScale = v) } }
                    Toggle("Vibrate on press", null, s.haptics) { v -> set { it.copy(haptics = v) } }
                    Toggle("Hide when a controller is used", "The touch pad disappears as soon as you press a button on a Bluetooth controller.", s.autoHidePad) { v ->
                        set { it.copy(autoHidePad = v) }
                    }
                }

                Section("Home background") {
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

                Spacer(Modifier.height(4.dp))
                SmallButton("Reset all settings", null) { store.reset() }
                Spacer(Modifier.height(12.dp))
                val version = remember {
                    runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName }.getOrNull()
                }
                Text("BurningDisk ${version ?: ""}", color = Bd.Muted, fontSize = 12.sp)
                Spacer(Modifier.height(30.dp))
            }
        }
    }
}

// ------------------------------------------------------------------ building blocks

@Composable
private fun Section(title: String, content: @Composable () -> Unit) {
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
