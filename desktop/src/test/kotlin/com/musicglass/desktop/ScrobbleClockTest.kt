package com.musicglass.desktop
import org.junit.Test
import kotlin.test.*
class ScrobbleClockTest {
    @Test fun clockAnchorsCountOnceSeeksEarnNothingAndARepeatStartsANewPlay() {
        var wall=1800000000000L;val counter=ScrobbleClockCounter{wall};val play=scrobbleFixture(ms=60000);var nanos=1L;var position=0L;var epoch=1L;var cycle=0L
        fun sample(playing:Boolean=true,step:Long=5000):ScrobblePlay? {wall+=step;nanos+=step*1000000;return counter.sample(ScrobbleClockSample("entry",cycle,epoch,nanos,position,playing),play)}
        sample();repeat(3){position+=5000;assertNull(sample())};assertEquals(15000L,counter.meter.heardMs)
        epoch++;position=50000;assertNull(sample());assertEquals(15000L,counter.meter.heardMs)
        sample(false);position=0;sample(false);sample(true);assertEquals(15000L,counter.meter.heardMs)
        val first=(1..3).mapNotNull{position+=5000;sample()}.single();assertEquals(30000L,counter.meter.heardMs);assertNull(sample())
        cycle++;epoch++;position=0;assertNull(sample());val again=(1..6).mapNotNull{position+=5000;sample()}.single();assertNotEquals(first.id,again.id)
    }
    @Test fun aPausedLoadDoesNotBackdateTheStartOrEarnWallTime() {
        var now=100000L;val c=ScrobbleClockCounter{now};val p=scrobbleFixture(ms=40000)
        c.sample(ScrobbleClockSample("e",0,1,1,0,false),p);assertNull(c.meter.play)
        now+=60000;c.sample(ScrobbleClockSample("e",0,1,60000000001,0,true),p);assertEquals(now,c.meter.play!!.startedAtMs);assertEquals(0L,c.meter.heardMs)
        c.sample(ScrobbleClockSample("e",0,1,65000000001,5000,true),p);assertEquals(5000L,c.meter.heardMs)
    }
    @Test fun onlyEligibleMetadataCanBecomeAPlayAndDownloadsKeepTheirPublicIdentity() {
        val song=EmptyDesktopTrack.copy(id="youtube:Ab-_12345cd",scope="guest",title="Song",artist="Band",durationMs=60000,sourcePath="C:/download.opus")
        assertFalse(scrobblePlay(song,"guest")!!.device);assertEquals("Ab-_12345cd",scrobblePlay(song,"guest")!!.videoId)
        for(s in listOf(song.copy(isLive=true),song.copy(isEpisode=true),song.copy(artist=""),song.copy(id="unsupported",sourcePath=null),song.copy(scope="account_other")))assertNull(scrobblePlay(s,"guest"))
        assertTrue(scrobblePlay(song.copy(id="local:1"),"guest")!!.device)
    }
}
