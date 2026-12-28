package com.musicglass.personal

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import kotlinx.coroutines.launch

/**
 * An artist's page (0.46.0): top songs as a chart of their plays, the records as a shelf to drag, what there is to see in
 * wide pictures, then similar artists and the biography. Whatever YouTube leaves out is left out here.
 */
@Composable internal fun ArtistPage(model: ShellModel, bottom: Dp, id: String, data: CatalogPage, provider: YouTubeMusicProvider, playback: PlaybackGateway,
    onNotice: (String) -> Unit, problem: String? = null, onRetry: () -> Unit = {}) {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val sections = remember(data) { artistSections(data.shelves) }
    val details = remember(id, provider.authRevision) { RecordDetails { provider.completeCollection(it) } }
    val tone = rememberPageGround(data.artworkUrl, PageColour.DEEP)
    val list = rememberLazyListState()
    val density = LocalDensity.current
    val window = LocalWindowInfo.current.containerSize.height
    val heroHeight = with(density) { (window * .5f).toDp() }.coerceIn(RiffArtist.heroLeast, RiffArtist.heroMost)
    val now by remember(playback) { derivedStateOf { Triple(playback.state.mediaId.removePrefix("yt:"), playback.state.playing, playback.state.queueTitle) } }
    val (playingId, playing, from) = now
    // "Pause" only where this page's own Play started what is heard.
    val ours = from.isNotBlank() && from == data.title
    val songs = remember(sections) { sections.songs?.cards.orEmpty().mapNotNull { it.track() }.map { it.copy(artistId = it.artistId ?: id) } }
    var starting by remember(id) { mutableStateOf(false) }
    fun open(card: ProviderHomeCard) = openCatalogCard(model, card) { scope.launch { playRealTrack(provider, playback, it, onNotice) } }
    /** Plays an artist video thumbnail in the Watch player (review 6.2). */
    fun watchVideo(card: ProviderHomeCard) {
        val track = card.track() ?: run { open(card); return }
        PlaybackModes.choose(context, station = false, watching = true)
        model.sheet = "mini"
        scope.launch { playRealTrack(provider, playback, track.copy(isMusic = false, artistId = track.artistId ?: id), onNotice, video = true) }
    }
    fun all(section: ProviderHomeSection, videos: Boolean = false) {
        section.more?.let { uiHaptic(); model.openArtistShelf(it, artistShelfTitle(section.title, data.title), videos = videos) }
    }
    /** The whole list behind "See all" where there is one: the five shown start at once and the rest follow. */
    fun play(shuffle: Boolean) {
        if (ours && !shuffle) { playback.toggle(); return }
        if (songs.isEmpty() || starting) return
        val more = sections.songs?.more?.browseId?.takeIf { it.startsWith("VL") }
        if (more == null) { playback.playCollection(songs, 0, data.title, shuffle); return }
        starting = shuffle
        val request = if (shuffle) null else playback.playGrowingCollection(songs, 0, data.title)
        scope.launch {
            try {
                val rest = provider.browseCatalog(more).getOrNull()?.let { p -> p.albumTracks.ifEmpty { p.cards } }.orEmpty().mapNotNull { it.track() }.map { it.copy(artistId = it.artistId ?: id) }
                if (request == null) playback.playCollection(rest.ifEmpty { songs }, 0, data.title, true)
                else playback.appendToCollection(request, rest.filterNot { r -> songs.any { it.videoId == r.videoId } })
            } finally { starting = false }
        }
    }
    fun radio(station: ProviderRadio) {
        if (starting) return
        starting = true
        scope.launch {
            try {
                provider.artistRadio(station).fold(
                    onSuccess = { if (it.isEmpty()) onNotice(string(R.string.up_next_is_unavailable)) else playback.playCollection(it, 0, string(R.string.x_radio, data.title)) },
                    onFailure = { onNotice(it.message ?: string(R.string.up_next_is_unavailable)) })
            } finally { starting = false }
        }
    }
    fun playRecord(card: ProviderHomeCard, at: Int?) { scope.launch { details.play(card, at, playback, onNotice) } }

    val shown = { with(density) { barShown(list.firstVisibleItemIndex, list.firstVisibleItemScrollOffset, heroHeight.toPx(), RiffArtist.bar.toPx()) } }
    Box(Modifier.fillMaxSize().drawBehind { drawRect(tone.value) }.testTag("artist_detail")) {
        LazyColumn(Modifier.fillMaxSize().testTag("artist_list"), state = list, contentPadding = PaddingValues(bottom = bottom + RiffSpace.section), horizontalAlignment = Alignment.CenterHorizontally) {
            item("hero") {
                Box(Modifier.fillMaxWidth().heightIn(min = heroHeight).clipToBounds()) {
                    CatalogArtwork(data.artworkUrl, id, Modifier.matchParentSize().testTag("collection_artwork").graphicsLayer { if (list.firstVisibleItemIndex == 0) translationY = list.firstVisibleItemScrollOffset * .35f })
                    Box(Modifier.matchParentSize().drawBehind { drawRect(Brush.verticalGradient(0f to Color.Black.copy(alpha = .32f), .26f to Color.Transparent, .45f to tone.value.copy(alpha = .1f), 1f to tone.value)) })
                    Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(horizontal = RiffArtist.edge).padding(top = RiffArtist.heroLeast / 2, bottom = RiffSpace.chipGap)) {
                        // The name leaves as the bar takes it over.
                        Text(data.title, color = White, style = RiffArtist.name.copy(shadow = RiffOverPicture.textShadow), modifier = Modifier.graphicsLayer { alpha = heroNameAlpha(shown()) }.semantics { heading() }.testTag("artist_name"))
                        data.artist?.audience?.takeIf(String::isNotBlank)?.let { Text(it, color = White, style = RiffArtist.title.copy(shadow = RiffOverPicture.textShadow), modifier = Modifier.testTag("artist_audience")) }
                        FlowRow(Modifier.padding(top = RiffSpace.block), horizontalArrangement = Arrangement.spacedBy(RiffSpace.rowPad), verticalArrangement = Arrangement.spacedBy(RiffSpace.rowPad)) {
                            if (songs.isNotEmpty()) {
                                val up = ours && playing
                                PillAction(if (up) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, string(if (up) R.string.pause else R.string.play), "artist_play", light = true) { uiHaptic(); play(false) }
                                RoundAction(Icons.Rounded.Shuffle, string(R.string.shuffle), "artist_shuffle", enabled = !starting) { uiHaptic(HapticCue.Spin); play(true) }
                            }
                            data.artist?.radio?.let { station -> PillAction(Icons.Rounded.Sensors, string(R.string.radio), "artist_radio", enabled = !starting) { uiHaptic(); radio(station) } }
                        }
                    }
                }
            }
            if (problem != null) item("problem") {
                Column(Modifier.fillMaxWidth().padding(horizontal = RiffArtist.edge)) {
                    Text(problem, color = White, style = RiffArtist.small)
                    TextButton(hapticClick(onRetry)) { Text(string(R.string.try_again), color = White) }
                }
            }
            sections.songs?.let { shelf -> item("songs") {
                Column(Modifier.widthIn(max = RiffArtist.widest).padding(top = RiffSpace.section)) {
                    PageHeading(string(R.string.top_songs), onAll = shelf.more?.let { { all(shelf) } })
                    val shares = remember(shelf) { playShares(shelf.cards) }
                    Column(Modifier.padding(horizontal = RiffArtist.edge)) { shelf.cards.take(ARTIST_SONGS).forEachIndexed { i, song ->
                        ArtistSongRow(song, i, shares?.getOrNull(i), song.videoId == playingId, playing) { open(song) } } }
                }
            } }
            if (sections.albums != null || sections.singles != null) item("records") { Records(id, sections, details, tone, playingId, playing, ::all, ::playRecord, ::open) }
            if (sections.videos != null || sections.live != null) item("screen") { OnScreen(id, sections, { all(it, videos = true) }, ::watchVideo, ::open) }
            sections.others.forEachIndexed { i, shelf -> item("other:$i") { Box(Modifier.padding(top = RiffArtist.section)) {
                HomeCardShelf(shelf.title, shelf.cards, RiffArtist.other, onMore = shelf.more?.takeUnless { it.browseId.startsWith("UC") }?.let { { all(shelf) } }, onOpen = ::open) } } }
            sections.similar?.let { shelf -> item("similar") { Column(Modifier.padding(top = RiffArtist.section)) {
                PageHeading(shelf.title)
                LazyRow(contentPadding = PaddingValues(horizontal = RiffArtist.edge), horizontalArrangement = Arrangement.spacedBy(RiffSpace.rowGap)) { itemsIndexed(shelf.cards, key = { i, c -> "$i:${c.key()}" }) { _, card ->
                    Column(Modifier.width(RiffArtist.fan).cardPeek(card, RiffArtist.smallCorner) { open(card) }.padding(bottom = RiffSpace.rowGap), horizontalAlignment = Alignment.CenterHorizontally) {
                        CatalogArtwork(card.artworkUrl, card.key(), Modifier.size(RiffArtist.fan).clip(CircleShape))
                        Text(card.title, color = White, style = RiffArtist.title, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = RiffSpace.item))
                        Text(card.facts?.count ?: card.subtitle, color = PageColour.dim, style = RiffArtist.small, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                } }
            } } }
            if (data.description.isNotBlank()) item("about") { About(id, data) }
        }
        ArtistBar(data.title, tone, shown, model::back,
            if (songs.isEmpty()) null else ours && playing) { uiHaptic(); play(false) }
    }
}
private const val ARTIST_SONGS = 5

