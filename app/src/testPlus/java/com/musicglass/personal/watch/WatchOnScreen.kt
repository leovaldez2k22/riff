package com.musicglass.personal.watch

import android.content.Context
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import com.musicglass.personal.AccessibilitySettings
import com.musicglass.personal.ProviderWorld
import com.musicglass.personal.ScriptedResolver
import com.musicglass.personal.fixtureStream
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.After
import org.junit.Rule
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** All of Watch on a phone's screen, with recorded answers in place of YouTube, for tests of what is built into it. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w393dp-h873dp")
abstract class WatchOnScreen {
    @get:Rule val compose = createAndroidComposeRule<androidx.activity.ComponentActivity>()
    internal val context: Context get() = ApplicationProvider.getApplicationContext()
    internal var world: ProviderWorld? = null
    internal val store by lazy { WatchStore(context, null) }
    internal val player = NotedPlayer()
    internal val scope get() = world!!.provider.storageScopeKey()
    private val outside = WatchExtras(client = OkHttpClient.Builder().addInterceptor { chain -> Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(200).message("")
        .body((if (chain.request().url.encodedPath == "/votes") """{"dislikes":1234}""" else "[]").toResponseBody()).build() }.build())
    @After fun closeWorld() { world?.close(); store.close() }

    internal fun fixture(name: String) = javaClass.getResource("/watch/$name.json")!!.readText()
    /** [answer] goes before the recorded answers. */
    internal fun show(signedIn: Boolean = false, prefs: android.content.SharedPreferences.Editor.() -> Unit = {}, answer: (ProviderWorld.Call) -> ProviderWorld.Reply? = { null }) {
        context.getSharedPreferences("watch", Context.MODE_PRIVATE).edit().clear().putStringSet("topics", setOf("Science", "Nature", "Space")).apply(prefs).commit()
        val w = ProviderWorld(context, signedIn).also { world = it }
        w.route = { call -> answer(call) ?: when {
            call.endpoint == "search" -> ProviderWorld.Reply(fixture("search"))
            call.endpoint == "next" -> ProviderWorld.Reply(fixture(if (call.continuation == null) "next" else "comments"))
            call.endpoint == "browse" && call.field("browseId") == "FEplaylist_aggregation" -> ProviderWorld.Reply(fixture("playlists"))
            call.endpoint == "browse" && call.field("params") != null -> ProviderWorld.Reply(fixture("channel_videos"))
            call.endpoint == "browse" -> ProviderWorld.Reply(fixture("channel"))
            call.endpoint.startsWith("reel") -> ProviderWorld.Reply(fixture("reel"))
            else -> ProviderWorld.Reply("{}", 404) } }
        repeat(6) { (w.runtime.resolver as ScriptedResolver).enqueue().complete(Result.success(fixtureStream())) }
        compose.setContent { WatchScreen(w.provider, player, AccessibilitySettings(context), store, outside) { } } }
    internal fun back() { compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }; compose.waitForIdle() }
    /** A tag as it is, or with ":*" any that begins so. */
    internal fun some(tag: String) = if (!tag.endsWith("*")) hasTestTag(tag) else SemanticsMatcher("tag begins with $tag") { node -> node.config.getOrNull(SemanticsProperties.TestTag)?.startsWith(tag.dropLast(1)) == true }
    internal fun count(tag: String) = compose.onAllNodes(some(tag)).fetchSemanticsNodes().size
    internal fun waitFor(tag: String) = compose.waitUntil(20_000) { count(tag) > 0 }
    internal fun gone(tag: String) = compose.waitUntil(10_000) { count(tag) == 0 }
    internal fun tap(tag: String) { waitFor(tag); compose.onAllNodes(some(tag)).onFirst().performClick(); compose.waitForIdle() }
    internal fun scrollTap(tag: String) { waitFor(tag); compose.onNodeWithTag(tag).performScrollTo().performClick(); compose.waitForIdle() }
    /** The first video of Home, on its page, and playing as far as the noted player does. */
    internal fun openFirst() { tap("watch_card:*"); waitFor("watch_about"); compose.waitUntil(5_000) { player.played != null }; waitFor("watch_more_options"); compose.runOnIdle { player.state = player.state.copy(durationMs = 600_000) } }
}
