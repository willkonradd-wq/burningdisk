package com.burningdisk.app.ui.home

import com.burningdisk.app.ui.components.Tilt
import com.burningdisk.app.ui.components.rememberDeviceTilt
import com.burningdisk.app.data.discImportTip
import com.burningdisk.app.data.supportedSystemsText
import com.burningdisk.app.data.longLabel
import com.burningdisk.app.data.label
import com.burningdisk.app.ui.components.AddGamesArt
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.pager.PagerDefaults
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.LocalFireDepartment
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.CornerRadius
import kotlin.math.roundToInt
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.burningdisk.app.data.Game
import com.burningdisk.app.data.blurb
import com.burningdisk.app.data.storeEdition
import com.burningdisk.app.ui.components.CartridgeArt
import com.burningdisk.app.ui.components.cartSpin
import com.burningdisk.app.ui.components.rememberCartSpin
import com.burningdisk.app.ui.components.TagChip
import com.burningdisk.app.ui.theme.Bd
import java.text.DateFormat
import java.util.Date
import kotlin.math.absoluteValue
import kotlinx.coroutines.launch

/**
 * Portrait home: a swipeable shelf of big game cards, with the selected game's
 * details underneath. The last card is "Add games".
 */
@Composable
fun PortraitHome(
    games: List<Game>,
    total: Int,
    filtered: Boolean,
    onLibrary: () -> Unit,
    pager: PagerState,
    topBar: @Composable () -> Unit,
    onPlay: (Game) -> Unit,
    onOptions: (Game) -> Unit,
    onImport: () -> Unit,
    onPatch: () -> Unit,
    onDiscover: () -> Unit,
    tiltEnabled: Boolean = true,
) {
    val scope = rememberCoroutineScope()
    val deviceTilt = rememberDeviceTilt(tiltEnabled)
    val current = games.getOrNull(pager.currentPage)

    BoxWithConstraints(Modifier.fillMaxSize().systemBarsPadding()) {
    // On most phones the details get a fixed height, so the cartridges stay the same size
    // as you swipe between games with longer or shorter titles. Very short screens let the
    // details size themselves so nothing is cut off.
    val detailsHeight = if (maxHeight > 760.dp) 372.dp else null
    Column(
        Modifier
            .fillMaxSize()
            // Everything fits on one screen (no scrolling): the cartridge shelf takes
            // whatever height is left after the header and the game's details.
            .padding(vertical = 14.dp),
    ) {
        Box(Modifier.padding(horizontal = 16.dp)) { topBar() }
        Spacer(Modifier.height(18.dp))
        Box(Modifier.padding(horizontal = 12.dp)) { LibraryHeader(games.size, total, filtered, null, onLibrary) }
        Spacer(Modifier.height(12.dp))

        BoxWithConstraints(Modifier.fillMaxWidth().weight(1f)) {
            val side = (maxWidth * 0.17f)
            HorizontalPager(
                state = pager,
                contentPadding = PaddingValues(horizontal = side),
                pageSpacing = 14.dp,
                // A short, gentle flick is enough to move to the next game.
                flingBehavior = PagerDefaults.flingBehavior(state = pager, snapPositionalThreshold = 0.25f),
                modifier = Modifier.fillMaxSize(),
            ) { page ->
                // Cards shrink and fade as they slide away from the centre.
                val signed = (pager.currentPage - page) + pager.currentPageOffsetFraction
                val offset = signed.absoluteValue.coerceIn(0f, 1f)
                val cardModifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        val s = 1f - 0.12f * offset
                        scaleX = s
                        scaleY = s
                        alpha = 1f - 0.45f * offset
                    }
                    .clickable {
                        if (page == pager.currentPage) {
                            games.getOrNull(page)?.let(onPlay) ?: onImport()
                        } else {
                            scope.launch { pager.animateScrollToPage(page) }
                        }
                    }
                val game = games.getOrNull(page)
                if (game != null) {
                    GameCard(game, cardModifier, selected = page == pager.currentPage, tilt = (signed * 38f).coerceIn(-45f, 45f), device = { deviceTilt.value })
                } else {
                    AddCard(cardModifier)
                }
            }
        }

        Spacer(Modifier.height(10.dp))
        PageDots(count = games.size + 1, position = { pager.currentPage + pager.currentPageOffsetFraction }, Modifier.align(Alignment.CenterHorizontally)) { i ->
            scope.launch { pager.animateScrollToPage(i) }
        }
        Spacer(Modifier.height(14.dp))

        AnimatedContent(
            targetState = current,
            transitionSpec = { fadeIn(tween(220)) togetherWith fadeOut(tween(120)) },
            label = "details",
            contentAlignment = Alignment.TopStart,
            modifier = Modifier
                .padding(horizontal = 20.dp)
                .then(if (detailsHeight != null) Modifier.height(detailsHeight) else Modifier),
        ) { game ->
            if (game != null) {
                GameDetails(game, fill = detailsHeight != null, onPlay = { onPlay(game) }, onOptions = { onOptions(game) })
            } else {
                EmptyDetails(hasGames = games.isNotEmpty(), onImport, onPatch, onDiscover)
            }
        }
        Spacer(Modifier.height(10.dp))
    }
    }
}

