package com.musicglass.desktop

import java.net.URI
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** Owner, 11 December 2026: Apple's animated covers are HLS over one fragmented MP4, which is what the desktop plays. */
class AnimatedHlsCoverTest {
    private val base = URI("https://mvod.itunes.apple.com/a/b/master.m3u8")

    @Test fun theTallestH264VariantThatFitsIsPicked() {
        val master = """
            #EXTM3U
            #EXT-X-STREAM-INF:AVERAGE-BANDWIDTH=1,BANDWIDTH=900,CODECS="hvc1.2.20000000.L123.B0",RESOLUTION=1080x1080
            hevc_1080.m3u8
            #EXT-X-STREAM-INF:AVERAGE-BANDWIDTH=1,BANDWIDTH=5000,CODECS="avc1.640020",RESOLUTION=1080x1080
            big_1080.m3u8
            #EXT-X-STREAM-INF:AVERAGE-BANDWIDTH=1,BANDWIDTH=3000,CODECS="avc1.640020",RESOLUTION=1080x1080
            small_1080.m3u8
            #EXT-X-STREAM-INF:AVERAGE-BANDWIDTH=1,BANDWIDTH=9000,CODECS="avc1.640020",RESOLUTION=2160x2160
            uhd.m3u8
        """.trimIndent()
        assertEquals(URI("https://mvod.itunes.apple.com/a/b/small_1080.m3u8"), pickH264Variant(base, master, 1080))
    }

    @Test fun byteRangesOfOneFileGiveThatFile() {
        val media = """
            #EXTM3U
            #EXT-X-MAP:URI="clip-.mp4",BYTERANGE="985@0"
            #EXTINF:2.8,
            #EXT-X-BYTERANGE:1102527@985
            clip-.mp4
            #EXTINF:2.8,
            #EXT-X-BYTERANGE:1400922@1103512
            clip-.mp4
            #EXT-X-ENDLIST
        """.trimIndent()
        assertEquals(URI("https://mvod.itunes.apple.com/a/b/clip-.mp4"), singleFileOf(base, media))
    }

    @Test fun separateSegmentFilesAreNotOneFile() {
        val media = "#EXTM3U\n#EXTINF:2,\na.ts\n#EXTINF:2,\nb.ts\n#EXT-X-ENDLIST"
        assertNull(singleFileOf(base, media))
    }
}
