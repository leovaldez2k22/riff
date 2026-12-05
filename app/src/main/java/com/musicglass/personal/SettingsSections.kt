package com.musicglass.personal

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.BugReport
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.DataSaverOn
import androidx.compose.material.icons.rounded.HighQuality
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.NewReleases
import androidx.compose.material.icons.rounded.Podcasts
import androidx.compose.material.icons.rounded.Update
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** The sections' own colours, after the mock-ups the owner chose (30 Oct). Pink stays Riff's. */
internal val Lavender = Color(0xFFAFA9EC)
internal val Mint = Color(0xFF5DCAA5)
internal val Sky = Color(0xFF85B7EB)
internal val Coral = Color(0xFFF0997B)
internal val Stone = Color(0xFFD3D1C7)
/** Words and icons on a solid pink tile. */
internal val PinkInk = Color(0xFF4B1528)

/** A settings page: back to Settings, the page's title, then its tiles. */
@Composable internal fun SettingsPage(model: ShellModel, bottom: Dp, title: String, content: LazyListScope.() -> Unit) {
    ScreenList(model, bottom) {
        item { BackHeading(string(R.string.settings), model::back); ScreenTitle(title) }
        content()
    }
}

/** The page for one of the opening page's tiles. */
@Composable internal fun SettingsSectionScreen(model: ShellModel, section: SettingsSection, bottom: Dp, onNotice: (String) -> Unit) {
    when (section) {
        SettingsSection.Sound -> SoundSection(model, bottom)
        SettingsSection.Playback -> PlaybackSection(model, bottom)
        SettingsSection.Devices -> DevicesSection(model, bottom)
        SettingsSection.Look -> LookSection(model, bottom)
        SettingsSection.Lyrics -> LyricsSection(model, bottom)
        SettingsSection.Downloads -> DownloadsSection(model, bottom, onNotice)
        SettingsSection.Library -> LibrarySection(model, bottom, onNotice)
        SettingsSection.About -> AboutSection(model, bottom, onNotice)
        SettingsSection.Moods -> MoodsSection(model, bottom)
        else -> Unit
    }
}

/** Downloads and data: what is kept as a ring, Data saver, the quality per network (the tab bar's pill), the rest. */
@Composable internal fun DownloadsSection(model: ShellModel, bottom: Dp, onNotice: (String) -> Unit) {
    val context = LocalContext.current
    val dataSaver = remember(context) { DataSaverSettings(context) }
    SettingsPage(model, bottom, string(R.string.settings_downloads_and_data)) {
        bentoRows(
            {
                BentoBeside(
                    tall = { m -> StorageTile(m) { model.push(Route.Downloads) } },
                    top = { m -> BentoToggle(string(R.string.data_saver), dataSaver.enabled, dataSaver::updateEnabled,
                        Icons.Rounded.DataSaverOn, "settings_data_saver", m) },
                    bottom = { m ->
                        // Feature 13: Android opens these links in Riff only once allowed here (Riff cannot verify YouTube's domains).
                        BentoLink(string(R.string.open_links_in_riff), Icons.Rounded.Link, "settings_open_links", m, tint = Sky) {
                            openLinkSettings(context)
                        }
                    })
            },
            { SongQualityTile(dataSaver) },
            { VideoQualityTile(dataSaver) },
            { BentoTile(Modifier.fillMaxWidth()) { DownloadSettings(model, onNotice) } })
    }
}

/** The songs kept on this phone, as a ring against the storage budget. */
@Composable private fun StorageTile(modifier: Modifier, onOpen: () -> Unit) {
    val context = LocalContext.current
    val motion = LocalMotionPolicy.current
    val store = remember(context) { OfflineMusicStore.get(context) }
    val revision by store.revision.collectAsStateWithLifecycle()
    val kept by produceState(0L to 0, revision) {
        value = withContext(Dispatchers.IO) { store.completeTotals() }
    }
    val budget = remember(revision) { store.budgetBytes }
    val share by animateFloatAsState(if (budget > 0) (kept.first.toFloat() / budget).coerceIn(0f, 1f) else 0f,
        GlassMotion.settle(motion), label = "storage ring")
    BentoTile(modifier, onClick = onOpen, tag = "settings_storage") {
        Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
            Canvas(Modifier.size(RiffSettings.ring)) {
                val stroke = RiffSettings.dialStroke.toPx()
                val box = Size(size.width - stroke, size.height - stroke)
                val corner = Offset(stroke / 2f, stroke / 2f)
                drawArc(White.copy(alpha = .1f), -90f, 360f, false, corner, box, style = Stroke(stroke))
                if (share > 0f) drawArc(Sky, -90f, 360f * share.coerceAtLeast(.02f), false, corner, box, style = Stroke(stroke, cap = StrokeCap.Round))
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(storageLabel(kept.first), color = White, fontSize = RiffSettings.title, fontWeight = FontWeight.SemiBold)
                Text(quantity(R.plurals.n_songs, kept.second), color = Muted, fontSize = RiffType.detail)
            }
        }
        BentoTitle(string(R.string.settings_kept_on_phone))
    }
}

