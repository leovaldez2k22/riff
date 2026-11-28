package com.musicglass.desktop

import java.io.File
import java.time.Instant
import kotlinx.coroutines.runBlocking
import kotlin.test.*

class MusicCookieRotationTest {
    private val rotation = MusicCookieRotation(mapOf("SIDCC" to "fresh-value"))

    @Test fun collectsOnlyAllowedNonDeletionValuesFromSuccessfulYouTubeResponses() {
        val headers = listOf(
            "SIDCC=fresh-value; Secure",
            "__Secure-1PSIDTS=stamp==; Path=/; Secure",
            "__Secure-3PSIDTS=; Path=/",
            "__Secure-1PSIDCC=discard; Max-Age=0",
            "__Secure-3PSIDCC=discard; Expires=Wed, 09 Jun 2021 10:18:14 GMT",
            "SAPISID=never-replace",
            "SIDCC=discard; Expires=Thu, 01-Jan-1970 00:00:00 GMT"
        )
        val now = Instant.parse("2026-11-22T00:00:00Z")
        assertEquals(mapOf("SIDCC" to "fresh-value", "__Secure-1PSIDTS" to "stamp=="),
            collectMusicCookieRotation("music.youtube.com", 200, headers, now)?.values)
        assertNull(collectMusicCookieRotation("music.youtube.com", 403, headers, now))
        assertNull(collectMusicCookieRotation("youtube.com.example", 200, headers, now))
    }

    @Test fun hostResealsCurrentOwnerAndDropsOldOrWrongWorkerResults(): Unit = runBlocking {
        val coordinator = AccountSessionCoordinator()
        val vault = FakeMusicVault()
        val sessions = DesktopMusicSessions(File("unused"), coordinator, vault, acceptingMusicProbe)
        val initial = MusicSession("SAPISID=primary; SIDCC=old", "fixture", "owner", "0")
        assertTrue(sessions.accept(initial))
        val stale = assertNotNull(sessions.lease())
        assertTrue(sessions.accept(MusicSession("SAPISID=replacement; SIDCC=old", "fixture", "owner", "0")))
        val current = assertNotNull(sessions.lease())
        assertFalse(sessions.persistRotatedCookies(stale, rotation))
        assertFalse(sessions.persistRotatedCookies(current, rotation) { false })
        assertTrue(sessions.persistRotatedCookies(current, rotation))
        assertTrue(sessions.accepts(current))
        val bytes = assertNotNull(vault.load(current.token.scope, "cookies"))
        assertEquals("SAPISID=replacement; SIDCC=fresh-value", musicSessionFromBytes(bytes).cookie)
        assertTrue(sessions.accept(fakeMusicSession("other-account")))
        assertFalse(sessions.persistRotatedCookies(current, rotation))
    }

    @Test fun workerReportsUpdatesOnlyForTheInstalledSession() {
        val reports = mutableListOf<AudioEvent.MusicCookiesRotated>()
        val providers = mutableListOf<(MusicCookieRotation) -> Unit>()
        WorkerMusicSessions({ _, onRotation ->
            providers += onRotation
            object : WorkerMusicSessions.AccountAudioClient {
                override fun open(id: String) = emptyAccountBytes()
                override fun close() = Unit
            }
        }, rotated = { reports += it }).use { worker ->
            worker.update(AudioCommand.MusicSessionUpdate(1, 4, fakeMusicSession("first")))
            worker.update(AudioCommand.MusicSessionUpdate(2, 5, fakeMusicSession("second")))
            providers.first()(rotation)
            providers.last()(rotation)
            val report = reports.single()
            assertEquals(5L, report.sessionSequence)
            assertEquals(musicScopeFor("second"), report.accountScope)
            assertEquals(rotation.values, report.rotation.values)
        }
    }
}
