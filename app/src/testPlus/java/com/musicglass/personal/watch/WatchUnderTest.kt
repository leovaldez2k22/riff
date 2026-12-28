package com.musicglass.personal.watch

import android.content.Context
import android.content.Intent
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performSemanticsAction
import androidx.test.core.app.ApplicationProvider
import com.musicglass.personal.LocalMotionPolicy
import com.musicglass.personal.MotionPolicy
import com.musicglass.personal.ProviderWorld
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config

/** What a video's page has besides its text and its comments. All answers are made up. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w393dp-h873dp")
class WatchUnderTest {
    @get:Rule val compose = createComposeRule()
    private val context get() = ApplicationProvider.getApplicationContext<Context>()
    private var world: ProviderWorld? = null; private val store by lazy { WatchStore(context, null) }
    @After fun close() { world?.close(); store.close() }
    private fun json(text: String): JsonElement = Json.parseToJsonElement(text)
    private fun list(id: String, title: String) = """{"structuredDescriptionPlaylistLockupRenderer":{"title":{"simpleText":"$title"},"shortBylineText":{"simpleText":"A maker"},"videoCountShortText":{"simpleText":"7"},"navigationEndpoint":{"watchEndpoint":{"playlistId":"$id","videoId":"vid0000000a"}}}}"""
    private val video = """{"structuredDescriptionVideoLockupRenderer":{"title":{"simpleText":"The next one"},"lengthText":{"simpleText":"2:05"},"metadataDetails":{"simpleText":"9 views"},"navigationEndpoint":{"watchEndpoint":{"videoId":"vid0000000b"}}}}"""
    private val help = """{"emergencyOneboxRenderer":{"title":{"simpleText":"Someone listens"},"firstOption":{"singleActionEmergencySupportRenderer":{"actionText":{"simpleText":"Talk now"},"detailsText":{"simpleText":"Day and night"},"navigationText":{"simpleText":"000 000"},"navigationEndpoint":{"urlEndpoint":{"url":"tel:000000"}}}},"secondOption":{"singleActionEmergencySupportRenderer":{"actionText":{"simpleText":"Write"},"navigationEndpoint":{"urlEndpoint":{"url":"https://help.example/"}}}}}}"""

    @Test fun theDescriptionsCardsAreRead() { val under = readUnderText(json("""{"engagementPanels":[{"videoDescriptionCourseSectionRenderer":{"mediaLockups":[${list("PLcourse", "Knots")}],"courseProgressView":{"courseProgressViewModel":{"text":{"content":"2 of 9 lessons"}}}}},
        {"videoDescriptionInfocardsSectionRenderer":{"infocards":[{"compactInfocardRenderer":{"content":$video}},{"compactInfocardRenderer":{"content":${list("PLother", "Sails")}}}]}},{"macroMarkersInfoItemRenderer":{"infoText":{"simpleText":"Chapters were found by a machine"}}}],
        "contents":{"metadataRowContainerRenderer":{"rows":[{"metadataRowRenderer":{"title":{"simpleText":"License"},"contents":[{"runs":[{"text":"Free to use"}]}]}}]}}}"""))
        assertEquals(listOf(true, false), under.parts.map { it.course }); assertEquals("2 of 9 lessons", under.parts[0].about); assertEquals("PLcourse", (under.parts[0].all.single() as WatchPlaylist).id)
        val (one, two) = under.parts[1].all; assertEquals(125, (one as WatchVideo).seconds); assertEquals("Sails", (two as WatchPlaylist).title); assertEquals(listOf("License" to "Free to use"), under.rights); assertEquals("Chapters were found by a machine", under.chapters); assertEquals(WatchUnderText(), readUnderText(json("{}"))) }
    @Test fun merchandiseIsForSaleLikeOtherThings() { val goods = readProducts(json("""{"merchandiseShelfRenderer":{"items":[{"merchandiseItemRenderer":{"title":"A cap","vendorName":"A shop","buttonCommand":{"commandExecutorCommand":{"commands":[{"feedbackEndpoint":{}},{"urlEndpoint":{"url":"https://shop.example/cap"}}]}}}},{"merchandiseItemRenderer":{"title":"Without a place"}}]}}"""))
        assertEquals(listOf("https://shop.example/cap"), goods.map { it.url }) }
    @Test fun helpIsReadWholeAndOnlyOpensTheAppForCalls() { val panel = readHelp(json(help)).single(); assertEquals("Someone listens", panel.title); assertEquals(listOf("Talk now", "Write"), panel.ways.map { it.title }); assertEquals("000 000", panel.ways[0].button)
        assertEquals(listOf(panel), readSearch(json("""{"contents":{"a":[$help]}}""")).around.help); assertNull(readHelp(json("""{"singleActionEmergencySupportRenderer":{"actionText":{"simpleText":"x"},"navigationEndpoint":{"urlEndpoint":{"url":"intent://x"}}}}""")).single().ways.single().url)
        val w = ProviderWorld(context, false).also { world = it }; w.route = { ProviderWorld.Reply("{}") }; val model = WatchModel(context, w.provider, NotedPlayer(), store, CoroutineScope(Dispatchers.Unconfined)) {}
        compose.setContent { CompositionLocalProvider(LocalMotionPolicy provides MotionPolicy(true, 1f)) { HelpCard(panel, model) } }; compose.onNodeWithTag("watch_help_way:0").performSemanticsAction(SemanticsActions.OnClick)
        compose.runOnIdle { val asked = Shadows.shadowOf(context as android.app.Application).nextStartedActivity; assertEquals(Intent.ACTION_DIAL, asked.action); assertEquals("tel:000000", asked.dataString) }; assertTrue(w.calls.isEmpty()) }
}
