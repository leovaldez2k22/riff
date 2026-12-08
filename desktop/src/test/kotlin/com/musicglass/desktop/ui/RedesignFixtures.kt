package com.musicglass.desktop

import androidx.compose.ui.graphics.Color
import com.musicglass.data.DownloadJob
import com.musicglass.data.DownloadState
import com.musicglass.data.PageState
import com.musicglass.data.RecentSearchRepository
import com.musicglass.data.Scopes
import java.awt.GradientPaint
import java.awt.RenderingHints
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import javax.imageio.ImageIO
import kotlinx.coroutines.runBlocking

/**
 * Deterministic test-only fixtures for the `redesign-v2` offscreen gallery.
 * Placeholder names and covers from the locked mockups live here only — never in `desktop/src/main`.
 */
internal object RedesignFixtures {
    private val hues = listOf(
        330 to 265, 200 to 250, 20 to 340, 160 to 210, 45 to 10, 280 to 200, 100 to 170, 350 to 30,
        220 to 300, 180 to 120, 10 to 280, 260 to 330, 50 to 190, 140 to 80, 300 to 240, 190 to 20,
    )

    private fun hslToRgb(hDeg: Int, s: Float, l: Float): java.awt.Color {
        val h = ((hDeg % 360) + 360) % 360 / 360f
        val q = if (l < 0.5f) l * (1f + s) else l + s - l * s
        val p = 2f * l - q
        fun hue2rgb(t0: Float): Float {
            var t = t0
            if (t < 0f) t += 1f
            if (t > 1f) t -= 1f
            return when {
                t < 1f / 6f -> p + (q - p) * 6f * t
                t < 0.5f -> q
                t < 2f / 3f -> p + (q - p) * (2f / 3f - t) * 6f
                else -> p
            }
        }
        return java.awt.Color(
            (hue2rgb(h + 1f / 3f) * 255f).toInt().coerceIn(0, 255),
            (hue2rgb(h) * 255f).toInt().coerceIn(0, 255),
            (hue2rgb(h - 1f / 3f) * 255f).toInt().coerceIn(0, 255),
        )
    }

    /** Generates a deterministic cover bitmap resembling `shell.js` `art(seed)` and ingests it into [repo]. */
    fun cover(repo: ArtworkRepository?, seed: Int, size: Int = 256): Pair<String, CachedArtwork?> {
        val url = "https://fixture.riff.local/art/$seed"
        if (repo == null) return url to null
        val existingKey = repo.knownKey(url)
        if (existingKey != null) {
            return url to repo.metadata(existingKey)
        }
        val (a, b) = hues[Math.floorMod(seed, hues.size)]
        val c1 = hslToRgb(a, 0.70f, (38 + (seed * 7) % 18) / 100f)
        val c2 = hslToRgb(b, 0.65f, (18 + (seed * 5) % 14) / 100f)
        val c3 = hslToRgb((a + 40) % 360, 0.85f, 0.70f)
        val image = BufferedImage(size, size, BufferedImage.TYPE_INT_RGB)
        val g = image.createGraphics()
        try {
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
            g.paint = GradientPaint(0f, 0f, c1, size.toFloat(), size.toFloat(), c2)
            g.fillRect(0, 0, size, size)
            g.color = java.awt.Color(c3.red, c3.green, c3.blue, 195)
            when (Math.floorMod(seed, 5)) {
                0 -> g.fillOval((size * 0.14f).toInt(), (size * 0.18f).toInt(), (size * 0.36f).toInt(), (size * 0.36f).toInt())
                1 -> {
                    g.color = java.awt.Color(255, 255, 255, 42)
                    for (x in -size..size * 2 step (size / 7).coerceAtLeast(12)) {
                        g.fillPolygon(intArrayOf(x, x + size / 14, x - size / 3 + size / 14, x - size / 3), intArrayOf(0, 0, size, size), 4)
                    }
                }
                2 -> g.fillOval((size * 0.38f).toInt(), (size * 0.48f).toInt(), (size * 0.56f).toInt(), (size * 0.38f).toInt())
                3 -> g.fillArc(size / 6, size / 6, (size * 0.7f).toInt(), (size * 0.7f).toInt(), (seed * 53) % 360, 120)
                else -> {
                    g.color = java.awt.Color(255, 255, 255, 56)
                    g.fillPolygon(intArrayOf(0, size / 8, size, size - size / 8), intArrayOf(size / 3, size / 3, size * 2 / 3, size * 2 / 3), 4)
                }
            }
        } finally {
            g.dispose()
        }
        val out = ByteArrayOutputStream()
        ImageIO.write(image, "png", out)
        val cached = runBlocking {
            val ingested = repo.ingest(out.toByteArray())
            repo.bitmap(ingested.key, 512)
            repo.bitmap(ingested.key, 128)
            ingested
        }
        repo.rememberUrlAlias(url, cached.key)
        return url to cached
    }

    private fun song(
        repo: ArtworkRepository?,
        id: String,
        title: String,
        artist: String,
        album: String,
        durationMs: Long,
        seed: Int,
    ): SongItem {
        val (url, cached) = cover(repo, seed)
        return SongItem(
            id = id,
            title = title,
            artist = artist,
            album = album,
            durationMs = durationMs,
            dominantColor = cached?.let { Color(it.dominant or 0xFF000000.toInt()) } ?: Color(0xFF4A2558),
            deckMesh = cached?.mesh ?: deckMesh(IntArray(36) { 0xFF271044.toInt() }),
            lyrics = emptyList(),
            artworkKey = cached?.key,
            artworkUrl = url,
        )
    }

    /** Shell + Home fixture snapshot matching `01-home-top.png` and `01-home-scroll.png`. */
    fun homeSnapshot(host: DesktopHost): HostSnapshot {
        val repo = host.artworkRepository
        val nowPlaying = song(repo, "youtube:rd_pick_000", "Glass Harbour", "Nova Ferreira", "Coastline", 228_000L, seed = 20)
        val dialNames = listOf(
            "Night Drive", "Velvet Room", "Paper Moons", "Low Tide", "Static Bloom",
            "Neon Psalms", "Coastline", "Afterglow Club", "Soft Machines",
            "Lantern", "Glass Harbour", "Midnight Run", "Orchard", "Cinder",
            "Halflight", "Northbound", "Tidal", "Mirrorball",
            "Rainlight", "Harbour Fog", "Saltwater", "Amber Line", "Daybreak",
            "Signal West", "Quiet Pier", "Driftwood", "Blue Hour",
        )
        val dialCards = dialNames.mapIndexed { i, title ->
            val (url, _) = cover(repo, i)
            ProviderHomeCard(title, "Mix", url, videoId = "rd_dial_%03d".format(i))
        }
        val quickPicks = listOf(
            Triple("Glass Harbour", "Nova Ferreira", "4.1M plays"),
            Triple("Paper Lanterns", "The Quiet Hours", "812K plays"),
            Triple("Run the Static", "Kito Mae", "2.3M plays"),
            Triple("Cold Water Gospel", "Ines Arca", "310K plays"),
            Triple("Halfway Home", "Low Orbit", "1.2M plays"),
            Triple("Saint Avenue", "Maru & the Lights", "96K plays"),
            Triple("Velvet Engine", "Dax Okoro", "5.7M plays"),
            Triple("Small Hours", "Lune Park", "440K plays"),
            Triple("Overpass", "Teo Varga", "2.0M plays"),
            Triple("Sugar Static", "Mina Sol", "7.4M plays"),
            Triple("Northern Line", "The Quiet Hours", "1.1M plays"),
            Triple("Honey, Slowly", "Ines Arca", "650K plays"),
            Triple("Last Light Bus", "Kito Mae", "3.3M plays"),
            Triple("Fever Garden", "Rue Akari", "210K plays"),
            Triple("Weather Song", "Low Orbit", "980K plays"),
            Triple("Silver Mouth", "Nova Ferreira", "1.6M plays"),
        ).mapIndexed { i, (t, artist, count) ->
            val (url, _) = cover(repo, i + 20)
            ProviderHomeCard(t, artist, url, videoId = "rd_pick_%03d".format(i), facts = CardFacts(count = count))
        }
        val listenAgain = listOf(
            "Tidal" to "Mina Sol", "Northbound" to "Teo Varga", "Halflight" to "Album \u00b7 Lune Park",
            "Orchard" to "Ines Arca", "Cinder" to "Rue Akari", "Mirrorball" to "Dax Okoro",
            "Lantern" to "The Quiet Hours", "Static Bloom" to "Kito Mae",
        ).mapIndexed { i, (t, s) ->
            val (url, _) = cover(repo, i + 40)
            ProviderHomeCard(t, s, url, browseId = "MPREb_again_%03d".format(i), kind = CatalogKind.Album)
        }
        val forgotten = listOf(
            "Rooftop Weather" to "Maru & the Lights", "Apricot" to "Lune Park", "Second Sun" to "Teo Varga",
            "Undertow" to "Low Orbit", "Glow Worms" to "Mina Sol", "Copper" to "Rue Akari",
        ).mapIndexed { i, (t, s) ->
            val (url, _) = cover(repo, i + 50)
            ProviderHomeCard(t, s, url, videoId = "rd_forgot_%03d".format(i))
        }
        val albums = listOf(
            "Soft Machines" to "Album \u00b7 Dax Okoro", "Paper Moons" to "EP \u00b7 Ines Arca",
            "Coastline" to "Album \u00b7 Nova Ferreira", "Neon Psalms" to "Album \u00b7 Kito Mae",
            "After the Rain" to "Album \u00b7 The Quiet Hours", "Low Tide" to "Single \u00b7 Mina Sol",
            "Night Drive" to "Album \u00b7 Teo Varga",
        ).mapIndexed { i, (t, s) ->
            val (url, _) = cover(repo, i + 60)
            ProviderHomeCard(t, s, url, browseId = "MPREb_rd_%03d".format(i), kind = CatalogKind.Album)
        }
        val videos = listOf(
            "Glass Harbour (Official Video)" to "Nova Ferreira \u00b7 12M views",
            "Run the Static (Live at Halle)" to "Kito Mae \u00b7 3.1M views",
            "Velvet Engine" to "Dax Okoro \u00b7 22M views",
            "Small Hours (Visualizer)" to "Lune Park \u00b7 880K views",
        ).mapIndexed { i, (t, s) ->
            val (url, _) = cover(repo, i + 70)
            ProviderHomeCard(t, s, url, videoId = "rd_vid_%03d".format(i), musicVideo = true)
        }
        val mixes = listOf(
            Triple("My Supermix", "Nova Ferreira, Kito Mae and more", 30),
            Triple("Discover Mix", "New to you, picked from your week", 33),
            Triple("Replay Mix", "The songs you keep coming back to", 36),
        ).mapIndexed { i, (title, detail, seedBase) ->
            EncoreMix(
                id = "rd-mix-$i",
                kind = MixKind.entries[i % MixKind.entries.size],
                title = title,
                detail = detail,
                tracks = (0..2).map { k ->
                    song(repo, "rd-mix-$i-$k", "$title $k", "Riff Mix", title, 210_000L, seedBase + k)
                },
            )
        }
        val sections = listOf(
            ProviderHomeSection("Quick picks", quickPicks),
            ProviderHomeSection("Listen again", listenAgain),
            ProviderHomeSection("Forgotten favourites", forgotten),
            ProviderHomeSection("Albums for you", albums),
            ProviderHomeSection("Music videos for you", videos),
        )
        val moods = listOf("Chill", "Focus", "Energize", "Workout", "Commute").map { title ->
            HomeMood(title, "FEmusic_home", "mood_${title.lowercase()}")
        }
        val base = host.state.value
        val queue = listOf(QueueEntry("rd-q-0", nowPlaying)) +
            quickPicks.drop(1).take(3).mapIndexed { i, c -> QueueEntry("rd-q-${i + 1}", c.song()) }
        return base.copy(
            initialized = true,
            reducedMotion = true,
            glassQuality = GlassQuality.Full,
            shellBackground = ShellBackground.Glow.key,
            accountState = AccountState.SignedIn(AccountProfile("Listener", "@listener")),
            currentRoute = WorkspaceRoute.Home,
            navigationEntry = base.navigationEntry.copy(route = WorkspaceRoute.Home, args = RouteArgs()),
            currentTrack = nowPlaying,
            currentEntryId = "rd-q-0",
            queueEntries = queue,
            playWhenReady = true,
            isPlaying = true,
            isBuffering = false,
            inspectorTab = InspectorTab.None,
            homeFeed = PageState.Ready(sections),
            homeMoods = moods,
            homeMood = null,
            speedDialPins = dialCards,
            encoreMixes = mixes,
            libraryTracks = emptyList(),
        )
    }

    /** Home mood fixture snapshot matching `01-home-mood.png`. */
    fun homeMoodSnapshot(host: DesktopHost): HostSnapshot {
        val repo = host.artworkRepository
        val base = homeSnapshot(host)
        val chillMood = base.homeMoods.first { it.title == "Chill" }
        val chillSongs = listOf(
            Triple("Halfway Home", "Low Orbit", "1.2M plays"),
            Triple("Saint Avenue", "Maru & the Lights", "96K plays"),
            Triple("Velvet Engine", "Dax Okoro", "5.7M plays"),
            Triple("Small Hours", "Lune Park", "440K plays"),
            Triple("Overpass", "Teo Varga", "2.0M plays"),
            Triple("Sugar Static", "Mina Sol", "7.4M plays"),
            Triple("Northern Line", "The Quiet Hours", "1.1M plays"),
            Triple("Honey, Slowly", "Ines Arca", "650K plays"),
            Triple("Last Light Bus", "Kito Mae", "3.3M plays"),
            Triple("Fever Garden", "Rue Akari", "210K plays"),
            Triple("Weather Song", "Low Orbit", "980K plays"),
            Triple("Silver Mouth", "Nova Ferreira", "1.6M plays"),
            Triple("Glass Harbour", "Nova Ferreira", "4.1M plays"),
            Triple("Paper Lanterns", "The Quiet Hours", "812K plays"),
            Triple("Run the Static", "Kito Mae", "2.3M plays"),
            Triple("Cold Water Gospel", "Ines Arca", "310K plays"),
        ).mapIndexed { i, (t, artist, count) ->
            // Seed 83 (teal hue 160-210) on the first card drives the Chill mood ground (#17505A family).
            val (url, _) = cover(repo, if (i == 0) 83 else i + 80)
            ProviderHomeCard(t, artist, url, videoId = "rd_chill_%03d".format(i), facts = CardFacts(count = count))
        }
        val lofi = listOf(
            "Soft Machines" to "Album \u00b7 Dax Okoro", "Paper Moons" to "EP \u00b7 Ines Arca",
            "Coastline" to "Album \u00b7 Nova Ferreira", "Neon Psalms" to "Album \u00b7 Kito Mae",
            "After the Rain" to "Album \u00b7 The Quiet Hours", "Low Tide" to "Single \u00b7 Mina Sol",
            "Night Drive" to "Album \u00b7 Teo Varga",
        ).mapIndexed { i, (t, s) ->
            val (url, _) = cover(repo, i + 90)
            ProviderHomeCard(t, s, url, browseId = "MPREb_lofi_%03d".format(i), kind = CatalogKind.Album)
        }
        val slowMornings = listOf(
            "Tidal" to "Mina Sol", "Northbound" to "Teo Varga", "Halflight" to "Album \u00b7 Lune Park",
            "Orchard" to "Ines Arca", "Cinder" to "Rue Akari", "Mirrorball" to "Dax Okoro",
            "Lantern" to "The Quiet Hours", "Static Bloom" to "Kito Mae",
        ).mapIndexed { i, (t, s) ->
            val (url, _) = cover(repo, i + 100)
            ProviderHomeCard(t, s, url, browseId = "MPREb_morn_%03d".format(i), kind = CatalogKind.Album)
        }
        return base.copy(
            homeMood = chillMood,
            homeFeed = PageState.Ready(
                listOf(
                    ProviderHomeSection("Chill hits", chillSongs),
                    ProviderHomeSection("Late-night lo-fi", lofi),
                    ProviderHomeSection("Slow mornings", slowMornings),
                ),
            ),
        )
    }

    /** Populates [repository] with the 6 recent finds shown in `02-search-empty.png` in exact order. */
    fun seedSearchRecentFinds(host: DesktopHost, repository: RecentSearchRepository, scope: String = Scopes.GUEST) {
        val repo = host.artworkRepository
        val finds = listOf(
            Triple("Nova Ferreira", "Artist", CatalogKind.Artist) to (110 to "UC_rd_nova"),
            Triple("Coastline", "Album \u00b7 Nova Ferreira", CatalogKind.Album) to (111 to "MPREb_rd_coast"),
            Triple("Run the Static", "Song \u00b7 Kito Mae", CatalogKind.Song) to (112 to "rd_find_002"),
            Triple("The Quiet Hours", "Artist", CatalogKind.Artist) to (113 to "UC_rd_quiet"),
            Triple("Late-night lo-fi", "Playlist \u00b7 YouTube Music", CatalogKind.Playlist) to (114 to "VL_rd_lofi"),
            Triple("Soft Machines", "Album \u00b7 Dax Okoro", CatalogKind.Album) to (115 to "MPREb_rd_soft"),
        )
        finds.forEachIndexed { index, (meta, artAndId) ->
            val (title, sub, kind) = meta
            val (seed, id) = artAndId
            val (url, _) = cover(repo, seed)
            val card = ProviderHomeCard(
                title = title,
                subtitle = sub,
                artworkUrl = url,
                videoId = if (kind == CatalogKind.Song) id else null,
                browseId = if (kind != CatalogKind.Song) id else null,
                kind = kind,
            )
            repository.record(searchRecentRecord(scope, title.lowercase(), card, now = 10_000L - index))
        }
    }

    /** Search landing fixture snapshot matching `02-search-empty.png`. */
    fun searchEmptySnapshot(host: DesktopHost): HostSnapshot {
        val repo = host.artworkRepository
        val base = homeSnapshot(host)
        val owner = host.accounts.token.value.scope
        val recentQueries = listOf(
            "kito mae live",
            "paper lanterns acoustic",
            "dax okoro velvet engine",
            "rainy day jazz",
            "ines arca",
        )
        val moods = listOf(
            "Chill" to 0xFF1F5A63L,
            "Energise" to 0xFF8A4A12L,
            "Workout" to 0xFF7A1F2AL,
            "Feel good" to 0xFF7A6A12L,
            "Focus" to 0xFF23406EL,
            "Party" to 0xFF6A1F6AL,
            "Romance" to 0xFF7A2448L,
            "Sad" to 0xFF2C3A5AL,
            "Sleep" to 0xFF1F2A4AL,
            "Commute" to 0xFF2F5A3AL,
            "Pop" to 0xFF7A2A6AL,
            "Hip-hop" to 0xFF4A3A1AL,
        ).mapIndexed { index, (title, argb) ->
            val (url, _) = cover(repo, 120 + index)
            ExploreMoodTile(
                title = title,
                browseId = "FEmusic_moods_and_genres_category",
                params = "rd_mood_$index",
                colorArgb = argb,
                artworkUrl = url,
                kind = if (index >= 10) "genre" else "mood",
            )
        }
        val releases = listOf(
            "Undertow" to "Single \u00b7 Low Orbit",
            "Fever Garden" to "Album \u00b7 Rue Akari",
            "Second Sun" to "EP \u00b7 Teo Varga",
            "Glow Worms" to "Single \u00b7 Mina Sol",
            "Copper" to "Album \u00b7 Rue Akari",
            "Apricot" to "Single \u00b7 Lune Park",
            "Silver Mouth" to "Single \u00b7 Nova Ferreira",
            "Overpass" to "Album \u00b7 Teo Varga",
        ).mapIndexed { index, (title, sub) ->
            val (url, _) = cover(repo, 140 + index)
            ProviderHomeCard(
                title = title,
                subtitle = sub,
                artworkUrl = url,
                browseId = "MPREb_rel_%03d".format(index),
                kind = CatalogKind.Album,
            )
        }
        val charts = chartsFixtureData(repo)
        return base.copy(
            currentRoute = WorkspaceRoute.Search,
            navigationEntry = NavEntry(WorkspaceRoute.Search, RouteArgs(origin = RailSection.Search), "nav-search-empty"),
            navigationKeys = setOf("nav-search-empty"),
            searchQuery = "",
            searchMode = SearchMode.Catalog,
            recentSearches = mapOf(owner to recentQueries),
            exploreMoods = moods,
            exploreNewReleases = releases,
            chartsCountry = "IN",
            chartsData = charts,
        )
    }

