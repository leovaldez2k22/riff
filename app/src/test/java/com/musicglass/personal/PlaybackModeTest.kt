package com.musicglass.personal

import android.net.Uri
import androidx.media3.common.C
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.TransferListener
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** 0.46.0, plan 10.1: Listen and Watch, and a station's sound without its picture. */
@RunWith(RobolectricTestRunner::class)
class PlaybackModeTest {
    @Test fun songsNeverHaveAPicture() {
        assertFalse(takesPicture(live = false, music = true))
        assertEquals("even with a picture left over from something else", PictureStep.Hide, pictureStep(wanted = true, able = false, has = true, apart = false))
    }
    @Test fun aStationChangesItsStreamAndAnEpisodeOnlyStopsItsPicture() {
        assertTrue(takesPicture(live = true, music = true)); assertTrue("an episode", takesPicture(live = false, music = false))
        assertEquals(PictureStep.Reload, pictureStep(wanted = true, able = true, has = false, apart = false))
        assertEquals("a station back to sound", PictureStep.Reload, pictureStep(wanted = false, able = true, has = true, apart = false))
        assertEquals("an episode back to sound", PictureStep.Hide, pictureStep(wanted = false, able = true, has = true, apart = true))
        assertEquals("and to its picture again", PictureStep.Show, pictureStep(wanted = true, able = true, has = true, apart = true))
        assertEquals(PictureStep.Hide, pictureStep(wanted = false, able = true, has = false, apart = false))
    }
    @Test fun onMobileDataEverythingStartsWithSound() { assertTrue(startsWatching(chosen = true, metered = false)); assertFalse(startsWatching(chosen = true, metered = true)); assertFalse(startsWatching(chosen = false, metered = false)) }
    @Test fun theLastChoiceIsKeptApartForStationsAndEpisodes() {
        val context = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.app.Application>()
        PlaybackModes.choose(context, station = true, watching = true)
        assertTrue(PlaybackModes.chosen(context, station = true)); assertFalse(PlaybackModes.chosen(context, station = false))
        PlaybackModes.choose(context, station = true, watching = false)
    }
    @Test fun anAddressForOnlySoundIsAskedWithoutAPlaylistOfPictures() {
        val sound = streamHints(video = false, live = true, download = false, quality = com.metrolist.innertubex.extraction.AudioQuality.HIGH, premium = false)
        assertFalse(sound.allowHls); assertTrue(sound.allowSabr)
        assertTrue(streamHints(video = true, live = true, download = false, quality = com.metrolist.innertubex.extraction.AudioQuality.HIGH, premium = false).allowHls)
    }

    private val address = "https://rr3---sn-a.googlevideo.com/videoplayback?expire=1&source=yt_live_broadcast&itag=140"
    private class Server(var newest: Long, val partMs: Long = 5000) : DataSource {
        val asked = mutableListOf<String>(); private var now: Uri? = null
        override fun open(dataSpec: DataSpec): Long { now = dataSpec.uri; asked += dataSpec.uri.getQueryParameter("sq") ?: "head"; return 0 }
        override fun read(buffer: ByteArray, offset: Int, length: Int) = C.RESULT_END_OF_INPUT
        override fun getUri() = now
        override fun getResponseHeaders() = mapOf("X-Head-Seqnum" to listOf("$newest"), "X-Head-Time-Millis" to listOf("${newest * partMs}"))
        override fun addTransferListener(transferListener: TransferListener) = Unit
        override fun close() { now = null }
    }
    private fun DataSource.text(uri: String): String { open(DataSpec(Uri.parse(uri))); val b = ByteArray(700); val out = java.io.ByteArrayOutputStream()
        while (true) { val n = read(b, 0, b.size); if (n < 0) break; out.write(b, 0, n) }; close(); return out.toString() }
    @Test fun theAddressAnswersWithAPlaylistOfItsParts() {
        var clock = 1000L; val server = Server(5000); val head = LiveHead { clock }; val source = LiveSoundDataSource(server, head)
        val list = source.text(address)
        assertEquals(listOf("head"), server.asked)
        assertTrue(list, list.startsWith("#EXTM3U")); assertTrue(list, "#EXT-X-TARGETDURATION:5\n" in list); assertTrue(list, "#EXTINF:5.000,\n$address&sq=5000\n" in list); assertTrue(list, "#EXT-X-MEDIA-SEQUENCE:4983\n" in list)
        assertFalse("never a part that does not exist yet", "&sq=5001" in list)
        // Ten seconds later two more parts exist, and no question is needed to know it.
        clock += 10_000; assertTrue("&sq=5002\n" in source.text(address)); assertEquals(1, server.asked.size)
        // A part is fetched as it is, and what it says is taken over.
        server.newest = 5001; source.open(DataSpec(Uri.parse("$address&sq=5000"))); source.close()
        assertEquals("5000", server.asked.last()); assertFalse("&sq=5002" in source.text(address))
        clock += 120_000; source.text(address); assertEquals("after a long pause it asks again", "head", server.asked.last())
    }
    @Test fun shortPartsMakeALongerList() {
        val clock = 0L; val list = LiveSoundDataSource(Server(90_000, 1000), LiveHead { clock }).text(address)
        assertTrue(list, "#EXT-X-TARGETDURATION:1\n" in list); assertEquals(90, Regex("#EXTINF:1[.]000").findAll(list).count())
    }
    @Test fun onlyTheSoundOfALiveStreamIsTreatedSo() {
        assertTrue(isLiveSound(Uri.parse(address))); assertFalse(isLiveSound(Uri.parse("https://rr3---sn-a.googlevideo.com/videoplayback?itag=140&source=youtube")))
        assertFalse(isLiveSound(Uri.parse("https://manifest.googlevideo.com/api/manifest/hls_variant/x?source=yt_live_broadcast")))
    }
    @Test fun withoutSoundAloneTheCheapestWithGoodSoundComesFirst() { assertTrue(goodSound("mp4a.40.2,avc1.4D401E")); assertFalse(goodSound("mp4a.40.5,avc1.42C00B")); assertFalse(goodSound(null)) }
    @Test fun podcastEpisodeRequestsVideoOnInitialLoadWhenWatchIsOn() {
        fun item(music: Boolean, live: Boolean = false) = androidx.media3.common.MediaItem.Builder().setMediaId("yt:fxep0000001")
            .setMediaMetadata(androidx.media3.common.MediaMetadata.Builder().setExtras(android.os.Bundle().apply {
                putBoolean("music", music); putBoolean("live", live); putBoolean("video", false)
            }).build()).build()
        assertTrue(shouldResolveVideoOnLoad(item(music = false), watchPicture = true))
        assertFalse(shouldResolveVideoOnLoad(item(music = false), watchPicture = false))
        assertFalse(shouldResolveVideoOnLoad(item(music = true), watchPicture = true))
    }
    @Test fun manualQualitySwitchFlushesHlsOrReloadsDirectStreamImmediately() {
        assertEquals(QualitySwitchAction.FlushSeek, qualitySwitchAction(wanted = true, able = true, has = true, qualityChanged = true, hls = true))
        assertEquals(QualitySwitchAction.ReloadStream, qualitySwitchAction(wanted = true, able = true, has = true, qualityChanged = true, hls = false))
        assertEquals(QualitySwitchAction.None, qualitySwitchAction(wanted = true, able = true, has = true, qualityChanged = false, hls = true))
        assertEquals(QualitySwitchAction.None, qualitySwitchAction(wanted = false, able = true, has = true, qualityChanged = true, hls = false))
    }
}
