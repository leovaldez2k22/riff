package com.musicglass.personal

import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp

/** The field shown before this one, so that the next stands right. */
private class FieldStand { var kind = ""; var cards = emptyList<ProviderHomeCard>(); var state: DriftState? = null; var opened: String? = null }

/** The Library as one field of covers; artists are round. Choosing another kind sends the rest away and gathers that one. */
@Composable internal fun BoxScope.LibraryField(kind: String, cards: List<ProviderHomeCard>, source: LibraryItems.Kind, stands: MutableMap<String, String>, top: Dp, bottom: Dp, signIn: (@Composable () -> Unit)?,
    line: (ProviderHomeCard) -> String, isNow: (ProviderHomeCard) -> Boolean, playing: Boolean, busy: String?, canPlay: (ProviderHomeCard) -> Boolean, onRetry: (() -> Unit)?,
    onFront: (ProviderHomeCard) -> Unit, onOpen: (ProviderHomeCard) -> Unit, onPlay: (ProviderHomeCard) -> Unit, onMore: () -> Unit) {
    val scope = rememberCoroutineScope()
    val stand = remember { FieldStand() }
    val keys = remember(cards) { cards.map { it.key() } }
    val drift = remember(kind, keys) {
        val old = stand.state; val same = stand.kind == kind
        val grew = old != null && same && cards.size >= stand.cards.size && stand.cards.indices.all { stand.cards[it].key() == keys[it] }
        val at = if (old != null && same) stand.cards.getOrNull(old.middle)?.key() else { old?.let { stands[stand.kind] = stand.cards.getOrNull(it.middle)?.key().orEmpty() }; stands[kind] }
        // What was put in front of the others since is where the field stays as long as nobody has moved it.
        val next = if (grew) old else DriftState(if (old != null && same && old.middle == 0) 0 else keys.indexOf(at), scope)
        stand.kind = kind; stand.cards = cards; stand.state = next; stand.opened = null
        next!!
    }
    DisposableEffect(Unit) { onDispose { stands[stand.kind] = stand.opened ?: stand.state?.let { stand.cards.getOrNull(it.middle)?.key() }.orEmpty() } }
    val near by remember(drift) { derivedStateOf { DriftLayout.nearEdge(drift.places, drift.at) } }
    LaunchedEffect(drift, source) { snapshotFlow { if (near && !source.loading && source.moreProblem == null && source.problem == null) source.next else null }.collect { if (it != null) onMore() } }
    val front = cards.getOrNull(drift.middle)
    LaunchedEffect(front) { front?.let(onFront) }
    fun tap(i: Int) { val card = cards.getOrNull(i) ?: return; drift.go(i); if (card.track() == null) stand.opened = card.key(); onOpen(card) }
    DriftField(drift, cards, Modifier.fillMaxSize(), round = { it.kind == CatalogKind.Artist }, top = top, bottom = bottom + RiffPosters.caption, anyOpens = true, faint = Color.Black.copy(alpha = .04f), ring = { it.videoId != null && isNow(it) },
        describe = { i -> cards.getOrNull(i)?.let { listOf(it.title, line(it)).filter(String::isNotBlank).joinToString(", ") }.orEmpty() }, onTap = ::tap)
    if (signIn != null) Box(Modifier.align(Alignment.TopCenter).padding(top = top)) { signIn() }
    else if (onRetry != null) Box(Modifier.align(Alignment.TopCenter).padding(top = top, start = RiffArtist.edge, end = RiffArtist.edge)) { LibraryTrouble(source.problem.orEmpty(), "library_retry", onRetry) }
    front?.let { card -> DriftCaption(card, line(card), isNow(card) && playing, source.moreProblem, bottom, busy = busy == card.key(), onPlay = if (canPlay(card)) ({ uiHaptic(); onPlay(card) }) else null, onMore = onMore) }
}
