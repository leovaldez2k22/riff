package com.musicglass.desktop

import androidx.compose.ui.graphics.ImageBitmap
import kotlinx.serialization.json.Json
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ScreenAcceptanceRound1Test {

    @Test
    fun albumTracksInheritArtistArtistIdAndCoverFromStraplineTextOne() {
        val raw = """
            {
              "contents": {
                "twoColumnBrowseResultsRenderer": {
                  "tabs": [{
                    "tabRenderer": {
                      "content": {
                        "sectionListRenderer": {
                          "contents": [{
                            "musicResponsiveHeaderRenderer": {
                              "title": {"runs": [{"text": "Disco Elysium (Original Soundtrack)"}]},
                              "subtitle": {"runs": [{"text": "Album"}, {"text": " • "}, {"text": "2019"}]},
                              "straplineTextOne": {
                                "runs": [{
                                  "text": "Sea Power",
                                  "navigationEndpoint": {"browseEndpoint": {"browseId": "UCseapower000000000001"}}
                                }]
                              },
                              "thumbnail": {
                                "musicThumbnailRenderer": {
                                  "thumbnail": {
                                    "thumbnails": [{"url": "https://lh3.googleusercontent.com/disco=w544-h544-l90-rj", "width": 544}]
                                  }
                                }
                              }
                            }
                          }]
                        }
                      }
                    }
                  }],
                  "secondaryContents": {
                    "sectionListRenderer": {
                      "contents": [{
                        "musicShelfRenderer": {
                          "contents": [{
                            "musicResponsiveListItemRenderer": {
                              "flexColumns": [
                                {"musicResponsiveListItemFlexColumnRenderer": {"text": {"runs": [{"text": "Instrument of Surrender", "navigationEndpoint": {"watchEndpoint": {"videoId": "discotrack1"}}}]}}},
                                {"musicResponsiveListItemFlexColumnRenderer": {"text": {"runs": []}}},
                                {"musicResponsiveListItemFlexColumnRenderer": {"text": {"runs": [{"text": "2.4M plays"}]}}}
                              ],
                              "index": {"runs": [{"text": "1"}]}
                            }
                          }]
                        }
                      }]
                    }
                  }
                }
              }
            }
        """.trimIndent()
        val page = parseDesktopCatalogPage(Json.parseToJsonElement(raw), albumId = "MPREb_disco01")
        assertEquals("Sea Power", page.artistName)
        assertEquals("UCseapower000000000001", page.artistId)
        val track = assertNotNull(page.cards.singleOrNull())
        assertEquals("Instrument of Surrender", track.title)
        assertEquals("Sea Power", track.subtitle)
        assertEquals("UCseapower000000000001", track.artistId)
        assertEquals("Disco Elysium (Original Soundtrack)", track.album)
        assertEquals("MPREb_disco01", track.albumId)
        assertEquals("https://lh3.googleusercontent.com/disco=w544-h544-l90-rj", track.artworkUrl)
        assertEquals(1, track.trackNumber)
        val song = track.song()
        assertEquals("Sea Power", song.artist)
        assertEquals("UCseapower000000000001", song.artistId)
    }

    @Test
    fun albumSubtitleNeverMistakesReleaseYearForArtist() {
        val raw = """
            {
              "header": {
                "musicResponsiveHeaderRenderer": {
                  "title": {"runs": [{"text": "Mystery Album"}]},
                  "subtitle": {"runs": [{"text": "Album • 2024"}]}
                }
              },
              "contents": {
                "musicShelfRenderer": {
                  "contents": [{
                    "musicResponsiveListItemRenderer": {
                      "flexColumns": [
                        {"musicResponsiveListItemFlexColumnRenderer": {"text": {"runs": [{"text": "Track One", "navigationEndpoint": {"watchEndpoint": {"videoId": "trackone001"}}}]}}}
                      ]
                    }
                  }]
                }
              }
            }
        """.trimIndent()
        val page = parseDesktopCatalogPage(Json.parseToJsonElement(raw), albumId = "MPREb_mystery")
        assertEquals("", page.artistName)
        assertEquals("", page.cards.single().subtitle)
    }

    @Test
    fun sharperArtworkUrlUpgradesSmallAndWideThumbnailsAndYtimgCandidates() {
        assertEquals(
            "https://lh3.googleusercontent.com/abc=w256-h256-l90-rj",
            sharperArtworkUrl("https://lh3.googleusercontent.com/abc=w120-h120-l90-rj", 256),
        )
        assertEquals(
            "https://lh3.googleusercontent.com/wide=w2048-h1150-l90-rj",
            sharperArtworkUrl("https://lh3.googleusercontent.com/wide=w226-h127-l90-rj", 1200),
        )
        assertEquals(
            listOf(
                "https://i.ytimg.com/vi/abcDEF12345/maxresdefault.jpg",
                "https://i.ytimg.com/vi/abcDEF12345/sddefault.jpg",
            ),
            ytimgSharpUrls("https://i.ytimg.com/vi/abcDEF12345/hqdefault.jpg?sqp=xyz", 512),
        )
    }

    @Test
    fun letterboxBoundsStaySymmetricSo16By9CenterCropNeverDriftsToOneSide() {
        val w = 320
        val h = 180
        // Dark left side (0..80), bright center & right — must NOT trim left asymmetrically!
        val pixels = IntArray(w * h) { idx ->
            val x = idx % w
            if (x < 80) 0xFF050505.toInt() else 0xFF90A0B0.toInt()
        }
        assertNull(letterboxBounds(pixels, w, h))

        // Symmetric 16:9 letterbox inside 4:3 still strips cleanly.
        val boxW = 480; val boxH = 360
        val letterboxed = IntArray(boxW * boxH) { idx ->
            val y = idx / boxW
            if (y < 45 || y >= boxH - 45) 0xFF040404.toInt() else 0xFF90A0B0.toInt()
        }
        assertEquals(PictureBounds(0, 45, 480, 315), letterboxBounds(letterboxed, boxW, boxH))

        // 16:9 bitmap cropped to square displays the exact horizontal middle.
        val wide = ImageBitmap(1280, 720)
        val crop = wide.artworkCrop(1f)
        assertEquals(280, crop.left)
        assertEquals(0, crop.top)
        assertEquals(720, crop.width)
        assertEquals(720, crop.height)
    }

    @Test
    fun preblurredPlayerArtworkProducesSmoothCachedBitmap() {
        val source = opaqueArtworkBitmap(IntArray(64 * 64) { i ->
            if ((i % 64) < 32) 0xFFFF2060.toInt() else 0xFF1040C0.toInt()
        }, 64, 64)
        val blurred = preblurArtworkBitmap(source, side = 64, radius = 8)
        assertEquals(64, blurred.width)
        assertEquals(64, blurred.height)
        assertTrue(blurred !== source)
    }
}
