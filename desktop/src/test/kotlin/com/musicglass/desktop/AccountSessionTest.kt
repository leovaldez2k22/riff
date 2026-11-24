package com.musicglass.desktop

import java.io.File
import java.io.ByteArrayOutputStream
import java.io.PrintStream
import kotlinx.coroutines.*
import kotlinx.serialization.json.*
import org.junit.Test
import kotlin.test.*

internal class FakeMusicVault:MusicSessionVault {
    val values=java.util.concurrent.ConcurrentHashMap<Pair<String,String>,ByteArray>()
    var failPointer=false
    override fun store(scope:String,kind:String,bytes:ByteArray){if(failPointer&&kind=="music_active")error("Fake storage failure");values[scope to kind]=bytes.copyOf()}
    override fun load(scope:String,kind:String)=values[scope to kind]?.copyOf()
    override fun delete(scope:String,kind:String){values.remove(scope to kind)}
}
internal fun fakeMusicSession(id:String="fixture-stable-identity",marker:String="invented-token-123")=MusicSession("SAPISID=$marker; __Secure-3PAPISID=$marker","fixture-visitor",id,"0",1)
internal val fakeMusicProfile=AccountProfile("Fixture listener","@fixture",null)
internal val acceptingMusicProbe=MusicSessionProbe{MusicProbeResult.Accepted(fakeMusicProfile)}
class AccountSessionTest {
    @Test fun sealedSessionRestoresAcrossCoordinatorsAndSignOutWipesItsFiles():Unit=runBlocking {
        val dir=kotlin.io.path.createTempDirectory("riff-music-session-").toFile()
        try{val a=AccountSessionCoordinator();val vault=DpapiMusicSessionVault(dir);val first=DesktopMusicSessions(dir,a,vault,acceptingMusicProbe)
            assertTrue(first.accept(fakeMusicSession()));val old=a.token.value;assertIs<AccountState.SignedIn>(a.state.value)
            assertTrue(dir.listFiles().orEmpty().none{it.readBytes().toString(Charsets.UTF_8).contains("invented-token-123")})
            val b=AccountSessionCoordinator();val second=DesktopMusicSessions(dir,b,DpapiMusicSessionVault(dir),acceptingMusicProbe)
            second.restore();assertEquals(old.scope,b.token.value.scope);assertNotEquals(old.nonce,b.token.value.nonce);assertFalse(b.isCurrent(old));assertEquals(AccountState.SignedIn(fakeMusicProfile),b.state.value)
            val lease=second.lease()!!;second.signOut();assertEquals(AccountState.SignedOut,b.state.value);assertEquals("guest",b.token.value.scope);assertFalse(second.accepts(lease));assertNull(second.lease());assertTrue(dir.listFiles().orEmpty().isEmpty())
        }finally{dir.deleteRecursively()}
    }
    @Test fun lateVerificationCannotCommitAfterSignOutOrCancellation():Unit=runBlocking {
        val entered=CompletableDeferred<Unit>();val release=CompletableDeferred<Unit>();val a=AccountSessionCoordinator();val vault=FakeMusicVault()
        val sessions=DesktopMusicSessions(File("unused"),a,vault,MusicSessionProbe{entered.complete(Unit);release.await();MusicProbeResult.Accepted(fakeMusicProfile)})
        val late=async{sessions.accept(fakeMusicSession())};entered.await();sessions.signOut();release.complete(Unit);assertFalse(late.await());assertTrue(vault.values.isEmpty());assertEquals(AccountState.SignedOut,a.state.value)
        val entered2=CompletableDeferred<Unit>();val release2=CompletableDeferred<Unit>()
        val other=DesktopMusicSessions(File("unused"),a,vault,MusicSessionProbe{entered2.complete(Unit);release2.await();MusicProbeResult.Accepted(fakeMusicProfile)})
        val cancelled=async{other.accept(fakeMusicSession())};entered2.await();other.cancelAttempt();release2.complete(Unit);assertFalse(cancelled.await());assertTrue(vault.values.isEmpty())
    }
    @Test fun corruptCredentialRetainsItsOwnerAndNeverTouchesGuestData():Unit=runBlocking {
        val dir=kotlin.io.path.createTempDirectory("riff-music-corrupt-").toFile()
        try{val a=AccountSessionCoordinator();val vault=DpapiMusicSessionVault(File(dir,"credentials"));val sessions=DesktopMusicSessions(dir,a,vault,acceptingMusicProbe)
            assertTrue(sessions.accept(fakeMusicSession()));val owner=a.token.value.scope
            val file=File(File(dir,"credentials"),com.musicglass.data.SqliteLibraryRepository.digest("$owner:cookies")+".dpapi");file.writeBytes(byteArrayOf(1,2,3))
            val guest=File(dir,"guest-data");guest.writeText("keep")
            val b=AccountSessionCoordinator();DesktopMusicSessions(dir,b,vault,acceptingMusicProbe).restore()
            assertEquals(owner,b.token.value.scope);assertEquals(SessionProblem.Corrupt,assertIs<AccountState.Expired>(b.state.value).reason);assertEquals("keep",guest.readText())
        }finally{dir.deleteRecursively()}
    }
    @Test fun refusalExpiresAndOfflineRestoreStaysSignedInWithTheSameOwner(): Unit = runBlocking {
        val a = AccountSessionCoordinator()
        val vault = FakeMusicVault()
        DesktopMusicSessions(File("unused"), a, vault, acceptingMusicProbe).accept(fakeMusicSession())
        for (reply in listOf(MusicProbeResult.Refused, MusicProbeResult.Unverified)) {
            val b = AccountSessionCoordinator()
            val restored = DesktopMusicSessions(File("unused"), b, vault, MusicSessionProbe { reply })
            restored.restore()
            assertEquals(a.token.value.scope, b.token.value.scope)
            if (reply == MusicProbeResult.Refused) {
                assertEquals(SessionProblem.Refused, assertIs<AccountState.Expired>(b.state.value).reason)
                assertNull(restored.lease())
            } else {
                assertEquals(AccountState.SignedIn(fakeMusicProfile), b.state.value)
                assertNotNull(restored.lease())
            }
            assertTrue(vault.values.isNotEmpty())
        }
    }

