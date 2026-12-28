package com.musicglass.desktop

import com.musicglass.desktop.sync.toSyncSong
import kotlinx.coroutines.launch

import kotlinx.serialization.json.*

/**
 * PLAN.md Task 3.6: the window, navigation, the inspector and appearance, plus dismissing a notice. Moved from
 * `DesktopHost.handle` without a behaviour change.
 */
internal class ShellCommands(private val host: HostContext) {
    /** Sets the sound settings a mood holds, as if each had been changed by hand. */
    private fun useSoundMood(mood:DesktopSoundMood) {
        host.handle(DesktopCommand.SetBlend(mood.mode,mood.durationMs,mood.blend))
        mood.boost?.let{host.handle(DesktopCommand.SetBoostPercent(it))}
        host.handle(DesktopCommand.SetVolumeBoost(mood.boost!=null))
        host.handle(DesktopCommand.SetNormalization(mood.normalize))
        mood.dataSaver?.let{host.handle(DesktopCommand.SetStreamingPolicy(DesktopStreamingPolicy.from(host.snapshot).copy(dataSaver=it)))}
    }

    fun handle(command: DesktopCommand.Shell) {
        with(host) {
            when (command) {
                DesktopCommand.OpenSing -> sing.open()
                is DesktopCommand.Sing -> if((command.expected==null||accounts.isCurrent(command.expected))&&(command.expectedKey==null||command.expectedKey==snapshot.sing.key)){
                    val stemsBefore = snapshot.singEnabled
                    sing.handle(command.action)
                    // T9.1/AUDIO-13: Sing stems change how Vocal clarity is applied, so the worker's controls follow.
                    if (snapshot.singEnabled != stemsBefore) sendDsp()
                }
                is DesktopCommand.SetRemoteTarget -> setRemoteTarget(command.peerId)
                is DesktopCommand.OpenRemotePlayer -> if (setRemoteTarget(command.peerId)) {
                    mutableState.value = snapshot.copy(playerOpen = true, playerPanel = command.panel)
                }
                is DesktopCommand.WifiSync -> {
                    val action = command.action
                    when (action) {
                        is com.musicglass.desktop.sync.WifiSyncAction.HandOffToPhone -> {
                            runCatching {
                                wifiSyncIo.execute {
                                    if (!wifiSync.handOffToPhone(action.phoneId)) {
                                        enqueue {
                                            if (snapshot.running) {
                                                mutableState.value = snapshot.copy(noticeSerial=snapshot.noticeSerial+1,notificationMessage = "Choose a song that can be played on the phone.")
                                            }
                                        }
                                    }
                                }
                            }
                        }
                        is com.musicglass.desktop.sync.WifiSyncAction.ProjectLyricsToPhone -> {
                            val phoneName = snapshot.wifiSync.pairedPhones.firstOrNull { it.id == action.phoneId }?.name ?: "phone"
                            runCatching {
                                wifiSyncIo.execute {
                                    val projected = projectLyricsToPhone(action.phoneId)
                                    enqueue {
                                        if (!snapshot.running) return@enqueue
                                        val connected = action.phoneId in snapshot.wifiSync.connectedPhoneIds
                                        mutableState.value = snapshot.copy(
                                            projectingLyricsToPeerId = if (projected && connected) action.phoneId else snapshot.projectingLyricsToPeerId.takeUnless { it == action.phoneId },
                                            notificationMessage = if (projected) {
                                                "Projecting lyrics to $phoneName"
                                            } else {
                                                "Choose a song that can project lyrics to $phoneName."
                                            },
                                        )
                                    }
                                }
                            }
                        }
                        is com.musicglass.desktop.sync.WifiSyncAction.StopProjectingLyricsToPhone -> {
                            val phoneName = snapshot.wifiSync.pairedPhones.firstOrNull { it.id == action.phoneId }?.name ?: "phone"
                            if (snapshot.projectingLyricsToPeerId == action.phoneId) {
                                mutableState.value = snapshot.copy(
                                    projectingLyricsToPeerId = null,
                                    notificationMessage = "Stopped projecting lyrics to $phoneName",
                                )
                            }
                        }
                        com.musicglass.desktop.sync.WifiSyncAction.DismissFirewallPrompt,
                        com.musicglass.desktop.sync.WifiSyncAction.DismissNotice -> {
                            wifiSync.handle(action)
                            mutableState.value = snapshot.copy(wifiSync = wifiSync.state.value)
                        }
                        else -> runCatching {
                            // Keep sync network, backup writes, and socket operations off the host actor guard lock.
                            wifiSyncIo.execute { wifiSync.handle(action) }
                        }
                    }
                }
                DesktopCommand.RefreshPage -> when (snapshot.currentRoute) {
                    WorkspaceRoute.Home -> { homeFeed.load(null, quiet = snapshot.homeFeed is com.musicglass.data.PageState.Ready); encoreMixes.load() }
                    WorkspaceRoute.Podcasts -> { publicFeeds.load(DesktopCommand.LoadPublicFeed(true, snapshot.podcastGenre), quiet = snapshot.podcastFeed is com.musicglass.data.PageState.Ready); podcastShelf.check(force = true) }
                    WorkspaceRoute.Radio -> publicFeeds.load(DesktopCommand.LoadPublicFeed(false, snapshot.radioCategory), quiet = snapshot.radioFeed is com.musicglass.data.PageState.Ready)
                    WorkspaceRoute.Library -> { providerLibrary.load(true); smartLists.load() }
                    WorkspaceRoute.Charts -> with(providerCommands) { refreshCharts(snapshot.chartsCountry) }
                    WorkspaceRoute.Search -> {
                        if (snapshot.searchQuery.isNotBlank()) handle(DesktopCommand.SetSearchQuery(snapshot.searchQuery))
                        else with(providerCommands) { refreshExplore() }
                    }
                    WorkspaceRoute.Discover, WorkspaceRoute.SeeAll, WorkspaceRoute.Browse -> {
                        val request = navigation.current.args.catalogRequest
                            ?: navigation.current.args.browseId?.let {
                                DesktopCommand.BrowseProvider(it, params = navigation.current.args.browseParams, accountScope = navigation.current.args.accountScope)
                            }
                            ?: snapshot.catalogRequest
                        handle(request.copy(cursor = null))
                    }
                    WorkspaceRoute.AlbumDetail -> snapshot.activeAlbumId?.let { loadCollection("album", it) }
                    WorkspaceRoute.ArtistDetail -> snapshot.activeArtistId?.let { loadCollection("artist", it) }
                    WorkspaceRoute.PlaylistDetail -> snapshot.activePlaylistId?.let { if (isSmartPlaylist(it)) smartLists.load() else library?.selectPlaylist(it) }
                    WorkspaceRoute.Encore -> encoreMixes.load()
                    WorkspaceRoute.Diagnostics -> handle(DesktopCommand.RefreshDiagnostics)
                    else -> Unit
                }
                DesktopCommand.RefreshDiagnostics -> {
                    mutableState.value=snapshot.copy(diagnosticsStatus="Reading audio diagnostics…")
                    audio(AudioCommand.QueryDiagnostics(audioBridge.nextId()),failed={message->mutableState.value=snapshot.copy(diagnosticsStatus=message.take(200))}) {result->
                        val raw=result.details.orEmpty()
                        val parsed=if(raw.length<=1_000_000)runCatching{Json.parseToJsonElement(raw) as? JsonObject}.getOrNull()else null
                        mutableState.value=snapshot.copy(diagnostics=parsed?:JsonObject(emptyMap()),diagnosticsStatus=if(parsed==null)"Audio diagnostics unavailable"else null)
                    }
                }
                DesktopCommand.ReadAudioFormat -> audio(AudioCommand.QueryDiagnostics(audioBridge.nextId()),failed={}) {result->
                    val raw=result.details.orEmpty()
                    val parsed=if(raw.length<=1_000_000)runCatching{Json.parseToJsonElement(raw) as? JsonObject}.getOrNull()else null
                    val line=parsed?.let(::audioFormatLine)
                    if(line!=null&&line!=snapshot.audioFormat)mutableState.value=snapshot.copy(audioFormat=line)
                }
                is DesktopCommand.PinHomeCard -> {
                    val clean=decodeSpeedDialPins(encodeSpeedDialPins(listOf(command.card))).singleOrNull()?:error("This card cannot be pinned")
                    val previous=snapshot.speedDialPins.filterNot{it.key()==clean.key()}
                    require(!command.pinned||previous.size<SPEED_DIAL_SIZE){"Speed dial has 27 pins"}
                    mutableState.value=snapshot.copy(speedDialPins=if(command.pinned)previous+clean else previous)
                }
                is DesktopCommand.ApplySoundMood -> {
                    val mood=command.mood
                    require(mood in desktopSoundMoods+snapshot.savedSoundMoods)
                    val settings=DesktopSettings.from(snapshot)
                    val before=if(activeSoundMood(settings)==null)currentSoundMood(settings,"Before") else snapshot.soundBeforeMood
                    useSoundMood(mood)
                    mutableState.value=snapshot.copy(chosenSoundMood=mood.name,soundBeforeMood=before)
                }
                DesktopCommand.LeaveSoundMood -> {
                    val before=snapshot.soundBeforeMood?:currentSoundMood(DesktopSettings(),"Before")
                    // A mood's loudness does not wait behind the switched-off booster for the next time it is used.
                    if(before.boost==null)host.handle(DesktopCommand.SetBoostPercent(100))
                    useSoundMood(before)
                    mutableState.value=snapshot.copy(chosenSoundMood=null,soundBeforeMood=null)
                }
                is DesktopCommand.KeepSoundMood -> {
                    val name=command.name.trim().take(80)
                    require(name.isNotBlank()&&!name.any(Char::isISOControl)&&desktopSoundMoods.none{it.name==name})
                    val kept=snapshot.savedSoundMoods.filterNot{it.name==name}
                    require(kept.size<20){"Keep up to 20 moods"}
                    val mood=currentSoundMood(DesktopSettings.from(snapshot),name)
                    mutableState.value=snapshot.copy(savedSoundMoods=kept+mood,chosenSoundMood=name)
                }
                is DesktopCommand.RemoveSoundMood -> mutableState.value=snapshot.copy(savedSoundMoods=snapshot.savedSoundMoods.filterNot{it.name==command.name})
                is DesktopCommand.SetMoodFilters -> {
                    mutableState.value=snapshot.copy(moodFiltersEnabled=command.enabled)
                    if(!command.enabled){mutableState.value=snapshot.copy(homeMood=null);homeFeed.load(null)}
                }
                DesktopCommand.ShowMain -> showMain()
                is DesktopCommand.SetCloseToTray -> mutableState.value=snapshot.copy(closeToTray=command.enabled)
                is DesktopCommand.SetSkipTalking -> mutableState.value=snapshot.copy(skipTalking=command.on)
                is DesktopCommand.SetStartWithWindows -> {
                    val exe=com.musicglass.desktop.os.installedRiff()
                    if(exe==null)mutableState.value=snapshot.copy(noticeSerial=snapshot.noticeSerial+1,notificationMessage="Only the installed Riff can start with Windows")
                    else {mutableState.value=snapshot.copy(startWithWindows=command.on);scope.launch(kotlinx.coroutines.Dispatchers.IO){
                        if(!com.musicglass.desktop.os.WindowsStartup.set(command.on,exe))enqueue{mutableState.value=snapshot.copy(startWithWindows=!command.on,noticeSerial=snapshot.noticeSerial+1,notificationMessage="Windows did not accept the change")}
                    }}
                }
                is DesktopCommand.SetShowStatsForNerds -> mutableState.value=snapshot.copy(showStatsForNerds=command.enabled)
                is DesktopCommand.SetGlobalShortcuts -> mutableState.value=snapshot.copy(globalShortcutsEnabled=command.enabled)
                is DesktopCommand.OsCapabilityNotice -> mutableState.value=snapshot.copy(noticeSerial=snapshot.noticeSerial+1,notificationMessage=command.message.take(250))
                is DesktopCommand.SetWindowMode -> setWindowMode(command.mode)
                is DesktopCommand.SetRoute -> if (command.route == WorkspaceRoute.FocusedPlayer) {
                    if (snapshot.currentTrack.id.isNotBlank() || snapshot.remoteTargetPeerId != null) {
                        mutableState.value = snapshot.copy(playerOpen = true)
                    }
                } else {
                    // Podcasts itself is asked for, not the show that was opened there from another page.
                    if (command.route == WorkspaceRoute.Podcasts && snapshot.podcastShow == null)
                        mutableState.value = snapshot.copy(podcastShow = WantedShow("", snapshot.currentRoute != WorkspaceRoute.Podcasts))
                    navigate(if (command.route == WorkspaceRoute.Discover) WorkspaceRoute.Search else command.route)
                }
                // A section tile changes the open Settings entry in place: no new history step, no route slide,
                // and the page keeps its scroll.
                is DesktopCommand.SetSettingsSection -> if (snapshot.currentRoute == WorkspaceRoute.Settings &&
                    navigation.current.args.settingsSection != command.section) {
                    navigation.updateArgs { it.copy(settingsSection = command.section) }
                    publishNavigation()
                }
                DesktopCommand.NavigateBack -> if(snapshot.blend.phase!=BlendPhase.Idle)host.handle(DesktopCommand.Blend(BlendAction.Close))
                    else if (snapshot.playerOpen) mutableState.value = snapshot.copy(playerOpen = false, projectedLyricsPeerId = null)
                    else if (navigation.back()) publishNavigation(loadContent = true)
                DesktopCommand.NavigateForward -> if (navigation.forward()) publishNavigation(loadContent = true)
                is DesktopCommand.OpenAlbumDetail -> if(command.albumId.startsWith("MPRE")||command.albumId.startsWith("VL"))handle(DesktopCommand.BrowseProvider(command.albumId))else navigate(WorkspaceRoute.AlbumDetail, RouteArgs(albumId = command.albumId))
                is DesktopCommand.OpenArtistDetail -> if(command.artistId.startsWith("UC"))handle(DesktopCommand.BrowseProvider(command.artistId))else navigate(WorkspaceRoute.ArtistDetail, RouteArgs(artistId = command.artistId))
                is DesktopCommand.OpenSongAlbum -> openSongLink(command.song, album = true)
                is DesktopCommand.OpenSongArtist -> openSongLink(command.song, album = false)
                is DesktopCommand.WatchMusicVideo -> watchMusicVideo(command.song)
                is DesktopCommand.PlayVideoAsSong -> {
                    EpisodeWatch.watch = false; EpisodeWatch.minimizedVideoTrackId = null
                    val song = VideoSongs.of(command.video)
                    if (song != null && snapshot.currentTrack.id == command.video.id) playInPlace(song)
                    else handle(DesktopCommand.PlayTrack(song ?: command.video.copy(isEpisode = false, isVideo = false)))
                    if (snapshot.currentRoute == WorkspaceRoute.VideoPlayer) handle(DesktopCommand.NavigateBack)
                }
                is DesktopCommand.OpenPlaylistDetail -> navigate(WorkspaceRoute.PlaylistDetail, RouteArgs(playlistId = command.playlistId))
                is DesktopCommand.OpenCharts -> navigate(WorkspaceRoute.Charts, RouteArgs(countryCode = command.countryCode))
                DesktopCommand.OpenThisPc -> navigate(WorkspaceRoute.ThisPc)
                is DesktopCommand.OpenHistory -> navigate(WorkspaceRoute.History, RouteArgs(historyScope = command.scope))
                is DesktopCommand.OpenJellyfin -> navigate(WorkspaceRoute.Jellyfin, RouteArgs(jellyfin = command.card))
                is DesktopCommand.OpenBrowse -> navigate(WorkspaceRoute.Browse, RouteArgs(browseId = command.browseId, browseParams = command.params, browseTitle = command.title, browseKind = command.kind, toneArgb = command.toneArgb))
                is DesktopCommand.OpenSeeAll -> navigate(WorkspaceRoute.SeeAll, RouteArgs(shelfTitle = command.title, shelfSource = command.source, browseId = command.browseId, browseParams = command.params, shelfKind = command.kind, accountScope = command.accountScope))
                DesktopCommand.OpenWifiSync -> navigate(WorkspaceRoute.WifiSync)
                DesktopCommand.OpenVideoPlayer -> {
                    if (snapshot.playerOpen || snapshot.projectedLyricsPeerId != null) {
                        mutableState.value = snapshot.copy(playerOpen = false, projectedLyricsPeerId = null)
                    }
                    if (snapshot.currentTrack.id.isNotBlank()) EpisodeWatch.minimizedVideoTrackId = snapshot.currentTrack.id
                    navigate(WorkspaceRoute.VideoPlayer)
                }
                DesktopCommand.OpenFocusedPlayer -> if (snapshot.currentTrack.id.isNotBlank() || snapshot.remoteTargetPeerId != null) {
                    val ownTrack = snapshot.currentTrack.takeIf { snapshot.remoteTargetPeerId == null && snapshot.projectedLyricsPeerId == null }
                    val reopenVideo = ownTrack != null && (ownTrack.isVideo || EpisodeWatch.minimizedVideoTrackId == ownTrack.id)
                    if (snapshot.currentRoute == WorkspaceRoute.VideoPlayer) {
                        mutableState.value = snapshot.copy(playerOpen = false, projectedLyricsPeerId = null)
                    } else if (reopenVideo) {
                        mutableState.value = snapshot.copy(playerOpen = false, projectedLyricsPeerId = null)
                        navigate(WorkspaceRoute.VideoPlayer)
                    } else {
                        mutableState.value = snapshot.copy(playerOpen = true)
                    }
                }
                DesktopCommand.CloseFocusedPlayer -> mutableState.value = snapshot.copy(playerOpen = false, projectedLyricsPeerId = null)
                is DesktopCommand.SetPlayerPanel -> if (!allowsPlayerPanel(command.panel)) phoneQueueNotice() else {
                    val leavingProjected = snapshot.projectedLyricsPeerId != null && command.panel != PlayerPanel.Lyrics
                    val keepOpen = !leavingProjected || snapshot.remoteTargetPeerId != null || snapshot.currentTrack.id.isNotBlank()
                    mutableState.value = snapshot.copy(
                        playerPanel = command.panel,
                        projectedLyricsPeerId = if (leavingProjected) null else snapshot.projectedLyricsPeerId,
                        playerOpen = snapshot.playerOpen && keepOpen,
                    )
                }
                is DesktopCommand.OpenPlayerPanel -> if (!allowsPlayerPanel(command.panel)) phoneQueueNotice() else {
                    mutableState.value = snapshot.copy(playerOpen = true, playerPanel = command.panel, projectedLyricsPeerId = null)
                }
                DesktopCommand.CloseSongBackground -> mutableState.value=snapshot.copy(backgroundPanelOpen=false,backgroundTrack=null)
                is DesktopCommand.OpenSongBackground -> {
                    showMain()
                    mutableState.value=snapshot.copy(backgroundPanelOpen=true,backgroundTrack=command.track)
                }
                is DesktopCommand.ToggleInspector -> {
                    // R4.9: the inspector column is gone. Queue and Lyrics open the full player's own panels; the
                    // background tab has no surface yet (its About this song row is the … menu's).
                    val panel = when (command.tab) { InspectorTab.Queue -> PlayerPanel.Queue; InspectorTab.Lyrics -> PlayerPanel.Lyrics; else -> null }
                    // 24 December 2026 (problem 23): Ctrl+J and Ctrl+Shift+L said "Toggle" and only opened. Pressed again, they
                    // close the panel, and the player too when the key had opened it.
                    if (panel != null && snapshot.playerOpen && snapshot.playerPanel == panel) {
                        mutableState.value = snapshot.copy(playerPanel = PlayerPanel.Controls, playerOpen = !keyOpenedPlayer, projectedLyricsPeerId = null)
                        keyOpenedPlayer = false
                        return
                    }
                    keyOpenedPlayer = panel != null && !snapshot.playerOpen
                    when (command.tab) {
                        InspectorTab.Queue -> if (allowsPlayerPanel(PlayerPanel.Queue)) {
                            mutableState.value = snapshot.copy(playerOpen = true, playerPanel = PlayerPanel.Queue, projectedLyricsPeerId = null)
                        } else phoneQueueNotice()
                        InspectorTab.Lyrics -> {
                            mutableState.value = snapshot.copy(playerOpen = true, playerPanel = PlayerPanel.Lyrics, projectedLyricsPeerId = null)
                            if (snapshot.remoteTargetPeerId == null) loadLyrics()
                        }
                        else -> mutableState.value = snapshot.copy(noticeSerial=snapshot.noticeSerial+1,notificationMessage = "About this song is in the player's … menu")
                    }
                }
                is DesktopCommand.SetLyricsBlur -> mutableState.value=snapshot.copy(lyricsBlur=command.enabled)
                is DesktopCommand.SetPcSongHidden -> mutableState.value=snapshot.copy(hiddenPcSongs=(if(command.hidden)snapshot.hiddenPcSongs+command.ids else snapshot.hiddenPcSongs-command.ids).toList().takeLast(MAX_HIDDEN_PC_SONGS).toSet())
                is DesktopCommand.SetReducedMotion -> handle(DesktopCommand.SetAnimations((if (command.enabled) Animations.Off else Animations.System).key))
                is DesktopCommand.SetAnimations -> Animations.of(command.choice).let { mutableState.value = snapshot.copy(animations = it.key, reducedMotion = it.reduced(snapshot.systemReducedMotion)) }
                is DesktopCommand.SystemMotionChanged -> mutableState.value = snapshot.copy(systemReducedMotion = command.reduced, reducedMotion = Animations.of(snapshot.animations).reduced(command.reduced))
                is DesktopCommand.SetSidebarPlaylistSort -> mutableState.value = snapshot.copy(sidebarPlaylistSort = SidebarSort.of(command.sort).key)
                is DesktopCommand.SetGlassQuality -> mutableState.value = snapshot.copy(glassQuality = command.quality)
                is DesktopCommand.SetAccent -> mutableState.value = snapshot.copy(
                    accent = AccentPreset.of(command.key).key,
                    accentTint = command.tint,
                    accentMode = AccentMode.of(command.mode).key,
                    customAccentColor = checkedCustomAccentColor(command.customColor),
                )
                is DesktopCommand.SetIconStyle -> mutableState.value = snapshot.copy(iconStyle = IconDesign.of(command.key).key)
                is DesktopCommand.SetPlayerLyricLine -> mutableState.value = snapshot.copy(playerLyricLine = command.enabled)
                is DesktopCommand.SetPlayerStats -> mutableState.value = snapshot.copy(playerStats = command.enabled)
                is DesktopCommand.SetAnalyseAhead -> mutableState.value = snapshot.copy(analyseAhead = command.enabled)
                is DesktopCommand.SetNightMode -> {
                    val preset = com.musicglass.desktop.audio.NightModePreset.of(command.key)
                    com.musicglass.desktop.audio.DesktopSoundEffects.nightMode = preset
                    mutableState.value = snapshot.copy(nightMode = preset.key)
                    // T9.1/AUDIO-13: the worker's Float32 thread runs Night mode; the host's copy alone was never heard.
                    sendDsp()
                }
                is DesktopCommand.SetVocalClarity -> {
                    val level = com.musicglass.desktop.audio.VocalClarityLevel.of(command.key)
                    com.musicglass.desktop.audio.DesktopSoundEffects.vocalClarity = level
                    mutableState.value = snapshot.copy(vocalClarity = level.key)
                    sendDsp()
                }
                is DesktopCommand.SetSpatialAudio -> {
                    com.musicglass.desktop.audio.DesktopSoundEffects.spatialAudioEnabled = command.enabled
                    mutableState.value = snapshot.copy(spatialAudioEnabled = command.enabled)
                    invalidateOutputWatch();configureOutputWatch()
                    if (command.enabled) refreshOutputDevices()
                    sendDsp()
                }
                DesktopCommand.StartCalmSleepQueue -> {
                    // L13: every local song and finished download. What Automix measured is kept in files, so they are read off this thread.
                    val pool = songsOnThisPc();val shas = measuredShas(pool);val token = accounts.token.value
                    mutableState.value = snapshot.copy(noticeSerial=snapshot.noticeSerial+1,notificationMessage = "Choosing calm songs\u2026")
                    scope.launch(kotlinx.coroutines.Dispatchers.IO) {
                        val measures = com.musicglass.desktop.automix.cachedSongMeasures(java.io.File(directory, "automix/envelopes"))
                        val plays = songPlays(token.scope)
                        val songs = com.musicglass.desktop.audio.calmQueue(pool.map { song ->
                            val known = shas[song.id]?.let(measures::get)
                            com.musicglass.desktop.audio.CalmCandidate(song, known?.bpm ?: dj.tempo(song), known?.loudnessDb, plays[song.id] ?: 0)
                        }, search = calmSearch)
                        enqueue {
                            if (!snapshot.running || !accounts.isCurrent(token)) return@enqueue
                            if (songs.isNotEmpty()) {
                                handle(DesktopCommand.PlayCollection(songs, 0))
                                if (snapshot.sleep.mode == SleepMode.Off) {
                                    handle(DesktopCommand.SetSleepTimer(SleepPlan(SleepMode.Deadline, System.currentTimeMillis() + 30 * 60_000L)))
                                }
                                mutableState.value = snapshot.copy(noticeSerial=snapshot.noticeSerial+1,notificationMessage = "Calm sleep queue started (${counted(songs.size, "song")})")
                            } else {
                                mutableState.value = snapshot.copy(noticeSerial=snapshot.noticeSerial+1,notificationMessage = "No calm songs found. Check your connection and try again")
                            }
                        }
                    }
                }
                is DesktopCommand.SendToPhone -> {
                    val wifi = snapshot.wifiSync
                    val phone = wifi.pairedPhones.firstOrNull { it.id == snapshot.remoteTargetPeerId && it.id in wifi.connectedPhoneIds }
                        ?: wifi.pairedPhones.firstOrNull { it.id in wifi.connectedPhoneIds }
                    val songs = command.tracks.mapNotNull { it.toSyncSong() }.take(2_000)
                    when {
                        phone == null -> {
                            handle(DesktopCommand.SetRoute(WorkspaceRoute.WifiSync))
                            mutableState.value = snapshot.copy(noticeSerial=snapshot.noticeSerial+1,notificationMessage = "No phone is connected. Connect one here, then send it again.")
                        }
                        songs.isEmpty() -> mutableState.value = snapshot.copy(noticeSerial=snapshot.noticeSerial+1,notificationMessage = "Only YouTube Music songs can be sent to a phone")
                        else -> {
                            val sent = wifiSync.sendRemote(phone.id, com.musicglass.sync.RemoteCommand.PlayOn(songs))
                            mutableState.value = snapshot.copy(noticeSerial=snapshot.noticeSerial+1,notificationMessage =
                                if (sent) "Sent ${counted(songs.size, "song")} to ${phone.name}" else "${phone.name} has disconnected")
                        }
                    }
                }
                is DesktopCommand.SaveClip -> {
                    val lease = downloads?.exportSource(command.track)
                    if (lease == null) {
                        mutableState.value = snapshot.copy(noticeSerial=snapshot.noticeSerial+1,notificationMessage = "Download this song first to save a clip")
                    } else {
                        tracked {
                            scope.launch(kotlinx.coroutines.Dispatchers.IO) {
                                val res = runCatching { lease.use { l -> ClipExporter.exportNamed(l.file, command.destination, command.cut, command.fade) } }
                                enqueue {
                                    if (snapshot.running) mutableState.value = snapshot.copy(
                                        notificationMessage = if (res.isSuccess) "Saved clip to ${res.getOrThrow().name}" else "Could not save clip: ${res.exceptionOrNull()?.message?.take(120) ?: "error"}",
                                    )
                                }
                            }
                        }
                    }
                }
                is DesktopCommand.SetShellBackground -> mutableState.value = snapshot.copy(shellBackground = ShellBackground.of(command.key).key)
                is DesktopCommand.SetAlwaysOnTop -> mutableState.value = snapshot.copy(isAlwaysOnTop = command.enabled)
                is DesktopCommand.SetSidebarWidth -> mutableState.value = snapshot.copy(sidebarWidthDp = command.widthDp.coerceIn(WorkspaceLayoutCalculator.SIDEBAR_MIN_WIDTH.toFloat(), WorkspaceLayoutCalculator.SIDEBAR_MAX_WIDTH.toFloat()))
                is DesktopCommand.SetInspectorWidth -> mutableState.value = snapshot.copy(inspectorWidthDp = command.widthDp.coerceIn(WorkspaceLayoutCalculator.INSPECTOR_MIN_WIDTH.toFloat(), WorkspaceLayoutCalculator.INSPECTOR_MAX_WIDTH.toFloat()))
                is DesktopCommand.DismissNotification -> {
                    // A download removal waiting on its undo notice is carried out when the notice goes.
                    snapshot.pendingDownloadRemoval?.let { downloads?.remove(it.first, it.second) }
                    snapshot.pendingDownloadRemovals.takeIf { it.isNotEmpty() }?.let { keys -> val manager = downloads; scope.launch(kotlinx.coroutines.Dispatchers.IO) { manager?.removeMany(keys) } }
                    if (snapshot.undoCommand?.second is DesktopCommand.UndoClearHistory) library?.forgetClearedHistory()
                    downloadRemovalGeneration++
                    // Feature 26: the offer ends with its notice; a removed queue row or cleared searches stay removed.
                    mutableState.value = snapshot.copy(notificationMessage = null, pendingDownloadRemoval = null, pendingDownloadRemovals = emptyList(),playlistUndoAvailable=false,djUndoAvailable=false,
                        undoMessage = null, undoCommand = null, lastRemovedQueueItem = null, clearedSearches = null)
                }
            }
        }
    }
    private fun HostContext.showMain() {
        if (snapshot.windowMode == WindowMode.Main) return
        navigation.restoreAfterMini()
        mutableState.value = snapshot.copy(windowMode = WindowMode.Main, inspectorTab = snapshot.savedInspectorTabBeforeMini)
        publishNavigation(loadContent = true)
    }