/** 0 while the picture is in view, 1 once the name has gone under the bar. */
internal fun barShown(item: Int, offset: Int, hero: Float, bar: Float): Float = if (item > 0) 1f else ((offset - (hero - bar * 4f)) / bar).coerceIn(0f, 1f)

/** Crossfade curve for the large hero artist name: fades out over the first 75% of the bar transition. */
internal fun heroNameAlpha(shown: Float): Float = (1f - (shown / .75f)).coerceIn(0f, 1f)

/** Crossfade curve for the sticky bar title: fades in from 20% to 100%, overlapping the hero name with no blank gap. */
internal fun stickyTitleAlpha(shown: Float): Float = ((shown - .2f) / .8f).coerceIn(0f, 1f)

@Composable private fun ArtistBar(name: String, tone: State<Color>, shown: () -> Float, onBack: () -> Unit, playing: Boolean?, onPlay: () -> Unit) {
    val up by remember { derivedStateOf { stickyTitleAlpha(shown()) > .01f } }
    Row(Modifier.fillMaxWidth().drawBehind {
        val s = shown()
        if (s > 0f) drawRect(Brush.verticalGradient(0f to tone.value, .72f to tone.value.copy(alpha = .92f), 1f to Color.Transparent), alpha = s)
    }.statusBarsPadding().heightIn(min = RiffArtist.bar).padding(horizontal = RiffSpace.rowGap), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(RiffSpace.touch).clip(CircleShape).background(Color.Black.copy(alpha = .32f)).clickable(role = Role.Button, onClick = hapticClick(onBack)).testTag("artist_back"), contentAlignment = Alignment.Center) {
            Icon(Icons.AutoMirrored.Filled.ArrowBack, string(R.string.back), tint = White) }
        if (up) {
            Text(name, color = White, style = RiffArtist.button, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f).padding(horizontal = RiffSpace.item).graphicsLayer {
                val a = stickyTitleAlpha(shown())
                alpha = a
                translationY = (1f - a) * RiffSpace.item.toPx()
            }.testTag("artist_bar_title"))
            if (playing != null) Box(Modifier.graphicsLayer { alpha = stickyTitleAlpha(shown()) }) {
                RoundAction(if (playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, string(if (playing) R.string.pause else R.string.play), "artist_bar_play", light = true, size = RiffSpace.touch, onClick = onPlay)
            }
        }
    }
}

