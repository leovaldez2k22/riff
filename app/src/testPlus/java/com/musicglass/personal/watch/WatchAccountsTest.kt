package com.musicglass.personal.watch

import android.content.Context
import android.webkit.CookieManager
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performSemanticsAction
import androidx.test.core.app.ApplicationProvider
import com.musicglass.personal.AccountScope
import com.musicglass.personal.AppContainer
import com.musicglass.personal.AppDispatchers
import com.musicglass.personal.FakeClock
import com.musicglass.personal.LocalGlassStyle
import com.musicglass.personal.LocalMotionPolicy
import com.musicglass.personal.MotionPolicy
import com.musicglass.personal.NetworkConditions
import com.musicglass.personal.OriginalAudioEngine
import com.musicglass.personal.ProviderProfile
import com.musicglass.personal.RuntimeDependencies
import com.musicglass.personal.SavedAccounts
import com.musicglass.personal.ScriptedResolver
import com.musicglass.personal.SessionTransition
import com.musicglass.personal.SignInAsk
import com.musicglass.personal.StorageCapacity
import com.musicglass.personal.VerifiedSignIn
import com.musicglass.personal.YouTubeMusicProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.IOException

/** Listen and Watch over one set of Google's cookies: one account, two, none, and the ways between. The accounts are made up. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w393dp-h873dp")
class WatchAccountsTest {
    @get:Rule val compose = createComposeRule()
    private val context get() = ApplicationProvider.getApplicationContext<Context>()
    private val made = mutableListOf<Pair<WatchAccounts, AppContainer>>()
    private val cookies get() = CookieManager.getInstance()
    private fun prefs(name: String) = context.getSharedPreferences(name, Context.MODE_PRIVATE)
    private fun runtime() = RuntimeDependencies(networkConditions = { NetworkConditions(false, false, false) }, storageCapacity = { StorageCapacity(0, 1_000_000) }, batteryPercent = { 15 },
        httpCalls = OkHttpClient.Builder().addInterceptor { throw IOException("Unexpected request") }.build(), clocks = FakeClock(), dispatchers = AppDispatchers(Dispatchers.Unconfined, Dispatchers.Unconfined),
        providerTransport = { OriginalAudioEngine.create { config { addInterceptor { throw IOException("No answer") } } } }, resolver = ScriptedResolver(), storedScopeKeys = { emptySet() }, startProviderBackgroundWork = false)

    @Before fun clean() { listOf("provider_session", "provider_session_watch", "watch_account", "saved_accounts").forEach { prefs(it).edit().clear().commit() }; cookies.removeAllCookies(null) }
    @After fun close() = made.forEach { (accounts, container) -> accounts.close(); container.existingProvider()?.close() }

    /** As the app starts, with what the phone kept. */
    private fun start(): WatchAccounts { val container = AppContainer(context, runtime()); container.provider; return WatchAccounts(context, container).also { made += it to container; it.ready() } }
    private fun listenIn(sync: String = "listen-person") { prefs("provider_session").edit().putString("sync", sync).putString("account", "0").putString("visitor", "v").commit(); cookies.setCookie("https://music.youtube.com", "SAPISID=first") }
    private fun signIn(accounts: WatchAccounts, sync: String, index: String, name: String = "Somebody"): SessionTransition { val target = accounts.target()
        return runBlocking { accounts.enter(target, VerifiedSignIn(target.signInCandidate("v", sync, index)!!, ProviderProfile(name, null, "$name@example.com"))) } }
    private fun YouTubeMusicProvider.who() = accountScopeKey()

    @Test fun anOlderInstallationStaysSignedInWithOneSessionForBothSides() {
        listenIn(); val accounts = start()
        assertTrue(accounts.base.signedIn); assertFalse(accounts.apart); assertSame(accounts.base, accounts.provider); assertEquals("listen-person", prefs("provider_session").getString("sync", null))
        assertEquals("the key everything is filed under", accounts.base.storageScopeKey(), accounts.owner(accounts.base.storageScopeKey())); assertTrue("nothing is put down for a second session", prefs("provider_session_watch").all.isEmpty())
    }
    @Test fun watchTakesASecondAccountAndListenKeepsIts() {
        listenIn(); val accounts = start(); val first = accounts.base.who()
        assertTrue(signIn(accounts, "watch-person", "1") is SessionTransition.Committed)
        assertTrue(accounts.apart); assertEquals(first, accounts.base.who()); assertNotEquals(first, accounts.provider.who()); assertEquals("listen-person", prefs("provider_session").getString("sync", null)); assertEquals("1", prefs("provider_session_watch").getString("account", null))
        assertEquals("what is watched is filed under Watch's", accounts.provider.storageScopeKey(), accounts.owner(accounts.base.storageScopeKey()))
        // Another start finds both as they were.
        val again = start(); assertTrue(again.apart); assertEquals(first, again.base.who()); assertEquals(accounts.provider.who(), again.provider.who())
    }
    @Test fun theSameAccountOnBothSidesIsOneSessionAgain() {
        listenIn(); val accounts = start(); signIn(accounts, "watch-person", "1"); signIn(accounts, "listen-person", "0")
        assertFalse(accounts.apart); assertSame(accounts.base, accounts.provider); assertTrue(accounts.base.signedIn); assertNull(prefs("provider_session_watch").getString("sync", null))
    }
    @Test fun signingInWhereNobodyIsSignedInIsForBothSides() {
        cookies.setCookie("https://music.youtube.com", "SAPISID=first"); prefs("provider_session").edit().putBoolean("signed_out", true).commit(); val accounts = start(); assertFalse(accounts.provider.signedIn)
        signIn(accounts, "first-person", "0"); assertFalse(accounts.apart); assertTrue(accounts.base.signedIn); assertSame(accounts.base, accounts.provider)
    }
    @Test fun signingOutOfWatchLeavesListenAlone() {
        listenIn(); val accounts = start(); val first = accounts.base.who(); accounts.leave()
        assertTrue(accounts.apart); assertFalse(accounts.provider.signedIn); assertTrue(accounts.base.signedIn); assertEquals(first, accounts.base.who()); assertTrue(cookies.getCookie("https://music.youtube.com").orEmpty().contains("SAPISID"))
        val again = start(); assertFalse("and stays so", again.provider.signedIn); assertTrue(again.base.signedIn)
        again.join(); assertSame(again.base, again.provider); assertTrue(again.provider.signedIn)
    }
    @Test fun signingOutOfListenLeavesWatchAlone() {
        listenIn(); val accounts = start(); val first = accounts.base.who(); assertTrue(runBlocking { accounts.leaveListen() })
        assertTrue(accounts.apart); assertFalse(accounts.base.signedIn); assertTrue(accounts.provider.signedIn); assertEquals(first, accounts.provider.who()); assertTrue(cookies.getCookie("https://music.youtube.com").orEmpty().contains("SAPISID"))
        assertTrue("and Listen can have it back", runBlocking { accounts.giveListen() }); assertFalse(accounts.apart); assertEquals(first, accounts.base.who())
    }
    @Test fun signingOutOfBothClearsTheCookies() {
        listenIn(); val accounts = start(); signIn(accounts, "watch-person", "1"); assertTrue(runBlocking { accounts.leaveBoth() })
        assertFalse(accounts.base.signedIn); assertFalse(accounts.provider.signedIn); assertFalse(accounts.apart); assertFalse(cookies.getCookie("https://music.youtube.com").orEmpty().contains("SAPISID"))
    }
    @Test fun theLastSideToLeaveClearsTheCookies() {
        listenIn(); val accounts = start(); runBlocking { accounts.leaveListen() }; accounts.leave()
        assertFalse(accounts.provider.signedIn); assertFalse(accounts.apart); assertFalse(cookies.getCookie("https://music.youtube.com").orEmpty().contains("SAPISID"))
    }
    @Test fun anAccountTakenOffThePhoneLeavesTheSidesThatUseIt() {
        listenIn(); val accounts = start(); val saved = SavedAccounts(context); val side = WatchAccountSide(accounts, onClose = {}, onStart = {}); signIn(accounts, "watch-person", "1", "Second")
        saved.used("Second@example.com", "Second", "Second@example.com", 2, (accounts.provider.accountScope() as AccountScope.Provider).opaqueId); saved.used("first", "First", null, 1, (accounts.base.accountScope() as AccountScope.Provider).opaqueId)
        assertTrue(runBlocking { side.remove(saved.all().first { it.name == "Second" }, saved) }); assertEquals(listOf("First"), saved.all().map { it.name }); assertFalse(accounts.provider.signedIn); assertTrue(accounts.base.signedIn)
        accounts.join(); assertTrue("both use it now", accounts.provider.signedIn); assertTrue(runBlocking { side.remove(saved.all().single(), saved) }); assertFalse(accounts.base.signedIn); assertTrue(saved.all().isEmpty())
    }
    @Test fun theOtherSidesAccountIsTakenWithoutAskingGoogle() {
        listenIn(); val accounts = start(); val saved = SavedAccounts(context); val side = WatchAccountSide(accounts, onClose = {}, onStart = {}); saved.used("first", "First", null, 1, (accounts.base.accountScope() as AccountScope.Provider).opaqueId); signIn(accounts, "watch-person", "1")
        assertTrue(runBlocking { side.adopts(saved.all().single()) }); assertSame(accounts.base, accounts.provider)
    }
    @Test fun cookiesOfSomebodyElseSendNothingInAnyonesName() {
        listenIn(); val accounts = start(); signIn(accounts, "watch-person", "1"); cookies.setCookie("https://music.youtube.com", "SAPISID=stranger"); val again = start()
        assertTrue(again.base.sessionManager.displaced); assertTrue(again.provider.sessionManager.displaced); assertFalse(again.base.sessionManager.usable); assertFalse(again.provider.sessionManager.usable)
    }

    // ---- the pages

    private fun count(tag: String) = compose.onAllNodesWithTag(tag, useUnmergedTree = true).fetchSemanticsNodes().size
    private fun act(tag: String) = compose.onNodeWithTag(tag, useUnmergedTree = true).performSemanticsAction(SemanticsActions.OnClick)
    private fun waitFor(tag: String) = compose.waitUntil(10_000) { count(tag) > 0 }
    private fun show(accounts: WatchAccounts, nav: WatchNav, still: Boolean = true) = compose.setContent { CompositionLocalProvider(LocalMotionPolicy provides MotionPolicy(still, 1f)) { WatchAccountPages(accounts, nav, LocalGlassStyle.current) {} } }

    @Test fun signingOutAsksWhichSideAndDoesOnlyThat() {
        listenIn(); val accounts = start(); val nav = WatchNav(); show(accounts, nav); assertEquals(0, count("watch_account")); compose.runOnIdle { nav.account = SignInAsk(leave = true) }
        waitFor("sign_out_prompt"); assertEquals(1, count("sign_out_both")); act("confirm_sign_out"); compose.waitUntil(10_000) { !accounts.provider.signedIn }; assertTrue(accounts.base.signedIn); waitFor("account_close"); act("account_close"); compose.waitUntil(10_000) { nav.account == null && count("watch_account") == 0 }
    }
    @Test fun whoIsSignedInCanBeManagedAndLent() {
        listenIn(); val accounts = start(); signIn(accounts, "watch-person", "1", "Second"); val nav = WatchNav().apply { account = SignInAsk() }; show(accounts, nav, still = false)
        waitFor("account_share"); act("account_share"); compose.waitUntil(10_000) { !accounts.apart }; assertEquals("listen has Watch's now", "Second", accounts.base.accountProfile?.name); act("signin_back"); compose.waitUntil(10_000) { nav.account == null }
    }
    @Test fun theLightsStandStillWithReducedMotion() { val inks = ScreenInks(WatchLook.accent)
        compose.setContent { CompositionLocalProvider(LocalMotionPolicy provides MotionPolicy(true, 1f)) { GlassScreen(com.musicglass.personal.SignInMoment(spinning = true, ring = .4f), inks); watchSignIn().backdrop(1f, androidx.compose.ui.Modifier) } }
        // With anything moving for ever the clock would never come to rest.
        compose.mainClock.autoAdvance = true; compose.waitForIdle()
    }
}
