package com.burningdisk.app.ui.patch

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.TextButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.burningdisk.app.data.BaseRom
import com.burningdisk.app.data.Catalog
import com.burningdisk.app.data.Game
import com.burningdisk.app.data.Library
import com.burningdisk.app.data.BoxArt
import com.burningdisk.app.data.PendingPatch
import com.burningdisk.app.patch.PatchFormat
import com.burningdisk.app.patch.PatchInfo
import com.burningdisk.app.patch.Patcher
import com.burningdisk.app.ui.theme.Bd
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun PatchScreen(catalogId: String?, onBack: () -> Unit, onDone: (Game) -> Unit) {
    val context = LocalContext.current
    val library = remember { Library.get(context) }
    val data by library.data.collectAsState()
    val scope = rememberCoroutineScope()
    val hack = remember(catalogId) { catalogId?.let { id -> Catalog.load(context).firstOrNull { it.id == id } } }

    var patchName by remember { mutableStateOf<String?>(null) }
    var patchBytes by remember { mutableStateOf<ByteArray?>(null) }
    var info by remember { mutableStateOf<PatchInfo?>(null) }
    var baseId by remember { mutableStateOf<String?>(null) }
    var title by remember { mutableStateOf(hack?.name ?: "") }
    var tags by remember { mutableStateOf(hack?.tags?.joinToString(", ") ?: "") }
    var error by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var loadingPatch by remember { mutableStateOf(false) }

    // Pick the base automatically when the patch names its checksum, or the
    // catalog entry names a base we recognise.
    LaunchedEffect(info, data.baseRoms) {
        if (baseId != null && data.baseRoms.any { it.id == baseId }) return@LaunchedEffect
        val crc = info?.requiredSourceCrc
        baseId = data.baseRoms.firstOrNull { crc != null && it.crc32.equals(crc, ignoreCase = true) }?.id
            ?: data.baseRoms.firstOrNull { hack != null && it.knownAs == hack.baseGame }?.id
    }

    var choices by remember { mutableStateOf<List<Library.PatchFile>>(emptyList()) }
    fun usePatch(p: Library.PatchFile) {
        scope.launch {
            error = null
            runCatching {
                val bytes = withContext(Dispatchers.IO) { p.file.readBytes() }
                val parsed = Patcher.inspect(bytes)
                patchBytes = bytes
                info = parsed
                patchName = p.name
                if (title.isBlank()) title = Library.prettyTitle(p.name)
            }.onFailure { error = it.message ?: "Couldn't read that patch." }
        }
    }
    val patchPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            error = null
            loadingPatch = true
            runCatching { library.loadPatches(uri) }
                .onSuccess { found -> if (found.size == 1) usePatch(found.first()) else choices = found }
                .onFailure { error = it.message ?: "Couldn't open that file." }
            loadingPatch = false
        }
    }
    // A patch handed over from "Add games" on the home screen.
    LaunchedEffect(Unit) {
        PendingPatch.take()?.let { uri ->
            loadingPatch = true
            runCatching { library.loadPatches(uri) }
                .onSuccess { found -> if (found.size == 1) usePatch(found.first()) else choices = found }
                .onFailure { error = it.message ?: "Couldn't open that file." }
            loadingPatch = false
        }
    }
    val basePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            error = null
            runCatching { library.addBaseRom(uri) }
                .onSuccess { baseId = it.id }
                .onFailure { error = it.message ?: "Couldn't add that base ROM." }
        }
    }

    val base = data.baseRoms.firstOrNull { it.id == baseId }
    val portrait = LocalConfiguration.current.orientation == android.content.res.Configuration.ORIENTATION_PORTRAIT
    val crcMismatch = info?.requiredSourceCrc != null && base != null &&
        !base.crc32.equals(info!!.requiredSourceCrc, ignoreCase = true)

    Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Bd.Night, Bd.Deep)))) {
        Column(
            Modifier
                .fillMaxSize()
                .systemBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 10.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back", tint = Color.White) }
                Text(
                    if (hack != null) "Patch ${hack.name}" else "Patch a hack",
                    style = MaterialTheme.typography.headlineSmall,
                    color = Color.White,
                )
            }
            Spacer(Modifier.height(10.dp))

            val step1: @Composable (Modifier) -> Unit = { m ->
                // ---------- Step 1: patch
                Step(1, "Patch file", done = info != null, modifier = m) {
                    Text(
                        "Choose the hack's .xdelta, .bps, .ips or .ups file, or the .zip/.7z it came in.",
                        color = Bd.Muted, fontSize = 13.sp,
                    )
                    Spacer(Modifier.height(8.dp))
                    Pill(if (patchName == null) "Choose patch" else "Change patch", Icons.Filled.Description) {
                        patchPicker.launch(arrayOf("*/*"))
                    }
                    if (loadingPatch) {
                        Spacer(Modifier.height(8.dp))
                        Text("Opening…", color = Bd.Muted, fontSize = 12.sp)
                    }
                    patchName?.let {
                        Spacer(Modifier.height(8.dp))
                        Text(it, color = Color.White, fontSize = 14.sp)
                        info?.let { i ->
                            Text(
                                buildString {
                                    append("${i.format.label} patch")
                                    i.requiredSourceCrc?.let { c -> append(" · needs base CRC32 $c") }
                                    if (i.format == PatchFormat.XDELTA) append(" · checked against the base while patching")
                                },
                                color = Bd.Muted, fontSize = 12.sp,
                            )
                        }
                    }
                }

            }
            val step2: @Composable (Modifier) -> Unit = { m ->
                // ---------- Step 2: base ROM
                Step(2, "Base ROM", done = base != null && !crcMismatch, modifier = m) {
                    Text(
                        hack?.let { "Needs: ${it.baseGame}" } ?: "Pick the clean ROM this hack is built on.",
                        color = Bd.Muted, fontSize = 13.sp,
                    )
                    Spacer(Modifier.height(8.dp))
                    data.baseRoms.forEach { rom ->
                        BaseRow(rom, selected = rom.id == baseId, matches = info?.requiredSourceCrc?.equals(rom.crc32, true) == true) {
                            baseId = rom.id
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                    Pill("Add base ROM", Icons.Filled.Add) { basePicker.launch(arrayOf("*/*")) }
                    if (crcMismatch) {
                        Spacer(Modifier.height(6.dp))
                        Text(
                            "This ROM's checksum doesn't match what the patch expects. It may be a different version or region.",
                            color = Bd.Gold, fontSize = 12.sp,
                        )
                    }
                }
            }
            if (portrait) {
                step1(Modifier.fillMaxWidth())
                Spacer(Modifier.height(14.dp))
                step2(Modifier.fillMaxWidth())
            } else {
                Row(horizontalArrangement = Arrangement.spacedBy(14.dp), modifier = Modifier.fillMaxWidth()) {
                    step1(Modifier.weight(1f))
                    step2(Modifier.weight(1f))
                }
            }

            Spacer(Modifier.height(14.dp))

            // ---------- Step 3: name and create
            Step(3, "Name it", done = false, modifier = Modifier.fillMaxWidth()) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(title, { title = it }, label = { Text("Title") }, singleLine = true, modifier = Modifier.weight(1f))
                    OutlinedTextField(tags, { tags = it }, label = { Text("Tags (comma separated)") }, singleLine = true, modifier = Modifier.weight(1.4f))
                }
                Spacer(Modifier.height(12.dp))
                val ready = patchBytes != null && base != null && title.isNotBlank() && !busy
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Pill("Create hack", Icons.Filled.AutoFixHigh, primary = true, enabled = ready) {
                        busy = true
                        error = null
                        scope.launch {
                            runCatching {
                                library.createHack(
                                    base!!,
                                    patchBytes!!,
                                    title.trim(),
                                    tags.split(',').map { it.trim() }.filter { it.isNotEmpty() },
                                    description = hack?.summary,
                                )
                            }.onSuccess { game ->
                                BoxArt.get(context).fetchInBackground(listOf(game), library)
                                onDone(game)
                            }.onFailure { error = it.message ?: "Patching failed." }
                            busy = false
                        }
                    }
                    if (busy) {
                        Spacer(Modifier.width(12.dp))
                        CircularProgressIndicator(Modifier.size(22.dp), color = Color.White, strokeWidth = 2.dp)
                        Spacer(Modifier.width(10.dp))
                        Text("Patching… big games can take a minute.", color = Bd.Muted, fontSize = 12.sp)
                    }
                }
            }

            error?.let {
                Spacer(Modifier.height(12.dp))
                Text(
                    it,
                    color = Color.White,
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(Bd.Ember.copy(alpha = 0.7f))
                        .padding(12.dp)
                        .widthIn(max = 700.dp),
                )
            }
            Spacer(Modifier.height(30.dp))
        }
    }
    if (choices.isNotEmpty()) {
        AlertDialog(
            onDismissRequest = { choices = emptyList() },
            title = { Text("Which patch?") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    Text("This archive has more than one patch. Pick the one for your game version.", color = Bd.Muted, fontSize = 13.sp)
                    Spacer(Modifier.height(8.dp))
                    choices.forEach { c ->
                        Text(
                            c.name,
                            color = Color.White,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(8.dp))
                                .clickable { usePatch(c); choices = emptyList() }
                                .background(Color.White.copy(alpha = 0.06f))
                                .padding(12.dp),
                        )
                        Spacer(Modifier.height(6.dp))
                    }
                }
            },
            confirmButton = { TextButton(onClick = { choices = emptyList() }) { Text("Cancel") } },
        )
    }
}

