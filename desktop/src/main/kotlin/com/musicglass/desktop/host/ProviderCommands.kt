package com.musicglass.desktop

import kotlinx.coroutines.Job
import com.musicglass.data.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json

/**
 * PLAN.md Task 3.6: search, suggestions, shared links, catalog browsing and the account. Every network result is
 * applied only if the request is still the newest and the account hasn't changed. Moved from `DesktopHost.handle`
 * without a behaviour change.
 */
internal class ProviderCommands(private val host: HostContext) {
    fun handle(command: DesktopCommand.Provider) {
        with(host) {
            when (command) {
                DesktopCommand.LoadAccountLibrary -> providerLibrary.load()
                DesktopCommand.RefreshAccountLibrary -> providerLibrary.load(true)
                is DesktopCommand.SetSearchMode -> setSearchMode(command.mode,command.kind)
                is DesktopCommand.LoadPublicFeed -> publicFeeds.load(command)
                is DesktopCommand.FollowShow -> podcastShelf.follow(command.show,command.on)
                is DesktopCommand.OpenPodcastShow -> {
                    mutableState.value=snapshot.copy(podcastShow=command.id?.takeIf(::showId)?.let{WantedShow(it,snapshot.currentRoute!=WorkspaceRoute.Podcasts,snapshot.cardFor(it))})
                    if(command.id!=null)handle(DesktopCommand.SetRoute(WorkspaceRoute.Podcasts))
                }
                DesktopCommand.LoadEncoreMixes -> encoreMixes.load()
                is DesktopCommand.LoadHome -> homeFeed.load(command.cursor)
                is DesktopCommand.FindSongs -> songVersions.ask(command.cards)
                is DesktopCommand.RefillHomePicks -> homeFeed.refillPicks(command.seed,command.mixes)
                is DesktopCommand.SelectHomeMood -> {mutableState.value=snapshot.copy(homeMood=command.mood);homeFeed.load(null)}
                is DesktopCommand.OpenYouTubeLink -> openLink(command.text)
                is DesktopCommand.PlayOnline -> onlineCollections.play(command)
                DesktopCommand.SurpriseMe -> onlineCollections.surprise()
                is DesktopCommand.SteerRadio -> radioContinuation.refresh(command.mood)
                is DesktopCommand.PlayStation -> onlineCollections.playStation(command)
                is DesktopCommand.SavePlaylistFile -> scope.launch(Dispatchers.IO) {
                    val saved = runCatching { command.target.writeText(if (command.csv) csvFile(command.songs) else m3uFile(command.title, command.songs)) }.isSuccess
                    enqueue { if (snapshot.running) mutableState.value = snapshot.copy(noticeSerial = snapshot.noticeSerial + 1, notificationMessage = if (saved) "Saved to ${command.target.name}" else "Could not write ${command.target.name}") }
                }
                is DesktopCommand.KeepChoice -> mutableState.value = snapshot.copy(choices = snapshot.choices.keeping(command.name, command.value))
                is DesktopCommand.SaveSmartPlaylist -> smartLists.save(command.rule)
                is DesktopCommand.DeleteSmartPlaylist -> smartLists.delete(command.id)
                DesktopCommand.LoadSmartPlaylists -> smartLists.load()
                is DesktopCommand.SetTellYouTube -> mutableState.value = snapshot.copy(tellYouTube = command.on, tellYouTubeNoticed = true)
                is DesktopCommand.SetEncoreGoal -> {
                    mutableState.value = snapshot.copy(encoreGoalHours = command.hours.coerceIn(0, 168))
                    persistPlaybackSnapshot()
                }
                is DesktopCommand.ShowSongHistory -> mutableState.value = snapshot.copy(songHistory = command.song)
                is DesktopCommand.SetSearchSuggestions -> {
                    suggestionsJob?.cancel()
                    mutableState.value = snapshot.copy(searchSuggestionsEnabled = command.enabled, suggestions = SearchSuggestions())
                    persistPlaybackSnapshot()
                    if (command.enabled && snapshot.searchQuery.isNotBlank()) handle(DesktopCommand.SetSearchQuery(snapshot.searchQuery))
                }
                is DesktopCommand.SearchForKind -> searchForKind(command.kind, command.more)
                is DesktopCommand.SubmitSearch -> {
                    val query = command.query.trim().take(200)
                    if (snapshot.searchMode==SearchMode.Lyrics){search(query);return}
                    if (query.isBlank()) return
                    if (parseYouTubeLink(command.query) != null) {
                        handle(DesktopCommand.OpenYouTubeLink(command.query))
                        return
                    }
                    val account = accounts.token.value.scope
                    mutableState.value = snapshot.copy(recentSearches=SearchHistoryStore.record(snapshot.recentSearches,account,query))
                    persistPlaybackSnapshot()
                    search(query, immediate = true, exact = command.exact)
                }
                DesktopCommand.ClearSearchHistory -> {
                    val cleared=snapshot.recentSearches[accounts.token.value.scope].orEmpty()
                    mutableState.value=snapshot.copy(recentSearches=snapshot.recentSearches-accounts.token.value.scope,
                        clearedSearches=cleared.takeIf{it.isNotEmpty()},
                        notificationMessage=if(cleared.isEmpty())snapshot.notificationMessage else SEARCHES_CLEARED,
                        undoMessage=if(cleared.isEmpty())snapshot.undoMessage else SEARCHES_CLEARED)
                    persistPlaybackSnapshot()
                }
                DesktopCommand.UndoClearSearchHistory -> snapshot.clearedSearches?.let{cleared->
                    val owner=accounts.token.value.scope
                    val now=snapshot.recentSearches[owner].orEmpty()
                    mutableState.value=snapshot.copy(recentSearches=snapshot.recentSearches+(owner to (now+cleared.filterNot{it in now}).take(20)),
                        clearedSearches=null,undoMessage=null,notificationMessage="Recent searches restored")
                    persistPlaybackSnapshot()
                }
                is DesktopCommand.RemoveRecentSearch -> {
                    mutableState.value=snapshot.copy(recentSearches=SearchHistoryStore.remove(snapshot.recentSearches,
                        accounts.token.value.scope,command.query))
                    persistPlaybackSnapshot()
                }
                is DesktopCommand.SetSearchQuery -> search(command.query)
                // 28 December 2026: a podcast opened from Search or a shelf landed on the plain list page, not on the page shows have.
                // The library's own copy of an artist (MPLA before the channel's id) is a bare list of songs with no name: the artist's page opens.
                is DesktopCommand.BrowseProvider -> if(command.id.startsWith(LIBRARY_ARTIST))handle(command.copy(id=command.id.removePrefix("MPLA"))) else if(showId(command.id)&&command.cursor==null)handle(DesktopCommand.OpenPodcastShow(command.id))else browse(command)
                DesktopCommand.LoadExplore -> loadExplore()
                is DesktopCommand.LoadCharts -> loadCharts(command.countryCode)
                DesktopCommand.SignIn,DesktopCommand.SignOut -> navigate(WorkspaceRoute.Account)
                is DesktopCommand.BeginMusicSignIn -> {navigate(WorkspaceRoute.SignIn);accountRuntime.begin(command.owner)}
                DesktopCommand.FinishMusicSignIn -> accountRuntime.finish()
                DesktopCommand.CancelMusicSignIn -> {accountRuntime.cancel();navigate(WorkspaceRoute.Account)}
                is DesktopCommand.SwitchSavedAccount -> {
                    if (!accounts.isCurrent(command.expected)) {
                        mutableState.value = snapshot.copy(noticeSerial=snapshot.noticeSerial+1,notificationMessage = "The account changed. Review it before switching.")
                        return
                    }
                    try { persistPlaybackSnapshot() } catch (_: Exception) {
                        mutableState.value = snapshot.copy(noticeSerial=snapshot.noticeSerial+1,notificationMessage = "Could not switch accounts safely. Try again.")
                        return
                    }
                    accountRuntime.switchAccount(command.scope, command.expected, command.owner)
                }
                is DesktopCommand.RemoveSavedAccount -> {
                    accountRuntime.removeSavedAccount(command.scope)
                    scope.launch(Dispatchers.IO) { runCatching { cacheStore.remove(CacheRules.ofScope(cacheStore.entries(), command.scope)) } }
                }
                DesktopCommand.DismissSessionBanner -> mutableState.value=snapshot.copy(sessionBannerDismissed=true)
                is DesktopCommand.ConfirmSignOut -> {
                    if(!accounts.isCurrent(command.expected)){mutableState.value=snapshot.copy(noticeSerial=snapshot.noticeSerial+1,notificationMessage="The account changed. Review it before signing out.");return}
                    try{persistPlaybackSnapshot()}catch(_:Exception){mutableState.value=snapshot.copy(noticeSerial=snapshot.noticeSerial+1,notificationMessage="Could not sign out safely. Try again.");return}
                    accountRuntime.signOut(command.expected)
                    scope.launch(Dispatchers.IO){runCatching{cacheStore.remove(CacheRules.ofScope(cacheStore.entries(),command.expected.scope))}}

                    linkJob?.cancel()
                    linkGeneration.incrementAndGet()
                    searchJob?.cancel()
                    catalogJob?.cancel()
                    suggestionsJob?.cancel()
                    searchGeneration.incrementAndGet()
                    lyricsJob?.cancel()
                    enqueue {
                        mutableState.value = snapshot.copy(lyricsSelection=LyricsSourceSelection(), lyricsState = LyricsLoadState.Idle, lyricsTrackId = null,lyricsTrackScope=null, suggestions = SearchSuggestions(), searchResults = emptyList(),
                            searchCards = emptyList(), searchTopResult = null, catalogPage = PageState.Empty)
                    }
                }
            }
        }
    }

