package com.musicglass.personal.watch

import java.time.format.FormatStyle
import java.time.format.DateTimeFormatter
import java.time.LocalTime
import java.time.LocalDateTime
import com.musicglass.personal.SettingSpec
import com.musicglass.personal.Looks
import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import com.musicglass.personal.R
import com.musicglass.personal.StreamWishes
import com.musicglass.personal.VideoQuality
import com.musicglass.personal.DEFAULT_BT_RESUME
import com.musicglass.personal.DEFAULT_WATCH_MUTE
import com.musicglass.personal.WATCH_BT_KEY
import com.musicglass.personal.WATCH_MUTE_KEY
import com.musicglass.personal.quantity
import com.musicglass.personal.string
import java.time.LocalDate
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import androidx.compose.runtime.mutableFloatStateOf

/** The parts of the settings page (docs/watch-settings-1.0.md). A setting is here once what it changes is here. */
internal enum class WatchGroup(val label: Int) { Look(R.string.watch_set_look), Skipping(R.string.watch_set_skipping), Playback(R.string.watch_set_playback), Sound(R.string.watch_part_sound), Gestures(R.string.watch_set_gestures), Home(R.string.watch_set_home), Hide(R.string.watch_set_hide), Shorts(R.string.watch_shorts), Words(R.string.fs_captions),
    Comments(R.string.watch_set_comments_chat), Likes(R.string.watch_set_likes), Downloads(R.string.watch_downloads), Rest(R.string.watch_set_rest), Kids(R.string.watch_set_kids), Ease(R.string.watch_set_ease), Privacy(R.string.watch_set_privacy), Sides(R.string.watch_set_sides), Advanced(R.string.watch_set_advanced) }

/** A setting of the settings page. */
internal sealed interface WatchSetting { val key: String; val group: WatchGroup; val label: Int; val help: Int?; val needs: WatchSwitch? }
/** Settings that belong together, under a heading of their own; the first ones of a page need none. */
internal class SettingPart(val label: Int?, vararg val rows: WatchSetting)
/** The pages, in the order the owner approved on 22 December; Look, Sound and Rest came between them on 25 December (docs/watch-settings-1.0.md). */
internal val WatchGroup.parts: List<SettingPart> get() = LAYOUT.getValue(this)
private val LAYOUT: Map<WatchGroup, List<SettingPart>> by lazy { mapOf(
    WatchGroup.Look to listOf(SettingPart(R.string.accent_colour, WatchMore.Same, WatchMore.Accent), SettingPart(R.string.icon_style, WatchMore.Icon), SettingPart(R.string.watch_part_buttons, WatchMore.Order, WatchSwitch.TwoPanes), SettingPart(R.string.watch_part_both, WatchMore.Buzzes, WatchMore.LessMotion, WatchMore.Calm, WatchMore.Effects, WatchMore.Contrast, WatchMore.Folds)),
    WatchGroup.Skipping to listOf(SettingPart(null, WatchSwitch.Parts), SettingPart(R.string.watch_part_behaves, WatchSwitch.PartsTold, WatchSwitch.PartsBrief, WatchSwitch.PartsLength, WatchSwitch.PartsKept, WatchPick.ShortParts, WatchSwitch.PartsCounted)),
    WatchGroup.Playback to listOf(SettingPart(R.string.watch_part_picture, WatchPick.QualityWifi, WatchPick.QualityMobile, WatchSwitch.Saver, WatchSwitch.KeepsQuality, WatchSwitch.Sharp, WatchSwitch.Hdr, WatchSwitch.Glow), SettingPart(R.string.watch_side_speed, WatchPick.Speed, WatchSwitch.KeepsSpeed, WatchPick.Fast, WatchSwitch.MusicNormal),
        SettingPart(R.string.watch_part_next, WatchSwitch.Autoplay, WatchPick.NextWait, WatchSwitch.ListsGoOn, WatchSwitch.RepeatAll, WatchSwitch.Ends), SettingPart(R.string.watch_part_place, WatchSwitch.PlaceKept, WatchSwitch.MostSeen, WatchSwitch.JumpsAhead), SettingPart(R.string.watch_part_leaving, WatchSwitch.Floats, WatchSwitch.GoesOn), SettingPart(R.string.watch_part_spares, WatchPick.Battery, WatchPick.DataMost, WatchMore.Data)),
    WatchGroup.Sound to listOf(SettingPart(null, WatchSwitch.Original, WatchSwitch.Described, WatchSwitch.Evens, WatchSwitch.NoSilence, WatchPick.Late), SettingPart(R.string.watch_part_stops, WatchSwitch.MutePauses, WatchSwitch.BluetoothOn), SettingPart(R.string.watch_part_both, WatchMore.SoundWifi, WatchMore.SoundMobile, WatchMore.Equalizer, WatchMore.SoundEffects)),
    WatchGroup.Gestures to listOf(SettingPart(R.string.watch_part_sliding, WatchPick.SlideLeft, WatchPick.SlideRight, WatchPick.SlideFar, WatchSwitch.AutoLight, WatchSwitch.KeepLight, WatchSwitch.Louder, WatchSwitch.Across), SettingPart(R.string.watch_part_swiping, WatchSwitch.UpOpens, WatchSwitch.PullOpens, WatchSwitch.TurnOpens, WatchSwitch.DownLeaves),
        SettingPart(R.string.watch_part_tapping, WatchPick.DoubleTap, WatchSwitch.HoldsFast, WatchSwitch.UndoSeek, WatchPick.Controls, WatchSwitch.Pinch, WatchSwitch.Fills, WatchSwitch.Felt)),
    WatchGroup.Home to listOf(SettingPart(R.string.home, WatchPick.Previews, WatchSwitch.Continue, WatchSwitch.ContinueFirst, WatchSwitch.HomeNews, WatchSwitch.HomeRows), SettingPart(R.string.watch_part_lists, WatchSwitch.Places, WatchSwitch.DimSeen, WatchSwitch.PostsAmong), SettingPart(R.string.watch_part_channels, WatchSwitch.ChannelVideos, WatchSwitch.News, WatchPick.Digest), SettingPart(R.string.watch_part_seeking, WatchSwitch.Suggestions, WatchSwitch.FoundOnPhone)),
    WatchGroup.Hide to listOf(SettingPart(R.string.watch_part_never, WatchSwitch.HideLive, WatchSwitch.HideMembers, WatchSwitch.HideMixes, WatchSwitch.HideMade), SettingPart(R.string.watch_part_too, WatchPick.Shorter, WatchPick.Longer, WatchPick.Fewer), SettingPart(R.string.watch_comments, WatchSwitch.WordsInTalk)),
    WatchGroup.Shorts to listOf(SettingPart(null, WatchSwitch.ShowShorts, WatchSwitch.ShortsNotHome, WatchSwitch.ShortsNotSubs, WatchSwitch.ShortsNotSearch, WatchSwitch.ShortsNotChannels, WatchSwitch.ShortsNotHistory),
        SettingPart(R.string.watch_part_watching, WatchSwitch.ShortsDouble, WatchSwitch.ShortsGoOn, WatchSwitch.ShortsDark, WatchSwitch.ShortsSpeed, WatchPick.ShortsWifi, WatchPick.ShortsMobile), SettingPart(R.string.watch_part_screen, WatchSwitch.ShortsNoSubscribe, WatchSwitch.ShortsNumbers), SettingPart(R.string.watch_part_break, WatchPick.ShortsDay)),
    WatchGroup.Words to listOf(SettingPart(null, WatchSwitch.WordsQuiet, WatchSwitch.WordsTap, WatchSwitch.Lyrics, WatchPick.WordsLanguage, WatchPick.WordsAuto, WatchPick.WordsSecond), SettingPart(R.string.watch_part_look, WatchPick.WordsSize, WatchPick.WordsBehind, WatchPick.WordsColour, WatchSwitch.WordsWhole, WatchSwitch.WordsFloat)),
    WatchGroup.Comments to listOf(SettingPart(R.string.watch_comments, WatchSwitch.Comments, WatchSwitch.CommentsBrief, WatchSwitch.CommentsTimed, WatchSwitch.TalkMarks), SettingPart(R.string.watch_part_chat, WatchSwitch.ChatAll, WatchSwitch.ChatAuto, WatchSwitch.ChatReactions)),
    WatchGroup.Likes to listOf(SettingPart(R.string.watch_part_dislikes, WatchSwitch.Dislikes, WatchSwitch.DislikesPart, WatchSwitch.LikesGuessed), SettingPart(R.string.watch_part_calmer, WatchSwitch.ViewerTitles, WatchSwitch.RealPictures, WatchSwitch.Calm)),
    // What Watch keeps in its caches belongs here, as a part of its own after this one.
    WatchGroup.Downloads to listOf(SettingPart(null, WatchPick.KeepQuality, WatchSwitch.LaterKept, WatchSwitch.KeepCounts), SettingPart(R.string.watch_part_when, WatchSwitch.KeepCharging, WatchSwitch.KeepHours, WatchPick.KeepFrom, WatchPick.KeepTo), SettingPart(R.string.watch_part_gone, WatchSwitch.KeepUntilSeen, WatchPick.KeepDays)),
    // A switch for news of uploads belongs here, as a part of its own at the end.
    WatchGroup.Rest to listOf(SettingPart(null, WatchMore.Watched, WatchMore.Stats, WatchMore.Year, WatchMore.Focus), SettingPart(R.string.watch_part_break, WatchPick.Rest, WatchPick.Break), SettingPart(R.string.watch_part_bed, WatchSwitch.Bed, WatchPick.BedFrom, WatchPick.BedTo, WatchSwitch.BedWaits)),
    WatchGroup.Kids to listOf(SettingPart(R.string.watch_part_kids_rules, WatchPick.KidsTime, WatchSwitch.KidsPinned)),
    WatchGroup.Ease to listOf(SettingPart(null, WatchSwitch.Simple, WatchPick.Size), SettingPart(R.string.watch_part_colours, WatchSwitch.PartsApart, WatchPick.Sight), SettingPart(R.string.watch_part_spoken, WatchSwitch.Aloud), SettingPart(R.string.watch_part_both, WatchMore.Solid, WatchMore.Still)),
    WatchGroup.Privacy to listOf(SettingPart(null, WatchPick.Lock), SettingPart(R.string.history, WatchSwitch.Private, WatchSwitch.PauseHistory, WatchPick.KeepHistory), SettingPart(R.string.watch_part_links, WatchSwitch.Straight, WatchSwitch.Links)),
    WatchGroup.Sides to listOf(SettingPart(R.string.watch_part_opening, WatchPick.Start, WatchPick.Show, WatchSwitch.SecondIcon), SettingPart(R.string.watch_part_switching, WatchSwitch.OneTap, WatchSwitch.Meteors, WatchSwitch.MeteorsBrief)),
    WatchGroup.Advanced to listOf(SettingPart(R.string.watch_part_wont, WatchPick.Client, WatchPick.Codec, WatchPick.Ahead), SettingPart(null, WatchSwitch.Facts))) }

