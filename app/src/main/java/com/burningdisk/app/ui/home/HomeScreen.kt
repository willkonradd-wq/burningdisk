package com.burningdisk.app.ui.home

import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.TravelExplore
import androidx.compose.material.icons.filled.HideImage
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DeleteForever
import androidx.compose.material.icons.filled.Tune
import androidx.compose.foundation.layout.imePadding
import androidx.compose.material3.OutlinedTextFieldDefaults
import com.burningdisk.app.data.discImportTip
import com.burningdisk.app.data.supportedSystemsText
import com.burningdisk.app.data.longLabel
import com.burningdisk.app.data.label
import com.burningdisk.app.ui.components.AddGamesArt
import com.burningdisk.app.ui.components.TileMenu
import com.burningdisk.app.ui.components.TileMenuEntry
import androidx.compose.ui.res.painterResource
import androidx.compose.foundation.Image
import androidx.compose.material.icons.filled.Menu
import android.view.KeyEvent as AndroidKeyEvent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.result.PickVisualMediaRequest
import android.net.Uri
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Save
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.snapshotFlow
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.ui.input.pointer.pointerInput
import com.burningdisk.app.data.blurb
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.key.nativeKeyCode
import androidx.compose.ui.input.key.key
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import android.content.res.Configuration
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.burningdisk.app.data.Game
import com.burningdisk.app.data.Library
import com.burningdisk.app.ui.components.GameArt
import com.burningdisk.app.ui.components.CartridgeArt
import com.burningdisk.app.ui.components.ProfileAvatar
import com.burningdisk.app.ui.components.GlassPanel
import com.burningdisk.app.ui.components.TagChip
import com.burningdisk.app.ui.components.AppBackground
import com.burningdisk.app.data.SettingsStore
import com.burningdisk.app.data.BoxArt
import com.burningdisk.app.data.storeEdition
import com.burningdisk.app.data.UiSounds
import com.burningdisk.app.ui.theme.Bd
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun HomeScreen(
    onPlay: (Game) -> Unit,
    onDiscover: () -> Unit,
    onPatch: () -> Unit,
    onBaseRoms: () -> Unit,
    onSettings: () -> Unit,
    onPatchFile: (Uri) -> Unit,
    onSaves: () -> Unit,
) {
    val context = LocalContext.current
    val library = remember { Library.get(context) }
    val data by library.data.collectAsState()
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }

    val settingsStore = remember { SettingsStore.get(context) }
    val settings by settingsStore.state.collectAsState()
    // The shelf, in the order and with the consoles picked in the Library panel.
    val games = remember(data.games, settings.librarySort, settings.libraryConsoles) {
        organize(data.games, settings.librarySort, settings.libraryConsoles)
    }
    var libraryPanel by remember { mutableStateOf(false) }
    // Index 0 is the "Add games" tile; games start at 1.
    var focused by remember { mutableIntStateOf(if (data.games.isEmpty()) 0 else 1) }
    if (focused > games.size) focused = games.size
    val focusedGame = games.getOrNull(focused - 1)
    val sounds = remember { UiSounds.get(context) }
    var firstFocus by remember { mutableStateOf(true) }
    LaunchedEffect(focused) { if (firstFocus) firstFocus = false else sounds.play(UiSounds.Sound.MOVE) }
    val play: (Game) -> Unit = { g ->
        sounds.play(UiSounds.Sound.CONFIRM)
        onPlay(g)
    }
    var optionsFor by remember { mutableStateOf<Game?>(null) }

    val importer = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isEmpty()) return@rememberLauncherForActivityResult
        scope.launch {
            val result = runCatching { library.importGames(uris) }
            val r = result.getOrNull()
            if (r?.patch != null) {
                // They picked a hack patch: open the patcher with it.
                onPatchFile(r.patch)
                return@launch
            }
            val msg = when {
                r == null -> "Import failed: ${result.exceptionOrNull()?.message}"
                r.added.isEmpty() -> "No playable games found in that file. $supportedSystemsText"
                r.skipped.isNotEmpty() -> "Added ${r.added.size} game(s). Skipped ${r.skipped.size} unsupported file(s)."
                else -> "Added ${r.added.size} game(s)."
            }
            if (r != null && r.added.isNotEmpty()) {
                focused = 1
                BoxArt.get(context).fetchInBackground(r.added, library)
            }
            snackbar.showSnackbar(msg)
        }
    }
    fun importGames() = importer.launch(arrayOf("*/*"))

    val listState = rememberLazyListState()
    LaunchedEffect(focused) { listState.animateScrollToItem(maxOf(0, focused - 1)) }

    val keyFocus = remember { FocusRequester() }
    var homeMenu by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { runCatching { keyFocus.requestFocus() } }

    val portrait = LocalConfiguration.current.orientation == Configuration.ORIENTATION_PORTRAIT

    // Portrait shelf: one page per game, then "Add games". Kept in step with [focused].
    fun pageFor(f: Int) = if (f == 0) games.size else f - 1
    val pager = rememberPagerState(initialPage = pageFor(focused)) { games.size + 1 }
    LaunchedEffect(portrait, games.size) {
        if (!portrait) return@LaunchedEffect
        pager.scrollToPage(pageFor(focused)) // keep the game picked in landscape
        snapshotFlow { pager.currentPage }.collect { page ->
            focused = if (page < games.size) page + 1 else 0
        }
    }
    LaunchedEffect(focused, games.size, portrait) {
        if (!portrait) return@LaunchedEffect
        val target = pageFor(focused)
        if (pager.currentPage != target) pager.animateScrollToPage(target)
    }

    val tint by animateColorAsState(focusedGame?.system?.accent ?: Bd.Ember, tween(600), label = "tint")

    AppBackground(
        tint = tint,
        modifier = Modifier
            .focusRequester(keyFocus)
            .focusable()
            .onKeyEvent { e ->
                if (e.type != KeyEventType.KeyDown) return@onKeyEvent false
                when (e.key.nativeKeyCode) {
                    AndroidKeyEvent.KEYCODE_DPAD_RIGHT -> { focused = minOf(games.size, focused + 1); true }
                    AndroidKeyEvent.KEYCODE_DPAD_LEFT -> { focused = maxOf(0, focused - 1); true }
                    AndroidKeyEvent.KEYCODE_BUTTON_A, AndroidKeyEvent.KEYCODE_ENTER,
                    AndroidKeyEvent.KEYCODE_DPAD_CENTER -> {
                        if (focusedGame != null) play(focusedGame) else importGames(); true
                    }
                    AndroidKeyEvent.KEYCODE_BUTTON_Y, AndroidKeyEvent.KEYCODE_MENU -> {
                        optionsFor = focusedGame; true
                    }
                    else -> false
                }
            },
    ) {
        if (portrait) {
            PortraitHome(
                games = games,
                total = data.games.size,
                filtered = settings.libraryConsoles.isNotEmpty(),
                onLibrary = { libraryPanel = true },
                pager = pager,
                topBar = { TopBar({ homeMenu = true }, showClock = settings.showClock) },
                onPlay = play,
                onOptions = { optionsFor = it },
                onImport = { importGames() },
                onPatch = onPatch,
                onDiscover = onDiscover,
                tiltEnabled = settings.tiltCartridges,
            )
        } else Column(
            Modifier
                .fillMaxSize()
                .systemBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 28.dp, vertical = 14.dp),
        ) {
            TopBar({ homeMenu = true }, showClock = settings.showClock)
            Spacer(Modifier.height(14.dp))
            LibraryHeader(games.size, data.games.size, settings.libraryConsoles.isNotEmpty(), settings.librarySort.label) { libraryPanel = true }
            Spacer(Modifier.height(8.dp))

            // ------------------------------------------------ the tile row
            LazyRow(
                state = listState,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.Top,
                contentPadding = PaddingValues(end = 200.dp),
                modifier = Modifier.fillMaxWidth().height(150.dp),
            ) {
                item(key = "add") {
                    Tile(
                        focused = focused == 0,
                        onClick = { if (focused == 0) importGames() else focused = 0 },
                        title = "Add games",
                        subtitle = "Import ROMs",
                    ) { size ->
                        AddGamesArt(Modifier.size(size))
                    }
                }
                itemsIndexed(games, key = { _, g -> g.id }) { i, game ->
                    val isFocused = focused == i + 1
                    Tile(
                        focused = isFocused,
                        onClick = { if (isFocused) play(game) else focused = i + 1 },
                        title = game.title,
                        subtitle = game.system.longLabel,
                    ) { size ->
                        CartridgeArt(game, Modifier.size(size), idle = isFocused)
                    }
                }
            }

            Spacer(Modifier.height(10.dp))

            // ------------------------------------------------ actions + info
            // Swipe left or right anywhere down here to move between games.
            var swipe by remember { mutableFloatStateOf(0f) }
            Column(
                Modifier.pointerInput(games.size) {
                    detectHorizontalDragGestures(
                        onDragStart = { swipe = 0f },
                        onDragEnd = {
                            if (swipe < -60f) focused = minOf(games.size, focused + 1)
                            if (swipe > 60f) focused = maxOf(0, focused - 1)
                        },
                    ) { _, dx -> swipe += dx }
                },
            ) {
            if (focusedGame != null) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    PillButton("Start", Icons.Filled.PlayArrow, primary = true) { play(focusedGame) }
                    PillButton("Options", Icons.Filled.MoreHoriz) { optionsFor = focusedGame }
                }
                Spacer(Modifier.height(12.dp))
                InfoCards(focusedGame, stacked = false)
            } else {
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    PillButton("Import games", Icons.Filled.Add, primary = true) { importGames() }
                    PillButton("Patch a hack", Icons.Filled.AutoFixHigh) { onPatch() }
                    if (!storeEdition) PillButton("Browse hacks", Icons.Filled.Explore) { onDiscover() }
                }
                Spacer(Modifier.height(12.dp))
                GlassPanel(Modifier.widthIn(max = 520.dp)) {
                    Text(
                        if (games.isEmpty())
                            "Welcome to BurningDisk. Import your own ROMs, or add a clean base ROM and patch a hack onto it. $supportedSystemsText"
                        else "Import more games: pick one or several files. $discImportTip",
                        color = Bd.Muted,
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            }
            }
        }
        SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter).padding(16.dp))

        if (libraryPanel) {
            LibraryPanel(
                all = data.games,
                sort = settings.librarySort,
                consoles = settings.libraryConsoles,
                onSort = { v -> settingsStore.update { it.copy(librarySort = v) }; focused = if (games.isEmpty()) 0 else 1 },
                onConsoles = { v -> settingsStore.update { it.copy(libraryConsoles = v) }; focused = 1 },
                onDismiss = { libraryPanel = false },
            )
        }

        // The home menu: same tile grid as the in-game pause menu.
        if (homeMenu) {
            val entries = buildList {
                add(TileMenuEntry("Add games", Icons.Filled.Add) { homeMenu = false; importGames() })
                add(TileMenuEntry("Patch a game", Icons.Filled.AutoFixHigh) { homeMenu = false; onPatch() })
                add(TileMenuEntry("Saves", Icons.Filled.Save) { homeMenu = false; onSaves() })
                add(TileMenuEntry("Base ROMs", Icons.Filled.Inventory2) { homeMenu = false; onBaseRoms() })
                if (!storeEdition) add(TileMenuEntry("Discover", Icons.Filled.Explore) { homeMenu = false; onDiscover() })
                add(TileMenuEntry("Settings", Icons.Filled.Settings) { homeMenu = false; onSettings() })
            }
            TileMenu("BurningDisk", "${games.size} game${if (games.size == 1) "" else "s"}", entries) { homeMenu = false }
        }
    }

    optionsFor?.let { picked ->
        // Read the live copy so a new box art shows up straight away in the dialog.
        val game = data.games.firstOrNull { it.id == picked.id } ?: picked
        GameOptionsDialog(
            game = game,
            onDismiss = { optionsFor = null },
            onSave = { updated -> scope.launch { library.updateGame(updated.copy(coverPath = game.coverPath)) }; optionsFor = null },
            onDelete = { scope.launch { library.deleteGame(game.id) }; optionsFor = null },
            onCover = { uri ->
                scope.launch {
                    runCatching { library.setCover(game.id, uri) }
                        .onFailure { snackbar.showSnackbar(it.message ?: "Couldn't use that picture.") }
                }
            },
            onRemoveCover = { scope.launch { library.removeCover(game.id) } },
            onFindCover = {
                scope.launch {
                    val found = BoxArt.get(context).fetchFor(game, library)
                    if (!found) snackbar.showSnackbar("No box art found for ${game.title}. Try renaming it to the game's full name.")
                }
            },
        )
    }
}

