package com.musicglass.desktop

import kotlinx.coroutines.runBlocking
import org.junit.Assume.assumeTrue
import org.junit.Test
import kotlin.test.assertTrue

/**
 * Live, by hand only: `RIFF_ENDED_SIGN_IN_PROBE=<song id>,...` opens each song as the player does once YouTube has ended the
 * sign-in, and reads its first bytes. Signed out, without an account, and without sound.
 */
class EndedSignInProbe {
    @Test fun publicSongsOpenWithoutTheAccount() {
        val ids = System.getenv("RIFF_ENDED_SIGN_IN_PROBE").orEmpty().split(',').filter { it.matches(Regex("[A-Za-z0-9_-]{11}")) }
        assumeTrue(ids.isNotEmpty())
        val folder = kotlin.io.path.createTempDirectory("riff-ended-").toFile()
        // The sound is kept in the data folder; without this it would be the installed Riff's own.
        val before = System.setProperty("riff.data.dir", folder.path)
        try {
            WorkerMusicSessions({ _, _ -> error("no account") }).use { sessions -> DesktopProvider(folder).use { provider ->
                for (id in ids) {
                    val started = System.nanoTime()
                    AccountAudioShortcut(behind = {}).open(signedIn = { sessions.open("account_" + "a".repeat(64), id) }) { runBlocking { provider.openAudio(id) } }.use { sound ->
                        val read = sound.readAt(0, ByteArray(4096), 0, 4096)
                        println("ENDED_SIGN_IN $id read=$read seconds=${sound.durationMs / 1000} ms=${elapsedMs(started)}")
                        assertTrue(read > 0, id)
                    }
                }
            } }
        } finally { if (before == null) System.clearProperty("riff.data.dir") else System.setProperty("riff.data.dir", before); folder.deleteRecursively() }
    }
}
