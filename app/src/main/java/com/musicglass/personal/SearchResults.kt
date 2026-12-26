package com.musicglass.personal

import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import java.text.Collator
import java.text.Normalizer
import java.util.Locale

private val ACCENTS = Regex("[\u0300-\u036f]+")
private val NO_LETTER = Regex("""[^\p{L}\p{N}]+""")
/** What follows a song's own name: "(Live)", "[Remastered]", "（…）", " - 2011 Remaster". */
private val ADDITION = Regex("""\s*[(\[（【].*$|\s+[-–—]\s.*$""")
private val IN_BRACKETS = Regex("""[(\[（【](.+?)[)\]）】]|\s[-–—]\s+(.+)$""")

/** A song's name without what is in brackets or after a dash. A name that starts with a bracket keeps all of it. */
internal fun bareName(title: String): String = title.replace(ADDITION, "").trim().ifEmpty { title.trim() }
/** The version a title names: "Live" of "Hello (Live)". */
internal fun versionOf(title: String): String? = if (bareName(title) == title.trim()) null else IN_BRACKETS.find(title)?.let { m -> m.groupValues.drop(1).firstOrNull(String::isNotBlank)?.trim() }
/** Two songs have the same name when this is the same: case, accents and punctuation don't count, the letters of any script do. */
internal fun nameKey(title: String): String {
    val plain = Normalizer.normalize(Normalizer.normalize(bareName(title), Normalizer.Form.NFD).replace(ACCENTS, ""), Normalizer.Form.NFC).lowercase(Locale.ROOT)
    return plain.replace(NO_LETTER, " ").trim().ifEmpty { title.trim() }
}

/** The shelves of a search for everything, in their order. [filter] is the chip, and what YouTube is asked for. */
internal enum class SearchShelf(val filter: String, val label: Int) { Songs("Songs", R.string.songs), Albums("Albums", R.string.albums), Artists("Artists", R.string.artists),
    Playlists("Playlists", R.string.playlists), Podcasts("Podcasts", R.string.podcasts), Videos("Videos", R.string.videos) }
internal fun shelfOf(card: ProviderHomeCard): SearchShelf = when (card.kind) {
    CatalogKind.Song -> if (card.musicVideo) SearchShelf.Videos else SearchShelf.Songs
    CatalogKind.Album -> SearchShelf.Albums
    CatalogKind.Artist -> SearchShelf.Artists
    CatalogKind.Playlist -> SearchShelf.Playlists
    CatalogKind.Podcast, CatalogKind.Episode -> SearchShelf.Podcasts
    CatalogKind.Live -> SearchShelf.Videos
}

/** An answer to a search for everything: the best match, the songs that share its name, then the rest by kind. */
internal data class SearchView(val best: ProviderHomeCard?, val sameName: List<ProviderHomeCard>, val shelves: List<Pair<SearchShelf, List<ProviderHomeCard>>>)

/** [asSongs] are the videos shown among the songs, see [songsOnlyAsVideos]. */
internal fun searchView(cards: List<ProviderHomeCard>, asSongs: Set<String> = emptySet()): SearchView {
    val best = cards.firstOrNull() ?: return SearchView(null, emptyList(), emptyList())
    var rest = cards.drop(1)
    val same = if (best.kind != CatalogKind.Song) emptyList() else nameKey(best.title).let { name -> rest.filter { shelfOf(it) == SearchShelf.Songs && nameKey(it.title) == name } }
    // Other versions by the same artist alone are no confusion: they stay among the songs.
    val shared = same.takeIf { s -> (s + best).map { nameKey(playerArtistLabel(it.subtitle)) }.distinct().size > 1 }.orEmpty()
    rest = rest - shared.toSet()
    return SearchView(best, shared, SearchShelf.entries.mapNotNull { s -> rest.filter { (if (it.key() in asSongs) SearchShelf.Songs else shelfOf(it)) == s }.takeIf { it.isNotEmpty() }?.let { s to it } })
}
/** A to Z, as the device's language orders names. */
internal fun searchByName(cards: List<ProviderHomeCard>): List<ProviderHomeCard> {
    val collator = Collator.getInstance().apply { strength = Collator.PRIMARY }
    return cards.sortedWith { a, b -> collator.compare(withoutArticle(a.title), withoutArticle(b.title)) }
}

