package com.musicglass.personal

import android.content.Context
import android.view.accessibility.AccessibilityManager
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.FormatListBulleted
import androidx.compose.material.icons.rounded.BubbleChart
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch

private const val VIDEOS_LIST_KEY = "artist_videos_list"
private fun artistVideosPrefs(context: Context) = context.applicationContext.getSharedPreferences("music_collections", Context.MODE_PRIVATE)

/**
 * Artist → On Screen → Videos → See all:
 * Uses Library's interactive cover field (grid) by default with a header toggle to switch to a list,
 * and opens every tapped video in the dedicated video player ([EpisodePlayerHost]).
 */
@Composable internal fun ArtistVideosScreen(
    model: ShellModel,
    bottom: Dp,
    collectionId: String,
    routeTitle: String,
    data: CatalogPage,
    provider: YouTubeMusicProvider,
    playback: PlaybackGateway,
    onNotice: (String) -> Unit,
    complete: Boolean = true,
    loadingError: String? = null,
    onRetry: () -> Unit = {},
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val videos = remember(data) {
        val raw = if (data.albumTracks.isNotEmpty()) data.albumTracks else data.cards
        raw.filter { it.videoId != null || it.track() != null }
    }
    val now by remember(playback) { derivedStateOf { Triple(playback.state.mediaId.removePrefix("yt:"), playback.state.playing, playback.state.music) } }
    val (playingId, playing, _) = now

    val talkBack = remember(context) { context.getSystemService(AccessibilityManager::class.java)?.isTouchExplorationEnabled == true }
    val low = LocalConfiguration.current.screenHeightDp.dp < RiffLibrary.low
    var wantList by rememberSaveable(collectionId) {
        mutableStateOf(artistVideosPrefs(context).getBoolean(VIDEOS_LIST_KEY, false) || talkBack)
    }
    val asList = wantList || low
    var query by rememberSaveable(collectionId) { mutableStateOf("") }
    var byName by rememberSaveable(collectionId) { mutableStateOf(false) }
    var playlistTrack by remember { mutableStateOf<ProviderTrack?>(null) }
    playlistTrack?.let { PlaylistPicker(it, { playlistTrack = null }, onNotice) }

    fun watchVideo(card: ProviderHomeCard) {
        val track = card.track() ?: return
        if (track.isLive) {
            model.sheet = "mini"
            scope.launch { playRealTrack(provider, playback, track, onNotice, video = true) }
            return
        }
        PlaybackModes.choose(context, station = false, watching = true)
        model.sheet = "mini"
        scope.launch {
            playRealTrack(provider, playback, track.copy(isMusic = false), onNotice, video = true)
        }
    }

    fun playAsSong(card: ProviderHomeCard) {
        val track = card.track() ?: return
        scope.launch { playRealTrack(provider, playback, track, onNotice, video = false) }
    }

    fun videoLine(card: ProviderHomeCard): String = listOfNotNull(
        card.facts?.count?.takeIf { it.isNotBlank() },
        card.durationMs?.takeIf { it > 0 }?.let(::trackLength),
        card.subtitle.takeIf { it.isNotBlank() && card.facts?.count.isNullOrBlank() },
    ).joinToString(" · ").replace(" • ", " · ")

    val headingTitle = routeTitle.substringBefore(" · ").ifBlank { data.title.ifBlank { string(R.string.videos) } }
    val artistName = routeTitle.substringAfter(" · ", "").ifBlank { data.artistName }
    val countText = if (videos.isEmpty()) "" else "${videos.size}${if (!complete) "+" else ""}"
    val subtitle = listOf(artistName, countText).filter(String::isNotBlank).joinToString(" · ")

    val status = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    var headHeight by remember { mutableStateOf(RiffArtist.bar + status + RiffSpace.block) }
    val drift = rememberDriftState(collectionId)
    val front = videos.getOrNull(drift.middle); val opened = rememberOpened()
    val tone = rememberPageGround(front?.artworkUrl ?: data.artworkUrl)

    Box(Modifier.fillMaxSize().drawBehind {
        drawRect(tone.value)
        if (!asList) drawRect(Brush.radialGradient(0f to Color.White.copy(alpha = .08f), .45f to Color.Transparent, 1f to Color.Black.copy(alpha = .4f)))
    }.testTag("artist_videos_screen")) {
        when {
            videos.isEmpty() && loadingError != null -> Box(Modifier.padding(top = headHeight, start = RiffArtist.edge, end = RiffArtist.edge)) {
                ContentProblem(loadingError, onRetry = onRetry, onSignIn = { model.push(Route.Account) })
            }
            videos.isEmpty() && !complete -> Box(Modifier.padding(top = headHeight, start = RiffArtist.edge, end = RiffArtist.edge)) {
                ListSkeleton(string(R.string.loading_from_youtube_music))
            }
            videos.isEmpty() -> Box(Modifier.padding(top = headHeight, start = RiffArtist.edge, end = RiffArtist.edge)) {
                ContentEmpty(string(R.string.nothing_more_here))
            }
            asList -> {
                val filtered = remember(videos, query, byName) {
                    val needle = query.trim()
                    val matched = if (needle.isEmpty()) videos else videos.filter {
                        it.title.contains(needle, ignoreCase = true) || it.subtitle.contains(needle, ignoreCase = true)
                    }
                    if (byName) matched.sortedBy { it.title.lowercase() } else matched
                }
                // By the video and not by its place, so that another order moves the rows.
                val keys = remember(filtered) { occurrenceKeys(filtered) { it.key() } }
                val listState = rememberLazyListState()
                val soft = with(density) { RiffLibrary.soft.toPx() }
                LazyColumn(
                    Modifier.fillMaxSize().arrives(opened()).graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }.drawWithContent {
                        drawContent()
                        val a = headHeight.toPx()
                        drawRect(Brush.verticalGradient(0f to Color.Transparent, 1f to Color.Black, startY = a - soft / 2, endY = a + soft / 2), blendMode = androidx.compose.ui.graphics.BlendMode.DstIn)
                    }.testTag("artist_videos_list"),
                    state = listState,
                    contentPadding = PaddingValues(top = headHeight, bottom = bottom + RiffSpace.section),
                ) {
                    if (loadingError != null) item("error") {
                        Row(Modifier.fillMaxWidth().padding(horizontal = RiffArtist.edge, vertical = RiffSpace.item), verticalAlignment = Alignment.CenterVertically) {
                            Text(loadingError, color = White, style = RiffArtist.small, modifier = Modifier.weight(1f))
                            TextButton(hapticClick(onRetry)) { Text(string(R.string.try_again), color = White) }
                        }
                    }
                    item("tools") {
                        ArtistVideosTools(headingTitle, query, { query = it }, byName) {
                            uiHaptic(HapticCue.Selection); byName = !byName; scope.launch { listState.scrollToItem(0) }
                        }
                    }
                    if (!complete) item("loading_more") {
                        Text(string(R.string.loading_more_songs_x_so_far, videos.size), color = PageColour.dim, style = RiffArtist.small,
                            modifier = Modifier.padding(horizontal = RiffArtist.edge, vertical = RiffSpace.tight))
                    }
                    if (filtered.isEmpty() && query.isNotBlank()) item("none") {
                        Text(string(R.string.nothing_matches_x, query.trim()), color = PageColour.dim, style = RiffArtist.body,
                            modifier = Modifier.padding(RiffArtist.edge))
                    }
                    itemsIndexed(filtered, key = { i, _ -> keys[i] }, contentType = { _, _ -> "video_row" }) { index, card -> Lively {
                        ArtistVideoRow(
                            card = card,
                            index = index,
                            line = videoLine(card),
                            isPlaying = card.videoId != null && card.videoId == playingId,
                            onWatch = { uiHaptic(); watchVideo(card) },
                            onPlayAsSong = { uiHaptic(); playAsSong(card) },
                            onEnqueue = { scope.launch { enqueueRealTrack(provider, playback, card, onNotice) } },
                            onAddToPlaylist = { playlistTrack = it },
                            onNotice = onNotice,
                            scope = scope,
                        )
                    } }
                }
            }
            else -> {
                DriftField(
                    state = drift,
                    cards = videos,
                    modifier = Modifier.fillMaxSize().arrives(opened()),
                    top = headHeight,
                    bottom = bottom + RiffPosters.caption,
                    anyOpens = true,
                    faint = Color.Black.copy(alpha = .04f),
                    ring = { it.videoId != null && it.videoId == playingId },
                    describe = { i -> videos.getOrNull(i)?.let { listOf(it.title, videoLine(it)).filter(String::isNotBlank).joinToString(", ") }.orEmpty() },
                    onTap = { i ->
                        val card = videos.getOrNull(i) ?: return@DriftField
                        drift.go(i)
                        uiHaptic()
                        watchVideo(card)
                    },
                )
                front?.let { card ->
                    DriftCaption(
                        card = card,
                        line = videoLine(card),
                        on = playing && card.videoId == playingId,
                        problem = loadingError,
                        bottom = bottom,
                        onPlay = {
                            uiHaptic()
                            if (card.videoId == playingId) playback.toggle() else watchVideo(card)
                        },
                        onMore = onRetry,
                    )
                }
            }
        }

        ArtistVideosHead(
            title = headingTitle,
            subtitle = subtitle,
            asList = asList,
            showToggle = !low,
            tone = tone,
            onBack = model::back,
            onToggleView = {
                uiHaptic(HapticCue.Selection)
                wantList = !wantList
                artistVideosPrefs(context).edit().putBoolean(VIDEOS_LIST_KEY, wantList).apply()
            },
            modifier = Modifier.onSizeChanged { headHeight = with(density) { it.height.toDp() } },
        )
    }
}