    /** Full Charts fixture matching both `02-search-charts.png` and `11-charts-{top,scroll,country}.png`. */
    fun chartsFixtureData(repo: ArtworkRepository?): ChartsData {
        data class SongSpec(val title: String, val artist: String, val plays: String, val move: ChartMove, val seed: Int, val note: String? = null)
        val topSongSpecs = listOf(
            SongSpec("Lantern Season", "Mina Sol", "62M plays", ChartMove.Same, 210, "4th week at number one"),
            SongSpec("Run the Static", "Kito Mae", "48M plays", ChartMove.Up(2), 211),
            SongSpec("Fever Garden", "Rue Akari", "41M plays", ChartMove.Same, 212),
            SongSpec("Undertow", "Low Orbit", "38M plays", ChartMove.New, 213),
            SongSpec("Paper Lanterns", "Ines Arca", "35M plays", ChartMove.Down(2), 214),
            SongSpec("Velvet Engine", "Dax Okoro", "31M plays", ChartMove.Up(1), 215),
            SongSpec("Glass Harbour", "Nova Ferreira", "29M plays", ChartMove.Up(4), 216),
            SongSpec("Second Sun", "Teo Varga", "27M plays", ChartMove.Down(1), 217),
            SongSpec("Apricot", "Lune Park", "24M plays", ChartMove.Same, 218),
            SongSpec("Moth & Mooring", "Isla Varga", "22M plays", ChartMove.Up(7), 219),
            SongSpec("Silver Mouth", "Nova Ferreira", "21M plays", ChartMove.New, 220),
            SongSpec("Copper Rain", "Rue Akari", "19M plays", ChartMove.Down(4), 221),
            SongSpec("Signal Fires", "The Quiet Ports", "18M plays", ChartMove.Up(2), 222),
            SongSpec("Glow Worms", "Mina Sol", "17M plays", ChartMove.Down(3), 223),
            SongSpec("Overpass", "Teo Varga", "16M plays", ChartMove.Same, 224),
        )
        val topSongs = topSongSpecs.mapIndexed { idx, spec ->
            val (url, _) = cover(repo, spec.seed)
            ChartEntry(
                rank = idx + 1,
                card = ProviderHomeCard(
                    title = spec.title,
                    subtitle = spec.artist,
                    artworkUrl = url,
                    videoId = "rd_cht_s%03d".format(idx),
                    kind = CatalogKind.Song,
                    facts = CardFacts(count = spec.plays),
                ),
                move = spec.move,
                statText = spec.plays,
                numberOneLine = spec.note,
            )
        }
        val videoSpecs = listOf(
            Triple("Run the Static (Official Video)", "Kito Mae \u00b7 120M views", 221_000L),
            Triple("Lantern Season (Live)", "Mina Sol \u00b7 96M views", 252_000L),
            Triple("Fever Garden", "Rue Akari \u00b7 81M views", 185_000L),
            Triple("Velvet Engine", "Dax Okoro \u00b7 64M views", 238_000L),
            Triple("Undertow (Visualiser)", "Low Orbit \u00b7 52M views", 169_000L),
            Triple("Paper Lanterns", "Ines Arca \u00b7 47M views", 210_000L),
        )
        val topVideos = videoSpecs.mapIndexed { idx, (title, sub, dur) ->
            val (url, _) = cover(repo, 240 + idx)
            ChartEntry(
                rank = idx + 1,
                card = ProviderHomeCard(
                    title = title,
                    subtitle = sub,
                    artworkUrl = url,
                    videoId = "rd_cht_v%03d".format(idx),
                    kind = CatalogKind.Live,
                    musicVideo = true,
                    durationMs = dur,
                ),
            )
        }
        val artistSpecs = listOf(
            Triple("Mina Sol", "12.4M listeners", ChartMove.Up(1)),
            Triple("Kito Mae", "9.8M listeners", ChartMove.Same),
            Triple("Rue Akari", "8.1M listeners", ChartMove.New),
            Triple("Nova Ferreira", "7.3M listeners", ChartMove.Up(3)),
            Triple("Dax Okoro", "6.9M listeners", ChartMove.Down(1)),
            Triple("Teo Varga", "5.2M listeners", ChartMove.Same),
            Triple("Ines Arca", "4.8M listeners", ChartMove.Down(2)),
            Triple("Low Orbit", "4.1M listeners", ChartMove.Up(5)),
        )
        val topArtists = artistSpecs.mapIndexed { idx, (name, sub, move) ->
            val (url, _) = cover(repo, 260 + idx)
            ChartEntry(
                rank = idx + 1,
                card = ProviderHomeCard(
                    title = name,
                    subtitle = sub,
                    artworkUrl = url,
                    browseId = "UC_rd_cht_%03d".format(idx),
                    kind = CatalogKind.Artist,
                ),
                move = move,
                statText = sub,
            )
        }
        val trendSpecs = listOf(
            SongSpec("Harbour Lights Out", "Kestrel Bay", "2.1M plays", ChartMove.New, 280),
            SongSpec("Low Tide Letters", "Wren Halloway", "1.8M plays", ChartMove.Up(9), 281),
            SongSpec("Neon Transit", "Corner Caf\u00e9", "1.5M plays", ChartMove.Up(12), 282),
            SongSpec("Breakwater Hymn", "Nova Ferreira", "1.2M plays", ChartMove.Up(4), 283),
            SongSpec("Ivory Hours", "Lune Park", "1.1M plays", ChartMove.New, 284),
            SongSpec("Signal Fires", "The Quiet Ports", "980K plays", ChartMove.Up(6), 285),
        )
        val trending = trendSpecs.mapIndexed { idx, spec ->
            val (url, _) = cover(repo, spec.seed)
            ChartEntry(
                rank = idx + 1,
                card = ProviderHomeCard(
                    title = spec.title,
                    subtitle = spec.artist,
                    artworkUrl = url,
                    videoId = "rd_cht_t%03d".format(idx),
                    kind = CatalogKind.Song,
                    facts = CardFacts(count = spec.plays),
                ),
                move = spec.move,
                statText = spec.plays,
            )
        }
        return ChartsData(
            countryCode = "IN",
            countryName = "India",
            updatedSubtitle = "This week \u00b7 updated Thursday 3 December",
            topSongs = topSongs,
            topVideos = topVideos,
            topArtists = topArtists,
            trending = trending,
            countries = DEFAULT_CHART_COUNTRIES,
            loading = false,
        )
    }

    /** Search typing fixture snapshot matching `02-search-typing.png`. */
    fun searchTypingSnapshot(host: DesktopHost): HostSnapshot {
        val repo = host.artworkRepository
        val base = searchEmptySnapshot(host)
        val (songUrl, _) = cover(repo, 20)
        val (artistUrl, _) = cover(repo, 110)
        val (albumUrl, _) = cover(repo, 111)
        val quickResults = listOf(
            ProviderHomeCard("Glass Harbour", "Song \u00b7 Nova Ferreira", songUrl, videoId = "rd_pick_000", kind = CatalogKind.Song),
            ProviderHomeCard("Nova Ferreira", "Artist", artistUrl, browseId = "UC_rd_nova", kind = CatalogKind.Artist),
            ProviderHomeCard("Coastline", "Album \u00b7 Nova Ferreira \u00b7 2025", albumUrl, browseId = "MPREb_rd_coast", kind = CatalogKind.Album),
        )
        return base.copy(
            navigationEntry = NavEntry(WorkspaceRoute.Search, RouteArgs(origin = RailSection.Search), "nav-search-typing"),
            navigationKeys = setOf("nav-search-typing"),
            searchQuery = "glass har",
            searchUpdating = true,
            searchCards = emptyList(),
            searchResults = emptyList(),
            searchTopResult = null,
            suggestions = SearchSuggestions(
                queries = listOf(
                    "glass harbour",
                    "glass harbour nova ferreira",
                    "glass harbour live",
                    "glass harbour lyrics",
                ),
                results = quickResults,
            ),
        )
    }

    /** Search results fixture snapshot matching `02-search-results.png`. */
    fun searchResultsSnapshot(host: DesktopHost): HostSnapshot {
        val repo = host.artworkRepository
        val base = searchEmptySnapshot(host)
        val (topUrl, _) = cover(repo, 20)
        val top = ProviderHomeCard(
            title = "Glass Harbour",
            subtitle = "Song \u00b7 Nova Ferreira",
            artworkUrl = topUrl,
            videoId = "rd_res_top0",
            kind = CatalogKind.Song,
            artistId = "UC_rd_nova",
            durationMs = 228_000L,
            facts = CardFacts(count = "4.1M plays"),
        )
        val songSpecs = listOf(
            Triple("Glass Harbour (Night Version)", "Nova Ferreira \u00b7 920K plays", 252_000L),
            Triple("Glass Harbour (Acoustic)", "Nova Ferreira \u00b7 610K plays", 212_000L),
            Triple("Harbour Lights", "The Quiet Hours \u00b7 1.9M plays", 245_000L),
            Triple("Glass", "Kito Mae \u00b7 2.2M plays", 178_000L),
            Triple("Harbour", "Low Orbit \u00b7 340K plays", 311_000L),
            Triple("Glass Harbour (Live at Halle)", "Nova Ferreira \u00b7 180K plays", 266_000L),
        )
        val songCards = songSpecs.mapIndexed { index, (title, sub, dur) ->
            val (url, _) = cover(repo, 150 + index)
            ProviderHomeCard(
                title = title,
                subtitle = sub,
                artworkUrl = url,
                videoId = "rd_res_s%03d".format(index),
                kind = CatalogKind.Song,
                durationMs = dur,
            )
        }
        val artistSpecs = listOf(
            "Nova Ferreira" to "Artist \u00b7 2.4M subscribers",
            "The Glass Room" to "Artist \u00b7 88K subscribers",
            "Harbour" to "Artist \u00b7 41K subscribers",
            "Glasshouse" to "Artist \u00b7 320K subscribers",
            "Kito Mae" to "Artist \u00b7 1.1M subscribers",
            "Low Orbit" to "Artist \u00b7 560K subscribers",
            "Harbourside" to "Artist \u00b7 12K subscribers",
            "Glassline" to "Artist \u00b7 9K subscribers",
        )
        val artistCards = artistSpecs.mapIndexed { index, (name, sub) ->
            val (url, _) = cover(repo, 160 + index)
            ProviderHomeCard(
                title = name,
                subtitle = sub,
                artworkUrl = url,
                browseId = "UC_rd_res_%03d".format(index),
                kind = CatalogKind.Artist,
            )
        }
        return base.copy(
            navigationEntry = NavEntry(WorkspaceRoute.Search, RouteArgs(origin = RailSection.Search), "nav-search-results"),
            navigationKeys = setOf("nav-search-results"),
            searchQuery = "glass harbour",
            searchUpdating = false,
            searchTopResult = top,
            searchCards = listOf(top) + songCards + artistCards,
            searchResults = songCards.map { it.song() },
            suggestions = SearchSuggestions(),
        )
    }

    /** Charts page fixture snapshot matching `11-charts-top.png`, `11-charts-scroll.png`, and `11-charts-country.png`. */
    fun chartsSnapshot(host: DesktopHost): HostSnapshot {
        val base = searchEmptySnapshot(host)
        return base.copy(
            currentRoute = WorkspaceRoute.Charts,
            navigationEntry = NavEntry(
                WorkspaceRoute.Charts,
                RouteArgs(origin = RailSection.Search, countryCode = "IN"),
                "nav-charts",
            ),
            navigationKeys = setOf("nav-charts"),
            canNavigateBack = true,
        )
    }

    /**
     * Library fixture snapshot + local catalog matching all 5 locked Library states:
     * `05-library-field`, `05-library-playlists`, `05-library-podcasts`, `05-library-artists`, `05-library-list`.
     */
    fun libraryFixture(host: DesktopHost): Pair<HostSnapshot, DesktopCatalog> {
        val repo = host.artworkRepository
        val base = homeSnapshot(host)
        val owner = "account_" + "l".repeat(64)
        // Pre-seed 97 procedural covers (matching 05-library.html (i*7+3)%97).
        val pool = (0 until 97).map { seed -> cover(repo, seed) }
        fun art(seed: Int) = pool[((seed % 97) + 97) % 97]

        val albumSeeds = listOf(
            "Coastline" to "Album \u00b7 Nova Ferreira \u00b7 2025 \u00b7 11 songs",
            "Paper Moons" to "Album \u00b7 The Lantern Club \u00b7 2024",
            "Low Tide Radio" to "Album \u00b7 Mira Okafor \u00b7 2024",
            "Static Bloom" to "Album \u00b7 Halden \u00b7 2025",
            "After Hours, Again" to "Album \u00b7 Juno Vale \u00b7 2023",
            "Northbound" to "Album \u00b7 Sela & the Kites \u00b7 2024",
            "Velvet Engine" to "Album \u00b7 Orrin Gale \u00b7 2025",
            "Little Fires" to "Album \u00b7 Tamsin Rowe \u00b7 2024",
            "Blue Hour Tapes" to "Album \u00b7 Kaito Mendes \u00b7 2025",
            "Glassline" to "Album \u00b7 Glassline \u00b7 2024",
            "Soft Machines" to "Album \u00b7 Ida Brennan \u00b7 2025",
            "Overgrown" to "Album \u00b7 Wren Atlas \u00b7 2023",
        )
        val albums = List(85) { i ->
            val (t, s) = albumSeeds.getOrNull(i) ?: ("Record ${i + 1}" to "Album \u00b7 Studio Archive")
            val (url, _) = art(if (i == 0) 20 else i * 7 + 3)
            ProviderHomeCard(t, s, url, browseId = "MPREb_lib_%03d".format(i), kind = CatalogKind.Album)
        }

        val artistSeeds = listOf(
            "Nova Ferreira" to "Artist \u00b7 412 plays \u00b7 3 albums saved",
            "Mira Okafor" to "Artist",
            "Halden" to "Artist",
            "Juno Vale" to "Artist",
            "Orrin Gale" to "Artist",
            "Tamsin Rowe" to "Artist",
            "Kaito Mendes" to "Artist",
        )
        val artists = List(141) { i ->
            val (t, s) = artistSeeds.getOrNull(i) ?: ("Artist ${i + 1}" to "Artist")
            val (url, _) = art(if (i == 0) 33 else i * 7 + 5)
            ProviderHomeCard(t, s, url, browseId = "UC_lib_%03d".format(i), kind = CatalogKind.Artist)
        }

        val playlistSpecs = listOf(
            "Late Night Drive" to "Playlist \u00b7 You \u00b7 48 songs",
            "Rainy Window" to "Playlist \u00b7 You \u00b7 32 songs",
            "Gym, Loud" to "Playlist \u00b7 You \u00b7 61 songs",
            "Focus Fog" to "Playlist \u00b7 You \u00b7 27 songs",
            "Sunday Kitchen" to "Playlist \u00b7 You \u00b7 40 songs",
            "Coastline Era" to "Playlist \u00b7 You \u00b7 19 songs",
            "Supermix" to "Playlist \u00b7 YouTube Music",
            "Discover Mix" to "Playlist \u00b7 YouTube Music",
            "Night Bus Home" to "Playlist \u00b7 Mira Okafor \u00b7 54 songs",
            "Old Phone Favourites" to "Playlist \u00b7 You \u00b7 88 songs",
            "Slow Burn" to "Playlist \u00b7 Tamsin Rowe \u00b7 22 songs",
            "Road Trip 2025" to "Playlist \u00b7 You \u00b7 73 songs",
        )
        val accountPlaylists = List(25) { i ->
            val (t, s) = playlistSpecs.getOrNull(i) ?: ("Playlist ${i + 1}" to "Playlist \u00b7 You \u00b7 ${12 + i} songs")
            val (url, _) = art(if (i == 0) 20 else i * 5 + 20)
            ProviderHomeCard(t, s, url, browseId = "VL_lib_%03d".format(i), kind = CatalogKind.Playlist)
        }

        val likedCards = List(412) { i ->
            val (url, _) = art(i * 7 + 11)
            ProviderHomeCard("Liked Track ${i + 1}", "Nova Ferreira", url, videoId = "lk_%08d".format(i), kind = CatalogKind.Song)
        }

        val localSongs = List(1288) { i ->
            val (url, _) = art(i * 7 + 13)
            SongItem(
                id = "loc_%05d".format(i),
                title = "Local Track ${i + 1}",
                artist = "Nova Ferreira",
                album = "Coastline",
                durationMs = 212_000L,
                dominantColor = RiffColors.raised,
                deckMesh = IntArray(36) { 0xFF1E1E28.toInt() },
                lyrics = emptyList(),
                artworkKey = null,
                artworkUrl = url,
            )
        }
        val localPlaylists = List(6) { i ->
            PlaylistItem(
                id = "loc_pl_$i",
                name = "Folder Mix ${i + 1}",
                description = "Playlist \u00b7 On this PC \u00b7 ${15 + i * 3} songs",
                dominantColor = RiffColors.raised,
                tracks = localSongs.drop(i * 5).take(5),
            )
        }
        val catalog = DesktopCatalog(all = localSongs, playlists = localPlaylists)

        val podcastSpecs = listOf(
            "The Long Signal" to "Podcast \u00b7 Ada Whitlock \u00b7 3 new episodes",
            "Tape Deck Diaries" to "Podcast \u00b7 Kaito Mendes",
            "Night Shift Radio" to "Podcast \u00b7 Halden",
            "Harbour Frequencies" to "Podcast \u00b7 Nova Ferreira",
            "Quiet Mechanics" to "Podcast \u00b7 Ida Brennan",
            "Sound & Structure" to "Podcast \u00b7 Orrin Gale",
            "Field Notes FM" to "Podcast \u00b7 Tamsin Rowe",
            "After Midnight" to "Podcast \u00b7 Juno Vale",
            "Analog Hours" to "Podcast \u00b7 Wren Atlas",
        )
        val podcasts = podcastSpecs.mapIndexed { i, (t, s) ->
            val (url, _) = art(if (i == 0) 44 else i * 7 + 17)
            ProviderHomeCard(t, s, url, browseId = "MPSPP_lib_%03d".format(i), kind = CatalogKind.Podcast)
        }

        val perDownloadBytes = 1_288_490_189L / 214L
        val downloads = List(214) { i ->
            val song = localSongs[i]
            DesktopDownloadItem(
                job = com.musicglass.data.DownloadJob(
                    scope = Scopes.GUEST,
                    trackId = "dl_%04d".format(i),
                    state = com.musicglass.data.DownloadState.Complete,
                    bytes = perDownloadBytes,
                    total = perDownloadBytes,
                ),
                song = song.copy(id = "dl_%04d".format(i)),
            )
        }

        val accountLibrary = AccountLibraryView(
            owner = owner,
            pages = mapOf(
                AccountLibraryKind.Albums to PageState.Ready(albums),
                AccountLibraryKind.Artists to PageState.Ready(artists),
                AccountLibraryKind.Playlists to PageState.Ready(accountPlaylists),
                AccountLibraryKind.Favorites to PageState.Ready(likedCards),
            ),
            connected = true,
        )

        val snapshot = base.copy(
            currentRoute = WorkspaceRoute.Library,
            navigationEntry = NavEntry(WorkspaceRoute.Library, RouteArgs(origin = RailSection.Library), "nav-library"),
            navigationKeys = setOf("nav-library"),
            accountLibrary = accountLibrary,
            savedPodcasts = podcasts,
            downloads = downloads,
            primaryLibraryFolderName = "Music",
            encore = com.musicglass.data.EncoreSummary(
                listenedMs = (14L * 60L + 22L) * 60_000L,
                plays = 212L,
                distinctTracks = 98L,
                distinctArtists = 34L,
                topTracks = emptyList(),
            ),
            queueSourcePlaylistId = "VL_lib_000",
            speedDialPins = listOf(
                ProviderHomeCard("Late Night Drive", "", null, browseId = "VL_lib_000", kind = CatalogKind.Playlist),
                ProviderHomeCard("Rainy Window", "", null, browseId = "VL_lib_001", kind = CatalogKind.Playlist),
            ),
        )
        return snapshot to catalog
    }

