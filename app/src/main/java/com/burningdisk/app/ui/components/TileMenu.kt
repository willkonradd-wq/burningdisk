package com.burningdisk.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.burningdisk.app.ui.theme.Bd

class TileMenuEntry(
    val label: String,
    val icon: ImageVector,
    val danger: Boolean = false,
    val highlight: Boolean = false,
    val onClick: () -> Unit,
)

/**
 * A dimmed overlay with a grid of icon tiles: everything visible at once, no
 * scrolling (4 across sideways, 3 upright). Used for the in-game pause menu
 * and the home screen menu so they look and behave the same.
 */
@Composable
fun TileMenu(title: String, subtitle: String?, entries: List<TileMenuEntry>, onDismiss: () -> Unit) {
    BoxWithConstraints(
        Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.72f)).clickable(onClick = onDismiss),
        contentAlignment = Alignment.Center,
    ) {
        val cols = if (maxWidth > maxHeight) 4 else 3
        val tile = minOf((maxWidth * 0.9f - 8.dp * (cols - 1)) / cols, 130.dp)
        Column(
            Modifier
                .clip(RoundedCornerShape(16.dp))
                .background(Bd.Night)
                .clickable(interactionSource = null, indication = null) {}
                .verticalScroll(rememberScrollState())
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                title, color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, maxLines = 1,
                modifier = Modifier.width(tile * cols + 8.dp * (cols - 1)),
            )
            subtitle?.let { Text(it, color = Bd.Muted, fontSize = 12.sp) }
            entries.chunked(cols).forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { row.forEach { MenuTile(it, tile) } }
            }
        }
    }
}

@Composable
private fun MenuTile(e: TileMenuEntry, size: Dp) {
    Column(
        Modifier
            .width(size)
            .clip(RoundedCornerShape(12.dp))
            .background(if (e.highlight) Bd.Flame.copy(alpha = 0.25f) else Color.White.copy(alpha = 0.06f))
            .clickable(onClick = e.onClick)
            .padding(vertical = 12.dp, horizontal = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Icon(e.icon, null, tint = if (e.danger) Bd.Flame else Color.White, modifier = Modifier.size(24.dp))
        Text(e.label, color = if (e.danger) Bd.Flame else Color.White, fontSize = 12.sp, maxLines = 1, textAlign = TextAlign.Center)
    }
}
