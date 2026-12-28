package com.musicglass.personal

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.blur
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.preferredFrameRate
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import coil3.compose.AsyncImage
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.isActive

internal const val DEFAULT_LYRICS_OFFSET_MS = 200L

/**
 * Q18-056: a frame drawn from the position read now reaches the screen about two refreshes later (the frame being
 * built, then the compositor), so the lyrics are drawn for the moment they are seen, not the moment they were read.
 */
internal fun lyricDisplayLeadMs(refreshRate: Float): Long = (2 * 1000f / refreshRate.coerceIn(30f, 144f)).toLong()

@Composable
internal fun LyricsPanel(playback: PlaybackGateway, provider: YouTubeMusicProvider,
    repository: LyricsRepository, onBack: () -> Unit) {
    val state = playback.state
    val track = remember(state.mediaId,state.title,state.artist,state.album,state.durationMs) {
        LyricsTrack(state.mediaId,state.title,state.artist,state.album,state.durationMs)
    }
    var document by remember(track) { mutableStateOf<LyricsDocument?>(null) }
    var loading by remember(track) { mutableStateOf(true) }
    var failed by remember(track) { mutableStateOf(false) }
    var refresh by remember(track) { mutableIntStateOf(0) }
    // Feature 25: the source picked for this song, why it isn't shown, and the sources that had nothing.
    var load by remember(track) { mutableStateOf(LyricsLoadState()) }
    var sourcePicker by remember { mutableStateOf(false) }
    // Feature 1: which of the song's translation languages is shown, when translations are on.
    var translationIndex by rememberSaveable(state.mediaId) { mutableIntStateOf(0) }
    val youtubeLyrics: suspend () -> LyricsDocument? = { provider.lyricsFor(track.mediaId.removePrefix("yt:"),track.durationMs) }
    var follow by rememberSaveable(state.mediaId) { mutableStateOf(true) }
    var offsetMs by rememberSaveable(state.mediaId) { mutableLongStateOf(DEFAULT_LYRICS_OFFSET_MS) }
    var timingDialog by remember { mutableStateOf(false) }
    // F2: the lines chosen for a lyric card; null while not choosing. The first line held is the anchor.
    var shareAnchor by remember(track) { mutableIntStateOf(-1) }
    var shareRange by remember(track) { mutableStateOf<IntRange?>(null) }
    var shareSheet by remember(track) { mutableStateOf(false) }
    val sharing = shareRange != null
    BackHandler(enabled = sharing) { shareRange = null }
    val artworkTone = rememberArtworkColor(state.artworkUrl)
    val holdConfiguration = rememberLyricHoldConfiguration()
    val motion = LocalMotionPolicy.current
    val list = rememberLazyListState()
    val dragged by list.interactionSource.collectIsDraggedAsState()
    LaunchedEffect(dragged) { if (dragged) follow = false }
    LaunchedEffect(state.mediaId) { list.scrollToItem(0); follow = true }
    LaunchedEffect(track,refresh) {
        repository.observe(track,force = refresh > 0,youtubeLyrics)
            .collect { result -> load = result; document=result.document; loading=result.loading; failed=result.failed }
    }
    val owner = LocalLifecycleOwner.current
    var position by remember(state.mediaId) { mutableLongStateOf(playback.currentPositionMs()) }
    val timed = document?.timed == true
    // Read at run time by the remembered blocks below: moving the offset slider shifts words, gaps and scrolling at once.
    val shownOffset = rememberUpdatedState(offsetMs + if (state.playing) lyricDisplayLeadMs(LocalUiRefreshRate.current) else 0L)
    LaunchedEffect(playback,state.mediaId,state.playing,timed,owner) {
        owner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            if (state.playing && timed) {
                while (isActive) withFrameNanos { position = playback.currentPositionMs() }
            } else {
                snapshotFlow { playback.positionMs }.collect { position = playback.currentPositionMs() }
            }
        }
    }
    // Feature 32: instrumental stretches marked for display; the stored lyrics stay as the source gave them.
    val songLyrics = remember(document) { document?.let { it.copy(lines = withInstrumentalGaps(it.lines)) } }
    val canRomanize = remember(songLyrics) { songLyrics != null && lyricsCanRomanize(songLyrics.lines) }
    val locales = androidx.compose.ui.platform.LocalConfiguration.current.locales
    val languages = remember(songLyrics,locales) {
        lyricsTranslationOrder(songLyrics?.translationLanguages.orEmpty(),(0 until locales.size()).map { locales[it] }) }
    val accessibilitySettings = LocalAccessibilitySettings.current
    val translationLanguage = if (accessibilitySettings.lyricsTranslation) languages.getOrNull(translationIndex) ?: languages.firstOrNull() else null
    // Every line being sung now: two voices can overlap (Q16A). The list only changes when a line starts or ends.
    val cursor = rememberLyricCursor(songLyrics) { position+shownOffset.value }
    val activeLines by cursor.activeLines
    val scrollIndex by cursor.scrollIndex
    val hasViewport by remember(list) { derivedStateOf { list.layoutInfo.viewportSize.height > 0 } }
    LaunchedEffect(scrollIndex,follow,songLyrics,hasViewport) {
        if (follow && scrollIndex >= 0 && hasViewport) {
            val inset = -(list.layoutInfo.viewportSize.height / 3)
            if (motion.reduced) list.scrollToItem(scrollIndex,inset)
            else list.animateScrollToItem(scrollIndex,inset)
        }
    }
    val uri = LocalUriHandler.current
    // Feature 2: the page's background and faint cover are the backdrop its glass buttons bend.
    val lyricsGlass = rememberRiffBackdrop()
    val opened = rememberOpened()
    Box(Modifier.fillMaxSize().preferredFrameRate(LocalUiRefreshRate.current)) {
        Box(Modifier.matchParentSize().riffBackdropSource(lyricsGlass)
            .background(Color.Black)) {
            AsyncImage(state.artworkUrl,contentDescription = null,
                contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                modifier = Modifier.fillMaxSize().graphicsLayer { alpha = .075f })
        }
        CompositionLocalProvider(LocalRiffBackdrop provides lyricsGlass, LocalPageBackdrop provides lyricsGlass) {
        Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)) {
            if (sharing) Row(Modifier.arrives(opened()).fillMaxWidth().padding(start = RiffSpace.rowGap,end = 20.dp,top = RiffSpace.item,bottom = 10.dp).testTag("lyrics_share_header"),
                verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = hapticClick { shareRange = null },modifier = Modifier.riffGlass(GlassRole.Button,backdrop = lyricsGlass,kyant = true).testTag("lyrics_share_cancel")) {
                    Icon(Icons.Rounded.Close,string(R.string.stop_sharing_lyrics),tint = White)
                }
                Column(Modifier.weight(1f).padding(start = RiffSpace.item)) {
                    Text(string(R.string.share_lyrics),color = Pink,fontSize = 11.sp.larger(),letterSpacing = 2.sp,fontWeight = FontWeight.SemiBold)
                    Text(string(R.string.x_of_y_lines,shareRange?.count() ?: 0,LYRIC_SHARE_MAX_LINES),color = White,fontSize = 20.sp.larger(),
                        fontWeight = FontWeight.Bold,modifier = Modifier.testTag("lyrics_share_count"))
                }
            } else Row(Modifier.arrives(opened()).fillMaxWidth().padding(start = RiffSpace.rowGap,end = 20.dp,top = RiffSpace.item,bottom = 10.dp),
                verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = hapticClick(onBack),modifier = Modifier.riffGlass(GlassRole.Button,backdrop = lyricsGlass,kyant = true).testTag("lyrics_back")) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack,string(R.string.back_to_player),tint = White)
                }
                Column(Modifier.weight(1f).padding(start = RiffSpace.item)) {
                    Text(string(R.string.lyrics),color = Pink,fontSize = 11.sp.larger(),letterSpacing = 2.sp,fontWeight = FontWeight.SemiBold)
                    Text(state.title.ifBlank { string(R.string.nothing_playing) },color = White,fontSize = 20.sp.larger(),
                        fontWeight = FontWeight.Bold,maxLines = 1,overflow = TextOverflow.Ellipsis,
                        modifier=Modifier.lyricsSharedBounds("song-title:${state.mediaId}"))
                    Text(playerArtistLabel(state.artist),color = Muted,fontSize = 13.sp.larger(),maxLines = 1,
                        overflow = TextOverflow.Ellipsis,modifier=Modifier.lyricsSharedBounds("song-artist:${state.mediaId}"))
                }
                IconButton(onClick = { uiHaptic();  timingDialog = true },enabled = timed,modifier = Modifier.riffGlass(GlassRole.Button,backdrop = lyricsGlass,kyant = true).testTag("lyrics_timing")) {
                    Icon(Icons.Rounded.Tune,string(R.string.adjust_lyrics_timing),tint = if (timed) White else Muted)
                }
            }
            when {
                songLyrics?.instrumental == true -> LyricsMessage(string(R.string.instrumental),string(R.string.this_recording_has_no_sung_lyrics),Modifier.weight(1f).arrives(opened()))
                songLyrics != null && songLyrics.lines.isNotEmpty() -> {
                    BoxWithConstraints(Modifier.weight(1f).fillMaxWidth().arrives(opened())) {
                        val space = maxHeight / 3
                        val blurOn = lyricsBlurOn(LocalAccessibilitySettings.current.let { it.lyricsBlur && !it.lightEffects }, motion.reduced, timed, follow, sharing)
                        val romanMode = if (canRomanize) LocalAccessibilitySettings.current.lyricsRoman else LyricsRomanMode.Original
                        LazyColumn(state = list,modifier = Modifier.fillMaxSize().lyricsEdgeFade().testTag("lyrics_list"),
                            contentPadding = PaddingValues(start = 28.dp,end = 28.dp,top = maxOf(24.dp,maxHeight * RiffLyrics.fadeTop),bottom = space),
                            verticalArrangement = Arrangement.spacedBy(22.dp)) {
                            itemsIndexed(songLyrics.lines,key = { index,line -> "${line.startMs}:$index" },contentType = { _,line -> if (line.gap) "gap" else "line" }) { index,line ->
                                val active by remember(songLyrics,index) { derivedStateOf { index in activeLines } }
                                val backingActive by remember(songLyrics,index) { derivedStateOf {
                                    line.backing?.let { (position+shownOffset.value) in it.startMs until it.endMs } == true } }
                                val blurTarget by remember(songLyrics,index,blurOn) { derivedStateOf { lyricLineBlur(index,scrollIndex,active,blurOn) } }
                                val blur = animateDpAsState(blurTarget,GlassMotion.timed(GlassMotion.selectionMs,motion),label = "lyric blur")
                                val chosen = shareRange?.contains(index) == true
                                val shareable = lyricShareText(line) != null
                                // F2: a tap seeks as before, or chooses lines while sharing; a hold starts choosing.
                                val choose = { uiHaptic(HapticCue.Selection); shareRange = lyricShareSelection(shareAnchor,index,songLyrics.lines.size) }
                                val seek = { uiHaptic()
                                    playback.seekTo((line.startMs-offsetMs).coerceAtLeast(0))
                                    position = playback.currentPositionMs(); follow = true }
                                val hold = { uiHaptic(HapticCue.Confirm); shareAnchor = index; shareRange = index..index; follow = false }
                                // A gap has no words, so it is never one of the active lines: it opens while the
                                // music is inside it, as the player's line does (phone checks 29 Oct, bug 13).
                                val inGap by remember(songLyrics,index) { derivedStateOf {
                                    line.gap && (position+shownOffset.value).let { it >= line.startMs && it < line.endMs } } }
                                if (line.gap) LyricGapRow(line, (active || inGap) && !sharing, { position+shownOffset.value }, motion,
                                    onSeek = if (sharing) null else seek, modifier = Modifier.testTag("lyric_gap_$index"))
                                else CompositionLocalProvider(LocalViewConfiguration provides holdConfiguration) {
                                    val lineModifier = Modifier.graphicsLayer {
                                            val px = blur.value.toPx()
                                            renderEffect = if (px > 0.5f && android.os.Build.VERSION.SDK_INT >= 31)
                                                androidx.compose.ui.graphics.BlurEffect(px, px, androidx.compose.ui.graphics.TileMode.Decal)
                                            else null
                                        }
                                        .testTag("lyric_line_$index")
                                        .lyricLineLook(dim = sharing && !chosen, chosen = chosen)
                                        .lyricLineTouch(
                                            onTap = when { sharing -> choose; line.startMs >= 0 -> seek; else -> null },
                                            tapLabel = string(if (sharing) R.string.choose_this_line else R.string.play_from_this_line),
                                            onLongPress = if (shareable) { if (sharing) choose else hold } else null,
                                            longPressLabel = string(R.string.share_lyrics))
                                    // Feature 25: the Latin form of the line, from the source or made on the phone.
                                    val roman = remember(line,romanMode) { if (romanMode == LyricsRomanMode.Original) null else lyricRomanized(line) }
                                    val translation = translationLanguage?.let { line.translations[it] }
                                    val lit = active && !sharing
                                    if (roman == null && translation == null) KaraokeLine(line,lit,backingActive && !sharing,{ position+shownOffset.value },motion,"lyric_backing_$index",
                                        modifier = lineModifier)
                                    else Column(lineModifier) {
                                        // Word timing belongs to the original letters; the romanized line and the
                                        // translation light as a whole. Order (owner, Q1): original, translation, romanization.
                                        val under = romanMode == LyricsRomanMode.Both || roman == null
                                        if (under) KaraokeLine(line,lit,backingActive && !sharing,{ position+shownOffset.value },motion,"lyric_backing_$index")
                                        else LyricAid(roman!!,lit,false,"lyric_roman_$index")
                                        if (translation != null) LyricAid(translation,lit,true,"lyric_translation_$index")
                                        if (roman != null && under) LyricAid(roman,lit,true,"lyric_roman_$index")
                                    }
                                }
                            }
                        }
                    }
                }
                loading -> Column(Modifier.weight(1f).fillMaxWidth().padding(28.dp),
                    verticalArrangement = Arrangement.Center) {
                    LinesSkeleton()
                    Spacer(Modifier.height(20.dp))
                    Text(string(R.string.finding_the_best_lyrics),color = White,fontSize = 20.sp.larger())
                    Text(string(R.string.looking_for_word_and_line_timing),color = Muted,fontSize = RiffType.body)
                }
                else -> Column(Modifier.weight(1f).fillMaxWidth().arrives(opened()).padding(28.dp),verticalArrangement = Arrangement.Center) {
                    Text(if (failed) string(R.string.couldn_t_load_lyrics) else string(R.string.no_lyrics_found),color = White,style = RiffText.headline)
                    Text(if (failed) string(R.string.check_your_connection_and_try_again) else string(R.string.lyrics_aren_t_available_for_this_recording),
                        color = Muted,fontSize = 15.sp.larger(),modifier = Modifier.padding(top = 10.dp,bottom = RiffSpace.block))
                    TextButton(onClick = { uiHaptic();  refresh++ },modifier = Modifier.testTag("lyrics_retry")) { Text(string(R.string.try_again),color = Pink) }
                }
            }
            AnimatedVisibility(!follow && timed,Modifier.align(Alignment.CenterHorizontally),unfolds(),folds()) { TextButton(onClick = { uiHaptic();  follow = true },
                modifier = Modifier.testTag("lyrics_follow")) { Text(string(R.string.follow_lyrics),color = Pink) } }
            Row(Modifier.fillMaxWidth().padding(horizontal = 24.dp,vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,horizontalArrangement = Arrangement.spacedBy(RiffSpace.item)) {
                Text(when { songLyrics?.wordTimed == true -> string(R.string.word_synced); timed -> string(R.string.line_synced)
                    songLyrics?.instrumental == true -> string(R.string.instrumental); songLyrics != null -> string(R.string.text_lyrics); else -> "" },
                    color = Pink,fontSize = RiffType.detail,modifier = Modifier.testTag("lyrics_sync_level"))
                if (canRomanize) {
                    val accessibility = LocalAccessibilitySettings.current
                    val modeName = string(when (accessibility.lyricsRoman) { LyricsRomanMode.Original -> R.string.lyrics_script_original
                        LyricsRomanMode.Romanized -> R.string.lyrics_script_romanized; LyricsRomanMode.Both -> R.string.lyrics_script_both })
                    Text(modeName,color = White,fontSize = RiffType.detail,
                        modifier = Modifier.riffGlass(GlassRole.Button,backdrop = lyricsGlass,kyant = true).clip(RoundedCornerShape(RiffRadius.pill)).background(White.copy(alpha = .05f))
                            .clickable(onClickLabel = string(R.string.lyrics_script_x, modeName)) { uiHaptic(); accessibility.updateLyricsRoman(accessibility.lyricsRoman.next) }
                            .padding(horizontal = RiffSpace.rowGap, vertical = RiffSpace.tight).testTag("lyrics_script"))
                }
                if (languages.isNotEmpty()) {
                    // Feature 1: off, then each language the song has (the app's or phone's first), then off again.
                    val name = translationLanguage?.let { lyricLanguageName(it) } ?: string(R.string.lyrics_translation)
                    Text(name,color = if (translationLanguage != null) White else Muted,fontSize = RiffType.detail,maxLines = 1,
                        modifier = Modifier.riffGlass(GlassRole.Button,backdrop = lyricsGlass,kyant = true).clip(RoundedCornerShape(RiffRadius.pill)).background(White.copy(alpha = .05f))
                            .clickable(onClickLabel = string(R.string.lyrics_translation_x, translationLanguage?.let { lyricLanguageName(it) } ?: string(R.string.lyrics_script_original))) {
                                uiHaptic()
                                val shown = translationLanguage?.let(languages::indexOf) ?: -1
                                if (shown + 1 < languages.size) { translationIndex = shown + 1; accessibilitySettings.updateLyricsTranslation(true) }
                                else { translationIndex = 0; accessibilitySettings.updateLyricsTranslation(false) }
                            }
                            .padding(horizontal = RiffSpace.rowGap, vertical = RiffSpace.tight).testTag("lyrics_translation"))
                }
                val sourceNote = load.fallback?.let { reason -> load.choice?.let { string(if (reason == LyricsFallback.Miss) R.string.lyrics_source_missed else R.string.lyrics_source_unreachable, it) } }
                when {
                    sourceNote != null -> Text(sourceNote,color = Muted,fontSize = RiffType.caption,maxLines = 2,modifier = Modifier.weight(1f).testTag("lyrics_source_note"))
                    loading && songLyrics != null -> Text(string(R.string.finding_finer_timing),color = Muted,fontSize = RiffType.caption,modifier = Modifier.weight(1f))
                    else -> Spacer(Modifier.weight(1f))
                }
                // Feature 25: the source opens "Source for this song"; its page is one choice there.
                if (songLyrics != null || load.choice != null) Text(songLyrics?.source ?: load.choice.orEmpty(),color = Muted,fontSize = RiffType.caption,maxLines = 1,
                    modifier = Modifier.clickable(onClickLabel = string(R.string.lyrics_source_title)) { uiHaptic(); sourcePicker = true }
                        .testTag("lyrics_source"))
            }
            if (sharing) Button(hapticClick { shareSheet = true },
                colors = ButtonDefaults.buttonColors(containerColor = Pink,contentColor = Color.Black),
                modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp).padding(bottom = RiffSpace.rowGap).heightIn(min = 52.dp)
                    .testTag("lyrics_share_open")) {
                Icon(Icons.Rounded.Share,null,modifier = Modifier.size(20.dp)); Spacer(Modifier.width(RiffSpace.item))
                Text(string(R.string.share_these_lines),fontWeight = FontWeight.SemiBold)
            } else Row(Modifier.fillMaxWidth().padding(horizontal = 24.dp).padding(bottom = RiffSpace.item),
                horizontalArrangement = Arrangement.Center,verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { uiHaptic(HapticCue.SkipBack); playback.previous() },enabled = state.mediaId.isNotEmpty()) { Icon(Icons.Rounded.FastRewind,string(R.string.previous_track),tint = Muted) }
                IconButton(onClick = { uiHaptic(if (state.playing) HapticCue.Pause else HapticCue.Play); playback.toggle() },modifier = Modifier.size(56.dp).riffGlass(GlassRole.Button,backdrop = lyricsGlass,kyant = true).testTag("lyrics_toggle")) {
                    Icon(if (state.playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                        if (state.playing) string(R.string.pause) else string(R.string.play),tint = White,modifier = Modifier.popsWith(state.playing).size(34.dp))
                }
                IconButton(onClick = { uiHaptic(HapticCue.Skip); playback.next() },enabled = state.queue.size > 1) { Icon(Icons.Rounded.FastForward,string(R.string.next_track),tint = Muted) }
            }
        }
        }
    }
    val shareLines = remember(songLyrics,shareRange) {
        val lines = songLyrics?.lines.orEmpty()
        shareRange?.let { range ->
            if (lines.isEmpty() || range.first !in lines.indices) emptyList()
            else lines.slice(range.first..minOf(range.last, lines.lastIndex)).mapNotNull(::lyricShareText)
        }.orEmpty()
    }
    LaunchedEffect(songLyrics) {
        val count = songLyrics?.lines?.size ?: 0
        if (shareRange?.let { count == 0 || it.last >= count } == true) { shareRange = null; shareSheet = false; shareAnchor = -1 }
    }
    if (shareSheet && shareLines.isNotEmpty()) LyricShareSheet(shareLines,state.title,playerArtistLabel(state.artist),artworkTone) {
        shareSheet = false; shareRange = null }
    if (timingDialog) LyricsTimingDialog(offsetMs, { offsetMs = it }) { timingDialog = false }
    if (sourcePicker) LyricsSourceDialog(lyricsSourceChoices(track),load.choice,load.missed,
        onPage = songLyrics?.sourceUrl?.takeIf { it.isNotEmpty() }?.let { url -> { runCatching { uri.openUri(url) }; Unit } },
        onChoose = { repository.choose(track,it,youtubeLyrics); sourcePicker = false }) { sourcePicker = false }
}