/** The game as a 3D cartridge that turns as you swipe and sways when selected. */
@Composable
private fun GameCard(game: Game, modifier: Modifier, selected: Boolean, tilt: Float, device: () -> Tilt) {
    val spin = rememberCartSpin()
    Box(if (selected) modifier.cartSpin(spin) else modifier) {
        // A soft glow under the selected cartridge.
        if (selected) {
            Box(
                Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth(0.7f)
                    .height(26.dp)
                    .background(Brush.radialGradient(listOf(Bd.Flame.copy(alpha = 0.45f), Color.Transparent))),
            )
        }
        // The selected cartridge also follows the phone's tilt (Settings → Home background).
        val d = if (selected && !spin.active) device() else Tilt()
        CartridgeArt(
            game, Modifier.fillMaxSize(),
            tilt = tilt + spin.yaw.value + d.yaw, pitch = spin.pitch.value + d.pitch,
            idle = selected && !spin.active && d == Tilt(),
        )
    }
}

@Composable
private fun AddCard(modifier: Modifier) {
    Box(
        modifier
            .clip(RoundedCornerShape(18.dp))
            .background(Bd.Glass)
            .border(1.5.dp, Color.White.copy(alpha = 0.35f), RoundedCornerShape(18.dp)),
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            AddGamesArt(Modifier.size(190.dp))
            Text("Add games", color = Color.White, fontSize = 18.sp)
            Text("Import your ROMs", color = Bd.Muted, fontSize = 12.sp)
        }
    }
}

