package com.musicglass.desktop
import com.musicglass.desktop.automix.*
import org.junit.Assert.*
import org.junit.Test
class TransitionEligibilityTest {
    @Test fun crossfadeStartsOnlyNearTheEndOfAnEligibleSong() {
        fun start(position: Long, duration: Long = 200_000, hasNext: Boolean = true, repeatOne: Boolean = false,
            skip: Boolean = false, sleep: Boolean = false, playing: Boolean = true) =
            shouldStartCrossfade(6_000, position, duration, playing, hasNext, repeatOne, skip, sleep)
        assertTrue(start(195_000))
        assertFalse(start(190_000))
        assertFalse(start(199_000)) // Too late to blend smoothly.
        assertFalse(start(195_000, hasNext = false))
        assertFalse(start(195_000, repeatOne = true))
        assertFalse(start(195_000, skip = true))
        assertFalse(start(195_000, sleep = true))
        assertFalse(start(195_000, playing = false))
        assertFalse(start(15_000, duration = 20_000)) // Too short to fade.

    }

    @Test fun shortDurationsRemainEligibleAfterSeekingSevenSecondsBeforeTheEnd() {
        for(seconds in 1..3) {
            val fade=seconds*1000L
            assertTrue(shouldPrepareCrossfade(fade,193_000,200_000,true,true,false,false,false))
            assertTrue(shouldStartCrossfade(fade,200_000-fade,200_000,true,true,false,false,false))
            assertFalse(shouldStartCrossfade(fade,200_000,200_000,true,true,false,false,false))
        }
    }

    @Test fun preparationHasTimeToResolveAndBufferBeforeTheAudibleFade() {
        assertTrue(shouldPrepareCrossfade(6000,164_000,200_000,true,true,false,false,false))
        assertFalse(shouldStartCrossfade(6000,164_000,200_000,true,true,false,false,false))
        assertFalse(shouldPrepareCrossfade(6000,150_000,200_000,true,true,false,false,false))
        assertFalse(shouldPrepareCrossfade(6000,199_000,200_000,true,true,false,false,false))
        assertFalse(shouldPrepareCrossfade(6000,164_000,200_000,true,true,false,true,false))
        assertFalse(shouldPrepareCrossfade(6000,164_000,200_000,true,true,false,false,true))
        assertFalse(shouldPrepareCrossfade(6000,164_000,200_000,false,true,false,false,false))
        assertFalse(shouldPrepareCrossfade(6000,164_000,200_000,true,false,false,false,false))
    }
 @Test fun completeSourceFlagsHaveIndependentSkipReasons(){
  assertFalse(transitionSkips(TransitionHints()))
  for(h in listOf(TransitionHints(isMusic=false),TransitionHints(isLive=true),TransitionHints(isVideo=true),TransitionHints(supportedSource=false)))assertTrue(transitionSkips(h))
  assertFalse(transitionSkips(TransitionHints(classical=true,album="Album",trackNumber=2)))
 }
}