/** Feature 1 and 25: a translation or romanization under the line, lit as a whole while the line is sung. */
@Composable
private fun LyricAid(text: String, lit: Boolean, under: Boolean, tag: String) {
    Text(text,color = White.copy(alpha = if (lit) (if (under) RiffLyrics.romanUnderAlpha else 1f) else .4f),
        fontSize = if (under) RiffLyrics.romanUnder else RiffLyrics.text,
        lineHeight = if (under) RiffLyrics.romanUnderLine else RiffLyrics.textLine,
        fontWeight = if (under) FontWeight.SemiBold else FontWeight.Bold,
        modifier = Modifier.testTag(tag))
}

/** Feature 1: a language tag as its name in the app's language ("en-US" → "English"). */
internal fun lyricLanguageName(tag: String): String = java.util.Locale.forLanguageTag(tag).let { locale ->
    locale.getDisplayLanguage(java.util.Locale.getDefault()).replaceFirstChar { it.titlecase(java.util.Locale.getDefault()) }.ifBlank { tag } }

/**
 * Feature 25: "Source for this song". Automatic is the default; a source that already said it has nothing for this
 * song is not offered again. The source's own page stays one tap away.
 */
@Composable
internal fun LyricsSourceDialog(sources: List<String>, choice: String?, missed: Set<String>, onPage: (() -> Unit)?,
    onChoose: (String?) -> Unit, onDismiss: () -> Unit) {
    FrostedAlertDialog(onDismissRequest = onDismiss,title = { Text(string(R.string.lyrics_source_title)) },text = {
        Column(Modifier.verticalScroll(androidx.compose.foundation.rememberScrollState())) {
            (listOf<String?>(null) + sources).forEach { source ->
                val enabled = source == null || source !in missed
                Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable(enabled = enabled) { uiHaptic(); onChoose(source) }
                    .testTag("lyrics_source_${source ?: "automatic"}"),verticalAlignment = Alignment.CenterVertically) {
                    RadioButton(selected = source == choice,onClick = null,enabled = enabled)
                    Spacer(Modifier.width(RiffSpace.item))
                    Text(source ?: string(R.string.lyrics_source_automatic),color = if (enabled) White else Muted)
                    if (!enabled) Text(string(R.string.lyrics_source_no_match),color = Muted,fontSize = 12.sp.larger(),modifier = Modifier.padding(start = RiffSpace.item))
                }
            }
        }
    },confirmButton = { TextButton(onClick = { uiHaptic(); onDismiss() }) { Text(string(R.string.done)) } },
        dismissButton = onPage?.let { open -> { TextButton(onClick = { uiHaptic(); open() },modifier = Modifier.testTag("lyrics_source_page")) {
            Text(string(R.string.lyrics_source_page)) } } })
}