@Composable private fun ArtistVideosHead(
    title: String,
    subtitle: String,
    asList: Boolean,
    showToggle: Boolean,
    tone: State<Color>,
    onBack: () -> Unit,
    onToggleView: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier.fillMaxWidth().blockTouchesBelow().drawBehind {
            if (asList) drawRect(tone.value.copy(alpha = .94f))
            else drawRect(Brush.verticalGradient(0f to Color.Black.copy(alpha = .5f), 1f to Color.Transparent))
        }.statusBarsPadding().padding(horizontal = RiffSpace.rowGap, vertical = RiffSpace.item).heightIn(min = RiffArtist.bar),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(RiffSpace.item),
    ) {
        VideoHeadButton(Icons.AutoMirrored.Filled.ArrowBack, string(R.string.back), "artist_videos_back", hapticClick(onBack))
        Column(Modifier.weight(1f)) {
            Text(title, color = White, style = RiffArtist.heads, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.semantics { heading() })
            if (subtitle.isNotBlank()) Text(subtitle, color = PageColour.dim, style = RiffArtist.small, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.testTag("artist_videos_count"))
        }
        if (showToggle) {
            VideoHeadButton(
                icon = if (asList) Icons.Rounded.BubbleChart else Icons.AutoMirrored.Rounded.FormatListBulleted,
                label = string(if (asList) R.string.show_as_field else R.string.show_as_list),
                tag = "artist_videos_view",
                onClick = onToggleView,
            )
        }
    }
}

