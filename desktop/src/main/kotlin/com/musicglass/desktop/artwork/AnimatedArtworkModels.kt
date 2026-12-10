package com.musicglass.desktop

import androidx.compose.ui.graphics.ImageBitmap
import java.text.Normalizer
import java.util.Locale

/**
 * T5.2: animated cover models and matching rules ported from the phone's `AnimatedArtworkModels.kt`. The desktop has no
 * ExoPlayer; [DesktopVideoFrameDecoder] is the seam Track 8 (`T8.5`, Windows Media Foundation `IMFSourceReader`) binds.
 * Until then [NoopDesktopVideoFrameDecoder] reports itself unavailable, so no provider is asked for a cover that could
 * not be shown.
 */
internal enum class AnimatedCoverSource(val key: String) {
    AppleMusic("apple"),
    Tidal("tidal");

    companion object {
        fun fromKey(key: String): AnimatedCoverSource? = entries.firstOrNull { it.key == key }
    }
}

internal data class AnimatedCover(
    val videoId: String,
    val source: AnimatedCoverSource,
    val primaryUrl: String,
    val fallbackUrl: String? = null,
    val tallUrl: String? = null,
    val mimeType: String,
)

internal const val ANIMATED_MIME_HLS = "application/vnd.apple.mpegurl"
internal const val ANIMATED_MIME_MP4 = "video/mp4"

/**
 * The pluggable video surface. A decoder opens a cover URL (or a cached local file path) and pushes decoded frames as
 * Compose [ImageBitmap]s. Implementations are responsible for their own threads; [close] must stop them.
 */
internal interface DesktopVideoFrameDecoder : AutoCloseable {
    /** True when a native decoder is bound; providers are not contacted while this is false. */
    val available: Boolean
    fun open(
        source: String,
        maxSize: Int = 1280,
        maxFps: Int = 30,
        onFrame: (ImageBitmap) -> Unit,
        onEnded: () -> Unit = {},
        onError: (Throwable) -> Unit = {},
    ): DesktopVideoFrameSession?

    /**
     * Owner, 9 December 2026: a watched picture follows the sound. Frames are shown when [clock] (the playing
     * position) reaches them, late ones are dropped, and a jump of the clock moves the decoder. Without a native
     * clock-aware decoder this is the free-running [open].
     */
    fun openSynced(
        source: String,
        maxSize: Int,
        clock: () -> Long,
        onFrame: (ImageBitmap) -> Unit,
        onEnded: () -> Unit = {},
        onError: (Throwable) -> Unit = {},
    ): DesktopVideoFrameSession? = open(source, maxSize, 30, onFrame, onEnded, onError)
    /**
     * Owner, 9 December 2026: a live station's picture, read from [picture]'s finished segments. Frames keep their own
     * pace; null where the decoder cannot read a live feed.
     */
    fun openLive(
        picture: LivePicture,
        maxSize: Int,
        onFrame: (ImageBitmap) -> Unit,
        onError: (Throwable) -> Unit = {},
    ): DesktopVideoFrameSession? = null
    /**
     * Owner's bug round, 10 December 2026 (FP3): a watched MP4 picture, read segment by segment from the feed [feed]
     * makes (each session owns and closes its feed), its frames shown as [clock] reaches them. Null where the decoder
     * cannot read segments from memory.
     */
    fun openSegmented(
        feed: () -> SegmentFeed,
        maxSize: Int,
        clock: () -> Long,
        onFrame: (ImageBitmap) -> Unit,
        onEnded: () -> Unit = {},
        onError: (Throwable) -> Unit = {},
    ): DesktopVideoFrameSession? = null
    override fun close() {}
}

/** One open cover stream. [pause] keeps the last frame; [close] releases the decoder's resources. */
internal interface DesktopVideoFrameSession : AutoCloseable {
    fun play()
    fun pause()
    /** Moves the picture; false when it cannot. */
    fun seek(positionMs: Long): Boolean = false
}

