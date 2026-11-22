# Miscellaneous fixes for 0.40.0

The "other miscellaneous updates" of 0.40.0's order (owner, 14 November): after the Automix overhaul, the cache reduction and Wi-Fi sync with desktop compatibility, and before the one full PR lane and the release. Each fix starts on the owner's word, like every phase.

## M1. Explanatory texts out (owner, 20 November)

**Owner:** the app has "a lot of unnecessary explanatory texts that clutter up the space"; audit them all and remove them.

**Rule:** a screen says what a thing is and what happened; it does not explain how a thing works, why, or what it does not do. Setting rows keep their title and current value, with no description line under them. Confirmations keep one sentence: what will be lost, and "This cannot be undone" where that is true. Errors keep what failed and the one action that helps, without the reason.

**Audit (20 November, at d65c3ba):** every string of 45 characters or more in `app/src/main/res/values/strings.xml` (240 of 1,330), `app/src/plus/res/values/edition.xml` and `app/src/riff/res/values/edition.xml`, plus every shorter string whose name marks it as a description (`_detail`, `_help`, `_hint`, `_note`, `_body`, `_footnote`). No long user-visible text is hard-coded in Kotlin. Not yet checked: which of these strings are still referenced (an unreferenced one is deleted, not edited), and screens that build a description out of several short strings.

### Remove (the line and its space go)

- **Setting descriptions:** `open_links_in_riff_detail`, `speed_remembered_for_episodes`, `keep_encore_totals_detail`, `search_lyrics_hint`, `calm_transitions_detail`, `glass_gallery_detail`, `diagnostics_detail`, `analyse_ahead_detail`, `skip_end_silence_detail`, `skip_all_silence_detail`, `smart_crossfade_detail` (both editions), `blend_plain_detail`, `blend_automix_detail`, `encore_recap_detail`, `encore_goal_detail`, `switch_plus_detail`, `switch_riff_detail`, `scrobble_now_playing_help`, `scrobble_phone_files_help`, `lower_bitrate_audio_and_up_to_360p`, `turns_down_louder_songs_from_youtube_music`, `song_quality_note`, `for_every_account_on_this_phone_riff`, `for_every_account_on_this_phone_turning`, `what_riff_keeps_on_this_phone_nothing`, `settings_saved_tracks_searches_and_listening`, `the_backup_stays_when_riff_is_deleted`, `blur_other_lyric_lines_detail`, `settings_privacy_help`, `moods_detail`, `show_stats_for_nerds_detail`, `downloading_highest_available_audio_artwork`.
- **Riff+ descriptions:** `appearance_visualizer_help`, `appearance_tint_help`, `appearance_launcher_note`, `eq_caption`, `eq_broad_body`, `eq_focused_body`, `eq_tone_help`, `eq_phone_note`, `pitch_help`, `dj_order_help`, `sing_help`, `sing_vocals_off_detail`, `sing_prepare_detail`, `autoeq_help`, `autoeq_preview_help`, `autoeq_preview_help_bundled`, `m4a_copy_note`, `blend_code_help`, `blend_scan_help`, `blend_saved_detail`, `blend_preview`, the eight `mix_*_detail` subtitles.
- **Tips and how-tos:** `tip_links_body`, `tip_car_body`, `touch_and_hold_your_home_screen_choose`, `share_lyrics_hint`, `encore_heat_hint`, `adjust_the_highlight_if_this_recording_is`, `ringtone_kept_note`.
- **Footnotes and page intros:** `encore_footnote`, `encore_artists_footnote`, `encore_estimated`, `never_play_explained`, `phone_playlists_detail`, `import_kinds`, `new_playlists_are_private`, `riff_hides_these_from_home_and_autoplay`, `youtube_music_keeps_its_own_record_of`, `signin_bring_music_body`, `encore_subtitle`, `encore_on_this_day_detail`, `encore_forgotten_detail`.

### Shorten to one sentence

- **Confirmations:** `stop_saving_listening_history_body`, `start_saving_listening_history_body`, `keep_history_until_cleared_body`, `keep_history_for_x_body`, `keep_a_backup_body`, `back_up_now_body`, `restore_from_a_backup_body`, `delete_playlist_body`, `if_you_used_riff_on_this_phone_before_x`, `removes_everything_riff_keeps_on_this_phone` (the longest, about 600 characters), `removes_the_downloaded_songs_artwork_and_lyr`, `removes_the_history_of_audio_stored_on`, `removes_the_listening_history_of_x_from`, `removes_the_recent_searches_of_x_from`, `importing_adds_to_what_is_on_this`, `it_replaces_the_queue_you_have_now`, the three `they_are_added_to_*`, `the_unassigned_copy_is_removed_from_this`, `sign_out_all_body`, `the_backup_files_riff_made_in_x_are_removed`, `update_install_body`, `update_install_access_body`, `ringtone_access_needed`, `phone_playlist_copy_detail`, `m4a_convert_warning`, `clear_sing_storage_prompt`.
- **Messages with a reason attached:** `got_it_disliked_on_youtube_music_too` ("Disliked"), the three `riff_can_suggest_this_again_*` / `riff_and_youtube_music_can_suggest_this_again`, `added_to_saved_on_this_phone`, `app_saved_online_tracks_stay_on_this`, `couldn_t_load_recommendations_your_current_s`, `cast_song_refused`, `sing_loading_song`, `sing_busy`, `dj_nothing`, `the_earlier_queue_is_saved_and_loads`, `saved_before_riff_kept_history_and_queues`, `x_x_full_contributor_credits_are_unavailable`, `update_install_no_space`, `update_install_access_denied`, `blend_camera_denied`.

