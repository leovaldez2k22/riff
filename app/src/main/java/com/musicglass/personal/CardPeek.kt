package com.musicglass.personal

import android.content.Intent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.*
import androidx.compose.foundation.background
import androidx.compose.ui.unit.*
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch

/** How much a held card shrinks before its options open, and where it settles while they are open. */
internal const val PEEK_SHRINK = .08f
internal const val PEEK_SETTLED = .4f
/** The dim stays clear for a quick tap and builds through the rest of the hold. */
internal fun peekDimAlpha(progress: Float) = .5f * ((progress - .3f) / .7f).coerceIn(0f, 1f)

/** Below the held card when it fits, otherwise above it, aligned with its leading edge. */
internal fun peekMenuPosition(anchor: IntRect, window: IntSize, panel: IntSize, margin: Int, topInset: Int, bottomInset: Int): IntOffset {
    val minY = topInset + margin
    val maxY = (window.height - bottomInset - margin - panel.height).coerceAtLeast(minY)
    val x = anchor.left.coerceIn(margin, (window.width - panel.width - margin).coerceAtLeast(margin))
    val below = anchor.bottom + margin
    val above = anchor.top - margin - panel.height
    val y = when {
        below <= maxY -> below
        above >= minY -> above
        window.height - anchor.bottom >= anchor.top -> maxY
        else -> minY
    }
    return IntOffset(x, y.coerceIn(minY, maxY))
}

/** One held card at a time: its shrink, the page dim around it and its options menu. */
internal class CardPeekController(private val scope: CoroutineScope) {
    var card by mutableStateOf<ProviderHomeCard?>(null); private set
    var bounds by mutableStateOf(Rect.Zero); private set
    var corner by mutableFloatStateOf(0f); private set
    var menuOpen by mutableStateOf(false); private set
    val shrink = Animatable(0f)
    val dim = Animatable(0f)
    private var opener: (() -> Unit)? = null
    /** Feature 22: picks the held song in the list's selection; null where the list has none. */
    var selecter: (() -> Unit)? by mutableStateOf(null); private set
    /** Review 6.2: "Play as a song" action for music video cards that open in Watch mode by default. */
    var songOpener: (() -> Unit)? by mutableStateOf(null); private set
    private var job: Job? = null

    fun scaleOf(key: String) = if (card?.key() == key) 1f - PEEK_SHRINK * shrink.value else 1f

    fun press(card: ProviderHomeCard, bounds: Rect, corner: Float, holdMs: Int, reduced: Boolean) {
        if (menuOpen) return
        this.card = card; this.bounds = bounds; this.corner = corner
        animate(reduced, 1f, 1f, holdMs)
    }

    fun release(card: ProviderHomeCard) {
        if (!menuOpen && this.card?.key() == card.key()) settle(false)
    }

    fun open(card: ProviderHomeCard, bounds: Rect, corner: Float, reduced: Boolean, select: (() -> Unit)? = null, open: () -> Unit) =
        open(card, bounds, corner, reduced, select, playAsSong = null, open = open)

    fun open(card: ProviderHomeCard, bounds: Rect, corner: Float, reduced: Boolean, select: (() -> Unit)?, playAsSong: (() -> Unit)?, open: () -> Unit) {
        this.card = card; this.bounds = bounds; this.corner = corner; opener = open; selecter = select; songOpener = playAsSong; menuOpen = true
        uiHaptic(HapticCue.Peek)
        job?.cancel()
        job = scope.launch {
            if (reduced) { shrink.snapTo(PEEK_SETTLED); dim.snapTo(1f); return@launch }
            launch { dim.animateTo(1f, tween(120)) }
            shrink.animateTo(PEEK_SETTLED, spring(dampingRatio = .55f, stiffness = 700f))
        }
    }

    fun openCard() { val open = opener; dismiss(); open?.invoke() }
    fun select() { val pick = selecter; dismiss(); pick?.invoke() }
    fun playAsSong() { val play = songOpener; dismiss(); play?.invoke() }

    fun dismiss(reduced: Boolean = false) { menuOpen = false; settle(reduced) }

    private fun settle(reduced: Boolean) { opener = null; selecter = null; songOpener = null; animate(reduced, 0f, 0f, 200) }

    private fun animate(reduced: Boolean, toShrink: Float, toDim: Float, ms: Int) {
        job?.cancel()
        job = scope.launch {
            if (reduced) { shrink.snapTo(toShrink); dim.snapTo(toDim) }
            else coroutineScope {
                launch { shrink.animateTo(toShrink, if (toShrink > 0f) tween(ms, easing = FastOutSlowInEasing) else spring(dampingRatio = .7f, stiffness = 500f)) }
                launch { dim.animateTo(toDim, tween(ms, easing = LinearEasing)) }
            }
            if (toShrink == 0f && !menuOpen) card = null
        }
    }
}