/** Default until Track 8 `T8.5` binds the Media Foundation decoder. */
internal object NoopDesktopVideoFrameDecoder : DesktopVideoFrameDecoder {
    override val available: Boolean get() = false
    override fun open(
        source: String,
        maxSize: Int,
        maxFps: Int,
        onFrame: (ImageBitmap) -> Unit,
        onEnded: () -> Unit,
        onError: (Throwable) -> Unit,
    ): DesktopVideoFrameSession? = null
}

/** Process-wide decoder binding. `T8.5` calls [bind] once with `WindowsVideoDecoder`. */
internal object DesktopVideoDecoders {
    @Volatile private var decoder: DesktopVideoFrameDecoder = NoopDesktopVideoFrameDecoder
    val current: DesktopVideoFrameDecoder get() = decoder
    fun bind(next: DesktopVideoFrameDecoder) {
        val previous = synchronized(this) { decoder.also { decoder = next } }
        if (previous !== next) runCatching { previous.close() }
    }
    internal fun resetForTests() {
        val previous = synchronized(this) { decoder.also { decoder = NoopDesktopVideoFrameDecoder } }
        if (previous !== NoopDesktopVideoFrameDecoder) runCatching { previous.close() }
    }
}

private val VIDEO_PAREN_NOISE = Regex(
    """\((?:from|official|lyrical|lyric|music video|video|audio|visualizer|hd|4k)[^)]*\)""",
    RegexOption.IGNORE_CASE,
)
private val BRACKET_NOISE = Regex("""\[[^\]]*]""")
private val PIPE_TRAILER = Regex("""\|.*$""")
private val PHRASE_NOISE = Regex(
    """\b(?:official music video|official video|official audio|lyric video|full video|4k remaster)\b""",
    RegexOption.IGNORE_CASE,
)
private val DIACRITICS = Regex("""\p{InCombiningDiacriticalMarks}+""")
private val NON_ALNUM_SPACE = Regex("""[^a-z0-9\s]""")
private val MULTI_SPACE = Regex("""\s+""")
private val ARTIST_SPLIT = Regex(
    """(?:\s*,\s*|\s*&\s*|\s+×\s+|\s+x\s+|\bfeat\.?\b|\bft\.?\b|\bfeaturing\b|\bwith\b)""",
    RegexOption.IGNORE_CASE,
)
private val COMPILATION_PATTERN = Regex(
    """\b(?:playlist|essentials|set list|dj mix|mixed|apple music|today s hits|greatest hits|now that s what i call|sessions?)\b""",
)
private val VARIANT_MARKERS = listOf("live", "acoustic", "instrumental", "karaoke", "sped up", "slowed", "remix")
private val EDITION_MARKERS = listOf("deluxe", "expanded", "remastered", "anniversary", "bonus")
private val VARIANT_REGEXES = VARIANT_MARKERS.associateWith { Regex("""\b${Regex.escape(it)}\b""") }
private val EDITION_REGEXES = EDITION_MARKERS.associateWith { Regex("""\b${Regex.escape(it)}\b""") }
private val TIDAL_UUID_PATTERN = Regex("""^[0-9a-fA-F]{8}(?:-[0-9a-fA-F]{4}){3}-[0-9a-fA-F]{12}$""")

internal const val APPLE_SCORE_FLOOR_WITH_ALBUM = 22
internal const val APPLE_SCORE_FLOOR_NO_ALBUM = 25
private const val MIN_CONTAINMENT_LENGTH = 4

/** Strips YouTube video packaging noise from [raw] while keeping musical qualifiers like `(Live)`. */
internal fun cleanCatalogTitle(raw: String): String {
    val trimmed = raw.trim()
    if (trimmed.isEmpty()) return ""
    var out = VIDEO_PAREN_NOISE.replace(trimmed, " ")
    out = BRACKET_NOISE.replace(out, " ")
    out = PIPE_TRAILER.replace(out, " ")
    out = PHRASE_NOISE.replace(out, " ")
    out = MULTI_SPACE.replace(out, " ").trim().trimEnd('-', '|', ':').trim()
    return out.ifEmpty { trimmed }
}

