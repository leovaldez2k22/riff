package com.musicglass.personal.watch

import androidx.compose.material.icons.rounded.Close
import androidx.compose.ui.platform.LocalContext
import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import com.musicglass.personal.GlassSheet
import com.musicglass.personal.GlassSwitch
import com.musicglass.personal.HapticCue
import com.musicglass.personal.LocalOtherSide
import com.musicglass.personal.PlaybackModes
import com.musicglass.personal.R
import com.musicglass.personal.VideoQuality
import com.musicglass.personal.White
import com.musicglass.personal.keep.KeepStore
import com.musicglass.personal.keep.Keeping
import com.musicglass.personal.quantity
import com.musicglass.personal.string
import com.musicglass.personal.uiHaptic
import java.time.LocalDate

/** The parts of the settings page (docs/watch-settings-1.0.md). A setting is here once what it changes is here. */
internal enum class WatchGroup(val label: Int) { Skipping(R.string.watch_set_skipping), Playback(R.string.watch_set_playback), Gestures(R.string.watch_set_gestures), Home(R.string.watch_set_home), Hide(R.string.watch_set_hide), Shorts(R.string.watch_shorts), Words(R.string.fs_captions),
    Comments(R.string.watch_comments), Likes(R.string.watch_set_likes), Downloads(R.string.watch_downloads), Privacy(R.string.watch_set_privacy), Sides(R.string.watch_set_sides), Advanced(R.string.watch_set_advanced) }