internal val LocalCardPeek = staticCompositionLocalOf<CardPeekController?> { null }

/**
 * Tap opens the card. Holding it shrinks the card and dims the page around it, then opens its options.
 * [corner] is the card's corner radius, so the undimmed cut-out matches its shape.
 */
@Composable internal fun Modifier.cardPeek(card: ProviderHomeCard, corner: Dp, onOpen: () -> Unit): Modifier =
    cardPeek(card, corner, playAsSong = null, onOpen = onOpen)

@Composable internal fun Modifier.cardPeek(card: ProviderHomeCard, corner: Dp, playAsSong: (() -> Unit)?, onOpen: () -> Unit): Modifier {
    // The Library's way to the playlists on this phone is no collection, so it has no options.
    val peek = LocalCardPeek.current.takeIf { card.browseId != PHONE_PLAYLISTS }
    val source = remember { MutableInteractionSource() }
    val coords = remember { object { var value: androidx.compose.ui.layout.LayoutCoordinates? = null } }
    fun currentBounds(): Rect = coords.value?.takeIf { it.isAttached }?.boundsInWindow() ?: Rect.Zero
    val holdMs = LocalViewConfiguration.current.longPressTimeoutMillis.toInt()
    val cornerPx = with(LocalDensity.current) { corner.toPx() }
    val reduced = LocalMotionPolicy.current.reduced
    val current by rememberUpdatedState(card)
    val selection = LocalSongSelection.current
    val track = remember(card) { card.track()?.takeIf { !it.isLive } }
    val pick: (() -> Unit)? = if (selection != null && track != null) ({ uiHaptic(if (selection.active) HapticCue.Check else HapticCue.SelectStart); selection.toggle(card.key(), track) }) else null
    val picking = pick != null && selection?.active == true
    val picked = pick != null && selection?.contains(card.key()) == true
    LaunchedEffect(source, peek, picking, cornerPx, holdMs, reduced) {
        if (peek == null || picking) return@LaunchedEffect
        source.interactions.collect { interaction ->
            when (interaction) {
                // Clickable reports a press only after the touch-slop delay, so a scroll never starts the dim.
                is PressInteraction.Press -> peek.press(current, currentBounds(), cornerPx, (holdMs - 60).coerceAtLeast(120), reduced)
                is PressInteraction.Release, is PressInteraction.Cancel -> peek.release(current)
            }
        }
    }
    return this.onGloballyPositioned { coords.value = it }
        .graphicsLayer { val scale = peek?.scaleOf(card.key()) ?: 1f; scaleX = scale; scaleY = scale }
        .clip(RoundedCornerShape(corner))
        .selectionCheck(picking, picked)
        .then(if (pick == null) Modifier else Modifier.semantics {
            selected = picked
            customActions = listOf(CustomAccessibilityAction(string(if (picked) R.string.selection_unselect else R.string.selection_select)) { pick(); true })
        })
        .combinedClickable(interactionSource = source, indication = androidx.compose.foundation.LocalIndication.current,
            onLongClickLabel = if (picking) null else if (card.track() != null) string(R.string.song_options) else string(R.string.options),
            onLongClick = if (picking) pick else if (peek == null) null else ({ peek.open(card, currentBounds(), cornerPx, reduced, pick, playAsSong, onOpen) }),
            onClick = if (picking) pick!! else ({ uiHaptic(); onOpen() }))
}

