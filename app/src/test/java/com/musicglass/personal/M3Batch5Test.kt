package com.musicglass.personal

import android.content.Context
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.ZonedDateTime

/** M3 batch 5 regressions: lows L1–L3, L8 (OnsetBuilder), L9–L18. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class M3Batch5Test {
    private val context get() = ApplicationProvider.getApplicationContext<Context>()

    @Test fun l1_routeWatchChecksActiveSessionPlayerNotMainPlayer() {
        val rw = File("src/main/java/com/musicglass/personal/RouteWatch.kt").readText()
        val svc = File("src/main/java/com/musicglass/personal/MusicPlaybackService.kt").readText()
        assertTrue("L1: RouteWatch must resolve current player dynamically (e.g. session.player while casting)",
            rw.contains("activePlayer: () -> Player") || rw.contains("playerProvider: () -> Player"))
        assertTrue("L1: MusicPlaybackService must pass session?.player to RouteWatch",
            svc.contains("session?.player"))
    }

    @Test fun l2_l3_queueCoordinatorRestoreSetsCollectionTitleAndCarQueueCancelsBlend() {
        val src = File("src/main/java/com/musicglass/personal/QueueCoordinator.kt").readText()
        assertTrue("L2: QueueCoordinator.restore must set collectionTitle on playlist metadata",
            src.contains(".setTitle(saved.collectionTitle)"))
        assertTrue("L3: QueueCoordinator.carQueue must call audio.cancelBlend() before stopping",
            src.contains("fun carQueue(") && src.substringAfter("fun carQueue(").substringBefore("fun carItem(").contains("audio.cancelBlend()"))
    }

    @Test fun l8_onsetBuilderDownsamplesWithWhileLoopBelow11025Hz() {
        val builder = OnsetBuilder(sampleRate = 4000, channels = 1, startMs = 0L)
        // Feed 1 second of 4 kHz audio (4000 samples); at 4 kHz step = 4000 / 11025 = 0.3628 < 1,
        // so `while` emits ~11025 resampled samples (~35+ flux frames) whereas buggy `if` emits only 4000 (~12 frames).
        val pcm = ShortArray(4000) { i -> (kotlin.math.sin(i * 0.2) * 16000).toInt().toShort() }
        builder.add(pcm, pcm.size)
        val fluxField = OnsetBuilder::class.java.getDeclaredField("flux").apply { isAccessible = true }
        val flux = fluxField.get(builder) as List<*>
        assertTrue("L8: OnsetBuilder at 4 kHz must emit >= 30 flux frames for 1 s, got ${flux.size}", flux.size >= 30)
    }

    @Test fun l9_downloadRepackUpdatesCachedByteSizes() {
        val src = File("src/main/java/com/musicglass/personal/DownloadRepack.kt").readText()
        assertTrue("L9: DownloadRepack must update SQLite bytes/total after replaceAudio",
            src.contains("\"bytes\" to") && src.contains("\"total\" to"))
    }

    @Test fun l10_authAndWebViewHygiene() {
        val psm = File("src/main/java/com/musicglass/personal/ProviderSessionManager.kt").readText()
        assertTrue("L10: refreshAccount must not pass changed cookies to innerTube.replaceSession",
            psm.contains("valid && !changed"))
        assertFalse("L10: signInOutsideLink must reject malformed https URLs without a host (via httpsAddress)",
            signInOutsideLink("https:///no-host"))
        val tp = File("src/main/java/com/musicglass/personal/AndroidStreamTokenProvider.kt").readText()
        assertTrue("L10: AndroidStreamTokenProvider.closed must be @Volatile and dispose must synchronize safely",
            tp.contains("@Volatile private var closed"))
    }

    @Test fun l11_cardSharePngEncodingRunsOffMainThread() {
        val lyrics = File("src/main/java/com/musicglass/personal/LyricsShare.kt").readText()
        assertTrue("L11: LyricShareSheet Share/Save must encode PNG off main thread with Dispatchers.IO",
            lyrics.contains("withContext(Dispatchers.IO)"))
        val stories = File("src/main/java/com/musicglass/personal/EncoreStories.kt").readText()
        assertTrue("L11: EncoreStories share() must build/encode PNG off main thread with Dispatchers.IO",
            stories.contains("withContext(") && stories.contains("Dispatchers.IO"))
    }

    @Test fun l12_inlineQueueAutoScrollCancelTitleMarqueeRtlAndMoodsCr() {
        val queue = File("src/main/java/com/musicglass/personal/InlineQueue.kt").readText()
        assertTrue("L12: InlineQueue must cancel prior autoScroll before launching a new one",
            queue.contains("autoScroll?.cancel()"))
        val marquee = File("src/main/java/com/musicglass/personal/PlayerTitleMarquee.kt").readText()
        assertTrue("L12: PlayerTitleMarquee must handle LayoutDirection.Rtl fade edge",
            marquee.contains("LayoutDirection.Rtl"))
        val moods = File("src/main/java/com/musicglass/personal/Moods.kt").readText()
        assertTrue("L12: Moods must strip \\r from mood names",
            moods.contains("\\r"))
    }

    @Test fun l13_sleepSongDeadlineRearmsOnPausePlayAndSeek() {
        val svc = File("src/main/java/com/musicglass/personal/MusicPlaybackService.kt").readText()
        assertTrue("L13: rearmSleepSong must close deadline when paused",
            svc.contains("if(!player.isPlaying) { if(sleepDeadlineMs>0) sleepTimer.close(); return }"))
        assertTrue("L13: rearmSleepSong must be called on discontinuity and isPlaying changes",
            svc.contains("EVENT_POSITION_DISCONTINUITY) && sleepSongs.onLastSong) rearmSleepSong()") &&
                svc.contains("onIsPlayingChanged") && svc.contains("if(sleepSongs.onLastSong) rearmSleepSong()"))
    }

    @Test fun l14_sabrSpoolDoesNotDoubleMemoryWhenFitAlreadyExists() {
        val spool = SabrSpool(memoryCap = 1024, spillFile = { null })
        // Fill past memoryCap with 20 small 256-byte chunks (total 5120 bytes).
        // Buggy code doubles on every append after cap: 1024 -> 2048 -> 4096 -> ... -> 2^19 = 512 MB (OOM!).
        repeat(20) { spool.append(ByteArray(256) { it.toByte() }) }
        assertEquals(5120L, spool.size)
        val field = SabrSpool::class.java.getDeclaredField("memory").apply { isAccessible = true }
        val buf = field.get(spool) as ByteArray
        assertTrue("L14: memory buffer should stay reasonable (<= 16 KB for 5 KB data), was ${buf.size}", buf.size <= 16_384)
    }

    @Test fun l15_encoreRecapDoesNotSkipWeekOnMondayInMondayFirstLocale() {
        // Sunday 2026-11-22 in a Monday-first locale: week starts Monday 2026-11-16.
        val sunday = LocalDate.of(2026, 11, 22)
        val monday = LocalDate.of(2026, 11, 23)
        // On Monday in a Monday-first locale, encoreRecapDay must NOT shift back to Sunday!
        assertEquals("L15: encoreRecapDay on Monday in Monday-first locale must stay Monday",
            monday, encoreRecapDay(monday, DayOfWeek.MONDAY))
        // On Sunday in a Sunday-first locale, it MUST still shift back to Saturday (the week that just ended).
        assertEquals(LocalDate.of(2026, 11, 21), encoreRecapDay(sunday, DayOfWeek.SUNDAY))
        val recapSrc = File("src/main/java/com/musicglass/personal/EncoreRecap.kt").readText()
        assertTrue("L15: EncoreRecap.schedule must check weekKey against the upcoming Sunday",
            recapSrc.contains("TemporalAdjusters.nextOrSame(DayOfWeek.SUNDAY)"))
    }

    @Test fun l16_equalizerSettingsRejectsNonFiniteManualValues() {
        val parsed = EqualizerSettings.parseManual("NaN,Infinity,-Infinity,3.5,0,0,0,0,0,0")
        assertTrue("L16: parseManual must not pass NaN or Infinity through",
            parsed.all { it.isFinite() })
        assertEquals(0f, parsed[0], 1e-6f)
        assertEquals(0f, parsed[1], 1e-6f)
        assertEquals(0f, parsed[2], 1e-6f)
        assertEquals(3.5f, parsed[3], 1e-6f)
    }

    @Test fun l17_lyricsRepositoryReadsBestAndShownAtAtomically() {
        val src = File("src/main/java/com/musicglass/personal/LyricsRepository.kt").readText()
        assertTrue("L17: best/shownAt must be held atomically via AtomicReference",
            src.contains("AtomicReference<Pair<LyricsDocument?, Long>>"))
    }

    @Test fun l18_tabLensZeroWidthNoNanAndBluetoothSettingsGuarded() {
        val nav = TabLensMotion()
        nav.layout(0f, 0f, 0f, 0f, 0, false)
        nav.down(0f, 100L)
        nav.move(50f, 1f)
        nav.step(116L, 0.016f)
        val f1 = nav.frame()
        assertTrue("L18: TabLensMotion must not produce NaN at zero slot width",
            f1.centerX.isFinite() && f1.width.isFinite() && f1.height.isFinite() && f1.lift.isFinite())
        val kyant = KyantTabMotion()
        kyant.layout(0f, 0f, 0f, 0f, 0f, 0f, 0f, 0, false)
        kyant.down(0f)
        kyant.move(50f)
        kyant.step(0.016f)
        val f2 = kyant.frame()
        assertTrue("L18: KyantTabMotion must not produce NaN at zero slot width",
            f2.centerX.isFinite() && f2.scaleX.isFinite() && f2.scaleY.isFinite())
        val audio = File("src/main/java/com/musicglass/personal/AudioOutputControls.kt").readText()
        assertTrue("L18: ACTION_BLUETOOTH_SETTINGS startActivity must be wrapped in runCatching",
            audio.contains("runCatching") && audio.contains("ACTION_BLUETOOTH_SETTINGS"))
    }
}
