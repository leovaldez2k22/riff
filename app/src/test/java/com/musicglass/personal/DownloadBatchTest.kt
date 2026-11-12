package com.musicglass.personal

import android.content.Context
import android.os.Bundle
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import java.io.File
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[36])
class DownloadBatchTest {
    private fun store()=OfflineMusicStore::class.java.getDeclaredConstructor(Context::class.java).apply {isAccessible=true}
        .newInstance(RuntimeEnvironment.getApplication())
    private fun track(id:String)=ProviderTrack(id,"Song","Artist")
    private fun bundle(store:OfflineMusicStore,scope:String,id:String) {
        val dir=store.directory(scope,id).apply {mkdirs()}
        File(dir,"audio.media").writeBytes(byteArrayOf(1,2,3,4));File(dir,"ready").writeText("4")
        File(dir,"artwork").writeText("art");File(dir,"lyrics.json").writeText("lyrics")
        store.update(scope,id,"state" to "complete","bytes" to 4L)
    }
    @Test fun playlistDownloadDeduplicatesAndKeepsCompletedAndActiveSongs() {
        val store=store();val scope="batch"
        val ready=track("download001");val active=track("download002");val fresh=track("download003")
        store.enqueue(ready,scope=scope);bundle(store,scope,ready.videoId)
        store.enqueue(active,scope=scope);assertNotNull(store.beginDownload(scope,active.videoId))
        val count=store.enqueueSongs(listOf(ready,active,fresh,fresh,track("download004").copy(isLive=true),track("download005").copy(isMusic=false)),scope)
        assertEquals(3,count);assertEquals(3,store.rows(scope).size)
        assertEquals("complete",store.song(scope,ready.videoId)?.state)
        assertEquals("resolving",store.song(scope,active.videoId)?.state)
        assertEquals("queued",store.song(scope,fresh.videoId)?.state)
        assertNotNull(store.audio(scope,ready.videoId));assertTrue(store.rows(scope).all {it.pinned})
    }
    @Test fun aLargePlaylistIsEnqueuedInOneChange() {
        // Roadmap 3.3.3: one transaction and one notification, not three a song.
        val store=store().also {it.startupReport};val scope="large"
        val before=store.revision.value
        assertEquals(500,store.enqueueSongs((1..500).map {track("big%08d".format(it))},scope))
        assertEquals(500,store.rows(scope).size);assertTrue(store.rows(scope).all {it.pinned && it.state=="queued"})
        assertEquals("one revision change for the whole playlist",before+1,store.revision.value)
        val paused=store.revision.value
        assertEquals(500,store.pauseManual(scope));assertEquals(paused+1,store.revision.value)
    }
    @Test fun progressListeningAndLyricsEachRaiseTheirOwnSignal() {
        // Roadmap 3.3.1: a transfer's bytes move one row; a play of a listed song is not a membership change.
        val store=store().also {it.startupReport};val scope="signals";val song=track("signal00001")
        store.enqueue(song,scope=scope);val generation=store.beginDownload(scope,song.videoId)!!
        assertTrue(store.updateDownload(scope,song.videoId,generation,"state" to "transferring","total" to 2_000_000L,"bytes" to 0L))
        val listing=store.revision.value
        assertTrue(store.updateDownload(scope,song.videoId,generation,"bytes" to 512_000L))
        assertEquals("progress alone re-queries nothing",listing,store.revision.value)
        assertEquals(512_000L,store.progress.value["$scope/${song.videoId}"])
        assertEquals("what is used counts the bytes so far",512_000L,store.usedBytes(scope))
        val stats=store.statsRevision.value
        store.remember(song,scope)
        assertEquals(listing,store.revision.value);assertEquals(stats+1,store.statsRevision.value)
        val lyrics=store.lyricsRevision.value
        assertTrue(store.updateDownload(scope,song.videoId,generation,"lyrics" to "available"))
        assertEquals(listing,store.revision.value);assertEquals(lyrics+1,store.lyricsRevision.value)
        assertTrue(store.updateDownload(scope,song.videoId,generation,"state" to "validating","bytes" to 4L))
        assertEquals(listing+1,store.revision.value)
        assertNull("a state change carries the bytes itself",store.progress.value["$scope/${song.videoId}"])
    }
    @Test fun finishedSongsCountEveryFileInTheirFolder() {
        val store=store().also {it.startupReport};val scope="sizes";val song=track("sizes000001")
        store.enqueue(song,scope=scope);bundle(store,scope,song.videoId)
        // audio.media 4, ready 1, artwork 3, lyrics.json 6
        assertEquals(14L,store.usedBytes(scope));assertEquals(14L,store.song(scope,song.videoId)?.size)
        assertEquals(4L to 1,store.completeTotals(scope))
        store.hideUntilRemoved(scope,song.videoId)
        assertEquals(0L,store.usedBytes(scope,shownOnly=true));assertEquals(14L,store.usedBytes(scope))
        store.unhide(scope,song.videoId);store.remove(scope,song.videoId)
        assertEquals(0L,store.usedBytes(scope))
    }
    @Test fun deleteAllCancelsPendingWorkRemovesBundlesAndPreservesOtherAccountsAndHistory() {
        val store=store();val scope="delete"
        store.enqueue(track("delete00001"),scope=scope);bundle(store,scope,"delete00001")
        store.update(scope,"delete00001","lastPlayed" to 500L,"plays" to 3)
        store.enqueue(track("delete00002"),scope=scope);val ticket=store.beginDownload(scope,"delete00002")!!
        store.enqueue(track("delete00001"),scope="other");bundle(store,"other","delete00001")
        store.removeAll(scope)
        assertTrue(store.rows(scope).all {it.state=="metadata" && it.excluded && !it.pinned && it.bytes==0L})
        assertFalse(store.directory(scope,"delete00001").exists())
        assertNull(store.beginDownload(scope,"delete00002"))
        assertFalse(store.updateDownload(scope,"delete00002",ticket,"state" to "assets"))
        assertFalse(store.updateDownload(scope,"delete00001",0,"state" to "complete"))
        assertEquals(500L,store.song(scope,"delete00001")?.lastPlayed);assertEquals(3,store.song(scope,"delete00001")?.plays)
        assertNotNull(store.audio("other","delete00001"))
    }
    @Test fun frostAndRefractionHaveIndependentPersistedIntensities() {
        val context=RuntimeEnvironment.getApplication()
        val settings=AccessibilitySettings(context)
        settings.updateGlassIntensity(.3f);settings.updateFrostedIntensity(1.4f)
        val restored=AccessibilitySettings(context)
        assertEquals(.3f,restored.glassIntensity,0f);assertEquals(1.4f,restored.frostedIntensity,0f)
        restored.updateGlassIntensity(0f);assertEquals(1.4f,restored.frostedIntensity,0f)
    }
    @Test fun frostedGlassIsOnUntilTheOwnerTurnsItOff() {
        // Q18-049: on by default; a choice made in Settings is kept. Owner, 10 Nov: glass 150 %, frost 10 %.
        val context=RuntimeEnvironment.getApplication()
        context.getSharedPreferences("accessibility_display",Context.MODE_PRIVATE).edit().remove("frosted_glass").remove("frosted_intensity").commit()
        assertTrue(AccessibilitySettings(context).frostedGlass)
        assertEquals(FROSTED_INTENSITY_DEFAULT,AccessibilitySettings(context).frostedIntensity,0f)
        context.getSharedPreferences("accessibility_display",Context.MODE_PRIVATE).edit().remove("glass_intensity").commit()
        assertEquals(1.5f,AccessibilitySettings(context).glassIntensity,0f)
        AccessibilitySettings(context).updateFrostedGlass(false)
        assertFalse(AccessibilitySettings(context).frostedGlass)
    }
    @Test fun nullVideoUriOnResolvedAudioDoesNotDisableCrossfade() {
        fun item(extras:Bundle)=MediaItem.Builder().setMediaId("yt:download001")
            .setMediaMetadata(MediaMetadata.Builder().setExtras(extras).build()).build()
        val audio=Bundle().apply {putString("videoUri",null);putBoolean("video",false);putBoolean("music",true)}
        assertTrue(audio.containsKey("videoUri"));assertFalse(crossfadeSkipsItem(item(audio)))
        assertTrue(crossfadeSkipsItem(item(Bundle(audio).apply {putString("videoUri","https://example.com/video")})))
        assertTrue(crossfadeSkipsItem(item(Bundle(audio).apply {putBoolean("live",true)})))
        assertTrue(crossfadeSkipsItem(item(Bundle(audio).apply {putBoolean("music",false)})))
    }
}
