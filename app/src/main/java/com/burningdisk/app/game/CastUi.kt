package com.burningdisk.app.game

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Cast
import androidx.compose.material.icons.filled.CastConnected
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Language
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.burningdisk.app.cast.CastPhase
import com.burningdisk.app.cast.CastStatus
import com.burningdisk.app.cast.TvCaster
import com.burningdisk.app.data.CastCodec
import com.burningdisk.app.data.CastQuality
import com.burningdisk.app.ui.theme.Bd

/** Small pill in the corner while a TV is connected. */
@Composable
fun CastBadge(caster: TvCaster, modifier: Modifier = Modifier) {
    val status by caster.status.collectAsState()
    val text = when (status.phase) {
        CastPhase.STREAMING -> listOfNotNull("TV", status.tvFps?.let { "$it fps" }, status.latencyMs?.let { "~$it ms" }).joinToString(" · ")
        CastPhase.CONNECTING -> "Connecting to TV…"
        else -> return
    }
    Row(
        modifier.clip(RoundedCornerShape(50)).background(Color.Black.copy(alpha = 0.55f)).padding(horizontal = 10.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Filled.CastConnected, null, tint = Bd.Flame, modifier = Modifier.size(14.dp))
        Spacer(Modifier.width(6.dp))
        Text(text, color = Color.White, fontSize = 11.sp)
    }
}

/** A dimmed backdrop with a wide card, used by the Cast and Players panels. */
@Composable
fun GamePanel(title: String, icon: ImageVector, onClose: () -> Unit, content: @Composable ColumnScope.(wide: Boolean) -> Unit) {
    BoxWithConstraints(
        Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.72f)).clickable(onClick = onClose),
        contentAlignment = Alignment.Center,
    ) {
        val wide = maxWidth > 560.dp
        Column(
            Modifier
                .fillMaxWidth(if (wide) 0.9f else 0.94f)
                .widthIn(max = 720.dp)
                .heightIn(max = maxHeight * 0.94f)
                .clip(RoundedCornerShape(16.dp))
                .background(Bd.Night)
                .clickable(interactionSource = null, indication = null) {}
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(icon, null, tint = Bd.Flame)
                Spacer(Modifier.width(8.dp))
                Text(title, color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                Icon(
                    Icons.Filled.Close, "Close", tint = Bd.Muted,
                    modifier = Modifier.clip(RoundedCornerShape(50)).clickable(onClick = onClose).padding(6.dp).size(22.dp),
                )
            }
            content(wide)
        }
    }
}

/** Pick a TV, see how the stream is doing, or stop casting. */
@Composable
fun CastPickerDialog(
    caster: TvCaster?,
    quality: CastQuality,
    codec: CastCodec,
    onQuality: (CastQuality) -> Unit,
    onCodec: (CastCodec) -> Unit,
    onClose: () -> Unit,
) = GamePanel("Cast to TV", Icons.Filled.Cast, onClose) { wide ->
    if (caster == null) {
        Muted("Casting isn't available on this phone.")
    } else {
        CastBody(caster, wide, quality, codec, onQuality, onCodec)
    }
}

@Composable
private fun CastBody(
    caster: TvCaster,
    wide: Boolean,
    quality: CastQuality,
    codec: CastCodec,
    onQuality: (CastQuality) -> Unit,
    onCodec: (CastCodec) -> Unit,
) {
    DisposableEffect(caster) {
        if (caster.castReady) caster.startDiscovery()
        onDispose { caster.stopDiscovery() }
    }
    val status by caster.status.collectAsState()
    when (status.phase) {
        CastPhase.STREAMING -> Streaming(status, caster, quality, codec, onQuality, onCodec)
        CastPhase.CONNECTING -> {
            Row(verticalAlignment = Alignment.CenterVertically) {
                CircularProgressIndicator(Modifier.size(18.dp), color = Bd.Flame, strokeWidth = 2.dp)
                Spacer(Modifier.width(10.dp))
                Text(status.message ?: "Connecting…", color = Color.White, fontSize = 14.sp, modifier = Modifier.weight(1f))
                Pill("Cancel") { caster.disconnect() }
            }
        }
        CastPhase.IDLE, CastPhase.ERROR -> {
            status.message?.let { Text(it, color = if (status.phase == CastPhase.ERROR) Bd.Gold else Bd.Muted, fontSize = 13.sp) }
            if (wide) {
                Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) { CastTvs(caster) }
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) { BrowserScreen(caster) }
                }
            } else {
                CastTvs(caster)
                BrowserScreen(caster)
            }
        }
    }
}

@Composable
private fun CastTvs(caster: TvCaster) {
    val devices by caster.devices.collectAsState()
    Heading("Google Cast TVs")
    when {
        !caster.castReady -> Muted("Google Cast isn't available here. Use the TV's web browser instead.")
        devices.isEmpty() -> {
            Row(verticalAlignment = Alignment.CenterVertically) {
                CircularProgressIndicator(Modifier.size(14.dp), color = Bd.Muted, strokeWidth = 2.dp)
                Spacer(Modifier.width(8.dp))
                Muted("Looking on this Wi-Fi…")
            }
        }
        else -> devices.forEach { d -> ListRow(Icons.Filled.Cast, d.name) { caster.connect(d) } }
    }
}