internal const val LYRICS_OFFSET_STEP_MS = 100L
internal const val LYRICS_OFFSET_LIMIT_MS = 5000L
/** The offset as it is shown: signed, in seconds. */
/** Where the lyrics are now. [now] is read at run time, so a new position or offset moves both without a new document. */
internal class LyricCursor(val activeLines: State<List<Int>>, val scrollIndex: State<Int>)

@Composable
internal fun rememberLyricCursor(lyrics: LyricsDocument?, now: () -> Long): LyricCursor {
    val latest = rememberUpdatedState(now)
    return remember(lyrics) {
        // Every line being sung now: two voices can overlap (Q16A). The list only changes when a line starts or ends.
        val active = derivedStateOf { if (lyrics?.timed == true) activeLyricLines(lyrics.lines, latest.value()) else emptyList() }
        // Follow the earliest line still sung, so overlapping lines stay in view. Silence has no active line, but
        // reopening must still center the latest sung line.
        LyricCursor(active, derivedStateOf {
            if (lyrics?.timed == true) active.value.firstOrNull() ?: startedLyricLine(lyrics.lines, latest.value()) else -1 })
    }
}

internal fun lyricsOffsetLabel(offsetMs: Long) = string(R.string.x_seconds_short, "${if (offsetMs >= 0) "+" else ""}${offsetMs / 1000f}")
/** One step later or earlier, kept inside the limit. */
internal fun lyricsOffsetStep(offsetMs: Long, later: Boolean) =
    (offsetMs + if (later) LYRICS_OFFSET_STEP_MS else -LYRICS_OFFSET_STEP_MS).coerceIn(-LYRICS_OFFSET_LIMIT_MS, LYRICS_OFFSET_LIMIT_MS)