    /** A shared song resolves on the provider and replaces the queue; a shared collection opens in Discover. */
    private fun HostContext.openLink(text: String) {
        val target = parseYouTubeLink(text) ?: error("Unsupported YouTube link")
        val ticket = linkGeneration.incrementAndGet()
        linkJob?.cancel()
        val token = accounts.token.value
        if (target is DesktopSharedTarget.Collection) {
            handle(DesktopCommand.BrowseProvider(target.browseId))
            return
        }
        if (target is DesktopSharedTarget.Handle) {
            mutableState.value = snapshot.copy(noticeSerial=snapshot.noticeSerial+1,notificationMessage = "Finding @${target.name}\u2026")
            linkJob = scope.launch(Dispatchers.IO) {
                val page = try {
                    Result.success(handleLookup(target.name))
                } catch (cancel: kotlinx.coroutines.CancellationException) {
                    throw cancel
                } catch (error: Exception) {
                    Result.failure(error)
                }
                enqueue {
                    if (ticket != linkGeneration.get() || !accounts.isCurrent(token)) return@enqueue
                    val id = page.getOrNull()
                    mutableState.value = if (id != null) snapshot.copy(notificationMessage = null) else snapshot.copy(noticeSerial=snapshot.noticeSerial+1,
                        notificationMessage = if (page.isSuccess) "YouTube Music has no artist at @${target.name}" else "The artist link could not be opened. Check your connection and try again")
                    if (id != null) handle(DesktopCommand.BrowseProvider(id))
                }
            }
            return
        }
        target as DesktopSharedTarget.Song
        mutableState.value = snapshot.copy(noticeSerial=snapshot.noticeSerial+1,notificationMessage = "Resolving the linked recording…")
        linkJob = scope.launch(Dispatchers.IO) {
            try {
                val stream = publicCatalogProvider.value.resolve(target.videoId)
                val metadata = checkNotNull(stream.mediaMetadata) { "Provider returned no track metadata" }
                val title = checkNotNull(metadata.title?.takeIf { it.isNotBlank() }) { "Provider returned no track title" }
                val song = EmptyDesktopTrack.copy(id = "youtube:${target.videoId}", title = title, artist = metadata.author.orEmpty(), durationMs = (metadata.durationSeconds ?: 0) * 1000L,
                    scope = Scopes.GUEST, artworkUrl = providerArtworkUrl(target.videoId))
                enqueue {
                    if (ticket == linkGeneration.get() && accounts.isCurrent(token)) {
                        val entry = QueueEntry(song = song)
                        mutableState.value = snapshot.copy(notificationMessage = null,neverPlayOverride=entry.queueId)
                        replacingQueue { commitQueue(listOf(entry), entry.queueId, if (song.durationMs > 0) target.startMs.coerceAtMost(song.durationMs) else target.startMs, true) }
                    }
                }
            } catch (cancel: kotlinx.coroutines.CancellationException) {
                throw cancel
            } catch (error: Exception) {
                enqueue {
                    if (ticket == linkGeneration.get() && accounts.isCurrent(token)) {
                        mutableState.value = snapshot.copy(noticeSerial=snapshot.noticeSerial+1,notificationMessage = "The linked recording could not be opened (${error.javaClass.simpleName})")
                    }
                }
            }
        }
    }

