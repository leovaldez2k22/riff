package com.musicglass.personal.watch

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.musicglass.personal.MutationUnconfirmed
import com.musicglass.personal.ProviderWorld
import java.io.IOException
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Reports, the inbox and what costs money, from made-up answers and a made-up account. No report ever leaves a test. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class WatchReportTest {
    private val context get() = ApplicationProvider.getApplicationContext<Context>()
    private var world: ProviderWorld? = null
    @After fun close() { world?.close() }
    private fun acts(signedIn: Boolean = true, route: (ProviderWorld.Call) -> ProviderWorld.Reply): WatchActs { val w = ProviderWorld(context, signedIn).also { world = it }; w.route = route; return WatchActs(w.provider.sessionManager) }
    private fun json(text: String) = Json.parseToJsonElement(text)
    private fun option(name: String, end: String) = """{"optionSelectableItemRenderer":{"text":{"runs":[{"text":"$name"}]},"submitEndpoint":$end}}"""
    private val form = """{"reportFormModalRenderer":{"title":{"runs":[{"text":"Report video"}]},"optionsSupportedRenderers":{"optionsRenderer":{"items":[${option("Spam", """{"flagEndpoint":{"flagAction":"SPAM"}}""")},
        ${option("Legal issue", """{"getReportFormEndpoint":{"params":"LEGAL"}}""")},{"optionsRenderer":{"title":{"simpleText":"Harmful acts"},"items":[${option("Pranks", """{"flagEndpoint":{"flagAction":"PRANK"}}""")},${option("Drugs", """{"flagEndpoint":{"flagAction":"DRUG"}}""")}]}}]}},
        "submitButton":{"buttonRenderer":{"text":{"simpleText":"Next"}}},"cancelButton":{"buttonRenderer":{"text":{"simpleText":"Cancel"}}}}}"""

    @Test fun theFormIsReadWithItsReasonsAndTheirKinds() {
        val read = checkNotNull(readReport(json(form))); assertEquals("Report video", read.title); assertEquals(listOf("Spam", "Legal issue", "Harmful acts"), read.reasons.map { it.title }); assertEquals("SPAM", read.reasons[0].action); assertEquals(ReportAsk("LEGAL"), read.reasons[1].ask); assertEquals(listOf("PRANK", "DRUG"), read.reasons[2].kinds.map { it.action })
        assertNull(readReport(json("""{"content":{"reportFormSignInPageViewModel":{"title":"Sign in"}}}"""))); assertNull(readReport(null))
    }
    @Test fun theFormIsCutOutOfALongAnswer() {
        val inside = """{"title":"A \"}\" in words","n":{"a":1}}"""; assertEquals(inside, cutOut("""{"x":[1],"form" : $inside,"y":{}}""", "form")); assertNull(cutOut("""{"form":"words"}""", "form")); assertNull(cutOut("""{"form":{"a":""", "form")); assertNull(cutOut("{}", "form"))
    }
    @Test fun theWayToItIsFoundInAMenu() {
        assertEquals(ReportAsk("P"), asksReport(json("""{"items":[{"menuServiceItemRenderer":{"serviceEndpoint":{"getReportFormEndpoint":{"params":"P"}}}}]}""")))
        assertEquals(ReportAsk("Q", panel = true), asksReport(json("""{"items":[{"command":{"showEngagementPanelEndpoint":{"identifier":{"tag":"PAother"},"globalConfiguration":{"params":"O"}}}},{"command":{"showEngagementPanelEndpoint":{"identifier":{"tag":"PAabuse_report"},"globalConfiguration":{"params":"Q"}}}}]}"""))); assertNull(asksReport(json("{}")))
    }
    @Test fun nothingLeavesBeforeTheLastQuestionAndThenItLeavesOnce() = runBlocking {
        val sent = ArrayList<String>(); val steps = ReportSteps({ ask -> if (ask == null) readReport(json(form)) else null }, { sent += it; Result.success("") }); steps.open(); assertEquals(3, steps.forms.single().reasons.size); steps.confirm(); assertTrue(sent.isEmpty())
        steps.choose(steps.forms.last().reasons[2]); steps.choose(steps.forms.last().reasons[1]); assertEquals(listOf("Harmful acts", "Drugs"), steps.way); assertTrue(sent.isEmpty()); steps.back(); assertNull(steps.chosen); assertEquals(2, steps.forms.size); steps.back(); assertEquals(1, steps.forms.size); assertFalse(steps.mayGoBack)
        steps.choose(steps.forms.last().reasons[1]); assertTrue("a part YouTube does not send", steps.missing); steps.back(); assertFalse(steps.missing)
        steps.choose(steps.forms.last().reasons[0]); steps.confirm(); steps.confirm(); assertEquals(listOf("SPAM"), sent); assertTrue(steps.outcome!!.isSuccess); assertFalse(steps.mayGoBack)
    }
    @Test fun aReportCarriesOnlyWhatYouTubeGaveForIt() = runBlocking {
        val acts = acts { ProviderWorld.Reply("""{"actions":[{"openPopupAction":{"popup":{"notificationActionRenderer":{"responseText":{"runs":[{"text":"Thanks for reporting"}]}}}}}]}""") }
        assertEquals("Thanks for reporting", acts.report("SPAM").getOrThrow()); val call = world!!.calls.single(); assertEquals("flag/flag", call.endpoint); assertEquals("SPAM", call.field("action")); assertEquals(setOf("context", "action"), call.body.keys)
    }
    @Test fun aReportWithoutAnAnswerIsNotSentAgainAndNotCalledDone() = runBlocking {
        val acts = acts { ProviderWorld.Reply("", failure = IOException("gone")) }; assertTrue(acts.report("SPAM").exceptionOrNull() is MutationUnconfirmed); assertEquals(1, world!!.calls.size)
    }
    @Test fun signedOutNoReportIsAskedFor() = runBlocking { val acts = acts(signedIn = false) { error("asked") }; assertTrue(acts.report("SPAM").isFailure); assertTrue(acts.told().isFailure); assertTrue(world!!.calls.isEmpty()) }

    private val inbox = """{"actions":[{"openPopupAction":{"popup":{"multiPageMenuRenderer":{"sections":[{"multiPageMenuNotificationSectionRenderer":{"title":{"simpleText":"Today"},"items":[
        {"notificationRenderer":{"notificationId":"1","shortMessage":{"simpleText":"A maker uploaded: Boats"},"sentTimeText":{"simpleText":"2 hours ago"},"read":false,"thumbnail":{"thumbnails":[{"url":"https://yt3.ggpht.com/a"}]},"videoThumbnail":{"thumbnails":[{"url":"https://i.ytimg.com/b"}]},"navigationEndpoint":{"watchEndpoint":{"videoId":"dQw4w9WgXcQ"}},
          "contextualMenu":{"menuRenderer":{"items":[{"menuServiceItemRenderer":{"text":{"simpleText":"Hide this"},"icon":{"iconType":"VISIBILITY_OFF"},"serviceEndpoint":{"commandMetadata":{"webCommandMetadata":{"apiUrl":"/youtubei/v1/notification/record_interactions"}},"recordNotificationInteractionsEndpoint":{"serializedInteractionsRequest":"HIDE"}}}},
            {"menuServiceItemRenderer":{"text":{"simpleText":"Turn off"},"icon":{"iconType":"NOTIFICATIONS_OFF"},"serviceEndpoint":{"commandMetadata":{"webCommandMetadata":{"apiUrl":"/youtubei/v1/notification/modify_channel_preference"}},"modifyChannelNotificationPreferenceEndpoint":{"params":"OFF"}}}},
            {"menuServiceItemRenderer":{"text":{"simpleText":"Something else"},"serviceEndpoint":{"commandMetadata":{"webCommandMetadata":{"apiUrl":"/youtubei/v1/account/delete"}},"notificationOptOutEndpoint":{"params":"X"}}}}]}}}},
        {"notificationRenderer":{"notificationId":"2","shortMessage":{"simpleText":"@bo replied"},"read":true,"navigationEndpoint":{"getCommentsFromInboxCommand":{"videoId":"aaaaaaaaaaa"}}}},{"notificationRenderer":{"shortMessage":{}}},
        {"continuationItemRenderer":{"continuationEndpoint":{"getNotificationMenuEndpoint":{"ctoken":"MORE"}}}}]}}]}}}}]}"""
    @Test fun theInboxIsReadWithWhereEachLeadsAndWhatItsMenuMaySend() {
        val page = readTold(json(inbox)); assertEquals("MORE", page.next); assertEquals("Today", page.parts.single().title); val (one, two) = page.all; assertTrue(one.unread); assertEquals("dQw4w9WgXcQ", one.videoId); assertEquals("2 hours ago", one.age); assertFalse(one.talk); assertEquals("https://i.ytimg.com/b", one.picture)
        assertEquals("only what goes to notifications", listOf("Hide this", "Turn off"), one.choices.map { it.title }); assertEquals("HIDE", one.choices[0].command.body["serializedRecordNotificationInteractionsRequest"].string); assertTrue(one.choices[1].quiet); assertEquals("OFF", one.choices[1].command.body["params"].string)
        assertFalse(two.unread); assertTrue(two.talk); assertEquals("aaaaaaaaaaa", two.videoId); assertEquals(2, page.all.size); assertTrue(readTold(null).parts.isEmpty())
        assertEquals(7, readUnseen(json("""{"unseenCount":7}"""))); assertEquals(3, readUnseen(json("""{"actions":[{"updateNotificationsUnseenCountAction":{"unseenCount":3}}]}"""))); assertEquals(0, readUnseen(json("{}")))
    }
    @Test fun aLineOfTheMenuSendsJustItsCommand() = runBlocking {
        val acts = acts { ProviderWorld.Reply("{}") }; val hide = readTold(json(inbox)).all[0].choices[0]; assertTrue(acts.tellSite(hide.command).isSuccess); assertEquals("notification/record_interactions", world!!.calls.single().endpoint); assertEquals(setOf("context", "serializedRecordNotificationInteractionsRequest"), world!!.calls.single().body.keys)
    }
    @Test fun aMembershipIsReadWithPricesPerksAndBadges() {
        val read = checkNotNull(readMembership(json("""{"x":{"sponsorshipsOfferRenderer":{"title":{"simpleText":"Join the crew"},"tiers":[{"sponsorshipsTierRenderer":{"title":{"simpleText":"Deckhand"},"rawPrice":{"simpleText":"€1.99/month"},"perks":{"sponsorshipsPerksRenderer":{"perks":[{"sponsorshipsPerkRenderer":{"title":{"simpleText":"Own pictures"},"images":[{"thumbnails":[{"url":"https://yt3.ggpht.com/p"}]}]}}]}}}}],
            "badges":{"sponsorshipsLoyaltyBadgesRenderer":{"loyaltyBadges":[{"sponsorshipsLoyaltyBadgeRenderer":{"title":{"simpleText":"New"},"icon":{"thumbnails":[{"url":"https://yt3.ggpht.com/n"}]}}}]}}}}}""")))
        val level = read.levels.single(); assertEquals("Deckhand", level.title); assertEquals("€1.99/month", level.price); assertEquals(listOf("https://yt3.ggpht.com/p"), level.perks.single().pictures); assertTrue(read.perks.isEmpty()); assertEquals(listOf("New" to "https://yt3.ggpht.com/n"), read.badges); assertNull(readMembership(json("""{"error":"x"}""")))
    }
    @Test fun theButtonsAreThereOnlyWhereYouTubeOffersThem() {
        assertEquals(JoinAsk(null), readJoin(json("""{"membershipButton":{"buttonRenderer":{"targetId":"sponsorships-button"}}}"""))); assertEquals(JoinAsk("O"), readJoin(json("""{"buttonViewModel":{"iconName":"SPONSORSHIP_STAR","onTap":{"ypcGetOffersEndpoint":{"params":"O"}}}}"""))); assertNull(readJoin(json("""{"title":"Boats"}""")))
        assertTrue(offersThanks(json("""{"buttonViewModel":{"iconName":"MONEY_HEART"}}"""))); assertFalse(offersThanks(json("""{"buttonViewModel":{"iconName":"SHARE"}}""")))
    }
    @Test fun aProductLeadsToItsShopAndNothingElseIsSent() {
        val card = """{"verticalProductCardRenderer":{"title":"Mug","price":"€12","merchantName":"Boat shop","thumbnail":{"thumbnails":[{"url":"https://img.example.com/m"}]},"navigationEndpoint":{"commandExecutorCommand":{"commands":[{"feedbackEndpoint":{"feedbackToken":"T"}},{"urlEndpoint":{"url":"https://shop.example.com/mug"}}]}},"dealsData":{"salesData":{"originalPrice":"€15"}}}}"""
        assertEquals(listOf(WatchProduct("Mug", "€12", "Boat shop", "https://shop.example.com/mug", "https://img.example.com/m", "€15")), readProducts(json("""{"items":[$card,$card,{"verticalProductCardRenderer":{"title":"No way there"}},{"verticalProductCardRenderer":{"title":"Odd","navigationEndpoint":{"urlEndpoint":{"url":"intent://x"}}}}]}""")))
    }
}