/** Watch's switches, with what they are until the user says otherwise. */
internal enum class WatchSwitch(val key: String, val group: WatchGroup, val label: Int, val first: Boolean, val help: Int? = null, val needs: WatchSwitch? = null) {
    Parts("skipping", WatchGroup.Skipping, R.string.watch_set_parts, true, R.string.watch_set_parts_help),
    PartsTold("skip_told", WatchGroup.Skipping, R.string.watch_set_told, true, R.string.watch_set_told_help, Parts),
    PartsBrief("skip_brief", WatchGroup.Skipping, R.string.watch_set_brief, true, R.string.watch_set_brief_help, Parts),
    PartsLength("skip_length", WatchGroup.Skipping, R.string.watch_set_length, false, needs = Parts),
    PartsKept("skip_kept", WatchGroup.Skipping, R.string.watch_set_parts_kept, true, R.string.watch_set_parts_kept_help, Parts),
    PartsCounted("skip_counted", WatchGroup.Skipping, R.string.watch_set_parts_counted, true, R.string.watch_set_parts_counted_help, Parts),
    KeepsQuality("keeps_quality", WatchGroup.Playback, R.string.watch_set_keeps_quality, true, R.string.watch_set_keeps_quality_help),
    KeepsSpeed("keeps_speed", WatchGroup.Playback, R.string.watch_set_keeps_speed, false, R.string.watch_set_keeps_speed_help),
    MusicNormal("music_normal", WatchGroup.Playback, R.string.watch_set_music_normal, false, R.string.watch_set_music_normal_help),
    NoSilence("no_silence", WatchGroup.Playback, R.string.watch_set_no_silence, false),
    RepeatAll("repeat_all", WatchGroup.Playback, R.string.watch_set_repeat_all, false),
    Autoplay("autoplay", WatchGroup.Playback, R.string.watch_set_autoplay, false, R.string.watch_set_autoplay_help),
    WordsQuiet("words_quiet", WatchGroup.Words, R.string.watch_set_words_quiet, false),
    WordsWhole("words_whole", WatchGroup.Words, R.string.watch_set_words_whole, false, R.string.watch_set_words_whole_help),
    WordsFloat("words_float", WatchGroup.Words, R.string.watch_set_words_float, true),
    KeepUntilSeen("keep_until_seen", WatchGroup.Downloads, R.string.watch_set_until_seen, false, R.string.watch_set_until_seen_help),
    ListsGoOn("lists_go_on", WatchGroup.Playback, R.string.watch_set_lists_go_on, true, R.string.watch_set_lists_go_on_help),
    Floats("floats", WatchGroup.Playback, R.string.watch_set_floats, true, R.string.watch_set_floats_help),
    GoesOn("goes_on", WatchGroup.Playback, R.string.watch_set_goes_on, true, R.string.watch_set_goes_on_help),
    AutoLight("auto_light", WatchGroup.Gestures, R.string.watch_set_auto_light, true),
    KeepLight("keep_light", WatchGroup.Gestures, R.string.watch_set_keep_light, true, R.string.watch_set_keep_light_help),
    Louder("louder", WatchGroup.Gestures, R.string.watch_set_louder, true, R.string.watch_set_louder_help),
    Across("across", WatchGroup.Gestures, R.string.watch_set_across, true),
    UpOpens("up_opens", WatchGroup.Gestures, R.string.watch_set_up_opens, true),
    DownLeaves("down_leaves", WatchGroup.Gestures, R.string.watch_set_down_leaves, true),
    Continue("continue", WatchGroup.Home, R.string.watch_continue, true, R.string.watch_set_continue_help),
    ContinueFirst("continue_first", WatchGroup.Home, R.string.watch_set_continue_first, false, needs = Continue),
    Places("places", WatchGroup.Home, R.string.watch_set_places, true, R.string.watch_set_places_help),
    DimSeen("dim_seen", WatchGroup.Home, R.string.watch_set_dim_seen, true),
    ChannelVideos("channel_videos", WatchGroup.Home, R.string.watch_set_channel_videos, false, R.string.watch_set_channel_videos_help),
    Suggestions("suggestions", WatchGroup.Home, R.string.watch_set_suggestions, true, R.string.watch_set_suggestions_help),
    HideLive("hide_live", WatchGroup.Hide, R.string.watch_set_hide_live, false),
    HideMembers("hide_members", WatchGroup.Hide, R.string.watch_set_hide_members, false),
    HideMixes("hide_mixes", WatchGroup.Hide, R.string.watch_set_hide_mixes, false),
    ShowShorts("shorts", WatchGroup.Shorts, R.string.watch_set_shorts, true, R.string.watch_set_shorts_help),
    ShortsNotHome("shorts_not_home", WatchGroup.Shorts, R.string.watch_set_shorts_not_home, false, needs = ShowShorts),
    ShortsNotSubs("shorts_not_subs", WatchGroup.Shorts, R.string.watch_set_shorts_not_subs, false, needs = ShowShorts),
    ShortsNotSearch("shorts_not_search", WatchGroup.Shorts, R.string.watch_set_shorts_not_search, false, needs = ShowShorts),
    ShortsNotChannels("shorts_not_channels", WatchGroup.Shorts, R.string.watch_set_shorts_not_channels, false, needs = ShowShorts),
    ShortsNotHistory("shorts_not_history", WatchGroup.Shorts, R.string.watch_set_shorts_not_history, false, needs = ShowShorts),
    ShortsGoOn("shorts_go_on", WatchGroup.Shorts, R.string.watch_set_shorts_go_on, false, R.string.watch_set_shorts_go_on_help, ShowShorts),
    ShortsNoSubscribe("shorts_no_subscribe", WatchGroup.Shorts, R.string.watch_set_shorts_no_subscribe, false, needs = ShowShorts),
    ShortsNumbers("shorts_numbers", WatchGroup.Shorts, R.string.watch_set_shorts_numbers, true, needs = ShowShorts),
    Comments("comments", WatchGroup.Comments, R.string.watch_set_comments, true),
    ChatAuto("chat_auto", WatchGroup.Comments, R.string.watch_set_chat_auto, true),
    ChatAll("chat_all", WatchGroup.Comments, R.string.watch_set_chat_all, false),
    CommentsBrief("comments_brief", WatchGroup.Comments, R.string.watch_set_comments_brief, true, needs = Comments),
    Dislikes("dislikes", WatchGroup.Likes, R.string.watch_set_dislikes, true, R.string.watch_set_dislikes_help),
    DislikesPart("dislikes_part", WatchGroup.Likes, R.string.watch_set_dislikes_part, false, needs = Dislikes),
    LikesGuessed("likes_guessed", WatchGroup.Likes, R.string.watch_set_likes_guessed, true, R.string.watch_set_likes_guessed_help, Dislikes),
    ViewerTitles("viewer_titles", WatchGroup.Likes, R.string.watch_set_viewer_titles, false, R.string.watch_set_viewer_titles_help),
    RealPictures("real_pictures", WatchGroup.Likes, R.string.watch_set_real_pictures, false, R.string.watch_set_real_pictures_help),
    Calm("calm_titles", WatchGroup.Likes, R.string.watch_set_calm, false),
    Private("private", WatchGroup.Privacy, R.string.watch_set_private, false, R.string.watch_set_private_help),
    PauseHistory("pause_history", WatchGroup.Privacy, R.string.watch_set_pause_history, false),
    Straight("straight_links", WatchGroup.Privacy, R.string.watch_set_straight, true, R.string.watch_set_straight_help),
    Links("open_links", WatchGroup.Privacy, R.string.watch_set_links, true, R.string.watch_set_links_help),
    Facts("facts", WatchGroup.Advanced, R.string.watch_set_facts, false),
    Meteors("meteors", WatchGroup.Sides, R.string.watch_set_meteors, true, R.string.watch_set_meteors_help),
    MeteorsBrief("meteors_brief", WatchGroup.Sides, R.string.watch_set_meteors_brief, false, needs = Meteors),
}