    /**
     * Local matches after 450 ms, then the provider's; suggestions after their own debounce. [immediate] (Enter) skips
     * the wait, and leaves alone a search already running or shown for the same words (owner, 21 November 2026: Enter used
     * to throw that away and start over, so a search typed and then entered took twice as long).
     */
    private fun HostContext.search(text: String, immediate: Boolean = false, exact: Boolean = false) {
        if(snapshot.searchMode==SearchMode.Lyrics){searchLyrics(text);return}
        val query = text.take(200)
        if (immediate && !exact && query.isNotBlank() && query == snapshot.searchQuery && (searchJob?.isActive == true ||
                (!snapshot.searchUpdating && snapshot.searchOwner == accounts.token.value.scope && snapshot.searchCards.isNotEmpty())))
            return
        val generation = searchGeneration.incrementAndGet()
        val keepRows = query.isNotBlank() && snapshot.searchOwner == accounts.token.value.scope
        mutableState.value = snapshot.copy(searchQuery = query,
            searchResults = if (keepRows) snapshot.searchResults else emptyList(),
            searchCards = if (keepRows) snapshot.searchCards else emptyList(),
            searchTopResult = if (keepRows) snapshot.searchTopResult else null,
            searchUpdating = query.isNotBlank(), suggestions = SearchSuggestions(), searchCorrection = null,
            searchStatus = if (query.isBlank()) null else "Searching…")
        searchJob?.cancel()
        suggestionsJob?.cancel()
        searchForKind(snapshot.searchKind.kind, wait = !immediate)
        if (query.isBlank()) return
        val token = accounts.token.value
        fun current() = generation == searchGeneration.get() && snapshot.searchMode==SearchMode.Catalog && accounts.isCurrent(token)
        if (snapshot.searchSuggestionsEnabled) suggestionsJob = scope.launch(Dispatchers.IO) {
            try {
                delay(SEARCH_SUGGESTIONS_DEBOUNCE_MS)
                val suggestions = publicCatalogProvider.value.suggestions(query.take(100))
                enqueue { if (current() && snapshot.searchSuggestionsEnabled) mutableState.value = snapshot.copy(suggestions = suggestions) }
            } catch (cancel: kotlinx.coroutines.CancellationException) {
                throw cancel
            } catch (_: Exception) {
                enqueue { if (current()) mutableState.value = snapshot.copy(suggestions = SearchSuggestions()) }
            }
        }
        searchJob = scope.launch {
            var local = emptyList<SongItem>()
            try {
                if (!immediate) delay(450)
                local = library?.search(query).orEmpty()
                enqueue { if (current()) mutableState.value = snapshot.copy(searchResults = local) }
                // 25 December 2026: the answer shows as soon as it is here. It used to wait until every song's cover was
                // fetched and stored (one stuck cover held the list for 20 s or more), and for the second search.
                fun show(songs: List<SongItem>, cards: List<ProviderHomeCard>, top: ProviderHomeCard?, done: Boolean, correction: SearchCorrection? = null) = enqueue {
                    if (current()) mutableState.value = snapshot.copy(searchCorrection = correction, searchResults = (local + songs).distinctBy { it.scope to it.id }, searchCards = cards,
                        searchTopResult = top, searchStatus = if (done) null else snapshot.searchStatus, searchUpdating = !done, searchOwner = token.scope)
                }
                val response = if (searchProvider == null) publicCatalogProvider.value.searchResults(query, knownSearchSongs(), snapshot.searchSuggestionsEnabled, exact, ::searchArtists) { early ->
                    show(early.tracks, early.cards, early.topResult, done = false, early.correction)
                } else null
                val remote = response?.tracks ?: checkNotNull(searchProvider).invoke(query)
                if (!current()) return@launch
                show(remote, response?.cards.orEmpty(), response?.topResult, done = true, response?.correction)
                // Then the songs' stored covers and details take the place of the plain ones; without them the list stays as it is.
                val stored = try { library?.saveProvider(remote) { current() } } catch (cancel: kotlinx.coroutines.CancellationException) { throw cancel } catch (_: Exception) { null }
                if (stored != null) enqueue {
                    if (current()) mutableState.value = snapshot.copy(searchResults = (local + stored).distinctBy { it.scope to it.id })
                }
            } catch (cancel: kotlinx.coroutines.CancellationException) {
                throw cancel
            } catch (t: Exception) {
                enqueue {
                    if (current()) {
                        mutableState.value = snapshot.copy(searchStatus = "Provider unavailable; showing matching local/cached tracks", notificationMessage = "Provider search failed (${t.javaClass.simpleName})",
                            searchResults = local, searchCards = emptyList(), searchTopResult = null, searchUpdating = false, searchOwner = token.scope)
                    }
                }
            }
        }
    }

