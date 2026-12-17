package com.burningdisk.app.ui.components

import com.burningdisk.app.data.discImportTip
import com.burningdisk.app.data.supportedSystemsText
import com.burningdisk.app.data.longLabel
import com.burningdisk.app.data.label
import androidx.compose.material.icons.filled.Person
import androidx.compose.foundation.clickable
import androidx.compose.foundation.shape.CircleShape
import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.Dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.LocalFireDepartment
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.burningdisk.app.data.GameSystem
import com.burningdisk.app.ui.theme.Bd
import kotlin.math.PI
import kotlin.math.sin

fun lerpColor(a: Color, b: Color, f: Float) = Color(
    red = a.red + (b.red - a.red) * f,
    green = a.green + (b.green - a.green) * f,
    blue = a.blue + (b.blue - a.blue) * f,
    alpha = a.alpha + (b.alpha - a.alpha) * f,
)

/**
 * Box art: the user's own picture if they set one, otherwise generated art in
 * the console's colour with big initials, a console badge and a flame for hacks.
 */
@Composable
fun GameArt(
    title: String,
    system: GameSystem,
    isHack: Boolean,
    modifier: Modifier = Modifier,
    focused: Boolean = false,
    coverPath: String? = null,
    corner: Dp = 6.dp,
    /** Show the console's name big in the middle (and no corner tag) instead of the title's initials. */
    systemLabel: Boolean = false,
) {
    val initials = title.split(' ', '-', ':')
        .filter { it.isNotBlank() && it.first().isLetterOrDigit() }
        .take(2)
        .joinToString("") { it.first().uppercase() }
        .ifEmpty { "?" }
    val cover by produceState<ImageBitmap?>(null, coverPath) {
        value = coverPath?.let { path ->
            withContext(Dispatchers.IO) { runCatching { BitmapFactory.decodeFile(path)?.asImageBitmap() }.getOrNull() }
        }
    }
    val shape = RoundedCornerShape(corner)
    BoxWithConstraints(
        modifier
            .clip(shape)
            .background(
                Brush.linearGradient(
                    listOf(lerpColor(system.accent, Color.White, 0.15f), lerpColor(system.accent, Color.Black, 0.55f)),
                ),
            )
            .then(if (focused) Modifier.border(2.dp, Color.White, shape) else Modifier),
    ) {
        val unit = maxWidth.value
        val image = cover
        if (image != null) {
            Image(image, contentDescription = title, contentScale = ContentScale.Crop, modifier = Modifier.matchParentSize())
        } else {
            Text(
                if (systemLabel) system.label else initials,
                modifier = Modifier.align(Alignment.Center),
                color = Color.White.copy(alpha = 0.92f),
                fontSize = (unit * if (systemLabel) (0.9f / maxOf(2, system.label.length)).coerceAtMost(0.34f) else 0.34f).sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
            )
        }
        if (!systemLabel) Text(
            system.label,
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding((unit * 0.06f).dp)
                .clip(RoundedCornerShape(4.dp))
                .background(Color.Black.copy(alpha = 0.5f))
                .padding(horizontal = 5.dp, vertical = 1.dp),
            color = Color.White,
            fontSize = (10f + unit * 0.02f).sp,
            fontWeight = FontWeight.Bold,
        )
        if (isHack) {
            Icon(
                Icons.Filled.LocalFireDepartment,
                contentDescription = "ROM hack",
                tint = Bd.Gold,
                modifier = Modifier.align(Alignment.TopEnd).padding((unit * 0.05f).dp).size((18f + unit * 0.06f).dp),
            )
        }
    }
}

@Composable
fun TagChip(text: String, modifier: Modifier = Modifier, strong: Boolean = false) {
    Text(
        text,
        modifier = modifier
            .clip(RoundedCornerShape(50))
            .background(if (strong) Bd.Flame.copy(alpha = 0.85f) else Bd.Glass)
            .padding(horizontal = 10.dp, vertical = 4.dp),
        color = Color.White,
        fontSize = 11.sp,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        textAlign = TextAlign.Center,
    )
}

/** Translucent rounded panel used for the PS4-style info cards. */
@Composable
fun GlassPanel(modifier: Modifier = Modifier, content: @Composable BoxScope.() -> Unit) {
    Box(
        modifier
            .clip(RoundedCornerShape(10.dp))
            .background(Bd.Panel)
            .border(1.dp, Color.White.copy(alpha = 0.08f), RoundedCornerShape(10.dp))
            .padding(14.dp),
        content = content,
    )
}

/** The round profile picture (or a person icon). [onClick] is optional. */
@Composable
fun ProfileAvatar(path: String?, size: Dp, onClick: (() -> Unit)? = null) {
    val image by produceState<ImageBitmap?>(null, path) {
        value = path?.let { p ->
            withContext(Dispatchers.IO) { runCatching { BitmapFactory.decodeFile(p)?.asImageBitmap() }.getOrNull() }
        }
    }
    Box(
        Modifier
            .size(size)
            .clip(CircleShape)
            .background(Bd.Flame)
            .border(1.5.dp, Color.White.copy(alpha = 0.6f), CircleShape)
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier),
        contentAlignment = Alignment.Center,
    ) {
        val img = image
        if (img != null) {
            Image(img, contentDescription = "Profile picture", contentScale = ContentScale.Crop, modifier = Modifier.matchParentSize())
        } else {
            Icon(Icons.Filled.Person, contentDescription = "Profile", tint = Color.White, modifier = Modifier.size(size * 0.62f))
        }
    }
}