@Composable
private fun TopBar(onMenu: () -> Unit, showClock: Boolean) {
    var now by remember { mutableStateOf(LocalTime.now()) }
    LaunchedEffect(Unit) { while (true) { now = LocalTime.now(); delay(15_000) } }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        // Everything besides the games lives behind the menu button.
        Icon(
            Icons.Filled.Menu, "Menu", tint = Color.White,
            modifier = Modifier.clip(RoundedCornerShape(50)).background(Bd.Glass).clickable(onClick = onMenu).padding(8.dp).size(22.dp),
        )
        Spacer(Modifier.width(10.dp))
        Image(
            painterResource(com.burningdisk.app.R.drawable.bd_logo), null,
            modifier = Modifier.size(30.dp).clip(CircleShape),
        )
        Spacer(Modifier.width(6.dp))
        Text("BurningDisk", color = Bd.Text, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
        Spacer(Modifier.weight(1f))
        // Tap the picture to change it.
        val context = LocalContext.current
        val store = remember { SettingsStore.get(context) }
        val settings by store.state.collectAsState()
        val scope = rememberCoroutineScope()
        val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
            if (uri != null) scope.launch { runCatching { store.setProfileImage(uri) } }
        }
        if (settings.profileName.isNotBlank()) {
            Text(settings.profileName, color = Bd.Text, fontSize = 14.sp, maxLines = 1)
            Spacer(Modifier.width(8.dp))
        }
        ProfileAvatar(settings.profileImage, 34.dp) {
            picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
        }
        if (showClock) {
            Spacer(Modifier.width(10.dp))
            Text(
                now.format(DateTimeFormatter.ofPattern("h:mm a")),
                color = Bd.Text,
                fontSize = 18.sp,
                fontWeight = FontWeight.Light,
            )
        }
    }
}