@Composable
private fun Step(n: Int, title: String, done: Boolean, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Column(
        modifier
            .clip(RoundedCornerShape(12.dp))
            .background(Bd.Panel)
            .border(1.dp, if (done) Color(0x887BD389) else Color.White.copy(alpha = 0.08f), RoundedCornerShape(12.dp))
            .padding(14.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(24.dp).clip(RoundedCornerShape(50)).background(if (done) Color(0xFF2E7D4F) else Bd.Ember),
                contentAlignment = Alignment.Center,
            ) { Text("$n", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold) }
            Spacer(Modifier.width(8.dp))
            Text(title, color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Medium)
        }
        Spacer(Modifier.height(8.dp))
        content()
    }
}

@Composable
private fun BaseRow(rom: BaseRom, selected: Boolean, matches: Boolean, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .clickable(onClick = onClick)
            .background(if (selected) Color.White.copy(alpha = 0.12f) else Color.Transparent)
            .padding(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            if (selected) Icons.Filled.CheckCircle else Icons.Filled.RadioButtonUnchecked,
            null,
            tint = if (selected) Bd.Flame else Bd.Muted,
            modifier = Modifier.size(18.dp),
        )
        Spacer(Modifier.width(8.dp))
        Column(Modifier.weight(1f)) {
            Text(rom.knownAs ?: rom.fileName, color = Color.White, fontSize = 13.sp)
            Text("CRC32 ${rom.crc32}${if (matches) " · matches patch" else ""}", color = if (matches) Color(0xFF7BD389) else Bd.Muted, fontSize = 11.sp)
        }
    }
}

@Composable
private fun Pill(label: String, icon: ImageVector, primary: Boolean = false, enabled: Boolean = true, onClick: () -> Unit) {
    Row(
        Modifier
            .clip(RoundedCornerShape(50))
            .clickable(enabled = enabled, onClick = onClick)
            .background(
                when {
                    !enabled -> Color.White.copy(alpha = 0.08f)
                    primary -> Color.White
                    else -> Bd.Glass
                },
            )
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val c = when {
            !enabled -> Bd.Muted
            primary -> Bd.Ember
            else -> Color.White
        }
        Icon(icon, null, tint = c, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(6.dp))
        Text(label, color = c, fontWeight = FontWeight.Medium)
    }
}
