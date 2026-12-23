package com.musicglass.personal

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull

private val MIX_LIST = Regex("[A-Za-z0-9_-]{2,120}")
private val MIX_PARAMS = Regex("[A-Za-z0-9_%=-]{1,600}")
private const val MIX_TITLE = 40
private const val MIXES = 20

/**
 * 1.0: one of YouTube Music's ways to go on from a song ("All", "Familiar", "Discover", "Chill"), as it names them for
 * that song. [whole] is the one it starts with, which is the queue Riff has always had.
 */
internal data class QueueMix(val title: String, val playlistId: String, val params: String?, val whole: Boolean = false) {
    fun encode() = "$title\n$playlistId\n${params.orEmpty()}"
    companion object {
        /** Null for text that is not one, so a saved queue then goes on as it always did. */
        fun decode(text: String?): QueueMix? = text?.split('\n')?.takeIf { it.size == 3 }?.let { (title, list, params) ->
            QueueMix(title, list, params.ifEmpty { null }).takeIf(QueueMix::usable) }
    }
}
private fun QueueMix.usable() = title.isNotBlank() && title.length <= MIX_TITLE && playlistId.matches(MIX_LIST) && params?.matches(MIX_PARAMS) != false

/** What comes after a song: the songs, the mark of the next page, and the mixes offered with it. */
internal class UpNext(val tracks: List<ProviderTrack>, val next: String?, val mixes: List<QueueMix> = emptyList())

/** The chips over YouTube Music's own queue, in the queue's "subHeaderChipCloud"; "Save", in its header, is not one of them. */
internal fun queueMixes(root: JsonElement): List<QueueMix> {
    val chips = catalogRenderers(catalogRenderer(catalogRenderer(root, "musicQueueRenderer"), "chipCloudRenderer"), "chipCloudChipRenderer").mapNotNull { chip ->
        val watch = catalogRenderer(chip["navigationEndpoint"] ?: return@mapNotNull null, "watchEndpoint") ?: return@mapNotNull null
        val title = catalogRenderers(chip, "text").firstOrNull()?.let(::catalogText).orEmpty().trim()
        QueueMix(title, watch.text("playlistId").orEmpty(), watch.text("params"), (chip["isSelected"] as? JsonPrimitive)?.booleanOrNull == true).takeIf(QueueMix::usable)
    }.distinctBy(QueueMix::title).take(MIXES)
    val first = chips.indexOfFirst(QueueMix::whole).coerceAtLeast(0)
    return if (chips.size < 2) emptyList() else chips.mapIndexed { i, chip -> chip.copy(whole = i == first) }
}
private fun JsonObject.text(key: String) = (this[key] as? JsonPrimitive)?.contentOrNull

/** The mixes under "Autoplay": the one in use is light. */
@Composable internal fun QueueMixChips(mixes: List<String>, chosen: String, onMix: (String) -> Unit) {
    val list = rememberLazyListState(mixes.indexOf(chosen).coerceAtLeast(0))
    LazyRow(Modifier.fillMaxWidth().padding(bottom = RiffSpace.item).selectableGroup().testTag("queue_mixes"), state = list,
        contentPadding = PaddingValues(horizontal = RiffQueuePage.edge), horizontalArrangement = Arrangement.spacedBy(RiffSpace.item)) {
        items(mixes, key = { it }) { mix -> ChoiceChip(mix, mix == chosen, "queue_mix:$mix", ground = PageColour.button) { if (mix != chosen) { uiHaptic(HapticCue.Selection); onMix(mix) } } }
    }
}

/** Recommendations stop at this many entries in the queue when they are added on their own. */
internal const val RADIO_QUEUE_AUTO_LIMIT = 80
/** And at this many when the listener scrolls for more (Q18-096). */
internal const val RADIO_QUEUE_LIMIT = 200

/**
 * Whether to fetch more recommendations now. On their own: while playing, within four entries of the end. Asked for
 * by scrolling to the last song: whenever nothing is being fetched already, up to [RADIO_QUEUE_LIMIT].
 */
internal fun radioShouldExtend(onDemand: Boolean, ready: Boolean, playing: Boolean, remaining: Int, size: Int, busy: Boolean): Boolean =
    !busy && if (onDemand) size < RADIO_QUEUE_LIMIT else ready && playing && remaining <= 4 && size < RADIO_QUEUE_AUTO_LIMIT