/** Watch's switches, with what they are until the user says otherwise. */
internal enum class WatchSwitch(override val key: String, override val group: WatchGroup, override val label: Int, val first: Boolean, override val help: Int? = null, override val needs: WatchSwitch? = null) : WatchSetting {
    Parts("skipping", WatchGroup.Skipping, R.string.watch_set_parts, true, R.string.watch_set_parts_help),
    PartsTold("skip_told", WatchGroup.Skipping, R.string.watch_set_told, true, R.string.watch_set_told_help, Parts),
    PartsBrief("skip_brief", WatchGroup.Skipping, R.string.watch_set_brief, true, R.string.watch_set_brief_help, Parts),
    PartsLength("skip_length", WatchGroup.Skipping, R.string.watch_set_length, false, needs = Parts),
    PartsKept("skip_kept", WatchGroup.Skipping, R.string.watch_set_parts_kept, true, R.string.watch_set_parts_kept_help, Parts),
    PartsCounted("skip_counted", WatchGroup.Skipping, R.string.watch_set_parts_counted, true, R.string.watch_set_parts_counted_help, Parts),
    KeepsQuality("keeps_quality", WatchGroup.Playback, R.string.watch_set_keeps_quality, true, R.string.watch_set_keeps_quality_help),
    Saver("saver", WatchGroup.Playback, R.string.watch_set_saver, false, R.string.watch_set_saver_help),
    KeepsSpeed("keeps_speed", WatchGroup.Playback, R.string.watch_set_keeps_speed, false, R.string.watch_set_keeps_speed_help),
    Sharp("sharp", WatchGroup.Playback, R.string.watch_set_sharp, true, R.string.watch_set_sharp_help),
    Hdr("hdr", WatchGroup.Playback, R.string.watch_set_hdr, true),
    TwoPanes("two_panes", WatchGroup.Look, R.string.watch_set_two, true, R.string.watch_set_two_help),
    Simple("simple", WatchGroup.Ease, R.string.watch_set_simple, false, R.string.watch_set_simple_help),
    PartsApart("parts_apart", WatchGroup.Ease, R.string.watch_set_parts_apart, false, R.string.watch_set_parts_apart_help),
    Aloud("aloud", WatchGroup.Ease, R.string.watch_set_aloud, true, R.string.watch_set_aloud_help),
    KidsPinned("kids_pinned", WatchGroup.Kids, R.string.watch_set_kids_pinned, false, R.string.watch_set_kids_pinned_help),
    Glow("glow", WatchGroup.Playback, R.string.watch_set_glow, true, R.string.watch_set_glow_help),
    Original("original", WatchGroup.Sound, R.string.watch_set_original, true, R.string.watch_set_original_help),
    Evens("evens", WatchGroup.Sound, R.string.watch_set_evens, true),
    MusicNormal("music_normal", WatchGroup.Playback, R.string.watch_set_music_normal, false, R.string.watch_set_music_normal_help),
    NoSilence("no_silence", WatchGroup.Sound, R.string.watch_set_no_silence, false),
    /** The two that the player itself reads ([com.musicglass.personal.RouteWatch]). */
    MutePauses(WATCH_MUTE_KEY, WatchGroup.Sound, R.string.watch_set_mute_pauses, DEFAULT_WATCH_MUTE, R.string.watch_set_mute_pauses_help),
    BluetoothOn(WATCH_BT_KEY, WatchGroup.Sound, R.string.watch_set_bluetooth_on, DEFAULT_BT_RESUME, R.string.watch_set_bluetooth_on_help),
    PlaceKept("place_kept", WatchGroup.Playback, R.string.watch_set_place_kept, true, R.string.watch_set_place_kept_help),
    MostSeen("most_seen", WatchGroup.Playback, R.string.watch_set_most_seen, true, R.string.watch_set_most_seen_help),
    JumpsAhead("jumps_ahead", WatchGroup.Playback, R.string.watch_set_jumps_ahead, true, R.string.watch_set_jumps_ahead_help),
    RepeatAll("repeat_all", WatchGroup.Playback, R.string.watch_set_repeat_all, false),
    Autoplay("autoplay", WatchGroup.Playback, R.string.watch_set_autoplay, false, R.string.watch_set_autoplay_help),
    WordsQuiet("words_quiet", WatchGroup.Words, R.string.watch_set_words_quiet, false),
    /** Another key than any Listen has: it is for videos alone. */
    Described("described", WatchGroup.Sound, R.string.watch_set_described, false, R.string.watch_set_described_help),
    UndoSeek("undo_seek", WatchGroup.Gestures, R.string.watch_set_undo_seek, true, R.string.watch_set_undo_seek_help),
    Lyrics("lyrics", WatchGroup.Words, R.string.watch_set_lyrics, true, R.string.watch_set_lyrics_help),
    WordsWhole("words_whole", WatchGroup.Words, R.string.watch_set_words_whole, false, R.string.watch_set_words_whole_help),
    WordsTap("words_tap", WatchGroup.Words, R.string.watch_set_words_tap, true, R.string.watch_set_words_tap_help),
    WordsFloat("words_float", WatchGroup.Words, R.string.watch_set_words_float, true),
    KeepCounts("keep_counts", WatchGroup.Downloads, R.string.watch_set_keep_counts, false, R.string.watch_set_keep_counts_help),
    /** What lies over the end of a video, and its cards. */
    Ends("end_screens", WatchGroup.Playback, R.string.watch_set_ends, true, R.string.watch_set_ends_help),
    LaterKept("later_kept_on", WatchGroup.Downloads, R.string.watch_set_later_kept, false, R.string.watch_set_later_kept_help),
    WordsInTalk("words_in_talk", WatchGroup.Hide, R.string.watch_set_words_in_talk, true, R.string.watch_set_words_in_talk_help),
    KeepCharging("keep_charging", WatchGroup.Downloads, R.string.watch_set_keep_charging, false, R.string.watch_set_keep_charging_help),
    KeepHours("keep_hours", WatchGroup.Downloads, R.string.watch_set_keep_hours, false, R.string.watch_set_keep_hours_help),
    KeepUntilSeen("keep_until_seen", WatchGroup.Downloads, R.string.watch_set_until_seen, false, R.string.watch_set_until_seen_help),
    ListsGoOn("lists_go_on", WatchGroup.Playback, R.string.watch_set_lists_go_on, true, R.string.watch_set_lists_go_on_help),
    Floats("floats", WatchGroup.Playback, R.string.watch_set_floats, true, R.string.watch_set_floats_help),
    GoesOn("goes_on", WatchGroup.Playback, R.string.watch_set_goes_on, true, R.string.watch_set_goes_on_help),
    AutoLight("auto_light", WatchGroup.Gestures, R.string.watch_set_auto_light, true),
    KeepLight("keep_light", WatchGroup.Gestures, R.string.watch_set_keep_light, true, R.string.watch_set_keep_light_help),
    Louder("louder", WatchGroup.Gestures, R.string.watch_set_louder, true, R.string.watch_set_louder_help),
    Across("across", WatchGroup.Gestures, R.string.watch_set_across, true),
    UpOpens("up_opens", WatchGroup.Gestures, R.string.watch_set_up_opens, true),
    PullOpens("pull_opens", WatchGroup.Gestures, R.string.watch_set_pull_opens, true, R.string.watch_set_pull_opens_help),
    TurnOpens("turn_opens", WatchGroup.Gestures, R.string.watch_set_turn_opens, true, R.string.watch_set_turn_opens_help),
    HoldsFast("holds_fast", WatchGroup.Gestures, R.string.watch_set_holds_fast, true, R.string.watch_set_holds_fast_help),
    DownLeaves("down_leaves", WatchGroup.Gestures, R.string.watch_set_down_leaves, true),
    Pinch("pinch", WatchGroup.Gestures, R.string.watch_set_pinch, true),
    // Another key than the first test builds had: what was switched on there no longer counts, videos open fitted (owner, 24 December).
    Fills("fills_open", WatchGroup.Gestures, R.string.watch_set_fills, false, R.string.watch_set_fills_help, Pinch),
    Felt("felt", WatchGroup.Gestures, R.string.watch_set_felt, true),
    Continue("continue", WatchGroup.Home, R.string.watch_continue, true, R.string.watch_set_continue_help),
    ContinueFirst("continue_first", WatchGroup.Home, R.string.watch_set_continue_first, false, needs = Continue),
    HomeNews("home_news", WatchGroup.Home, R.string.watch_home_news, true, R.string.watch_set_home_news_help),
    HomeRows("home_rows", WatchGroup.Home, R.string.watch_set_home_rows, true, R.string.watch_set_home_rows_help),
    Places("places", WatchGroup.Home, R.string.watch_set_places, true, R.string.watch_set_places_help),
    DimSeen("dim_seen", WatchGroup.Home, R.string.watch_set_dim_seen, false),
    PostsAmong("posts_among", WatchGroup.Home, R.string.watch_set_posts_among, true, R.string.watch_set_posts_among_help),
    FoundOnPhone("found_on_phone", WatchGroup.Home, R.string.watch_set_found_here, true, R.string.watch_set_found_here_help),
    ChannelVideos("channel_videos", WatchGroup.Home, R.string.watch_set_channel_videos, false, R.string.watch_set_channel_videos_help),
    Suggestions("suggestions", WatchGroup.Home, R.string.watch_set_suggestions, true, R.string.watch_set_suggestions_help),
    News("news", WatchGroup.Home, R.string.watch_set_news, true, R.string.watch_set_news_help),
    HideLive("hide_live", WatchGroup.Hide, R.string.watch_set_hide_live, false),
    HideMembers("hide_members", WatchGroup.Hide, R.string.watch_set_hide_members, false),
    HideMixes("hide_mixes", WatchGroup.Hide, R.string.watch_set_hide_mixes, false),
    HideMade("hide_made", WatchGroup.Hide, R.string.watch_set_hide_made, false, R.string.watch_set_hide_made_help),
    ShowShorts("shorts", WatchGroup.Shorts, R.string.watch_set_shorts, true, R.string.watch_set_shorts_help),
    ShortsNotHome("shorts_not_home", WatchGroup.Shorts, R.string.watch_set_shorts_not_home, false, needs = ShowShorts),
    ShortsNotSubs("shorts_not_subs", WatchGroup.Shorts, R.string.watch_set_shorts_not_subs, false, needs = ShowShorts),
    ShortsNotSearch("shorts_not_search", WatchGroup.Shorts, R.string.watch_set_shorts_not_search, false, needs = ShowShorts),
    ShortsNotChannels("shorts_not_channels", WatchGroup.Shorts, R.string.watch_set_shorts_not_channels, false, needs = ShowShorts),
    ShortsNotHistory("shorts_not_history", WatchGroup.Shorts, R.string.watch_set_shorts_not_history, false, needs = ShowShorts),
    ShortsGoOn("shorts_go_on", WatchGroup.Shorts, R.string.watch_set_shorts_go_on, false, R.string.watch_set_shorts_go_on_help, ShowShorts),
    ShortsDouble("shorts_double", WatchGroup.Shorts, R.string.watch_set_shorts_double, true, needs = ShowShorts),
    ShortsDark("shorts_dark", WatchGroup.Shorts, R.string.watch_set_shorts_dark, true, needs = ShowShorts),
    ShortsSpeed("shorts_speed", WatchGroup.Shorts, R.string.watch_set_keeps_speed, false, R.string.watch_set_shorts_speed_help, ShowShorts),
    ShortsNoSubscribe("shorts_no_subscribe", WatchGroup.Shorts, R.string.watch_set_shorts_no_subscribe, false, needs = ShowShorts),
    ShortsNumbers("shorts_numbers", WatchGroup.Shorts, R.string.watch_set_shorts_numbers, true, needs = ShowShorts),
    Comments("comments", WatchGroup.Comments, R.string.watch_set_comments, true),
    ChatAuto("chat_auto", WatchGroup.Comments, R.string.watch_set_chat_auto, true),
    ChatReactions("chat_reactions", WatchGroup.Comments, R.string.watch_set_chat_reactions, true, R.string.watch_set_chat_reactions_help),
    ChatAll("chat_all", WatchGroup.Comments, R.string.watch_set_chat_all, false),
    CommentsBrief("comments_brief", WatchGroup.Comments, R.string.watch_set_comments_brief, true, needs = Comments),
    CommentsTimed("comments_timed", WatchGroup.Comments, R.string.watch_set_comments_timed, false, R.string.watch_set_comments_timed_help, CommentsBrief),
    TalkMarks("talk_marks", WatchGroup.Comments, R.string.watch_set_talk_marks, true, R.string.watch_set_talk_marks_help, Comments),
    Dislikes("dislikes", WatchGroup.Likes, R.string.watch_set_dislikes, true, R.string.watch_set_dislikes_help),
    DislikesPart("dislikes_part", WatchGroup.Likes, R.string.watch_set_dislikes_part, false, needs = Dislikes),
    LikesGuessed("likes_guessed", WatchGroup.Likes, R.string.watch_set_likes_guessed, true, R.string.watch_set_likes_guessed_help, Dislikes),
    ViewerTitles("viewer_titles", WatchGroup.Likes, R.string.watch_set_viewer_titles, false, R.string.watch_set_viewer_titles_help),
    RealPictures("real_pictures", WatchGroup.Likes, R.string.watch_set_real_pictures, false, R.string.watch_set_real_pictures_help),
    Calm("calm_titles", WatchGroup.Likes, R.string.watch_set_calm, false),
    Bed("bed", WatchGroup.Rest, R.string.watch_set_bed, false, R.string.watch_set_bed_help),
    BedWaits("bed_waits", WatchGroup.Rest, R.string.watch_set_bed_waits, true, needs = Bed),
    Private("private", WatchGroup.Privacy, R.string.watch_set_private, false, R.string.watch_set_private_help),
    PauseHistory("pause_history", WatchGroup.Privacy, R.string.watch_set_pause_history, false),
    Straight("straight_links", WatchGroup.Privacy, R.string.watch_set_straight, true, R.string.watch_set_straight_help),
    Links("open_links", WatchGroup.Privacy, R.string.watch_set_links, true, R.string.watch_set_links_help),
    Facts("facts", WatchGroup.Advanced, R.string.watch_set_facts, false),
    SecondIcon("second_icon", WatchGroup.Sides, R.string.watch_set_icon, false, R.string.watch_set_icon_help),
    OneTap("one_tap", WatchGroup.Sides, R.string.side_one_tap, false, R.string.side_one_tap_help),
    Meteors("meteors", WatchGroup.Sides, R.string.watch_set_meteors, true, R.string.watch_set_meteors_help),
    MeteorsBrief("meteors_brief", WatchGroup.Sides, R.string.watch_set_meteors_brief, false, needs = Meteors),
}