    private var kindJob: Job? = null
    /** Tests answer a kind's search themselves. */
    internal var kindLoader: (suspend (query: String, kind: String, cursor: String?) -> Pair<List<ProviderHomeCard>, String?>)? = null
    /**
     * Feature 29: the first rows of [kind] for the words in the box, or with [more] the rows after the ones shown.
     * [wait] is the pause while words are still being typed.
     */
    private fun HostContext.searchForKind(kind: String, more: Boolean = false, wait: Boolean = false) {
        val query = snapshot.searchQuery.trim().take(200); val shown = snapshot.searchKind
        if (more) { if (shown.loading || shown.next == null || !shown.answers(kind, query)) return }
        else kindJob?.cancel()
        if (kind !in SEARCH_KIND_PARAMS || query.isEmpty()) { mutableState.value = snapshot.copy(searchKind = SearchKindPage(kind = kind.takeIf { it in SEARCH_KIND_PARAMS } ?: "All")); return }
        if (!more && shown.answers(kind, query) && !shown.failed && shown.cards.isNotEmpty()) return
        val cursor = shown.next.takeIf { more }
        val start = if (more) shown.copy(loading = true, failed = false) else SearchKindPage(kind, query, loading = true)
        mutableState.value = snapshot.copy(searchKind = start)
        kindJob = scope.launch(Dispatchers.IO) {
            val answer = try {
                if (wait) delay(450)
                kindLoader?.invoke(query, kind, cursor) ?: publicCatalogProvider.value.searchKind(query, kind, cursor)
            } catch (cancel: kotlinx.coroutines.CancellationException) { throw cancel } catch (_: Exception) { null }
            enqueue {
                val now = snapshot.searchKind
                if (now.answers(kind, query) && now.loading) mutableState.value = snapshot.copy(searchKind = if (answer == null) now.copy(loading = false, failed = true)
                    else now.copy(cards = (now.cards + answer.first).distinctBy { it.key() }.take(SEARCH_KIND_LIMIT), loading = false,
                        next = answer.second.takeIf { it != cursor && answer.first.isNotEmpty() && now.cards.size < SEARCH_KIND_LIMIT }))
            }
        }
    }