/** Q18-099 and Feature 17: High, Medium or Low, for Wi-Fi and for mobile data; Data saver wins while it is on. */
@Composable private fun SongQualityTile(dataSaver: DataSaverSettings) {
    BentoTile(Modifier.fillMaxWidth().testTag("settings_song_quality")) {
        BentoTitle(string(R.string.song_quality))
        for (metered in listOf(false, true)) {
            Text(string(if (metered) R.string.on_mobile_data else R.string.on_wifi), color = Muted, fontSize = RiffType.detail,
                modifier = Modifier.padding(top = RiffSpace.item, bottom = RiffSpace.tight))
            val chosen = if (metered) dataSaver.meteredQuality else dataSaver.unmeteredQuality
            GlassSegmented(SongQuality.entries.map(::songQualityLabel), SongQuality.entries.indexOf(chosen),
                { dataSaver.updateNetworkQuality(metered, SongQuality.entries[it]) }, if (metered) "settings_song_quality_mobile" else "settings_song_quality",
                tags = SongQuality.entries.map { if (metered) "settings_song_quality_mobile_${it.key}" else "settings_song_quality_${it.key}" })
        }
        if (dataSaver.enabled) Text(string(R.string.song_quality_data_saver_on),
            color = Muted, fontSize = RiffType.detail, modifier = Modifier.padding(top = RiffSpace.item).testTag("settings_song_quality_note"))
    }
}

/** Default streaming video quality dropdown for podcasts and music videos (defaults to 1080p). */
@Composable private fun VideoQualityTile(dataSaver: DataSaverSettings) {
    var expanded by remember { mutableStateOf(false) }
    BentoTile(Modifier.fillMaxWidth().testTag("settings_video_quality_tile")) {
        Box(Modifier.fillMaxWidth()) {
            Row(Modifier.fillMaxWidth().heightIn(min = RiffSpace.touch).clip(RoundedCornerShape(RiffRadius.card))
                .clickable(role = Role.DropdownList) { uiHaptic(HapticCue.Selection); expanded = true }
                .testTag("settings_video_quality"),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(RiffSpace.rowGap)) {
                SettingIcon(Icons.Rounded.HighQuality, true, tint = Sky)
                Column(Modifier.weight(1f)) {
                    BentoTitle(string(R.string.video_quality))
                    BentoHelp(string(R.string.default_video_quality_help))
                }
                Text(string(dataSaver.videoQuality.labelRes), color = Pink, fontSize = RiffType.body, fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.testTag("settings_video_quality_value"))
                Icon(Icons.Rounded.KeyboardArrowDown, null, tint = Muted, modifier = Modifier.size(RiffSpace.icon))
            }
            DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                VideoQuality.entries.forEach { quality ->
                    val selected = dataSaver.videoQuality == quality
                    DropdownMenuItem(
                        text = { Text(string(quality.labelRes), color = if (selected) Pink else White) },
                        trailingIcon = if (selected) ({ Icon(Icons.Rounded.Check, null, tint = Pink) }) else null,
                        modifier = Modifier.testTag("settings_video_quality_${quality.key}"),
                        onClick = {
                            uiHaptic(HapticCue.Selection)
                            dataSaver.updateVideoQuality(quality)
                            expanded = false
                        })
                }
            }
        }
    }
}

/** Library and privacy: what Riff keeps and what it leaves out, and the widgets. */
@Composable internal fun LibrarySection(model: ShellModel, bottom: Dp, onNotice: (String) -> Unit) {
    val context = LocalContext.current
    val hidden = remember(context) { NotInterestedStore.get(context) }
    SettingsPage(model, bottom, string(R.string.settings_library_and_privacy)) {
        bentoRows(
            {
                BentoPair(
                    { m -> BentoTile(m, onClick = { model.push(Route.Settings(SettingsSection.PrivacyData)) }, tag = "settings_privacy_data", lit = true, tint = Coral) {
                        SettingIcon(Icons.Rounded.Lock, true, tint = Coral)
                        Spacer(Modifier.weight(1f).height(RiffSettings.tileGap))
                        BentoTitle(string(R.string.privacy_and_data))
                    } },
                    { m -> BentoTile(m, onClick = { model.push(Route.Settings(SettingsSection.NotInterested)) }, tag = "settings_not_interested") {
                        SettingIcon(Icons.Rounded.Block, true, tint = Coral)
                        Spacer(Modifier.weight(1f).height(RiffSettings.tileGap))
                        Text("${hidden.entries.size}", color = White, fontSize = RiffSettings.big, fontWeight = FontWeight.SemiBold)
                        BentoTitle(string(R.string.not_interested))
                    } })
            },
            { BentoLink(string(R.string.scrobbling), Icons.Rounded.Podcasts, "settings_scrobbling", Modifier.fillMaxWidth(),
                value = string(R.string.scrobbling_tile), tint = Coral) { model.push(Route.Settings(SettingsSection.Scrobbling)) } },
            { BentoHeading(string(R.string.widgets)) },
            { BentoTile(Modifier.fillMaxWidth()) { WidgetSettings(onNotice) } })
    }
}

