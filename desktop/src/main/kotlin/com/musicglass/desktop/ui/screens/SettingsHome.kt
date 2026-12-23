@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
package com.musicglass.desktop

import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color

/** PLAN.md Task 13.17 (phone Phase S, 0.40.0): the eight sections on Settings' opening page, in the phone's order. */
internal enum class SettingsTile(val label: String, val summary: String, val section: SettingsSection, val color: Color,
    val short: String = label) {
    Sound("Sound", "Output, equalizer and volume", SettingsSection.Sound, RiffSettingsHome.sound),
    Playback("Playback", "Transitions, speed, sleep and silence", SettingsSection.Playback, RiffSettingsHome.playback),
    Devices("Devices", "Wi-Fi sync, pair a phone and output resume", SettingsSection.WifiSync, RiffSettingsHome.devices),
    Look("Look & feel", "Glass strength, accent and motion", SettingsSection.Appearance, RiffSettingsHome.look, "Look"),
    Lyrics("Lyrics", "Blur and translation", SettingsSection.Lyrics, RiffSettingsHome.lyrics),
    Downloads("Downloads & data", "Storage, transfers and streaming", SettingsSection.Downloads, RiffSettingsHome.downloads, "Downloads"),
    Library("Library & privacy", "History, search and blocked songs", SettingsSection.Privacy, RiffSettingsHome.library, "Privacy"),
    About("About", "Build, diagnostics and what's new", SettingsSection.About, RiffSettingsHome.about),
}

/**
 * Recovery R4.19 (vision 4.3), rebuilt on the owner's Settings markup of 21 November 2026: the window's full width with
 * search beside the title; a slim account row with Manage account; the sound moods inline as chips with Keep current;
 * six tiles each with its own icon in a tinted badge; typing lists the matching settings themselves; and a section opens
 * under one header row - back, its title and chips to the other sections. No setting was removed.
 */
@Composable
internal fun SettingsPage(state: DesktopSettings, dispatch: HostCommandSink, account: AccountState,
    moods: List<HomeMood> = emptyList(), mood: HomeMood? = null, modifier: Modifier = Modifier,
    outputDevices: OutputDeviceState = OutputDeviceState(), transfer: DataTransferState = DataTransferState(),
    neverPlay: List<com.musicglass.data.NeverPlayEntry> = emptyList(), neverPlayToken: AccountToken? = null,
    scrobbling: ScrobblingState = ScrobblingState(),
    wifiSync: com.musicglass.desktop.sync.WifiSyncUiState = com.musicglass.desktop.sync.WifiSyncUiState(),
    section: SettingsSection? = null) {
    SettingsRedesignPage(
        state = state,
        dispatch = dispatch,
        account = account,
        moods = moods,
        mood = mood,
        outputDevices = outputDevices,
        transfer = transfer,
        neverPlay = neverPlay,
        neverPlayToken = neverPlayToken,
        scrobbling = scrobbling,
        wifiSync = wifiSync,
        section = section,
        modifier = modifier,
    )
}