    /** A catalog page from the provider, or from the cache when the provider fails. A cursor appends to the page shown. */
    private fun HostContext.browse(command: DesktopCommand.BrowseProvider) {
        // The same further rows, asked for again while they are on their way.
        if (command.cursor != null && command == snapshot.catalogRequest && catalogJob?.isActive == true) return
        // 23 December 2026: further rows go under the ones shown. The page used to turn into a loading page first (so the list
        // started again from the top), and into an error page when they could not be read.
        val shown = (snapshot.catalogPage as? PageState.Ready)?.takeIf { command.cursor != null && it.items.isNotEmpty() &&
            snapshot.catalogRequest.copy(cursor = null) == command.copy(cursor = null) }
        catalogJob?.cancel()
        val token = accounts.token.value
        val lease=command.accountScope?.let{owner->musicSessions.lease(token)?.takeIf{it.token.scope==owner}}
        if(command.accountScope!=null&&lease==null){mutableState.value=snapshot.copy(catalogPage=PageState.Failed("Connect the original account to open this collection.",true),notificationMessage="Review Account to reconnect.");return}
        val cacheOwner=lease?.token?.scope?:Scopes.GUEST
        val existing = if (command.cursor != null) (snapshot.catalogPage as? PageState.Ready)?.items.orEmpty() else emptyList()
        val rootRequest = command.copy(cursor = null)
        val stayOnScopedRoute = navigation.current.route in setOf(WorkspaceRoute.SeeAll, WorkspaceRoute.Browse) &&
            navigation.current.args.browseId == rootRequest.id &&
            navigation.current.args.browseParams == rootRequest.params
        if (!stayOnScopedRoute && (navigation.current.route != WorkspaceRoute.Discover || navigation.current.args.catalogRequest != rootRequest)) {
            navigation.push(WorkspaceRoute.Discover, RouteArgs(catalogRequest = rootRequest))
        }
        // Problem 4: the title and cover that were just clicked stand on the page while it loads. Another order of the same
        // page keeps what its header said.
        val sorting = command.cursor == null && command.sort != null && snapshot.catalogRequest.copy(cursor = null, sort = null) == command.copy(sort = null)
        val clicked = if (command.cursor == null && !sorting) snapshot.cardFor(command.id) else null
        mutableState.value = if (command.cursor != null || sorting) snapshot.copy(catalogPage = shown ?: PageState.Loading, catalogRequest = command)
            else snapshot.copy(catalogPage = PageState.Loading, catalogRequest = command, catalogTruncation = null, catalogSections = emptyList(),
                catalogArtwork = clicked?.artworkUrl, catalogTitle = clicked?.title.orEmpty(), catalogSubtitle = "", catalogHeaderSongCount = null, catalogFacts = CatalogFacts())
        publishNavigation()
        val entryKey = navigation.current.scrollKey
        catalogJob = scope.launch(Dispatchers.IO) {
            val cache = library?.store?.let(::CatalogCacheRepository)
            val key = "${command.id}:${command.params.orEmpty()}:${command.radioVideoId.orEmpty()}:${command.query.orEmpty()}" + command.sort?.let { ":" + it.takeLast(80) }.orEmpty()
            suspend fun load(request: DesktopCommand.BrowseProvider) = providerPage(request, lease)
            val albumId = command.id.takeIf { it.startsWith("MPRE") }
            // Lag audit Fix 4: show the saved page at once on initial open, then refresh in the background.
            val initialCached = if (command.cursor == null) runCatching {
                cache?.get(cacheOwner, key, null)?.let { parseDesktopCatalogPage(Json.parseToJsonElement(it.payload), albumId) }
            }.getOrNull() else null
            // Problem 7: a long playlist was stored in parts, and only its first part was read back.
            val savedCards = if (initialCached == null) emptyList() else runCatching { cache?.let { savedPages(it, cacheOwner, key, initialCached, command, albumId) } }
                .getOrNull() ?: initialCached.cards
            if (initialCached != null && accounts.isCurrent(token)) {
                enqueue {
                    if (accounts.isCurrent(token) && snapshot.catalogRequest == command && navigation.current.scrollKey == entryKey) {
                        mutableState.value = snapshot.copy(
                            catalogArtwork = initialCached.artworkUrl ?: snapshot.catalogArtwork,
                            catalogSubtitle = initialCached.subtitle,
                            catalogHeaderSongCount = initialCached.headerSongCount,
                            catalogSections = initialCached.sections,
                            catalogFacts = initialCached.facts,
                        )
                        showCatalogNavigation(
                            token,
                            initialCached.title.ifBlank { "Discover" },
                            if (savedCards.isEmpty()) PageState.Empty else PageState.Ready(savedCards, initialCached.next.takeIf { savedCards.size == initialCached.cards.size }, cached = true),
                        )
                    }
                }
            }
            try {
                val page = load(command)
                if (!accounts.isCurrent(token)) return@launch
                page.raw?.let { runCatching{cache?.put(cacheOwner, key, command.cursor, it, page.next)} }
                val completing = command.cursor == null && page.next != null && (providerDetailKind(command) in setOf("album", "playlist") || command.id.startsWith(DISCOGRAPHY_ID))
                enqueue {
                    if (accounts.isCurrent(token) && snapshot.catalogRequest == command && navigation.current.scrollKey == entryKey) {
                        mutableState.value=snapshot.copy(
                            catalogArtwork=page.artworkUrl?:snapshot.catalogArtwork,
                            catalogSubtitle=page.subtitle,
                            catalogHeaderSongCount=if(command.cursor==null)page.headerSongCount else snapshot.catalogHeaderSongCount,
                            catalogSections=if(command.cursor==null)page.sections else mergeHomeSections(snapshot.catalogSections,page.sections),
                            catalogFacts=if(command.cursor==null)page.facts.over(snapshot.catalogFacts.takeIf{sorting})else snapshot.catalogFacts,
                        )
                        // The saved copy of a long playlist stays whole until the fresh one is as long.
                        val keepSaved = completing && savedCards.size > page.cards.size && snapshot.catalogPage is PageState.Ready
                        showCatalogNavigation(token, page.title.ifBlank { if (sorting) snapshot.catalogTitle else "Discover" },
                            if (keepSaved) snapshot.catalogPage else if (page.cards.isEmpty() && existing.isEmpty()) PageState.Empty else PageState.Ready(existing + page.cards, page.next))
                    }
                }
                if (completing)
                    completeCollection(command, entryKey, token, page, savedCards.size) { request -> load(request).also { more ->
                        more.raw?.let { runCatching { cache?.put(cacheOwner, key, request.cursor, it, more.next) } } } }
            } catch (cancel: kotlinx.coroutines.CancellationException) {
                throw cancel
            } catch (error: Exception) {
                if (!accounts.isCurrent(token)) return@launch
                if(error is MusicSessionRefused&&lease!=null)accountRuntime.checkSession(token, forced = true)
                val page = initialCached ?: runCatching { cache?.get(cacheOwner, key, command.cursor)?.let { parseDesktopCatalogPage(Json.parseToJsonElement(it.payload), albumId) } }.getOrNull()
                enqueue {
                    if (accounts.isCurrent(token) && snapshot.catalogRequest == command && navigation.current.scrollKey == entryKey) {
                        if (page == null && shown != null) {
                            mutableState.value = snapshot.copy(catalogRequest = rootRequest, noticeSerial = snapshot.noticeSerial + 1,
                                notificationMessage = "More could not be loaded: " + providerErrorMessage(error).take(160))
                            showCatalogNavigation(token, snapshot.catalogTitle, shown)
                        } else showCatalogNavigation(token, page?.title?.ifBlank { snapshot.catalogTitle } ?: snapshot.catalogTitle,
                            if (page != null) PageState.Ready(existing + page.cards, page.next, true)
                            else if (error is ProviderUnavailableException) PageState.Unsupported(error.message.orEmpty())
                            else PageState.Failed(if(lease!=null&&classifyProviderFailure(error)==ProviderFault.Unknown)"Account collection could not be loaded."else providerErrorMessage(error), true, offline = isOfflineFailure(error)))
                    }
                }
            }
        }
    }
    /**
     * Android ProviderCatalogRepository.completeCollection: an album or playlist follows its continuations to the end,
     * showing each page as it lands, up to [COLLECTION_TRACK_LIMIT] tracks and [COLLECTION_PAGE_LIMIT] pages. A token seen
     * before, or two pages in a row that add nothing, is the provider going round. A list that stops short says why. A
     * later page that fails keeps what has loaded and leaves its cursor for Load more (Android fails the whole list).
     */
    private suspend fun HostContext.completeCollection(command: DesktopCommand.BrowseProvider, entryKey: Any, token: AccountToken,
            first: DesktopCatalogPage, saved: Int = 0, load: suspend (DesktopCommand.BrowseProvider) -> DesktopCatalogPage) {
        fun identity(card: ProviderHomeCard) = card.setVideoId ?: card.key()
        fun tracks(cards: List<ProviderHomeCard>) = cards.count { it.videoId != null }
        fun current() = accounts.isCurrent(token) && snapshot.catalogRequest == command && navigation.current.scrollKey == entryKey
        var cards = first.cards; var next = first.next; val seen = HashSet<String>(); var pages = 1; var barren = 0
        var truncation: String? = null
        while (next != null) {
            if (tracks(cards) >= COLLECTION_TRACK_LIMIT) { truncation = COLLECTION_LIMIT_NOTICE; break }
            if (!seen.add(next) || barren >= 2 || pages >= COLLECTION_PAGE_LIMIT) { truncation = COLLECTION_REPEATED_NOTICE; break }
            val more = try { load(command.copy(cursor = next)) } catch (cancel: kotlinx.coroutines.CancellationException) { throw cancel } catch (_: Exception) {
                // The longer saved copy is still on the page, and better than a shorter fresh one.
                if (cards.size < saved) return
                break
            }
            pages++
            if (!accounts.isCurrent(token)) return
            val albumId = command.id.takeIf { it.startsWith("MPRE") }
            val moreCards = if (albumId != null) more.cards.map { card ->
                if (card.videoId != null) {
                    val cover = if (first.artworkUrl != null && (card.artworkUrl == null || card.artworkUrl == providerArtworkUrl(card.videoId))) first.artworkUrl else card.artworkUrl
                    card.copy(
                        subtitle = card.subtitle.ifBlank { first.artistName },
                        artistId = card.artistId ?: first.artistId,
                        albumId = card.albumId ?: albumId,
                        album = card.album.ifBlank { first.title },
                        artworkUrl = cover,
                    )
                } else card
            } else more.cards
            val known = cards.mapTo(HashSet(), ::identity)
            barren = if (moreCards.any { identity(it) !in known }) 0 else barren + 1
            cards = cards + moreCards; next = more.next
            val shown = cards; val cursor = next
            if (shown.size >= saved) enqueue { if (current()) showCatalogNavigation(token, snapshot.catalogTitle, PageState.Ready(shown, cursor)) }
        }
        if (tracks(cards) > COLLECTION_TRACK_LIMIT) truncation = COLLECTION_LIMIT_NOTICE
        var kept = 0
        val final = if (tracks(cards) <= COLLECTION_TRACK_LIMIT) cards
            else cards.takeWhile { card -> if (card.videoId != null) kept++; kept <= COLLECTION_TRACK_LIMIT }
        val cursor = if (truncation != null) null else next
        val notice = truncation
        enqueue { if (current()) {
            mutableState.value = snapshot.copy(catalogTruncation = notice)
            showCatalogNavigation(token, snapshot.catalogTitle, PageState.Ready(final, cursor))
        } }
    }
    /** The cards of every part of a collection the cache still holds, from [first] on, each part once. */
    private fun savedPages(cache: CatalogCacheRepository, owner: String, key: String, first: DesktopCatalogPage, command: DesktopCommand.BrowseProvider,
            albumId: String?): List<ProviderHomeCard> {
        val cards = ArrayList(first.cards); var next = first.next; val seen = HashSet<String>()
        if (providerDetailKind(command) !in setOf("album", "playlist") && !command.id.startsWith(DISCOGRAPHY_ID)) return cards
        while (next != null && seen.add(next) && seen.size < COLLECTION_PAGE_LIMIT && cards.size < COLLECTION_TRACK_LIMIT) {
            val part = cache.get(owner, key, next)?.let { parseDesktopCatalogPage(Json.parseToJsonElement(it.payload), albumId) } ?: break
            cards += if (albumId == null) part.cards else part.cards.map { card -> if (card.videoId == null) card else card.copy(
                subtitle = card.subtitle.ifBlank { first.artistName }, artistId = card.artistId ?: first.artistId, albumId = card.albumId ?: albumId,
                album = card.album.ifBlank { first.title }, artworkUrl = first.artworkUrl ?: card.artworkUrl) }
            next = part.next
        }
        return cards
    }
    private fun HostContext.showCatalogNavigation(token: AccountToken, title: String, page: PageState<ProviderHomeCard>) {
        val saved = CatalogRouteState(token, title, page, snapshot.catalogRequest,snapshot.catalogArtwork,snapshot.catalogSubtitle,snapshot.catalogSections,snapshot.catalogFacts,snapshot.catalogHeaderSongCount)
        navigation.updateArgs { it.copy(catalogState = saved) }
        mutableState.value = snapshot.copy(catalogTitle = title, catalogPage = page, navigationEntry = navigation.current)
    }

