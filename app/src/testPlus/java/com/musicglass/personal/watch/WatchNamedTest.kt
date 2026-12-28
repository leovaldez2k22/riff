package com.musicglass.personal.watch

import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Whose a video is, in the history and behind an "@name". Every answer is made up. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class WatchNamedTest {
    private fun json(text: String) = Json.parseToJsonElement(text)
    private fun body(request: Request) = Buffer().also { request.body?.writeTo(it) }.readUtf8()
    private val asked = mutableListOf<String>()
    private fun extras(answer: (Request) -> String?) = WatchExtras(client = OkHttpClient.Builder().addInterceptor { chain -> val said = answer(chain.request())
        Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(if (said == null) 404 else 200).message("").body((said ?: "{}").toResponseBody()).build() }.build())
    /** YouTube's own answers about addresses: [known] says which address leads where. */
    private fun ways(vararg known: Pair<String, String>) = extras { request -> val at = json(body(request))["url"].string.orEmpty(); asked += at
        known.toMap()[at]?.let { if (it.startsWith("UC")) """{"endpoint":{"browseEndpoint":{"browseId":"$it"}}}""" else """{"endpoint":{"urlEndpoint":{"url":"$it"}}}""" } }

    private fun lockup(vararg rows: List<String>) = """{"lockupViewModel":{"contentId":"aaaaaaaaaa1","contentType":"LOCKUP_CONTENT_TYPE_VIDEO","metadata":{"lockupMetadataViewModel":{"title":{"content":"Sails"},
        "metadata":{"contentMetadataViewModel":{"metadataRows":[${rows.joinToString(",") { row -> """{"metadataParts":[${row.joinToString(",") { """{"text":{"content":"$it"}}""" }}]}""" }}]}}}}}}"""
    private fun past(item: String) = readPast(json("""{"contents":{"twoColumnBrowseResultsRenderer":{"tabs":[{"tabRenderer":{"content":{"sectionListRenderer":{"contents":[{"itemSectionRenderer":{"contents":[$item]}}]}}}}]}}}""")).days.single().entries.single().item as WatchVideo

    @Test fun theHistoryNamesTheChannelAlsoWhenItStandsBesideTheViews() {
        val one = past(lockup(listOf("Boat school", "12K views"))); assertEquals("Boat school", one.channel); assertEquals("12K views", one.views)
        assertEquals("Boat school", past(lockup(listOf("Boat school"))).channel)
        val two = past(lockup(listOf("Boat school"), listOf("12K views", "2 days ago"))); assertEquals("Boat school", two.channel); assertEquals("12K views", two.views); assertEquals("2 days ago", two.age)
        val none = past(lockup(listOf("12K views", "2 days ago"))); assertEquals("Views are nobody's name", "", none.channel); assertEquals("12K views", none.views)
    }
    @Test fun whoseAShortIsIsAskedForOnce() = runBlocking {
        var times = 0; val outside = extras { request -> times++; assertEquals("/oembed", request.url.encodedPath); """{"author_name":"Boat school"}""" }
        repeat(2) { MakerNames.learn("bbbbbbbbbb1", outside) }; assertEquals("Boat school", MakerNames.of("bbbbbbbbbb1")); assertEquals(1, times)
        MakerNames.learn("bbbbbbbbbb2", extras { null }); assertNull(MakerNames.of("bbbbbbbbbb2"))
    }

    @Test fun aHandleThatLeadsToAnotherAddressIsFollowed() = runBlocking {
        val site = "https://www.youtube.com/"; assertEquals("UCboats", ways("${site}@boats" to "UCboats").channelAt("@boats"))
        asked.clear(); assertEquals("UCknots", ways("${site}@Knots" to "${site}knotsold", "${site}knotsold" to "UCknots").channelAt("@Knots")); assertEquals(listOf("${site}@Knots", "${site}knotsold"), asked)
        assertNull(ways().channelAt("@nobody")); asked.clear(); assertNull("Never away from YouTube", ways("${site}@away" to "https://example.com/x").channelAt("@away")); assertEquals(1, asked.size)
        asked.clear(); assertNull("Nor round and round", ways("${site}@a1a" to "${site}b", "${site}b" to "${site}@a1a").channelAt("@a1a")); assertTrue("${asked.size}", asked.size <= 3)
    }
    @Test fun whatYouTubeMadeALinkOfNeedsNoAsking() = runBlocking {
        KnownHandles.learn(json("""{"x":{"videoPrimaryInfoRenderer":{"title":{"runs":[{"text":"With "},{"text":"\u202a@Rope.Works\u202c","navigationEndpoint":{"browseEndpoint":{"browseId":"UCropes"}}},{"text":"#tea","navigationEndpoint":{"browseEndpoint":{"browseId":"FEhashtag"}}}]}}}}"""))
        assertEquals("UCropes", ways().channelAt("@rope.works")); assertTrue(asked.isEmpty())
    }
    @Test fun namesInOtherScriptsAreNotCut() {
        fun found(text: String) = mentionsIn(text).map { text.substring(it) }
        assertEquals(listOf("@\u0939\u093f\u0928\u094d\u0926\u0940"), found("by @\u0939\u093f\u0928\u094d\u0926\u0940!")); assertEquals(listOf("@boats"), found("with @boats."))
        assertEquals("@\u0939\u093f\u0928\u094d\u0926\u0940", (watchLinkOf(mentionUrl("\u0939\u093f\u0928\u094d\u0926\u0940")) as? WatchLink.Named)?.path)
    }
}