    /**
     * On this PC fixtures matching `14-this-pc-songs.png`, `14-this-pc-albums.png`, `14-this-pc-menu.png`, and `14-this-pc-empty.png`.
     */
    fun thisPcFixture(host: DesktopHost): Pair<HostSnapshot, DesktopCatalog> {
        val repo = host.artworkRepository
        val base = homeSnapshot(host)
        val artCache = HashMap<Int, String>()
        fun artUrl(seed: Int): String = artCache.getOrPut(seed) { cover(repo, seed).first }

        data class RowSpec(
            val title: String, val artist: String, val album: String, val quality: String,
            val lossless: Boolean, val year: Int, val plays: Int, val durationMs: Long,
            val seed: Int, val fileDetails: String? = null,
        )
        val leadSongs = listOf(
            RowSpec("After the Ferry", "Kaito Mendes", "Blue Hour Tapes", "FLAC 24/96", true, 2021, 41, 252_000L, 8),
            RowSpec("Apricot Sky", "Lune Park", "Ivory Hours", "MP3 320", false, 2022, 12, 211_000L, 52),
            RowSpec("Breakwater Hymn", "Nova Ferreira", "Coastline", "FLAC 16/44", true, 2024, 88, 302_000L, 20),
            RowSpec("Candle Static", "Halden", "Static Bloom", "FLAC 24/48", true, 2025, 7, 227_000L, 17),
            RowSpec("Copper Mile", "Dax Okoro", "Copper Mile", "WAV", true, 2015, 0, 380_000L, 230),
            RowSpec("Glass Harbour", "Nova Ferreira", "Coastline", "FLAC 16/44", true, 2024, 132, 228_000L, 20),
            RowSpec("Low Tide Letters", "Wren Halloway", "Low Tide Radio", "FLAC 16/44", true, 2020, 19, 281_000L, 12),
            RowSpec("Neon on Wet Glass", "Juno Vale", "After Hours, Again", "MP3 320", false, 2019, 64, 202_000L, 44, "MP3 \u00b7 320 kbps \u00b7 7.9 MB"),
            RowSpec("Night Bus Home", "Mira Okafor", "Low Tide Radio", "FLAC 16/44", true, 2020, 27, 280_000L, 12),
            RowSpec("Overpass Lights", "Kaito Mendes", "Blue Hour Tapes", "FLAC 24/96", true, 2021, 53, 245_000L, 8),
            RowSpec("Paper Moons", "The Lantern Club", "Paper Moons", "MP3 320", false, 2018, 31, 224_000L, 25),
        )

        data class AlbumSpec(val title: String, val artist: String, val year: Int, val quality: String, val lossless: Boolean, val seed: Int)
        val leadAlbums = listOf(
            AlbumSpec("Blue Hour Tapes", "Kaito Mendes", 2021, "FLAC 24/96", true, 8),
            AlbumSpec("Coastline", "Nova Ferreira", 2024, "FLAC 16/44", true, 20),
            AlbumSpec("After Hours, Again", "Juno Vale", 2019, "MP3 320", false, 44),
            AlbumSpec("Little Fires", "Tamsin Rowe", 2022, "AAC 256", false, 33),
            AlbumSpec("Low Tide Radio", "Mira Okafor", 2020, "FLAC 16/44", true, 12),
            AlbumSpec("Overgrown", "Wren Atlas", 2023, "ALAC", true, 71),
            AlbumSpec("Paper Moons", "The Lantern Club", 2018, "MP3 320", false, 25),
            AlbumSpec("Static Bloom", "Halden", 2025, "FLAC 24/48", true, 17),
            AlbumSpec("Velvet Engine", "Orrin Gale", 2017, "MP3 256", false, 62),
            AlbumSpec("Harbour Songs", "The Quiet Ports", 2016, "OGG", false, 225),
            AlbumSpec("Fever Garden", "Rue Akari", 2024, "FLAC 16/44", true, 224),
            AlbumSpec("Undertow", "Low Orbit", 2025, "MP3 320", false, 213),
            AlbumSpec("Paper Lanterns", "Mina Sol", 2023, "AAC 256", false, 210),
            AlbumSpec("Copper Mile", "Dax Okoro", 2015, "WAV", true, 230),
        )

        val metaMap = LinkedHashMap<String, LocalTrackMetadata>()
        val songs = ArrayList<SongItem>(1284)
        var playingId = "pc_0005"
        leadSongs.forEachIndexed { idx, r ->
            val id = "pc_%04d".format(idx)
            if (r.title == "Glass Harbour") playingId = id
            val url = artUrl(r.seed)
            songs += SongItem(
                id = id,
                title = r.title,
                artist = r.artist,
                album = r.album,
                durationMs = r.durationMs,
                dominantColor = RiffColors.raised,
                deckMesh = IntArray(36) { 0xFF1E1E28.toInt() },
                lyrics = emptyList(),
                artworkUrl = url,
            )
            metaMap[id] = LocalTrackMetadata(
                qualityLabel = r.quality,
                lossless = r.lossless,
                year = r.year,
                playCount = r.plays,
                fileDetails = r.fileDetails,
            )
        }
        // Fill remaining songs so DesktopCatalog naturally derives exact 1,284 songs, 96 albums, and 212 artists.
        val seenAlbumKeys = songs.map { it.album to it.artist }.toMutableSet()
        val seenArtists = songs.map { it.artist }.toMutableSet()
        var nextIdx = songs.size
        // First ensure every lead album appears in the catalog with its exact cover, year, and quality.
        for (a in leadAlbums) {
            if ((a.title to a.artist) !in seenAlbumKeys) {
                val id = "pc_%04d".format(nextIdx++)
                songs += SongItem(
                    id = id,
                    title = "${a.title} (Intro)",
                    artist = a.artist,
                    album = a.title,
                    durationMs = 232_000L,
                    dominantColor = RiffColors.raised,
                    deckMesh = IntArray(36) { 0xFF1E1E28.toInt() },
                    lyrics = emptyList(),
                    artworkUrl = artUrl(a.seed),
                )
                metaMap[id] = LocalTrackMetadata(a.quality, a.lossless, a.year, 14)
                seenAlbumKeys += (a.title to a.artist)
                seenArtists += a.artist
            }
        }
        // Add extra albums up to exact 96 distinct (album, artist) pairs.
        var extraAlb = 1
        while (seenAlbumKeys.size < 96) {
            val id = "pc_%04d".format(nextIdx++)
            val albTitle = "Archive Volume %02d".format(extraAlb)
            val artName = "Studio Artist %03d".format(extraAlb)
            songs += SongItem(
                id = id,
                title = "Track %04d".format(nextIdx),
                artist = artName,
                album = albTitle,
                durationMs = 210_000L,
                dominantColor = RiffColors.raised,
                deckMesh = IntArray(36) { 0xFF1E1E28.toInt() },
                lyrics = emptyList(),
                artworkUrl = artUrl(10 + (extraAlb % 40)),
            )
            metaMap[id] = LocalTrackMetadata("FLAC 16/44", true, 2023, 3)
            seenAlbumKeys += (albTitle to artName)
            seenArtists += artName
            extraAlb++
        }
        // Add single tracks (blank album) to reach exact 212 distinct artists without adding albums.
        var extraArt = 1
        while (seenArtists.size < 212) {
            val id = "pc_%04d".format(nextIdx++)
            val artName = "Independent Artist %03d".format(extraArt++)
            songs += SongItem(
                id = id,
                title = "Single %04d".format(nextIdx),
                artist = artName,
                album = "",
                durationMs = 198_000L,
                dominantColor = RiffColors.raised,
                deckMesh = IntArray(36) { 0xFF1E1E28.toInt() },
                lyrics = emptyList(),
                artworkUrl = artUrl(20 + (extraArt % 40)),
            )
            metaMap[id] = LocalTrackMetadata("MP3 320", false, 2022, 2)
            seenArtists += artName
        }
        // Pad remaining songs under existing album/artist to exact 1,284 songs.
        val padAlbum = leadAlbums.first()
        while (songs.size < 1284) {
            val id = "pc_%04d".format(nextIdx++)
            songs += SongItem(
                id = id,
                title = "Session %04d".format(nextIdx),
                artist = padAlbum.artist,
                album = padAlbum.title,
                durationMs = 205_000L,
                dominantColor = RiffColors.raised,
                deckMesh = IntArray(36) { 0xFF1E1E28.toInt() },
                lyrics = emptyList(),
                artworkUrl = artUrl(padAlbum.seed),
            )
            metaMap[id] = LocalTrackMetadata("FLAC 24/96", true, 2021, 1)
        }

        val localPlaylists = List(4) { idx ->
            PlaylistItem("pl_pc_$idx", "Local Mix ${idx + 1}", "Playlist on this PC", RiffColors.raised, songs.drop(idx * 5).take(5))
        }
        val catalog = DesktopCatalog(all = songs, playlists = localPlaylists)

        val gb = 1024L * 1024L * 1024L
        val folders = listOf(
            WatchedFolderInfo("f1", "D:\\Music", songCount = 1102, sizeBytes = (31.2 * gb).toLong(), state = WatchedFolderState.Watching),
            WatchedFolderInfo("f2", "E:\\FLAC Rips", songCount = 182, sizeBytes = (4.3 * gb).toLong(), state = WatchedFolderState.Scanning, scannedFiles = 412, totalFiles = 640, newFound = 182),
            WatchedFolderInfo("f3", "F:\\Old Laptop", songCount = 0, sizeBytes = (3.1 * gb).toLong(), state = WatchedFolderState.Unavailable),
        )

        val snapshot = base.copy(
            currentRoute = WorkspaceRoute.ThisPc,
            navigationEntry = NavEntry(WorkspaceRoute.ThisPc, RouteArgs(origin = RailSection.Library), "nav-this-pc"),
            navigationKeys = setOf("nav-this-pc"),
            canNavigateBack = true,
            currentTrack = base.currentTrack.copy(id = playingId),
            watchedFolders = folders,
            localTrackMetadata = metaMap,
        )
        return snapshot to catalog
    }

    fun thisPcEmptyFixture(host: DesktopHost): Pair<HostSnapshot, DesktopCatalog> {
        val base = homeSnapshot(host)
        val snapshot = base.copy(
            currentRoute = WorkspaceRoute.ThisPc,
            navigationEntry = NavEntry(WorkspaceRoute.ThisPc, RouteArgs(origin = RailSection.Library), "nav-this-pc-empty"),
            navigationKeys = setOf("nav-this-pc-empty"),
            canNavigateBack = true,
            watchedFolders = emptyList(),
            localTrackMetadata = emptyMap(),
        )
        return snapshot to DesktopCatalog(emptyList(), emptyList(), emptyList())
    }

    /** Track 4 (T4.3): Downloads (`13-downloads-songs`, `albums`, `menu`, `undo`, `empty`). */
    fun downloadsFixture(host: DesktopHost, undoSlowLane: Boolean = false): Pair<HostSnapshot, DownloadsExtraState> {
        val base = homeSnapshot(host)
        val artRepo = host.artworkRepository
        val artCache = HashMap<Int, String>()
        fun artUrl(seed: Int): String = artCache.getOrPut(seed) { cover(artRepo, seed).first }

        val mb = 1_048_576L
        fun song(id: String, title: String, artist: String, album: String, seed: Int, durationMs: Long = 228_000L) = SongItem(
            id = id,
            title = title,
            artist = artist,
            album = album,
            durationMs = durationMs,
            dominantColor = RiffColors.raised,
            deckMesh = IntArray(36) { 0xFF0F2A2A.toInt() },
            lyrics = emptyList(),
            artworkUrl = artUrl(seed),
            scope = Scopes.GUEST,
        )

        val movingSpecs = listOf(
            Triple(song("dl_m0", "Lantern Season", "Mina Sol", "", 210), DownloadJob(Scopes.GUEST, "dl_m0", DownloadState.Transferring, 3_100_000L, 5_000_000L, updatedMs = 1_765_000_000_000L), "3.1 of 5.0 MB \u00b7 8 s"),
            Triple(song("dl_m1", "Undertow", "Low Orbit", "", 213), DownloadJob(Scopes.GUEST, "dl_m1", DownloadState.Transferring, 930_000L, 6_200_000L, updatedMs = 1_765_000_000_000L), "0.9 of 6.2 MB \u00b7 20 s"),
            Triple(song("dl_m2", "Signal Fires", "The Quiet Ports", "", 225), DownloadJob(Scopes.GUEST, "dl_m2", DownloadState.Paused, 2_420_000L, 4_400_000L, updatedMs = 1_765_000_000_000L), "2.4 of 4.4 MB"),
            Triple(song("dl_m3", "Copper Rain", "Rue Akari", "", 224), DownloadJob(Scopes.GUEST, "dl_m3", DownloadState.Failed, 1_050_000L, 5_000_000L, errorCode = "The connection dropped", updatedMs = 1_765_000_000_000L), "The connection dropped"),
        )

        data class ReadySpec(val id: String, val title: String, val artist: String, val album: String, val seed: Int, val sizeMb: Double, val dateLabel: String)
        val readySpecs = listOf(
            ReadySpec("dl_r0", "Glass Harbour", "Nova Ferreira", "Coastline", 20, 8.9, "Today"),
            ReadySpec("dl_r1", "Neon on Wet Glass", "Juno Vale", "After Hours, Again", 44, 7.7, "Today"),
            ReadySpec("dl_r2", "Overpass Lights", "Kaito Mendes", "Blue Hour Tapes", 8, 9.4, "Yesterday"),
            ReadySpec("dl_r3", "Slow Lane", "Orrin Gale", "Velvet Engine", 62, 9.1, "Yesterday"),
            ReadySpec("dl_r4", "Static Bloom", "Halden", "Static Bloom", 17, 9.9, "Thursday"),
            ReadySpec("dl_r5", "Service Station, 2 a.m.", "Tamsin Rowe", "Little Fires", 33, 7.2, "Thursday"),
            ReadySpec("dl_r6", "Paper Moons", "The Lantern Club", "Paper Moons", 25, 8.6, "2 Dec"),
            ReadySpec("dl_r7", "Exit 14", "Wren Atlas", "Overgrown", 71, 6.6, "2 Dec"),
            ReadySpec("dl_r8", "Lanterns Out", "Nova Ferreira", "Coastline", 20, 8.2, "28 Nov"),
            ReadySpec("dl_r9", "Night Bus Home", "Mira Okafor", "Low Tide Radio", 12, 9.6, "28 Nov"),
        )

        val rows = buildList {
            movingSpecs.forEach { (s, j, _) -> add(DesktopDownloadItem(j, s)) }
            readySpecs.forEachIndexed { i, r ->
                val s = song(r.id, r.title, r.artist, r.album, r.seed)
                val bytes = (r.sizeMb * mb).toLong()
                val job = DownloadJob(Scopes.GUEST, r.id, DownloadState.Complete, bytes, bytes, updatedMs = 1_765_000_000_000L - i * 3_600_000L)
                add(DesktopDownloadItem(job, s))
            }
        }

        val coverGridSeeds = listOf(20, 44, 8, 62, 17, 33, 25, 71, 12)
        val coverGridSongs = coverGridSeeds.mapIndexed { idx, seed ->
            song("dl_grid_$idx", "Cover $idx", "", "", seed)
        }

        val collections = listOf(
            DownloadedCollectionCard("alb_coastline", DownloadsKind.Albums, "Coastline", "Nova Ferreira \u00b7 12 songs", song("alb_c0", "Coastline", "Nova Ferreira", "Coastline", 20), progressFraction = null),
            DownloadedCollectionCard("alb_little", DownloadsKind.Albums, "Little Fires", "Tamsin Rowe \u00b7 7 of 10 here", song("alb_c1", "Little Fires", "Tamsin Rowe", "Little Fires", 33), progressFraction = 0.70f),
            DownloadedCollectionCard("alb_blue", DownloadsKind.Albums, "Blue Hour Tapes", "Kaito Mendes \u00b7 9 songs", song("alb_c2", "Blue Hour Tapes", "Kaito Mendes", "Blue Hour Tapes", 8), progressFraction = null),
            DownloadedCollectionCard("pl_late", DownloadsKind.Playlists, "Late Night Drive", "You \u00b7 48 songs", song("pl_c0", "Late Night Drive", "You", "", 41), progressFraction = null),
            DownloadedCollectionCard("pl_rainy", DownloadsKind.Playlists, "Rainy Commute", "You \u00b7 31 of 36 here", song("pl_c1", "Rainy Commute", "You", "", 58), progressFraction = 0.86f),
        )

        val extra = DownloadsExtraState(
            playingTrackId = "dl_r0",
            arrivingSummary = "4 songs \u00b7 about 30 s on Wi-Fi",
            arrivingDetailsByTrackId = movingSpecs.associate { (s, _, detail) -> s.id to detail },
            downloadedDateByTrackId = readySpecs.associate { it.id to it.dateLabel },
            collections = collections,
            kindCounts = mapOf(
                DownloadsKind.Songs to 27,
                DownloadsKind.Albums to 3,
                DownloadsKind.Playlists to 2,
                DownloadsKind.Episodes to 1,
            ),
            summaryLine1 = "27 songs \u00b7 3 albums \u00b7 2 playlists \u00b7 1 episode",
            summaryLine2 = "1 h 44 min \u00b7 233 MB",
            coverGridSongs = coverGridSongs,
            driveFreeText = "41.2 GB free",
            driveUsedFraction = 0.28f,
            undoRemovedTitle = if (undoSlowLane) "Slow Lane" else null,
        )

        val snapshot = base.copy(
            currentRoute = WorkspaceRoute.Downloads,
            navigationEntry = NavEntry(WorkspaceRoute.Downloads, RouteArgs(origin = RailSection.Library), "nav-downloads"),
            navigationKeys = setOf("nav-downloads"),
            canNavigateBack = true,
            currentTrack = base.currentTrack.copy(id = "dl_r0"),
            downloads = rows,
            pendingDownloadRemoval = if (undoSlowLane) (Scopes.GUEST to "dl_r3") else null,
            downloadFolder = "D:\\Music\\Riff",
        )
        return snapshot to extra
    }

