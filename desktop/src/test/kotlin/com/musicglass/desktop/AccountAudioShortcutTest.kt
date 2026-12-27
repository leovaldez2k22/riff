package com.musicglass.desktop

import com.metrolist.innertubex.extraction.StreamResolveException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertSame

/** Owner, 11 December 2026: songs started slowly while every signed-in lookup failed before the signed-out one played. */
class AccountAudioShortcutTest {
    private val noStream = AccountAudioSourceFailure(StreamResolveException(StreamResolveException.Reason.UNAVAILABLE, "none"))

    @Test fun afterAFailedAccountLookupSongsOpenSignedOutFirst() {
        var clock = 0L
        val behind = mutableListOf<() -> Unit>()
        val shortcut = AccountAudioShortcut(holdMs = 1_000, now = { clock }, behind = { behind += it })
        val bytes = emptyAccountBytes()
        val calls = mutableListOf<String>()
        val failing = { calls += "in"; throw noStream }
        assertSame(bytes, shortcut.open(failing) { calls += "out"; bytes })
        assertEquals(listOf("in", "out"), calls)
        calls.clear()
        assertSame(bytes, shortcut.open(failing) { calls += "out"; bytes })
        assertEquals(listOf("out"), calls, "the account isn't asked while the signed-out lookup works")
        calls.clear(); clock = 2_000
        assertSame(bytes, shortcut.open({ calls += "in"; bytes }) { calls += "out"; bytes })
        // Problem 2 (25 December 2026): the song no longer waits for the account when the hold ends.
        assertEquals(listOf("out"), calls, "the song plays signed out")
        assertSame(bytes, shortcut.open({ calls += "in"; bytes }) { calls += "out"; bytes })
        assertEquals(1, behind.size, "the account is asked once, behind the song")
        behind.single()()
        assertEquals(listOf("out", "out", "in"), calls)
        calls.clear(); shortcut.open({ calls += "in"; bytes }) { calls += "out"; bytes }
        assertEquals(listOf("in"), calls, "and used again once it answers")
    }

    @Test fun anAccountOnlySongStillTriesTheAccount() {
        val shortcut = AccountAudioShortcut(holdMs = 1_000, now = { 0L })
        val bytes = emptyAccountBytes()
        shortcut.open({ throw noStream }) { bytes }
        assertSame(bytes, shortcut.open({ bytes }) { throw java.io.IOException("age limited") })
        shortcut.open({ throw noStream }) { bytes }
        assertFailsWith<AccountAudioSourceFailure> { shortcut.open({ throw noStream }) { throw java.io.IOException("gone") } }
    }

    /** Owner, 27 December 2026: "connect the source's Music account to play this track", for a song everyone can play. */
    @Test fun withoutTheAccountASongPlaysSignedOut() {
        val bytes = emptyAccountBytes()
        fun fresh() = AccountAudioShortcut(holdMs = 1_000, now = { 0L }, behind = {})
        assertSame(bytes, fresh().open({ throw AccountAudioUnavailable() }) { bytes })
        assertFailsWith<AccountAudioUnavailable>("only the account can play it") { fresh().open({ throw AccountAudioUnavailable() }) { throw noStream.cause!! } }
        assertEquals("offline", assertFailsWith<java.io.IOException> { fresh().open({ throw AccountAudioUnavailable() }) { throw java.io.IOException("offline") } }.message)
        var asked = 0
        val held = fresh(); held.open({ throw noStream }) { bytes }
        assertEquals("offline", assertFailsWith<java.io.IOException> { held.open({ throw AccountAudioUnavailable() }) { asked++; throw java.io.IOException("offline") } }.message)
        assertEquals(1, asked, "not looked up twice")
    }

    @Test fun afterARefusalTheReplayOpensSignedOut() {
        val bytes = emptyAccountBytes(); val behind = mutableListOf<() -> Unit>(); var clock = 0L
        val shortcut = AccountAudioShortcut(holdMs = 1_000, now = { clock }, behind = { behind += it })
        assertFailsWith<AccountAudioExpired> { shortcut.open({ throw AccountAudioExpired("account_a", 1) }) { bytes } }
        assertSame(bytes, shortcut.open({ error("not asked") }) { bytes })
        clock = 2_000; var loud = 0; var quiet = 0
        assertSame(bytes, shortcut.open({ loud++; bytes }, { quiet++; throw AccountAudioExpired("account_a", 1) }) { bytes })
        behind.single()(); assertEquals(0 to 1, loud to quiet, "the account asked behind a song does not stop it")
        assertEquals(true, shortcut.signedOutFirst())
    }

    /** Owner, 12 December 2026: a new session starts signed out first too, while the hold kept on disk lasts. */
    @Test fun theHoldIsKeptAcrossSessions() {
        val store = java.io.File.createTempFile("riff-shortcut", ".txt").apply { delete(); deleteOnExit() }
        var clock = 0L
        AccountAudioShortcut(holdMs = 1_000, now = { clock }, store = store).open({ throw noStream }) { emptyAccountBytes() }
        val next = AccountAudioShortcut(holdMs = 1_000, now = { clock }, store = store)
        assertEquals(true, next.signedOutFirst(), "a new session reads the hold")
        clock = 2_000
        assertEquals(true, AccountAudioShortcut(holdMs = 1_000, now = { clock }, store = store).signedOutFirst(), "songs open signed out until the account answers again")
        store.writeText("99999999999999")
        assertEquals(false, AccountAudioShortcut(holdMs = 1_000, now = { clock }, store = store).signedOutFirst(), "a hold longer than allowed is ignored")
    }

    /** Owner, 12 December 2026: the start-up look-ahead travels to the worker and names only a song. */
    @Test fun aLookAheadCrossesThePipeAndRefusesAnythingElse() {
        val out = java.io.ByteArrayOutputStream()
        val command = AudioCommand.LookAhead(7, "youtube:dQw4w9WgXcQ")
        AudioIpcTransport.writeCommand(java.io.DataOutputStream(out), command)
        assertEquals(command, AudioIpcTransport.readCommand(java.io.DataInputStream(java.io.ByteArrayInputStream(out.toByteArray()))))
        assertFailsWith<IllegalArgumentException> { AudioCommand.LookAhead(8, "C:/Windows/notepad.exe") }
        assertFailsWith<IllegalArgumentException> { AudioCommand.LookAhead(9, "https://example.com/a.m4a") }
    }
}