/** A PS4-style tile: small when idle, larger with its title alongside when focused. */
@Composable
private fun Tile(
    focused: Boolean,
    onClick: () -> Unit,
    title: String,
    subtitle: String,
    art: @Composable (androidx.compose.ui.unit.Dp) -> Unit,
) {
    val size by animateDpAsState(if (focused) 140.dp else 92.dp, tween(220), label = "tile")
    Row(
        Modifier.clickable(interactionSource = null, indication = null, onClick = onClick),
        verticalAlignment = Alignment.Top,
    ) {
        art(size)
        AnimatedVisibility(visible = focused, enter = fadeIn(tween(250)), exit = fadeOut(tween(120))) {
            Column(Modifier.padding(start = 14.dp, top = 4.dp).widthIn(max = 260.dp)) {
                Text(
                    title,
                    color = Color.White,
                    fontSize = 24.sp,
                    fontWeight = FontWeight.Light,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(subtitle, color = Bd.Muted, fontSize = 13.sp)
            }
        }
    }
}

@Composable
internal fun PillButton(label: String, icon: ImageVector, primary: Boolean = false, onClick: () -> Unit) {
    Row(
        Modifier
            .clip(RoundedCornerShape(50))
            .clickable(onClick = onClick)
            .background(if (primary) Color.White else Bd.Glass)
            .padding(horizontal = 18.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val c = if (primary) Bd.Ember else Color.White
        Icon(icon, null, tint = c, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(6.dp))
        Text(label, color = c, fontWeight = FontWeight.Medium)
    }
}

@Composable
private fun InfoCards(game: Game, stacked: Boolean) {
    if (stacked) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
            GlassPanel(Modifier.fillMaxWidth()) { AboutCard(game) }
            GlassPanel(Modifier.fillMaxWidth()) { TagsCard(game) }
            GlassPanel(Modifier.fillMaxWidth()) { ActivityCard(game) }
        }
    } else {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
            GlassPanel(Modifier.weight(1f)) { AboutCard(game) }
            GlassPanel(Modifier.weight(1.3f)) { TagsCard(game) }
            GlassPanel(Modifier.weight(1f)) { ActivityCard(game) }
        }
    }
}