    fun downloadsEmptyFixture(host: DesktopHost): Pair<HostSnapshot, DownloadsExtraState> {
        val base = homeSnapshot(host)
        val extra = DownloadsExtraState(
            driveFreeText = "41.2 GB free",
            driveUsedFraction = 0.27f,
        )
        val snapshot = base.copy(
            currentRoute = WorkspaceRoute.Downloads,
            navigationEntry = NavEntry(WorkspaceRoute.Downloads, RouteArgs(origin = RailSection.Library), "nav-downloads-empty"),
            navigationKeys = setOf("nav-downloads-empty"),
            canNavigateBack = true,
            downloads = emptyList(),
            pendingDownloadRemoval = null,
            downloadFolder = "D:\\Music\\Riff",
        )
        return snapshot to extra
    }

    /** Track 4 (T4.4): History (`15-history-list`, `15-history-pc`, `15-history-search`, `15-history-clear`). */
    fun historyFixture(
        host: DesktopHost,
        tab: HistoryScopeTab = HistoryScopeTab.YouTubeMusic,
        query: String = "",
        clearOpen: Boolean = false,
    ): Pair<HostSnapshot, HistoryFixtureData> {
        val base = homeSnapshot(host)
        val artRepo = host.artworkRepository
        val artCache = HashMap<Int, String>()
        fun artUrl(seed: Int): String = artCache.getOrPut(seed) { cover(artRepo, seed).first }

        fun song(id: String, title: String, artist: String, album: String, seed: Int, durationMs: Long) = SongItem(
            id = id,
            title = title,
            artist = artist,
            album = album,
            durationMs = durationMs,
            dominantColor = RiffColors.raised,
            deckMesh = IntArray(36) { 0xFF1E1E28.toInt() },
            lyrics = emptyList(),
            artworkUrl = artUrl(seed),
            scope = Scopes.GUEST,
        )

        val todayDate = java.time.LocalDate.of(2026, 12, 7)

        data class DaySpec(val label: String, val time: String, val pct: Int, val seed: Int?)
        val ytDaySpecs = listOf(
            DaySpec("Today", "2 h 10", 86, 20),
            DaySpec("Sun 6", "3 h 32", 100, 210),
            DaySpec("Sat 5", "1 h 48", 72, 44),
            DaySpec("Fri 4", "54 m", 38, 8),
            DaySpec("Thu 3", "2 h 04", 82, 213),
            DaySpec("Wed 2", "1 h 12", 50, 62),
            DaySpec("Tue 1", "38 m", 28, 25),
            DaySpec("Mon 30", "1 h 26", 60, 17),
            DaySpec("Sun 29", "2 h 50", 96, 224),
            DaySpec("Sat 28", "1 h 05", 46, 33),
            DaySpec("Fri 27", "24 m", 18, 71),
            DaySpec("Thu 26", "1 h 40", 68, 12),
            DaySpec("Wed 25", "46 m", 34, 230),
            DaySpec("Tue 24", "1 h 18", 56, 8),
        )
        val pcDaySpecs = listOf(
            DaySpec("Today", "22 m", 10, 30),
            DaySpec("Sun 6", "1 h 05", 50, 12),
            DaySpec("Sat 5", "", 0, null),
            DaySpec("Fri 4", "8 m", 5, 8),
            DaySpec("Thu 3", "40 m", 30, 230),
            DaySpec("Wed 2", "", 0, null),
            DaySpec("Tue 1", "15 m", 12, 17),
            DaySpec("Mon 30", "", 0, null),
            DaySpec("Sun 29", "34 m", 26, 20),
            DaySpec("Sat 28", "", 0, null),
            DaySpec("Fri 27", "1 h 30", 72, 224),
            DaySpec("Thu 26", "12 m", 9, 62),
            DaySpec("Wed 25", "", 0, null),
            DaySpec("Tue 24", "5 m", 4, 44),
        )

        fun toDays(specs: List<DaySpec>, prefix: String) = specs.mapIndexed { i, d ->
            HistoryDaySummary(
                date = todayDate.minusDays(i.toLong()),
                label = d.label,
                timeLabel = d.time,
                barFraction = d.pct / 100f,
                topSong = d.seed?.let { song("${prefix}_d$i", d.label, "", "", it, 180_000L) },
            )
        }

        val ytToday = listOf(
            HistoryEntryRow("yt_0", song("h_0", "Glass Harbour", "Nova Ferreira", "Coastline", 20, 228_000L), "14:32", 1, HistoryOriginKind.Album, "Album \u00b7 Coastline"),
            HistoryEntryRow("yt_1", song("h_1", "Lanterns Out", "Nova Ferreira", "Coastline", 20, 213_000L), "14:28", 1, HistoryOriginKind.Album, "Album \u00b7 Coastline"),
            HistoryEntryRow("yt_2", song("h_2", "Run the Static", "Kito Mae", "", 211, 221_000L), "14:10", 3, HistoryOriginKind.Radio, "Radio \u00b7 Kito Mae"),
            HistoryEntryRow("yt_3", song("h_3", "Neon on Wet Glass", "Juno Vale", "After Hours, Again", 44, 202_000L), "13:55", 1, HistoryOriginKind.Playlist, "Playlist \u00b7 Late Night Drive"),
            HistoryEntryRow("yt_4", song("h_4", "Overpass Lights", "Kaito Mendes", "Blue Hour Tapes", 8, 245_000L), "13:51", 1, HistoryOriginKind.Automix, "Automix \u00b7 Late Night Drive"),
            HistoryEntryRow("yt_5", song("h_5", "Fever Garden", "Rue Akari", "", 212, 185_000L), "11:02", 1, HistoryOriginKind.Search, "Search"),
        )
        val ytSunday = listOf(
            HistoryEntryRow("yt_6", song("h_6", "Lantern Season", "Mina Sol", "", 210, 252_000L), "23:40", 1, HistoryOriginKind.Radio, "Radio \u00b7 Lantern Season"),
            HistoryEntryRow("yt_7", song("h_7", "Velvet Engine", "Dax Okoro", "", 215, 238_000L), "23:36", 1, HistoryOriginKind.Radio, "Radio \u00b7 Lantern Season"),
            HistoryEntryRow("yt_8", song("h_8", "Second Sun", "Teo Varga", "", 217, 209_000L), "23:31", 1, HistoryOriginKind.Phone, "Moved from your phone"),
        )
        val ytGroups = listOf(
            HistoryDayGroup(todayDate, "Today", "Monday 7 December \u00b7 38 plays \u00b7 2 h 10 m", "Monday 7 December", ytToday),
            HistoryDayGroup(todayDate.minusDays(1), "Yesterday", "Sunday 6 December \u00b7 61 plays \u00b7 3 h 32 m", "Sunday 6 December", ytSunday),
        )

        val pcToday = listOf(
            HistoryEntryRow("pc_0", song("hp_0", "After the Ferry", "Kaito Mendes", "Blue Hour Tapes", 8, 252_000L), "09:40", 1, HistoryOriginKind.Pc, "D:\\Music \u00b7 Blue Hour Tapes"),
            HistoryEntryRow("pc_1", song("hp_1", "Breakwater Hymn", "Nova Ferreira", "Coastline", 20, 302_000L), "09:36", 1, HistoryOriginKind.Pc, "D:\\Music \u00b7 Coastline"),
            HistoryEntryRow("pc_2", song("hp_2", "Copper Mile", "Dax Okoro", "Copper Mile", 230, 380_000L), "09:30", 2, HistoryOriginKind.Pc, "E:\\FLAC Rips \u00b7 Copper Mile"),
        )
        val pcSunday = listOf(
            HistoryEntryRow("pc_3", song("hp_3", "Static Bloom", "Halden", "Static Bloom", 17, 258_000L), "22:18", 1, HistoryOriginKind.Pc, "D:\\Music \u00b7 Static Bloom"),
            HistoryEntryRow("pc_4", song("hp_4", "Low Tide Letters", "Wren Halloway", "Low Tide Radio", 12, 281_000L), "22:14", 1, HistoryOriginKind.Pc, "D:\\Music \u00b7 Low Tide Radio"),
        )
        val pcGroups = listOf(
            HistoryDayGroup(todayDate, "Today", "Monday 7 December \u00b7 4 plays \u00b7 22 m", "Monday 7 December", pcToday),
            HistoryDayGroup(todayDate.minusDays(1), "Yesterday", "Sunday 6 December \u00b7 14 plays \u00b7 1 h 05 m", "Sunday 6 December", pcSunday),
        )

        val searchThu = listOf(
            HistoryEntryRow("hs_3", song("h_9", "Paper Lanterns", "Mina Sol", "Paper Lanterns", 210, 237_000L), "21:12", 1, HistoryOriginKind.Album, "Album \u00b7 Paper Lanterns"),
        )
        val searchGroups = listOf(
            HistoryDayGroup(todayDate, "Today", "", "Monday 7 December", listOf(ytToday[1])),
            HistoryDayGroup(todayDate.minusDays(1), "Yesterday", "", "Sunday 6 December", listOf(ytSunday[0], ytSunday[1])),
            HistoryDayGroup(todayDate.minusDays(4), "Thursday", "", "3 December", searchThu),
        )

        val hoveredKey = when {
            query.isNotEmpty() -> "yt_6"
            tab == HistoryScopeTab.YouTubeMusic && !clearOpen -> "yt_2"
            else -> null
        }

        val fixture = HistoryFixtureData(
            initialTab = tab,
            initialQuery = query,
            initialClearOpen = clearOpen,
            hoveredRowKey = hoveredKey,
            ytTotalPlays = 2418,
            pcTotalPlays = 84,
            ytDays = toDays(ytDaySpecs, "yt"),
            pcDays = toDays(pcDaySpecs, "pc"),
            ytGroups = ytGroups,
            pcGroups = pcGroups,
            searchGroups = searchGroups,
            searchHitCount = 4,
            hasOlder = true,
        )

        val snapshot = base.copy(
            currentRoute = WorkspaceRoute.History,
            navigationEntry = NavEntry(WorkspaceRoute.History, RouteArgs(origin = RailSection.Library), "nav-history"),
            navigationKeys = setOf("nav-history"),
            canNavigateBack = true,
        )
        return snapshot to fixture
    }

    /** Track 5 (T5.1): Album (`06-album-top`, `06-album-scroll`, `06-album-menu`). */
    fun albumFixture(
        host: DesktopHost,
        hoveredRowIndex: Int? = null,
    ): Triple<HostSnapshot, DesktopCatalog, CollectionGalleryOverride> {
        val base = homeSnapshot(host)
        val artRepo = host.artworkRepository
        val artCache = HashMap<Int, String>()
        fun artUrl(seed: Int): String = artCache.getOrPut(seed) { cover(artRepo, seed).first }

        fun song(ytId: String, title: String, artist: String, album: String, seed: Int, durationMs: Long) = SongItem(
            id = "youtube:$ytId",
            title = title,
            artist = artist,
            album = album,
            durationMs = durationMs,
            dominantColor = Color(0xFF3A2610),
            deckMesh = IntArray(36) { 0xFF3A2610.toInt() },
            lyrics = emptyList(),
            artworkUrl = artUrl(seed),
            scope = Scopes.GUEST,
        )

        data class TrackSpec(val ytId: String, val title: String, val plays: String, val durationMs: Long, val liked: Boolean = false)
        val trackSpecs = listOf(
            TrackSpec("albCoast001", "Tidewater", "1.2M plays", 221_000L, liked = true),
            TrackSpec("albCoast002", "Glass Harbour", "3.4M plays", 228_000L, liked = true),
            TrackSpec("albCoast003", "Salt in the Lamp", "604K plays", 242_000L),
            TrackSpec("albCoast004", "Breakwater Hymn", "412K plays", 195_000L),
            TrackSpec("albCoast005", "Northern Ferry", "288K plays", 267_000L),
            TrackSpec("albCoast006", "Lanterns Out", "1.9M plays", 213_000L, liked = true),
            TrackSpec("albCoast007", "Paper Gulls", "196K plays", 178_000L),
            TrackSpec("albCoast008", "Driftwood Choir", "240K plays", 251_000L),
            TrackSpec("albCoast009", "Undertow (Interlude)", "98K plays", 84_000L),
            TrackSpec("albCoast010", "The Long Pier", "530K plays", 306_000L),
            TrackSpec("albCoast011", "Coastline", "2.1M plays", 279_000L),
        )
        val tracks = trackSpecs.map { t -> song(t.ytId, t.title, "Nova Ferreira", "Coastline", 20, t.durationMs) }
        val playCounts = trackSpecs.associate { it.ytId to it.plays }
        val likedIds = trackSpecs.filter { it.liked }.map { "youtube:${it.ytId}" }.toSet()

        fun tile(key: String, title: String, sub: String, seed: Int) = LibraryTile(
            key = key,
            title = title,
            detail = sub,
            artwork = song("tile${key.takeLast(7).padStart(7, '0')}", title, "Nova Ferreira", title, seed, 200_000L),
        )
        val moreBy = listOf(
            tile("m0", "Low Lights", "Album \u00b7 2023", 31),
            tile("m1", "Ferry Songs", "EP \u00b7 2022", 32),
            tile("m2", "Winter Signal", "Single \u00b7 2024", 33),
            tile("m3", "First Tide", "Album \u00b7 2021", 34),
        )
        val otherVersions = listOf(
            tile("v0", "Coastline (Deluxe)", "Album \u00b7 2025", 20),
            tile("v1", "Coastline (Live at the Loft)", "Album \u00b7 2025", 21),
        )

        val model = CollectionPageModel(
            kind = "album",
            title = "Coastline",
            subtitle = "Nova Ferreira",
            tracks = tracks,
            description = "Recorded over one winter in a harbour town's old net loft, Coastline is Nova Ferreira's third album: eleven songs about leaving and the people who keep the lights on for you, built from tape loops, upright piano and a choir of friends.",
            color = Color(0xFF3A2610),
            count = tracks.size.toLong(),
            ownPlaylist = false,
            artwork = tracks.first(),
            moreTitle = "More by Nova Ferreira",
            more = moreBy,
            year = "2025",
            releaseFooter = "14 March 2025\n11 songs, 42 minutes \u00b7 \u2117 2025 Harbourlight Records",
            otherVersions = otherVersions,
            onSeeAllMore = {},
            likedTrackIds = likedIds,
            toneOverride = Color(0xFF3A2610),
            playingTrackIdOverride = "youtube:albCoast002",
            showDescriptionMoreLink = true,
            summaryLine1Override = "Album \u00b7 2025",
            summaryLine2Override = "11 songs \u00b7 42 min",
        )

        val catalog = DesktopCatalog(all = tracks, searchResults = tracks, playlists = emptyList())
        val albumId = catalog.albums.firstOrNull()?.id ?: "Coastline"
        val snapshot = base.copy(
            currentRoute = WorkspaceRoute.AlbumDetail,
            navigationEntry = NavEntry(WorkspaceRoute.AlbumDetail, RouteArgs(albumId = albumId, origin = RailSection.Library), "nav-album"),
            navigationKeys = setOf("nav-album"),
            canNavigateBack = true,
        )
        return Triple(snapshot, catalog, CollectionGalleryOverride(model, playCounts, hoveredRowIndex))
    }

    /** Track 5 (T5.2): Playlist (`07-playlist-top`, `07-playlist-sort`, `07-playlist-menu`). */
    fun playlistFixture(host: DesktopHost): Triple<HostSnapshot, DesktopCatalog, CollectionGalleryOverride> {
        val base = homeSnapshot(host)
        val artRepo = host.artworkRepository
        val artCache = HashMap<Int, String>()
        fun artUrl(seed: Int): String = artCache.getOrPut(seed) { cover(artRepo, seed).first }

        fun song(ytId: String, title: String, artist: String, album: String, seed: Int, durationMs: Long) = SongItem(
            id = "youtube:$ytId",
            title = title,
            artist = artist,
            album = album,
            durationMs = durationMs,
            dominantColor = Color(0xFF1B2140),
            deckMesh = IntArray(36) { 0xFF1B2140.toInt() },
            lyrics = emptyList(),
            artworkUrl = artUrl(seed),
            scope = Scopes.LOCAL,
        )

        data class RowSpec(val ytId: String, val title: String, val artist: String, val plays: String, val album: String, val added: String, val durationMs: Long, val seed: Int)
        val specs = listOf(
            RowSpec("plTrack0001", "Glass Harbour", "Nova Ferreira", "3.4M plays", "Coastline", "2 days ago", 228_000L, 20),
            RowSpec("plTrack0002", "Neon on Wet Glass", "Juno Vale", "880K plays", "After Hours, Again", "2 days ago", 202_000L, 44),
            RowSpec("plTrack0003", "Overpass Lights", "Kaito Mendes", "1.1M plays", "Blue Hour Tapes", "1 week ago", 245_000L, 8),
            RowSpec("plTrack0004", "Slow Lane", "Orrin Gale", "402K plays", "Velvet Engine", "1 week ago", 237_000L, 62),
            RowSpec("plTrack0005", "Static Bloom", "Halden", "2.6M plays", "Static Bloom", "3 weeks ago", 258_000L, 17),
            RowSpec("plTrack0006", "Service Station, 2 a.m.", "Tamsin Rowe", "155K plays", "Little Fires", "3 weeks ago", 189_000L, 33),
            RowSpec("plTrack0007", "Paper Moons", "The Lantern Club", "3.0M plays", "Paper Moons", "1 month ago", 224_000L, 25),
            RowSpec("plTrack0008", "Exit 14", "Wren Atlas", "96K plays", "Overgrown", "1 month ago", 171_000L, 71),
            RowSpec("plTrack0009", "Lanterns Out", "Nova Ferreira", "1.9M plays", "Coastline", "2 months ago", 213_000L, 20),
            RowSpec("plTrack0010", "Night Bus Home", "Mira Okafor", "730K plays", "Low Tide Radio", "2 months ago", 280_000L, 12),
            RowSpec("plTrack0011", "Soft Machines", "Ida Brennan", "211K plays", "Soft Machines", "3 months ago", 196_000L, 53),
        )
        val tracks = specs.map { s -> song(s.ytId, s.title, s.artist, s.album, s.seed, s.durationMs) }
        val playCounts = specs.associate { it.ytId to it.plays }
        val addedLabels = specs.associate { "youtube:${it.ytId}" to it.added }
        val mosaic = listOf(20, 41, 7, 58).mapIndexed { i, seed -> song("plMosaic00$i", "Mosaic $i", "", "", seed, 180_000L) }

        val model = CollectionPageModel(
            kind = "playlist",
            title = "Late Night Drive",
            subtitle = "You",
            tracks = tracks,
            description = "For the long way home: songs that sound like streetlights.",
            color = Color(0xFF1B2140),
            count = 48L,
            ownPlaylist = true,
            playlistId = "pl_late_night_drive",
            year = "2025",
            privacyLabel = "Private",
            addedLabelsByTrackId = addedLabels,
            hasVotes = false,
            mosaicCovers = mosaic,
            toneOverride = Color(0xFF1B2140),
            playingTrackIdOverride = "youtube:plTrack0001",
            summaryLine1Override = "Playlist \u00b7 Private \u00b7 2025",
            summaryLine2Override = "48 songs \u00b7 3 h 12 min",
        )

        val playlistItem = PlaylistItem("pl_late_night_drive", "Late Night Drive", model.description, Color(0xFF1B2140), tracks)
        val catalog = DesktopCatalog(all = tracks, searchResults = tracks, playlists = listOf(playlistItem))
        val snapshot = base.copy(
            currentRoute = WorkspaceRoute.PlaylistDetail,
            navigationEntry = NavEntry(WorkspaceRoute.PlaylistDetail, RouteArgs(playlistId = playlistItem.id, origin = RailSection.Library), "nav-playlist"),
            navigationKeys = setOf("nav-playlist"),
            canNavigateBack = true,
        )
        return Triple(snapshot, catalog, CollectionGalleryOverride(model, playCounts))
    }