    private fun HostContext.setWindowMode(mode: WindowMode) {
        if (mode == snapshot.windowMode) return
        if (mode == WindowMode.Main) {
            showMain()
        } else {
            if (snapshot.windowMode == WindowMode.Main) {
                navigation.saveBeforeMini()
                mutableState.value = snapshot.copy(savedRouteBeforeMini = snapshot.currentRoute, savedInspectorTabBeforeMini = snapshot.inspectorTab)
            }
            mutableState.value = snapshot.copy(windowMode = mode)
            publishNavigation()
        }
    }

}

/** The content names Automix files its measurements under, for the songs of [pool] that have one. */
internal fun HostContext.measuredShas(pool: List<SongItem>): Map<String, String> {
    val downloaded = snapshot.downloads.mapNotNull { item -> item.job.sha256?.let { item.song.id to it } }.toMap()
    return pool.mapNotNull { song ->
        val sha = (snapshot.sourceDescriptors[song.playbackSource] as? DurableAudioSource.Local)?.sha256 ?: downloaded[song.id]
        sha?.let { song.id to it }
    }.toMap()
}
/** How often the most played songs were played; empty without a library or when the history cannot be read. */
private fun HostContext.songPlays(owner: String): Map<String, Int> = runCatching {
    val authority = library ?: return emptyMap()
    com.musicglass.data.encore.EncoreRepository(com.musicglass.data.encore.EncoreReadDatabase(authority.store)).use { history ->
        val scopes = listOf(owner, com.musicglass.data.Scopes.LOCAL, com.musicglass.data.Scopes.GUEST).distinct();val today = java.time.LocalDate.now()
        history.top(scopes, com.musicglass.data.encore.EncorePeriod.containing(com.musicglass.data.encore.EncoreRange.All, today,
            com.musicglass.data.encore.EncorePeriod.firstDayOfWeek(), history.historyStart(scopes)), "song", com.musicglass.data.encore.EncoreSort.Plays, 100)
            .associate { it.key to it.plays }
    }
}.getOrDefault(emptyMap())
/** Every local song and finished download, once each. */
internal fun HostContext.songsOnThisPc(): List<SongItem> =
    (snapshot.libraryTracks + snapshot.downloads.filter { it.job.state == com.musicglass.data.DownloadState.Complete }.map { it.song }).distinctBy { it.id }