/** Normalizes [text] via NFD diacritic stripping, ASCII lowercase, and whitespace collapse. */
internal fun normalizeForArtworkMatch(text: String): String {
    if (text.isBlank()) return ""
    val nfd = Normalizer.normalize(text, Normalizer.Form.NFD)
    val stripped = DIACRITICS.replace(nfd, "")
    val lower = stripped.lowercase(Locale.ROOT)
    val alnum = NON_ALNUM_SPACE.replace(lower, " ")
    return MULTI_SPACE.replace(alnum, " ").trim()
}

/** Splits an artist credit string into distinct normalized artist names. */
internal fun splitArtworkArtists(raw: String): List<String> {
    if (raw.isBlank()) return emptyList()
    return ARTIST_SPLIT.split(raw)
        .map(::normalizeForArtworkMatch)
        .filter { it.isNotEmpty() }
        .distinct()
}

internal fun isCompilationOrPlaylistCandidate(title: String, album: String?): Boolean {
    val normTitle = normalizeForArtworkMatch(title)
    if (COMPILATION_PATTERN.containsMatchIn(normTitle)) return true
    val normAlbum = album?.let(::normalizeForArtworkMatch).orEmpty()
    return normAlbum.isNotEmpty() && COMPILATION_PATTERN.containsMatchIn(normAlbum)
}

internal fun hasVariantMismatch(wantTitle: String, hitTitle: String): Boolean {
    val normWant = normalizeForArtworkMatch(wantTitle)
    val normHit = normalizeForArtworkMatch(hitTitle)
    return VARIANT_REGEXES.values.any { pattern ->
        pattern.containsMatchIn(normWant) != pattern.containsMatchIn(normHit)
    }
}

internal fun artistsSatisfyGate(wantedArtists: List<String>, creditedArtists: List<String>): Boolean {
    if (wantedArtists.isEmpty() || creditedArtists.isEmpty()) return false
    val credited = creditedArtists.toSet()
    return wantedArtists.all { it in credited }
}

/**
 * Scores an Apple Music song candidate against the currently playing track.
 * Returns `null` if any hard gate fails or the score falls below the acceptance floor.
 */
internal fun scoreAppleCandidate(
    wantTitle: String,
    wantArtist: String,
    wantAlbum: String?,
    hitTitle: String,
    hitArtist: String,
    hitAlbum: String?,
): Int? {
    if (isCompilationOrPlaylistCandidate(hitTitle, hitAlbum)) return null
    val wantedArtists = splitArtworkArtists(wantArtist)
    val creditedArtists = splitArtworkArtists(hitArtist)
    if (!artistsSatisfyGate(wantedArtists, creditedArtists)) return null
    if (hasVariantMismatch(wantTitle, hitTitle)) return null

    val normWantTitle = normalizeForArtworkMatch(cleanCatalogTitle(wantTitle))
    val normHitTitle = normalizeForArtworkMatch(cleanCatalogTitle(hitTitle))
    if (normWantTitle.isEmpty() || normHitTitle.isEmpty()) return null

    var score = 10
    score += when {
        normWantTitle == normHitTitle -> 15
        minOf(normWantTitle.length, normHitTitle.length) >= MIN_CONTAINMENT_LENGTH &&
            (normHitTitle.contains(normWantTitle) || normWantTitle.contains(normHitTitle)) -> 7
        else -> return null
    }

    val normWantAlbum = wantAlbum?.let(::normalizeForArtworkMatch).orEmpty()
    val normHitAlbum = hitAlbum?.let(::normalizeForArtworkMatch).orEmpty()
    if (normWantAlbum.isNotEmpty() && normHitAlbum.isNotEmpty()) {
        score += when {
            normWantAlbum == normHitAlbum -> 20
            minOf(normWantAlbum.length, normHitAlbum.length) >= MIN_CONTAINMENT_LENGTH &&
                (normHitAlbum.contains(normWantAlbum) || normWantAlbum.contains(normHitAlbum)) -> 10
            else -> -5
        }
    }

    val wantCombined = normalizeForArtworkMatch("$wantTitle ${wantAlbum.orEmpty()}")
    val hitCombined = normalizeForArtworkMatch("$hitTitle ${hitAlbum.orEmpty()}")
    val hitEditions = EDITION_REGEXES.filterValues { it.containsMatchIn(hitCombined) }.keys
    if (hitEditions.isNotEmpty()) {
        val wantEditions = EDITION_REGEXES.filterValues { it.containsMatchIn(wantCombined) }.keys
        if (hitEditions.any { it in wantEditions }) {
            score += 4
        } else if (normWantAlbum.isNotEmpty()) {
            score -= 3
        }
    }

    val floor = if (normWantAlbum.isNotEmpty()) APPLE_SCORE_FLOOR_WITH_ALBUM else APPLE_SCORE_FLOOR_NO_ALBUM
    return score.takeIf { it >= floor }
}

