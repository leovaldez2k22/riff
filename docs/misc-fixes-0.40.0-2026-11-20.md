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

**Status:** queued; not started.
