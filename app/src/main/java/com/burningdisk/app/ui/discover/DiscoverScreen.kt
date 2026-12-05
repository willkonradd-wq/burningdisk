package com.burningdisk.app.ui.discover

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.burningdisk.app.data.Catalog
import com.burningdisk.app.data.CatalogHack
import com.burningdisk.app.data.Library
import com.burningdisk.app.ui.components.TagChip
import com.burningdisk.app.ui.components.lerpColor
import com.burningdisk.app.ui.theme.Bd

private val filters = listOf("All", "Pokémon", "Zelda", "GBA", "GBC", "SNES", "N64", "DS", "Randomizer")

/** A HackDex-style catalog of well-known hacks. Patches are never bundled. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DiscoverScreen(onBack: () -> Unit, onPatch: (CatalogHack) -> Unit) {
    val context = LocalContext.current
    val hacks = remember { Catalog.load(context) }
    val library = remember { Library.get(context) }
    val data by library.data.collectAsState()
    val ownedBases = remember(data.baseRoms) { data.baseRoms.mapNotNull { it.knownAs }.toSet() }

    var query by remember { mutableStateOf("") }
    var filter by remember { mutableStateOf("All") }
    var open by remember { mutableStateOf<CatalogHack?>(null) }

    val shown = hacks.filter { h ->
        val f = when (filter) {
            "All" -> true
            "Pokémon", "Zelda" -> h.franchise == filter
            "Randomizer" -> "Randomizer" in h.tags
            else -> h.system.shortName == filter
        }
        val q = query.isBlank() || listOf(h.name, h.baseGame, h.author, h.summary).plus(h.tags)
            .any { it.contains(query, ignoreCase = true) }
        f && q
    }

    Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Bd.Night, Bd.Deep)))) {
        Column(Modifier.fillMaxSize().systemBarsPadding().padding(horizontal = 20.dp, vertical = 10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back", tint = Color.White) }
                Text("Discover hacks", style = MaterialTheme.typography.headlineSmall, color = Color.White)
                Spacer(Modifier.width(16.dp))
                SearchField(query, { query = it }, Modifier.weight(1f).widthIn(max = 420.dp))
            }
            Spacer(Modifier.height(8.dp))
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                filters.forEach { f ->
                    Text(
                        f,
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .clickable { filter = f }
                            .background(if (filter == f) Color.White else Bd.Glass)
                            .padding(horizontal = 14.dp, vertical = 6.dp),
                        color = if (filter == f) Bd.Ember else Color.White,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                    )
                }
            }
            Spacer(Modifier.height(10.dp))
            LazyVerticalGrid(
                columns = GridCells.Adaptive(minSize = 250.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                contentPadding = PaddingValues(bottom = 24.dp),
            ) {
                items(shown, key = { it.id }) { hack ->
                    HackCard(hack, hasBase = hack.baseGame in ownedBases) { open = hack }
                }
            }
        }
    }

    open?.let { hack ->
        HackDetail(
            hack = hack,
            hasBase = hack.baseGame in ownedBases,
            onDismiss = { open = null },
            onPatch = { open = null; onPatch(hack) },
            onFind = {
                val q = Uri.encode("${hack.name} rom hack official patch")
                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://duckduckgo.com/?q=$q")))
            },
        )
    }
}

@Composable
private fun SearchField(value: String, onChange: (String) -> Unit, modifier: Modifier = Modifier) {
    Row(
        modifier
            .clip(RoundedCornerShape(50))
            .background(Bd.Glass)
            .padding(horizontal = 14.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Filled.Search, null, tint = Bd.Muted, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(8.dp))
        Box(Modifier.weight(1f)) {
            if (value.isEmpty()) Text("Search hacks, bases, features…", color = Bd.Muted, fontSize = 14.sp)
            BasicTextField(
                value = value,
                onValueChange = onChange,
                singleLine = true,
                textStyle = TextStyle(color = Color.White, fontSize = 14.sp),
                cursorBrush = SolidColor(Color.White),
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun HackCard(hack: CatalogHack, hasBase: Boolean, onClick: () -> Unit) {
    Column(
        Modifier
            .clip(RoundedCornerShape(12.dp))
            .background(Bd.Panel)
            .border(1.dp, Color.White.copy(alpha = 0.08f), RoundedCornerShape(12.dp))
            .clickable(onClick = onClick),
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .height(70.dp)
                .background(
                    Brush.horizontalGradient(
                        listOf(lerpColor(hack.system.accent, Color.Black, 0.2f), lerpColor(Bd.Ember, Color.Black, 0.4f)),
                    ),
                )
                .padding(12.dp),
        ) {
            Text(
                hack.franchise.uppercase(),
                color = Color.White.copy(alpha = 0.75f),
                style = MaterialTheme.typography.labelSmall,
                modifier = Modifier.align(Alignment.TopStart),
            )
            Text(
                hack.system.shortName,
                color = Color.White,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .clip(RoundedCornerShape(4.dp))
                    .background(Color.Black.copy(alpha = 0.4f))
                    .padding(horizontal = 6.dp, vertical = 2.dp),
            )
            Text(
                hack.name,
                color = Color.White,
                fontSize = 18.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.align(Alignment.BottomStart),
            )
        }
        Column(Modifier.padding(12.dp)) {
            Text("Based on ${hack.baseGame}", color = Bd.Muted, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text("by ${hack.author} · ${hack.status}", color = Bd.Muted, fontSize = 12.sp)
            Spacer(Modifier.height(8.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(5.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                hack.tags.take(4).forEach { TagChip(it) }
            }
            Spacer(Modifier.height(8.dp))
            BaseStatus(hasBase)
        }
    }
}

@Composable
private fun BaseStatus(hasBase: Boolean) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(
            if (hasBase) Icons.Filled.CheckCircle else Icons.Filled.ErrorOutline,
            null,
            tint = if (hasBase) Color(0xFF7BD389) else Bd.Gold,
            modifier = Modifier.size(14.dp),
        )
        Spacer(Modifier.width(4.dp))
        Text(
            if (hasBase) "Base ROM ready" else "Needs base ROM",
            color = if (hasBase) Color(0xFF7BD389) else Bd.Gold,
            fontSize = 12.sp,
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun HackDetail(
    hack: CatalogHack,
    hasBase: Boolean,
    onDismiss: () -> Unit,
    onPatch: () -> Unit,
    onFind: () -> Unit,
) {
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Column(
            Modifier
                .widthIn(max = 620.dp)
                .padding(24.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(lerpColor(Bd.Night, Bd.Deep, 0.6f))
                .verticalScroll(rememberScrollState())
                .padding(20.dp),
        ) {
            Text(hack.name, color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.SemiBold)
            Text("${hack.system.fullName} · by ${hack.author} · ${hack.status}", color = Bd.Muted, fontSize = 13.sp)
            Spacer(Modifier.height(12.dp))
            Text(hack.summary, color = Bd.Text, fontSize = 15.sp)
            Spacer(Modifier.height(12.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                hack.tags.forEach { TagChip(it) }
            }
            Spacer(Modifier.height(14.dp))
            Text("BASE ROM", style = MaterialTheme.typography.labelSmall, color = Bd.Muted)
            Text(hack.baseGame, color = Color.White, fontSize = 14.sp)
            BaseStatus(hasBase)
            Spacer(Modifier.height(16.dp))
            Text(
                "BurningDisk doesn't host patches. Get the patch from the creator's official page, then patch it here with your own base ROM.",
                color = Bd.Muted,
                fontSize = 12.sp,
            )
            Spacer(Modifier.height(14.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                ActionPill("Patch it", Icons.Filled.AutoFixHigh, primary = true, onClick = onPatch)
                ActionPill("Find the patch", Icons.Filled.Language, onClick = onFind)
            }
        }
    }
}

@Composable
private fun ActionPill(label: String, icon: androidx.compose.ui.graphics.vector.ImageVector, primary: Boolean = false, onClick: () -> Unit) {
    Row(
        Modifier
            .clip(RoundedCornerShape(50))
            .clickable(onClick = onClick)
            .background(if (primary) Color.White else Bd.Glass)
            .padding(horizontal = 16.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val c = if (primary) Bd.Ember else Color.White
        Icon(icon, null, tint = c, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(6.dp))
        Text(label, color = c, fontWeight = FontWeight.Medium)
    }
}
