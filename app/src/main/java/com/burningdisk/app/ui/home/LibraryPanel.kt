package com.burningdisk.app.ui.home

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.burningdisk.app.data.Game
import com.burningdisk.app.data.GameSystem
import com.burningdisk.app.data.LibrarySort
import com.burningdisk.app.data.longLabel
import com.burningdisk.app.ui.theme.Bd

/** The shelf in the order and with the consoles the user picked in the Library panel. */
fun organize(games: List<Game>, sort: LibrarySort, consoles: Set<GameSystem>): List<Game> {
    val shown = if (consoles.isEmpty()) games else games.filter { it.system in consoles }
    val byTitle = compareBy<Game, String>(String.CASE_INSENSITIVE_ORDER) { it.title }
    return when (sort) {
        LibrarySort.RECENT -> shown.sortedWith(compareByDescending<Game> { it.lastPlayedAt }.thenByDescending { it.addedAt })
        LibrarySort.AZ -> shown.sortedWith(byTitle)
        LibrarySort.ADDED -> shown.sortedByDescending { it.addedAt }
        LibrarySort.PLAYTIME -> shown.sortedWith(compareByDescending<Game> { it.playSeconds }.then(byTitle))
        LibrarySort.CONSOLE -> shown.sortedWith(compareBy<Game> { it.system.ordinal }.then(byTitle))
    }
}

/**
 * Opened by tapping "Library": how to order the shelf, and which consoles to show.
 * Changes apply straight away; tap outside or Done to close.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun LibraryPanel(
    all: List<Game>,
    sort: LibrarySort,
    consoles: Set<GameSystem>,
    onSort: (LibrarySort) -> Unit,
    onConsoles: (Set<GameSystem>) -> Unit,
    onDismiss: () -> Unit,
) {
    val counts = remember(all) { all.groupingBy { it.system }.eachCount() }
    val systems = GameSystem.entries.filter { (counts[it] ?: 0) > 0 }
    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.6f))
            .clickable(remember { MutableInteractionSource() }, indication = null, onClick = onDismiss),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            Modifier
                .systemBarsPadding()
                .padding(16.dp)
                .widthIn(max = 560.dp)
                .fillMaxWidth()
                .clip(RoundedCornerShape(24.dp))
                .background(Bd.Night)
                // Swallow taps on the card itself so they don't close it.
                .clickable(remember { MutableInteractionSource() }, indication = null) {}
                .verticalScroll(rememberScrollState())
                .padding(20.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Library", color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                Text(
                    "Done", color = Bd.Ember, fontSize = 16.sp, fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.clip(RoundedCornerShape(50)).clickable(onClick = onDismiss).padding(horizontal = 12.dp, vertical = 8.dp),
                )
            }
            Spacer(Modifier.height(14.dp))
            Heading("Sort by")
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                LibrarySort.entries.forEach { s -> Chip(s.label, s == sort) { onSort(s) } }
            }
            Spacer(Modifier.height(18.dp))
            Heading("Consoles")
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Chip("All · ${all.size}", consoles.isEmpty()) { onConsoles(emptySet()) }
                systems.forEach { sys ->
                    val on = sys in consoles
                    Chip("${sys.longLabel} · ${counts[sys]}", on, dot = sys.accent) {
                        onConsoles(if (on) consoles - sys else consoles + sys)
                    }
                }
            }
            if (consoles.isNotEmpty()) {
                Spacer(Modifier.height(10.dp))
                Text("Tap more consoles to show them together, or All to clear.", color = Bd.Muted, fontSize = 12.sp)
            }
        }
    }
}

@Composable
private fun Heading(text: String) {
    Text(text, color = Bd.Muted, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
    Spacer(Modifier.height(8.dp))
}

@Composable
private fun Chip(label: String, on: Boolean, dot: Color? = null, onClick: () -> Unit) {
    Row(
        Modifier
            .clip(RoundedCornerShape(50))
            .clickable(onClick = onClick)
            .background(if (on) Color.White else Bd.Glass)
            .padding(horizontal = 14.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (dot != null) {
            Box(Modifier.size(8.dp).clip(CircleShape).background(dot))
            Spacer(Modifier.padding(start = 6.dp))
        }
        Text(label, color = if (on) Bd.Ember else Color.White, fontSize = 14.sp)
    }
}