@Composable private fun VideoHeadButton(icon: ImageVector, label: String, tag: String, onClick: () -> Unit) =
    Box(Modifier.size(RiffSpace.touch).clip(CircleShape).background(RiffLibrary.ground).clickable(role = Role.Button, onClick = onClick).testTag(tag), contentAlignment = Alignment.Center) {
        Icon(icon, label, tint = White)
    }

@Composable private fun ArtistVideosTools(title: String, query: String, onQuery: (String) -> Unit, byName: Boolean, onOrder: () -> Unit) {
    val hint = string(R.string.find_in_x, title)
    Row(Modifier.fillMaxWidth().padding(horizontal = RiffArtist.edge, vertical = RiffSpace.item), horizontalArrangement = Arrangement.spacedBy(RiffSpace.item), verticalAlignment = Alignment.CenterVertically) {
        Row(Modifier.weight(1f).heightIn(min = RiffSpace.touch).clip(CircleShape).background(RiffLibrary.ground).padding(start = RiffSpace.block), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f)) {
                if (query.isEmpty()) Text(hint, color = PageColour.dim, style = RiffArtist.body, maxLines = 1, overflow = TextOverflow.Ellipsis)
                BasicTextField(query, onQuery, singleLine = true, textStyle = RiffArtist.body.copy(color = White), cursorBrush = SolidColor(White),
                    modifier = Modifier.fillMaxWidth().testTag("artist_videos_find").semantics { contentDescription = hint })
            }
            if (query.isNotEmpty()) {
                Box(Modifier.size(RiffSpace.touch).clip(CircleShape).clickable(role = Role.Button) { onQuery("") }.testTag("artist_videos_find_clear"), contentAlignment = Alignment.Center) {
                    Icon(Icons.Rounded.Close, string(R.string.clear_search), tint = White)
                }
            }
        }
        val order = string(if (byName) R.string.order_title else R.string.lyrics_script_original)
        Box(Modifier.heightIn(min = RiffSpace.touch).clip(CircleShape).background(RiffLibrary.ground).clickable(role = Role.Button, onClick = onOrder).padding(horizontal = RiffSpace.block).testTag("artist_videos_order"), contentAlignment = Alignment.Center) {
            Text(order, color = White, style = RiffArtist.title, maxLines = 1, modifier = Modifier.semantics { contentDescription = string(R.string.sort_x, order) })
        }
    }
}