    @Test fun returnsProbeAtSixHoursAndUnauthorizedWaitsThirtySeconds(): Unit = runBlocking {
        val accounts = AccountSessionCoordinator()
        var now = 0L
        val checks = mutableListOf<Long>()
        var reply: MusicProbeResult = MusicProbeResult.Accepted(fakeMusicProfile)
        val sessions = DesktopMusicSessions(File("unused"), accounts, FakeMusicVault(),
            MusicSessionProbe { checks += now; reply }, healthClock = { now }, healthWait = { now += it })
        assertTrue(sessions.accept(fakeMusicSession()))
        val token = accounts.token.value
        reply = MusicProbeResult.Unverified
        now = 6 * 60 * 60_000L - 1
        assertNull(sessions.recheck(token))
        now++
        assertEquals(MusicProbeResult.Unverified, sessions.recheck(token))
        assertEquals(AccountState.SignedIn(fakeMusicProfile), accounts.state.value)
        assertEquals(token, accounts.token.value)
        reply = MusicProbeResult.Refused
        assertEquals(MusicProbeResult.Refused, sessions.recheck(token, forced = true))
        assertEquals(listOf(0L, 21_600_000L, 21_630_000L), checks)
        assertEquals(SessionProblem.Refused, assertIs<AccountState.Expired>(accounts.state.value).reason)
        assertEquals(token.scope, accounts.token.value.scope)
        assertNull(sessions.lease())
    }

    @Test fun lateRefusalCannotExpireAReplacementSession(): Unit = runBlocking {
        val accounts = AccountSessionCoordinator()
        val entered = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        var calls = 0
        val sessions = DesktopMusicSessions(File("unused"), accounts, FakeMusicVault(), MusicSessionProbe {
            if (++calls == 2) {
                entered.complete(Unit)
                release.await()
                MusicProbeResult.Refused
            } else MusicProbeResult.Accepted(fakeMusicProfile)
        }, healthWait = {})
        assertTrue(sessions.accept(fakeMusicSession("old")))
        val old = accounts.token.value
        val late = async { sessions.recheck(old, forced = true) }
        entered.await()
        assertTrue(sessions.accept(fakeMusicSession("new")))
        release.complete(Unit)
        assertNull(late.await())
        assertEquals(musicScopeFor("new"), sessions.lease()?.token?.scope)
    }