    private var exploreJob: kotlinx.coroutines.Job? = null
    private var chartsJob: kotlinx.coroutines.Job? = null
    @Volatile private var exploreFetchedAtMs: Long = 0L
    @Volatile private var chartsFetchedAtMs: Long = 0L
    /** Tests: scripted charts instead of YouTube's. */
    internal var chartsLoader: (suspend (String) -> ChartsData)? = null
    internal var chartListLoader: (suspend (ProviderHomeCard) -> List<ChartEntry>)? = null

    internal fun HostContext.shownExplore(nowMs: Long = System.currentTimeMillis()) {
        if ((snapshot.exploreMoods.isEmpty() && snapshot.exploreNewReleases.isEmpty()) ||
            (exploreFetchedAtMs > 0L && nowMs - exploreFetchedAtMs >= PAGE_REVISIT_REFRESH_MS)
        ) {
            loadExplore()
        }
    }

    internal fun HostContext.shownCharts(nowMs: Long = System.currentTimeMillis()) {
        if (snapshot.chartsData.isEmpty) {
            loadCharts(snapshot.chartsCountry)
        } else if (chartsJob?.isActive != true && chartsFetchedAtMs > 0L && nowMs - chartsFetchedAtMs >= PAGE_REVISIT_REFRESH_MS) {
            loadCharts(snapshot.chartsCountry, quiet = true)
        }
    }