@Composable
private fun PageDots(count: Int, position: () -> Float, modifier: Modifier, onPick: (Int) -> Unit) {
    // Follows your finger: the bright dot slides and stretches toward the next game
    // while you drag, and with a big library the row scrolls smoothly underneath it.
    // Each dot is a finger-sized target: tap one to jump to that game.
    val window = 9
    val shown = minOf(count, window)
    val spacing = 22.dp
    Canvas(
        modifier
            .size(width = spacing * shown + 12.dp, height = 32.dp)
            .pointerInput(count) {
                detectTapGestures { tap ->
                    val sp = spacing.toPx()
                    val pos = position().coerceIn(0f, (count - 1).toFloat())
                    val start = (pos - window / 2).coerceIn(0f, maxOf(0, count - window).toFloat())
                    val left = 6.dp.toPx() + sp / 2
                    val i = (start + (tap.x - left) / sp).roundToInt().coerceIn(0, count - 1)
                    onPick(i)
                }
            },
    ) {
        val sp = spacing.toPx()
        val dot = 7.dp.toPx()
        val pos = position().coerceIn(0f, (count - 1).toFloat())
        val start = (pos - window / 2).coerceIn(0f, maxOf(0, count - window).toFloat())
        val left = 6.dp.toPx() + sp / 2
        val cy = size.height / 2
        fun x(i: Float) = left + (i - start) * sp
        val first = kotlin.math.floor(start).toInt()
        for (i in first..minOf(count - 1, first + window)) {
            val cx = x(i.toFloat())
            // Fade dots in and out at the edges as the row scrolls.
            val edge = minOf(cx - 6.dp.toPx(), size.width - 6.dp.toPx() - cx) / (sp * 0.6f)
            val a = edge.coerceIn(0f, 1f)
            if (a <= 0f) continue
            drawCircle(Color.White.copy(alpha = 0.35f * a), radius = dot / 2, center = Offset(cx, cy))
        }
        // The active pill: its tail stays on the page you're leaving while the head
        // reaches ahead, then the tail catches up ("worm" style).
        val base = kotlin.math.floor(pos)
        val f = pos - base
        val head = base + (f * 2f).coerceAtMost(1f)
        val tail = base + ((f - 0.5f) * 2f).coerceIn(0f, 1f)
        val pill = 18.dp.toPx()
        val x0 = x(tail) - pill / 2
        val x1 = x(head) + pill / 2
        drawRoundRect(
            Color.White,
            topLeft = Offset(x0 + (pill - dot) * 0f, cy - dot / 2),
            size = Size(x1 - x0, dot),
            cornerRadius = CornerRadius(dot / 2),
        )
    }
}

/** "Library · 12 games ▾": tap to sort and filter the shelf. Shared by both home layouts. */
@Composable
internal fun LibraryHeader(shown: Int, total: Int, filtered: Boolean, sortLabel: String?, onClick: () -> Unit) {
    Row(
        Modifier
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 6.dp),
        verticalAlignment = Alignment.Bottom,
    ) {
        Text("Library", color = Color.White, fontSize = 26.sp, fontWeight = FontWeight.Light)
        Icon(Icons.Filled.ExpandMore, "Sort and filter", tint = Color.White, modifier = Modifier.size(26.dp).padding(bottom = 2.dp))
        Spacer(Modifier.width(8.dp))
        val count = when {
            filtered -> "$shown of $total games"
            shown == 1 -> "1 game"
            else -> "$shown games"
        }
        Text(
            if (sortLabel != null) "$count · $sortLabel" else count,
            color = if (filtered) Bd.Ember else Bd.Muted, fontSize = 13.sp, modifier = Modifier.padding(bottom = 6.dp),
        )
    }
}

