package com.burningdisk.app.ui.home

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
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.burningdisk.app.data.Game
import com.burningdisk.app.data.blurb
import com.burningdisk.app.ui.components.GameArt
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
    pager: PagerState,
    topBar: @Composable () -> Unit,
    onPlay: (Game) -> Unit,
    onOptions: (Game) -> Unit,
    onImport: () -> Unit,
    onPatch: () -> Unit,
    onDiscover: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val current = games.getOrNull(pager.currentPage)

    Column(
        Modifier
            .fillMaxSize()
            .systemBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(vertical = 14.dp),
    ) {
        Box(Modifier.padding(horizontal = 16.dp)) { topBar() }
        Spacer(Modifier.height(18.dp))
        Row(Modifier.padding(horizontal = 20.dp), verticalAlignment = Alignment.Bottom) {
            Text("Library", color = Color.White, fontSize = 26.sp, fontWeight = FontWeight.Light)
            Spacer(Modifier.width(10.dp))
            Text(
                if (games.size == 1) "1 game" else "${games.size} games",
                color = Bd.Muted, fontSize = 13.sp, modifier = Modifier.padding(bottom = 4.dp),
            )
        }
        Spacer(Modifier.height(12.dp))

        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val side = (maxWidth * 0.17f)
            HorizontalPager(
                state = pager,
                contentPadding = PaddingValues(horizontal = side),
                pageSpacing = 14.dp,
                modifier = Modifier.fillMaxWidth(),
            ) { page ->
                // Cards shrink and fade as they slide away from the centre.
                val offset = ((pager.currentPage - page) + pager.currentPageOffsetFraction).absoluteValue.coerceIn(0f, 1f)
                val cardModifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(0.78f)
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
                    GameCard(game, cardModifier, selected = page == pager.currentPage)
                } else {
                    AddCard(cardModifier)
                }
            }
        }

        Spacer(Modifier.height(10.dp))
        PageDots(count = games.size + 1, current = pager.currentPage, Modifier.align(Alignment.CenterHorizontally))
        Spacer(Modifier.height(14.dp))

        AnimatedContent(
            targetState = current,
            transitionSpec = { fadeIn(tween(220)) togetherWith fadeOut(tween(120)) },
            label = "details",
            modifier = Modifier.padding(horizontal = 20.dp),
        ) { game ->
            if (game != null) {
                GameDetails(game, onPlay = { onPlay(game) }, onOptions = { onOptions(game) })
            } else {
                EmptyDetails(hasGames = games.isNotEmpty(), onImport, onPatch, onDiscover)
            }
        }
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun GameCard(game: Game, modifier: Modifier, selected: Boolean) {
    Box(
        modifier
            .clip(RoundedCornerShape(18.dp))
            .then(if (selected) Modifier.border(2.dp, Color.White.copy(alpha = 0.9f), RoundedCornerShape(18.dp)) else Modifier),
    ) {
        GameArt(game.title, game.system, game.isHack, Modifier.fillMaxSize(), coverPath = game.coverPath, corner = 18.dp)
        // Title over a soft fade at the bottom of the card.
        Box(
            Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .height(110.dp)
                .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.75f)))),
        )
        Column(Modifier.align(Alignment.BottomStart).padding(14.dp)) {
            Text(game.system.fullName.uppercase(), color = Color.White.copy(alpha = 0.75f), fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
            Text(
                game.title,
                color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.SemiBold,
                maxLines = 2, overflow = TextOverflow.Ellipsis,
            )
        }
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
            Icon(Icons.Filled.Add, null, tint = Color.White, modifier = Modifier.size(64.dp))
            Text("Add games", color = Color.White, fontSize = 18.sp)
            Text("Import your ROMs", color = Bd.Muted, fontSize = 12.sp)
        }
    }
}

@Composable
private fun PageDots(count: Int, current: Int, modifier: Modifier) {
    // With a big library, show a window of dots around the current card.
    val window = 9
    val start = (current - window / 2).coerceIn(0, maxOf(0, count - window))
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
        for (i in start until minOf(count, start + window)) {
            val on = i == current
            Box(
                Modifier
                    .size(width = if (on) 18.dp else 6.dp, height = 6.dp)
                    .clip(RoundedCornerShape(50))
                    .background(if (on) Color.White else Color.White.copy(alpha = 0.35f)),
            )
        }
    }
}

@Composable
private fun GameDetails(game: Game, onPlay: () -> Unit, onOptions: () -> Unit) {
    Column(Modifier.fillMaxWidth()) {
        Text(game.title, color = Color.White, fontSize = 26.sp, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
        Spacer(Modifier.height(6.dp))
        Row(Modifier.horizontalScroll(rememberScrollState()), verticalAlignment = Alignment.CenterVertically) {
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
            Text("Built on ${game.baseGame}", color = Bd.Muted, fontSize = 12.sp)
        }
        Spacer(Modifier.height(10.dp))
        Text(game.blurb(), color = Bd.Text, fontSize = 15.sp, lineHeight = 21.sp)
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
        Text(game.system.fullName, color = Color.White, fontSize = 12.sp)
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
    Column(Modifier.fillMaxWidth()) {
        Text(if (hasGames) "Add more games" else "Welcome to BurningDisk", color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(8.dp))
        Text(
            "Import your own ROMs, or add a clean base ROM and patch a hack onto it. Plays GB, GBC, GBA, NES, SNES, N64, DS and PS1. " +
                "For PS1 discs, pick the .cue together with its .bin files.",
            color = Bd.Muted, fontSize = 14.sp, lineHeight = 20.sp,
        )
        Spacer(Modifier.height(14.dp))
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PillButton("Import games", Icons.Filled.Add, primary = true, onClick = onImport)
            PillButton("Patch a hack", Icons.Filled.AutoFixHigh, onClick = onPatch)
            PillButton("Browse hacks", Icons.Filled.Explore, onClick = onDiscover)
        }
    }
}
