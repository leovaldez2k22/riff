package com.musicglass.personal.keep

import android.text.format.Formatter
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.DownloadDone
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.musicglass.personal.FrostedAlertDialog
import com.musicglass.personal.HapticCue
import com.musicglass.personal.R
import com.musicglass.personal.string
import com.musicglass.personal.uiHaptic
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

/** What is kept on the phone, by id. */
@Composable internal fun kept(): Map<String, Kept> { val context = LocalContext.current; val all by remember(context) { KeepStore.get(context) }.all.collectAsStateWithLifecycle(); return remember(all) { all.associateBy { it.id } } }
/** The same of one song, for a row of a long list. */
@Composable internal fun kept(id: String): Kept? { val context = LocalContext.current; val store = remember(context) { KeepStore.get(context) }
    val one by remember(store, id) { store.all.map { all -> all.firstOrNull { it.id == id } }.distinctUntilChanged() }.collectAsStateWithLifecycle(store.of(id)); return one }

/** How a song, an album or a film stands: nothing of it here, on its way, stopped by [trouble], or all here. */
internal data class KeepSum(val done: Int, val moving: Int, val of: Int, val part: Int?, val trouble: KeepTrouble?) {
    val whole get() = of > 0 && done == of
    companion object {
        fun of(ids: List<String>, kept: Map<String, Kept>): KeepSum { val mine = ids.mapNotNull(kept::get); val moving = mine.filter { it.state == KeepState.Waiting || it.state == KeepState.Running }
            return KeepSum(mine.count { it.state == KeepState.Done }, moving.size, ids.size, mine.singleOrNull()?.takeIf { it.state == KeepState.Running }?.part, if (moving.isEmpty()) mine.firstNotNullOfOrNull { it.trouble } else null) }
    }
}
internal fun KeepTrouble.said() = when (this) { KeepTrouble.Space -> R.string.keep_no_room; KeepTrouble.Refused -> R.string.keep_refused; KeepTrouble.Server -> R.string.keep_failed }
internal fun sizeOf(context: android.content.Context, all: Collection<Kept>) = Formatter.formatShortFileSize(context, all.sumOf { it.got })

/** What one button for [sum] says and does: download, stop, try again, or remove after asking. [draw] draws it in the page's own look. */
@Composable internal fun KeepAction(name: String, ids: List<String>, sum: KeepSum, onAdd: () -> Unit, help: Int = R.string.keep_remove_help, draw: @Composable (icon: ImageVector, words: String, tag: String, onClick: () -> Unit) -> Unit) {
    val context = LocalContext.current; var asks by remember { mutableStateOf(false) }; fun remove() = KeepStore.get(context).remove(ids)
    when {
        sum.whole -> draw(Icons.Rounded.DownloadDone, string(R.string.keep_done), "keep_done") { asks = true }
        sum.moving > 0 -> draw(Icons.Rounded.Close, if (sum.of > 1) string(R.string.keep_x_of_x, sum.done, sum.of) else sum.part?.let { string(R.string.keep_percent, it) } ?: string(R.string.keep_waiting), "keep_stop") {
            uiHaptic(HapticCue.Selection); val store = KeepStore.get(context); store.remove(ids.filter { store.of(it)?.state != KeepState.Done }) }
        sum.trouble != null -> draw(Icons.Rounded.Refresh, string(R.string.keep_again), "keep_again") { uiHaptic(HapticCue.Confirm); onAdd() }
        else -> draw(Icons.Rounded.Download, string(R.string.keep_add), "keep_add") { uiHaptic(HapticCue.Confirm); onAdd() }
    }
    if (asks) FrostedAlertDialog({ asks = false }, { Text(string(R.string.keep_remove_x, name)) }, { Text(string(help)) },
        { TextButton({ asks = false; uiHaptic(HapticCue.Confirm); remove() }, Modifier.testTag("keep_remove_yes")) { Text(string(R.string.keep_remove)) } }, { TextButton({ asks = false }) { Text(string(R.string.cancel)) } })
}