/** What stands on Watch's pages but is kept elsewhere: the looks of both sides, and what Listen's settings hold for the whole app. They are drawn by hand. */
internal enum class WatchMore(override val key: String, override val group: WatchGroup, override val label: Int, override val help: Int? = null) : WatchSetting {
    Same("look_same", WatchGroup.Look, R.string.look_same, R.string.look_same_help), Accent("look_accent", WatchGroup.Look, R.string.accent_colour), Icon("look_icon", WatchGroup.Look, R.string.look_app_icon, R.string.look_app_icon_help),
    Buzzes("all_buzzes", WatchGroup.Look, R.string.haptic_feedback), LessMotion("all_less_motion", WatchGroup.Look, R.string.reduce_motion), Calm("all_calm", WatchGroup.Look, R.string.calm_transitions), Effects("all_effects", WatchGroup.Look, R.string.visual_effects),
    Contrast("all_contrast", WatchGroup.Look, R.string.high_contrast_controls), Folds("all_folds", WatchGroup.Look, R.string.collapse_bottom_bar),
    SoundWifi("sound_wifi", WatchGroup.Sound, R.string.watch_set_sound_wifi), SoundMobile("sound_mobile", WatchGroup.Sound, R.string.watch_set_sound_mobile), Equalizer("sound_equalizer", WatchGroup.Sound, R.string.equalizer, R.string.watch_set_equalizer_help), SoundEffects("sound_effects", WatchGroup.Sound, R.string.sound_effects, R.string.watch_set_effects_help),
    Order("buttons_order", WatchGroup.Look, R.string.watch_set_order, R.string.watch_set_order_help),
    Focus("focus", WatchGroup.Rest, R.string.watch_focus, R.string.watch_focus_help),
    Watched("time_watched", WatchGroup.Rest, R.string.watch_time_watched), Stats("stats", WatchGroup.Rest, R.string.watch_stats, R.string.watch_stats_help), Year("year", WatchGroup.Rest, R.string.watch_year, R.string.watch_year_help),
    Data("data_used", WatchGroup.Playback, R.string.watch_data, R.string.watch_data_help),
    /** The same two as in Look, where who needs them looks for them. */
    Solid("ease_contrast", WatchGroup.Ease, R.string.high_contrast_controls), Still("ease_less_motion", WatchGroup.Ease, R.string.reduce_motion);
    override val needs: WatchSwitch? get() = null
}

