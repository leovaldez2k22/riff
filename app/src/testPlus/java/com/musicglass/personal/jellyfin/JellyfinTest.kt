package com.musicglass.personal.jellyfin

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.musicglass.personal.TokenSeal
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Finding a Jellyfin server, signing in to it, and what is kept of that. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class JellyfinTest {
    private var version = "12.4.0"; private var ready = "true"; private var approved = false; private var quick = "true"
    private val server = StandInServer(::answer); private val asked get() = server.asked
    private val url = server.url
    private val api = JellyfinApi(JellyfinDevice("device-1", "Pixel \"8\", Größe", "1.0"))
    private val prefs = ApplicationProvider.getApplicationContext<Context>().getSharedPreferences("jf_test", Context.MODE_PRIVATE)
    private var seals = true
    private val seal = object : TokenSeal { override fun seal(plain: String) = if (seals) plain.reversed() else null; override fun open(sealed: String) = if (seals) sealed.reversed() else null }
    @After fun stop() { server.close(); prefs.edit().clear().commit() }

    private fun answer(it: Asked): Said {
        val user = """{"User":{"Id":"u1","Name":"Ann","Policy":{"IsAdministrator":true}},"AccessToken":"token-123456"}"""
        return when (it.path) {
            "/System/Info/Public", "/home/System/Info/Public" -> Said(200, """{"ServerName":"Den","Version":"$version","ProductName":"Jellyfin Server","Id":"s1","StartupWizardCompleted":$ready}""")
            "/moved/System/Info/Public" -> Said(302, location = "/home/System/Info/Public")
            "/other/System/Info/Public" -> Said(200, "<html>Hello</html>")
            "/Users/AuthenticateByName" -> if ("\"Pw\":\"right\"" in it.body) Said(200, user) else Said(401)
            "/QuickConnect/Enabled" -> Said(200, quick)
            "/QuickConnect/Initiate" -> Said(200, """{"Code":"498546","Secret":"AB12"}""")
            "/QuickConnect/Connect" -> Said(200, """{"Authenticated":$approved}""").also { approved = true }
            "/Users/AuthenticateWithQuickConnect" -> Said(200, user)
            "/Sessions/Logout" -> Said(204)
            "/elsewhere" -> Said(302, location = "/Sessions/Logout")
            else -> Said(404)
        }
    }
    private fun trouble(work: () -> Unit): JellyfinTrouble? = try { work(); null } catch (e: JellyfinException) { e.trouble }

    @Test fun aHomeAddressIsTriedOnJellyfinsPortAndOthersOverHttpsFirst() {
        assertEquals(listOf("http://192.168.1.5:8096", "https://192.168.1.5:8920", "https://192.168.1.5", "http://192.168.1.5"), jellyfinAddresses(" 192.168.1.5/ "))
        assertEquals("http://nas:8096", jellyfinAddresses("nas").first()); assertEquals("https://jelly.example.com/jf", jellyfinAddresses("jelly.example.com/jf").first())
        assertEquals(listOf("http://192.168.1.5:9000", "https://192.168.1.5:9000"), jellyfinAddresses("192.168.1.5:9000")); assertEquals("https://jelly.example.com:9000", jellyfinAddresses("jelly.example.com:9000").first())
        assertEquals(listOf("http://jelly.example.com"), jellyfinAddresses("http://jelly.example.com/")); assertEquals(listOf("https://a.example/x"), jellyfinAddresses("https://a.example/x?token=1#2"))
    }
    @Test fun whatIsNoAddressIsNotTried() { for (bad in listOf("", "  ", "two words", "ftp://a.example", "javascript://x", "http://me:secret@a.example")) assertTrue(bad, jellyfinAddresses(bad).isEmpty()) }
    @Test fun homeIsHome() { for (h in listOf("10.0.0.2", "172.16.4.1", "192.168.0.9", "nas", "nas.local", "100.100.1.1", "::1")) assertTrue(h, atHome(h)); for (a in listOf("172.32.0.1", "8.8.8.8", "jellyfin.example.com", "100.128.0.1")) assertFalse(a, atHome(a)) }
    @Test fun tooOldIsTooOld() { for (v in listOf("10.10.0", "10.11.3", "12.4.0", "11")) assertTrue(v, jellyfinNewEnough(v)); for (v in listOf("10.9.11", "10.8", "9.0.0")) assertFalse(v, jellyfinNewEnough(v)); assertTrue(jellyfinNewEnough("unstable")) }

    @Test fun aServerIsFoundWithoutSayingWhoAsks() { val found = api.find(url); assertEquals(JellyfinServer("s1", "Den", url, "12.4.0"), found); assertTrue(found.open); assertNull(asked.single().auth) }
    @Test fun aServerBehindARedirectIsKeptWhereItIs() = assertEquals("$url/home", api.find("$url/moved").url)
    @Test fun whatIsWrongIsSaid() {
        assertEquals(JellyfinTrouble.NotJellyfin, trouble { api.find("$url/other") }); assertEquals(JellyfinTrouble.NotJellyfin, trouble { api.find("$url/nothing") }); assertEquals(JellyfinTrouble.Unreachable, trouble { api.find("http://127.0.0.1:1") }); assertEquals(JellyfinTrouble.Address, trouble { api.find("a b") })
        version = "10.9.0"; assertEquals(JellyfinTrouble.TooOld, trouble { api.find(url) }); version = "12.0"; ready = "false"; assertEquals(JellyfinTrouble.NotSetUp, trouble { api.find(url) })
    }
    @Test fun theTokenTravelsInTheHeaderOnlyAndNeverAfterARedirect() {
        api.signOut(url, "token-123456"); val last = asked.last(); assertTrue(last.auth!!.endsWith(", Token=\"token-123456\"")); assertNull(last.query); assertEquals("MediaBrowser Client=\"Riff\", Device=\"Pixel 8 Gre\", DeviceId=\"device-1\", Version=\"1.0\"", last.auth!!.substringBefore(", Token"))
        assertEquals(JellyfinTrouble.Failed, trouble { api.call(url, "/elsewhere", token = "token-123456") }); assertEquals("/elsewhere", asked.last().path)
    }

    @Test fun aPasswordSignsInAndIsNotKept() = runBlocking {
        val accounts = JellyfinAccounts(prefs, seal); val join = JellyfinJoin(api, accounts, Dispatchers.IO)
        join.find(url); assertFalse(join.signIn("Ann", "wrong")); assertEquals(JellyfinTrouble.Refused.said(), join.trouble); assertTrue(accounts.all.isEmpty())
        assertTrue(join.signIn(" Ann ", "right")); assertNull(join.server); assertEquals("Ann", accounts.active!!.user); assertTrue(accounts.active!!.admin)
        val kept = prefs.all.values.joinToString(); assertFalse("right" in kept); assertFalse("token-123456" in kept)
        val again = JellyfinAccounts(prefs, seal); assertEquals(accounts.all, again.all); assertEquals(accounts.device, again.device)
    }
    @Test fun aCodeSignsInOnceItWasTyped() = runBlocking {
        val accounts = JellyfinAccounts(prefs, seal); val join = JellyfinJoin(api, accounts, Dispatchers.IO); join.find(url); join.askCode(); assertEquals("498546", join.code!!.code)
        assertTrue(join.awaitCode(everyMs = 1)); assertEquals(2, asked.count { it.path == "/QuickConnect/Connect" }); assertEquals("s1", accounts.active!!.key); assertNull(join.code)
        quick = "false"; join.find(url); join.askCode(); assertNull(join.code); assertEquals(JellyfinTrouble.NoQuickConnect.said(), join.trouble)
    }
    @Test fun oneServerIsInUseAndTheNextTakesOver() {
        val accounts = JellyfinAccounts(prefs, seal); val user = JellyfinUser("u", "Ann", "token-123456", false); for (id in listOf("a", "b", "c")) assertTrue(accounts.add(JellyfinServer(id, id, "https://$id.example", "12.4.0"), user))
        assertEquals("c", accounts.active!!.key); accounts.use("a"); assertEquals("a", JellyfinAccounts(prefs, seal).active!!.key); accounts.remove("a"); assertEquals("b", accounts.active!!.key); assertFalse(prefs.all.keys.any { it.endsWith("_a") })
        accounts.add(JellyfinServer("b", "new name", "https://b.example", "12.5.0"), user); assertEquals(listOf("new name", "c"), accounts.all.map { it.server.name }); accounts.remove("b"); accounts.remove("c"); assertNull(accounts.active)
    }
    @Test fun aTokenAndroidCannotSealIsNotKeptAndOneItCannotOpenAsksAgain() {
        val user = JellyfinUser("u", "Ann", "token-123456", false); val at = JellyfinServer("a", "a", "https://a.example", "12.4.0"); JellyfinAccounts(prefs, seal).add(at, user); seals = false
        val later = JellyfinAccounts(prefs, seal); assertNull(later.active!!.token); assertFalse(later.add(at.copy(id = "z"), user)); assertEquals(1, later.all.size)
    }
    @Test fun theWifisAnswersAreReadWithCare() {
        assertEquals(JellyfinServer("x", "Den", "http://192.168.1.5:8096", ""), jellyfinAnswer("""{"Address":"http://192.168.1.5:8096","Id":"x","Name":"Den","EndpointAddress":null}"""))
        for (bad in listOf("", "hello", "{}", """{"Address":"file:///etc","Id":"x"}""", """{"Address":"http://a","Id":""}""")) assertNull(bad, jellyfinAnswer(bad))
    }
}