/** Watch's settings with more than two answers; 0 is "no limit" where that can be said. */
internal enum class WatchPick(val key: String, val group: WatchGroup, val label: Int, val first: Int, val answers: List<Int>, val needs: WatchSwitch? = null) {
    ShortParts("skip_shortest", WatchGroup.Skipping, R.string.watch_set_short_parts, 0, listOf(0, 1, 2, 3, 5, 10, 20, 30), WatchSwitch.Parts),
    /** Lines of a new download; 0 is sound only and -1 asks each time. */
    KeepQuality("keep_quality", WatchGroup.Downloads, R.string.watch_set_keep_quality, -1, listOf(-1, 2160, 1080, 720, 480, 0)),
    WordsLanguage("words_language", WatchGroup.Words, R.string.watch_set_words_language, 0, WORD_LANGUAGES.indices.toList()),
    /** 0 always, 1 only when there are no others, 2 never. */
    WordsAuto("words_auto", WatchGroup.Words, R.string.watch_set_words_auto, 0, listOf(0, 1, 2)),
    WordsSecond("words_second", WatchGroup.Words, R.string.watch_set_words_second, 0, WORD_LANGUAGES.indices.toList()),
    WordsSize("words_size", WatchGroup.Words, R.string.watch_set_words_size, 100, (70..180 step 10).toList()),
    WordsBehind("words_behind", WatchGroup.Words, R.string.watch_set_words_behind, 0, listOf(0, 1, 2)),
    WordsColour("words_colour", WatchGroup.Words, R.string.watch_set_words_colour, 0, listOf(0, 1, 2, 3)),
    /** Lines of the picture; 0 leaves it to Riff. */
    QualityWifi("quality_wifi", WatchGroup.Playback, R.string.watch_set_quality_wifi, 1080, QUALITIES),
    QualityMobile("quality_mobile", WatchGroup.Playback, R.string.watch_set_quality_mobile, 1080, QUALITIES),
    ShortsWifi("shorts_wifi", WatchGroup.Shorts, R.string.watch_set_quality_wifi, 1080, QUALITIES, WatchSwitch.ShowShorts),
    ShortsMobile("shorts_mobile", WatchGroup.Shorts, R.string.watch_set_quality_mobile, 1080, QUALITIES, WatchSwitch.ShowShorts),
    Speed("speed", WatchGroup.Playback, R.string.watch_set_speed, 100, listOf(75, 100, 125, 150, 175, 200)),
    Fast("fast", WatchGroup.Playback, R.string.watch_set_fast, 200, listOf(150, 200, 250, 300)),
    /** 0 always, 1 only on Wi-Fi, 2 never. */
    Previews("previews", WatchGroup.Home, R.string.watch_set_previews, 1, listOf(0, 1, 2)),
    /** Videos a day before Home goes; 0 is no limit. */
    Break("break", WatchGroup.Hide, R.string.watch_set_break, 0, listOf(0, 5, 10, 20)),
    DoubleTap("double_tap", WatchGroup.Gestures, R.string.watch_set_double_tap, 10, listOf(5, 10, 15, 20, 30)),
    Shorter("hide_shorter", WatchGroup.Hide, R.string.watch_set_shorter, 0, listOf(0, 60, 240, 600, 1200)),
    Longer("hide_longer", WatchGroup.Hide, R.string.watch_set_longer, 0, listOf(0, 1800, 3600, 10800)),
    Fewer("hide_fewer", WatchGroup.Hide, R.string.watch_set_fewer, 0, listOf(0, 1_000, 10_000, 100_000)),
    /** What an opened Riff shows: 0 where it was left, 1 Listen, 2 Watch, 3 asks. */
    Start("start_with", WatchGroup.Sides, R.string.watch_set_start, 0, listOf(0, 1, 2, 3));