@Composable private fun Records(id: String, sections: ArtistSections, details: RecordDetails, tone: State<Color>, playingId: String, playing: Boolean,
    onAll: (ProviderHomeSection) -> Unit, onPlay: (ProviderHomeCard, Int?) -> Unit, onOpen: (ProviderHomeCard) -> Unit) {
    val albums = sections.albums; val singles = sections.singles
    var second by rememberSaveable(id) { mutableStateOf(albums == null) }
    val shelf = (if (second) singles else albums) ?: albums ?: singles ?: return
    // Where each side was left: coming back from an album finds the same record in front.
    var albumAt by rememberSaveable(id) { mutableIntStateOf(0) }; var singleAt by rememberSaveable(id) { mutableIntStateOf(0) }
    Column(Modifier.fillMaxWidth().padding(top = RiffSpace.section)) {
        Column(Modifier.align(Alignment.CenterHorizontally).widthIn(max = RiffArtist.widest)) {
            val both = albums != null && singles != null
            PageHeading(if (both) string(R.string.records) else shelf.title, onAll = shelf.more?.let { { onAll(shelf) } })
            if (both) Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = RiffArtist.edge), horizontalArrangement = Arrangement.spacedBy(RiffSpace.item)) {
                ChoiceChip(albums.title, !second, "records_albums") { uiHaptic(HapticCue.Selection); second = false }
                ChoiceChip(singles.title, second, "records_singles") { uiHaptic(HapticCue.Selection); second = true }
            }
        }
        key(shelf) { RecordShelf(shelf.cards, second, details, tone, if (second) singleAt else albumAt, { if (second) singleAt = it else albumAt = it }, playingId, playing, onPlay, onOpen) }
    }
}

