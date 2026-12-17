package com.burningdisk.app.ui.vault

import com.burningdisk.app.data.discImportTip
import com.burningdisk.app.data.supportedSystemsText
import com.burningdisk.app.data.longLabel
import com.burningdisk.app.data.label
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Verified
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.burningdisk.app.data.Library
import com.burningdisk.app.ui.theme.Bd
import kotlinx.coroutines.launch

/** The base ROM vault: clean ROMs the user owns, ready for patching. */
@Composable
fun BaseRomScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val library = remember { Library.get(context) }
    val data by library.data.collectAsState()
    val scope = rememberCoroutineScope()
    var message by remember { mutableStateOf<String?>(null) }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris: List<Uri> ->
        scope.launch {
            var added = 0
            var failed: String? = null
            uris.forEach { uri -> runCatching { library.addBaseRoms(uri) }.onSuccess { added += it.size }.onFailure { failed = it.message } }
            if (uris.isNotEmpty()) message = "Added $added base ROM(s)." + (failed?.let { " $it" } ?: "")
        }
    }

    Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Bd.Night, Bd.Deep)))) {
        Column(Modifier.fillMaxSize().systemBarsPadding().padding(horizontal = 20.dp, vertical = 10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back", tint = Color.White) }
                Text("Base ROMs", style = MaterialTheme.typography.headlineSmall, color = Color.White)
                Spacer(Modifier.weight(1f))
                Row(
                    Modifier
                        .clip(RoundedCornerShape(50))
                        .clickable { picker.launch(arrayOf("*/*")) }
                        .background(Color.White)
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Filled.Add, null, tint = Bd.Ember, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Add base ROM", color = Bd.Ember, fontWeight = FontWeight.Medium)
                }
            }
            Text(
                "Keep clean copies of games you own here. BurningDisk checks each one's checksum so it can match hacks to the exact version they need.",
                color = Bd.Muted,
                fontSize = 13.sp,
                modifier = Modifier.padding(start = 12.dp, top = 4.dp, bottom = 10.dp),
            )
            message?.let { Text(it, color = Bd.Gold, fontSize = 13.sp, modifier = Modifier.padding(start = 12.dp, bottom = 8.dp)) }
            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp), contentPadding = PaddingValues(bottom = 24.dp)) {
                items(data.baseRoms, key = { it.id }) { rom ->
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(Bd.Panel)
                            .padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            Icons.Filled.Verified,
                            null,
                            tint = if (rom.knownAs != null) Color(0xFF7BD389) else Bd.Muted,
                            modifier = Modifier.size(22.dp),
                        )
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            Text(rom.knownAs ?: rom.fileName, color = Color.White, fontSize = 15.sp)
                            Text(
                                buildString {
                                    append(rom.system?.longLabel ?: "Unknown system")
                                    append(" · CRC32 ${rom.crc32} · ${rom.size / 1024} KB")
                                    if (rom.knownAs == null) append(" · unrecognised version")
                                },
                                color = Bd.Muted,
                                fontSize = 12.sp,
                            )
                        }
                        IconButton(onClick = { scope.launch { library.removeBaseRom(rom.id) } }) {
                            Icon(Icons.Filled.Delete, "Remove", tint = Bd.Muted)
                        }
                    }
                }
            }
            if (data.baseRoms.isEmpty()) {
                Spacer(Modifier.height(20.dp))
                Text("No base ROMs yet.", color = Bd.Muted, modifier = Modifier.padding(start = 12.dp))
            }
        }
    }
}
