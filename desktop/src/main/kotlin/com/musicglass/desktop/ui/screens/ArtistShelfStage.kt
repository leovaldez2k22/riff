package com.musicglass.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

/** The orders an artist's "See all" wall offers. A to Z is a list order, so it is only shown with posters. */
internal enum class RecordOrder(val label: String) {
    Popular("Popular"),
    Newest("Newest"),
    Title("A to Z"),
    Colour("Colour"),
}

/** T6.3: the orders available in the current view: A to Z is restricted to Posters. */
internal fun recordOrderOptions(posters: Boolean): List<RecordOrder> =
    RecordOrder.entries.filter { it != RecordOrder.Title || posters }

/** T6.3: a keyboard-only or screen-reader user opens on the plain Posters list, never on the drifting field. */
internal fun artistShelfPostersDefault(keyboardOnly: Boolean, screenReader: Boolean = false): Boolean =
    keyboardOnly || screenReader

/** T6.3: "120+", "100+" or "42"; empty for a wall with nothing on it. */
internal fun artistShelfCountLabel(loaded: Int, hasMore: Boolean): String = when {
    loaded <= 0 -> ""
    hasMore && loaded >= 100 -> "100+"
    hasMore -> "$loaded+"
    else -> "$loaded"
}

/** T6.3: the order the wall shows. Popular keeps YouTube's order; Newest and A to Z sort what is loaded. */
internal fun artistShelfSort(cards: List<ProviderHomeCard>, order: RecordOrder): List<ProviderHomeCard> = when (order) {
    RecordOrder.Popular -> cards
    RecordOrder.Newest -> cards.sortedWith(compareByDescending<ProviderHomeCard> { it.facts?.year ?: 0 }.thenBy { it.title.lowercase() })
    RecordOrder.Title -> cards.sortedBy { it.title.lowercase() }
    // The desktop has no artwork palette probe here yet; a stable colour key keeps the order honest without a fetch.
    RecordOrder.Colour -> cards.sortedBy { (it.artworkUrl ?: it.title).hashCode() }
}

/**
 * 0.50.0 Phase 5.2 (T6.3), ported from the phone's `ArtistShelfScreen.kt`: every album, single and EP as a field of
 * covers to drag (Drift, for pointer users) or as a wall of posters (the keyboard and screen-reader default). A click or
 * Enter lifts a record, shows its disc and its first songs, and plays it; Posters adds the A to Z order and the "100+"
 * count while more pages follow.
 */