/** Videos and live performances share a place: the first large, the rest in a row. Tap opens the Watch player; "Play as a song" stays in the options sheet (review 6.2). */
@Composable private fun OnScreen(id: String, sections: ArtistSections, onAll: (ProviderHomeSection) -> Unit, onWatch: (ProviderHomeCard) -> Unit, onPlayAsSong: (ProviderHomeCard) -> Unit) {
    val videos = sections.videos; val live = sections.live
    var second by rememberSaveable(id) { mutableStateOf(videos == null) }
    val shelf = (if (second) live else videos) ?: videos ?: live ?: return
    Column(Modifier.widthIn(max = RiffArtist.widest).padding(top = RiffArtist.section)) {
        val both = videos != null && live != null
        // "UC…" links came back empty for every artist tried (4 December): no button that leads nowhere.
        PageHeading(if (both) string(R.string.on_screen) else shelf.title, onAll = shelf.more?.takeUnless { it.browseId.startsWith("UC") }?.let { { onAll(shelf) } })
        if (both) Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = RiffArtist.edge).padding(bottom = RiffSpace.rowGap), horizontalArrangement = Arrangement.spacedBy(RiffSpace.item)) {
            ChoiceChip(videos.title, !second, "screen_videos") { uiHaptic(HapticCue.Selection); second = false }
            ChoiceChip(string(R.string.live_shows), second, "screen_live") { uiHaptic(HapticCue.Selection); second = true }
        }
        val first = shelf.cards.first()
        val firstSong = first.track()?.takeIf { !it.isLive }?.let { { onPlayAsSong(first) } }
        Box(Modifier.fillMaxWidth().padding(horizontal = RiffArtist.edge).aspectRatio(WIDE).clip(RoundedCornerShape(RiffArtist.videoCorner)).cardPeek(first, RiffArtist.videoCorner, playAsSong = firstSong) { onWatch(first) }.testTag("artist_video")) {
            CatalogArtwork(first.artworkUrl, first.key(), Modifier.matchParentSize())
            Box(Modifier.matchParentSize().drawBehind { drawRect(Brush.verticalGradient(.45f to Color.Transparent, 1f to Color.Black.copy(alpha = .84f))) })
            Column(Modifier.align(Alignment.BottomStart).padding(RiffSpace.block)) {
                Text(first.title, color = White, style = RiffArtist.button, maxLines = 2, overflow = TextOverflow.Ellipsis)
                first.facts?.count?.let { Text(it, color = PageColour.dim, style = RiffArtist.small) }
            }
        }
        if (shelf.cards.size > 1) LazyRow(Modifier.padding(top = RiffSpace.block), contentPadding = PaddingValues(horizontal = RiffArtist.edge), horizontalArrangement = Arrangement.spacedBy(RiffSpace.rowGap)) {
            itemsIndexed(shelf.cards.drop(1), key = { i, c -> "$i:${c.key()}" }) { _, card ->
                val cardSong = card.track()?.takeIf { !it.isLive }?.let { { onPlayAsSong(card) } }
                Column(Modifier.width(RiffArtist.video).cardPeek(card, RiffArtist.smallCorner, playAsSong = cardSong) { onWatch(card) }.padding(bottom = RiffSpace.rowGap)) {
                    CatalogArtwork(card.artworkUrl, card.key(), Modifier.fillMaxWidth().aspectRatio(WIDE).clip(RoundedCornerShape(RiffArtist.smallCorner)))
                    Text(card.title, color = White, style = RiffArtist.title, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = RiffSpace.item))
                    Text(card.facts?.count ?: card.subtitle, color = PageColour.dim, style = RiffArtist.small, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}
private const val WIDE = 16f / 9f

@Composable private fun About(id: String, data: CatalogPage) {
    var open by rememberSaveable(id) { mutableStateOf(false) }
    var cut by remember { mutableStateOf(false) }
    Column(Modifier.widthIn(max = RiffArtist.widest).fillMaxWidth().padding(top = RiffArtist.section)) {
        PageHeading(string(R.string.about))
        Text(data.description, color = PageColour.dim, style = RiffArtist.body, maxLines = if (open) Int.MAX_VALUE else 3, overflow = TextOverflow.Ellipsis,
            onTextLayout = { if (!open) cut = it.hasVisualOverflow }, modifier = Modifier.padding(horizontal = RiffArtist.edge).testTag("artist_about"))
        Row(Modifier.padding(start = RiffArtist.edge, end = RiffSpace.rowGap).heightIn(min = RiffSpace.touch), verticalAlignment = Alignment.CenterVertically) {
            Text(data.artist?.views.orEmpty(), color = PageColour.dim, style = RiffArtist.small, modifier = Modifier.weight(1f))
            if (cut || open) Box(Modifier.heightIn(min = RiffSpace.touch).clip(CircleShape).clickable(role = Role.Button) { uiHaptic(); open = !open }.padding(horizontal = RiffSpace.item).testTag("artist_more"), contentAlignment = Alignment.Center) {
                Text(string(if (open) R.string.less else R.string.more), color = White, style = RiffArtist.title) }
        }
    }
}