    /** Track 5 (T5.3): See all fixtures (`18-see-all-albums`, `songs`, `videos`, `artist`). */
    fun seeAllAlbumsFixture(host: DesktopHost): Pair<HostSnapshot, SeeAllScreenState> {
        val base = homeSnapshot(host)
        val artRepo = host.artworkRepository
        val specs = listOf(
            Triple("Blue Hour Tapes", "Album \u00b7 Kaito Mendes", 8),
            Triple("Coastline", "Album \u00b7 Nova Ferreira", 20),
            Triple("After Hours, Again", "Album \u00b7 Juno Vale", 44),
            Triple("Little Fires", "Album \u00b7 Tamsin Rowe", 33),
            Triple("Low Tide Radio", "Album \u00b7 Mira Okafor", 12),
            Triple("Overgrown", "Album \u00b7 Wren Atlas", 71),
            Triple("Paper Moons", "Single \u00b7 The Lantern Club", 25),
            Triple("Static Bloom", "Album \u00b7 Halden", 17),
            Triple("Velvet Engine", "Album \u00b7 Orrin Gale", 62),
            Triple("Harbour Songs", "Album \u00b7 The Quiet Ports", 225),
            Triple("Fever Garden", "Album \u00b7 Rue Akari", 224),
            Triple("Undertow", "EP \u00b7 Low Orbit", 213),
            Triple("Paper Lanterns", "Album \u00b7 Mina Sol", 210),
            Triple("Night Signals", "Album \u00b7 Kito Mae", 211),
            Triple("Ivory Hours", "Album \u00b7 Lune Park", 52),
            Triple("Copper Mile", "Album \u00b7 Dax Okoro", 230),
            Triple("Second Sun", "EP \u00b7 Teo Varga", 217),
            Triple("Soft Machines", "Album \u00b7 Ida Brennan", 53),
            Triple("Moth & Mooring", "Album \u00b7 Isla Varga", 219),
            Triple("Glass Hours", "Single \u00b7 Corner Caf\u00e9", 231),
            Triple("Signal Fires", "Album \u00b7 The Quiet Ports", 232),
        )
        val entries = specs.mapIndexed { i, (title, sub, seed) ->
            val url = cover(artRepo, seed).first
            SeeAllEntry(
                id = "seeall-alb-$i",
                title = title,
                subtitle = sub,
                artworkUrl = url,
                card = ProviderHomeCard(title = title, subtitle = sub, browseId = "MPREb_seeall_$i", artworkUrl = url, kind = CatalogKind.Album),
            )
        }
        val state = SeeAllScreenState(
            title = "Albums for you",
            source = "Home",
            kind = SeeAllKind.Albums,
            items = entries,
            totalCount = 42,
            hasMore = true,
            loadingMore = true,
            account = base.accountState,
            accountName = "L",
            hoveredIndex = 2,
        )
        val snap = base.copy(
            currentRoute = WorkspaceRoute.SeeAll,
            navigationEntry = NavEntry(WorkspaceRoute.SeeAll, RouteArgs(shelfTitle = state.title, shelfSource = "Home", shelfKind = "albums", origin = RailSection.Home), "nav-seeall-albums"),
            navigationKeys = setOf("nav-seeall-albums"),
            canNavigateBack = true,
        )
        return snap to state
    }

    fun seeAllSongsFixture(host: DesktopHost): Pair<HostSnapshot, SeeAllScreenState> {
        val base = homeSnapshot(host)
        val artRepo = host.artworkRepository
        data class Spec(val title: String, val artist: String, val album: String, val dur: String, val ms: Long, val seed: Int)
        val specs = listOf(
            Spec("Glass Harbour", "Nova Ferreira", "Coastline", "3:48", 228_000L, 20),
            Spec("Neon on Wet Glass", "Juno Vale", "After Hours, Again", "3:22", 202_000L, 44),
            Spec("Overpass Lights", "Kaito Mendes", "Blue Hour Tapes", "4:05", 245_000L, 8),
            Spec("Slow Lane", "Orrin Gale", "Velvet Engine", "3:57", 237_000L, 62),
            Spec("Static Bloom", "Halden", "Static Bloom", "4:18", 258_000L, 17),
            Spec("Service Station, 2 a.m.", "Tamsin Rowe", "Little Fires", "3:09", 189_000L, 33),
            Spec("Paper Moons", "The Lantern Club", "Paper Moons", "3:44", 224_000L, 25),
            Spec("Exit 14", "Wren Atlas", "Overgrown", "2:51", 171_000L, 71),
            Spec("Lanterns Out", "Nova Ferreira", "Coastline", "3:33", 213_000L, 20),
            Spec("Night Bus Home", "Mira Okafor", "Low Tide Radio", "4:40", 280_000L, 12),
            Spec("Soft Machines", "Ida Brennan", "Soft Machines", "3:16", 196_000L, 53),
            Spec("Run the Static", "Kito Mae", "Night Signals", "3:41", 221_000L, 211),
            Spec("Lantern Season", "Mina Sol", "Paper Lanterns", "4:12", 252_000L, 210),
            Spec("Fever Garden", "Rue Akari", "Fever Garden", "3:05", 185_000L, 212),
            Spec("Undertow", "Low Orbit", "Undertow", "3:52", 232_000L, 213),
            Spec("Velvet Engine", "Dax Okoro", "Copper Mile", "3:58", 238_000L, 215),
            Spec("Second Sun", "Teo Varga", "Second Sun", "3:29", 209_000L, 217),
            Spec("Apricot", "Lune Park", "Ivory Hours", "3:16", 196_000L, 218),
            Spec("Moth & Mooring", "Isla Varga", "Moth & Mooring", "4:02", 242_000L, 219),
            Spec("Signal Fires", "The Quiet Ports", "Harbour Songs", "3:37", 217_000L, 225),
            Spec("Copper Rain", "Rue Akari", "Fever Garden", "3:12", 192_000L, 224),
            Spec("Low Tide Letters", "Wren Halloway", "Low Tide Radio", "4:41", 281_000L, 12),
        )
        val entries = specs.mapIndexed { i, s ->
            val url = cover(artRepo, s.seed).first
            val song = SongItem("youtube:seeallSong$i", s.title, s.artist, s.album, s.ms, RiffColors.raised, IntArray(36), emptyList(), artworkUrl = url)
            SeeAllEntry(
                id = "seeall-song-$i",
                title = s.title,
                subtitle = s.artist,
                album = s.album,
                durationLabel = s.dur,
                durationMs = s.ms,
                artworkUrl = url,
                song = song,
            )
        }
        val state = SeeAllScreenState(
            title = "Listen again",
            source = "Home",
            kind = SeeAllKind.Songs,
            items = entries,
            totalCount = 50,
            totalDurationText = "3 h 12 min",
            account = base.accountState,
            accountName = "L",
            hoveredIndex = 4,
        )
        val snap = base.copy(
            currentRoute = WorkspaceRoute.SeeAll,
            navigationEntry = NavEntry(WorkspaceRoute.SeeAll, RouteArgs(shelfTitle = state.title, shelfSource = "Home", shelfKind = "songs", origin = RailSection.Home), "nav-seeall-songs"),
            navigationKeys = setOf("nav-seeall-songs"),
            canNavigateBack = true,
        )
        return snap to state
    }

    fun seeAllVideosFixture(host: DesktopHost): Pair<HostSnapshot, SeeAllScreenState> {
        val base = homeSnapshot(host)
        val artRepo = host.artworkRepository
        val specs = listOf(
            Triple("Run the Static (Official Video)", "Kito Mae \u00b7 120M views", "3:41"),
            Triple("Lantern Season (Live at Harbour Hall)", "Mina Sol \u00b7 96M views", "4:12"),
            Triple("Fever Garden", "Rue Akari \u00b7 81M views", "3:05"),
            Triple("Velvet Engine (Official Video)", "Dax Okoro \u00b7 64M views", "3:58"),
            Triple("Undertow (Visualiser)", "Low Orbit \u00b7 41M views", "3:52"),
            Triple("Glass Harbour (Lyric Video)", "Nova Ferreira \u00b7 38M views", "3:48"),
            Triple("Second Sun (Acoustic)", "Teo Varga \u00b7 22M views", "3:29"),
            Triple("Paper Lanterns (Official Video)", "Ines Arca \u00b7 19M views", "3:31"),
            Triple("Moth & Mooring (Live)", "Isla Varga \u00b7 12M views", "4:40"),
            Triple("Apricot (Official Video)", "Lune Park \u00b7 9.4M views", "3:16"),
            Triple("Copper Rain (Performance Video)", "Rue Akari \u00b7 8.8M views", "3:12"),
            Triple("Signal Fires", "The Quiet Ports \u00b7 6.1M views", "3:37"),
            Triple("Static Bloom (Official Video)", "Halden \u00b7 5.5M views", "4:18"),
            Triple("Night Bus Home (Live)", "Mira Okafor \u00b7 4.2M views", "4:40"),
            Triple("Exit 14 (Visualiser)", "Wren Atlas \u00b7 2.9M views", "2:51"),
        )
        val entries = specs.mapIndexed { i, (title, sub, dur) ->
            val url = cover(artRepo, 240 + i).first
            val avUrl = cover(artRepo, 260 + i).first
            SeeAllEntry(
                id = "seeall-vid-$i",
                title = title,
                subtitle = sub,
                durationLabel = dur,
                artworkUrl = url,
                avatarUrl = avUrl,
                card = ProviderHomeCard(title = title, subtitle = sub, videoId = "vid_$i", artworkUrl = url, musicVideo = true),
            )
        }
        val state = SeeAllScreenState(
            title = "Music videos for you",
            source = "Home",
            kind = SeeAllKind.Videos,
            items = entries,
            totalCount = 30,
            account = base.accountState,
            accountName = "L",
            hoveredIndex = 1,
        )
        val snap = base.copy(
            currentRoute = WorkspaceRoute.SeeAll,
            navigationEntry = NavEntry(WorkspaceRoute.SeeAll, RouteArgs(shelfTitle = state.title, shelfSource = "Home", shelfKind = "videos", origin = RailSection.Home), "nav-seeall-videos"),
            navigationKeys = setOf("nav-seeall-videos"),
            canNavigateBack = true,
        )
        return snap to state
    }

    fun seeAllArtistFixture(host: DesktopHost): Pair<HostSnapshot, SeeAllScreenState> {
        val base = homeSnapshot(host)
        val artRepo = host.artworkRepository
        data class Rec(val title: String, val sub: String, val year: Int, val singleOrEp: Boolean, val seed: Int)
        val specs = listOf(
            Rec("Night Signals", "Album \u00b7 12 songs", 2026, false, 211),
            Rec("Run the Static", "Single", 2026, true, 214),
            Rec("Afterglow Radio", "EP \u00b7 5 songs", 2026, true, 216),
            Rec("Static Hearts", "Album \u00b7 14 songs", 2025, false, 222),
            Rec("Low Battery", "Single", 2025, true, 226),
            Rec("Lantern Remixes", "EP \u00b7 6 songs", 2025, true, 228),
            Rec("Wire & Wool", "Single", 2025, true, 229),
            Rec("Late Bloom (Live)", "Album \u00b7 10 songs", 2025, false, 233),
            Rec("Harbour Lights", "Album \u00b7 11 songs", 2023, false, 234),
            Rec("First Static", "EP \u00b7 4 songs", 2023, true, 235),
        )
        val entries = specs.mapIndexed { i, r ->
            val url = cover(artRepo, r.seed).first
            SeeAllEntry(
                id = "seeall-art-$i",
                title = r.title,
                subtitle = r.sub,
                year = r.year,
                isSingleOrEp = r.singleOrEp,
                artworkUrl = url,
                card = ProviderHomeCard(title = r.title, subtitle = r.sub, browseId = "MPREb_kito_$i", artworkUrl = url, kind = CatalogKind.Album),
            )
        }
        val state = SeeAllScreenState(
            title = "Kito Mae",
            source = "Albums, singles and EPs",
            kind = SeeAllKind.ArtistRecords,
            items = entries,
            totalCount = 10,
            account = base.accountState,
            accountName = "L",
            hoveredIndex = 0,
        )
        val snap = base.copy(
            currentRoute = WorkspaceRoute.SeeAll,
            navigationEntry = NavEntry(WorkspaceRoute.SeeAll, RouteArgs(shelfTitle = state.title, shelfSource = state.source, shelfKind = "artist", origin = RailSection.Search), "nav-seeall-artist"),
            navigationKeys = setOf("nav-seeall-artist"),
            canNavigateBack = true,
        )
        return snap to state
    }

    /** Track 5 (T5.4): Mood and genre fixtures (`17-mood-mood`, `17-mood-scroll`, `17-mood-genre`). */
    fun browseMoodFixture(host: DesktopHost): Pair<HostSnapshot, BrowseScreenState> {
        val base = homeSnapshot(host)
        val artRepo = host.artworkRepository
        fun coverList(specs: List<Pair<String, String>>, startSeed: Int, compact: Boolean = false, hovered: Int = -1, title: String, id: String): BrowseShelf.Covers =
            BrowseShelf.Covers(
                id = id,
                title = title,
                items = specs.mapIndexed { i, (t, s) ->
                    val url = cover(artRepo, startSeed + i).first
                    BrowseCardItem(
                        id = "$id-$i",
                        title = t,
                        subtitle = s,
                        artworkUrl = url,
                        card = ProviderHomeCard(title = t, subtitle = s, browseId = "VL_${id}_$i", artworkUrl = url, kind = if (compact) CatalogKind.Album else CatalogKind.Playlist),
                    )
                },
                compact = compact,
                hoveredIndex = hovered,
                seeAllBrowseId = "FEmusic_seeall_$id",
            )

        data class SongSpec(val title: String, val artist: String, val dur: String, val ms: Long, val seed: Int)
        val songSpecs = listOf(
            SongSpec("Low Tide Letters", "Wren Halloway", "4:41", 281_000L, 12),
            SongSpec("Neon on Wet Glass", "Juno Vale", "3:22", 202_000L, 44),
            SongSpec("Apricot Sky", "Lune Park", "3:31", 211_000L, 52),
            SongSpec("Night Bus Home", "Mira Okafor", "4:40", 280_000L, 12),
            SongSpec("Soft Machines", "Ida Brennan", "3:16", 196_000L, 53),
            SongSpec("Breakwater Hymn", "Nova Ferreira", "5:02", 302_000L, 20),
            SongSpec("Overpass Lights", "Kaito Mendes", "4:05", 245_000L, 8),
            SongSpec("Exit 14", "Wren Atlas", "2:51", 171_000L, 71),
            SongSpec("Paper Moons", "The Lantern Club", "3:44", 224_000L, 25),
        )
        val songsShelf = BrowseShelf.Songs(
            id = "mood-songs",
            title = "Songs for the mood",
            items = songSpecs.mapIndexed { i, s ->
                val url = cover(artRepo, s.seed).first
                val song = SongItem("youtube:moodSong$i", s.title, s.artist, "", s.ms, RiffColors.raised, IntArray(36), emptyList(), artworkUrl = url)
                BrowseSongItem("ms-$i", s.title, s.artist, s.dur, s.ms, url, song)
            },
        )
        val shelves = listOf(
            coverList(
                listOf(
                    "Chill Hits" to "The calmest songs people love",
                    "Lo-fi Loft" to "Beats to think to",
                    "Acoustic Evening" to "Guitars, no hurry",
                    "Coffee Shop Jazz" to "Warm cups, soft keys",
                    "Indie Unwind" to "Quiet bands, big hearts",
                    "Ambient Rooms" to "Space to breathe",
                    "Slow R&B" to "Late, low and smooth",
                ),
                startSeed = 150,
                hovered = 1,
                title = "Featured playlists",
                id = "chill-featured",
            ),
            songsShelf,
            coverList(
                listOf(
                    "Rainy Window" to "by Juno \u00b7 41K saves",
                    "Sunday Slow" to "by kito.fan \u00b7 12K saves",
                    "Study Haze" to "by Mira \u00b7 88K saves",
                    "Tea and Static" to "by orrin \u00b7 6K saves",
                    "Beach at 6 a.m." to "by Nova's crew \u00b7 23K saves",
                    "Night Train Lo-fi" to "by wren \u00b7 19K saves",
                    "Soft Focus" to "by Ida \u00b7 4K saves",
                ),
                startSeed = 160,
                title = "Community playlists",
                id = "chill-community",
            ),
            coverList(
                listOf(
                    "Low Tide Radio" to "Album \u00b7 Mira Okafor",
                    "Blue Hour Tapes" to "Album \u00b7 Kaito Mendes",
                    "Soft Machines" to "EP \u00b7 Ida Brennan",
                    "Overgrown" to "Album \u00b7 Wren Atlas",
                    "Ivory Hours" to "Single \u00b7 Lune Park",
                    "Little Fires" to "Album \u00b7 Tamsin Rowe",
                    "Coastline" to "Album \u00b7 Nova Ferreira",
                    "Paper Moons" to "Single \u00b7 The Lantern Club",
                ),
                startSeed = 170,
                compact = true,
                title = "New in Chill",
                id = "chill-new",
            ),
            coverList(
                listOf(
                    "Chill India" to "Lofi, indie and acoustic",
                    "Chill Japan" to "City pop after dark",
                    "Chill Brazil" to "Bossa and beyond",
                    "Chill Korea" to "K-indie, slowed",
                    "Chill Africa" to "Afro soul, unhurried",
                    "Chill Latin" to "Suave and slow",
                    "Chill France" to "Caf\u00e9 and chanson",
                ),
                startSeed = 180,
                title = "Chill around the world",
                id = "chill-world",
            ),
        )
        val state = BrowseScreenState(
            title = "Chill",
            isGenre = false,
            tagline = "Playlists, songs and new music to slow down to",
            tone = Color(0xFF1F5A63),
            fanArtworkUrls = listOf(141, 120, 143).map { cover(artRepo, it).first },
            subKinds = listOf("All", "Lo-fi", "Acoustic", "Jazz", "Ambient", "Indie", "R&B", "Classical").map { BrowseSubKind(it) },
            shelves = shelves,
        )
        val snap = base.copy(
            currentRoute = WorkspaceRoute.Browse,
            navigationEntry = NavEntry(WorkspaceRoute.Browse, RouteArgs(browseId = "FEmusic_mood_chill", browseTitle = "Chill", browseKind = "mood", origin = RailSection.Search), "nav-browse-mood"),
            navigationKeys = setOf("nav-browse-mood"),
            canNavigateBack = true,
        )
        return snap to state
    }

