package com.burningdisk.app.ui.home

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AddCircleOutline
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.FilterList
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.SortByAlpha
import androidx.compose.material.icons.filled.SportsEsports
import androidx.compose.material.icons.filled.Timer
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.width
import androidx.compose.ui.graphics.vector.ImageVector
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
 * Styled like Settings: titled panels with rows, a highlighted row for the chosen
 * order and switches for the consoles. Changes apply straight away; tap outside or
 * Done to close.
 */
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
                .clip(RoundedCornerShape(20.dp))
                .background(Bd.Night)
                .border(1.dp, Color.White.copy(alpha = 0.08f), RoundedCornerShape(20.dp))
                // Swallow taps on the card itself so they don't close it.
                .clickable(remember { MutableInteractionSource() }, indication = null) {}
                .verticalScroll(rememberScrollState())
                .padding(14.dp),
        ) {
            Row(Modifier.padding(start = 4.dp, bottom = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.FilterList, null, tint = Bd.Flame, modifier = Modifier.size(24.dp))
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text("Library", color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
                    Text("Sort and filter your games", color = Bd.Muted, fontSize = 12.sp)
                }
                Text(
                    "Done", color = Bd.Flame, fontSize = 15.sp, fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.clip(RoundedCornerShape(50)).clickable(onClick = onDismiss).padding(horizontal = 12.dp, vertical = 8.dp),
                )
            }

            Panel("Sort by") {
                LibrarySort.entries.forEach { s ->
                    SortRow(s.label, sortIcon(s), s == sort) { onSort(s) }
                }
            }

            Panel("Consoles") {
                ConsoleRow("All consoles", "${all.size} games", null, consoles.isEmpty()) { onConsoles(emptySet()) }
                systems.forEach { sys ->
                    val on = sys in consoles
                    ConsoleRow(sys.longLabel, "${counts[sys]} games", sys.accent, on) { v ->
                        onConsoles(if (v) consoles + sys else consoles - sys)
                    }
                }
                Text(
                    "Switch on more than one console to show them together. All consoles clears the filter.",
                    color = Bd.Muted, fontSize = 12.sp,
                )
            }
        }
    }
}

private fun sortIcon(s: LibrarySort): ImageVector = when (s) {
    LibrarySort.RECENT -> Icons.Filled.History
    LibrarySort.AZ -> Icons.Filled.SortByAlpha
    LibrarySort.ADDED -> Icons.Filled.AddCircleOutline
    LibrarySort.PLAYTIME -> Icons.Filled.Timer
    LibrarySort.CONSOLE -> Icons.Filled.SportsEsports
}

/** Same look as a Settings section: dark panel, thin edge, small orange title. */
@Composable
internal fun Panel(title: String, content: @Composable () -> Unit) {
    Column(
        Modifier
            .fillMaxWidth()
            .padding(bottom = 12.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(Bd.Panel)
            .border(1.dp, Color.White.copy(alpha = 0.08f), RoundedCornerShape(14.dp))
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(title.uppercase(), style = MaterialTheme.typography.labelSmall, color = Bd.Flame, modifier = Modifier.padding(start = 4.dp, bottom = 4.dp))
        content()
    }
}

/** A sort choice, highlighted like the selected category in Settings. */
@Composable
private fun SortRow(label: String, icon: ImageVector, selected: Boolean, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(if (selected) Bd.Flame.copy(alpha = 0.25f) else Color.Transparent)
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, tint = if (selected) Color.White else Bd.Flame, modifier = Modifier.size(22.dp))
        Spacer(Modifier.width(12.dp))
        Text(label, color = Color.White, fontSize = 15.sp, modifier = Modifier.weight(1f))
        if (selected) Icon(Icons.Filled.Check, "Selected", tint = Color.White, modifier = Modifier.size(20.dp))
    }
}

/** A console with a switch, like a Settings toggle row. */
@Composable
private fun ConsoleRow(label: String, count: String, dot: Color?, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .clickable { onChange(!checked) }
            .padding(horizontal = 10.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(22.dp), contentAlignment = Alignment.Center) {
            if (dot != null) Box(Modifier.size(10.dp).clip(CircleShape).background(dot))
            else Icon(Icons.Filled.SportsEsports, null, tint = Bd.Flame, modifier = Modifier.size(22.dp))
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f).padding(end = 12.dp)) {
            Text(label, color = Color.White, fontSize = 15.sp)
            Text(count, color = Bd.Muted, fontSize = 12.sp)
        }
        Switch(
            checked = checked,
            onCheckedChange = onChange,
            colors = SwitchDefaults.colors(checkedTrackColor = Bd.Flame, checkedThumbColor = Color.White),
        )
    }
}
