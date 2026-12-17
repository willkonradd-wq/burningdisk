package com.burningdisk.app.ui.saves

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Backup
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.Upload
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.burningdisk.app.data.Game
import com.burningdisk.app.data.GameSystem
import com.burningdisk.app.data.Library
import com.burningdisk.app.data.SaveManager
import com.burningdisk.app.ui.components.GameArt
import com.burningdisk.app.ui.theme.Bd
import java.text.DateFormat
import java.util.Date
import kotlinx.coroutines.launch

/** One place for every game's saves: import, export, delete and full backups. */
@Composable
fun SavesScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val library = remember { Library.get(context) }
    val saves = remember { SaveManager(context, library) }
    val data by library.data.collectAsState()
    val scope = rememberCoroutineScope()
    var message by remember { mutableStateOf<String?>(null) }
    var target by remember { mutableStateOf<Game?>(null) }
    var confirmDelete by remember { mutableStateOf<Game?>(null) }
    // Bumped after any change so the save info below re-reads the files.
    var version by remember { mutableIntStateOf(0) }

    fun perform(action: suspend () -> String) {
        scope.launch {
            message = runCatching { action() }.getOrElse { it.message ?: "Something went wrong." }
            version++
        }
    }

    val importer = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        val game = target ?: return@rememberLauncherForActivityResult
        if (uri != null) perform { saves.import(game, uri); "Save imported for ${game.title}. It loads next time you start the game." }
    }
    val exporter = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri: Uri? ->
        val game = target ?: return@rememberLauncherForActivityResult
        if (uri != null) perform {
            saves.export(game, context.contentResolver.openOutputStream(uri)!!)
            "Exported ${game.title}'s save."
        }
    }
    val backup = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri: Uri? ->
        if (uri != null) perform {
            val n = saves.backupAll(context.contentResolver.openOutputStream(uri)!!)
            "Backed up $n save file(s)."
        }
    }
    val restore = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) perform { "Restored ${saves.restore(uri)} save file(s)." }
    }

    Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Bd.Night, Bd.Deep)))) {
        Column(Modifier.fillMaxSize().systemBarsPadding().padding(horizontal = 16.dp, vertical = 8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back", tint = Color.White) }
                Text("Saves", style = MaterialTheme.typography.headlineSmall, color = Color.White)
            }
            Text(
                "Your saves live inside BurningDisk. Import a save from another emulator or device, export one to use elsewhere, " +
                    "or back them all up to Drive or Downloads.",
                color = Bd.Muted, fontSize = 13.sp,
                modifier = Modifier.padding(start = 12.dp, end = 12.dp, bottom = 8.dp).widthIn(max = 760.dp),
            )
            Row(
                Modifier.padding(start = 12.dp, bottom = 8.dp).horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Pill("Back up all saves", Icons.Filled.Backup, primary = true) {
                    backup.launch("BurningDisk saves ${DateFormat.getDateInstance(DateFormat.SHORT).format(Date()).replace('/', '-')}.zip")
                }
                Pill("Restore a backup", Icons.Filled.Restore) { restore.launch(arrayOf("application/zip", "*/*")) }
            }
            message?.let {
                Text(it, color = Bd.Gold, fontSize = 13.sp, modifier = Modifier.padding(start = 12.dp, bottom = 8.dp))
            }

            if (data.games.isEmpty()) {
                Text("Add some games first.", color = Bd.Muted, modifier = Modifier.padding(12.dp))
            }
            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp), contentPadding = PaddingValues(bottom = 24.dp)) {
                items(data.games, key = { it.id }) { game ->
                    val info = remember(game.id, version) { saves.info(game) }
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(Bd.Panel)
                            .border(1.dp, Color.White.copy(alpha = 0.06f), RoundedCornerShape(12.dp))
                            .padding(12.dp),
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            GameArt(game.title, game.system, game.isHack, Modifier.size(46.dp), coverPath = game.coverPath)
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text(game.title, color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(
                                    if (info.inGame != null) {
                                        "In-game save: ${kb(info.inGameBytes)} · " +
                                            DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(info.inGameUpdated))
                                    } else {
                                        "No in-game save yet"
                                    },
                                    color = if (info.inGame != null) Color(0xFF7BD389) else Bd.Muted,
                                    fontSize = 12.sp,
                                )
                                Text(
                                    listOfNotNull(
                                        if (info.hasState) "Save state" else null,
                                        if (info.hasResume) "Resume point" else null,
                                    ).joinToString(" · ").ifEmpty { "No save states" },
                                    color = Bd.Muted, fontSize = 12.sp,
                                )
                            }
                        }
                        Spacer(Modifier.height(10.dp))
                        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Pill("Import save", Icons.Filled.Download) {
                                target = game
                                importer.launch(arrayOf("*/*"))
                            }
                            if (info.inGame != null) {
                                Pill("Export", Icons.Filled.Upload) {
                                    target = game
                                    exporter.launch(saves.exportName(game))
                                }
                            }
                            if (info.inGame != null || info.hasState || info.hasResume) {
                                Pill("Delete", Icons.Filled.Delete) { confirmDelete = game }
                            }
                        }
                        if (game.system == GameSystem.NDS) {
                            Spacer(Modifier.height(6.dp))
                            Text(
                                if (com.burningdisk.app.data.storeEdition) "Dual-screen games: .sav files from other emulators work, as do .dsv files."
                                else "DS: .sav files from DraStic, melonDS or other emulators work, as do DeSmuME .dsv files.",
                                color = Bd.Muted, fontSize = 11.sp,
                            )
                        }
                    }
                }
            }
        }
    }

    confirmDelete?.let { game ->
        AlertDialog(
            onDismissRequest = { confirmDelete = null },
            title = { Text("Delete saves for ${game.title}?") },
            text = { Text("This deletes the in-game save, save state and resume point. Export or back up first if you might want them.") },
            confirmButton = {
                TextButton(onClick = {
                    confirmDelete = null
                    perform { saves.delete(game); "Deleted saves for ${game.title}." }
                }) { Text("Delete", color = Bd.Flame) }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = null }) { Text("Cancel") } },
        )
    }
}

private fun kb(bytes: Long) = if (bytes < 1024) "$bytes B" else "${bytes / 1024} KB"

@Composable
private fun Pill(label: String, icon: ImageVector, primary: Boolean = false, onClick: () -> Unit) {
    Row(
        Modifier
            .clip(RoundedCornerShape(50))
            .clickable(onClick = onClick)
            .background(if (primary) Color.White else Bd.Glass)
            .padding(horizontal = 14.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val c = if (primary) Bd.Ember else Color.White
        Icon(icon, null, tint = c, modifier = Modifier.size(16.dp))
        Spacer(Modifier.width(6.dp))
        Text(label, color = c, fontSize = 13.sp)
    }
}
