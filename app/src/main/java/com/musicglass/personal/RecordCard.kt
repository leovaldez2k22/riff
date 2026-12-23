package com.musicglass.personal

import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.launch

/** A record lifted off the wall: its disc, what it is, its most played songs, and the way to all of them. */
@Composable internal fun RecordCard(card: ProviderHomeCard, details: RecordDetails, playingId: String?, playing: Boolean, onPlay: (Int?) -> Unit, onOpen: () -> Unit, onClose: () -> Unit) {
    val motion = LocalMotionPolicy.current
    val scope = rememberCoroutineScope()
    val up = remember { Animatable(0f) }
    LaunchedEffect(Unit) { up.animateTo(1f, GlassMotion.timed(GlassMotion.screenMs, motion)) }
    fun close(then: () -> Unit = {}) { scope.launch { up.animateTo(0f, GlassMotion.exit(GlassMotion.selectionMs, motion)); onClose(); then() } }
    LaunchedEffect(card) { details.want(card) }
    val page = details.page(card); val songs = page?.albumTracks.orEmpty()
    val here = playingId != null && songs.any { it.videoId == playingId }
    val tone = rememberPageTone(card.artworkUrl)
    val away = statusBarAway()
    Dialog({ close() }, DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        KeepStatusBarAway(away)
        Box(Modifier.fillMaxSize().graphicsLayer { alpha = up.value }, contentAlignment = Alignment.Center) {
            Box(Modifier.matchParentSize().background(Color.Black.copy(alpha = .62f)).clearAndSetSemantics {}.clickable(remember { MutableInteractionSource() }, null) { close() })
            Box(Modifier.systemBarsPadding().verticalScroll(rememberScrollState()).padding(RiffArtist.edge)) {
                Box(Modifier.widthIn(max = RiffPosters.card).fillMaxWidth().graphicsLayer { translationY = RiffPosters.rise.toPx() * (1f - up.value) }
                    .shadow(RiffRecord.lift, RoundedCornerShape(RiffPosters.cardCorner)).clip(RoundedCornerShape(RiffPosters.cardCorner)).drawBehind { drawRect(tone.value) }
                    .pointerInput(Unit) { detectTapGestures {} }.semantics { paneTitle = card.title }.testTag("record_card")) {
                    TinyCover(card.artworkUrl, Modifier.matchParentSize()); Box(Modifier.matchParentSize().background(RECORD_SHADE))
                    Column(Modifier.padding(top = RiffPosters.cardTop, bottom = RiffSpace.rowPad), horizontalAlignment = Alignment.CenterHorizontally) {
                        val out by animateDpAsState(if (here) RiffPosters.discPlaying else RiffPosters.disc, GlassMotion.timed(GlassMotion.playerMs, motion), label = "disc")
                        Box(Modifier.size(RiffPosters.sleeve)) {
                            RecordDisc(card.artworkUrl, card.key(), false, here && playing, Modifier.fillMaxSize().padding(RiffSpace.tight).graphicsLayer { translationY = -out.toPx() * up.value })
                            CatalogArtwork(card.artworkUrl, card.key(), Modifier.fillMaxSize().shadow(RiffRecord.lift, RoundedCornerShape(RiffRecord.corner)).clip(RoundedCornerShape(RiffRecord.corner)))
                        }
                        Row(Modifier.fillMaxWidth().padding(start = RiffArtist.edge, end = RiffSpace.block, top = RiffSpace.block, bottom = RiffSpace.item), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(card.title, color = White, style = RiffArtist.record, maxLines = 3, overflow = TextOverflow.Ellipsis, modifier = Modifier.semantics { heading() }.testTag("record_card_title"))
                                Text(recordLine(card, page), color = PageColour.dim, style = RiffArtist.small)
                            }
                            RoundAction(if (here && playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, string(if (here && playing) R.string.pause else R.string.play), "record_card_play", light = true) { uiHaptic(); onPlay(null) }
                        }
                        val error = details.error(card)
                        if (page == null && error != null) Column(Modifier.fillMaxWidth().padding(horizontal = RiffArtist.edge)) {
                            Text(error, color = White, style = RiffArtist.small)
                            TextButton(hapticClick { scope.launch { details.want(card) } }) { Text(string(R.string.try_again), color = White) }
                        } else if (page == null) Box(Modifier.padding(horizontal = RiffArtist.edge)) { ListSkeleton(string(R.string.loading), rows = 3) }
                        val best = remember(songs) { mostPlayed(songs) }
                        best.forEachIndexed { place, (i, share) -> RecordSong(place + 1, songs[i], share, songs[i].videoId == playingId) { uiHaptic(); onPlay(i) } }
                        Box(Modifier.fillMaxWidth().heightIn(min = RiffSpace.touch).clickable(onClick = hapticClick { close(onOpen) }).padding(horizontal = RiffSpace.block).testTag("record_card_all"), contentAlignment = Alignment.CenterStart) {
                            Text(if (songs.size > 1) string(R.string.all_n_songs, songs.size) else string(R.string.open_album), color = White, style = RiffArtist.button) }
                    }
                    Box(Modifier.align(Alignment.TopEnd).padding(RiffSpace.rowPad)) { RoundAction(Icons.Rounded.Close, string(R.string.close), "record_card_close", size = RiffSpace.touch) { uiHaptic(); close() } }
                }
            }
        }
    }
}
private const val BEST = 4

/** The four most played songs, by their place on the record, with their share of the most played one. Empty for a single song or without counts. */
internal fun mostPlayed(songs: List<ProviderHomeCard>): List<Pair<Int, Float>> {
    val known = songs.withIndex().mapNotNull { (i, song) -> song.facts?.number?.let { i to it } }.sortedByDescending { it.second }
    val most = known.firstOrNull()?.second?.takeIf { it > 0 && known.size > 1 } ?: return emptyList()
    return known.take(BEST).map { (i, n) -> i to n.toFloat() / most }
}