/** The page dim with the held card cut out, and the held card's options. Draws above the page, takes no touches. */
@Composable internal fun CardPeekLayer(peek: CardPeekController, model: ShellModel, provider: YouTubeMusicProvider,
    playback: PlaybackGateway, onNotice: (String) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var playlistTrack by remember { mutableStateOf<ProviderTrack?>(null) }
    playlistTrack?.let { PlaylistPicker(it, { playlistTrack = null }, onNotice) }
    var shareSong by remember { mutableStateOf<ProviderHomeCard?>(null) }
    var origin by remember { mutableStateOf(Offset.Zero) }
    val card = peek.card
    if (card != null) Canvas(Modifier.fillMaxSize().onGloballyPositioned { origin = it.positionInWindow() }.testTag("card_peek_dim")) {
        val alpha = peekDimAlpha(peek.dim.value)
        if (alpha <= 0f) return@Canvas
        val scale = peek.scaleOf(card.key())
        val b = peek.bounds.translate(-origin)
        val hole = Rect(b.center.x - b.width * scale / 2, b.center.y - b.height * scale / 2,
            b.center.x + b.width * scale / 2, b.center.y + b.height * scale / 2)
        val path = Path().apply { addRoundRect(RoundRect(hole, CornerRadius(peek.corner * scale))) }
        clipPath(path, ClipOp.Difference) { drawRect(Color.Black.copy(alpha = alpha)) }
    }
    fun act(block: suspend () -> Unit) { peek.dismiss(); scope.launch { block() } }
    fun share(text: String) = context.startActivity(Intent.createChooser(
        Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text), string(R.string.share)))
    shareSong?.let { held -> held.track()?.let { song -> ShareSongChoice(held.title, held.subtitle, song.videoId, ::share) { shareSong = null } } ?: run { shareSong = null } }
    PlayerActionMenu(peek.menuOpen, { peek.dismiss() }, peek.bounds.roundToIntRect(), place = ::peekMenuPosition,
        paneTitle = if (card?.track() != null) string(R.string.song_options) else string(R.string.options)) {
        val held = card ?: return@PlayerActionMenu
        val track = held.track()
        peek.selecter?.let { SongActionItem("Select") { peek.select() } }
        peek.songOpener?.let { SongActionItem(string(R.string.play_as_a_song)) { peek.playAsSong() } }
        if (track != null) {
            SongActionItem("Add to queue") { act { enqueueRealTrack(provider, playback, held, onNotice) } }
            SendToLaptopActions(track) { peek.dismiss() }
            if (track.isMusic && !track.isLive) {
                SongActionItem("Add to playlist") { peek.dismiss(); uiHaptic(); playlistTrack = track }
                DownloadSongAction(track, onNotice, onDismiss = { peek.dismiss() }, scope = scope)
            }
            held.artistId?.let { id -> SongActionItem("View artist") { peek.dismiss(); model.openCollection(id, playerArtistLabel(held.subtitle)) } }
            held.albumId?.let { id -> SongActionItem("View album") { peek.dismiss(); model.openCollection(id, held.album.ifBlank { string(R.string.album) }) } }
            // One Share that asks which link, as in the player (owner, 9 November 2026).
            if (songShareText(held.title, held.subtitle, track.videoId) != null) SongActionItem("Share song") { peek.dismiss(); shareSong = held }
            EncoreHistoryAction(EncoreKind.SONG, encoreSongKey(track.videoId), held.title) { peek.dismiss() }
            Edition.WatchActions(track, held.artistId, { 0L }) { peek.dismiss() }
        } else {
            SongActionItem("Open") { peek.openCard() }
            SendBrowseCollectionToLaptopActions(held.browseId, held.kind, provider, scope, onNotice) { peek.dismiss() }
            held.browseId?.takeIf { it != LIKED_MUSIC }?.let { id -> SongActionItem("Share") { peek.dismiss(); share("${held.title}\n${collectionLink(id)}") } }
            // Encore keys an album by its browse id and an artist by their channel; a playlist has no history of its own.
            held.browseId?.let { id ->
                if (id.startsWith("UC")) Edition.WatchActions(null, id, { 0L }) { peek.dismiss() }
                if (id.startsWith("UC")) EncoreHistoryAction(EncoreKind.ARTIST, encoreArtistKey(id), held.title) { peek.dismiss() }
                else if (id.startsWith("MPRE")) EncoreHistoryAction(EncoreKind.ALBUM, id, held.title) { peek.dismiss() }
            }
        }
        if (held.pinnable()) SongActionItem(if (held.key() in SpeedDialPins.get(context)) "Unpin from speed dial" else "Pin to speed dial") {
            peek.dismiss(); toggleSpeedDialPin(context, held, onNotice) }
        // A song's "Not interested" is now part of Never play (owner, 9 November 2026); an album or playlist keeps it.
        if (track == null && held.notInterestedToken != null)
            SongActionItem("Not interested") { act { markNotInterested(context, provider, playback,
                NotInterestedEntry(held.key(), held.title, held.subtitle, held.artworkUrl, track != null), held.notInterestedToken, onNotice) } }
        if (track != null && !track.isLive) {
            val song = NeverPlayEntry(track.videoId, false, track.title)
            SongActionItem(neverPlayLabel(context, song)) { act { neverPlayEverywhere(context, provider, playback, song,
                NotInterestedEntry(held.key(), held.title, held.subtitle, held.artworkUrl, true), held.notInterestedToken, onNotice) } }
        }
        (track?.artistId ?: held.artistId)?.takeIf { track != null || it.startsWith("UC") }?.let { id ->
            val artist = NeverPlayEntry(id, true, track?.artist?.takeIf { it.isNotBlank() } ?: playerArtistLabel(held.subtitle))
            if (neverPlayValid(artist)) SongActionItem(neverPlayLabel(context, artist)) { peek.dismiss(); toggleNeverPlay(context, playback, artist, onNotice) }
        }
    }
}

internal fun collectionLink(browseId: String) = when {
    browseId.startsWith("VL") -> "https://music.youtube.com/playlist?list=${browseId.removePrefix("VL")}"
    browseId.startsWith("UC") -> "https://music.youtube.com/channel/$browseId"
    else -> "https://music.youtube.com/browse/$browseId"
}
