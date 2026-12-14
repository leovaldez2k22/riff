package com.musicglass.personal

import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ProviderArtworkTest {
    @Test fun choosesLargestThumbnailRegardlessOfOrderAndRejectsImpostorHosts() {
        val root = Json.parseToJsonElement("""{"thumbnails":[
            {"url":"https://i.ytimg.com/large.jpg","width":544,"height":544},
            {"url":"https://i.ytimg.com/tiny.jpg","width":60,"height":60},
            {"url":"https://ytimg.com.evil.example/fake.jpg","width":4096,"height":4096},
            {"url":"https://lh3.googleusercontent.com/medium","width":226,"height":226}] }""")
        assertEquals("https://i.ytimg.com/large.jpg", providerThumbnail(root))
    }

    @Test fun acceptsGstaticMixCoversAndMusicYoutubeHosts() {
        val replayMix = "https://www.gstatic.com/youtube/media/ytm/images/pbg/replay-mix-@576.webp"
        val supermix = "https://gstatic.com/youtube/media/ytm/images/pbg/my-supermix.png"
        val ytmCover = "https://music.youtube.com/img/mix/discover_mix.webp"
        assertEquals(replayMix, validProviderArtworkUrl(replayMix))
        assertEquals(supermix, validProviderArtworkUrl(supermix))
        assertEquals(ytmCover, validProviderArtworkUrl(ytmCover))

        val mixNode = Json.parseToJsonElement("""{"thumbnails":[
            {"url":"$replayMix","width":576,"height":576},
            {"url":"https://www.gstatic.com/youtube/media/ytm/images/pbg/replay-mix-@226.webp","width":226,"height":226}]}""")
        assertEquals(replayMix, providerThumbnail(mixNode))
    }

    @Test fun normalizesProtocolRelativeTrustedUrlsToHttps() {
        assertEquals(
            "https://lh3.googleusercontent.com/cover=w544-h544",
            validProviderArtworkUrl("//lh3.googleusercontent.com/cover=w544-h544"),
        )
        assertEquals(
            "https://yt3.ggpht.com/avatar=s544",
            validProviderArtworkUrl("//yt3.ggpht.com/avatar=s544"),
        )
        assertEquals(
            "https://www.gstatic.com/youtube/media/ytm/images/pbg/archive-mix.webp",
            validProviderArtworkUrl("//www.gstatic.com/youtube/media/ytm/images/pbg/archive-mix.webp"),
        )
        val node = Json.parseToJsonElement("""{"thumbnails":[
            {"url":"//yt3.ggpht.com/small=s120","width":120,"height":120},
            {"url":"//lh3.googleusercontent.com/big=w544-h544","width":544,"height":544}]}""")
        assertEquals("https://lh3.googleusercontent.com/big=w544-h544", providerThumbnail(node))
    }

    @Test fun rejectsUntrustedNonHttpsAndCredentialedArtworkUrls() {
        for (bad in listOf(
            null,
            "",
            "http://www.gstatic.com/youtube/media/ytm/images/pbg/mix.webp",
            "http://music.youtube.com/img/mix.png",
            "https://gstatic.com.evil.example/mix.webp",
            "https://evil.music.youtube.com/mix.webp",
            "https://youtube.com/img/mix.webp",
            "https://user:pass@www.gstatic.com/mix.webp",
            "//user:pass@lh3.googleusercontent.com/cover.jpg",
            "//evil.example/cover.jpg",
            "///lh3.googleusercontent.com/cover.jpg",
        )) {
            assertNull("expected null for $bad", validProviderArtworkUrl(bad))
        }
        val badNode = Json.parseToJsonElement("""{"thumbnails":[
            {"url":"http://www.gstatic.com/mix.webp","width":576,"height":576},
            {"url":"https://gstatic.com.evil.example/mix.webp","width":1024,"height":1024},
            {"url":"https://user:pass@music.youtube.com/mix.webp","width":1024,"height":1024}]}""")
        assertNull(providerThumbnail(badNode))
    }

    @Test fun catalogPageHeaderFallsBackAcrossThumbnailForegroundAndThumbnailRenderer() {
        val mixArt = "https://www.gstatic.com/youtube/media/ytm/images/pbg/replay-mix.webp"
        val fgArt = "https://lh3.googleusercontent.com/fg-mix=w544-h544"
        val rendererArt = "//www.gstatic.com/youtube/media/ytm/images/pbg/discover-mix.webp"

        val withThumbnail = Json.parseToJsonElement("""{"header":{"musicResponsiveHeaderRenderer":{
            "title":{"runs":[{"text":"Replay Mix"}]},
            "thumbnail":{"musicThumbnailRenderer":{"thumbnail":{"thumbnails":[{"url":"$mixArt","width":576,"height":576}]}}}}}}""")
        assertEquals(mixArt, catalogPage(withThumbnail).artworkUrl)

        val withForeground = Json.parseToJsonElement("""{"header":{"musicResponsiveHeaderRenderer":{
            "title":{"runs":[{"text":"Archive Mix"}]},
            "foregroundThumbnail":{"musicThumbnailRenderer":{"thumbnail":{"thumbnails":[{"url":"$fgArt","width":544,"height":544}]}}}}}}""")
        assertEquals(fgArt, catalogPage(withForeground).artworkUrl)

        val withThumbnailRenderer = Json.parseToJsonElement("""{"header":{"musicResponsiveHeaderRenderer":{
            "title":{"runs":[{"text":"Discover Mix"}]},
            "thumbnailRenderer":{"musicThumbnailRenderer":{"thumbnail":{"thumbnails":[{"url":"$rendererArt","width":576,"height":576}]}}}}}}""")
        assertEquals("https:$rendererArt", catalogPage(withThumbnailRenderer).artworkUrl)
    }

    @Test fun upgradesSavedGoogleCoverWithoutLosingCropOrQuery() {
        assertEquals("https://lh3.googleusercontent.com/cover=w1024-h1024-l90-rj?x=1",
            highQualityArtworkUrl("https://lh3.googleusercontent.com/cover=w60-h60-l90-rj?x=1"))
        assertEquals("https://yt3.googleusercontent.com/avatar=s1024-c",
            highQualityArtworkUrl("https://yt3.googleusercontent.com/avatar=s88-c"))
    }
    @Test fun removesTinyYoutubeRenditionParameters() {
        assertEquals("https://i.ytimg.com/vi/dQw4w9WgXcQ/maxresdefault.jpg",
            highQualityArtworkUrl("https://i.ytimg.com/vi/dQw4w9WgXcQ/hqdefault.jpg?sqp=tiny&v=1"))
    }
    @Test fun preservesLargeCoversAndUnrelatedOrLocalImages() {
        for (url in listOf("https://lh3.googleusercontent.com/cover=w2048-h2048-l90-rj",
            "https://www.gstatic.com/youtube/media/ytm/images/pbg/replay-mix.webp",
            "https://music.youtube.com/img/mix/discover_mix.webp",
            "android.resource://com.musicglass.personal/123", "demo:2",
            "https://googleusercontent.com.evil.example/cover=w60-h60",
            "https://user:secret@lh3.googleusercontent.com/cover=w60-h60")) {
            assertEquals(url, highQualityArtworkUrl(url))
        }
    }
}