/** Checks whether an Apple Music album result matches one of [wantAlbums] for [wantArtist]. */
internal fun matchesAppleAlbumCandidate(
    wantArtist: String,
    wantAlbums: List<String>,
    hitAlbum: String,
    hitArtist: String,
): Boolean {
    if (isCompilationOrPlaylistCandidate("", hitAlbum)) return false
    val wantedArtists = splitArtworkArtists(wantArtist)
    val creditedArtists = splitArtworkArtists(hitArtist)
    if (!artistsSatisfyGate(wantedArtists, creditedArtists)) return false
    val normHit = normalizeForArtworkMatch(cleanCatalogTitle(hitAlbum))
    if (normHit.isEmpty()) return false
    return wantAlbums.any { rawWant ->
        val normWant = normalizeForArtworkMatch(cleanCatalogTitle(rawWant))
        if (normWant.isEmpty()) return@any false
        normHit == normWant || (minOf(normHit.length, normWant.length) >= MIN_CONTAINMENT_LENGTH &&
            (normHit.contains(normWant) || normWant.contains(normHit)))
    }
}

/** Strict exact-match gate for TIDAL tracks before using an album's `videoCover`. */
internal fun matchesTidalCandidate(
    wantTitle: String,
    wantArtist: String,
    hitTitle: String,
    hitArtists: List<String>,
    hitAlbum: String?,
): Boolean {
    if (isCompilationOrPlaylistCandidate(hitTitle, hitAlbum)) return false
    val wantedArtists = splitArtworkArtists(wantArtist)
    val creditedArtists = hitArtists.flatMap(::splitArtworkArtists).distinct()
    if (!artistsSatisfyGate(wantedArtists, creditedArtists)) return false
    if (hasVariantMismatch(wantTitle, hitTitle)) return false

    val normWantTitle = normalizeForArtworkMatch(cleanCatalogTitle(wantTitle))
    val normHitTitle = normalizeForArtworkMatch(cleanCatalogTitle(hitTitle))
    return normWantTitle.isNotEmpty() && normWantTitle == normHitTitle
}

/** Validates a TIDAL `videoCover` UUID string; returns null if malformed. */
internal fun validateTidalUuid(uuid: String?): String? {
    val trimmed = uuid?.trim() ?: return null
    return trimmed.takeIf { TIDAL_UUID_PATTERN.matches(it) }
}

/** Builds a TIDAL 1280x1280 MP4 cover URL from a validated UUID. */
internal fun tidalVideoUrl(
    uuid: String?,
    videoBaseUrl: String = "https://resources.tidal.com",
): String? {
    val valid = validateTidalUuid(uuid) ?: return null
    val base = videoBaseUrl.trimEnd('/')
    return "$base/videos/${valid.replace('-', '/')}/1280x1280.mp4"
}