    fun browseGenreFixture(host: DesktopHost): Pair<HostSnapshot, BrowseScreenState> {
        val base = homeSnapshot(host)
        val artRepo = host.artworkRepository
        val essential = BrowseShelf.Covers(
            id = "genre-essential",
            title = "Essential hip-hop",
            items = listOf(
                "Hip-hop Essentials" to "The ones that built it",
                "Boom Bap Forever" to "Dusty drums, sharp words",
                "New Wave Rap" to "Who is breaking out now",
                "Desi Hip-hop Rising" to "From the gully up",
                "Late Night Bars" to "Slower, darker, closer",
                "Workout Rap" to "Lift to the beat",
                "Conscious Rap" to "Words with weight",
            ).mapIndexed { i, (t, s) ->
                val url = cover(artRepo, 310 + i).first
                BrowseCardItem("ge-$i", t, s, url, card = ProviderHomeCard(t, s, browseId = "VL_hh_$i", artworkUrl = url, kind = CatalogKind.Playlist))
            },
            hoveredIndex = 1,
            seeAllBrowseId = "FEmusic_seeall_hh",
        )
        val decades = BrowseShelf.Decades(
            id = "genre-decades",
            title = "Through the decades",
            items = listOf(
                "80s" to "Where it started",
                "90s" to "The golden years",
                "00s" to "Bling and backpacks",
                "10s" to "Streams and SoundCloud",
                "20s" to "Right now",
            ).mapIndexed { i, (d, n) ->
                BrowseDecadeItem(d, n, cover(artRepo, 330 + i).first, browseId = "FEmusic_dec_$d")
            },
        )
        val artists = BrowseShelf.Covers(
            id = "genre-artists",
            title = "Artists to know",
            items = listOf(
                "Kito Mae" to "Artist \u00b7 9.8M",
                "Dax Okoro" to "Artist \u00b7 6.9M",
                "Low Orbit" to "Artist \u00b7 4.1M",
                "Teo Varga" to "Artist \u00b7 5.2M",
                "Rue Akari" to "Artist \u00b7 8.1M",
                "Corner Caf\u00e9" to "Artist \u00b7 1.5M",
                "Wren Atlas" to "Artist \u00b7 960K",
                "Isla Varga" to "Artist \u00b7 2.2M",
            ).mapIndexed { i, (t, s) ->
                val url = cover(artRepo, 320 + i).first
                BrowseCardItem("ga-$i", t, s, url, round = true, card = ProviderHomeCard(t, s, browseId = "UC_hh_$i", artworkUrl = url, kind = CatalogKind.Artist))
            },
            compact = true,
            round = true,
            seeAllBrowseId = "FEmusic_seeall_hh_artists",
        )
        val state = BrowseScreenState(
            title = "Hip-hop",
            isGenre = true,
            tagline = "The essentials, the new ones and the voices to know",
            tone = Color(0xFF6B4F1C),
            fanArtworkUrls = listOf(301, 302, 303).map { cover(artRepo, it).first },
            subKinds = listOf("All", "Boom bap", "Trap", "Conscious", "Lo-fi beats", "UK rap", "Desi hip-hop", "Drill").map { BrowseSubKind(it) },
            shelves = listOf(essential, decades, artists),
        )
        val snap = base.copy(
            currentRoute = WorkspaceRoute.Browse,
            navigationEntry = NavEntry(WorkspaceRoute.Browse, RouteArgs(browseId = "FEmusic_genre_hiphop", browseTitle = "Hip-hop", browseKind = "genre", origin = RailSection.Search), "nav-browse-genre"),
            navigationKeys = setOf("nav-browse-genre"),
            canNavigateBack = true,
        )
        return snap to state
    }

    /** Track 6 (T6.1): Artist fixtures (`08-artist-top`, `08-artist-turned`, `08-artist-scroll`). */
    fun artistFixture(
        host: DesktopHost,
        turned: Boolean = false,
    ): Pair<HostSnapshot, ArtistGalleryOverride> {
        val base = homeSnapshot(host)
        val artRepo = host.artworkRepository
        fun art(seed: Int): String = cover(artRepo, seed).first

        val heroArt = cover(artRepo, 11)
        val featVidArt = cover(artRepo, 44)
        if (artRepo != null) {
            kotlinx.coroutines.runBlocking {
                heroArt.second?.key?.let { artRepo.bitmap(it, 2048) }
                featVidArt.second?.key?.let { artRepo.bitmap(it, 1024) }
            }
        }
        val heroSong = EmptyDesktopTrack.copy(id = "art-hero", title = "Nova Ferreira", artworkUrl = heroArt.first)
        val topSongCards = listOf(
            ProviderHomeCard("Glass Harbour", "Nova Ferreira", art(20), videoId = "artTop0", kind = CatalogKind.Song, album = "Coastline", durationMs = 228_000L, facts = CardFacts(count = "3.4M plays", number = 3_400_000L)),
            ProviderHomeCard("Lanterns Out", "Nova Ferreira", art(20), videoId = "artTop1", kind = CatalogKind.Song, album = "Coastline", durationMs = 213_000L, facts = CardFacts(count = "1.9M plays", number = 1_900_000L)),
            ProviderHomeCard("Northbound", "Nova Ferreira", art(31), videoId = "artTop2", kind = CatalogKind.Song, album = "Low Lights", durationMs = 232_000L, facts = CardFacts(count = "1.6M plays", number = 1_600_000L, explicit = true)),
            ProviderHomeCard("Coastline", "Nova Ferreira", art(20), videoId = "artTop3", kind = CatalogKind.Song, album = "Coastline", durationMs = 250_000L, facts = CardFacts(count = "2.1M plays", number = 2_100_000L)),
            ProviderHomeCard("Winter Signal", "Nova Ferreira", art(47), videoId = "artTop4", kind = CatalogKind.Song, album = "Winter Signal", durationMs = 218_000L, facts = CardFacts(count = "1.2M plays", number = 1_200_000L)),
        )
        val recordCards = listOf(
            ProviderHomeCard("Low Lights", "2023", art(31), browseId = "MPREb_lowlights", kind = CatalogKind.Album, facts = CardFacts(year = 2023)),
            ProviderHomeCard("Ferry Songs", "2024", art(47), browseId = "MPREb_ferry", kind = CatalogKind.Album, facts = CardFacts(year = 2024)),
            ProviderHomeCard("Coastline", "2025", art(20), browseId = "MPREb_coastline", kind = CatalogKind.Album, facts = CardFacts(year = 2025)),
            ProviderHomeCard("First Tide", "2021", art(9), browseId = "MPREb_firsttide", kind = CatalogKind.Album, facts = CardFacts(year = 2021)),
            ProviderHomeCard("Winter Signal", "2022", art(58), browseId = "MPREb_winter", kind = CatalogKind.Album, facts = CardFacts(year = 2022)),
        )
        val singlesCards = listOf(
            ProviderHomeCard("Harbour Mist", "Single \u00b7 2025", art(25), browseId = "MPREb_hmist", kind = CatalogKind.Album, facts = CardFacts(year = 2025)),
        )
        val videoCards = listOf(
            ProviderHomeCard("Coastline (Official Video)", "24M views", featVidArt.first, videoId = "artVid0", musicVideo = true, durationMs = 255_000L, facts = CardFacts(count = "24M views", wide = true)),
            ProviderHomeCard("Glass Harbour (Official Video)", "12M views", art(13), videoId = "artVid1", musicVideo = true, durationMs = 232_000L, facts = CardFacts(count = "12M views", wide = true)),
            ProviderHomeCard("Lanterns Out (Live at the Loft)", "1.1M views", art(29), videoId = "artVid2", musicVideo = true, durationMs = 250_000L, facts = CardFacts(count = "1.1M views", wide = true)),
            ProviderHomeCard("Northbound (Lyric Video)", "860K views", art(41), videoId = "artVid3", musicVideo = true, durationMs = 210_000L, facts = CardFacts(count = "860K views", wide = true)),
            ProviderHomeCard("Making Coastline", "402K views", art(6), videoId = "artVid4", musicVideo = true, durationMs = 684_000L, facts = CardFacts(count = "402K views", wide = true)),
        )
        val liveCards = listOf(
            ProviderHomeCard("Live at Harbour Hall", "620K views", art(29), videoId = "artLive0", musicVideo = true, durationMs = 1_840_000L, facts = CardFacts(count = "620K views", wide = true)),
        )
        val fansCards = listOf(
            ProviderHomeCard("Mira Okafor", "1.1M audience", art(12), browseId = "UC_mira", kind = CatalogKind.Artist),
            ProviderHomeCard("Halden", "860K audience", art(38), browseId = "UC_halden", kind = CatalogKind.Artist),
            ProviderHomeCard("Tamsin Rowe", "640K audience", art(52), browseId = "UC_tamsin", kind = CatalogKind.Artist),
            ProviderHomeCard("Kaito Mendes", "1.4M audience", art(3), browseId = "UC_kaito", kind = CatalogKind.Artist),
            ProviderHomeCard("Wren Atlas", "310K audience", art(27), browseId = "UC_wren", kind = CatalogKind.Artist),
        )
        val coastlineTracks = listOf(
            ProviderHomeCard("Tidewater", "Nova Ferreira", art(20), videoId = "coast0", kind = CatalogKind.Song, durationMs = 221_000L),
            ProviderHomeCard("Glass Harbour", "Nova Ferreira", art(20), videoId = "artTop0", kind = CatalogKind.Song, durationMs = 228_000L),
            ProviderHomeCard("Salt in the Lamp", "Nova Ferreira", art(20), videoId = "coast2", kind = CatalogKind.Song, durationMs = 242_000L),
            ProviderHomeCard("Breakwater Hymn", "Nova Ferreira", art(20), videoId = "coast3", kind = CatalogKind.Song, durationMs = 195_000L),
            ProviderHomeCard("Northern Ferry", "Nova Ferreira", art(20), videoId = "coast4", kind = CatalogKind.Song, durationMs = 267_000L),
            ProviderHomeCard("Lanterns Out", "Nova Ferreira", art(20), videoId = "coast5", kind = CatalogKind.Song, durationMs = 213_000L),
            ProviderHomeCard("Paper Gulls", "Nova Ferreira", art(20), videoId = "coast6", kind = CatalogKind.Song, durationMs = 178_000L),
            ProviderHomeCard("Driftwood Choir", "Nova Ferreira", art(20), videoId = "coast7", kind = CatalogKind.Song, durationMs = 251_000L),
        )
        val details = RecordDetails(load = {
            Result.success(DesktopCatalogPage(cards = coastlineTracks, next = null, title = "Coastline", albumTracks = coastlineTracks, headerSongCount = 11))
        })
        kotlinx.coroutines.runBlocking { details.want(recordCards[2]) }

        val shelves = listOf(
            ProviderHomeSection("Top songs", topSongCards, more = ProviderMoreEndpoint("FEmusic_top_nova")),
            ProviderHomeSection("Albums", recordCards, more = ProviderMoreEndpoint("FEmusic_alb_nova")),
            ProviderHomeSection("Singles & EPs", singlesCards, more = ProviderMoreEndpoint("FEmusic_sng_nova")),
            ProviderHomeSection("Videos", videoCards, more = ProviderMoreEndpoint("FEmusic_vid_nova")),
            ProviderHomeSection("Live performances", liveCards, more = ProviderMoreEndpoint("FEmusic_live_nova")),
            ProviderHomeSection("Fans also like", fansCards),
        )
        val state = CollectionScreenState(
            id = "UC_nova_ferreira",
            kind = "artist",
            title = "Nova Ferreira",
            subtitle = "2.4M monthly audience",
            tracks = topSongCards.map { it.song(Scopes.GUEST) },
            page = PageState.Ready(topSongCards.map { it.song(Scopes.GUEST) }),
            offset = 0L,
            count = topSongCards.size.toLong(),
            artwork = heroSong,
            shelves = shelves,
            owner = Scopes.GUEST,
        )
        val override = ArtistGalleryOverride(
            state = state,
            biography = "Nova Ferreira writes songs about harbours, night ferries and the people who wait up. Raised between two coastal towns, she recorded her first EP on a cassette four-track in a boathouse and has since made three albums of tape loops, upright piano and borrowed choirs.",
            viewsCount = "48M views",
            toneOverride = Color(0xFF24152F),
            playingVideoId = "artTop0",
            initialRecordIndex = 2,
            initialTurned = turned,
            recordLineOverride = "Album \u00b7 2025 \u00b7 11 songs \u00b7 42 min",
            recordAllLabelOverride = "All 11 songs",
            recordMostPlayedOverride = "Glass Harbour",
            recordTrackShares = listOf(0.35f, 1.0f, 0.18f, 0.12f, 0.08f, 0.56f, 0.06f, 0.07f),
            details = details,
            showHeroSilhouette = true,
        )
        val snap = base.copy(
            currentRoute = WorkspaceRoute.ArtistDetail,
            navigationEntry = NavEntry(WorkspaceRoute.ArtistDetail, RouteArgs(artistId = state.id, origin = RailSection.Library), "nav-artist"),
            navigationKeys = setOf("nav-artist"),
            canNavigateBack = true,
        )
        return snap to override
    }

    /** Track 7 (T7.1): Podcasts fixtures (`03-podcasts-top`, `03-podcasts-scroll`, `03-podcasts-show`). */
    fun podcastFixture(host: DesktopHost): Pair<HostSnapshot, PodcastGalleryOverride> {
        val base = homeSnapshot(host)
        val artRepo = host.artworkRepository
        fun art(seed: Int): String = cover(artRepo, seed).first

        val frontArt = cover(artRepo, 200)
        if (artRepo != null) {
            runBlocking {
                frontArt.second?.key?.let { artRepo.bitmap(it, 1024) }
            }
        }
        val barTrack = song(artRepo, "pod-bar-0", "What the satellites heard", "The Long Signal", "Episode 214", 4_320_000L, 200)
        val stageEpisodes = listOf(
            Episode("pod-ep-0", "What the satellites heard", "The Long Signal", showId = "show-long-signal", picture = frontArt.first, seconds = 4320, age = "2 days ago"),
            Episode("pod-ep-2", "Why do cats knock things over?", "Small Theories", showId = "show-small-theories", picture = art(202), seconds = 2160, age = "3 days ago"),
            Episode("pod-ep-3", "A river with no name", "Field Notes", showId = "show-field-notes", picture = art(203), seconds = 3480, age = "today"),
            Episode("pod-ep-4", "The missing ledger, part 2", "Paper Trail", showId = "show-paper-trail", picture = art(204), seconds = 5460, age = "4 days ago"),
            Episode("pod-ep-1", "The baker who never slept", "Night Shift Stories", showId = "show-night-shift", picture = art(201), seconds = 2880, age = "yesterday"),
        )
        val carryOn = listOf(
            PodcastEpisodeRowData("co-0", "What the satellites heard", "The Long Signal \u00b7 47 min left", frontArt.first, 0.34f, episode = stageEpisodes[0]),
            PodcastEpisodeRowData("co-1", "The salt road", "Slow History \u00b7 12 min left", art(251), 0.82f),
            PodcastEpisodeRowData("co-2", "Code reviews at 3 a.m.", "Static & Code \u00b7 31 min left", art(252), 0.45f),
        )
        val rulerFits = listOf(
            PodcastEpisodeRowData("rf-0", "The baker who never slept", "Night Shift Stories \u00b7 48 min \u2192 44 min left", art(201), 0.08f, episode = stageEpisodes[4]),
            PodcastEpisodeRowData("rf-1", "Why do cats knock things over?", "Small Theories \u00b7 36 min", art(202), 0f, episode = stageEpisodes[1]),
            PodcastEpisodeRowData("rf-2", "The last lighthouse keeper", "Slow History \u00b7 41 min", art(253), 0f),
        )
        val flowShows = listOf(
            PodcastShowTile("sh-0", "Night Shift Stories", "Stories \u00b7 88 episodes", art(270)),
            PodcastShowTile("sh-1", "Small Theories", "Science \u00b7 112 episodes", art(271)),
            PodcastShowTile("sh-2", "Field Notes", "Places \u00b7 64 episodes", art(272)),
            PodcastShowTile("sh-3", "Paper Trail", "History \u00b7 95 episodes", art(273)),
            PodcastShowTile("sh-4", "The Long Signal", "Space and radio \u00b7 214 episodes", art(210)),
            PodcastShowTile("sh-5", "Static & Code", "Tech \u00b7 140 episodes", art(275)),
            PodcastShowTile("sh-6", "Open Kitchen", "Food \u00b7 72 episodes", art(276)),
            PodcastShowTile("sh-7", "Deep Field", "Astronomy \u00b7 51 episodes", art(277)),
            PodcastShowTile("sh-8", "Slow History", "History \u00b7 128 episodes", art(278)),
        )
        val techEpisodes = listOf(
            PodcastWideEpisode("tw-0", "Why every app is slow on Mondays", "Static & Code", "52 min", 0f, art(280)),
            PodcastWideEpisode("tw-1", "Keyboards, a love story", "Static & Code", "41 min", 0.60f, art(281)),
            PodcastWideEpisode("tw-2", "Chips, tariffs and the next laptop", "The Margin", "1 h 4 min", 0f, art(282)),
            PodcastWideEpisode("tw-3", "Building a radio telescope at home", "Deep Field", "1 h 18 min", 0f, art(283)),
        )
        val override = PodcastGalleryOverride(
            stageEpisodes = stageEpisodes,
            stageShowIconUrl = art(210),
            stageHeardFraction = 0.34f,
            stageMetaOverride = "1 h 12 min \u00b7 2 days ago",
            filmFrameUrls = (0 until 18).map { art(230 + it) },
            filmChapterFractions = listOf(0.18f, 0.31f, 0.50f, 0.66f, 0.83f),
            momentTimeText = "24:31",
            momentRestText = "Chapter 3 \u00b7 The night the dish went quiet \u00b7 47 min left",
            carryOn = carryOn,
            rulerMinutes = 45,
            rulerEpisodeLengthsMin = listOf(12, 18, 22, 26, 31, 36, 38, 41, 44, 48, 52, 58, 63, 72, 77, 85, 91, 104, 112),
            rulerFits = rulerFits,
            flowShows = flowShows,
            flowCenterIndex = 4,
            topicTitle = "Tech",
            topicEpisodes = techEpisodes,
        )
        val snap = base.copy(
            currentRoute = WorkspaceRoute.Podcasts,
            navigationEntry = NavEntry(WorkspaceRoute.Podcasts, RouteArgs(origin = RailSection.Podcasts), "nav-podcasts"),
            navigationKeys = setOf("nav-podcasts"),
            currentTrack = barTrack,
        )
        return snap to override
    }

    fun podcastShowFixture(host: DesktopHost): Pair<HostSnapshot, PodcastGalleryOverride> {
        val base = homeSnapshot(host)
        val artRepo = host.artworkRepository
        fun art(seed: Int): String = cover(artRepo, seed).first

        val newestArt = cover(artRepo, 203)
        if (artRepo != null) {
            runBlocking {
                newestArt.second?.key?.let { artRepo.bitmap(it, 1024) }
            }
        }
        val barTrack = song(artRepo, "pod-bar-show", "A river with no name", "Field Notes", "Ines Arca", 3_480_000L, 203)
        val newestEp = Episode("show-ep-0", "A river with no name", "Field Notes", showId = "show-field-notes", picture = newestArt.first, seconds = 3480, age = "today")
        val showPage = PodcastShowViewState(
            title = "Field Notes",
            byline = "Ines Arca \u00b7 Places and the people who keep them",
            about = "Every week, one place on a map that most of us will never see, told by someone who lives there. Recorded on location, with the sound of the place left in.",
            coverUrl = art(290),
            newestTitle = "A river with no name",
            newestMeta = "Newest \u00b7 58 min \u00b7 today",
            newestArtUrl = newestArt.first,
            newestHeardFraction = 0.22f,
            newestEpisode = newestEp,
            episodes = listOf(
                PodcastEpisodeRowData("se-0", "The ferryman's notebook", "52 min \u00b7 1 week ago", art(291), 0f, 0.72f),
                PodcastEpisodeRowData("se-1", "Salt, wind and a broken compass", "1 h 4 min \u00b7 2 weeks ago", art(292), 1f, 0.86f),
                PodcastEpisodeRowData("se-2", "Winter on the island", "44 min \u00b7 3 weeks ago", art(293), 0.40f, 0.60f),
                PodcastEpisodeRowData("se-3", "The last map of the delta", "1 h 22 min \u00b7 4 weeks ago", art(294), 0f, 1.0f),
                PodcastEpisodeRowData("se-4", "Listening to glaciers", "38 min \u00b7 5 weeks ago", art(295), 1f, 0.46f),
            ),
        )
        val override = PodcastGalleryOverride(
            stageEpisodes = listOf(newestEp),
            showPage = showPage,
        )
        val snap = base.copy(
            currentRoute = WorkspaceRoute.Podcasts,
            navigationEntry = NavEntry(WorkspaceRoute.Podcasts, RouteArgs(origin = RailSection.Podcasts), "nav-podcasts-show"),
            navigationKeys = setOf("nav-podcasts-show"),
            currentTrack = barTrack,
        )
        return snap to override
    }

