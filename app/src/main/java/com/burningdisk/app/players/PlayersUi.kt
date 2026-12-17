package com.burningdisk.app.players

import android.graphics.Bitmap
import android.view.HapticFeedbackConstants
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.burningdisk.app.game.GamePanel
import com.burningdisk.app.ui.theme.Bd
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter

/** Invite friends, see who's in, move or remove them. QR beside the list on wide screens. */
@Composable
fun PlayersPanel(hub: PlayerHub, onClose: () -> Unit) = GamePanel("Players", Icons.Filled.Groups, onClose) { wide ->
    val url by hub.joinUrl.collectAsState()
    val players by hub.players.collectAsState()
    val problem by hub.problem.collectAsState()
    val networks by hub.networks.collectAsState()
    val network by hub.network.collectAsState()
    // Notice a hotspot switched on (or Wi-Fi joined) while the panel is open.
    LaunchedEffect(hub) {
        while (true) {
            kotlinx.coroutines.delay(3000)
            if (hub.inviting) hub.refreshNetworks()
        }
    }

    when {
        hub.maxPlayers < 2 -> Muted("Games on this console are single-player, so there's no one to invite.")
        url == null -> {
            Muted("Friends play on their own phones, no app needed: they scan a code and their browser becomes a controller. Everyone needs the same Wi-Fi, or your hotspot.")
            problem?.let { Text(it, color = Bd.Gold, fontSize = 13.sp) }
            Action("Invite friends' phones", primary = true) { hub.start() }
        }
        else -> {
            val invite = @Composable {
                val qr = remember(url) { qrBitmap(url!!) }
                Box(Modifier.clip(RoundedCornerShape(10.dp)).background(Color.White).padding(8.dp)) {
                    Image(qr.asImageBitmap(), "Join code", Modifier.size(if (wide) 170.dp else 190.dp), filterQuality = FilterQuality.None)
                }
                if (networks.size > 1) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        networks.forEach { n -> Small(n.label, primary = n == network) { hub.useNetwork(n) } }
                    }
                }
                Muted(
                    if (network?.label == PlayerHub.HOTSPOT) "Friends join your hotspot, then scan with their camera."
                    else "Friends join your Wi-Fi, then scan. Page won't load? Use your hotspot instead.",
                )
            }
            val list = @Composable {
                Slot(1, "You", "These touch controls", null)
                for (slot in 2..hub.maxPlayers) {
                    val p = players.firstOrNull { it.slot == slot }
                    if (p == null) {
                        Slot(slot, "Open", "Waiting for someone to join", null)
                    } else {
                        val status = if (!p.connected) "Reconnecting… (spot kept)" else p.lagMs?.let { "Connected · ~$it ms" } ?: "Connected"
                        Slot(slot, p.name, status, p) {
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                if (hub.maxPlayers > 2) Small("Move") { hub.moveTo(p.id, if (p.slot >= hub.maxPlayers) 2 else p.slot + 1) }
                                Small("Remove") { hub.kick(p.id) }
                            }
                        }
                    }
                }
                Text("Stop inviting", color = Bd.Muted, fontSize = 12.sp, modifier = Modifier.clickable { hub.stop() }.padding(vertical = 4.dp))
            }
            if (wide) {
                Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    Column(Modifier.width(190.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) { invite() }
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) { list() }
                }
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp), horizontalAlignment = Alignment.CenterHorizontally) { invite() }
                list()
            }
        }
    }
}

/**
 * A friend asking to join: front and center over everything (the game, the
 * TV controller, other panels), with a buzz, so the host can't miss it.
 */
@Composable
fun JoinRequests(hub: PlayerHub) {
    val requests by hub.requests.collectAsState()
    val r = requests.firstOrNull() ?: return
    val view = LocalView.current
    LaunchedEffect(r.id) { view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS) }
    val slot = remember(r.id) { hub.nextFreeSlot() }

    Box(
        Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.6f)).clickable(interactionSource = null, indication = null) {},
        contentAlignment = Alignment.Center,
    ) {
        Column(
            Modifier.widthIn(max = 380.dp).fillMaxWidth(0.86f).clip(RoundedCornerShape(20.dp)).background(Bd.Night).padding(22.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Box(Modifier.size(64.dp).clip(CircleShape).background(Bd.Flame), contentAlignment = Alignment.Center) {
                Text(r.name.take(1).uppercase(), color = Color.White, fontSize = 30.sp, fontWeight = FontWeight.Bold)
            }
            Text("${r.name} wants to join", color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center)
            Text(
                slot?.let { "They'll play as Player $it." } ?: "All player spots are taken.",
                color = Bd.Muted, fontSize = 14.sp, textAlign = TextAlign.Center,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                Big("Not now", Modifier.weight(1f)) { hub.deny(r.id) }
                Big("Allow", Modifier.weight(1f), primary = true) { hub.allow(r.id) }
            }
            if (requests.size > 1) Muted("+${requests.size - 1} more waiting")
        }
    }
}

@Composable
private fun Slot(slot: Int, name: String, detail: String, player: RemotePlayer?, actions: (@Composable () -> Unit)? = null) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).background(Color.White.copy(alpha = 0.06f)).padding(horizontal = 12.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text("P$slot", color = if (player != null || slot == 1) Bd.Flame else Bd.Muted, fontWeight = FontWeight.Bold, fontSize = 15.sp, modifier = Modifier.width(34.dp))
        Column(Modifier.weight(1f)) {
            Text(name, color = Color.White, fontSize = 14.sp)
            Text(detail, color = Bd.Muted, fontSize = 11.sp)
        }
        actions?.invoke()
    }
}

@Composable
private fun Muted(text: String) = Text(text, color = Bd.Muted, fontSize = 12.sp)

@Composable
private fun Action(label: String, primary: Boolean = false, onClick: () -> Unit) {
    Text(
        label,
        color = Color.White,
        fontSize = 15.sp,
        fontWeight = if (primary) FontWeight.SemiBold else FontWeight.Normal,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .background(if (primary) Bd.Flame.copy(alpha = 0.85f) else Color.White.copy(alpha = 0.1f))
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 11.dp),
    )
}

@Composable
private fun Big(label: String, modifier: Modifier, primary: Boolean = false, onClick: () -> Unit) {
    Text(
        label,
        color = Color.White,
        fontSize = 17.sp,
        fontWeight = FontWeight.SemiBold,
        textAlign = TextAlign.Center,
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(if (primary) Bd.Flame else Color.White.copy(alpha = 0.12f))
            .clickable(onClick = onClick)
            .padding(vertical = 14.dp),
    )
}

@Composable
private fun Small(label: String, primary: Boolean = false, onClick: () -> Unit) {
    Text(
        label,
        color = Color.White,
        fontSize = 12.sp,
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(if (primary) Bd.Flame.copy(alpha = 0.85f) else Color.White.copy(alpha = 0.12f))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 6.dp),
    )
}

private fun qrBitmap(text: String): Bitmap {
    val matrix = QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, 0, 0, mapOf(EncodeHintType.MARGIN to 1))
    val w = matrix.width
    val h = matrix.height
    val pixels = IntArray(w * h) { i -> if (matrix.get(i % w, i / w)) 0xFF000000.toInt() else 0xFFFFFFFF.toInt() }
    return Bitmap.createBitmap(pixels, w, h, Bitmap.Config.ARGB_8888)
}