@Composable
internal fun ArtistShelfStage(state: CatalogScreenState, dispatch: HostCommandSink, modifier: Modifier = Modifier,
    /** T6.3: tests and a keyboard-only route open on Posters; a pointer opens on Drift. */
    keyboardOnly: Boolean = false, screenReader: Boolean = false,
    details: RecordDetails? = null) {
    val ready = state.page as? com.musicglass.data.PageState.Ready<ProviderHomeCard>
    val loaded = ready?.items.orEmpty().ifEmpty { state.sections.flatMap { it.cards } }
    val sections = remember(state.sections) { artistSections(state.sections) }
    val singlesCards = sections.singles?.cards ?: loaded.filter { it.subtitle.contains("single", true) || it.subtitle.contains("ep", true) }
    val albumCards = sections.albums?.cards ?: loaded.filterNot { it in singlesCards }
    val both = albumCards.isNotEmpty() && singlesCards.isNotEmpty()
    val owner = state.request.accountScope ?: com.musicglass.data.Scopes.GUEST
    // The route decides with the input mode it opened under; the state is fixed at entry, so a later key press never
    // swaps the view from under the reader.
    var posters by remember(state.request.id) {
        mutableStateOf(artistShelfPostersDefault(keyboardOnly, screenReader))
    }
    var singles by remember(state.request.id) { mutableStateOf(false) }
    var order by remember(state.request.id) { mutableStateOf(RecordOrder.Popular) }
    val cards = (if (singles) singlesCards else albumCards).ifEmpty { loaded }
    val shown = remember(cards, order, posters) {
        if (!posters && order == RecordOrder.Title) artistShelfSort(cards, RecordOrder.Popular)
        else artistShelfSort(cards, order)
    }
    val hasMore = ready?.cursor != null
    val countLabel = artistShelfCountLabel(cards.size, hasMore)
    val tone by rememberArtworkTone(shown.firstOrNull()?.song(owner) ?: EmptyDesktopTrack)
    ShareToneWithShell(tone)
    ShareToneWithTopBar(tone)
    val drift = rememberDriftState(listOf(state.request.id, order, singles, posters))
    val listState = rememberRiffLazyListState()
    var lifted by remember { mutableStateOf<ProviderHomeCard?>(null) }

    Column(modifier.fillMaxSize().background(tone).testTag("artist_shelf")) {
        ArtistShelfHead(state.title, countLabel, posters, order, both, singles, owner,
            onView = {
                posters = !posters
                if (!posters && order == RecordOrder.Title) order = RecordOrder.Popular
            },
            onKind = { singles = it },
            onOrder = { order = it })
        if (shown.isEmpty()) {
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                RiffEmptyState(RiffIcons.Library, "Nothing here yet", "The provider returned no records.", "Explore public music",
                    { dispatch(DesktopCommand.BrowseProvider(query = "music")) }, alignStart = true)
            }
        } else if (posters) {
            Box(Modifier.weight(1f).fillMaxWidth().testTag("artist_shelf_grid")) {
                ArtistPosterWall(shown, listState, owner, Modifier.fillMaxSize(),
                    onOpen = { card -> openRecord(card, owner, dispatch) },
                    onPlay = { card -> playRecord(card, details, emptyList(), owner, dispatch) })
            }
        } else {
            Box(Modifier.weight(1f)) {
                DriftField(drift, shown, Modifier.fillMaxSize(), owner = owner,
                    top = RiffDrift.sinkTop, bottom = RiffDrift.sinkBottom,
                    describe = { index -> shown.getOrNull(index)?.let { card -> card.title + ", " + recordLine(card, null) }.orEmpty() },
                    onTap = { index ->
                        shown.getOrNull(index)?.let { card ->
                            lifted = card
                            drift.go(index)
                        }
                    })
                if (shown.size == 1) RiffText("One record", style = RiffText.subtitle, color = RiffColors.muted,
                    modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = RiffSpace.block))
            }
            lifted?.let { card ->
                ArtistShelfLift(card, details, owner,
                    onPlay = { at -> playRecord(card, details, emptyList(), owner, dispatch, at ?: 0) },
                    onOpen = { openRecord(card, owner, dispatch) }, onDismiss = { lifted = null })
            }
        }
    }
}

private fun openRecord(card: ProviderHomeCard, owner: String, dispatch: HostCommandSink) {
    val id = card.browseId ?: return
    dispatch(DesktopCommand.BrowseProvider(id, accountScope = owner.takeIf { it.startsWith("account_") }))
}

/** Plays a record's songs when its page is at hand; otherwise opens the record, where Play lives. */
private fun playRecord(card: ProviderHomeCard, details: RecordDetails?, local: List<SongItem>,
    owner: String, dispatch: HostCommandSink, start: Int = 0) {
    val songs = recordShelfTracks(card, details?.page(card), local)
    if (songs.isNotEmpty()) dispatch(DesktopCommand.PlayCollection(songs.map { it.song(owner) }, start.coerceIn(0, songs.lastIndex)))
    else openRecord(card, owner, dispatch)
}

