package com.burningdisk.app.game

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Cast
import androidx.compose.material.icons.filled.CastConnected
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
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
        CastPhase.STREAMING -> listOfNotNull(
            "TV",
            status.tvFps?.let { "$it fps" },
            status.latencyMs?.let { "~$it ms" },
        ).joinToString(" · ")
        CastPhase.CONNECTING -> "Connecting to TV…"
        else -> return
    }
    Row(
        modifier
            .clip(RoundedCornerShape(50))
            .background(Color.Black.copy(alpha = 0.55f))
            .padding(horizontal = 10.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Filled.CastConnected, null, tint = Bd.Flame, modifier = Modifier.size(14.dp))
        Spacer(Modifier.width(6.dp))
        Text(text, color = Color.White, fontSize = 11.sp)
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
) {
    Box(
        Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.72f)).clickable(onClick = onClose),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            Modifier
                .width(320.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(Bd.Night)
                .clickable(interactionSource = null, indication = null) {}
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.Cast, null, tint = Bd.Flame)
                Spacer(Modifier.width(8.dp))
                Text("Cast to TV", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
            }
            if (caster == null) {
                Muted("Add your Cast receiver ID first: Settings → TV casting. Then reopen this game.")
            } else {
                CasterBody(caster)
                Muted("Picture")
                Chips(CastQuality.entries, quality, { it.label }, onQuality)
                Muted("Video format")
                Chips(CastCodec.entries, codec, { it.label }, onCodec)
                Muted("Changes apply right away. Watch the delay number to see which is quickest on this TV.")
            }
            Spacer(Modifier.height(4.dp))
            Button("Done", onClose)
        }
    }
}

@Composable
private fun CasterBody(caster: TvCaster) {
    DisposableEffect(caster) {
        if (caster.castReady) caster.startDiscovery()
        onDispose { caster.stopDiscovery() }
    }
    val status by caster.status.collectAsState()
    val devices by caster.devices.collectAsState()

    when (status.phase) {
        CastPhase.STREAMING -> Streaming(status, caster)
        CastPhase.CONNECTING -> {
            Row(verticalAlignment = Alignment.CenterVertically) {
                CircularProgressIndicator(Modifier.size(18.dp), color = Bd.Flame, strokeWidth = 2.dp)
                Spacer(Modifier.width(10.dp))
                Text(status.message ?: "Connecting…", color = Color.White, fontSize = 14.sp)
            }
            Button("Cancel") { caster.disconnect() }
        }
        CastPhase.IDLE, CastPhase.ERROR -> {
            status.message?.let {
                Text(it, color = if (status.phase == CastPhase.ERROR) Bd.Gold else Bd.Muted, fontSize = 13.sp)
            }
            if (!caster.castReady) {
                Muted("Google Cast isn't set up (Settings → TV casting needs a receiver ID). You can still use a TV's web browser below.")
            } else if (devices.isEmpty()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(Modifier.size(16.dp), color = Bd.Muted, strokeWidth = 2.dp)
                    Spacer(Modifier.width(10.dp))
                    Text("Looking for TVs…", color = Color.White, fontSize = 14.sp)
                }
                Muted("Your phone and the TV need to be on the same Wi-Fi, and the TV needs Google Cast (Chromecast built-in).")
            } else {
                Muted("TVs on this Wi-Fi:")
                devices.forEach { d ->
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .background(Color.White.copy(alpha = 0.06f))
                            .clickable { caster.connect(d) }
                            .padding(horizontal = 12.dp, vertical = 11.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(Icons.Filled.Cast, null, tint = Color.White, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(10.dp))
                        Text(d.name, color = Color.White, fontSize = 15.sp)
                    }
                }
            }
            BrowserScreenSection(caster)
        }
    }
}