    internal fun HostContext.refreshExplore() {
        exploreJob?.cancel()
        loadExplore()
    }

    internal fun HostContext.refreshCharts(requestedCountry: String?) {
        loadCharts(requestedCountry, quiet = !snapshot.chartsData.isEmpty && snapshot.chartsData.countryCode.equals(checkedChartsCountry(requestedCountry ?: snapshot.chartsCountry), ignoreCase = true))
    }

    internal fun HostContext.returnedCatalog(nowMs: Long = System.currentTimeMillis()) {
        when (snapshot.currentRoute) {
            WorkspaceRoute.Charts -> if (chartsJob?.isActive != true && chartsFetchedAtMs > 0L && nowMs - chartsFetchedAtMs >= HOME_RETURN_REFRESH_MS) {
                loadCharts(snapshot.chartsCountry, quiet = true)
            }
            WorkspaceRoute.Search -> if (exploreJob?.isActive != true && exploreFetchedAtMs > 0L && nowMs - exploreFetchedAtMs >= HOME_RETURN_REFRESH_MS) {
                loadExplore()
            }
            else -> Unit
        }
    }

    /** Redesign v2 T3.1: loads Explore Moods & genres and New releases from YouTube Music's browse endpoints. */
    private fun HostContext.loadExplore() {
        if (exploreJob?.isActive == true) return
        val token = accounts.token.value
        exploreJob = scope.launch(Dispatchers.IO) {
            val moodsDeferred = launch {
                runCatching {
                    val page = publicCatalogProvider.value.catalog(EXPLORE_MOODS_BROWSE_ID)
                    val parsed = page.raw?.let { parseExploreMoods(Json.parseToJsonElement(it)) }.orEmpty()
                    if (parsed.isNotEmpty() && accounts.isCurrent(token)) {
                        enqueue { if (accounts.isCurrent(token)) mutableState.value = snapshot.copy(exploreMoods = parsed) }
                    }
                }
            }
            val releasesDeferred = launch {
                runCatching {
                    val page = publicCatalogProvider.value.catalog(EXPLORE_NEW_RELEASES_BROWSE_ID)
                    val releases = (page.sections.flatMap { it.cards } + page.cards).distinctBy { it.key() }
                    if (releases.isNotEmpty() && accounts.isCurrent(token)) {
                        enqueue { if (accounts.isCurrent(token)) mutableState.value = snapshot.copy(exploreNewReleases = releases) }
                    }
                }
            }
            moodsDeferred.join()
            releasesDeferred.join()
            enqueue { if (accounts.isCurrent(token)) mutableState.value = snapshot.copy(exploreFailed = snapshot.exploreMoods.isEmpty() && snapshot.exploreNewReleases.isEmpty()) }
            exploreFetchedAtMs = System.currentTimeMillis()
        }
        if (snapshot.chartsData.isEmpty) loadCharts(snapshot.chartsCountry)
    }

