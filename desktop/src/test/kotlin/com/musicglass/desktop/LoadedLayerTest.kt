package com.musicglass.desktop

import kotlinx.coroutines.flow.MutableSharedFlow
import org.junit.Test
import kotlin.test.*

/** R3.17 part B: the seek bar's loaded layer in content time. */
class LoadedLayerTest {
    @Test fun halfTheBytesOfASongIsHalfItsLength() {
        assertEquals(100_000L,loadedLayerMs(200_000,"network",500,1000))
        assertEquals(50_000L,loadedLayerMs(200_000,"network",1,4))
    }

    @Test fun aLocalFileOrACompleteDownloadIsFullyLoaded() {
        assertEquals(200_000L,loadedLayerMs(200_000,"local",null,null))
        assertEquals(200_000L,loadedLayerMs(200_000,"local",1,1))
    }

    @Test fun aLiveStreamAndUnknownValuesHaveNoLayer() {
        assertNull(loadedLayerMs(200_000,"live",1,2))
        assertNull(loadedLayerMs(0,"network",1,2),"no duration")
        assertNull(loadedLayerMs(200_000,"network",null,2),"loaded bytes unknown")
        assertNull(loadedLayerMs(200_000,"network",1,null),"total unknown")
        assertNull(loadedLayerMs(200_000,"network",1,0))
    }

    @Test fun aStreamThatHasNotFinishedHasNoLoadedLengthYet() {
        val directory=kotlin.io.path.createTempDirectory("riff-loaded-").toFile()
        val source=GrowingMediaByteSource(directory,200_000,MutableSharedFlow())
        try {
            assertEquals(-1L,source.length())
            assertNull(source.loadedThroughByte())
            assertNull(source.byteLength())
        } finally {source.close();directory.deleteRecursively()}
    }
}
