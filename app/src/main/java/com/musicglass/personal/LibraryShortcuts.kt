package com.musicglass.personal

import android.content.pm.PackageManager
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle

internal fun songCountLabel(count: Int, noun: String = "song") =
    if (count == 0) string(R.string.none_yet) else quantity(if (noun == "file") R.plurals.n_files else R.plurals.n_songs, count)

/** Downloads summary for its Library tile: finished songs and how many are still downloading. */
internal data class DownloadSummary(val ready: Int, val active: Int) {
    val label get() = if (active > 0) string(R.string.downloading_x_2, active) else songCountLabel(ready)
}

/** Library's Downloads, On device and Encore: what each holds now, and its page behind it. */
@Composable internal fun LibraryShortcuts(model: ShellModel, provider: YouTubeMusicProvider) {
    val context = LocalContext.current
    val store = remember(context) { OfflineMusicStore.get(context) }
    val revision by store.revision.collectAsStateWithLifecycle()
    var downloads by remember { mutableStateOf<DownloadSummary?>(null) }
    LaunchedEffect(revision) {
        downloads = withContext(Dispatchers.IO) {
            val scope = store.currentScope
            val rows = store.shown(scope, store.rows(scope, except = listOf(DownloadState.Metadata, DownloadState.Cancelled)))
            DownloadSummary(rows.count { store.audio(scope, it.track.videoId) != null }, rows.count { it.status?.pending == true })
        }
    }
    val permitted = context.checkSelfPermission(audioLibraryPermission()) == PackageManager.PERMISSION_GRANTED
    var files by remember { mutableStateOf<Int?>(null) }
    LaunchedEffect(permitted) { if (permitted) files = LocalAudioRepository(context).list().getOrNull()?.size }
    val week = encoreWeek(provider)
    Column { LibraryShortcutRow(downloads?.label.orEmpty(), if (!permitted) string(R.string.allow_access) else files?.let { songCountLabel(it, "file") }.orEmpty(), week?.let(::encoreDuration).orEmpty()) { model.push(it) }
        Edition.OwnServerRow(model) }
}

/** The three buttons grow with their text and share the tallest one's height. Very large text needs their whole width, so there they scroll. */
@Composable internal fun LibraryShortcutRow(downloads: String, device: String, encore: String, onOpen: (Route) -> Unit) {
    val large = LocalDensity.current.fontScale > RiffQueuePage.largeText
    Row(Modifier.fillMaxWidth().then(if (large) Modifier.horizontalScroll(rememberScrollState()) else Modifier).height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(RiffSpace.item)) {
        @Composable fun button(name: Int, line: String, tag: String, to: Route) = Column((if (large) Modifier else Modifier.weight(1f)).fillMaxHeight().heightIn(min = RiffLibrary.shortcut).clip(RoundedCornerShape(RiffLibrary.shortcutCorner))
            .background(RiffLibrary.ground).border(RiffLibrary.line, White.copy(alpha = .1f), RoundedCornerShape(RiffLibrary.shortcutCorner)).clickable(role = Role.Button, onClick = hapticClick { onOpen(to) })
            .padding(horizontal = RiffLibrary.shortcutSide, vertical = RiffSpace.item).testTag(tag), verticalArrangement = Arrangement.Center) {
            Text(string(name), color = White, style = RiffLibrary.shortcutName, maxLines = 1, overflow = TextOverflow.Ellipsis)
            // An empty line keeps its place, so nothing moves when the number comes.
            Text(line, color = PageColour.dim, style = RiffLibrary.shortcutLine, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        button(R.string.downloads, downloads, "library_downloads", Route.Downloads)
        button(R.string.on_device, device, "library_device", Route.DeviceAudio)
        button(R.string.encore, encore, "library_encore", Route.Encore)
    }
}
