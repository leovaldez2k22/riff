package com.musicglass.desktop

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test

/** Parser profile (11 December 2026): the faster lookups give exactly the answers of the slower ones they replaced. */
class CatalogParserSpeedTest {
    private val rows = listOf(
        """{"badge":"LIVE"}""", """{"LIVE":1}""", """{"t":"LIVE NOW"}""", """{"t":"say \"LIVE\" here"}""",
        """{"s":"BADGE_STYLE_TYPE_LIVE_NOW"}""", """{"b":"MPSPx1"}""", """{"b":"xMPSP"}""", """{"t":"a \"MPSP b"}""",
        """{"p":"MUSIC_PAGE_TYPE_PODCAST_SHOW_DETAIL_PAGE"}""", """{"n":12,"f":true,"z":null}""", """[["LIVE"]]""", """{}""",
    ).map(Json::parseToJsonElement)

    @Test fun theRowMarkersAreFoundAsTheRowsTextFoundThem() {
        rows.forEach { row ->
            val text = row.toString()
            assertEquals(row.toString(), text.contains("\"LIVE\"") || text.contains("BADGE_STYLE_TYPE_LIVE_NOW"),
                jsonHasString(row) { it == "LIVE" || it.contains("BADGE_STYLE_TYPE_LIVE_NOW") })
            assertEquals(row.toString(), text.contains("\"MPSP") || text.contains("PODCAST_SHOW"),
                jsonHasString(row) { it.startsWith("MPSP") || it.contains("\"MPSP") || it.contains("PODCAST_SHOW") })
        }
    }

    @Test fun theCountryNoticeIsFoundInsideTheResponse() {
        val blocked = buildJsonObject { put("contents", buildJsonArray { add(buildJsonObject { put("text", "YouTube Music isn’t available in your country") }) }) }
        val failed = runCatching { parseDesktopCatalogPage(blocked) }.exceptionOrNull()
        assertEquals(ProviderUnavailableException::class, failed?.let { it::class })
        val notBlocked = runCatching { parseDesktopCatalogPage(buildJsonObject { put("text", "available in your country") }) }.exceptionOrNull()
        assertEquals(false, notBlocked is ProviderUnavailableException)
    }

    /** Large trees asked about in turn: the remembered indexes answer as a full search does, for every key. */
    @Test fun rememberedRendererIndexesAnswerAsTheSearchDoes() {
        fun tree(tag: String, size: Int): JsonElement = buildJsonObject {
            put("contents", buildJsonArray { repeat(size) { i -> add(buildJsonObject {
                put("r$i", buildJsonObject { put("id", "$tag$i"); put("inner", buildJsonObject { put("k", i) }) })
                put("musicShelfRenderer", buildJsonObject { put("id", "$tag-shelf-$i") })
            }) } })
        }
        val trees = (1..6).map { tree("t$it", 1_200) }
        val keys = listOf("r0", "r7", "r1199", "inner", "musicShelfRenderer", "absent")
        repeat(3) { round ->
            for (t in if (round % 2 == 0) trees else trees.reversed()) for (key in keys) {
                val expected = catalogRendererSearch(t, key)
                val actual = catalogRenderer(t, key)
                assertEquals(expected, actual)
                if (expected != null) assertSame(expected, actual)
            }
        }
        assertEquals(JsonPrimitive("t2-shelf-0"), (catalogRenderer(trees[1], "musicShelfRenderer") as JsonObject)["id"])
    }
}