/** Moves the highlight earlier or later for this recording. Reset restores the default offset. */
@Composable
internal fun LyricsTimingDialog(offsetMs: Long, onOffset: (Long) -> Unit, onDismiss: () -> Unit) {
    FrostedAlertDialog(onDismissRequest = onDismiss,
        title = { Text(string(R.string.lyrics_timing)) },text = {
            Column {
                Row(Modifier.fillMaxWidth(),verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween) {
                    TextButton(onClick = { uiHaptic(); onOffset(lyricsOffsetStep(offsetMs, later = false)) },modifier = Modifier.testTag("lyrics_offset_minus")) { Text(string(R.string.x_seconds_short, "\u2212 0.1")) }
                    Text(lyricsOffsetLabel(offsetMs),modifier = Modifier.testTag("lyrics_offset_value"))
                    TextButton(onClick = { uiHaptic(); onOffset(lyricsOffsetStep(offsetMs, later = true)) },modifier = Modifier.testTag("lyrics_offset_plus")) { Text(string(R.string.x_seconds_short, "+ 0.1")) }
                }
                TextButton(onClick = { uiHaptic(); onOffset(DEFAULT_LYRICS_OFFSET_MS) },modifier = Modifier.testTag("lyrics_offset_reset")) { Text(string(R.string.reset)) }
            }
        },confirmButton = { TextButton(onClick = { uiHaptic(); onDismiss() }) { Text(string(R.string.done)) } })
}

@Composable
private fun LyricsMessage(title: String,subtitle: String,modifier: Modifier) {
    Column(modifier.fillMaxWidth().padding(28.dp),verticalArrangement = Arrangement.Center) {
        Text(title,color = White,style = RiffText.largeTitle)
        Text(subtitle,color = Muted,fontSize = RiffType.message,modifier = Modifier.padding(top = RiffSpace.rowGap))
    }
}