/** Watch's settings with more than two answers; 0 is "no limit" where that can be said. */
internal enum class WatchPick(override val key: String, override val group: WatchGroup, override val label: Int, val first: Int, val answers: List<Int>, override val needs: WatchSwitch? = null) : WatchSetting {
    ShortParts("skip_shortest", WatchGroup.Skipping, R.string.watch_set_short_parts, 0, listOf(0, 1, 2, 3, 5, 10, 20, 30), WatchSwitch.Parts),
    /** Lines of a new download; 0 is sound only and -1 asks each time. */
    KeepQuality("keep_quality", WatchGroup.Downloads, R.string.watch_set_keep_quality, -1, listOf(-1, 2160, 1080, 720, 480, 0)),
    KeepFrom("keep_from", WatchGroup.Downloads, R.string.watch_set_bed_from, 60, HALF_HOURS, WatchSwitch.KeepHours),
    KeepTo("keep_to", WatchGroup.Downloads, R.string.watch_set_bed_to, 6 * 60, HALF_HOURS, WatchSwitch.KeepHours),
    /** Days after a download was watched to its end; 0 keeps it. */
    KeepDays("keep_days", WatchGroup.Downloads, R.string.watch_set_keep_days, 0, listOf(0, 1, 3, 7, 14, 30)),
    Digest("digest", WatchGroup.Home, R.string.watch_set_digest, 0, listOf(0) + (6..23)),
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
    ShortsDay("shorts_day", WatchGroup.Shorts, R.string.watch_set_shorts_day, 0, listOf(0, 5, 10, 15, 30, 45, 60, 90, 120), WatchSwitch.ShowShorts),
    ShortsWifi("shorts_wifi", WatchGroup.Shorts, R.string.watch_set_quality_wifi, 1080, QUALITIES, WatchSwitch.ShowShorts),
    ShortsMobile("shorts_mobile", WatchGroup.Shorts, R.string.watch_set_quality_mobile, 1080, QUALITIES, WatchSwitch.ShowShorts),
    Speed("speed", WatchGroup.Playback, R.string.watch_set_speed, 100, listOf(50, 75, 100, 125, 150, 175, 200, 250, 300, 400, 600, 800)),
    Fast("fast", WatchGroup.Playback, R.string.watch_set_fast, 200, listOf(150, 200, 250, 300, 400, 600, 800)),
    /** Seconds away after which the finger is asked for again; 0 never asks, 1 each time. */
    Lock("lock", WatchGroup.Privacy, R.string.watch_set_lock, 0, listOf(0, 1, 60, 300, 900)),
    /** Minutes a day. */
    KidsTime("kids_time", WatchGroup.Kids, R.string.watch_set_kids_time, 60, listOf(0, 15, 30, 45, 60, 90, 120, 180)),
    /** Percent. */
    Size("size", WatchGroup.Ease, R.string.watch_set_size, 100, listOf(100, 115, 130, 150)),
    /** As [sightMatrix]. */
    Sight("sight", WatchGroup.Ease, R.string.watch_set_sight, 0, listOf(0, 1, 2, 3)),
    /** As [sparesBattery]. */
    Battery("battery", WatchGroup.Playback, R.string.watch_set_battery, 1, listOf(0, 1, 2, 3)),
    /** Megabytes of mobile data a day; 0 is as much as there is. */
    DataMost("data_most", WatchGroup.Playback, R.string.watch_set_data_most, 0, listOf(0, 200, 500, 1000, 2000, 5000)),
    /** Seconds the next video is told before it begins; 0 begins it at once. */
    NextWait("next_wait", WatchGroup.Playback, R.string.watch_set_next_wait, 8, listOf(0, 3, 5, 8, 15, 30), WatchSwitch.Autoplay),
    /** 0 always, 1 only on Wi-Fi, 2 never. */
    Previews("previews", WatchGroup.Home, R.string.watch_set_previews, 0, listOf(0, 1, 2)),
    /** Videos a day before Home goes; 0 is no limit. */
    Break("break", WatchGroup.Rest, R.string.watch_set_break, 0, listOf(0, 5, 10, 20)),
    /** Milliseconds, while the sound goes to Bluetooth. */
    Late("late", WatchGroup.Sound, R.string.watch_set_late, 0, (0..500 step 50).toList()),
    /** Numbers of [SIDES]. */
    SlideLeft("slide_left", WatchGroup.Gestures, R.string.watch_set_slide_left, 0, listOf(0, 1, 2, 3)),
    SlideRight("slide_right", WatchGroup.Gestures, R.string.watch_set_slide_right, 1, listOf(0, 1, 2, 3)),
    SlideFar("slide_far", WatchGroup.Gestures, R.string.watch_set_slide_far, 1, listOf(0, 1, 2)),
    Client("client", WatchGroup.Advanced, R.string.watch_set_client, 0, CLIENTS.indices.toList()),
    Codec("codec", WatchGroup.Advanced, R.string.watch_set_codec, 0, CODECS.indices.toList()),
    Ahead("ahead", WatchGroup.Advanced, R.string.watch_set_ahead, 0, listOf(0, 1)),
    DoubleTap("double_tap", WatchGroup.Gestures, R.string.watch_set_double_tap, 10, listOf(5, 10, 15, 20, 30)),
    /** Seconds; 0 until they are tapped away. */
    Controls("controls_stay", WatchGroup.Gestures, R.string.watch_set_controls, 3, listOf(2, 3, 5, 10, 0)),
    /** Minutes of watching; 0 is never. */
    Rest("rest_every", WatchGroup.Rest, R.string.watch_set_rest_every, 0, listOf(0, 15, 30, 45, 60, 90, 120, 180)),
    /** Minutes of the day. */
    BedFrom("bed_from", WatchGroup.Rest, R.string.watch_set_bed_from, 23 * 60, HALF_HOURS, WatchSwitch.Bed),
    BedTo("bed_to", WatchGroup.Rest, R.string.watch_set_bed_to, 5 * 60, HALF_HOURS, WatchSwitch.Bed),
    /** Months; 0 keeps it. */
    KeepHistory("keep_history", WatchGroup.Privacy, R.string.watch_set_keep_history, 0, listOf(0, 1, 3, 12)),
    Shorter("hide_shorter", WatchGroup.Hide, R.string.watch_set_shorter, 0, listOf(0, 60, 240, 600, 1200)),
    Longer("hide_longer", WatchGroup.Hide, R.string.watch_set_longer, 0, listOf(0, 1800, 3600, 10800)),
    Fewer("hide_fewer", WatchGroup.Hide, R.string.watch_set_fewer, 0, listOf(0, 1_000, 10_000, 100_000)),
    /** What an opened Riff shows: 0 where it was left, 1 Listen, 2 Watch, 3 asks. */
    Start("start_with", WatchGroup.Sides, R.string.watch_set_start, 0, listOf(0, 1, 2, 3)),
    /** 0 both sides, 1 only Listen, 2 only Watch. */
    Show("show_sides", WatchGroup.Sides, R.string.watch_set_show, 0, listOf(0, 1, 2));