    /** Redesign v2 T3.4–T3.5: loads YouTube Music Explore Charts for [requestedCountry] (or the saved country). */
    private fun HostContext.loadCharts(requestedCountry: String?, quiet: Boolean = false) {
        val code = checkedChartsCountry(requestedCountry ?: snapshot.chartsCountry)
        chartsJob?.cancel()
        val token = accounts.token.value
        if (!quiet) {
            mutableState.value = snapshot.copy(
                chartsData = snapshot.chartsData.copy(
                    countryCode = code,
                    countryName = chartCountryName(code, snapshot.chartsData.countries),
                    loading = true,
                    failed = false,
                ),
            )
        }
        val load = chartsLoader ?: { country -> publicCatalogProvider.value.charts(country) }
        val list = chartListLoader ?: { card -> publicCatalogProvider.value.chartList(card) }
        chartsJob = scope.launch(Dispatchers.IO) {
            suspend fun <T> tried(block: suspend () -> T): T? = try { block() } catch (cancel: kotlinx.coroutines.CancellationException) { throw cancel } catch (_: Exception) { null }
            fun publish(change: (ChartsData) -> ChartsData) = enqueue {
                if (accounts.isCurrent(token) && snapshot.chartsData.countryCode == code) mutableState.value = snapshot.copy(chartsData = change(snapshot.chartsData))
            }
            val loaded = tried { load(code) }
            if (loaded == null) {
                // A quiet refresh that fails keeps what is on screen; a country just chosen must not keep the last one's songs.
                publish { shown -> if (quiet) shown.copy(loading = false) else ChartsData(code, countries = shown.countries, countryName = shown.countryName, failed = true) }
                return@launch
            }
            chartsFetchedAtMs = System.currentTimeMillis()
            // The three song lists are playlists of their own, asked for one after the other as they appear on the page.
            if (!quiet) publish { loaded.copy(loading = loaded.topSongsList != null) }
            var whole: ChartsData = loaded
            loaded.topSongsList?.let { card -> tried { list(card) }?.let { whole = whole.copy(topSongs = it) } }
            if (!quiet) publish { whole }
            loaded.topVideosList?.let { card -> tried { list(card) }?.let { whole = whole.copy(topVideos = it) } }
            loaded.trendingList?.let { card -> tried { list(card) }?.let { whole = whole.copy(trending = it) } }
            publish { whole }
            songVersions.chart(code, whole.topSongs, whole.trending)
        }
    }

}

internal suspend fun HostContext.playlistImportSearch(query:String):Result<List<ImportCandidate>> = try {
    val songs=searchProvider?.invoke(query)?:publicCatalogProvider.value.searchResults(query).tracks
    Result.success(songs.filter{!it.isLive&&!it.isEpisode&&publicSongId(it)!=null}.take(8).map{ImportCandidate(ImportTrack(publicSongId(it)!!,it.title,it.artist,it.artistId,it.durationMs),it.durationMs.takeIf{v->v>0})})
}catch(c:kotlinx.coroutines.CancellationException){throw c}catch(e:Exception){Result.failure(e)}

/** Android ProviderContracts: a collection is never longer than this, and no collection needs more requests than this. */
internal const val COLLECTION_TRACK_LIMIT = 2000
internal const val COLLECTION_PAGE_LIMIT = 64
/** Android CollectionTruncation's two labels, word for word. */
internal const val COLLECTION_LIMIT_NOTICE = "Showing the first 2,000 songs. This collection has more than Riff can load."
internal const val COLLECTION_REPEATED_NOTICE = "YouTube Music stopped sending new songs. This list may be incomplete."

/**
 * Owner, 11 December 2026: the songs this PC knows, ranked first among a search's title matches (SearchTitleRescue.kt):
 * played here, liked on the account, downloaded. Read on the device only; nothing of it is sent anywhere.
 */
internal fun HostContext.knownSearchSongs(): Set<String> {
    val ids = HashSet<String>()
    fun add(id: String?) { id?.removePrefix("youtube:")?.takeIf { it.matches(PLAYABLE_ID) }?.let(ids::add) }
    snapshot.downloads.forEach { add(it.job.trackId) }
    snapshot.accountLikes.forEach { (id, liked) -> if (liked) add(id) }
    (snapshot.accountLibrary.pages[AccountLibraryKind.Favorites] as? com.musicglass.data.PageState.Ready)?.items?.forEach { add(it.videoId) }
    library?.history?.let { history -> // the open one: making another writes to the library
        try {
            history.recentOccurrences(history.scopes(), limit = 2000).forEach { add(it.track.id) }
        } catch (_: Exception) {}
    }
    return ids
}

/** Rows of one kind kept in a search; more than anyone scrolls through. */
private const val SEARCH_KIND_LIMIT = 600