/** For TVs without Google Cast: Fire TV's Silk browser, Samsung and LG browsers, consoles, PCs. */
@Composable
private fun BrowserScreen(caster: TvCaster) {
    val addresses by caster.browserAddresses.collectAsState()
    val screens by caster.browserScreens.collectAsState()
    Heading("TV web browser")
    if (addresses.isEmpty()) {
        Muted("For Fire TV, Samsung, LG, consoles or a PC. Nothing to install.")
        ListRow(Icons.Filled.Language, "Use a web browser") { caster.startBrowserScreen() }
        return
    }
    addresses.forEach { a ->
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).background(Color.White.copy(alpha = 0.06f)).padding(horizontal = 10.dp, vertical = 6.dp)) {
            Text(a.url.removePrefix("http://"), color = Color.White, fontSize = 19.sp, fontWeight = FontWeight.SemiBold)
            Text(if (a.label == "Your hotspot") "Type in the browser (TV on your hotspot)" else "Type in the TV's browser", color = Bd.Muted, fontSize = 11.sp)
        }
    }
    if (screens.isEmpty()) {
        Muted("The TV shows a 4-digit code; approve it here.")
    } else {
        screens.forEach { sc ->
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).background(Bd.Flame.copy(alpha = 0.15f)).padding(horizontal = 10.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(sc.code, color = Bd.Gold, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                    Text("Connect only if the TV shows this code", color = Bd.Muted, fontSize = 11.sp)
                }
                Pill("Connect", primary = true) { caster.approveScreen(sc.id) }
            }
        }
    }
    Text("Stop", color = Bd.Muted, fontSize = 12.sp, modifier = Modifier.clickable { caster.stopBrowserScreen() }.padding(vertical = 2.dp))
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Streaming(
    status: CastStatus,
    caster: TvCaster,
    quality: CastQuality,
    codec: CastCodec,
    onQuality: (CastQuality) -> Unit,
    onCodec: (CastCodec) -> Unit,
) {
    var details by remember { mutableStateOf(false) }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text("Playing on ${status.deviceName ?: "the TV"}", color = Color.White, fontSize = 15.sp, modifier = Modifier.weight(1f))
        Pill("Stop casting") { caster.disconnect() }
    }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Stat("Frame rate", status.tvFps?.let { "$it fps" } ?: "…")
        Stat("Delay (est.)", status.latencyMs?.let { "~$it ms" } ?: "…")
        Stat(
            if (status.measuring) "Measuring…" else "Measured · tap",
            status.measuredLagMs?.let { "$it ms" } ?: if (status.lagSamples > 0) "failed" else "—",
            highlight = true,
        ) { caster.measureLag() }
    }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        CastQuality.entries.forEach { q -> Chip(q.label, q == quality) { onQuality(q) } }
        Spacer(Modifier.width(6.dp))
        CastCodec.entries.forEach { c -> Chip(c.label, c == codec) { onCodec(c) } }
    }
    Muted("Tip: turn on Game Mode on the TV. It often cuts more delay than anything else.")
    Text(
        if (details) "Hide details ▴" else "Details ▾",
        color = Bd.Muted, fontSize = 12.sp,
        modifier = Modifier.clickable { details = !details }.padding(vertical = 2.dp),
    )
    if (details) {
        status.detail?.let { Muted(it) }
        status.resolution?.let { Muted("Picture sent at $it") }
        Muted("Measured = marked frames timed from the emulator to the screen. Not included: the TV's own picture processing (use its Game mode if it has one).")
        Muted("Friends on your hotspot? Turn off \"Extend compatibility\" in hotspot settings for faster 5 GHz Wi-Fi. Sound plays from your phone.")
    }
}

// ------------------------------------------------------------ small pieces

@Composable
private fun Heading(text: String) = Text(text, color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)

@Composable
private fun Muted(text: String) = Text(text, color = Bd.Muted, fontSize = 12.sp)

@Composable
private fun ListRow(icon: ImageVector, label: String, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).background(Color.White.copy(alpha = 0.07f)).clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, tint = Color.White, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(10.dp))
        Text(label, color = Color.White, fontSize = 15.sp)
    }
}

@Composable
private fun Stat(label: String, value: String, highlight: Boolean = false, onClick: (() -> Unit)? = null) {
    Column(
        Modifier.clip(RoundedCornerShape(8.dp))
            .background(if (highlight) Bd.Flame.copy(alpha = 0.18f) else Color.White.copy(alpha = 0.06f))
            .let { if (onClick != null) it.clickable(onClick = onClick) else it }
            .padding(horizontal = 12.dp, vertical = 6.dp),
    ) {
        Text(value, color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
        Text(label, color = Bd.Muted, fontSize = 11.sp)
    }
}

@Composable
private fun Chip(label: String, on: Boolean, onClick: () -> Unit) {
    Text(
        label,
        color = if (on) Color.White else Bd.Muted,
        fontSize = 12.sp,
        fontWeight = if (on) FontWeight.SemiBold else FontWeight.Normal,
        modifier = Modifier.clip(RoundedCornerShape(50))
            .background(if (on) Bd.Flame.copy(alpha = 0.85f) else Color.White.copy(alpha = 0.06f))
            .clickable(onClick = onClick)
            .padding(horizontal = 11.dp, vertical = 6.dp),
    )
}

@Composable
private fun Pill(label: String, primary: Boolean = false, onClick: () -> Unit) {
    Text(
        label,
        color = Color.White, fontSize = 13.sp,
        modifier = Modifier.clip(RoundedCornerShape(50))
            .background(if (primary) Bd.Flame.copy(alpha = 0.85f) else Color.White.copy(alpha = 0.12f))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 7.dp),
    )
}