    /** Track 7 (T7.2): Radio building & room fixtures (`04-radio-building`, `04-radio-scroll`, `04-radio-room`). */
    fun radioBuildingFixture(host: DesktopHost): Pair<HostSnapshot, RadioGalleryOverride> {
        val base = homeSnapshot(host)
        val artRepo = host.artworkRepository
        fun art(seed: Int): String = cover(artRepo, seed).first

        val barTrack = song(artRepo, "radio-bar", "sleepy rain lofi", "Corner Caf\u00e9 Radio", "Live", 0L, 321).copy(isLive = true)

        fun floorEntries(floorName: String, seedBase: Int, specs: List<Triple<String, String, Boolean>>): RadioBuildingFloorData {
            val entries = specs.mapIndexed { i, (title, sub, dark) ->
                if (dark) {
                    RadioWindowEntry("dark-$floorName-$i", sub, "Not on air", dark = true)
                } else {
                    val id = "radio-$floorName-$i"
                    val ch = sub.substringBefore(" \u00b7 ")
                    RadioWindowEntry(
                        id = id,
                        title = title,
                        subtitle = sub,
                        artworkUrl = art(seedBase + i),
                        dark = false,
                        station = RadioStation(id, title, ch, ch, floorName),
                    )
                }
            }
            return RadioBuildingFloorData(floorName, entries.count { !it.dark }, entries)
        }

        val yourRooms = floorEntries(
            YOUR_ROOMS,
            300,
            listOf(
                Triple("Rainy caf\u00e9 beats", "Corner Caf\u00e9 Radio \u00b7 3.1K", false),
                Triple("Midnight piano", "Ivory Hours \u00b7 1.2K", false),
                Triple("Tokyo night drive", "Neon Transit \u00b7 8.4K", false),
                Triple("Forest at dawn", "Quiet Earth \u00b7 640", false),
            ),
        )
        val lofi = floorEntries(
            LOFI,
            320,
            listOf(
                Triple("beats to study and unwind", "Lantern Lofi \u00b7 21K", false),
                Triple("sleepy rain lofi", "Corner Caf\u00e9 Radio \u00b7 6.2K", false),
                Triple("chillhop on the balcony", "Balcony Beats \u00b7 4.9K", false),
                Triple("lofi for late trains", "Neon Transit \u00b7 3.8K", false),
                Triple("cozy winter lofi", "Snowglobe FM \u00b7 2.6K", false),
                Triple("jazzy lofi mornings", "Lantern Lofi \u00b7 2.1K", false),
                Triple("lofi for coding", "Static Room \u00b7 1.9K", false),
                Triple("synth lofi sunsets", "Balcony Beats \u00b7 1.4K", false),
                Triple("anime lofi", "Paper Crane \u00b7 1.1K", false),
                Triple("lofi hip-hop 24/7", "Static Room \u00b7 980", false),
                Triple("", "Rooftop Radio", true),
                Triple("", "Quiet Desk", true),
            ),
        )
        val jazz = floorEntries(
            JAZZ,
            340,
            listOf(
                Triple("Smooth jazz caf\u00e9", "Corner Caf\u00e9 Radio \u00b7 9.3K", false),
                Triple("Bossa nova terrace", "Rio Hour \u00b7 3.4K", false),
                Triple("Late-night jazz bar", "Blue Lamp \u00b7 2.8K", false),
                Triple("Coffee shop jazz", "Corner Caf\u00e9 Radio \u00b7 2.2K", false),
                Triple("Jazz piano trio", "Ivory Hours \u00b7 1.7K", false),
                Triple("Swing kitchen", "Old Records \u00b7 900", false),
                Triple("Saxophone after dark", "Blue Lamp \u00b7 760", false),
                Triple("Caf\u00e9 Paris", "Rue Radio \u00b7 640", false),
                Triple("Jazz for reading", "Paper Crane \u00b7 520", false),
                Triple("", "Velvet Cellar", true),
            ),
        )

        val override = RadioGalleryOverride(
            sky = RadioSky.Dusk,
            totalOnAir = 38,
            pillNames = radioBuildingFloors.take(9),
            floors = listOf(yourRooms, lofi, jazz),
            playingStationId = "radio-$LOFI-1",
        )
        val snap = base.copy(
            currentRoute = WorkspaceRoute.Radio,
            navigationEntry = NavEntry(WorkspaceRoute.Radio, RouteArgs(origin = RailSection.Radio), "nav-radio"),
            navigationKeys = setOf("nav-radio"),
            currentTrack = barTrack,
        )
        return snap to override
    }

    fun radioRoomFixture(host: DesktopHost): Pair<HostSnapshot, RadioGalleryOverride> {
        val (snap, baseOverride) = radioBuildingFixture(host)
        val artRepo = host.artworkRepository
        val roomArt = cover(artRepo, 321)
        if (artRepo != null) {
            runBlocking {
                roomArt.second?.key?.let { artRepo.bitmap(it, 1024) }
            }
        }
        val station = RadioStation("radio-$LOFI-1", "sleepy rain lofi", "Corner Caf\u00e9 Radio", "CornerCafeRadio", LOFI, 6200L)
        val roomOverride = baseOverride.copy(
            room = RadioRoomViewState(
                station = station,
                artworkUrl = roomArt.first,
                listenersLabel = "6.2K tuned in",
                floorName = LOFI,
                kept = true,
                playing = true,
                mode = PlaybackMode.Listen,
                outputName = "Speakers (this PC)",
                volumeOverride = 0.64f,
            ),
        )
        return snap to roomOverride
    }

    /** Track 8 (T8.1): Full player fixtures (`10-player-player`, `10-player-menu`). */
    fun fullPlayerFixture(
        host: DesktopHost,
        menuOpen: Boolean = false,
        toolsSubmenuOpen: Boolean = false,
    ): Pair<HostSnapshot, FullPlayerGalleryOverride> {
        val base = homeSnapshot(host)
        val artRepo = host.artworkRepository
        val cover20 = cover(artRepo, 20)
        val cover32 = cover(artRepo, 32)
        if (artRepo != null) {
            runBlocking {
                cover20.second?.key?.let { artRepo.bitmap(it, 1024) }
            }
        }
        val track = song(artRepo, "fp-glass-harbour", "Glass Harbour", "Nova Ferreira", "Coastline", 228_000L, 20)
        val override = FullPlayerGalleryOverride(
            formatLineOverride = "Opus \u00b7 48.0 kHz \u00b7 160 kbps \u00b7 Stereo",
            sweptLyricSung = "Every light on the water is ",
            sweptLyricWord = "calling",
            sweptLyricRest = " your name",
            qualityLabelOverride = "High quality",
            outputNameOverride = "This PC \u00b7 Speakers",
            upNext = FullPlayerUpNext(
                title = "Salt in the Lamp",
                artist = "Nova Ferreira",
                artworkUrl = cover32.first,
                startTimeLabel = "9:47 pm",
            ),
            menuOpen = menuOpen,
            toolsSubmenuOpen = toolsSubmenuOpen,
            playbackToolsValues = mapOf(
                "Sleep timer" to "Off",
                "Playback speed" to "1.0\u00d7",
                "Sing" to "Voice down",
                "Equalizer" to "Warm",
            ),
            sections = listOf(
                com.musicglass.desktop.automix.SongSection(0L, "Verse"),
                com.musicglass.desktop.automix.SongSection(62_000L, "Chorus"),
                com.musicglass.desktop.automix.SongSection(150_000L, "Bridge"),
            ),
        )
        val snap = base.copy(
            currentRoute = WorkspaceRoute.Home,
            currentTrack = track,
            playWhenReady = true,
            isPlaying = true,
            isShuffle = true,
            repeatMode = RepeatMode.Off,
            isCurrentTrackSaved = true,
            volume = 0.70f,
            playerOpen = true,
            playerPanel = PlayerPanel.Controls,
        )
        return snap to override
    }

    /** Track 8 (T8.2): Full player Lyrics (`10-player-lyrics`). */
    fun fullPlayerLyricsFixture(host: DesktopHost): Pair<HostSnapshot, FullPlayerGalleryOverride> {
        val (snap, baseOverride) = fullPlayerFixture(host)
        val override = baseOverride.copy(
            lyricsSourceLabel = "Automatic",
            lyricsTimingLabel = "+0.2 s",
            lyricsLines = listOf(
                GalleryLyricLine(GalleryLyricKind.Past, text = "Salt on the windows, the harbour asleep"),
                GalleryLyricLine(GalleryLyricKind.D1, text = "The bells on the breakwater rang out of time"),
                GalleryLyricLine(
                    GalleryLyricKind.Now,
                    sung = "Every light on the water is ",
                    word = "calling",
                    rest = " your name",
                ),
                GalleryLyricLine(GalleryLyricKind.D1, text = "And the glass in the harbour holds it all the same"),
                GalleryLyricLine(GalleryLyricKind.Dots),
                GalleryLyricLine(GalleryLyricKind.D2, text = "Hold the lantern higher, I can see the shore"),
                GalleryLyricLine(GalleryLyricKind.D3, text = "Nothing's ever broken that was glass before"),
                GalleryLyricLine(GalleryLyricKind.D3, text = "Hold the lantern higher, bring the evening in"),
            ),
        )
        return snap.copy(playerPanel = PlayerPanel.Lyrics) to override
    }

    /** Track 8 (T8.2): Full player Queue (`10-player-queue`). */
    fun fullPlayerQueueFixture(host: DesktopHost): Pair<HostSnapshot, FullPlayerGalleryOverride> {
        val (snap, baseOverride) = fullPlayerFixture(host)
        val artRepo = host.artworkRepository
        val urls = listOf(32, 33, 34, 35, 36, 40, 41, 42).associateWith { seed -> cover(artRepo, seed).first }
        val override = baseOverride.copy(
            queueSubtitle = "From Coastline \u00b7 5 songs, 18 min",
            queueRepeatOn = true,
            queueItems = listOf(
                GalleryQueueRow("Salt in the Lamp", "Nova Ferreira", "9:47 pm", "in 2 min", urls[32]),
                GalleryQueueRow("Breakwater Hymn", "Nova Ferreira", "9:51 pm", "in 6 min", urls[33]),
                GalleryQueueRow("Northern Ferry", "Nova Ferreira", "9:54 pm", "in 9 min", urls[34], hovered = true),
                GalleryQueueRow("Lanterns Out", "Nova Ferreira", "9:59 pm", "in 14 min", urls[35]),
                GalleryQueueRow("Paper Gulls", "Nova Ferreira", "10:02 pm", "in 17 min", urls[36]),
            ),
            autoplaySubtitle = "Songs like this, after the album",
            autoplayItems = listOf(
                GalleryQueueRow("Low Tide Letters", "Wren Halloway", "10:05 pm", null, urls[40]),
                GalleryQueueRow("Signal Fires", "The Quiet Ports", "10:09 pm", null, urls[41]),
                GalleryQueueRow("Moth & Mooring", "Isla Varga", "10:13 pm", null, urls[42]),
            ),
        )
        return snap.copy(playerPanel = PlayerPanel.Queue, repeatMode = RepeatMode.All) to override
    }

    /** Track 8 (T8.3): Wi-Fi sync in the full player (`10-player-phone`, `phone-queue`, `devices`, `handoff`, `phone-lyrics`). */
    private fun phoneSyncState(
        artUrl210: String,
        phoneName: String = "Mira's phone",
        shuffle: Boolean = true,
    ): com.musicglass.desktop.sync.WifiSyncUiState {
        val nowMs = System.currentTimeMillis()
        val nowNanos = System.nanoTime()
        val np = com.musicglass.sync.NowPlaying(
            songId = "LanternSe01",
            title = "Lantern Season",
            artist = "Odessa Vale",
            artworkUrl = artUrl210,
            positionMs = 141_000L,
            durationMs = 245_000L,
            playing = true,
            volume = 0.40f,
            shuffle = shuffle,
            repeat = 0,
            sentAt = nowMs,
        )
        return com.musicglass.desktop.sync.WifiSyncUiState(
            enabled = true,
            running = true,
            deviceName = "Riff PC",
            pairedPhones = listOf(
                com.musicglass.desktop.sync.PairedPhoneRecord(
                    id = "phone-mira",
                    name = phoneName,
                    pairedAt = nowMs - 86_400_000L,
                    connectedAt = nowMs - 120_000L,
                    syncedAt = nowMs - 120_000L,
                ),
            ),
            connectedPhoneIds = setOf("phone-mira"),
            phoneNowPlaying = np,
            phoneNowPlayingPeerId = "phone-mira",
            playingByPhone = mapOf("phone-mira" to np),
            playingReceivedAtNanos = mapOf("phone-mira" to nowNanos),
        )
    }

    fun fullPlayerPhoneFixture(host: DesktopHost): Pair<HostSnapshot, FullPlayerGalleryOverride> {
        val (baseSnap, baseOverride) = fullPlayerFixture(host)
        val artRepo = host.artworkRepository
        val cover210 = cover(artRepo, 210)
        val cover211 = cover(artRepo, 211)
        if (artRepo != null) {
            runBlocking { cover210.second?.key?.let { artRepo.bitmap(it, 1024) } }
        }
        val override = baseOverride.copy(
            formatLineOverride = "Playing on Mira's phone \u00b7 2:21 / 4:05",
            sweptLyricSung = "We kept the porch light ",
            sweptLyricWord = "burning",
            sweptLyricRest = " past the frost",
            qualityLabelOverride = "Mira's phone's stream",
            outputNameOverride = "Mira's phone",
            likedOverride = true,
            upNext = FullPlayerUpNext(
                title = "Cold Orchard",
                artist = "Odessa Vale",
                artworkUrl = cover211.first,
                startTimeLabel = "9:49 pm",
                eyebrow = "UP NEXT ON MIRA'S PHONE",
            ),
        )
        val snap = baseSnap.copy(
            wifiSync = phoneSyncState(cover210.first),
            remoteTargetPeerId = "phone-mira",
            playerPanel = PlayerPanel.Controls,
        )
        return snap to override
    }

    fun fullPlayerPhoneQueueFixture(host: DesktopHost): Pair<HostSnapshot, FullPlayerGalleryOverride> {
        val (phoneSnap, phoneOverride) = fullPlayerPhoneFixture(host)
        val artRepo = host.artworkRepository
        val urls = listOf(211, 212, 213, 214).associateWith { seed -> cover(artRepo, seed).first }
        val override = phoneOverride.copy(
            queueSubtitle = "From Night Ferries \u00b7 4 songs, 15 min \u00b7 changes go to the phone",
            queueRepeatOn = false,
            queueItems = listOf(
                GalleryQueueRow("Cold Orchard", "Odessa Vale", "9:49 pm", "in 2 min", urls[211]),
                GalleryQueueRow("Ferry Lights", "Odessa Vale", "9:53 pm", "in 6 min", urls[212], hovered = true),
                GalleryQueueRow("Hearth & Hollow", "Odessa Vale", "9:57 pm", "in 10 min", urls[213]),
                GalleryQueueRow("Wool and Wire", "Odessa Vale", "10:01 pm", "in 14 min", urls[214]),
            ),
            autoplayItems = emptyList(),
        )
        return phoneSnap.copy(playerPanel = PlayerPanel.Queue) to override
    }

    fun fullPlayerDevicesFixture(host: DesktopHost): Pair<HostSnapshot, FullPlayerGalleryOverride> {
        val (snap, baseOverride) = fullPlayerFixture(host)
        val override = baseOverride.copy(
            devicesSheetOpen = true,
            deviceSheetPhoneName = "Mira's phone",
            deviceSheetOutputs = listOf(
                GalleryDeviceOutput("Speakers (Realtek)", "This PC", "speaker", selected = true),
                GalleryDeviceOutput("Soundcore Q30", "Bluetooth", "headphones", selected = false),
                GalleryDeviceOutput("Living room TV", "Cast", "cast", selected = false),
            ),
        )
        return snap to override
    }

    fun fullPlayerHandoffFixture(host: DesktopHost): Pair<HostSnapshot, FullPlayerGalleryOverride> {
        val (snap, baseOverride) = fullPlayerFixture(host, menuOpen = true, toolsSubmenuOpen = false)
        val override = baseOverride.copy(
            connectedPhoneName = "Mira's phone",
            hoveredMenuItem = "Continue on Mira's phone",
        )
        return snap to override
    }

    fun fullPlayerPhoneLyricsFixture(host: DesktopHost): Pair<HostSnapshot, FullPlayerGalleryOverride> {
        val (baseSnap, baseOverride) = fullPlayerFixture(host)
        val artRepo = host.artworkRepository
        val cover210 = cover(artRepo, 210)
        if (artRepo != null) {
            runBlocking { cover210.second?.key?.let { artRepo.bitmap(it, 1024) } }
        }
        val override = baseOverride.copy(
            phoneLyricsBanner = true,
            connectedPhoneName = "Mira's phone",
            localSongTitleForPhoneLyrics = "Glass Harbour",
            lyricsSourceLabel = "Automatic",
            stripPositionMsOverride = 105_000L,
            stripDurationMsOverride = 228_000L,
            lyricsLines = listOf(
                GalleryLyricLine(GalleryLyricKind.Past, text = "The kettle's on, the radio's low"),
                GalleryLyricLine(GalleryLyricKind.D1, text = "And every window's holding snow"),
                GalleryLyricLine(
                    GalleryLyricKind.Now,
                    sung = "We kept the porch light ",
                    word = "burning",
                    rest = " past the frost",
                ),
                GalleryLyricLine(GalleryLyricKind.D1, text = "Counting every road that we had lost"),
                GalleryLyricLine(GalleryLyricKind.D2, text = "Lantern season, bring the long night home"),
                GalleryLyricLine(GalleryLyricKind.D3, text = "Nobody here is walking it alone"),
                GalleryLyricLine(GalleryLyricKind.D3, text = "Lantern season, lantern season"),
            ),
        )
        val snap = baseSnap.copy(
            wifiSync = phoneSyncState(cover210.first),
            projectedLyricsPeerId = "phone-mira",
            playerPanel = PlayerPanel.Lyrics,
        )
        return snap to override
    }

