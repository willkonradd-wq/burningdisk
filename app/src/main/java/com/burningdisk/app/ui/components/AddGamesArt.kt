package com.burningdisk.app.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import com.burningdisk.app.data.Game
import com.burningdisk.app.data.GameSystem
import com.burningdisk.app.ui.theme.Bd
import kotlinx.coroutines.delay

/**
 * The "Add games" picture: a cartridge (or disc) that spins round and turns
 * into the next console's each time, cycling through every system
 * BurningDisk plays, with a + badge so it still reads as "add".
 */
@Composable
fun AddGamesArt(modifier: Modifier = Modifier, label: String = "Add games") {
    val systems = remember { GameSystem.entries.toList() }
    var index by remember { mutableIntStateOf(0) }
    val spin = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(900)
            // Turn edge-on, swap to the next console, turn back to face us.
            spin.animateTo(90f, tween(260, easing = FastOutLinearInEasing))
            index = (index + 1) % systems.size
            spin.snapTo(-90f)
            spin.animateTo(0f, tween(320, easing = LinearOutSlowInEasing))
        }
    }
    val system = systems[index]
    val placeholder = remember(system) { Game(id = "add-${system.name}", title = label, system = system, path = "") }

    BoxWithConstraints(modifier, contentAlignment = Alignment.Center) {
        CartridgeArt(placeholder, Modifier.fillMaxSize(), tilt = spin.value, systemLabel = true)
        val badge = minOf(maxWidth, maxHeight) * 0.3f
        Box(
            Modifier.align(Alignment.BottomEnd).padding(badge * 0.1f).size(badge).clip(CircleShape).background(Bd.Flame),
            contentAlignment = Alignment.Center,
        ) {
            Icon(Icons.Filled.Add, "Add games", tint = Color.White, modifier = Modifier.size(badge * 0.7f))
        }
    }
}
