package com.musicglass.desktop

import com.musicglass.data.*
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.*
import org.junit.Test
import kotlin.test.*

/**
 * Task 12.3: one request-counting fake per Phase 12 network client. While a feature's setting or gate is off, its fake
 * counts no request. The hosts themselves are listed in docs/privacy.md ("Windows Phase 12 network hosts").
 */
class Phase12NetworkGateTest {
    /** Scrobbling (Task 12.10): nothing goes to ListenBrainz or Last.fm until connected, enabled, and history is on. */
    @Test fun scrobblingSendsNothingWhileItIsOff()=runBlocking {
        ScrobbleRuntimeRig().use{r->
            r.outbox.add(ScrobbleService.ListenBrainz,r.play("a"))
            r.runtime.engine.sendDue();assertEquals(0,r.http.sent.size,"not connected")
            r.settings.connect(ScrobbleService.ListenBrainz,"Fixture","fake-token-123")
            r.settings.setEnabled(ScrobbleService.ListenBrainz,false);r.runtime.engine.sendDue();assertEquals(0,r.http.sent.size,"connected but turned off")
            r.settings.setEnabled(ScrobbleService.ListenBrainz,true);r.runtime.historyChanged(false)
            r.runtime.engine.sendDue();assertEquals(0,r.http.sent.size,"history off")
            r.runtime.historyChanged(true);r.runtime.engine.sendDue()
            assertEquals(1,r.http.sent.size,"the same fake does count a send once everything is on")
        }
    }

    /** Most replayed (Task 12.6) has no setting on Android or here; its gates are a network link and a real song. */
    @Test fun mostReplayedAsksNothingOfflineOrForNoSong()=runBlocking {
        val asked=AtomicInteger()
        val http=ReplayNextHttp{asked.incrementAndGet();ReplayReply(404,byteArrayOf())}
        ReplayPeaks(http,online={false}).use{peaks->
            assertNull(peaks.lookup("abcdefghijk",200_000));assertEquals(0,asked.get(),"offline")
        }
        ReplayPeaks(ReplayNextHttp{asked.incrementAndGet();ReplayReply(404,byteArrayOf())},online={true}).use{peaks->
            assertNull(peaks.lookup("local:song.flac",200_000));assertNull(peaks.lookup("abcdefghijk",0))
            assertEquals(0,asked.get(),"a local file or a song without a length")
            peaks.lookup("abcdefghijk",200_000);assertEquals(1,asked.get(),"the same fake counts a real lookup")
        }
    }

    /** About this song (Task 12.18): no MusicBrainz, Wikidata or Wikipedia client exists until the panel asks. */
    @Test fun aboutThisSongMakesNoClientUntilOpened() {
        val made=AtomicInteger()
        val dir=kotlin.io.path.createTempDirectory("riff-background-gate-").toFile()
        try {
            DesktopSongBackground(dir){made.incrementAndGet();MetadataHttp({error("no request expected")})}.close()
            assertEquals(0,made.get())
        } finally { dir.deleteRecursively() }
    }
}
