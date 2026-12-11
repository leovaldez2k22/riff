package com.musicglass.desktop

import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals

/** Owner, 11 December 2026: a show's episodes all said 0:00; an episode row names its length and show. */
class EpisodeRowTest {
    @Test fun anEpisodeRowGivesItsLengthAndShow() {
        val card = parseCatalogCards(Json.parseToJsonElement(EPISODE_ROW)).single()
        assertEquals(CatalogKind.Episode, card.kind)
        assertEquals(1_680_000L, card.durationMs)
        assertEquals("The Show", card.subtitle); assertEquals("MPSPPLone", card.albumId)
        val episode = card.episode()!!
        assertEquals(1680, episode.seconds); assertEquals("873K views", episode.views); assertEquals("1d ago", episode.age)
    }
}

private const val EPISODE_ROW = """{"musicMultiRowListItemRenderer":{"onTap":{"watchEndpoint":{"videoId":"aaaaaaaaaaa","watchEndpointMusicSupportedConfigs":{"watchEndpointMusicConfig":{"musicVideoType":"MUSIC_VIDEO_TYPE_PODCAST_EPISODE"}}}},"subtitle":{"runs":[{"text":"873K views"},{"text":" • "},{"text":"1d ago"}]},"playbackProgress":{"musicPlaybackProgressRenderer":{"playbackProgressPercentage":0,"durationText":{"runs":[{"text":" • "},{"text":"28 min"}]}}},"title":{"runs":[{"text":"The episode","navigationEndpoint":{"browseEndpoint":{"browseId":"MPEDaaaaaaaaaaa"}}}]},"secondTitle":{"runs":[{"text":"The Show","navigationEndpoint":{"browseEndpoint":{"browseId":"MPSPPLone"}}}]},"description":{"runs":[{"text":"About it\n0:00 Start"}]}}}"""