@Composable
private fun AboutCard(game: Game) {
    Column {
        Text("ABOUT", style = MaterialTheme.typography.labelSmall, color = Bd.Muted)
        Spacer(Modifier.height(6.dp))
        Text(game.system.longLabel, color = Color.White, fontSize = 14.sp)
        if (game.isHack) {
            Text("ROM hack of ${game.baseGame ?: "unknown base"}", color = Bd.Muted, fontSize = 12.sp)
        }
        Spacer(Modifier.height(4.dp))
        Text(game.blurb(), color = Bd.Muted, fontSize = 12.sp, maxLines = 3, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun TagsCard(game: Game) {
    Column {
        Text("TAGS", style = MaterialTheme.typography.labelSmall, color = Bd.Muted)
        Spacer(Modifier.height(6.dp))
        val tags = buildList {
            if (game.isHack) add("ROM hack")
            addAll(game.tags)
        }
        if (tags.isEmpty()) {
            Text("No tags yet. Add some in Options.", color = Bd.Muted, fontSize = 12.sp)
        } else {
            Row(
                Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) { tags.forEach { TagChip(it, strong = it == "ROM hack") } }
        }
    }
}

@Composable
private fun ActivityCard(game: Game) {
    Column {
        Text("ACTIVITY", style = MaterialTheme.typography.labelSmall, color = Bd.Muted)
        Spacer(Modifier.height(6.dp))
        Text(formatPlayTime(game.playSeconds), color = Color.White, fontSize = 14.sp)
        Text(
            if (game.lastPlayedAt == 0L) "Never played" else "Last played ${relative(game.lastPlayedAt)}",
            color = Bd.Muted,
            fontSize = 12.sp,
        )
    }
}

/**
 * The "…" menu next to Start, styled like Settings: a header with Save, then titled
 * panels for the details, box art and removing the game.
 */
@Composable
private fun GameOptionsDialog(
    game: Game,
    onDismiss: () -> Unit,
    onSave: (Game) -> Unit,
    onDelete: () -> Unit,
    onCover: (Uri) -> Unit,
    onRemoveCover: () -> Unit,
    onFindCover: () -> Unit,
) {
    var title by remember { mutableStateOf(game.title) }
    var tags by remember { mutableStateOf(game.tags.joinToString(", ")) }
    var description by remember { mutableStateOf(game.description ?: "") }
    var confirmDelete by remember { mutableStateOf(false) }
    val coverPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) onCover(uri)
    }
    fun save() = onSave(
        game.copy(
            title = title.trim().ifEmpty { game.title },
            tags = tags.split(',').map { it.trim() }.filter { it.isNotEmpty() },
            description = description.trim().ifEmpty { null },
        ),
    )
    val fieldColors = OutlinedTextFieldDefaults.colors(
        focusedBorderColor = Bd.Flame,
        unfocusedBorderColor = Color.White.copy(alpha = 0.18f),
        focusedLabelColor = Bd.Flame,
        unfocusedLabelColor = Bd.Muted,
        cursorColor = Bd.Flame,
        focusedTextColor = Color.White,
        unfocusedTextColor = Color.White,
    )

    androidx.compose.ui.window.Dialog(
        onDismissRequest = onDismiss,
        properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Column(
            Modifier
                .padding(16.dp)
                .widthIn(max = 560.dp)
                .fillMaxWidth()
                .clip(RoundedCornerShape(20.dp))
                .background(Bd.Night)
                .border(1.dp, Color.White.copy(alpha = 0.08f), RoundedCornerShape(20.dp))
                .verticalScroll(rememberScrollState())
                .imePadding()
                .padding(14.dp),
        ) {
            // Cancel on the left, the title in the middle, Save on the right.
            Box(Modifier.fillMaxWidth().padding(bottom = 12.dp)) {
                Row(
                    Modifier
                        .align(Alignment.CenterStart)
                        .clip(RoundedCornerShape(50))
                        .clickable { if (confirmDelete) confirmDelete = false else onDismiss() }
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Filled.Close, null, tint = Color.White, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Cancel", color = Color.White, fontSize = 15.sp)
                }
                Column(
                    Modifier.align(Alignment.Center).padding(horizontal = 96.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text("Game options", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                    Text(game.title, color = Bd.Muted, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                if (!confirmDelete) Text(
                    "Save", color = Bd.Flame, fontSize = 15.sp, fontWeight = FontWeight.SemiBold,
                    modifier = Modifier
                        .align(Alignment.CenterEnd)
                        .clip(RoundedCornerShape(50))
                        .clickable { save() }
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                )
            }

            if (confirmDelete) {
                Panel("Delete game") {
                    Text("Delete ${game.title}?", color = Color.White, fontSize = 15.sp, modifier = Modifier.padding(horizontal = 4.dp))
                    Text("This removes the game, its save file and save states from BurningDisk.", color = Bd.Muted, fontSize = 12.sp, modifier = Modifier.padding(horizontal = 4.dp))
                    OptionRow(Icons.Filled.DeleteForever, "Delete for good", null, danger = true, onClick = onDelete)
                    OptionRow(Icons.Filled.Close, "Keep it", null, onClick = { confirmDelete = false })
                }
                return@Column
            }

            Panel("Details") {
                OutlinedTextField(title, { title = it }, label = { Text("Title") }, singleLine = true, colors = fieldColors, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(description, { description = it }, label = { Text("Description") }, minLines = 2, maxLines = 5, colors = fieldColors, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(tags, { tags = it }, label = { Text("Tags (comma separated)") }, colors = fieldColors, modifier = Modifier.fillMaxWidth())
            }

            Panel("Box art") {
                Row(Modifier.padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    GameArt(game.title, game.system, game.isHack, Modifier.size(64.dp), coverPath = game.coverPath)
                    Spacer(Modifier.width(12.dp))
                    Text(
                        if (game.coverPath == null) "No box art yet" else "Using your box art",
                        color = Bd.Muted, fontSize = 12.sp,
                    )
                }
                OptionRow(Icons.Filled.Image, if (game.coverPath == null) "Set box art" else "Change box art", "Pick a picture from your phone") {
                    coverPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                }
                if (game.coverPath != null) OptionRow(Icons.Filled.HideImage, "Remove box art", null, onClick = onRemoveCover)
                else if (!storeEdition) OptionRow(Icons.Filled.TravelExplore, "Find online", "From the free libretro thumbnails library", onClick = onFindCover)
            }

            Panel("Manage") {
                OptionRow(Icons.Filled.Delete, "Delete game", "Removes it and its saves", danger = true) { confirmDelete = true }
            }
        }
    }
}

/** A tappable row like the category rows in Settings: icon, label, optional hint. */
@Composable
private fun OptionRow(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, hint: String?, danger: Boolean = false, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, tint = Bd.Flame, modifier = Modifier.size(22.dp))
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(label, color = if (danger) Bd.Flame else Color.White, fontSize = 15.sp, fontWeight = if (danger) FontWeight.SemiBold else FontWeight.Normal)
            if (hint != null) Text(hint, color = Bd.Muted, fontSize = 12.sp)
        }
        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = Bd.Muted, modifier = Modifier.size(20.dp))
    }
}

internal fun formatPlayTime(seconds: Long): String = when {
    seconds < 60 -> "Under a minute played"
    seconds < 3600 -> "${seconds / 60} min played"
    else -> "%.1f h played".format(seconds / 3600.0)
}

internal fun relative(ts: Long): String {
    val mins = (System.currentTimeMillis() - ts) / 60_000
    return when {
        mins < 1 -> "just now"
        mins < 60 -> "$mins min ago"
        mins < 60 * 24 -> "${mins / 60} h ago"
        else -> "${mins / (60 * 24)} days ago"
    }
}
