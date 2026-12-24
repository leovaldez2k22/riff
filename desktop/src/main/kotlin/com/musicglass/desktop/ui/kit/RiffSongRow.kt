package com.musicglass.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp

/** Fills with [color] and eases to a new one. Read only where it is drawn, so a row is not rebuilt on every frame. */
@Composable
internal fun Modifier.easedFill(color: Color): Modifier {
    val shown = androidx.compose.animation.animateColorAsState(if (color.alpha == RiffOpacity.transparent) RiffColors.white.copy(alpha = RiffOpacity.transparent) else color,
        GlassMotion.timed(GlassMotion.selectionMs, LocalMotionPolicy.current), label = "row fill")
    return drawBehind { if (shown.value.alpha > RiffOpacity.transparent) drawRect(shown.value) }
}

/**
 * One song row for every page (owner, 24 December 2026: problems 15, 21, 24, 25 and 27, feature 34). Each page keeps its own
 * columns and measures; what a row does is the same everywhere: a click plays, holding or Ctrl and Shift clicks pick, dragging
 * takes it (or all that are picked) elsewhere, a right click and the \u22ee button open the one song menu, and every singer and
 * the album are links.
 */
@Stable
internal class SongRowState(val song: SongItem, val picked: Boolean, /** Put this on the row itself. */ val touch: Modifier, private val open: (Rect) -> Unit) {
    fun openMenu(at: Rect) = open(at)
    /** The colour behind a picked row, over whatever the page shows for the pointer or the song that plays. */
    @Composable fun background(otherwise: Color): Color = if (picked) LocalAccent.current.copy(alpha = RiffRedesignCollection.rowPickedAlpha) else otherwise
    /** [background], easing between its colours as the pointer comes and goes; only drawing follows the change (problem 13). */
    @Composable fun fading(otherwise: Color): Modifier = Modifier.easedFill(background(otherwise))
}

@Composable
internal fun SongRowFrame(
    song: SongItem,
    dispatch: HostCommandSink,
    onPlay: () -> Unit,
    modifier: Modifier = Modifier,
    key: String = songSelectionKey(song),
    label: String = song.title,
    shape: Shape = RoundedCornerShape(RiffRedesignShell.songRowCorner),
    menu: @Composable () -> List<MenuAction> = { emptyList() },
    /** For a page that keeps which row its menu is for ([RiffSongMenu]); without it the row opens the menu itself. */
    onMenu: ((Rect) -> Unit)? = null,
    content: @Composable (SongRowState) -> Unit,
) {
    val selection = LocalRowSelection.current
    SideEffect { selection?.rememberSongs(mapOf(key to song)); selection?.seen(key) }
    var requests by remember { mutableIntStateOf(0) }
    var anchor by remember { mutableStateOf<Rect?>(null) }
    val picked = selection != null && key in selection.selected
    val touch = Modifier
        .riffSelectableSong(key, label = label, focusShape = shape) { if (song.available) onPlay() }
        .riffSongDragSource(song) { if (selection != null && key in selection.selected) selection.resolve(selection.picks) else listOf(song) }
    if (onMenu != null) {
        Box(modifier.preparesSong(song)) { content(SongRowState(song, picked, touch.opensMenu(onMenu), onMenu)) }
        return
    }
    Box(modifier) {
        RiffSongContextMenu(song, selectionKey = key, openRequests = requests, requestAnchor = anchor, dispatch = dispatch, more = menu) {
            content(SongRowState(song, picked, touch) { at -> anchor = at; requests++ })
        }
    }
}

/** The song menu opened by a page that keeps which song it is for; null [song] folds it away. */
@Composable
internal fun RiffSongMenu(song: SongItem?, anchor: Rect?, dispatch: HostCommandSink, more: @Composable () -> List<MenuAction> = { emptyList() }, onDismiss: () -> Unit) {
    val held = remember { arrayOfNulls<Any>(2) }
    if (song != null) { held[0] = song; held[1] = anchor }
    val shown = held[0] as SongItem? ?: return
    SongMenuPopup(shown, held[1] as Rect?, song != null, songSelectionKey(shown), dispatch, more, onDismiss)
}

/** "E", as YouTube marks a song with strong words. */
@Composable
internal fun ExplicitMark(modifier: Modifier = Modifier) {
    Box(modifier.size(RiffRedesignArtist.explicitSize).clip(RoundedCornerShape(RiffRedesignArtist.explicitCorner))
        .background(RiffColors.white.copy(alpha = RiffRedesignArtist.explicitBgAlpha)).semantics { contentDescription = "Explicit" },
        contentAlignment = Alignment.Center) {
        RiffText("E", style = RiffRedesignArtist.explicitStyle, color = RiffColors.white, tracked = false)
    }
}

/** The song's second line: the "E" mark, every singer as a link, then whatever the page adds ("1.2M plays"). */
@Composable
internal fun SongLine(song: SongItem, dispatch: HostCommandSink, style: TextStyle, color: Color, modifier: Modifier = Modifier, extra: String? = null, links: Boolean = true) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        if (song.explicit) { ExplicitMark(); Spacer(Modifier.width(RiffRedesignArtist.songSubGap)) }
        val names = song.singerLinks
        names.forEachIndexed { index, singer ->
            if (links && singer.name.isNotBlank()) RowLink(singer.name, "Open ${singer.name}", style, color) { openSearchArtist(singer.name, singer.id, dispatch) }
            else RiffText(singer.name, style = style, color = color, tracked = false, maxLines = 1)
            if (index < names.lastIndex) RiffText(if (index == names.lastIndex - 1) " & " else ", ", style = style, color = color, tracked = false, maxLines = 1)
        }
        if (!extra.isNullOrBlank()) RiffText(if (names.any { it.name.isNotBlank() }) " \u00b7 $extra" else extra, style = style, color = color, tracked = false, maxLines = 1)
    }
}

