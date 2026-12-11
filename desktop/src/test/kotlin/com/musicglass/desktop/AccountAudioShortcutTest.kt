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
        val shortcut = AccountAudioShortcut(holdMs = 1_000, now = { clock })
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
        assertEquals(listOf("in"), calls, "the account is asked again once the hold ends")
    }

    @Test fun anAccountOnlySongStillTriesTheAccount() {
        val shortcut = AccountAudioShortcut(holdMs = 1_000, now = { 0L })
        val bytes = emptyAccountBytes()
        shortcut.open({ throw noStream }) { bytes }
        assertSame(bytes, shortcut.open({ bytes }) { throw java.io.IOException("age limited") })
        shortcut.open({ throw noStream }) { bytes }
        assertFailsWith<AccountAudioSourceFailure> { shortcut.open({ throw noStream }) { throw java.io.IOException("gone") } }
    }
}