### For the owner to decide: privacy and data notices

These say what leaves the phone or who can read a file. Removing them is the owner's call; the default here is one short line each.
- `search_suggestions_detail` (what you type goes to YouTube Music as you type)
- `check_for_updates_detail`
- `encore_find_genres_detail` (artist names go to MusicBrainz)
- `scrobbling_detail`
- `the_file_is_not_encrypted_it_contains` and the unencrypted-backup clause of `keep_a_backup_body`
- `diagnostics_report_detail`
- `blend_privacy`
- `blend_camera_why`
- `scrobble_listenbrainz_token_help`, `scrobble_lastfm_finish_help`: steps the connection needs, so these become one line each.

### Keep

- Licence credits: `autoeq_credit`, `background_wikipedia_fallback` (MIT and CC BY-SA attribution).
- Widget descriptions (Android's widget picker).
- `settings_keywords_*`: these are never shown; they feed settings search.
- Errors already of the form "what failed. What to do" (the `could_not_*`, `youtube_music_*`, `voice_recognition_*` and `update_*` failures).
- Short empty states (`never_play_empty`, `encore_history_none`, `no_playlists_yet_make_one`).

**Done when:** every string above is removed, shortened or kept as listed, with unreferenced strings deleted. Both editions build. A screenshot pass covers Settings, Encore, Library, the full player, the equalizer and Sing, so that no empty space is left where a line was. Checks: `assembleRiffDebug` and `assemblePlusDebug`, and the string and screenshot tests that name these texts. Expect each removed string to show up there and in the static checks.

**Status:** done on the laptop, 22 November 2026, except the screenshot pass, which runs on the phone tonight (`ShellLookDeviceTest`, every Settings section top and scrolled). Every listed string was removed, shortened or kept; 81 strings no longer referenced were deleted. The privacy and data notices took the default, one short line each. Where a removed line left a control without its text, the control went too or now shows a short title (widget rows are hidden when pinning is not supported; the lyrics search shows no hint). Six tests that quoted the old texts now quote the new ones, and the Q18-102 checks that prompts name "every account on this phone" and say YouTube Music is unchanged were dropped with those words. Both editions build; both unit suites pass (1,893 and 2,039 tests).

## M2. Background choice: Artwork wash and Gradients (owner, 22 November)

**Owner:** the desktop's artwork wash "looks extremely pretty"; the phone app gets the same background choice, with the Gradients the desktop now has.

**Today on the phone:** one background only, the time-of-day glow (`AmbientBackdrop` in `AmbientTheme.kt`, drawn by `ShellScene.kt`). There is no setting for it.

**What the desktop has (branch `desktop/foundation`, 22 November):** Look & feel → Background, three choices:

- **Artwork wash:** the playing song's 6×6 artwork colour mesh stretched over the whole window, darkened just enough that its average sits at or under 0.08 relative luminance (`washScrim`, at least 25 %).
- **Dark glow:** today's phone glow.
- **Gradient:** nine fixed 6×6 meshes, drawn as the wash is, shown as swatches with their names. Nightshade is an artwork wash the owner liked, sampled from their screenshot; Aurora, Ember, Lagoon, Orchid, Sunset, Forest, Wine and Glacier keep its layout in other colours. The colours are in `ShellBackground` (`desktop/src/main/kotlin/com/musicglass/desktop/ui/theme/ShellBackdrop.kt`); copy them as they are, so the two apps match.

**Phone version:**

- Settings → Look & feel: a Background row with Artwork wash, Dark glow (the default, as today) and Gradient. Picking Gradient shows the nine swatches; the last one chosen is kept.
- The wash follows the song and crossfades with the artwork, as the desktop's does. It reads the song's artwork mesh, which the phone already makes for the player.
- The glass that reads the page backdrop (`LocalPageBackdrop`) must bend whichever background is shown, not only the glow.
- Wi-Fi sync copies settings once ("copy settings once", 14 November): the background key (`wash`, `glow`, `nightshade`, …) uses the desktop's names so a copied setting means the same thing on both.

**Done when:** all three choices draw on the phone, text keeps its contrast over every gradient and over a light cover in the wash, and both editions build. Checks: `assembleRiffDebug` and `assemblePlusDebug`, a unit test of the nine meshes and the setting's key, and a screenshot pass of Home, Library, the player and Settings on the wash, the glow and two gradients.

**Status:** done on the laptop, 22 November 2026 (owner: "complete everything that can be done without the phone").

- `ShellBackground.kt`: the eleven choices with the desktop's keys and meshes, `washScrim` (the desktop's rule), `ShellBackdrop` (it replaces `AmbientBackdrop` in `ShellScene.kt`, inside the page glass's backdrop source) and the Look & feel tile. The wash reads the player's cached cover mesh (`PlayerBackdropImages.wash` is its darkening) and shows the glow while nothing plays, for videos and live streams, and until the mesh is ready.
- The setting lives in `AccessibilitySettings` (`shell_background`, `last_gradient`); Dark glow stays the default.
- Three chips did not fit at 360 dp, so the choice is the app's segmented control; the gradients are swatches under it.
- Checks: `ShellBackgroundTest` 3/3 (keys, meshes, every gradient at or under 0.08 mean luminance with no darkening, a white cover darkened to the limit, the choice kept); `ShellBackgroundPictureTest` draws Look & feel over the glow, Nightshade, Lagoon and the wash with nothing playing (`app/build/reports/backgrounds`); both editions assemble. Not yet seen: the wash over a real cover, and Home, Library and the player on the phone (tonight).