/** "Adele · 1.7B plays" (or album when plays are unavailable); the album is left out where it only repeats the song. */
internal fun songLine(card: ProviderHomeCard, resolvedCount: String? = null): String =
    listOfNotNull(playerArtistLabel(card.subtitle).takeIf(String::isNotBlank), fromOf(card, resolvedCount)).joinToString(" · ")
/** [songLine] of a row among songs, which says so when it is a video. */
internal fun songRowLine(card: ProviderHomeCard): String = if (card.musicVideo) kindLine(card) else songLine(card)
/** Prefer play count whenever available (inline or enriched), falling back to album name. */
private fun fromOf(card: ProviderHomeCard, resolvedCount: String? = null): String? =
    card.facts?.count?.trim()?.takeIf(String::isNotEmpty)
        ?: resolvedCount?.trim()?.takeIf(String::isNotEmpty)
        ?: albumOf(card)
private fun albumOf(card: ProviderHomeCard) = card.album.takeIf { it.isNotBlank() && nameKey(it) != nameKey(card.title) }
/** Under a song that shares its name, whose artist stands above: "Live · 25". */
internal fun sameNameLine(card: ProviderHomeCard): String = listOfNotNull(versionOf(card.title), fromOf(card)).joinToString(" · ")
/** "Song · Adele · 25", "Artist · 12M monthly audience". */
internal fun kindLine(card: ProviderHomeCard): String = when {
    card.kind != CatalogKind.Song -> catalogRowLabel(card.kind, card.subtitle).replace(" • ", " · ")
    else -> listOf(if (card.musicVideo) string(R.string.video) else card.kind.label, songLine(card)).filter(String::isNotBlank).joinToString(" · ")
}
internal fun searchSpoken(card: ProviderHomeCard): String = card.title + ", " + kindLine(card)

/** Opens [artistName]'s artist page using [artistId], or searches for the artist when no id was sent. */
internal fun openSearchArtist(model: ShellModel, artistName: String, artistId: String?) {
    val clean = artistName.trim()
    if (clean.isEmpty()) return
    val opened = artistId?.takeIf(String::isNotBlank)?.let { model.openCollection(it, clean) } == true
    if (!opened) {
        model.searchQuery = clean
        model.searchFilter = "Artists"
    }
}

/** Finds [artistName] inside [text] as its own segment, returning (before, artist, after) or null. */
internal fun splitArtistSegment(text: String, artistName: String): Triple<String, String, String>? {
    if (artistName.isBlank() || text.isBlank()) return null
    val idx = text.indexOf(artistName)
    if (idx < 0) return null
    return Triple(text.substring(0, idx), artistName, text.substring(idx + artistName.length))
}

