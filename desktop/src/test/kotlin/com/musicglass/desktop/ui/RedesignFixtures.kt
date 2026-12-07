package com.musicglass.desktop

import androidx.compose.ui.graphics.Color
import com.musicglass.data.PageState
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

    /** Shell + Home fixture snapshot matching `01-home-top.png`. */
    fun homeSnapshot(host: DesktopHost): HostSnapshot {
        val repo = host.artworkRepository
        val nowPlaying = song(repo, "rd-now-1", "Glass Harbour", "Nova Ferreira", "Coastline", 228_000L, seed = 20)
        val dialNames = listOf(
            "Night Drive", "Velvet Room", "Paper Moons", "Low Tide", "Static Bloom",
            "Neon Psalms", "Coastline", "Afterglow Club", "Soft Machines",
        )
        val pins = dialNames.mapIndexed { i, title ->
            val (url, _) = cover(repo, i)
            ProviderHomeCard(title, "Mix", url, videoId = "rd_dial_%03d".format(i))
        }
        val quickPicks = listOf(
            "Glass Harbour" to "Nova Ferreira \u00b7 4.1M plays",
            "Paper Lanterns" to "The Quiet Hours \u00b7 812K plays",
            "Run the Static" to "Kito Mae \u00b7 2.3M plays",
            "Cold Water Gospel" to "Ines Arca \u00b7 310K plays",
            "Halfway Home" to "Low Orbit \u00b7 1.2M plays",
            "Saint Avenue" to "Maru & the Lights \u00b7 96K plays",
            "Velvet Engine" to "Dax Okoro \u00b7 5.7M plays",
            "Small Hours" to "Lune Park \u00b7 440K plays",
            "Overpass" to "Teo Varga \u00b7 2.0M plays",
            "Sugar Static" to "Mina Sol \u00b7 7.4M plays",
            "Northern Line" to "The Quiet Hours \u00b7 1.1M plays",
            "Honey, Slowly" to "Ines Arca \u00b7 650K plays",
            "Last Light Bus" to "Kito Mae \u00b7 3.3M plays",
            "Fever Garden" to "Rue Akari \u00b7 210K plays",
            "Weather Song" to "Low Orbit \u00b7 980K plays",
            "Silver Mouth" to "Nova Ferreira \u00b7 1.6M plays",
        ).mapIndexed { i, (t, s) ->
            val (url, _) = cover(repo, i + 20)
            ProviderHomeCard(t, s, url, videoId = "rd_pick_%03d".format(i))
        }
        val listenAgain = listOf(
            "Tidal" to "Mina Sol", "Northbound" to "Teo Varga", "Halflight" to "Album \u00b7 Lune Park",
            "Orchard" to "Ines Arca", "Cinder" to "Rue Akari", "Mirrorball" to "Dax Okoro",
            "Lantern" to "The Quiet Hours", "Static Bloom" to "Kito Mae",
        ).mapIndexed { i, (t, s) ->
            val (url, _) = cover(repo, i + 40)
            ProviderHomeCard(t, s, url, videoId = "rd_again_%03d".format(i))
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
            speedDialPins = pins.take(9),
            encoreMixes = mixes,
            libraryTracks = emptyList(),
        )
    }
}