    @Test fun pointerFailureCannotPublishSignInAndLegacyOAuthStaysDisabled():Unit=runBlocking {
        val a=AccountSessionCoordinator();val vault=FakeMusicVault().apply{failPointer=true}
        assertFailsWith<IllegalStateException>{DesktopMusicSessions(File("unused"),a,vault,acceptingMusicProbe).accept(fakeMusicSession())}
        assertEquals(AccountState.SignedOut,a.state.value);assertEquals("guest",a.token.value.scope);assertTrue(vault.values.isEmpty())
        val dir=kotlin.io.path.createTempDirectory("riff-oauth-disabled-").toFile()
        try{File(dir,"desktop-oauth.json").writeText("{}");val legacy=DesktopAuthenticationCoordinator(dir,a);assertFalse(legacy.configured);assertFailsWith<IllegalStateException>{legacy.signIn()};assertNull(legacy.restoreSession())}finally{dir.deleteRecursively()}
    }
    @Test fun credentialsStayOutOfLogsPublicStateDiagnosticsAndValueStrings():Unit=runBlocking {
        val marker="unique-fake-cookie-"+java.util.UUID.randomUUID();val capture=ByteArrayOutputStream();val stdout=System.out;val stderr=System.err
        val a=AccountSessionCoordinator();val vault=FakeMusicVault();val sessions=DesktopMusicSessions(File("unused"),a,vault,acceptingMusicProbe)
        try{System.setOut(PrintStream(capture,true,"UTF-8"));System.setErr(PrintStream(capture,true,"UTF-8"))
            assertTrue(sessions.accept(fakeMusicSession(marker=marker)));val lease=sessions.lease()!!
            assertFalse(lease.toString().contains(marker));assertFalse(lease.session.toString().contains(marker));assertFalse(a.state.value.toString().contains(marker))
            val diagnostic=redactDiagnostics(buildJsonObject{put("cookie",marker);put("visitor",marker);put("accountState",a.state.value.toString())}).toString();assertFalse(diagnostic.contains(marker))
            sessions.signOut()
            val unavailable=DesktopMusicSessions(File("unused"),a,vault,MusicSessionProbe{throw java.io.IOException(marker)})
            assertFalse(unavailable.accept(fakeMusicSession(marker=marker)))
        }finally{System.setOut(stdout);System.setErr(stderr)}
        assertFalse(capture.toString("UTF-8").contains(marker))
    }
    @Test fun musicIdentityDoesNotAdoptAnOAuthChannelOrChooserPosition():Unit=runBlocking {
        val a=AccountSessionCoordinator();val id="UCabcdefghijklmnopqrstuv"
        assertNotEquals(a.scopeFor(id),musicScopeFor(id))
        val one=MusicSession("SAPISID=invented",null,"stable","0");val two=MusicSession("SAPISID=invented",null,"stable","3")
        assertEquals(musicScopeFor(one.syncId),musicScopeFor(two.syncId))
        assertFailsWith<IllegalArgumentException>{MusicSession("SAPISID=x\r\n",null,"stable","0")};assertFailsWith<IllegalArgumentException>{MusicSession("other=x",null,"stable","0")}
        assertFailsWith<IllegalArgumentException>{MusicSession("SAPISID=x",null,"null","0")}
    }
    @Test fun failedSignOutCleanupCannotRestoreTheSessionOnNextStart():Unit=runBlocking {
        val base=FakeMusicVault();var failDelete=false
        val vault=object:MusicSessionVault by base {override fun delete(scope:String,kind:String){if(failDelete&&kind=="cookies")error("Fake delete failure");base.delete(scope,kind)}}
        val a=AccountSessionCoordinator();val first=DesktopMusicSessions(File("unused"),a,vault,acceptingMusicProbe)
        assertTrue(first.accept(fakeMusicSession()));failDelete=true
        assertFailsWith<IllegalStateException>{first.signOut()};assertEquals(AccountState.SignedOut,a.state.value)
        val b=AccountSessionCoordinator();val after=DesktopMusicSessions(File("unused"),b,vault,MusicSessionProbe{error("Logout must not probe credentials")})
        after.restore();assertEquals(AccountState.SignedOut,b.state.value);assertNull(after.lease())
        failDelete=false;after.signOut();assertTrue(base.values.isEmpty())
    }
    @Test fun accountProfileUsesTheActiveHeaderAndOmitsEmail() {
        val parsed=parseAccountProfile(Json.parseToJsonElement("""{"activeAccountHeaderRenderer":{"accountName":{"simpleText":"Fixture listener"},"channelHandle":{"simpleText":"@fixture"},"email":{"simpleText":"private@example.test"}}}"""))!!
        assertEquals(fakeMusicProfile,parsed);assertFalse(parsed.toString().contains("private@example.test"));assertNull(parseAccountProfile(JsonObject(emptyMap())))
    }