/** A single-line subtitle whose artist name opens the artist page on tap. */
@Composable internal fun ArtistSubtitleLine(text: String, suffix: String, artistName: String, artistId: String?, color: Color, style: androidx.compose.ui.text.TextStyle, tag: String, onArtist: ((String, String?) -> Unit)?, modifier: Modifier = Modifier) {
    val split = remember(text, artistName, onArtist) { if (onArtist != null) splitArtistSegment(text, artistName) else null }
    if (split == null) {
        Row(modifier, verticalAlignment = Alignment.CenterVertically) {
            if (text.isNotBlank()) Text(text, color = color, style = style, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
            if (suffix.isNotBlank()) Text(suffix, color = color, style = style, maxLines = 1)
        }
        return
    }
    val (before, artist, after) = split
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        if (before.isNotBlank()) Text(before, color = color, style = style, maxLines = 1)
        Text(artist, color = color, style = style, maxLines = 1, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f, fill = false).clickable(role = Role.Button) { uiHaptic(); onArtist?.invoke(artist, artistId) }.testTag(tag))
        val tail = after + suffix
        if (tail.isNotBlank()) Text(tail, color = color, style = style, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** A song as a row: its cover, its name in up to two lines, and a length that is never cut. */
@Composable internal fun SearchSongRow(card: ProviderHomeCard, name: String, line: String, now: Boolean, playing: Boolean, dim: Boolean, modifier: Modifier = Modifier, subtitleColor: Color = PageColour.dim, onArtist: ((String, String?) -> Unit)? = null, onOpen: () -> Unit) {
    val peek = LocalCardPeek.current; val reduced = LocalMotionPolicy.current.reduced
    val cornerPx = with(LocalDensity.current) { RiffSearch.coverCorner.toPx() }
    val place = remember { arrayOfNulls<LayoutCoordinates>(1) }
    val artistName = remember(card.subtitle) { playerArtistLabel(card.subtitle) }
    val nameIsArtist = onArtist != null && artistName.isNotBlank() && name == artistName
    Row(modifier.fillMaxWidth().then(if (dim) Modifier.alpha(STALE) else Modifier).padding(end = RiffSpace.item), verticalAlignment = Alignment.CenterVertically) {
        val bottomPad = if (onArtist != null) RiffSpace.rowGap else RiffSpace.tight
        val topPad = if (onArtist != null) RiffSpace.progressLine else RiffSpace.tight
        Row(Modifier.weight(1f).cardPeek(card, RiffArtist.songCorner, onOpen).heightIn(min = RiffSearch.row).padding(start = RiffArtist.edge, top = topPad, bottom = bottomPad).testTag("catalog_${card.kind.name.lowercase()}_${card.key()}"),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(RiffLibrary.coverGap)) {
            Box(Modifier.size(RiffSearch.cover).onGloballyPositioned { place[0] = it }.clip(RoundedCornerShape(RiffSearch.coverCorner)).background(PageColour.slot), contentAlignment = Alignment.Center) {
                FieldCover(card.artworkUrl, card.key())
                if (now) Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = .55f)), contentAlignment = Alignment.Center) { EqualizerMark(playing) }
            }
            Column(Modifier.weight(1f)) {
                Text(name, color = White, style = RiffSearch.name, maxLines = 2, overflow = TextOverflow.Ellipsis,
                    modifier = if (nameIsArtist) Modifier.clickable(role = Role.Button) { uiHaptic(); onArtist.invoke(artistName, card.artistId) }.testTag("search_artist_${card.key()}") else Modifier)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (card.facts?.explicit == true) { ExplicitMark(); Spacer(Modifier.width(RiffSpace.chipGap)) }
                    val duration = card.durationMs?.let { (if (line.isBlank()) "" else " · ") + trackLength(it) }.orEmpty()
                    ArtistSubtitleLine(line, duration, artistName, card.artistId, subtitleColor, RiffSearch.line, "search_artist_${card.key()}", if (nameIsArtist) null else onArtist)
                }
            }
        }
        if (peek != null) Box(Modifier.size(RiffSpace.touch).clip(CircleShape).clickable(role = Role.Button) { peek.open(card, place[0]?.takeIf { it.isAttached }?.boundsInWindow() ?: Rect.Zero, cornerPx, reduced, null, onOpen) }.testTag("catalog_menu_${card.key()}"), contentAlignment = Alignment.Center) {
            Icon(Icons.Rounded.MoreVert, string(R.string.options_for_x, card.title), tint = White) }
    }
}
internal const val STALE = .6f

/** Anything that is no song, as a picture with its name under it: round for an artist, wide for a video. */
@Composable internal fun SearchTile(card: ProviderHomeCard, dim: Boolean, modifier: Modifier, subtitleColor: Color = PageColour.dim, onArtist: ((String, String?) -> Unit)? = null, onOpen: () -> Unit) {
    val round = card.kind == CatalogKind.Artist; val wide = shelfOf(card) == SearchShelf.Videos
    val words = if (round) TextAlign.Center else TextAlign.Start
    val line = when { round -> ""; wide -> listOfNotNull(playerArtistLabel(card.subtitle).takeIf(String::isNotBlank), card.durationMs?.let(::trackLength)).joinToString(" · "); else -> ownLine(card).replace(" • ", " · ") }
    val artistName = remember(card.subtitle) { playerArtistLabel(card.subtitle) }
    Column(modifier.then(if (dim) Modifier.alpha(STALE) else Modifier).cardPeek(card, RiffSearch.tileCorner, onOpen).padding(bottom = RiffSpace.rowGap).testTag("catalog_${card.kind.name.lowercase()}_${card.key()}")) {
        LargeCover(card, Modifier.fillMaxWidth().aspectRatio(if (wide) 16f / 9 else 1f).clip(if (round) CircleShape else RoundedCornerShape(RiffSearch.tileCorner)), null, TILE_PX)
        Text(card.title, color = White, style = RiffSearch.name, maxLines = 2, overflow = TextOverflow.Ellipsis, textAlign = words, modifier = Modifier.fillMaxWidth().padding(top = RiffSpace.item))
        if (line.isNotBlank()) ArtistSubtitleLine(line, "", artistName, card.artistId, subtitleColor, RiffSearch.line, "search_artist_${card.key()}", if (round) null else onArtist, Modifier.fillMaxWidth())
    }
}
private const val TILE_PX = 544