/** For TVs without Google Cast: Fire TV's Silk browser, Samsung and LG browsers, consoles, laptops. */
@Composable
private fun BrowserScreenSection(caster: TvCaster) {
    val addresses by caster.browserAddresses.collectAsState()
    val screens by caster.browserScreens.collectAsState()
    Spacer(Modifier.size(4.dp))
    Text("No Google Cast on this TV?", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
    if (addresses.isEmpty()) {
        Muted("Show the game in the TV's web browser instead: Fire TV (Silk), Samsung, LG, game consoles. Nothing to install.")
        Button("Use the TV's web browser") { caster.startBrowserScreen() }
        return
    }
    Muted("On the TV, open its web browser and go to:")
    addresses.forEach { a ->
        Column(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).background(Color.White.copy(alpha = 0.06f)).padding(horizontal = 12.dp, vertical = 8.dp),
        ) {
            Text(a.url.removePrefix("http://"), color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
            Text(if (a.label == "Your hotspot") "If the TV joined your hotspot" else "If the TV is on the same Wi-Fi as you", color = Bd.Muted, fontSize = 11.sp)
        }
    }
    if (screens.isEmpty()) {
        Muted("The TV will show a 4-digit code. It appears here for you to approve, so no one else can take the picture.")
    } else {
        Muted("Connect only if the code matches the one on the TV:")
        screens.forEach { sc ->
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).background(Color.White.copy(alpha = 0.06f)).padding(horizontal = 12.dp, vertical = 9.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(sc.code, color = Bd.Gold, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                    Text(sc.address.ifBlank { "TV browser" }, color = Bd.Muted, fontSize = 11.sp)
                }
                Text(
                    "Connect",
                    color = Color.White, fontSize = 13.sp,
                    modifier = Modifier.clip(RoundedCornerShape(50)).background(Bd.Flame.copy(alpha = 0.85f))
                        .clickable { caster.approveScreen(sc.id) }.padding(horizontal = 12.dp, vertical = 6.dp),
                )
            }
        }
    }
    Button("Stop using the TV browser") { caster.stopBrowserScreen() }
}

@Composable
private fun Streaming(status: CastStatus, caster: TvCaster) {
    Text("Playing on ${status.deviceName ?: "the TV"}", color = Color.White, fontSize = 15.sp)
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Stat("TV frame rate", status.tvFps?.let { "$it fps" } ?: "…")
        Stat("Delay", status.latencyMs?.let { "~$it ms" } ?: "measuring…")
    }
    status.detail?.let { Muted(it) }
    status.resolution?.let { Muted("Picture sent at $it") }

    // Lag meter: real measurement of phone → TV, not an estimate.
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            when {
                status.measuring -> "Measuring…"
                status.measuredLagMs != null -> "Measured: ${status.measuredLagMs} ms phone → TV"
                status.lagSamples == 0 && status.measuredLagMs == null -> "Lag meter"
                else -> "Couldn't measure: the TV didn't report back"
            },
            color = Color.White, fontSize = 14.sp, modifier = Modifier.weight(1f),
        )
        if (!status.measuring) {
            Text(
                "Measure",
                color = Color.White, fontSize = 13.sp,
                modifier = Modifier.clip(RoundedCornerShape(50)).background(Bd.Flame.copy(alpha = 0.85f))
                    .clickable { caster.measureLag() }.padding(horizontal = 12.dp, vertical = 6.dp),
            )
        }
    }
    Muted("Times marked frames from the emulator to the TV's screen. It can't see the TV's own picture processing, so turn on the TV's Game mode if its menu allows. Friends' controller delay shows in the Players panel.")
    Muted("Tip: if friends use your hotspot, turn off \"Extend compatibility\" in your hotspot settings so it runs on faster 5 GHz Wi-Fi.")
    Muted("Controls stay on your phone. Sound plays from the phone for now.")
    Button("Stop casting") { caster.disconnect() }
}

@Composable
private fun Stat(label: String, value: String) {
    Column(
        Modifier.clip(RoundedCornerShape(8.dp)).background(Color.White.copy(alpha = 0.06f)).padding(horizontal = 12.dp, vertical = 8.dp),
    ) {
        Text(value, color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
        Text(label, color = Bd.Muted, fontSize = 11.sp)
    }
}

@Composable
private fun <T> Chips(options: List<T>, selected: T, label: (T) -> String, onSelect: (T) -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        options.forEach { o ->
            val on = o == selected
            Text(
                label(o),
                color = if (on) Color.White else Bd.Muted,
                fontSize = 13.sp,
                fontWeight = if (on) FontWeight.SemiBold else FontWeight.Normal,
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(if (on) Bd.Flame.copy(alpha = 0.85f) else Color.White.copy(alpha = 0.06f))
                    .clickable { onSelect(o) }
                    .padding(horizontal = 12.dp, vertical = 7.dp),
            )
        }
    }
}

@Composable
private fun Muted(text: String) = Text(text, color = Bd.Muted, fontSize = 12.sp)

@Composable
private fun Button(label: String, onClick: () -> Unit) {
    Text(
        label,
        color = Color.White,
        fontSize = 15.sp,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .background(Color.White.copy(alpha = 0.1f))
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 11.dp),
    )
}