    @Test fun savedAccountsPersistAcrossSwitchesRemoveOneAndWipeAllOnSignOut(): Unit = runBlocking {
        val dir = kotlin.io.path.createTempDirectory("riff-multi-account-").toFile()
        try {
            var now = 1_700_000_000_000L
            val profileA = AccountProfile("Personal", "@personal", null)
            val profileB = AccountProfile("Work", "@work", null)
            val probe = MusicSessionProbe { session ->
                when (session.syncId) {
                    "acc-a" -> MusicProbeResult.Accepted(profileA)
                    "acc-b" -> MusicProbeResult.Accepted(profileB)
                    else -> MusicProbeResult.Refused
                }
            }
            val coord1 = AccountSessionCoordinator()
            val sessions1 = DesktopMusicSessions(dir, coord1, DpapiMusicSessionVault(dir), probe, wallClock = { now })
            assertTrue(sessions1.accept(fakeMusicSession("acc-a", "token-a")))
            val scopeA = musicScopeFor("acc-a")
            now += 10_000L
            assertTrue(sessions1.accept(fakeMusicSession("acc-b", "token-b")))
            val scopeB = musicScopeFor("acc-b")
            assertEquals(listOf(scopeB, scopeA), sessions1.savedAccounts.value.map { it.scope })

            // Restore into a fresh coordinator: both saved accounts survive restart, B is active.
            val coord2 = AccountSessionCoordinator()
            val sessions2 = DesktopMusicSessions(dir, coord2, DpapiMusicSessionVault(dir), probe, wallClock = { now + 20_000L })
            sessions2.restore()
            assertEquals(scopeB, coord2.token.value.scope)
            assertEquals(listOf(scopeB, scopeA), sessions2.savedAccounts.value.map { it.scope })

            // 1-click switch back to A without opening Google.
            assertEquals(SwitchAccountResult.Switched, sessions2.switchTo(scopeA, coord2.token.value))
            assertEquals(scopeA, coord2.token.value.scope)
            assertEquals(AccountState.SignedIn(profileA), coord2.state.value)
            assertEquals(listOf(scopeA, scopeB), sessions2.savedAccounts.value.map { it.scope })

            // Removing inactive B leaves A signed in and deletes only B's cookies.
            assertFalse(sessions2.removeSavedAccount(scopeA), "cannot remove active account without sign-out")
            assertTrue(sessions2.removeSavedAccount(scopeB))
            assertEquals(listOf(scopeA), sessions2.savedAccounts.value.map { it.scope })
            assertEquals(AccountState.SignedIn(profileA), coord2.state.value)
            assertEquals(SwitchAccountResult.NeedsSignIn, sessions2.switchTo(scopeB, coord2.token.value))

            // Full sign-out wipes active session, saved accounts manifest, and all vault files.
            sessions2.signOut()
            assertEquals(AccountState.SignedOut, coord2.state.value)
            assertTrue(sessions2.savedAccounts.value.isEmpty())
            assertTrue(dir.listFiles().orEmpty().isEmpty())
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test fun refusedSwitchKeepsCurrentAccountUntouched(): Unit = runBlocking {
        val vault = FakeMusicVault()
        val coord = AccountSessionCoordinator()
        var refuseA = false
        val probe = MusicSessionProbe { session ->
            when {
                session.syncId == "acc-a" && refuseA -> MusicProbeResult.Refused
                session.syncId == "acc-a" -> MusicProbeResult.Accepted(AccountProfile("A", "@a", null))
                else -> MusicProbeResult.Accepted(AccountProfile("B", "@b", null))
            }
        }
        val sessions = DesktopMusicSessions(File("unused"), coord, vault, probe)
        assertTrue(sessions.accept(fakeMusicSession("acc-a", "token-a")))
        assertTrue(sessions.accept(fakeMusicSession("acc-b", "token-b")))
        val activeToken = coord.token.value
        val activeLease = sessions.lease()!!
        refuseA = true
        assertEquals(SwitchAccountResult.NeedsSignIn, sessions.switchTo(musicScopeFor("acc-a"), activeToken))
        assertEquals(activeToken, coord.token.value)
        assertTrue(sessions.accepts(activeLease))
    }
}