    fun words(answer: Int): String = when {
        this == Fast || this == Speed -> speedWords(answer)
        this == Previews -> string(listOf(R.string.watch_words_always, R.string.watch_only_wifi, R.string.watch_words_never)[answer])
        this == Break -> if (answer == 0) string(R.string.watch_no_limit) else quantity(R.plurals.watch_videos, answer)
        answers === QUALITIES -> string(qualityOf(answer).labelRes)
        this == WordsLanguage -> if (answer == 0) string(R.string.watch_words_phone) else languageName(WORD_LANGUAGES[answer])
        this == WordsSecond -> if (answer == 0) string(R.string.watch_off) else languageName(WORD_LANGUAGES[answer])
        this == WordsAuto -> string(listOf(R.string.watch_words_always, R.string.watch_words_alone, R.string.watch_words_never)[answer])
        this == WordsSize -> "$answer %"
        this == WordsBehind -> string(listOf(R.string.watch_words_box, R.string.watch_words_shadow, R.string.watch_words_nothing)[answer])
        this == WordsColour -> string(listOf(R.string.watch_words_white, R.string.watch_words_yellow, R.string.watch_words_green, R.string.watch_words_blue)[answer])
        this == KeepQuality -> when (answer) { -1 -> string(R.string.watch_ask_each); 0 -> string(R.string.watch_sound_only); else -> "${answer}p" }
        this == Start -> string(when (answer) { 1 -> R.string.watch_side_listen; 2 -> R.string.watch_side_watch; 3 -> R.string.watch_start_ask; else -> R.string.watch_start_left })
        answer == 0 -> string(if (this == ShortParts) R.string.watch_none else R.string.watch_show_all)
        this == Fewer -> "%,d".format(answer)
        answer % 3600 == 0 -> quantity(R.plurals.watch_hours, answer / 3600)
        answer % 60 == 0 -> quantity(R.plurals.watch_minutes, answer / 60)
        else -> quantity(R.plurals.watch_seconds, answer)
    }
}
private val QUALITIES = listOf(0, 2160, 1440, 1080, 720, 480, 360)
internal fun qualityOf(lines: Int): VideoQuality = if (lines == 0) VideoQuality.Auto else VideoQuality.entries.firstOrNull { it != VideoQuality.Auto && it.maxHeight == lines } ?: VideoQuality.Auto
internal val VideoQuality.lines: Int get() = if (this == VideoQuality.Auto) 0 else maxHeight
/** Where a chosen quality is kept: Wi-Fi and mobile data apart, and Shorts apart from videos. */
internal fun qualityPick(metered: Boolean, short: Boolean): WatchPick = if (short) { if (metered) WatchPick.ShortsMobile else WatchPick.ShortsWifi } else if (metered) WatchPick.QualityMobile else WatchPick.QualityWifi

/** 200 as "2×", 150 as "1.5×". */
internal fun speedWords(hundredths: Int): String = (hundredths / 100f).toString().removeSuffix(".0") + "×"