/** The album's name as a link; plain when there is nothing to open. */
@Composable
internal fun SongAlbumLink(song: SongItem, dispatch: HostCommandSink, style: TextStyle, color: Color, modifier: Modifier = Modifier) {
    if (song.album.isBlank()) return
    RowLink(song.album, "Open the album ${song.album}", style, color, modifier) { dispatch(DesktopCommand.OpenSongAlbum(song)) }
}

/** A name inside a row that opens its own page. The keyboard reaches it through the menu, so a list keeps one stop per song. */
@Composable
internal fun RowLink(text: String, label: String, style: TextStyle, color: Color, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    RiffText(text, style = if (hovered) style.copy(textDecoration = TextDecoration.Underline) else style, color = if (hovered) RiffColors.white else color,
        tracked = false, maxLines = 1, overflow = TextOverflow.Ellipsis,
        modifier = modifier.focusProperties { canFocus = false }.hoverable(interaction).pointerHoverIcon(PointerIcon.Hand)
            .clickable(interactionSource = interaction, indication = null, role = Role.Button, onClickLabel = label, onClick = onClick)
            .semantics { contentDescription = label })
}

/** The \u22ee button at a row's end. */
@Composable
internal fun SongRowMore(row: SongRowState, size: Dp, icon: Dp, tint: Color, modifier: Modifier = Modifier) {
    val at = rememberPlacedBounds()
    Box(modifier.size(size).placedBounds(at).clip(CircleShape)
        .riffClickable(focusShape = CircleShape, role = Role.Button, label = "More for ${row.song.title}") { row.openMenu(at.inWindow()) },
        contentAlignment = Alignment.Center) {
        RiffIcon(RiffIcons.More, tint = tint, modifier = Modifier.size(icon))
    }
}

/** A column a list of songs can be sorted by from its title (problem 21). */
internal enum class SongColumn { Title, Album, Quality, Year, Plays, Size, Date, Time }
/** Which column title sorts the list, and whether backwards; null leaves the page's own order. */
@Stable internal class ColumnSort {
    var column by mutableStateOf<SongColumn?>(null); private set
    var back by mutableStateOf(false); private set
    /** The first click sorts, the second turns it round, the third gives the page's own order back. */
    fun click(on: SongColumn) { when { column != on -> { column = on; back = false }; !back -> back = true; else -> clear() } }
    fun clear() { column = null; back = false }
    fun <T> sorted(list: List<T>, by: (T, SongColumn) -> Comparable<*>?): List<T> {
        val on = column ?: return list
        @Suppress("UNCHECKED_CAST") val rising = compareBy(nullsLast<Comparable<Any>>()) { item: T -> by(item, on) as Comparable<Any>? }
        // What has no value (a song without a year) stays last either way.
        val (known, unknown) = list.partition { by(it, on) != null }
        return known.sortedWith(if (back) rising.reversed() else rising) + unknown
    }
}
internal val LocalColumnSort = staticCompositionLocalOf<ColumnSort?> { null }
/** The value of [song] in the columns every page has. */
internal fun songColumn(song: SongItem, on: SongColumn): Comparable<*>? = when (on) {
    SongColumn.Title -> com.musicglass.data.foldSearchText(song.title).lowercase()
    SongColumn.Album -> song.album.takeIf { it.isNotBlank() }?.let { com.musicglass.data.foldSearchText(it).lowercase() }
    SongColumn.Time -> song.durationMs.takeIf { it > 0 }
    else -> null
}
/** A column's title: a click sorts by it, and an arrow says which way. */
@Composable
internal fun ColumnTitle(text: String, on: SongColumn, style: TextStyle, color: Color) {
    val sort = LocalColumnSort.current
    if (sort == null) { RiffText(text, style = style, color = color, tracked = false); return }
    val active = sort.column == on
    val name = text.lowercase()
    Row(Modifier.clip(RoundedCornerShape(RiffRadius.artwork)).clickable(role = Role.Button, onClickLabel = "Sort by $name") { sort.click(on) }
        .semantics { contentDescription = if (active) "Sorted by $name" + if (sort.back) ", backwards" else "" else "Sort by $name" },
        verticalAlignment = Alignment.CenterVertically) {
        RiffText(text, style = style, color = if (active) RiffColors.white else color, tracked = false)
        if (active) RiffIcon(if (sort.back) RiffIcons.ArrowDown else RiffIcons.ArrowUp, tint = RiffColors.white, modifier = Modifier.size(RiffRedesignArtist.explicitSize))
    }
}

/** A page made of several shelves: rows join the picking order as they are first shown. */
@Composable
internal fun RiffShelfPicking(listKey: Any?, dispatch: HostCommandSink, modifier: Modifier = Modifier, content: @Composable () -> Unit) =
    RiffTrackSelectionScope(emptyList(), listKey = listKey, dispatch = dispatch, learns = true, modifier = modifier, content = content)

/** A singer YouTube names on a song; [id] is their page. */
@Immutable internal data class Singer(val name: String, val id: String?)
/** Every singer; a song stored before they were kept has the one name it was stored with. */
internal val SongItem.singerLinks: List<Singer> get() = singers.ifEmpty { listOf(Singer(artist, artistId)) }
/** "A, B & C" */
internal val SongItem.artistLine: String get() = if (singers.size < 2) artist else singers.dropLast(1).joinToString(", ") { it.name } + " & " + singers.last().name