@Composable
private fun ArtistShelfHead(title: String, count: String, posters: Boolean, order: RecordOrder,
    bothKinds: Boolean, singles: Boolean, owner: String, onView: () -> Unit,
    onKind: (Boolean) -> Unit, onOrder: (RecordOrder) -> Unit) {
    Column(Modifier.fillMaxWidth().background(Brush.verticalGradient(0f to Color.Black.copy(alpha = RiffOpacity.half),
        1f to Color.Transparent)).padding(horizontal = RiffSpace.screenEdge, vertical = RiffSpace.item)) {
        Row(Modifier.fillMaxWidth().heightIn(min = RiffSpace.compactRow), verticalAlignment = Alignment.CenterVertically) {
            // Discover pages get the shell's Back (BACK_BUTTON_ROUTES); the wall draws none of its own.
            Column(Modifier.weight(1f).padding(end = RiffSpace.rowGap)) {
                RiffText(title, style = RiffText.headline, color = RiffColors.white, maxLines = 1,
                    overflow = TextOverflow.Ellipsis)
                if (count.isNotBlank()) RiffText(count, style = RiffText.subtitle, color = RiffColors.muted,
                    maxLines = 1, modifier = Modifier.testTag("artist_shelf_count"))
            }
            RiffButton(if (posters) "Drift" else "Posters", onView, emphasis = ButtonEmphasis.Quiet)
        }
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(top = RiffSpace.tight),
            horizontalArrangement = Arrangement.spacedBy(RiffSpace.chipGap), verticalAlignment = Alignment.CenterVertically) {
            if (bothKinds) {
                RiffChip("Albums", !singles, onClick = { onKind(false) })
                RiffChip("Singles & EPs", singles, onClick = { onKind(true) })
            }
            recordOrderOptions(posters).forEach { option ->
                RiffChip(option.label, order == option, onClick = { onOrder(option) })
            }
        }
        if (!posters) RiffText("Drag the field, or click a record to lift it.", style = RiffText.subtitle,
            color = RiffColors.muted, modifier = Modifier.padding(top = RiffSpace.tight))
    }
}