/** Every choice of Watch's settings, read at once by whatever shows it. */
@Stable internal class WatchChoices(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("watch", Context.MODE_PRIVATE)
    private var changed by mutableIntStateOf(0)
    fun on(which: WatchSwitch): Boolean { changed; return prefs.getBoolean(which.key, which.first) }
    fun set(which: WatchSwitch, on: Boolean) { prefs.edit().putBoolean(which.key, on).apply(); changed++ }
    fun pick(which: WatchPick): Int { changed; return prefs.getInt(which.key, which.first).takeIf { it in which.answers } ?: which.first }
    fun set(which: WatchPick, answer: Int) { prefs.edit().putInt(which.key, answer).apply(); changed++ }
    /** How many videos were begun today. A new day starts from nothing. */
    fun opened(day: Long = LocalDate.now().toEpochDay()): Int { changed; return if (prefs.getLong("opened_day", 0) == day) prefs.getInt("opened", 0) else 0 }
    fun open(day: Long = LocalDate.now().toEpochDay()) { prefs.edit().putInt("opened", opened(day) + 1).putLong("opened_day", day).apply(); changed++ }
    /** Every setting as it was at first; subjects, searches and what is hidden are no settings. */
    fun reset() { prefs.edit().apply { WatchSwitch.entries.forEach { remove(it.key) }; WatchPick.entries.forEach { remove(it.key) }; PartKind.entries.forEach { remove("part_${it.key}") }; remove("kept_speed"); remove("skip_alone") }.apply(); changed++ }
    /** The speed picked last, for when it is kept. */
    var keptSpeed: Float get() = prefs.getFloat("kept_speed", 0f); set(value) { prefs.edit().putFloat("kept_speed", value).apply() }
    fun speedFor(music: Boolean): Float = if (music && on(WatchSwitch.MusicNormal)) 1f else keptSpeed.takeIf { it > 0f && on(WatchSwitch.KeepsSpeed) } ?: (pick(WatchPick.Speed) / 100f)
    /** Channels nothing is skipped on: their addresses and names. */
    val alone: Map<String, String> get() { changed; return prefs.getStringSet("skip_alone", null).orEmpty().associate { it.substringBefore('\n') to it.substringAfter('\n') } }
    fun leaveAlone(id: String, name: String?) { val now = alone.toMutableMap(); if (name == null) now.remove(id) else now[id] = name; prefs.edit().putStringSet("skip_alone", now.mapTo(HashSet()) { "${it.key}\n${it.value}" }).apply(); changed++ }
    /** Rises with every change, for lists that are worked out from the settings. */
    val revision get() = changed
    fun shortsIn(where: WatchIn): Boolean = on(WatchSwitch.ShowShorts) && !when (where) { WatchIn.Home -> on(WatchSwitch.ShortsNotHome); WatchIn.Subs -> on(WatchSwitch.ShortsNotSubs); WatchIn.Search -> on(WatchSwitch.ShortsNotSearch)
        WatchIn.Channel -> on(WatchSwitch.ShortsNotChannels); WatchIn.History -> on(WatchSwitch.ShortsNotHistory); WatchIn.Next -> false }
    /** What is hidden in [where]. Lengths and views count only where YouTube chooses: someone who searches or opens a channel sees all of it. */
    fun sieve(where: WatchIn): WatchSieve { val offered = where == WatchIn.Home || where == WatchIn.Subs || where == WatchIn.Next
        return WatchSieve(on(WatchSwitch.HideLive), on(WatchSwitch.HideMembers), on(WatchSwitch.HideMixes), !shortsIn(where), if (offered) pick(WatchPick.Shorter) else 0, if (offered) pick(WatchPick.Longer) else 0, if (offered) pick(WatchPick.Fewer) else 0) }
    fun way(kind: PartKind): PartWay { changed; return prefs.getString("part_${kind.key}", null).let { kept -> PartWay.entries.firstOrNull { it.name == kept } ?: kind.first } }
    fun set(kind: PartKind, way: PartWay) { prefs.edit().putString("part_${kind.key}", way.name).apply(); changed++ }
}

private val PartWay.words: Int get() = when (this) { PartWay.Always -> R.string.watch_way_always; PartWay.Once -> R.string.watch_way_once; PartWay.Button -> R.string.watch_way_button; PartWay.Bar -> R.string.watch_way_bar; PartWay.Leave -> R.string.watch_way_leave }