/** About: the version large, then updates, what's new and diagnostics. */
@Composable internal fun AboutSection(model: ShellModel, bottom: Dp, onNotice: (String) -> Unit, updateChecker: UpdateChecker? = null) {
    val context = LocalContext.current
    val updates = updateChecker ?: remember(context) { AppContainer.get(context).updates }
    val installer = remember(context) { AppContainer.get(context).installer }
    val scope = rememberCoroutineScope()
    SettingsPage(model, bottom, string(R.string.about)) {
        bentoRows(
            {
                BentoTile(Modifier.fillMaxWidth(), lit = true, tint = Stone) {
                    Text(string(R.string.settings_riff_version, BuildConfig.VERSION_NAME), color = White, fontSize = RiffSettings.big, fontWeight = FontWeight.SemiBold)
                    Text(androidx.compose.ui.res.stringResource(R.string.about_build_identity, BuildConfig.VERSION_NAME, BuildConfig.VERSION_CODE,
                        BuildIdentity.current().shortId), color = Muted, fontSize = RiffType.detail)
                }
            },
            {
                // Q12A: shown only in a build that has a release feed. Off sends nothing, the manual check included.
                val toggle: @Composable (Modifier) -> Unit = { m -> BentoToggle(string(R.string.check_for_updates), updates.enabled, updates::updateEnabled,
                    Icons.Rounded.Update, "settings_check_updates", m, string(R.string.check_for_updates_detail, updates.feedHost.orEmpty())) }
                Column(verticalArrangement = Arrangement.spacedBy(RiffSettings.tileGap)) {
                if (updates.configured && !updates.enabled) toggle(Modifier.fillMaxWidth())
                else if (updates.configured) BentoPair(toggle,
                    { m ->
                        val newer = updates.available
                        BentoLink(newer?.let { string(R.string.riff_version_is_available, it.version.toString()) } ?: string(R.string.check_for_updates_now),
                            Icons.Rounded.Update, "settings_update_row", m) {
                            // Feature 3: a release build installs in the app; anything else, or an asset without a checked address, opens the page.
                            val target = updates.updateTarget
                            if (target != null) installer.offer(target)
                            else if (newer != null) openWebPage(context, newer.page, updates.pageHosts)
                            else scope.launch { updateResultText(updates.checkNow())?.let(onNotice) }
                        }
                    })
                    updates.switchAvailable?.let { candidate ->
                        val plus = candidate.edition == ReleaseEdition.Plus
                        val size = android.text.format.Formatter.formatShortFileSize(context, candidate.bytes)
                        BentoLink(string(if (plus) R.string.switch_get_plus else R.string.switch_to_riff),
                            Icons.Rounded.Update, "settings_switch_edition", Modifier.fillMaxWidth(),
                            value = size, tint = Stone) {
                            val target = updates.switchTarget
                            if (target != null) installer.offer(target)
                            else updates.switchAvailable?.let { current -> openWebPage(context, current.release.page, updates.pageHosts) }
                        }
                    }
                }
            },
            {
                BentoPair(
                    // Feature 29: the release's sheet again, or the tips when this release has none.
                    { m -> BentoLink(string(R.string.whats_new_and_tips), Icons.Rounded.NewReleases, "settings_whats_new", m) {
                        whatsNewShowing = if (loadWhatsNew(context)?.cards.isNullOrEmpty()) WhatsNewShow.Tips else WhatsNewShow.Release
                    } },
                    // Q15A: last exits, errors and the reports are on their own screen.
                    { m -> BentoLink(string(R.string.diagnostics), Icons.Rounded.BugReport, "settings_diagnostics", m, tint = Stone) {
                        model.push(Route.Settings(SettingsSection.Diagnostics))
                    } })
            })
    }
}