@Composable private fun ArtistVideoRow(
    card: ProviderHomeCard,
    index: Int,
    line: String,
    isPlaying: Boolean,
    onWatch: () -> Unit,
    onPlayAsSong: () -> Unit,
    onEnqueue: () -> Unit,
    onAddToPlaylist: (ProviderTrack) -> Unit,
    onNotice: (String) -> Unit,
    scope: kotlinx.coroutines.CoroutineScope,
) {
    var menu by remember { mutableStateOf(false) }
    val track = remember(card) { card.track() }
    val playSongOption = track?.takeIf { !it.isLive }?.let { onPlayAsSong }
    Row(
        Modifier.fillMaxWidth().padding(start = RiffArtist.edge, end = RiffSpace.item, top = RiffSpace.tight, bottom = RiffSpace.tight),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            Modifier.weight(1f).cardPeek(card, RiffLibrary.coverCorner, playAsSong = playSongOption, onOpen = onWatch)
                .heightIn(min = RiffLibrary.row).testTag("artist_video_row_$index"),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(RiffLibrary.coverGap),
        ) {
            CatalogArtwork(
                card.artworkUrl,
                card.key(),
                Modifier.width(RiffLibrary.videoThumb).aspectRatio(VIDEO_ASPECT).clip(RoundedCornerShape(RiffLibrary.coverCorner)),
            )
            Column(Modifier.weight(1f)) {
                Text(card.title, color = if (isPlaying) Pink else White, style = RiffLibrary.name, maxLines = 2, overflow = TextOverflow.Ellipsis)
                if (line.isNotBlank()) Text(line, color = PageColour.dim, style = RiffArtist.small, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        Box {
            IconButton({ uiHaptic(); menu = true }, modifier = Modifier.testTag("artist_video_menu_$index")) {
                Icon(Icons.Rounded.MoreVert, string(R.string.song_options), tint = White.copy(alpha = .7f))
            }
            SongActionMenu(menu, { menu = false }) {
                if (playSongOption != null) SongActionItem(string(R.string.play_as_a_song)) { menu = false; playSongOption() }
                SongActionItem("Add to queue") { menu = false; onEnqueue() }
                track?.let {
                    DownloadSongAction(it, onNotice, onDismiss = { menu = false }, scope = scope)
                    AddToPlaylistAction(it, { menu = false }) { onAddToPlaylist(it) }
                    SendToLaptopActions(it) { menu = false }
                    EncoreHistoryAction(EncoreKind.SONG, encoreSongKey(it.videoId), card.title) { menu = false }
                }
            }
        }
    }
}

private const val VIDEO_ASPECT = 16f / 9f
