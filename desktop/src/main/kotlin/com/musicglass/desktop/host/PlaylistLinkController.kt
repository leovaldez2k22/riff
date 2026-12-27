package com.musicglass.desktop

import kotlinx.coroutines.*

/** Reads a pasted playlist and copies it to the account; every answer is dropped when another link or account came since. */
internal class PlaylistLinkController(private val host: HostContext) {
    /** Test seam: a page of the playlist with this id. */
    internal var pages: (suspend (String, String?) -> LinkedPage)? = null
    private var job: Job? = null
    private var ticket = 0L
    private var copy: LinkCopy? = null
    private var view
        get() = host.snapshot.playlistLink
        set(value) { host.mutableState.value = host.snapshot.copy(playlistLink = value) }

    /** Another account must neither see nor finish what this one began. */
    fun accountChanged() { job?.cancel(); ticket++; copy = null; if (view != PlaylistLinkView()) view = PlaylistLinkView(view.serial + 1) }

    fun handle(action: PlaylistLinkAction) {
        val now = view
        when (action) {
            is PlaylistLinkAction.Look -> if (!now.saving) look(action.text)
            is PlaylistLinkAction.Turn -> if (now.begun == null && action.place in now.list?.songs.orEmpty().indices)
                view = now.copy(without = if (action.place in now.without) now.without - action.place else now.without + action.place)
            PlaylistLinkAction.TurnAll -> if (now.begun == null)
                view = now.copy(without = if (now.without.isEmpty()) now.list?.songs.orEmpty().indices.toSet() else emptySet())
            is PlaylistLinkAction.Save -> save(action)
            PlaylistLinkAction.Stop -> if (now.reading) { job?.cancel(); ticket++; view = PlaylistLinkView(now.serial + 1) }
                // Before YouTube Music has answered, only it knows whether the playlist was made.
                else if (now.saving) { job?.cancel(); ticket++; stopped(now.serial, if (copy?.made != null) "Stopped. The songs copied so far are in the playlist." else "Stopped. If the playlist is already in your account, delete it there.") }
            PlaylistLinkAction.Clear -> if (!now.saving) { job?.cancel(); ticket++; copy = null; view = PlaylistLinkView(now.serial + 1) }
        }
    }

    private fun look(text: String) {
        job?.cancel(); copy = null; val mine = ++ticket; val serial = view.serial + 1
        val link = playlistIn(text)
        if (link !is PastedLink.Playlist) { view = PlaylistLinkView(serial, problem = if (link == PastedLink.Mix) LINK_MIX else LINK_NONE); return }
        view = PlaylistLinkView(serial, reading = true)
        fun show(next: PlaylistLinkView) = host.enqueue { if (mine == ticket && host.snapshot.running) view = next }
        // Read as the account that is signed in, so that its own private playlists open too; without one, as anybody.
        val lease = host.musicSessions.lease()
        job = host.scope.launch(Dispatchers.IO) {
            try {
                val list = readLinked({ token -> pages?.invoke(link.id, token) ?: (if (lease != null) host.musicCatalog.client(lease) as? DesktopProvider else null)?.linkedPage(link.id, token)
                    ?: host.publicCatalogProvider.value.linkedPage(link.id, token) }) { count -> show(PlaylistLinkView(serial, reading = true, count = count)) }
                show(PlaylistLinkView(serial, list.copy(name = list.name.take(LINK_NAME_LONGEST))))
            } catch (stopped: CancellationException) { throw stopped }
            catch (error: Exception) {
                if (error is MusicSessionRefused && lease != null) host.accountRuntime.checkSession(lease.token, forced = true)
                show(PlaylistLinkView(serial, problem = when {
                    error is PlaylistLinkProblem -> error.message
                    isOfflineFailure(error) -> "You are offline. Connect to the internet and look again."
                    (error as? ProviderHttpException)?.status in setOf(400, 404) -> LINK_HIDDEN
                    else -> "YouTube did not send this playlist. Try again."
                }))
            }
        }
    }

    private fun save(action: PlaylistLinkAction.Save) {
        val now = view; val list = now.list ?: return; val name = now.begun ?: action.name.trim()
        if (now.saving || now.saved != null || now.chosen == 0 || name.isEmpty() || name.length > LINK_NAME_LONGEST) return
        val (lease, library) = host.accountWrites.writerFor(action.expected)
        fun still() = host.snapshot.running && host.musicSessions.accepts(lease)
        val one = copy ?: LinkCopy(name, list.songs.filterIndexed { at, _ -> at !in now.without }.map { it.id },
            LinkTarget(library::createPlaylist, library::addMany) { id -> library.completePlaylist(id).ids }, ::still).also { copy = it }
        val mine = ++ticket
        view = now.copy(problem = null, saving = true, begun = name, count = one.done)
        job?.cancel()
        job = host.scope.launch(Dispatchers.IO) {
            try {
                one.run { count -> host.enqueue { if (mine == ticket && still()) view = view.copy(count = count) } }
                host.enqueue { if (mine == ticket && still()) {
                    copy = null; view = view.copy(saving = false, saved = one.made, count = one.done); host.providerLibrary.mutated()
                } }
            } catch (stopped: CancellationException) { throw stopped }
            catch (error: Exception) {
                if (error is MusicSessionRefused && still()) host.accountRuntime.checkSession(lease.token, forced = true)
                host.enqueue { if (mine == ticket && still()) stopped(now.serial, error.message?.takeIf(String::isNotBlank) ?: "YouTube Music could not save the playlist. Try again.") }
            }
        }
    }

    /** The copy waits where it is. When nothing was made yet, everything can be changed again. */
    private fun stopped(serial: Int, words: String) {
        val one = copy ?: return; if (view.serial != serial) return
        val made = one.made != null
        if (!made) copy = null
        view = view.copy(saving = false, problem = words, count = one.done, begun = view.begun.takeIf { made })
        if (made) host.providerLibrary.mutated()
    }
}
internal const val LINK_NAME_LONGEST = 150