@Composable internal fun WatchSettingsScreen(model: WatchModel, nav: WatchNav, padding: PaddingValues) {
    val choices = model.choices; var asked by remember { mutableStateOf<PartKind?>(null) }; var picking by remember { mutableStateOf<WatchPick?>(null) }; var sure by remember { mutableStateOf<Int?>(null) }; var spared by remember { mutableStateOf(false) }; val context = LocalContext.current
    val hidden = model.kept(emptySet()) { hidden(model.owner) }
    WatchGround(null) { LazyColumn(Modifier.fillMaxSize().testTag("watch_settings"), contentPadding = padding) {
        item("top") { WatchTop(string(R.string.settings), "watch_settings_title", nav::back) }
        WatchGroup.entries.forEach { group ->
            item(group.name) { WatchHeading(string(group.label), "watch_set:${group.name}")
                Card { if (group == WatchGroup.Words) Turn(string(R.string.watch_set_words), null, PlaybackModes.captions, true, "watch_set:words") { PlaybackModes.captions = it }
                    WatchSwitch.entries.filter { it.group == group }.forEach { which -> val usable = which.needs?.let(choices::on) != false; Turn(string(which.label), which.help?.let { string(it) }, choices.on(which), usable, "watch_set:${which.key}") { choices.set(which, it) } }
                    WatchPick.entries.filter { it.group == group }.forEach { which -> val usable = which.needs?.let(choices::on) != false; Answer(string(which.label), which.words(choices.pick(which)), usable, "watch_pick:${which.key}") { picking = which } }
                    if (group == WatchGroup.Downloads) { var free by remember { mutableStateOf(KeepStore.wifiOnly(context)) }; Turn(string(R.string.watch_set_wifi), null, free, true, "watch_set:keep_wifi") { free = it; KeepStore.wifiOnly(context, it); if (!it) Keeping.resume(context) }; Answer(string(R.string.watch_your_downloads), "", true, "watch_set_kept") { nav.open(WatchRoute.Server("kept")) } }
                    if (group == WatchGroup.Sides) LocalIntro.current?.let { play -> val other = LocalOtherSide.current; Answer(string(R.string.watch_set_intro), "", true, "watch_set_intro") { play { other?.straight() } } }
                    if (group == WatchGroup.Skipping && choices.alone.isNotEmpty()) Answer(string(R.string.watch_set_alone), "${choices.alone.size}", true, "watch_set_alone") { spared = true }
                    if (group == WatchGroup.Advanced) Answer(string(R.string.watch_set_reset), "", true, "watch_set_reset") { sure = R.string.watch_set_reset }
                    if (group == WatchGroup.Hide && hidden.isNotEmpty()) Answer(string(R.string.watch_set_unhide), "${hidden.size}", true, "watch_unhide") { sure = R.string.watch_set_unhide }
                    if (group == WatchGroup.Privacy) { Answer(string(R.string.watch_clear_history), "", true, "watch_set_clear_history") { sure = R.string.watch_clear_history }; Answer(string(R.string.watch_clear_searches), "", true, "watch_set_clear_searches") { sure = R.string.watch_clear_searches } } } }
            if (group == WatchGroup.Skipping && choices.on(WatchSwitch.Parts)) item("parts") { WatchHeading(string(R.string.watch_set_each_part), "watch_set_each_part")
                Card { PartKind.entries.forEach { kind -> Row(Modifier.fillMaxWidth().heightIn(min = WatchLook.setRow).clickable(role = Role.Button) { uiHaptic(); asked = kind }.padding(horizontal = WatchLook.edge, vertical = WatchLook.badgeRise).testTag("watch_part:${kind.key}"), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(WatchLook.badgeEdge)) {
                    Box(Modifier.size(WatchLook.badgeEdge).clip(CircleShape).background(kind.color)); Text(string(kind.label), color = White, style = WatchLook.name, modifier = Modifier.weight(1f)); Text(string(choices.way(kind).words), color = WatchLook.accent, style = WatchLook.small) } } } }
        }
    } }
    picking?.let { which -> GlassSheet({ picking = null }) {
        Text(string(which.label), color = White, style = WatchLook.page, modifier = Modifier.padding(horizontal = WatchLook.card).padding(bottom = WatchLook.badgeEdge))
        which.answers.forEach { answer -> WatchMenuRow(null, which.words(answer), "watch_answer:$answer", if (choices.pick(which) == answer) "✓" else "") { choices.set(which, answer); picking = null } }
        Box(Modifier.size(WatchLook.gap)) } }
    if (spared) GlassSheet({ spared = false }) {
        Text(string(R.string.watch_set_alone_help), color = White, style = WatchLook.body, modifier = Modifier.padding(horizontal = WatchLook.card, vertical = WatchLook.gap))
        choices.alone.toList().sortedBy { it.second.lowercase() }.forEach { (id, name) -> WatchMenuRow(Icons.Rounded.Close, name, "watch_alone:$id") { choices.leaveAlone(id, null); if (choices.alone.isEmpty()) spared = false } }
        Box(Modifier.size(WatchLook.gap)) }
    sure?.let { what -> GlassSheet({ sure = null }) {
        Text(string(if (what == R.string.watch_clear_history) R.string.watch_clear_history_ask else if (what == R.string.watch_clear_searches) R.string.watch_clear_searches_ask else if (what == R.string.watch_set_reset) R.string.watch_set_reset_ask else R.string.watch_set_unhide_ask), color = White, style = WatchLook.body, modifier = Modifier.padding(horizontal = WatchLook.card, vertical = WatchLook.gap))
        WatchMenuRow(Icons.Rounded.Check, string(what), "watch_sure") { when (what) { R.string.watch_clear_history -> model.change { clear(model.owner) }; R.string.watch_clear_searches -> keepWords(context, emptyList()); R.string.watch_set_reset -> choices.reset(); else -> model.change { unhide(model.owner) } }; sure = null }
        Box(Modifier.size(WatchLook.gap)) } }
    asked?.let { kind -> GlassSheet({ asked = null }) {
        Text(string(kind.label), color = White, style = WatchLook.page, modifier = Modifier.padding(horizontal = WatchLook.card).padding(bottom = WatchLook.badgeEdge))
        val ways = if (kind == PartKind.Best) listOf(PartWay.Button, PartWay.Bar, PartWay.Leave) else PartWay.entries
        ways.forEach { way -> Row(Modifier.fillMaxWidth().heightIn(min = WatchLook.menuRow).clickable(role = Role.RadioButton) { uiHaptic(HapticCue.Selection); choices.set(kind, way); asked = null }.padding(horizontal = WatchLook.card).testTag("watch_way:${way.name}"), verticalAlignment = Alignment.CenterVertically) {
            Text(string(way.words), color = White, style = WatchLook.name, modifier = Modifier.weight(1f)); if (choices.way(kind) == way) Icon(Icons.Rounded.Check, null, tint = WatchLook.accent) } }
    } }
}