@Composable internal fun SearchTiles(cards: List<ProviderHomeCard>, stale: (ProviderHomeCard) -> Boolean, onArtist: ((String, String?) -> Unit)? = null, onOpen: (ProviderHomeCard) -> Unit) {
    LazyRow(contentPadding = PaddingValues(horizontal = RiffArtist.edge), horizontalArrangement = Arrangement.spacedBy(RiffLibrary.coverGap)) {
        items(cards, key = { it.key() }) { card -> SearchTile(card, stale(card), Modifier.width(when { card.kind == CatalogKind.Artist -> RiffSearch.tileRound; shelfOf(card) == SearchShelf.Videos -> RiffSearch.tileWide; else -> RiffSearch.tile }), onArtist = onArtist) { onOpen(card) } }
    }
}

/** The words typed, in the line of lyrics they come from, with the song under them. */
@Composable internal fun LyricsHitRow(hit: LyricsSearchHit, query: String, onArtist: ((String, String?) -> Unit)? = null, onOpen: () -> Unit) {
    val card = remember(hit.track) { hit.track.homeCard() }
    val artist = remember(hit.track.artist) { playerArtistLabel(hit.track.artist) }
    Column(Modifier.fillMaxWidth().clickable(role = Role.Button) { uiHaptic(); onOpen() }.padding(horizontal = RiffArtist.edge, vertical = RiffSpace.rowGap).testTag("lyrics_hit")) {
        Text(remember(hit, query) { markedWords(hit.excerpt, query) }, style = RiffSearch.words, maxLines = 4, overflow = TextOverflow.Ellipsis)
        Row(Modifier.padding(top = RiffSpace.rowGap), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(RiffSpace.rowGap)) {
            FieldCover(card.artworkUrl, card.key(), Modifier.size(RiffSpace.listArtwork).clip(RoundedCornerShape(RiffSearch.coverCorner)))
            Column(Modifier.weight(1f)) {
                Text(hit.track.title, color = White, style = RiffArtist.title, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(artist, color = PageColour.dim, style = RiffArtist.small, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    modifier = if (onArtist != null && artist.isNotBlank()) Modifier.clickable(role = Role.Button) { uiHaptic(); onArtist(artist, hit.track.artistId) }.testTag("search_artist_${card.key()}") else Modifier)
            }
        }
    }
}
/** [excerpt] with the part [query] matched at full strength and the rest fainter. Matches as the search does, letter by letter. */
internal fun markedWords(excerpt: String, query: String): androidx.compose.ui.text.AnnotatedString {
    val key = lyricsSearchKey(query)
    val letters = StringBuilder(); val from = ArrayList<Int>()
    excerpt.forEachIndexed { i, c -> lyricsSearchKey(c.toString()).forEach { letters.append(it); from += i } }
    val at = if (key.isEmpty()) -1 else letters.indexOf(key)
    return androidx.compose.ui.text.buildAnnotatedString {
        append(excerpt); addStyle(androidx.compose.ui.text.SpanStyle(color = White.copy(alpha = if (at < 0) 1f else .6f)), 0, excerpt.length)
        if (at >= 0) addStyle(androidx.compose.ui.text.SpanStyle(color = White), from[at], from[at + key.length - 1] + 1)
    }
}
