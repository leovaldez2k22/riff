package com.musicglass.desktop

import kotlinx.coroutines.runBlocking
import org.junit.Test
import kotlin.test.*

/** Parity register, ProviderLibraryRepository.removePlaylistSong: one entry out of an editable YouTube Music playlist (recorded replies only). */
class RemovePlaylistSongTest {
    private val token = AccountToken("account_test", 1L, "Test")
    private fun card(id: String, set: String) = ProviderHomeCard("Song $id", "", null, videoId = id, setVideoId = set)

    private class Writer(val reply: () -> MutationReply) : AccountMutationClient {
        val calls = mutableListOf<String>()
        override suspend fun rating(id: String): Boolean? = null
        override suspend fun rate(id: String, liked: Boolean) = MutationReply(200, """{"responseContext":{}}""")
        override suspend fun append(playlist: String, id: String) = MutationReply(200, """{"status":"STATUS_SUCCEEDED"}""")
        override suspend fun create(title: String) = MutationReply(200, """{"playlistId":"PLnew"}""")
        override suspend fun removePlaylistSong(playlist: String, setVideoId: String, videoId: String): MutationReply {
            calls += "remove:$playlist:$setVideoId:$videoId"; return reply()
        }
    }

    private fun library(writer: Writer, remaining: List<ProviderHomeCard>) =
        ProviderLibrary(token, 1L, { DesktopCatalogPage(remaining, null, editable = true) }, { true }, writer)

    @Test fun anAcknowledgedRemovalSendsTheEntryAndTheSong() = runBlocking {
        val writer = Writer { MutationReply(200, """{"status":"STATUS_SUCCEEDED"}""") }
        assertTrue(library(writer, emptyList()).removePlaylistSong("VLPLabc123", "set-2", "bbbbbbbbbbb").success)
        assertEquals(listOf("remove:VLPLabc123:set-2:bbbbbbbbbbb"), writer.calls)
    }

    @Test fun aRefusalFailsAndIsNotSentAgain() = runBlocking {
        val writer = Writer { MutationReply(200, """{"status":"STATUS_FAILED"}""") }
        val result = library(writer, emptyList()).removePlaylistSong("VLPLabc123", "set-2", "bbbbbbbbbbb")
        assertFalse(result.success); assertEquals(1, writer.calls.size)
    }

    @Test fun anUnknownAnswerIsSettledByReadingThePlaylistBack() = runBlocking {
        val gone = Writer { MutationReply(503, "") }
        assertTrue(library(gone, listOf(card("aaaaaaaaaaa", "set-1"))).removePlaylistSong("VLPLabc123", "set-2", "bbbbbbbbbbb").success)
        val still = Writer { MutationReply(503, "") }
        val result = library(still, listOf(card("bbbbbbbbbbb", "set-2"))).removePlaylistSong("VLPLabc123", "set-2", "bbbbbbbbbbb")
        assertFalse(result.success); assertEquals(AccountMutationUnconfirmed().message, result.message)
        assertEquals(1, still.calls.size, "never sent twice")
    }

    @Test fun onlyEditablePlaylistsAndRealIdsAreSent() = runBlocking {
        val writer = Writer { MutationReply(200, """{"status":"STATUS_SUCCEEDED"}""") }
        val lib = library(writer, emptyList())
        assertFalse(lib.removePlaylistSong("VLLM", "set-2", "bbbbbbbbbbb").success, "Liked songs is not edited this way")
        assertFalse(lib.removePlaylistSong("VLPLabc123", "", "bbbbbbbbbbb").success)
        assertFalse(lib.removePlaylistSong("VLPLabc123", "set-2", "short").success)
        assertTrue(writer.calls.isEmpty())
    }

    @Test fun theRemovalNoticeOffersUndoThatAddsTheSongBack() {
        val entry = RemovedRemoteEntry("VLPLabc123", "bbbbbbbbbbb", token)
        val sent = mutableListOf<DesktopCommand>()
        noticeUndo(HostSnapshot(notificationMessage = REMOVED_FROM_PLAYLIST, undoMessage = REMOVED_FROM_PLAYLIST, removedRemoteEntry = entry)) { sent += it }!!.invoke()
        assertEquals(DesktopCommand.AccountWrite(AccountWriteAction.AddBackToRemotePlaylist("VLPLabc123", "bbbbbbbbbbb", token)), sent.single())
        assertNull(noticeUndo(HostSnapshot(notificationMessage = "Something else", undoMessage = REMOVED_FROM_PLAYLIST, removedRemoteEntry = entry)) {})
        val stale = HostSnapshot(notificationMessage = REMOVED_FROM_PLAYLIST, undoMessage = REMOVED_FROM_PLAYLIST, removedRemoteEntry = entry, djUndoAvailable = true)
        sent.clear(); noticeUndo(stale) { sent += it }!!.invoke()
        assertIs<DesktopCommand.AccountWrite>(sent.single(), "a stale undo state does not answer this notice")
    }

    @Test fun theRowOffersRemoveOnlyOnAnEditableSignedInPlaylist() {
        val song = card("bbbbbbbbbbb", "set-2").song("account_test")
        val model = CollectionPageModel("playlist", "Mix", "", listOf(song), "", RiffColors.raised, 1, false,
            remoteBrowseId = "VLPLabc123", remoteEditable = true, remoteEntries = listOf("set-2"))
        val signedIn = HostSnapshot(accountState = AccountState.SignedIn(AccountProfile("Test")), accountToken = token)
        val asked = mutableListOf<AccountWriteAction.RemoveFromRemotePlaylist>()
        val action = removeFromRemotePlaylistAction(song, model, 0, signedIn) { asked += it }.single()
        action.run()
        assertEquals(AccountWriteAction.RemoveFromRemotePlaylist("VLPLabc123", "set-2", "bbbbbbbbbbb", token), asked.single(), "asks first, sends nothing")
        assertTrue(removeFromRemotePlaylistAction(song, model.copy(remoteEditable = false), 0, signedIn) {}.isEmpty())
        assertTrue(removeFromRemotePlaylistAction(song, model, 0, HostSnapshot()) {}.isEmpty())
        assertTrue(removeFromRemotePlaylistAction(song, model.copy(remoteEntries = listOf(null)), 0, signedIn) {}.isEmpty())
    }
}