@Composable private fun Card(content: @Composable ColumnScope.() -> Unit) = Column(Modifier.fillMaxWidth().padding(horizontal = WatchLook.edge).padding(bottom = WatchLook.badgeEdge).clip(RoundedCornerShape(WatchLook.cardCorner)).background(WatchLook.soft), content = content)
@Composable private fun Turn(label: String, help: String?, on: Boolean, usable: Boolean, tag: String, onChange: (Boolean) -> Unit) = Row(Modifier.fillMaxWidth().heightIn(min = WatchLook.setRow).alpha(if (usable) 1f else .38f)
    .toggleable(on, enabled = usable, role = Role.Switch) { uiHaptic(if (it) HapticCue.ToggleOn else HapticCue.ToggleOff); onChange(it) }.semantics(mergeDescendants = true) {}.padding(horizontal = WatchLook.edge, vertical = WatchLook.badgeRise).testTag(tag), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(WatchLook.badgeEdge)) {
    Column(Modifier.weight(1f)) { Text(label, color = White, style = WatchLook.name); if (help != null) Text(help, color = WatchLook.dim, style = WatchLook.small) }
    GlassSwitch(on, color = WatchLook.accent)
}
@Composable private fun Answer(label: String, value: String, usable: Boolean, tag: String, onOpen: () -> Unit) = Row(Modifier.fillMaxWidth().heightIn(min = WatchLook.setRow).alpha(if (usable) 1f else .38f).clickable(usable, role = Role.Button) { uiHaptic(); onOpen() }
    .padding(horizontal = WatchLook.edge, vertical = WatchLook.badgeRise).testTag(tag), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(WatchLook.badgeEdge)) {
    Text(label, color = White, style = WatchLook.name, modifier = Modifier.weight(1f)); if (value.isNotEmpty()) Text(value, color = WatchLook.accent, style = WatchLook.small)
}
