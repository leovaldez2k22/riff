package com.musicglass.personal.watch

import android.util.Base64
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.window.Dialog
import com.musicglass.personal.HapticCue
import com.musicglass.personal.R
import com.musicglass.personal.hapticClick
import com.musicglass.personal.string
import com.musicglass.personal.uiHaptic
import java.io.ByteArrayOutputStream
import java.net.URLEncoder

/** The questions of the window "Search filters", each with its answers and the number YouTube knows an answer by; 0 is none. */
internal enum class SiftPart(val label: Int, val answers: List<Pair<Int, Int>>) {
    Type(R.string.watch_filter_type, listOf(R.string.watch_any to 0, R.string.watch_type_video to 1, R.string.watch_shorts to 9, R.string.watch_type_channel to 2, R.string.watch_type_list to 3)),
    Length(R.string.watch_filter_length, listOf(R.string.watch_any to 0, R.string.watch_short_length to 1, R.string.watch_middle_length to 3, R.string.watch_long_length to 2)),
    Date(R.string.watch_filter_date, listOf(R.string.watch_any to 0, R.string.watch_date_hour to 1, R.string.watch_date_today to 2, R.string.watch_date_week to 3, R.string.watch_date_month to 4, R.string.watch_date_year to 5)),
    Order(R.string.watch_filter_order, listOf(R.string.watch_order_relevance to 0, R.string.watch_order_popular to 3, R.string.watch_order_new to 2)),
}
/** What a video can be asked to have, by its place in YouTube's list. */
internal enum class SiftFeature(val words: String?, val label: Int, val field: Int) { Live(null, R.string.watch_live, 8), FourK("4K", 0, 14), Hd("HD", 0, 4), Captions(null, R.string.watch_feature_captions, 5), Commons(null, R.string.watch_feature_cc, 6), Round("360°", 0, 15), Vr("VR180", 0, 26), Deep("3D", 0, 7), Hdr("HDR", 0, 25) }

/** The answers given in "Search filters". */
internal data class SearchSift(val given: Map<SiftPart, Int> = emptyMap(), val has: Set<SiftFeature> = emptySet()) {
    val any get() = given.any { it.value != 0 } || has.isNotEmpty()
    fun with(part: SiftPart, answer: Int) = copy(given = if (answer == 0) given - part else given + (part to answer))
    /** As YouTube's own address carries it: a small message of numbers, written in letters. Null when nothing is asked. */
    val params: String? get() { if (!any) return null; val inside = ByteArrayOutputStream()
        fun ByteArrayOutputStream.number(field: Int, value: Int) { var tag = field shl 3; while (tag > 0x7F) { write(tag and 0x7F or 0x80); tag = tag ushr 7 }; write(tag); write(value) }
        given[SiftPart.Date]?.let { inside.number(1, it) }; given[SiftPart.Type]?.let { inside.number(2, it) }; given[SiftPart.Length]?.let { inside.number(3, it) }; has.sortedBy { it.field }.forEach { inside.number(it.field, 1) }
        val all = ByteArrayOutputStream(); given[SiftPart.Order]?.let { all.number(1, it) }; if (inside.size() > 0) { all.write(0x12); all.write(inside.size()); all.write(inside.toByteArray()) }
        return URLEncoder.encode(Base64.encodeToString(all.toByteArray(), Base64.URL_SAFE or Base64.NO_WRAP), "UTF-8") }
}

/** The window "Search filters": its answers count only once they are applied. */
@OptIn(ExperimentalLayoutApi::class)
@Composable internal fun SiftWindow(now: SearchSift, onClose: () -> Unit, onApply: (SearchSift) -> Unit) { var next by remember { mutableStateOf(now) }; var open by remember { mutableStateOf<SiftPart?>(null) }
    Dialog(onClose) { Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(WatchLook.panelCorner)).background(WatchLook.raised).padding(vertical = WatchLook.inset).testTag("watch_sift")) {
        Text(string(open?.label ?: R.string.watch_filters), color = White, style = WatchLook.page, modifier = Modifier.padding(horizontal = WatchLook.card).padding(bottom = WatchLook.gap).semantics { heading() })
        Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())) {
            val part = open; if (part != null) part.answers.forEach { (label, answer) -> WatchChoiceRow(string(label), (next.given[part] ?: 0) == answer, "watch_sift:${part.name}:$answer") { next = next.with(part, answer); open = null } }
            else { SiftPart.entries.forEach { one -> Row(Modifier.fillMaxWidth().heightIn(min = WatchLook.touch).clickable(role = Role.Button, onClick = hapticClick { open = one }).padding(horizontal = WatchLook.card).testTag("watch_sift:${one.name}"), Arrangement.spacedBy(WatchLook.gap), Alignment.CenterVertically) {
                Text(string(one.label), color = White, style = WatchLook.menu, modifier = Modifier.weight(1f)); Text(string(one.answers.first { it.second == (next.given[one] ?: 0) }.first), color = WatchLook.dim, style = WatchLook.body); Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = WatchLook.dim, modifier = Modifier.size(WatchLook.card)) } }
                Text(string(R.string.watch_filter_features), color = White, style = WatchLook.menu, modifier = Modifier.padding(horizontal = WatchLook.card, vertical = WatchLook.gap))
                FlowRow(Modifier.fillMaxWidth().padding(horizontal = WatchLook.card), horizontalArrangement = Arrangement.spacedBy(WatchLook.gap)) { SiftFeature.entries.forEach { one -> val on = one in next.has
                    Box(Modifier.heightIn(min = WatchLook.touch).toggleable(on, role = Role.Checkbox) { uiHaptic(HapticCue.Selection); next = next.copy(has = if (on) next.has - one else next.has + one) }.testTag("watch_sift_has:${one.name}"), contentAlignment = Alignment.Center) {
                        Text(one.words ?: string(one.label), color = if (on) WatchLook.onChosen else WatchLook.accent, style = WatchLook.button, modifier = Modifier.clip(RoundedCornerShape(WatchLook.inset)).background(if (on) WatchLook.accent else WatchLook.raised).border(WatchLook.thinLine, WatchLook.accent, RoundedCornerShape(WatchLook.inset)).padding(horizontal = WatchLook.badgeEdge, vertical = WatchLook.headingTop)) } } } } }
        Row(Modifier.align(Alignment.End).padding(horizontal = WatchLook.gap)) { Blue(string(R.string.cancel), "watch_sift_cancel") { if (open != null) open = null else onClose() }; if (open == null) Blue(string(R.string.watch_apply), "watch_sift_apply") { onApply(next) } }
    } } }