@Composable
private fun GameDetails(game: Game, fill: Boolean, onPlay: () -> Unit, onOptions: () -> Unit) {
    // With a fixed-height details area, the spare room goes between the title and the
    // description, so the description, stats and Start sit lower and fill the screen.
    Column(if (fill) Modifier.fillMaxWidth().fillMaxHeight() else Modifier.fillMaxWidth()) {
        // Title and console tag sit centred under the cartridge, in the space above the description.
        if (fill) Spacer(Modifier.weight(1f))
        Text(
            game.title, color = Color.White, fontSize = 26.sp, fontWeight = FontWeight.SemiBold, maxLines = 2,
            overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(6.dp))
        Row(
            Modifier.align(Alignment.CenterHorizontally).horizontalScroll(rememberScrollState()),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ConsoleChip(game)
            if (game.isHack) {
                Spacer(Modifier.width(8.dp))
                Row(
                    Modifier.clip(RoundedCornerShape(50)).background(Bd.Flame.copy(alpha = 0.85f)).padding(horizontal = 10.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Filled.LocalFireDepartment, null, tint = Color.White, modifier = Modifier.size(14.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("ROM hack", color = Color.White, fontSize = 12.sp)
                }
            }
        }
        if (game.isHack && game.baseGame != null) {
            Spacer(Modifier.height(6.dp))
            Text("Built on ${game.baseGame}", color = Bd.Muted, fontSize = 12.sp, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
        }
        Spacer(Modifier.height(10.dp))
        if (fill) Spacer(Modifier.weight(1f))
        Text(game.blurb(), color = Bd.Text, fontSize = 15.sp, lineHeight = 21.sp, maxLines = 3, overflow = TextOverflow.Ellipsis)
        Spacer(Modifier.height(14.dp))

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            Stat("PLAY TIME", formatPlayTime(game.playSeconds).removeSuffix(" played"), Modifier.weight(1f))
            Stat("LAST PLAYED", if (game.lastPlayedAt == 0L) "Never" else relative(game.lastPlayedAt), Modifier.weight(1f))
            Stat("ADDED", DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(game.addedAt)), Modifier.weight(1f))
        }

        if (game.tags.isNotEmpty()) {
            Spacer(Modifier.height(12.dp))
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                game.tags.forEach { TagChip(it) }
            }
        }

        Spacer(Modifier.height(16.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Row(
                Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(50))
                    .clickable(onClick = onPlay)
                    .background(Color.White)
                    .padding(vertical = 13.dp),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Filled.PlayArrow, null, tint = Bd.Ember)
                Spacer(Modifier.width(6.dp))
                Text("Start", color = Bd.Ember, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
            }
            Spacer(Modifier.width(10.dp))
            Box(
                Modifier.size(48.dp).clip(CircleShape).clickable(onClick = onOptions).background(Bd.Glass),
                contentAlignment = Alignment.Center,
            ) { Icon(Icons.Filled.MoreHoriz, "Options", tint = Color.White) }
        }
    }
}

@Composable
private fun ConsoleChip(game: Game) {
    Row(
        Modifier.clip(RoundedCornerShape(50)).background(Bd.Glass).padding(horizontal = 10.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(8.dp).clip(CircleShape).background(game.system.accent))
        Spacer(Modifier.width(6.dp))
        Text(game.system.longLabel, color = Color.White, fontSize = 12.sp)
    }
}

@Composable
private fun Stat(label: String, value: String, modifier: Modifier) {
    Column(
        modifier
            .clip(RoundedCornerShape(12.dp))
            .background(Bd.Panel)
            .padding(horizontal = 10.dp, vertical = 10.dp),
    ) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = Bd.Muted, maxLines = 1)
        Spacer(Modifier.height(4.dp))
        Text(value, color = Color.White, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun EmptyDetails(hasGames: Boolean, onImport: () -> Unit, onPatch: () -> Unit, onDiscover: () -> Unit) {
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            if (hasGames) "Add more games" else "Welcome to BurningDisk",
            color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(8.dp))
        Text(
            "Import your own ROMs, or add a clean base ROM and patch a hack onto it. $supportedSystemsText $discImportTip",
            color = Bd.Muted, fontSize = 14.sp, lineHeight = 20.sp, maxLines = 6, overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(16.dp))
        // Everything visible at once: Import on top, the hack options underneath.
        WideButton("Import games", Icons.Filled.Add, primary = true, modifier = Modifier.fillMaxWidth(), onClick = onImport)
        Spacer(Modifier.height(10.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            WideButton("Patch a hack", Icons.Filled.AutoFixHigh, modifier = Modifier.weight(1f), onClick = onPatch)
            if (!storeEdition) WideButton("Browse hacks", Icons.Filled.Explore, modifier = Modifier.weight(1f), onClick = onDiscover)
        }
    }
}

@Composable
private fun WideButton(label: String, icon: androidx.compose.ui.graphics.vector.ImageVector, primary: Boolean = false, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Row(
        modifier
            .clip(RoundedCornerShape(50))
            .clickable(onClick = onClick)
            .background(if (primary) Color.White else Bd.Glass)
            .padding(vertical = 13.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val c = if (primary) Bd.Ember else Color.White
        Icon(icon, null, tint = c, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(8.dp))
        Text(label, color = c, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
    }
}