/** T6.3: the Posters wall: each cover fades into a band of its own colour, where its name and line stand. */
@Composable
internal fun ArtistPosterWall(cards: List<ProviderHomeCard>, listState: androidx.compose.foundation.lazy.LazyListState,
    owner: String, modifier: Modifier = Modifier, onOpen: (ProviderHomeCard) -> Unit, onPlay: (ProviderHomeCard) -> Unit) {
    BoxWithConstraints(modifier.fillMaxWidth()) {
        val columns = (maxWidth / RiffHome.tile).toInt().coerceAtLeast(2)
        val rows = (cards.size + columns - 1) / columns
        RiffLazyColumn(Modifier.fillMaxSize().testTag("artist_shelf_posters"), state = listState,
            contentPadding = PaddingValues(bottom = RiffPlayerBar.clearance),
            verticalArrangement = Arrangement.spacedBy(RiffSpace.block)) {
            items(rows, key = { row -> cards.getOrNull(row * columns)?.key() ?: "poster-row:$row" }) { row ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(RiffSpace.block)) {
                    repeat(columns) { column ->
                        val card = cards.getOrNull(row * columns + column)
                        Box(Modifier.weight(1f)) {
                            if (card != null) ArtistPoster(card, owner, onOpen = { onOpen(card) }, onPlay = { onPlay(card) })
                            else Spacer(Modifier.fillMaxWidth())
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ArtistPoster(card: ProviderHomeCard, owner: String, onOpen: () -> Unit, onPlay: () -> Unit) {
    val tone by rememberArtworkTone(card.song(owner))
    Column(Modifier.fillMaxWidth().clipToBounds().testTag("artist_shelf_card")
        .riffClickable(label = card.title) { onOpen() }) {
        Box(Modifier.fillMaxWidth().aspectRatio(1f).clipToBounds()) {
            Box(Modifier.matchParentSize().trackArtwork(card.song(owner), requestPixels = 512, fallbackKey = card.collectionFallbackKey()))
            Box(Modifier.matchParentSize().background(Brush.verticalGradient(
                .68f to Color.Transparent, 1f to tone)))
            Box(Modifier.align(Alignment.BottomEnd).padding(RiffSpace.item).size(RiffDesktop.iconTarget)
                .clip(CircleShape).riffGlass(RiffGlassRole.Pill, CircleShape)
                .riffClickable(focusShape = CircleShape, role = Role.Button, label = "Play ${card.title}",
                    hover = HoverKind.None, onClick = onPlay)
                .semantics { contentDescription = "Play ${card.title}" }, contentAlignment = Alignment.Center) {
                RiffIcon(RiffIcons.Play, tint = RiffColors.white, modifier = Modifier.size(RiffSearch.playGlyph))
            }
        }
        Column(Modifier.fillMaxWidth().background(tone).padding(RiffSpace.item)) {
            RiffText(card.title, style = RiffText.rowTitle, color = RiffColors.white, maxLines = 2,
                overflow = TextOverflow.Ellipsis)
            RiffText(recordLine(card, null), style = RiffText.subtitle, color = RiffColors.muted, maxLines = 1)
        }
    }
}

/** T6.3: a lifted record: its disc turning, its first four songs, and Play. */
@Composable
internal fun ArtistShelfLift(card: ProviderHomeCard, details: RecordDetails?, owner: String,
    onPlay: (Int?) -> Unit, onOpen: () -> Unit, onDismiss: () -> Unit) {
    LaunchedEffect(card.key()) { if (details?.page(card) == null) details?.want(card) }
    val songs = recordShelfTracks(card, details?.page(card), emptyList())
    val tone by rememberArtworkTone(card.song(owner))
    Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = RiffOpacity.half)),
        contentAlignment = Alignment.Center) {
        Box(Modifier.matchParentSize().riffClickable(label = "Close record") { onDismiss() })
        Column(Modifier.width(RiffHome.tile * 2.4f).clip(RoundedCornerShape(RiffRadius.hero))
            .background(tone).testTag("artist_shelf_lift").padding(RiffSpace.block),
            verticalArrangement = Arrangement.spacedBy(RiffSpace.item)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(RiffSpace.block)) {
                Box(Modifier.size(RiffHome.tile).clip(RoundedCornerShape(RiffRadius.artwork))) {
                    Box(Modifier.matchParentSize().trackArtwork(card.song(owner), requestPixels = 512, fallbackKey = card.collectionFallbackKey()))
                    SpinningDisc(card.title, true, Modifier.align(Alignment.CenterEnd).offset(x = RiffHome.tileGap))
                }
                Column(Modifier.weight(1f)) {
                    RiffText(card.title, style = RiffText.headline, color = RiffColors.white, maxLines = 2)
                    RiffText(recordLine(card, details?.page(card)), style = RiffText.subtitle, color = RiffColors.muted, maxLines = 2)
                    Row(horizontalArrangement = Arrangement.spacedBy(RiffSpace.item)) {
                        RiffButton("Play", { onPlay(0) }, emphasis = ButtonEmphasis.Primary)
                        RiffButton("Open", onOpen, emphasis = ButtonEmphasis.Quiet)
                    }
                }
            }
            songs.take(4).forEachIndexed { index, song ->
                Row(Modifier.fillMaxWidth().heightIn(min = RiffSpace.compactRow)
                    .riffClickable(label = song.title) { onPlay(index) }
                    .padding(horizontal = RiffSpace.tight), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(RiffSpace.item)) {
                    RiffText("${index + 1}", style = RiffText.subtitle, color = RiffColors.muted)
                    RiffText(song.title, style = RiffText.body, color = RiffColors.white, maxLines = 1,
                        modifier = Modifier.weight(1f))
                    song.durationMs?.takeIf { it > 0 }?.let {
                        RiffText(formatDuration(it), style = RiffText.subtitle, color = RiffColors.muted)
                    }
                }
            }
            if (songs.isEmpty()) RiffText("Open the record to see its songs.", style = RiffText.subtitle,
                color = RiffColors.muted)
            RiffLink("Close", onDismiss, Modifier.align(Alignment.End))
        }
    }
}