    /** Track 9 (T9.1): Settings (`09-settings-sound`, `09-settings-playback`, `09-settings-search`). */
    fun settingsFixture(
        host: DesktopHost,
        initialSection: SettingsTile = SettingsTile.Sound,
        initialQuery: String = "",
    ): Pair<HostSnapshot, SettingsGalleryOverride> {
        val base = homeSnapshot(host)
        val artRepo = host.artworkRepository
        val barTrack = song(artRepo, "bar-glass-harbour", "Glass Harbour", "Nova Ferreira", "Coastline", 228_000L, 20)
        val override = SettingsGalleryOverride(
            initialQuery = initialQuery,
            initialSection = initialSection,
            accountTitle = "Your account",
            accountSub = "Manage account",
            accountInitial = "L",
            activeMoodLabel = "Mood on: Late night",
            sectionSummaries = mapOf(
                SettingsTile.Sound to "Boost 150%",
                SettingsTile.Playback to "Automix",
                SettingsTile.Devices to "Linked to Pixel 9",
                SettingsTile.Look to "Glass 70%",
                SettingsTile.Lyrics to "Line in the player",
                SettingsTile.Downloads to "Smart Downloads on",
                SettingsTile.Library to "3 not interested",
                SettingsTile.About to "0.50.0",
            ),
            buildLineOverride = "Riff for Windows 0.50.0 (39) \u00b7 build 3ae80b2",
            eqSummaryOverride = "Manual \u00b7 Late-night curve",
            eqBarsOverride = listOf(30, 42, 50, 36, 24, 20, 28, 38, 48, 40, 32, 26).map { it / 50f },
            wifiSummaryOverride = "Linked to Pixel 9 \u00b7 2 phones paired",
            glassIntensityOverride = 70,
            frostedGlassOverride = true,
        )
        val snap = base.copy(
            currentRoute = WorkspaceRoute.Settings,
            navigationEntry = NavEntry(WorkspaceRoute.Settings, RouteArgs(origin = null), "nav-settings-${initialSection.name}"),
            navigationKeys = setOf("nav-settings-${initialSection.name}"),
            currentTrack = barTrack,
            volumeBoost = true,
            boostPercent = 150,
            normalizationEnabled = true,
            crossfadeEnabled = true,
            blendMode = com.musicglass.desktop.automix.BlendMode.Automix,
            analyseAhead = true,
            pauseOnMute = true,
            skipEndSilence = true,
            skipAllSilence = false,
            resumeOutput = true,
            glassIntensity = 0.70f,
            glassQuality = GlassQuality.Full,
            motionPace = MotionPace.Quick.key,
            reducedMotion = false,
            dataSaver = false,
        )
        return snap to override
    }

    /**
     * Track 9 (T9.2): Wi-Fi sync fixtures (`19-wifi-sync-page`, `pair`, `sheet`, `remote`).
     */
    fun wifiSyncFixture(
        host: DesktopHost,
        pairOpen: Boolean = false,
        sheetOpen: Boolean = false,
        remoteControl: Boolean = false,
    ): Pair<HostSnapshot, WifiSyncGalleryOverride> {
        val base = homeSnapshot(host)
        val artRepo = host.artworkRepository
        val barArt = cover(artRepo, 18)
        val pcArt = cover(artRepo, 211)
        val phoneArt = cover(artRepo, 210)
        val barTrack = SongItem(
            id = "yt:glass-harbour-wifi",
            title = "Glass Harbour",
            artist = "Nova Ferreira",
            album = "Coastline",
            durationMs = 228_000L,
            dominantColor = RiffColors.raised,
            deckMesh = EmptyDesktopTrack.deckMesh,
            lyrics = emptyList(),
            scope = "guest",
            artworkKey = barArt.second?.key,
            available = true,
            artworkUrl = barArt.first,
        )
        val nowMs = System.currentTimeMillis()
        val phonePeerId = "mira-phone"
        val phoneNow = com.musicglass.sync.NowPlaying(
            songId = "LanternSe01",
            title = "Lantern Season",
            artist = "Nova Ferreira",
            artworkUrl = phoneArt.first,
            durationMs = 245_000L,
            positionMs = 93_000L,
            playing = true,
            volume = 0.40f,
            sentAt = nowMs,
        )

        val wifiSync = com.musicglass.desktop.sync.WifiSyncUiState(
            enabled = true,
            firewallNoticeSeen = true,
            deviceName = "Riff PC",
            running = true,
            boundAddresses = listOf("192.168.1.24"),
            connectAddresses = listOf("192.168.1.24"),
            boundPort = 47120,
            announceState = com.musicglass.desktop.sync.AnnounceState.Active("Riff PC", 47120),
            pairingCode = if (pairOpen) "48291736" else null,
            pairingExpiresAtMs = if (pairOpen) nowMs + 228_000L else null,
            pendingOneTapPair = if (pairOpen) {
                com.musicglass.desktop.sync.PendingOneTapPair(
                    requestId = "pair-req-1",
                    phoneId = "arjun-phone",
                    phoneName = "Arjun's phone",
                    code = "48291736",
                    expiresAtMs = nowMs + 228_000L,
                )
            } else null,
            pairedPhones = listOf(
                com.musicglass.desktop.sync.PairedPhoneRecord(
                    id = phonePeerId,
                    name = "Mira's phone",
                    pairedAt = nowMs - 86_400_000L,
                    connectedAt = nowMs - 600_000L,
                    syncedAt = nowMs - 120_000L,
                    syncEnabled = true,
                ),
            ),
            connectedPhoneIds = setOf(phonePeerId),
            phoneNowPlaying = phoneNow,
            phoneNowPlayingPeerId = phonePeerId,
            playingByPhone = mapOf(phonePeerId to phoneNow),
            playingReceivedAtNanos = mapOf(phonePeerId to System.nanoTime()),
        )

        val sheetOutputs = if (sheetOpen) {
            listOf(
                GalleryDeviceOutput("Speakers (Realtek)", "This PC", "speaker", selected = true),
                GalleryDeviceOutput("Soundcore Q30", "Bluetooth", "headphones", selected = false),
                GalleryDeviceOutput("Living room TV", "Cast", "cast", selected = false),
            )
        } else null

        val override = WifiSyncGalleryOverride(
            networkName = "Home-5G",
            pcArtworkKey = pcArt.second?.key,
            phoneArtworkKey = phoneArt.second?.key,
            syncedAgoLabel = "2 min ago",
            historyPlaysCount = 2418,
            pairDialogOpen = pairOpen,
            pairCode = if (pairOpen) "48291736" else null,
            pairRemainingMs = if (pairOpen) 228_000L else null,
            pendingPairPhoneName = if (pairOpen) "Arjun's phone" else null,
            deviceSheetOpen = sheetOpen,
            deviceSheetPhoneName = if (sheetOpen) "Mira's phone" else null,
            deviceSheetOutputs = sheetOutputs,
            qrPayloadOverride = "riff-sync://192.168.1.24:47120?name=Riff%20PC",
        )

        val snap = base.copy(
            currentRoute = WorkspaceRoute.WifiSync,
            navigationEntry = NavEntry(WorkspaceRoute.WifiSync, RouteArgs(origin = null), "nav-wifi-sync-${pairOpen}-${sheetOpen}-${remoteControl}"),
            navigationKeys = setOf("nav-wifi-sync-${pairOpen}-${sheetOpen}-${remoteControl}"),
            currentTrack = barTrack,
            playWhenReady = true,
            isPlaying = true,
            resumeOutput = true,
            wifiSync = wifiSync,
            remoteTargetPeerId = if (remoteControl) phonePeerId else null,
        )
        return snap to override
    }

    /**
     * Track 10 (T10.1): Encore fixtures (`12-encore-top`, `close`, `middle`, `facts`, `list`, `end`).
     */
    fun encoreFixture(
        host: DesktopHost,
        band: EncoreGalleryBand = EncoreGalleryBand.Top,
        closeOpen: Boolean = false,
    ): Pair<HostSnapshot, EncoreGalleryOverride> {
        val base = homeSnapshot(host)
        val artRepo = host.artworkRepository
        fun key(seed: Int): String = cover(artRepo, seed).second?.key.orEmpty()
        val barArt = cover(artRepo, 20)
        val barTrack = SongItem(
            id = "yt:glass-harbour-encore",
            title = "Glass Harbour",
            artist = "Nova Ferreira",
            album = "Coastline",
            durationMs = 228_000L,
            dominantColor = RiffColors.raised,
            deckMesh = EmptyDesktopTrack.deckMesh,
            lyrics = emptyList(),
            scope = "guest",
            artworkKey = barArt.second?.key,
            available = true,
            artworkUrl = barArt.first,
        )

        val coreAlbums = listOf(
            Triple("Coastline", "Nova Ferreira", Triple("3 h 12 m", 62, 20)),
            Triple("Fever Garden", "Rue Akari", Triple("1 h 48 m", 31, 300)),
            Triple("Soft Machines", "Dax Okoro", Triple("1 h 21 m", 22, 301)),
            Triple("Lantern Season", "Mina Sol", Triple("58 m", 17, 210)),
            Triple("Second Sun", "Teo Varga", Triple("44 m", 12, 302)),
            Triple("Low Lights", "Nova Ferreira", Triple("39 m", 11, 303)),
            Triple("Run the Static", "Kito Mae", Triple("31 m", 9, 304)),
            Triple("Paper Lanterns", "Ines Arca", Triple("26 m", 8, 305)),
            Triple("Undertow", "Low Orbit", Triple("22 m", 6, 306)),
        )
        var seed = 7L
        fun rnd(): Double {
            seed = (seed * 16807L) % 2147483647L
            return seed.toDouble() / 2147483647.0
        }
        val heapItems = buildList {
            coreAlbums.forEach { (title, artist, meta) ->
                val (dur, plays, artSeed) = meta
                val sz = kotlin.math.round(110.0 + kotlin.math.sqrt(plays.toDouble() / 62.0) * 170.0).toInt()
                add(EncoreGalleryHeapItem(title, artist, dur, plays, key(artSeed), sz))
            }
            for (i in 0 until 26) {
                val sz = kotlin.math.round(64.0 + rnd() * 64.0).toInt()
                add(EncoreGalleryHeapItem("Album ${i + 10}", "Artist", "12 m", 4, key(320 + i), sz))
            }
        }
        val topItems = coreAlbums.map { (title, artist, meta) ->
            EncoreGalleryHeapItem(title, artist, meta.first, meta.second, key(meta.third), 120)
        }
        val weekDays = listOf(
            EncoreGalleryDay("Monday", "Mon", "1 h 04 m", 0.34f, key(301)),
            EncoreGalleryDay("Tuesday", "Tue", "2 h 10 m", 0.70f, key(302)),
            EncoreGalleryDay("Wednesday", "Wed", "48 m", 0.26f, key(303)),
            EncoreGalleryDay("Thursday", "Thu", "2 h 48 m", 1.00f, key(20), selected = true),
            EncoreGalleryDay("Friday", "Fri", "1 h 36 m", 0.54f, key(300)),
            EncoreGalleryDay("Saturday", "Sat", "2 h 22 m", 0.82f, key(305)),
            EncoreGalleryDay("Sunday", "Sun", "54 m", 0.30f, key(306)),
        )
        val facts = listOf(
            EncoreGalleryFact(
                kind = "repeat",
                prefix = "You played ",
                highlight = "Glass Harbour",
                suffix = " 9 times on Tuesday.",
                small = "More than the rest of the week together",
                artworkKeys = listOf(key(20)),
            ),
            EncoreGalleryFact(
                kind = "night",
                prefix = "You were still up, with ",
                highlight = "Paper Gulls",
                suffix = ".",
                small = "3:12 am, Saturday",
                artworkKeys = listOf(key(306)),
            ),
            EncoreGalleryFact(
                kind = "session",
                prefix = "27 songs without a break on Sunday.",
                highlight = "",
                suffix = "",
                small = "It began with Tidewater and ended with Coastline",
                artworkKeys = listOf(20, 300, 301, 303, 302, 304, 305, 20, 306, 300, 20).map(::key),
            ),
        )
        val calMins = mapOf(1 to 130, 2 to 48, 3 to 168, 4 to 96, 5 to 142, 6 to 54, 7 to 22)
        val calArts = mapOf(1 to key(301), 2 to key(300), 3 to key(20), 4 to key(302), 5 to key(20), 6 to key(305), 7 to key(303))
        val memories = listOf(
            EncoreGalleryMemory("Winter Signal", "Nova Ferreira", key(310), grey = true),
            EncoreGalleryMemory("Copper Rain", "Rue Akari", key(311), grey = true),
            EncoreGalleryMemory("Ivory Hours", "Lune Park", key(312), grey = false),
            EncoreGalleryMemory("Moth & Mooring", "Isla Varga", key(313), grey = true),
            EncoreGalleryMemory("Glow Worms", "Mina Sol", key(314), grey = true),
        )
        val coins = listOf(
            EncoreGalleryCoin("100", "hours", "gold", "reached 2 December"),
            EncoreGalleryCoin("1,000", "plays", "silver", "reached 18 November"),
            EncoreGalleryCoin("50", "artists", "copper", "reached 30 October"),
        )
        val fanArts = listOf(304, 305, 306, 300, 20, 301, 302, 303, 210).map(::key)
        val closeup = if (closeOpen) {
            EncoreGalleryCloseup(
                title = "Coastline",
                byLine = "Nova Ferreira \u00b7 number 1 this week",
                artworkKey = key(20),
                listened = "3 h 12 m",
                plays = "62",
                songsValue = "11",
                songsLabel = "of 11 songs",
                firstDay = "Tue",
            )
        } else null

        val override = EncoreGalleryOverride(
            focusBand = band,
            toneColor = RiffRedesignEncore.defaultTone,
            periodLabel = "Last week \u00b7 30 Nov \u2013 6 Dec",
            listenedHours = 11,
            listenedMinutes = 42,
            songsCount = 38,
            albumsCount = 13,
            artistsCount = 21,
            playsCount = 212,
            changeHighlight = "2 h 05 m more",
            changeTail = "than the week before",
            goalProgress = 0.78f,
            goalWords = "11 h 42 m of your 15-hour goal",
            ringArtworkKey = key(20),
            heapItems = heapItems,
            closeup = closeup,
            biggestDayHeading = "Thursday was your biggest day",
            biggestDaySub = "2 h 48 m, nearly a quarter of the week",
            weekDays = weekDays,
            hourHeading = "Your hour is 11 pm",
            hourSub = "Most of what you played between 11 and midnight was Coastline",
            hourValues = listOf(6, 3, 1, 0, 0, 0, 0, 2, 8, 10, 6, 4, 7, 9, 6, 5, 8, 12, 14, 16, 20, 26, 30, 34),
            peakHour = 23,
            clockArtworkKey = key(20),
            facts = facts,
            topItems = topItems,
            topTotalCount = 13,
            newBadgeIndex = 1,
            calendarMonthName = "December",
            calendarLeadEmpties = 1,
            calendarDaysCount = 31,
            calendarDayMinutes = calMins,
            calendarDayArt = calArts,
            calendarSelectedDay = 3,
            memoriesSubtitle = "Played often in October, not once since",
            memories = memories,
            coinsHeading = "3 coins so far",
            coins = coins,
            nextCoinSub = "14 days in a row with at least ten minutes of music",
            nextCoinValue = "14",
            nextCoinUnit = "days in a row",
            nextCoinFill = 0.62f,
            nextCoinCopy = "9 days so far.\nFive more and it is struck.",
            fanArtworkKeys = fanArts,
        )
        val navKey = "nav-encore-${band.name}-$closeOpen"
        val snap = base.copy(
            currentRoute = WorkspaceRoute.Encore,
            navigationEntry = NavEntry(WorkspaceRoute.Encore, RouteArgs(origin = RailSection.Library), navKey),
            navigationKeys = setOf(navKey),
            currentTrack = barTrack,
            playWhenReady = true,
            isPlaying = true,
        )
        return snap to override
    }

    /**
     * Track 11 (T11.1): Video player fixtures (`16-video-watch`, `lyrics`, `theater`, `clean`, `settings`).
     * Uses `16-video.html` placeholder strings in test fixtures only (zero placeholder strings in `desktop/src/main`).
     */
    fun videoPlayerFixture(
        host: DesktopHost,
        mode: VideoPlayerMode = VideoPlayerMode.Watch,
        sideTab: VideoSideTab = VideoSideTab.UpNext,
        cleanMode: Boolean = false,
        settingsOpen: Boolean = false,
        showStoryboardPreview: Boolean = false,
    ): Pair<HostSnapshot, VideoGalleryOverride> {
        val base = homeSnapshot(host)
        val artRepo = host.artworkRepository
        fun key(seed: Int): String = cover(artRepo, seed).second?.key ?: "art-seed-$seed"
        val mainTrack = song(artRepo, "vid-run-static", "Run the Static (Official Video)", "Kito Mae", "Night Signals", 261_000L, 211)
        val queueRows = listOf(
            VideoGalleryQueueRow("Run the Static (Official Video)", "Kito Mae", "4:21", key(211), isVideo = true, playing = true),
            VideoGalleryQueueRow("Lantern Season", "Mina Sol", "4:12", key(210), isVideo = false),
            VideoGalleryQueueRow("Fever Garden (Live at Harbour Hall)", "Rue Akari", "5:40", key(212), isVideo = true),
            VideoGalleryQueueRow("Undertow", "Low Orbit", "3:52", key(213), isVideo = false),
            VideoGalleryQueueRow("Velvet Engine (Official Video)", "Dax Okoro", "3:58", key(215), isVideo = true),
            VideoGalleryQueueRow("Glass Harbour", "Nova Ferreira", "3:48", key(20), isVideo = false),
            VideoGalleryQueueRow("Second Sun", "Teo Varga", "3:29", key(217), isVideo = false),
            VideoGalleryQueueRow("Paper Lanterns (Visualiser)", "Ines Arca", "3:31", key(214), isVideo = true),
            VideoGalleryQueueRow("Apricot", "Lune Park", "3:16", key(218), isVideo = false),
            VideoGalleryQueueRow("Moth & Mooring", "Isla Varga", "4:02", key(219), isVideo = false),
        )
        val lyricLines = listOf(
            VideoGalleryLyricLine("Switch the dial, the city hums", "past"),
            VideoGalleryLyricLine("Every window a different drum", "past"),
            VideoGalleryLyricLine("Run the static through my veins", "cur"),
            VideoGalleryLyricLine("Hold the signal, hold the rain", "future"),
            VideoGalleryLyricLine("We were never on the air", "future"),
            VideoGalleryLyricLine("Just two voices anywhere", "future"),
            VideoGalleryLyricLine("Run the static", "future"),
        )
        val ticks = listOf(24, 62, 100, 138, 180, 212).map { it / 261f }
        val override = VideoGalleryOverride(
            mode = mode,
            sideTab = sideTab,
            cleanMode = cleanMode,
            settingsOpen = settingsOpen,
            showStoryboardPreview = showStoryboardPreview,
            showModeToggle = true,
            title = "Run the Static (Official Video)",
            artist = "Kito Mae",
            metaLine = "120M views \u00b7 2026 \u00b7 Night Signals",
            theaterSub = "Kito Mae \u00b7 Night Signals",
            likeCount = "212K",
            timeLabel = "2:01 / 4:21",
            chapterLabel = "Verse",
            progressFraction = 0.463f,
            bufferedFraction = 0.643f,
            chapterFractions = ticks,
            previewFraction = 140f / 261f,
            previewTimeLabel = "2:20",
            previewChapterLabel = "Chorus",
            captionSung = "Run the static ",
            captionRest = "through my veins",
            playingFrom = "Kito Mae Radio",
            queueRows = queueRows,
            lyricLines = lyricLines,
            qualityLabel = "1080p",
            useStagePlaceholder = true,
        )
        val navKey = "nav-video-${mode.name}-${sideTab.name}-$cleanMode-$settingsOpen"
        val snap = base.copy(
            currentRoute = WorkspaceRoute.VideoPlayer,
            navigationEntry = NavEntry(WorkspaceRoute.VideoPlayer, RouteArgs(origin = null), navKey),
            navigationKeys = setOf(navKey),
            currentTrack = mainTrack,
            playWhenReady = true,
            isPlaying = true,
            volume = 0.72f,
            videoQuality = "1080p",
            musicPlaybackRate = 1f,
        )
        return snap to override
    }
}
