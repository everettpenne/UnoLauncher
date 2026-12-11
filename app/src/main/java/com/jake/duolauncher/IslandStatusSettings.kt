package com.jake.duolauncher

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.jake.duolauncher.island.IslandStatus
import com.jake.duolauncher.island.IslandStatusLog
import com.jake.duolauncher.island.IslandStatusSnapshot
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Island settings > Status: what the island can see right now, said in words first and as values behind Show Details, with a Copy row so
 * it can be pasted to whoever is working out a fault. Read afresh every two seconds while the page is open (a player's state is Android's,
 * not Compose's, so nothing would tell this page it changed).
 */
@Composable
internal fun IslandStatusGroup(store: ExtrasStore) {
    val context = LocalContext.current.applicationContext
    var status by remember { mutableStateOf<IslandStatusSnapshot?>(null) }
    var history by remember { mutableStateOf(emptyList<String>()) }
    var details by rememberSaveable { mutableStateOf(false) }
    var copied by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        while (true) {
            status = withContext(Dispatchers.Default) { IslandStatus.read(context) }
            history = IslandStatusLog.recent()
            delay(2000)
        }
    }
    LaunchedEffect(copied) { if (copied) { delay(2500); copied = false } }
    val clipboard = androidx.compose.ui.platform.LocalClipboard.current
    val scope = rememberCoroutineScope()
    val s = status
    SettingsGroup(header = "Status", tag = "island-status", footer = "What the island can see at this moment, for working out a fault. Start the music or the directions first, " +
        "then open this page. Recent changes are kept in memory only, as counts and yes or no: never which app was in front or what was playing. " +
        "Nothing leaves the phone unless you copy it and paste it somewhere.") {
        if (s == null) row { ValueRow("Reading", "…") }
        else {
            IslandStatus.findings(s).forEachIndexed { i, finding -> row { StatusText(finding, "island-status-finding-$i") } }
            if (!s.mediaDetails) row { ActionRow("Turn On Media Details", "island-status-media-details") { store.setMediaDetails(true) } }
            row { ActionRow(if (details) "Hide Details" else "Show Details", "island-status-details") { details = !details } }
            if (details) {
                IslandStatus.rows(s).forEach { (name, value) ->
                    row { if (value.length > 22) StatusText("$name\n$value", null) else ValueRow(name, value) }
                }
                row { StatusText("Recent changes\n" + (if (history.isEmpty()) "None yet" else history.joinToString("\n")), "island-status-history") }
            }
            row { ActionRow(if (copied) "Copied" else "Copy Status", "island-status-copy") {
                val text = IslandStatus.text(s, IslandStatusLog.recent())
                scope.launch { clipboard.setClipEntry(androidx.compose.ui.platform.ClipEntry(android.content.ClipData.newPlainText("Uno island status", text))); copied = true }
            } }
        }
    }
}

@Composable
private fun StatusText(text: String, tag: String?) {
    Column(Modifier.fillMaxWidth().padding(vertical = 12.dp).then(if (tag != null) Modifier.testTag(tag) else Modifier)) {
        val first = text.substringBefore('\n')
        Text(first)
        if ('\n' in text) Text(text.substringAfter('\n'), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
