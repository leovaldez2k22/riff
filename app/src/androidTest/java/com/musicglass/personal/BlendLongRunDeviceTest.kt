package com.musicglass.personal

import android.app.Notification
import android.app.NotificationManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.SystemClock
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.*
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File

/**
 * Automix 4.2, G2's open parts: blend after blend through the real service for at least [minMinutes] and [blends]
 * blends, on songs copied by hand into the app's private `files/longrun` folder (adb cannot hand it files in its external folder) (none are in the repository). Each song
 * is moved to 35 s before its end, so a blend comes about every half minute. After each blend: the next song is the
 * one playing, it plays without an error, the volume is back, and the session and the notification name it.
 * Run by hand with media at 0: `-e blends 60 -e minutes 30`. Results also go to `files/longrun-result.txt`.
 */
@androidx.annotation.OptIn(markerClass=[androidx.media3.common.util.UnstableApi::class])
class BlendLongRunDeviceTest {
    @Test fun blendAfterBlendForHalfAnHour()=runBlocking {
        val instrumentation=InstrumentationRegistry.getInstrumentation()
        val context=instrumentation.targetContext
        val args=InstrumentationRegistry.getArguments()
        val blends=args.getString("blends")?.toIntOrNull()?:60
        val minMinutes=args.getString("minutes")?.toLongOrNull()?:30
        // Bring MainActivity to the foreground first: vivo/iQOO freezes background instrumentation processes (~12 s)
        // even during adb-reverse song transfer, which stalls fetchSongs mid-stream.
        val activity=instrumentation.startActivitySync(Intent(context,MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        instrumentation.runOnMainSync {activity.window.addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)}
        // A shrunk, non-debuggable build (shape C's release check) has no run-as: the songs come over adb reverse.
        try {
            args.getString("songsPort")?.toIntOrNull()?.let {fetchSongs(it,File(context.filesDir,"longrun"))}
        } catch(t:Throwable) {
            withContext(Dispatchers.Main) {activity.finish()}
            throw t
        }
        val songs=File(context.filesDir,"longrun").listFiles {f->f.name.endsWith(".m4a")}.orEmpty()
            .sortedBy {it.name}.shuffled(java.util.Random(42))
        if(songs.size<=blends) {
            withContext(Dispatchers.Main) {activity.finish()}
            assumeTrue("songs copied to files/longrun",false)
        }
        // A fresh preview install (songsPort) has no saved queue to borrow.
        val saved=if(args.getString("songsPort")!=null) null else phoneSavedQueue(context)
        val fadePrefs=context.getSharedPreferences(CROSSFADE_PREFS,Context.MODE_PRIVATE)
        val originalFade=fadePrefs.all.toMap()
        val collections=context.getSharedPreferences("music_collections",Context.MODE_PRIVATE)
        val originalHistory=collections.getBoolean("history_enabled",true)
        val notifications=context.getSystemService(NotificationManager::class.java)
        val result=File(context.filesDir,"longrun-result.txt").apply {writeText("")}
        fun note(line:String) {result.appendText("${System.currentTimeMillis()} $line\n");instrumentation.sendStatus(0,Bundle().apply {putString("longrun",line)})}
        var controller:MediaController?=null
        val problems=mutableListOf<String>()
        fun restoredItem(item:SavedQueueItem)=MediaItem.Builder().setMediaId(item.mediaId)
            .setUri(if(item.mediaId.startsWith("yt:")) "catalog://${item.mediaId.removePrefix("yt:")}" else item.localUri)
            .setMediaMetadata(MediaMetadata.Builder().setTitle(item.title).setArtist(item.artist).setAlbumTitle(item.album)
                .setArtworkUri(item.artworkUrl?.let(Uri::parse)).setExtras(Bundle().apply {
                    putString("artistId",item.artistId);putString("albumId",item.albumId)
                    putBoolean("live",item.live);putBoolean("video",item.live);putBoolean("music",item.music)
                }).build()).build()
        suspend fun <T> main(block:()->T)=withContext(Dispatchers.Main) {block()}
        suspend fun waitFor(ms:Long,predicate:()->Boolean):Boolean {
            val end=SystemClock.elapsedRealtime()+ms
            while(SystemClock.elapsedRealtime()<end) {if(main(predicate)) return true;delay(50)}
            return false
        }
        try {
            val player=withContext(Dispatchers.IO) {MediaController.Builder(context,
                SessionToken(context,ComponentName(context,MusicPlaybackService::class.java))).buildAsync().get(20,java.util.concurrent.TimeUnit.SECONDS)}
            controller=player
            val items=songs.mapIndexed {i,f->MediaItem.Builder().setMediaId("local:${900_000_000+i}").setUri(Uri.fromFile(f))
                .setMediaMetadata(MediaMetadata.Builder().setTitle("Long run ${f.nameWithoutExtension}").setArtist("Device verification")
                    .setExtras(Bundle().apply {putBoolean("music",true);putString("videoUri",null)}).build()).build()}
            main {
                collections.edit().putBoolean("history_enabled",false).commit()
                fadePrefs.edit().putBoolean("enabled",true).putInt("seconds",6).putString(BLEND_MODE_KEY,BlendMode.Smart.wire).commit()
                player.stop();player.repeatMode=Player.REPEAT_MODE_OFF;player.shuffleModeEnabled=false;player.volume=.8f
                player.setMediaItems(items,0,0);player.prepare();player.play()
            }
            assertTrue("first song plays",waitFor(30_000) {player.isPlaying})
            val began=SystemClock.elapsedRealtime()
            var done=0
            var index=0
            note("start songs=${songs.size} blends=$blends minutes=$minMinutes")
            while(index<items.size-1 && (done<blends || SystemClock.elapsedRealtime()-began<minMinutes*60_000)) {
                val title=items[index].mediaMetadata.title.toString()
                if(!waitFor(20_000) {player.currentMediaItemIndex==index && player.duration>40_000 && player.isPlaying}) {
                    problems+="song $index ($title) never played: index=${main {player.currentMediaItemIndex}} error=${main {player.playerError?.errorCodeName}}"
                    note(problems.last()); break
                }
                main {player.seekTo(player.duration-35_000)}
                if(!waitFor(60_000) {SongCrossfadeState.active!=null && player.currentMediaItemIndex==index+1}) {
                    val now=main {"index=${player.currentMediaItemIndex} playing=${player.isPlaying} error=${player.playerError?.errorCodeName}"}
                    problems+="no blend out of song $index ($title): $now"; note(problems.last())
                    // Carry on from wherever the player is, if it is still going.
                    index=main {player.currentMediaItemIndex}; if(!main {player.isPlaying}) break; continue
                }
                val blend=main {SongCrossfadeState.active!!}
                if(blend.outgoing.title!=title) problems+="blend $done: outgoing ${blend.outgoing.title}, expected $title"
                if(!waitFor(30_000) {SongCrossfadeState.active!==blend}) problems+="blend $done never ended"
                val incoming=items[index+1].mediaMetadata.title.toString()
                val settled=waitFor(3_000) {player.volume>.799f && player.isPlaying && player.playerError==null &&
                    player.currentMediaItemIndex==index+1 && player.mediaMetadata.title?.toString()==incoming}
                val shown=waitFor(5_000) {notifications.activeNotifications.any {it.notification.extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()==incoming}}
                if(!settled) problems+="after blend $done: ${main {"index=${player.currentMediaItemIndex} playing=${player.isPlaying} volume=${player.volume} error=${player.playerError?.errorCodeName} title=${player.mediaMetadata.title}"}}"
                if(!shown) problems+="after blend $done: the notification does not name $incoming"
                done++; index++
                note("blend $done ok=${settled && shown} duration=${blend.durationMs}ms minutes=${(SystemClock.elapsedRealtime()-began)/60_000}")
            }
            note("end blends=$done minutes=${(SystemClock.elapsedRealtime()-began)/60_000} problems=${problems.size}")
            problems.forEach {note("problem $it")}
            assertTrue("blends: $done",done>=blends)
            assertTrue(problems.joinToString("\n"),problems.isEmpty())
        } finally {
            withContext(Dispatchers.Main) {
                controller?.let {player->
                    player.pause();player.stop();player.volume=1f
                    if(saved!=null) {player.setMediaItems(saved.queue.map(::restoredItem),saved.index,saved.positionMs)
                        player.repeatMode=saved.repeat;player.shuffleModeEnabled=saved.shuffle
                        player.setPlaylistMetadata(MediaMetadata.Builder().setTitle(saved.collectionTitle).build())}
                    else player.clearMediaItems()
                    player.release()
                }
                fadePrefs.edit().clear().apply {originalFade.forEach {(k,v)->when(v) {
                    is Boolean->putBoolean(k,v);is Int->putInt(k,v);is Long->putLong(k,v);is Float->putFloat(k,v);is String->putString(k,v)}}}.commit()
                collections.edit().putBoolean("history_enabled",originalHistory).commit()
                activity.finish()
            }
        }
    }
}

/**
 * Songs from `artifacts/device/day-2026-11-22/serve_songs.py` over `adb reverse`, one per connection (a single long
 * transfer stalled on the phone, 22 Nov): the song's index, then its name, size and bytes; an empty name ends it.
 */
private fun fetchSongs(port:Int,dir:File) {
    dir.mkdirs()
    val buffer=ByteArray(1 shl 16)
    var index=0
    while(true) {
        var name:String?=null
        for(attempt in 1..3) {
            try {
                java.net.Socket().use {socket->
                    socket.connect(java.net.InetSocketAddress("127.0.0.1",port),10_000);socket.soTimeout=30_000
                    java.io.DataOutputStream(socket.getOutputStream()).apply {writeInt(index);flush()}
                    val input=java.io.DataInputStream(java.io.BufferedInputStream(socket.getInputStream()))
                    val got=input.readUTF()
                    if(got.isNotEmpty()) {
                        var left=input.readLong()
                        File(dir,got).outputStream().use {out->
                            while(left>0) {val n=input.read(buffer,0,minOf(buffer.size.toLong(),left).toInt());check(n>0);out.write(buffer,0,n);left-=n}
                        }
                    }
                    name=got
                }
                break
            } catch(e:java.io.IOException) {if(attempt==3) throw e}
        }
        if(name.isNullOrEmpty()) break
        index++
    }
}
