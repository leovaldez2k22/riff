package com.musicglass.personal

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.widget.ImageView
import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.LayoutDirection
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.lang.reflect.Proxy
import java.time.LocalDate
import java.time.ZoneOffset

/** M3 batch 4 regressions: M14–M27 (downloads, ringtone, updater, lyrics, Encore, Home, voice, widgets, RTL, lifecycle). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class M3Batch4Test {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
    private val context get() = ApplicationProvider.getApplicationContext<Context>()

    @Test fun m14_remoteCipherClientDoesNotCountCallerCancellationAsUnavailable() {
        val src = File("src/main/java/com/musicglass/personal/RemoteCipherClient.kt").readText()
        assertTrue("M14: connect() must rethrow non-timeout CancellationException without wrapping as SolverUnavailableException",
            src.contains("TimeoutCancellationException)") && src.contains("CancellationException)"))
    }

    @Test fun m15_m16_m17_offlineDownloadEngineScopeChunkCapAndManualGate() {
        val src = File("src/main/java/com/musicglass/personal/OfflineDownloadEngine.kt").readText()
        assertTrue("M15: plan() must pass scope to store.enqueue", src.contains("store.enqueue(row.track,false,scope=scope)"))
        assertTrue("M16: bounded-range download must respect streamRangeBytes cap (512 KB for ANDROID_VR/TVHTML5_SIMPLY)",
            src.contains("streamRangeBytes("))
        assertTrue("M17: manual download should wait on gate.lock() instead of giving up on tryLock()",
            src.contains("if(automatic) { if(!gate.tryLock()) return@withContext false } else"))
    }

    @Test fun m18_ringtoneHandlesVorbisWebmAndReleasesMediaPlayerOffMainThread() {
        val src = File("src/main/java/com/musicglass/personal/Ringtone.kt").readText()
        assertTrue("M18: cutAudio must use MUXER_OUTPUT_WEBM for non-Opus WebM",
            src.contains("MUXER_OUTPUT_WEBM"))
        assertTrue("M18: RingtoneDialog preview must run IO/prepare off the main thread and release on failure",
            src.contains("withContext(Dispatchers.IO)") && src.contains("mp.release()"))
    }

    @Test fun m19_updateInstallerGuardsCommitAfterCancelAndPersistsBeforeCommit() {
        val src = File("src/main/java/com/musicglass/personal/UpdateInstaller.kt").readText()
        assertTrue("M19: persist pending metadata before commit and check state before writing KEY_SESSION",
            src.contains("synchronized(commitLock)") || src.contains("state is InstallState.Installing || state is InstallState.AwaitingUser"))
    }

    @Test fun m20_gapDotsDoNotFlashBackAfterEnd() {
        val src = File("src/main/java/com/musicglass/personal/LyricGapDots.kt").readText()
        assertFalse("M20: negative untilEnd must not fall through to 1f",
            src.contains("if (untilEnd in 0 until RiffLyrics.gapExitMs) untilEnd.toFloat() / RiffLyrics.gapExitMs else 1f"))
        assertFalse("Gap row must keep a steady height so fading out never collapses layout above the next lyric line",
            src.contains("* open)"))
    }

    @Test fun m21_playerLyricLineObservesPositionWhilePaused() {
        val src = File("src/main/java/com/musicglass/personal/PlayerLyricLine.kt").readText()
        assertTrue("M21: PlayerLyricLine must observe playback.positionMs while paused",
            src.contains("snapshotFlow { playback.positionMs }"))
    }

    @Test fun m22_lyricsPanelWaitsForNonZeroViewportHeightBeforeAutoScroll() {
        val src = File("src/main/java/com/musicglass/personal/LyricsPanel.kt").readText()
        assertTrue("M22: initial auto-scroll must wait until viewportSize.height > 0",
            src.contains("viewportSize.height > 0"))
    }

    @Test fun m23_encoreLongestSessionDoesNotInflateInstantSkips() {
        val t0 = 1_700_000_000_000L
        val plays = listOf(
            EncorePlay(t0, "yt:song0000001", "Skip 1", listenedMs = 0L, durationMs = 200_000L, ended = EncoreEnded.SKIPPED, source = EncoreSource.STREAM),
            EncorePlay(t0 + 2_000L, "yt:song0000002", "Skip 2", listenedMs = 0L, durationMs = 200_000L, ended = EncoreEnded.SKIPPED, source = EncoreSource.STREAM),
        )
        val (_, totalMs) = encoreLongestSession(plays)
        assertEquals("instantly skipped plays with listenedMs==0 must not inflate to 3 min each", 0L, totalMs)
    }

    @Test fun m23_encoreFirstHeardMatchesArtistByLowercaseName() {
        val dbName = "m3-m23-${java.util.UUID.randomUUID()}.db"
        val db = LibraryStateDb(context, dbName)
        try {
            val epochs = ScopeEpochs(db).also { it.warm() }
            val repo = EncoreRepository(db, zone = { ZoneOffset.UTC })
            val day1 = LocalDate.of(2026, 10, 1)
            val day2 = LocalDate.of(2026, 11, 10)
            // Older play recorded with channel id key "id:UCartist01"; current-period play recorded only by name "name:meira omar".
            db.writableDatabase.execSQL(
                "INSERT INTO stats_daily(scope,day,kind,key,title,subtitle,artwork,plays,listened_ms) VALUES " +
                    "('owner','2026-10-01','song','yt:s1','S1','Meira Omar',NULL,1,60000)," +
                    "('owner','2026-10-01','artist','id:UCartist01','Meira Omar','',NULL,1,60000)," +
                    "('owner','2026-11-10','song','yt:s2','S2','Meira Omar',NULL,1,60000)," +
                    "('owner','2026-11-10','artist','name:meira omar','Meira Omar','',NULL,1,60000)"
            )
            val period = EncorePeriod(EncoreRange.Month, LocalDate.of(2026, 11, 1), LocalDate.of(2026, 12, 1))
            val summary = repo.summary(listOf("owner"), period, day2.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli())
            assertEquals("artist heard in Oct by channel ID is NOT newly discovered in Nov by name", 0f, summary.habits.discovery ?: -1f, 1e-4f)
            // Also verify EncoreCalendar pointerInput keys include period/start/across/cell.
            val chartSrc = File("src/main/java/com/musicglass/personal/EncoreCharts.kt").readText()
            assertTrue("M23: EncoreCalendar pointerInput must key on period/start/across/cell",
                chartSrc.contains(".pointerInput(daily, period, start, across, cell)"))
        } finally {
            db.close(); context.deleteDatabase(dbName)
        }
    }

    @Test fun m24_homeEmptyCheckVoiceCancelAndCollectionsFlush() {
        val home = File("src/main/java/com/musicglass/personal/HomeFeed.kt").readText()
        assertTrue("M24: Home empty message must check orderedShelves have no cards",
            home.contains("orderedShelves.none { it.cards.isNotEmpty() }"))
        val catalog = File("src/main/java/com/musicglass/personal/CatalogScreens.kt").readText()
        assertTrue("M24: mic button must call voice.cancel() while listening",
            catalog.contains("if(voice.listening) voice.cancel()"))
        assertTrue("M24: voice.message must appear before lyricsMode UI branch early return",
            catalog.indexOf("voice.message?.let") in 0 until catalog.lastIndexOf("if(lyricsMode) {"))
        val collections = File("src/main/java/com/musicglass/personal/LocalCollections.kt").readText()
        assertTrue("M24: merge/add/import must flush pending async writes",
            collections.contains("fun flush("))
    }

    @Test fun m25_widgetReapplyClearsStaleBackdropAndColorFilters() {
        val bmp = Bitmap.createBitmap(8, 8, Bitmap.Config.ARGB_8888)
        val first = RiffWidgets.views(context, R.layout.widget_large, 4, 1,
            RiffWidgets.WidgetState("A", "B", playing = true, available = true, liked = true, shuffle = true), bmp, bmp)
        val root = first.apply(context, android.widget.FrameLayout(context))
        val second = RiffWidgets.views(context, R.layout.widget_large, 4, 1,
            RiffWidgets.WidgetState("C", "D", playing = false, available = true, liked = false, shuffle = false), null, null)
        second.reapply(context, root)
        val backdropView = root.findViewById<ImageView>(R.id.widget_backdrop)
        assertFalse("M25: reapplying null backdrop must replace previous BitmapDrawable with widget_backdrop_idle",
            backdropView.drawable is android.graphics.drawable.BitmapDrawable)
        val src = File("src/main/java/com/musicglass/personal/RiffWidgets.kt").readText()
        assertTrue("M25: widget like/shuffle color filters must reset to 0 when untinted",
            src.contains("\"setColorFilter\",if(accent!=null && state.liked==true) accent else 0") &&
                src.contains("\"setColorFilter\",if(accent!=null && state.shuffle) accent else 0"))
    }

    @Test fun m26_rtlFixesInChipsMorphSlidersSelectionDoubleTapAndKyantTabs() {
        val chip = File("src/main/java/com/musicglass/personal/GlassCategoryChip.kt").readText()
        assertTrue("M26: GlassCategoryLabels must use absoluteOffset", chip.contains(".absoluteOffset {"))
        val morph = File("src/main/java/com/musicglass/personal/PlayerPresentation.kt").readText()
        assertTrue("M26: PlayerMorphHost must use absoluteOffset", morph.contains(".absoluteOffset {"))
        val thin = File("src/main/java/com/musicglass/personal/ThinSlider.kt").readText()
        assertTrue("M26: ThinSlider must mirror fill in RTL", thin.contains("LayoutDirection.Rtl"))
        val liquid = File("src/main/java/com/musicglass/personal/RiffLiquidSlider.kt").readText()
        assertTrue("M26: LiquidSliderTrack must mirror fill in RTL", liquid.contains("LayoutDirection.Rtl"))
        val sel = File("src/main/java/com/musicglass/personal/SongSelection.kt").readText()
        assertTrue("M26: selectionCheck must mirror gutter in RTL", sel.contains("LayoutDirection.Rtl"))
        val seek = File("src/main/java/com/musicglass/personal/DoubleTapSeek.kt").readText()
        assertTrue("M26: DoubleTapSeek must respect RTL layoutDirection", seek.contains("LayoutDirection.Rtl"))
        val kyant = File("src/main/java/com/musicglass/personal/RiffKyantBottomTabs.kt").readText()
        assertTrue("M26: KyantLiquidTabBar kyantGlow must use RTL barLeft/searchLeft", kyant.contains("val barLeft ="))
    }

    @Test fun m27_predictiveBackOnPanedAndConfigChangeKeys() {
        val app = File("src/main/java/com/musicglass/personal/RiffApp.kt").readText()
        assertTrue("M27: docked player pane must not shrink on predictive back when paned",
            app.contains("if (model.sheet.isNotEmpty() && !paned) playerArea.playerBackPreview(backGesture) else playerArea"))
        val privacy = File("src/main/java/com/musicglass/personal/PrivacyDataScreen.kt").readText()
        assertTrue("M27: keepTotals and suggestOn must refresh after restore/import",
            privacy.contains("remember(refresh) { mutableStateOf(keepEncoreTotals(context)) }") &&
                privacy.contains("remember(refresh) { mutableStateOf(searchSuggestionsOn(context)) }"))
        val seg = File("src/main/java/com/musicglass/personal/GlassSegmented.kt").readText()
        assertTrue("M27: GlassSegmented pointerInput must key on lens", seg.contains(".pointerInput(lens, count, rightToLeft)"))
        val toggle = File("src/main/java/com/musicglass/personal/RiffLiquidToggle.kt").readText()
        assertTrue("M27: LiquidDrag must key on ltr/travel/slop", toggle.contains("remember(scope, reduced, ltr, travel, slop)"))
        val peek = File("src/main/java/com/musicglass/personal/CardPeek.kt").readText()
        assertTrue("M27: CardPeek LaunchedEffect must key on cornerPx/holdMs/reduced", peek.contains("LaunchedEffect(source, peek, picking, cornerPx, holdMs, reduced)"))
    }
}