    override val help: Int? get() = when (this) { Rest -> R.string.watch_set_rest_every_help; KeepHistory -> R.string.watch_set_keep_history_help; Break -> R.string.watch_set_break_help; Lock -> R.string.watch_set_lock_help; KidsTime -> R.string.watch_set_kids_time_help; Sight -> R.string.watch_set_sight_help; Battery -> R.string.watch_set_battery_help; DataMost -> R.string.watch_set_data_most_help; else -> null }
    fun words(answer: Int): String = when {
        this == Lock -> if (answer == 0) string(R.string.watch_off) else if (answer == 1) string(R.string.watch_lock_each) else string(R.string.watch_lock_after, quantity(R.plurals.watch_minutes, answer / 60))
        this == KidsTime -> if (answer == 0) string(R.string.watch_no_limit) else quantity(R.plurals.watch_minutes, answer)
        this == Size -> "$answer %"
        this == Sight -> string(listOf(R.string.watch_off, R.string.watch_sight_red, R.string.watch_sight_green, R.string.watch_sight_blue)[answer])
        this == Battery -> string(listOf(R.string.watch_words_never, R.string.watch_battery_low, R.string.watch_battery_long, R.string.watch_words_always)[answer])
        this == DataMost -> if (answer == 0) string(R.string.watch_no_limit) else if (answer < 1000) "$answer MB" else "${answer / 1000} GB"
        this == Show -> string(listOf(R.string.watch_show_both, R.string.watch_show_listen, R.string.watch_show_watch)[answer])
        this == Fast || this == Speed -> speedWords(answer)
        this == Previews -> string(listOf(R.string.watch_words_always, R.string.watch_only_wifi, R.string.watch_words_never)[answer])
        this == Late -> if (answer == 0) string(R.string.watch_off) else "$answer ms"
        this == SlideLeft || this == SlideRight -> string(listOf(R.string.watch_side_light, R.string.watch_side_volume, R.string.watch_side_speed, R.string.watch_words_nothing)[answer])
        this == SlideFar -> string(listOf(R.string.watch_far_little, R.string.watch_far_normal, R.string.watch_far_lot)[answer])
        this == Client -> string(listOf(R.string.watch_automatic, R.string.watch_client_tv, R.string.watch_client_web, R.string.watch_client_phone)[answer])
        this == Codec -> if (answer == 0) string(R.string.watch_automatic) else listOf("", "VP9", "AV1", "H.264")[answer]
        this == Ahead -> string(if (answer == 0) R.string.watch_far_normal else R.string.watch_ahead_more)
        this == Controls && answer == 0 -> string(R.string.watch_until_tapped)
        this == Rest -> if (answer == 0) string(R.string.watch_off) else quantity(R.plurals.watch_minutes, answer)
        this == BedFrom || this == BedTo || this == KeepFrom || this == KeepTo -> LocalTime.of(answer / 60, answer % 60).format(DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT))
        this == KeepDays -> if (answer == 0) string(R.string.watch_words_never) else quantity(R.plurals.watch_days_after, answer)
        this == KeepHistory -> if (answer == 0) string(R.string.watch_words_never) else quantity(R.plurals.watch_months, answer)
        this == Break -> if (answer == 0) string(R.string.watch_no_limit) else quantity(R.plurals.watch_videos, answer)
        answers === QUALITIES -> string(qualityOf(answer).labelRes)
        this == Digest -> if (answer == 0) string(R.string.watch_off) else java.time.LocalTime.of(answer, 0).format(java.time.format.DateTimeFormatter.ofLocalizedTime(java.time.format.FormatStyle.SHORT))
        this == WordsLanguage -> if (answer == 0) string(R.string.watch_words_phone) else languageName(WORD_LANGUAGES[answer])
        this == WordsSecond -> if (answer == 0) string(R.string.watch_off) else languageName(WORD_LANGUAGES[answer])
        this == WordsAuto -> string(listOf(R.string.watch_words_always, R.string.watch_words_alone, R.string.watch_words_never)[answer])
        this == WordsSize -> "$answer %"
        this == WordsBehind -> string(listOf(R.string.watch_words_box, R.string.watch_words_shadow, R.string.watch_words_nothing)[answer])
        this == WordsColour -> string(listOf(R.string.watch_words_white, R.string.watch_words_yellow, R.string.watch_words_green, R.string.watch_words_blue)[answer])
        this == KeepQuality -> when (answer) { -1 -> string(R.string.keep_as_last); 0 -> string(R.string.watch_sound_only); else -> "${answer}p" }
        this == Start -> string(when (answer) { 1 -> R.string.watch_side_listen; 2 -> R.string.watch_side_watch; 3 -> R.string.watch_start_ask; else -> R.string.watch_start_left })
        this == NextWait && answer == 0 -> string(R.string.watch_at_once)
        answer == 0 -> string(if (this == ShortParts) R.string.watch_none else R.string.watch_show_all)
        this == Fewer -> "%,d".format(answer)
        answer % 3600 == 0 -> quantity(R.plurals.watch_hours, answer / 3600)
        answer % 60 == 0 -> quantity(R.plurals.watch_minutes, answer / 60)
        else -> quantity(R.plurals.watch_seconds, answer)
    }
}
private const val SIMPLE_SIZE = 115
/** What stands under a video in simple mode. */
private val SIMPLE_BUTTONS = setOf(PlayerButton.Save, PlayerButton.Share, PlayerButton.Keep, PlayerButton.Options)
/** What Riff can connect as first, by the library's own names. */
internal val CLIENTS = listOf(null, "TVHTML5_SABR", "WEB_SABR", "ANDROID_VR_1_65_10")
internal val CODECS = listOf(null, "vp9", "av01", "avc1")
/** What the settings ask of a stream, on a phone whose chip cannot play [softly] and whose screen is [bright] or not. [saves]: mobile data is spared, with the smallest version of each size. */
internal fun WatchChoices.wishes(softly: Set<String>, bright: Boolean, language: String, saves: Boolean = false) = StreamWishes(CODECS[pick(WatchPick.Codec)], softly, bright && !saves && on(WatchSwitch.Hdr), saves || !on(WatchSwitch.Sharp), language.takeIf { !on(WatchSwitch.Original) }, CLIENTS[pick(WatchPick.Client)])
private val HALF_HOURS = (0 until 24 * 60 step 30).toList()
private val QUALITIES = listOf(0, 2160, 1440, 1080, 720, 480, 360)
internal fun qualityOf(lines: Int): VideoQuality = if (lines == 0) VideoQuality.Auto else VideoQuality.entries.firstOrNull { it != VideoQuality.Auto && it.maxHeight == lines } ?: VideoQuality.Auto
internal val VideoQuality.lines: Int get() = if (this == VideoQuality.Auto) 0 else maxHeight
/** Where a chosen quality is kept: Wi-Fi and mobile data apart, and Shorts apart from videos. */
internal fun qualityPick(metered: Boolean, short: Boolean): WatchPick = if (short) { if (metered) WatchPick.ShortsMobile else WatchPick.ShortsWifi } else if (metered) WatchPick.QualityMobile else WatchPick.QualityWifi

