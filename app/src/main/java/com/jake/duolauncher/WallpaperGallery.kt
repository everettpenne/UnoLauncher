package com.jake.duolauncher

import com.jake.duolauncher.appearance.*

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Wallpapers: where a wallpaper is chosen, laid out as a Galaxy's "Change wallpapers" is. Your own pictures first (Photos, then any folders
 * you have added), then Uno's collection a row to a kind, each row scrolling sideways, then the drawn dune scenes. Tapping any picture opens
 * the full-screen preview ([WallpaperEditor]) with Home's icons over it; nothing changes until Done there.
 */
@Composable
internal fun WallpapersPage(backgrounds: LauncherBackgroundController, dark: Boolean) {
    val context = LocalContext.current
    val sections = remember { BundledWallpapers.sections(context) }
    val scope = rememberCoroutineScope()
    // The one being copied out of the app, so its tile can show that something is happening.
    var opening by remember { mutableStateOf<String?>(null) }
    if (backgrounds.loading && !backgrounds.previewPending) androidx.compose.material3.LinearProgressIndicator(Modifier.fillMaxWidth(), color = SettingsAccent)
    SettingsGroup(header = "Gallery", footer = "Any picture on your phone. You frame it and choose a style before it is set.") {
        row { ActionRow(androidx.compose.ui.res.stringResource(R.string.wallpaper_choose_photo), "background-choose", enabled = !backgrounds.loading,
            onClick = backgrounds::choosePhoto) }
    }
    sections.forEach { section ->
        Column(Modifier.fillMaxWidth().testTag("wallpaper-section-${section.title.lowercase().replace(' ', '-')}"), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(section.title, Modifier.weight(1f).semantics { heading() }, style = UnoType.headline.copy(fontWeight = FontWeight.SemiBold))
                Text(section.wallpapers.size.toString(), style = UnoType.footnote, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                items(section.wallpapers, key = { it.id }) { wallpaper ->
                    BundledTile(wallpaper, busy = opening == wallpaper.id, enabled = opening == null && !backgrounds.loading) {
                        opening = wallpaper.id
                        scope.launch {
                            val uri = withContext(Dispatchers.IO) { BundledWallpapers.stage(context, wallpaper) }
                            opening = null
                            if (uri != null) backgrounds.choosePicture(uri)
                        }
                    }
                }
            }
        }
    }
    SettingsGroup(header = "Dunes", footer = "Drawn by Uno as you look at them, with a day and a night version that follow light and dark.") {
        row { Box(Modifier.padding(vertical = Space.M.dp)) {
            BuiltInBackgroundPicker(backgrounds.builtin.takeIf { !backgrounds.photoSelected }, backgrounds::chooseBuiltin, dark) } }
    }
    WallpaperFolderGroups(backgrounds)
}

/** One wallpaper of the collection: its picture at a phone's proportions, and its name under it. */
@Composable
private fun BundledTile(wallpaper: BundledWallpaper, busy: Boolean, enabled: Boolean, onClick: () -> Unit) {
    val context = LocalContext.current
    val thumbnail by produceState<android.graphics.Bitmap?>(null, wallpaper.id) {
        value = withContext(Dispatchers.IO) { BundledWallpapers.thumbnail(context, wallpaper) }
    }
    Column(Modifier.width(112.dp).clip(Corner.medium).clickable(enabled = enabled, role = Role.Button, onClick = onClick)
        .semantics(mergeDescendants = true) { contentDescription = wallpaper.title }.testTag("bundled-${wallpaper.id}"),
        verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Box(Modifier.fillMaxWidth().height(248.dp).clip(Corner.medium).background(MaterialTheme.colorScheme.onSurface.copy(alpha = .08f)), contentAlignment = Alignment.Center) {
            thumbnail?.let { Image(it.asImageBitmap(), null, Modifier.matchParentSize(), contentScale = ContentScale.Crop) }
            if (busy) CircularProgressIndicator(Modifier.size(28.dp), color = Color.White, strokeWidth = 3.dp)
        }
        Text(wallpaper.title, Modifier.padding(horizontal = 4.dp).padding(bottom = 4.dp), style = UnoType.footnote, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}