/** The most lines a video has while mobile data is spared. */
private const val SAVER_LINES = 480

/** 200 as "2×", 150 as "1.5×". */
internal fun speedWords(hundredths: Int): String = (hundredths / 100f).toString().removeSuffix(".0") + "×"

/** Every choice of Watch's settings, read at once by whatever shows it. */
@Stable internal class WatchChoices(context: Context) {
    private val app = context.applicationContext
    private val prefs = app.getSharedPreferences("watch", Context.MODE_PRIVATE)
    private var changed by mutableIntStateOf(0)
    /** Counted apart: beginning a video changes no answer, and nothing that shows one is to be made again for it. */
    private var begun by mutableIntStateOf(0)
    /** Until when only what is looked for is shown: 0 for not at all. Then nothing plays by itself and there are no Shorts. */
    var focusUntil: Long get() { changed; return prefs.getLong("focus_until", 0) } set(value) { prefs.edit().putLong("focus_until", value).apply(); changed++ }
    val focusing: Boolean get() = focusUntil > System.currentTimeMillis()
    /** Which of the user's Homes shows, by its id; empty for the usual one. */
    fun homeOf(owner: String): String { changed; return prefs.getString("home_of:$owner", null).orEmpty() }
    fun homeOf(owner: String, id: String) { prefs.edit().putString("home_of:$owner", id).apply(); changed++ }
    /** The country whose most watched videos are shown. */
    var country: String get() { changed; return prefs.getString("country", null) ?: java.util.Locale.getDefault().country.takeIf { it.length == 2 } ?: "US" } set(value) { prefs.edit().putString("country", value).apply(); changed++ }
    /** The day of which the news were told last. */
    var lastDigest: Long get() = prefs.getLong("last_digest", 0); set(value) = prefs.edit().putLong("last_digest", value).apply()
    /** When the daily look is to come. */
    var dailyAt: Long get() = prefs.getLong("daily_at", 0); set(value) = prefs.edit().putLong("daily_at", value).apply()
    /** What of Watch later Riff downloaded by itself. */
    var laterKept: Set<String> get() = prefs.getStringSet("later_kept", null).orEmpty().toSet(); set(value) = prefs.edit().putStringSet("later_kept", value).apply()
    fun on(which: WatchSwitch): Boolean { changed; if ((which == WatchSwitch.ShowShorts || which == WatchSwitch.Autoplay) && focusing) return false; return byMode(which) ?: prefs.getBoolean(which.key, which.first) }
    /** Set by simple mode or kids mode, and so not the user's to change now. */
    fun byMode(which: WatchSwitch): Boolean? { changed; return if (which == WatchSwitch.Simple) null else saidByMode(which, kids, prefs.getBoolean(WatchSwitch.Simple.key, false)) }
    /** Watch is a child's now, until a grown-up says otherwise. */
    var kids: Boolean get() { changed; return prefs.getBoolean("kids_on", false) } set(value) { prefs.edit().putBoolean("kids_on", value).apply(); changed++ }
    /** How large all of Watch is drawn, in percent. */
    val size: Int get() = pick(WatchPick.Size).coerceAtLeast(if (on(WatchSwitch.Simple)) SIMPLE_SIZE else 100)
    /** The day on which mobile data went over [WatchPick.DataMost]. */
    var dataOver: Long get() { changed; return prefs.getLong("data_over", 0) } set(value) { prefs.edit().putLong("data_over", value).apply(); changed++ }
    fun set(which: WatchSwitch, on: Boolean) { prefs.edit().putBoolean(which.key, on).apply(); changed++ }
    fun pick(which: WatchPick): Int { changed; return prefs.getInt(which.key, which.first).takeIf { it in which.answers } ?: which.first }
    fun set(which: WatchPick, answer: Int) { prefs.edit().putInt(which.key, answer).apply(); changed++ }
    /** Whether mobile data is to be spared now. */
    fun saves(metered: Boolean) = metered && (on(WatchSwitch.Saver) || pick(WatchPick.DataMost) > 0 && dataOver == LocalDate.now().toEpochDay())
    /** The lines a video or a Short is asked for in: what was picked for this network, or less while data is spared. */
    fun lines(metered: Boolean, short: Boolean): Int = pick(qualityPick(metered, short)).let { if (saves(metered) && (it == 0 || it > SAVER_LINES)) SAVER_LINES else it }
    /** As [WatchPick.Previews]; sparing data keeps them to Wi-Fi. */
    val previews: Int get() = pick(WatchPick.Previews).let { if (it == 0 && on(WatchSwitch.Saver)) 1 else it }
    /** How long the controls over a video stay by themselves; null is until they are tapped away. */
    val controlsMs: Long? get() = pick(WatchPick.Controls).takeIf { it > 0 }?.let { it * 1_000L }
    /** What this phone's history holds from before then is deleted; null keeps all of it. */
    fun historyFrom(now: LocalDateTime = LocalDateTime.now()): LocalDateTime? = pick(WatchPick.KeepHistory).takeIf { it > 0 }?.let { now.minusMonths(it.toLong()) }
    /** How many videos were begun today. A new day starts from nothing. */
    fun opened(day: Long = LocalDate.now().toEpochDay()): Int { begun; return if (prefs.getLong("opened_day", 0) == day) prefs.getInt("opened", 0) else 0 }
    fun open(day: Long = LocalDate.now().toEpochDay()) { prefs.edit().putInt("opened", opened(day) + 1).putLong("opened_day", day).apply(); begun++ }
    private fun keysOf(group: WatchGroup) = group.parts.flatMap { part -> part.rows.map { it.key } } + when (group) { WatchGroup.Skipping -> PartKind.entries.map { "part_${it.key}" } + "skip_alone"; WatchGroup.Hide -> listOf("hidden_words"); else -> emptyList() }
    /** What was answered on a page, to go back to with [restore]. */
    fun kept(group: WatchGroup): Map<String, Any?> { changed; val all = prefs.all; return keysOf(group).associateWith { all[it] } }
    fun restore(group: WatchGroup, before: Map<String, Any?>) { prefs.edit().apply { keysOf(group).forEach { say(it, before[it]) } }.apply(); changed++ }
    private fun SharedPreferences.Editor.say(key: String, value: Any?) { when (value) { null -> remove(key); is Boolean -> putBoolean(key, value); is Int -> putInt(key, value); is String -> putString(key, value); is Set<*> -> putStringSet(key, value.filterIsInstance<String>().toSet()) } }
    /** Every answer that is not the first one, for another phone. */
    fun written(): String = JSONObject().put("riff_watch_settings", 1).put("look", Looks.written(app)).put("answers", JSONObject().apply { WatchGroup.entries.flatMap { kept(it).entries }.forEach { (key, value) -> when (value) { null -> Unit; is Set<*> -> put(key, JSONArray(value.toList())); else -> put(key, value) } } }).toString(2)
    /** Takes a copy [written] made; what it does not name, or names wrongly, is as at first. False for any other file. */
    fun read(copy: String): Boolean { val answers = try { JSONObject(copy).takeIf { it.optInt("riff_watch_settings") == 1 }?.optJSONObject("answers") } catch (_: JSONException) { null } ?: return false
        prefs.edit().apply { WatchGroup.entries.flatMap(::keysOf).forEach { key -> val switch = WatchSwitch.entries.any { it.key == key }; val pick = WatchPick.entries.any { it.key == key }
            say(key, when (val value = answers.opt(key)) { is Boolean -> value.takeIf { switch }; is Int -> value.takeIf { pick }; is String -> value.takeIf { key.startsWith("part_") || key == WatchMore.Order.key }; is JSONArray -> (0 until value.length()).mapTo(HashSet()) { value.optString(it) }.takeIf { !switch && !pick && !key.startsWith("part_") }; else -> null }) } }.apply(); Looks.load(app, JSONObject(copy).optJSONObject("look")); changed++; return true }
    val hiddenWords: List<String> get() { changed; return prefs.getStringSet("hidden_words", null).orEmpty().sortedBy(String::lowercase) }
    fun hideWord(word: String, hide: Boolean) { prefs.edit().putStringSet("hidden_words", hiddenWords.filterNot { it.equals(word, ignoreCase = true) }.toSet() + if (hide) setOf(word) else emptySet()).apply(); changed++ }
    /** The only side there is, when the user hid the other. */
    val onlySide: AppSide? get() = when (pick(WatchPick.Show)) { 1 -> AppSide.Listen; 2 -> AppSide.Watch; else -> null }
    /** Every setting as it was at first; subjects, searches and what is hidden are no settings. */
    fun reset() { prefs.edit().apply { WatchSwitch.entries.forEach { remove(it.key) }; WatchPick.entries.forEach { remove(it.key) }; PartKind.entries.forEach { remove("part_${it.key}") }; remove("kept_speed"); remove("kept_short_speed"); remove("skip_alone"); remove("hidden_words") }.apply(); changed++ }
    /** The speed picked last, for when it is kept. */
    var keptSpeed: Float get() = prefs.getFloat("kept_speed", 0f); set(value) { prefs.edit().putFloat("kept_speed", value).apply() }
    var keptShortSpeed: Float get() = prefs.getFloat("kept_short_speed", 0f); set(value) { prefs.edit().putFloat("kept_short_speed", value).apply() }
    val shortSpeed: Float get() = keptShortSpeed.takeIf { it > 0f && on(WatchSwitch.ShortsSpeed) } ?: 1f
    fun speedFor(music: Boolean): Float = if (music && on(WatchSwitch.MusicNormal)) 1f else keptSpeed.takeIf { it > 0f && on(WatchSwitch.KeepsSpeed) } ?: (pick(WatchPick.Speed) / 100f)
    /** Channels nothing is skipped on: their addresses and names. */
    val alone: Map<String, String> get() { changed; return prefs.getStringSet("skip_alone", null).orEmpty().associate { it.substringBefore('\n') to it.substringAfter('\n') } }
    fun leaveAlone(id: String, name: String?) { val now = alone.toMutableMap(); if (name == null) now.remove(id) else now[id] = name; prefs.edit().putStringSet("skip_alone", now.mapTo(HashSet()) { "${it.key}\n${it.value}" }).apply(); changed++ }
    /** How far above the lower edge the captions stand, 1 for all the way up. */
    var wordsHigh: Float get() = high; set(value) { high = value; prefs.edit().putFloat("words_high", value).apply() }
    private var high by mutableFloatStateOf(prefs.getFloat("words_high", 0f).coerceIn(0f, 1f))
    /** How much each part of [details] is watched, for its line; nothing when that is not to be seen. */
    fun heatOf(details: WatchDetails): List<Float> = if (on(WatchSwitch.MostSeen)) details.heat.map { it.part } else emptyList()
    /** The buttons that stand there now: simple mode leaves a few. */
    val buttonsNow: List<Pair<PlayerButton, Boolean>> get() = if (on(WatchSwitch.Simple)) buttons.map { (one, on) -> one to (on && one in SIMPLE_BUTTONS) } else buttons
    /** The buttons under a video, and whether each is shown. */
    var buttons: List<Pair<PlayerButton, Boolean>> get() { changed; return readButtons(prefs.getString("buttons_order", null)) }
        set(value) { prefs.edit().putString("buttons_order", writeButtons(value)).apply(); changed++ }
    /** Lists are worked out again. */
    fun stir() { changed++ }
    /** Rises with every change, for lists that are worked out from the settings. */
    val revision get() = changed
    fun shortsIn(where: WatchIn): Boolean = on(WatchSwitch.ShowShorts) && !when (where) { WatchIn.Home -> on(WatchSwitch.ShortsNotHome); WatchIn.Subs -> on(WatchSwitch.ShortsNotSubs); WatchIn.Search -> on(WatchSwitch.ShortsNotSearch)
        WatchIn.Channel -> on(WatchSwitch.ShortsNotChannels); WatchIn.History -> on(WatchSwitch.ShortsNotHistory); WatchIn.Next -> false }
    /** What is hidden in [where]. Lengths and views count only where YouTube chooses: someone who searches or opens a channel sees all of it. */
    fun sieve(where: WatchIn): WatchSieve { val offered = where == WatchIn.Home || where == WatchIn.Subs || where == WatchIn.Next
        return WatchSieve(on(WatchSwitch.HideLive), on(WatchSwitch.HideMembers), on(WatchSwitch.HideMixes), !shortsIn(where), if (offered) pick(WatchPick.Shorter) else 0, if (offered) pick(WatchPick.Longer) else 0, if (offered) pick(WatchPick.Fewer) else 0, if (on(WatchSwitch.HideMade)) MadeChannels.now else null, hiddenWords) }
    fun way(kind: PartKind): PartWay { changed; return prefs.getString("part_${kind.key}", null).let { kept -> PartWay.entries.firstOrNull { it.name == kept } ?: kind.first } }
    fun set(kind: PartKind, way: PartWay) { prefs.edit().putString("part_${kind.key}", way.name).apply(); changed++ }
}

/** What a copy of all of Riff's settings carries of Watch's. Its second icon is not among them: the phone has to be told of it as well. */
internal val watchTravels: List<SettingSpec> get() = WatchSwitch.entries.filter { it != WatchSwitch.SecondIcon }.map { SettingSpec("watch", it.key) { v -> v as? Boolean } } +
    WatchPick.entries.map { pick -> SettingSpec("watch", pick.key) { v -> (v as? Number)?.toInt()?.takeIf { it in pick.answers } } } + PartKind.entries.map { SettingSpec("watch", "part_${it.key}") { v -> (v as? String)?.takeIf { way -> PartWay.entries.any { it.name == way } } } }
