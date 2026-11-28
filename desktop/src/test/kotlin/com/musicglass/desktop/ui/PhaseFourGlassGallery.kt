package com.musicglass.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Alignment
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.window.Popup
import com.kyant.backdrop.backdrops.LayerBackdrop
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.effects.blur
import com.kyant.backdrop.effects.lens
import com.kyant.backdrop.effects.vibrancy
import java.io.File

/**
 * Recovery R4.2: one image per quality of the glass family. Three columns (Bright, Dark, White cover backdrops as the
 * shell draws them) each carry one sample of every role, over fine lines so a lens has something to bend.
 */
internal object PhaseFourGlassGallery {
    /** Where the images go, and their raster times for the gallery manifest. */
    var output = File("../artifacts/desktop/gallery/phase4")
    val renderTimes = linkedMapOf<String, Long>()

    /** R4.3 Part 1: a pop-up over a page, drawn with the page's own layer, to see which placement path works. */
    fun renderPopupSpike(): File = withOffscreenUi { ui ->
        val file = File(output, "03-popup-host/Spike-Popup.png").apply { parentFile.mkdirs() }
        val scene = ImageComposeScene(1440, 900, Density(1f), ui) {
            RiffTheme(false) {
                RiffShellSurface({ FixtureTracks.all.first() }, GlassQuality.Full) {
                    val backdrop = LocalRiffBackdrop.current
                    Box(Modifier.fillMaxSize()) {
                        Box(Modifier.fillMaxSize().then(if (backdrop != null) Modifier.kyantPageSource(backdrop) else Modifier)) {
                            Column(Modifier.fillMaxSize().padding(48.dp), verticalArrangement = Arrangement.spacedBy(18.dp)) {
                                repeat(3) { row ->
                                    Row(horizontalArrangement = Arrangement.spacedBy(18.dp)) {
                                        repeat(6) { col ->
                                            val r = 40 + row * 70; val g = 60 + col * 30; val b = 120 + col * 12
                                            Box(Modifier.size(190.dp, 130.dp).background(Color(0xFF000000L.toInt() or (r shl 16) or (g shl 8) or b),
                                                RoundedCornerShape(14.dp)))
                                        }
                                    }
                                }
                            }
                        }
                        val page = backdrop?.page
                        if (page != null) {
                            Popup(alignment = Alignment.TopStart, offset = IntOffset(430, 250)) {
                                Box(Modifier.size(320.dp, 230.dp).spikeGlass(page, RoundedCornerShape(28.dp)), contentAlignment = Alignment.TopStart) {
                                    Column(Modifier.padding(20.dp)) {
                                        RiffText("Popup", style = RiffText.sectionHeading)
                                        RiffText("Drawn over the page's own layer", style = RiffText.subtitle, color = RiffColors.muted)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
        try {
            repeat(4) { Snapshot.sendApplyNotifications(); scene.render(it * 16_000_000L).close() }
            val start = System.nanoTime()
            scene.render(5 * 16_000_000L).use { image -> image.encodeToData()!!.use { file.writeBytes(it.bytes) } }
            renderTimes[file.name] = System.nanoTime() - start
            println("RENDERED ${file.name}")
            file
        } finally { scene.close() }
    }

    /** Direct Kyant glass over a layer, for the pop-up spike only. */
    @Composable private fun Modifier.spikeGlass(layer: LayerBackdrop, shape: androidx.compose.ui.graphics.Shape) =
        drawBackdrop(layer, shape = { shape }, effects = {
            vibrancy(); blur(10f); lens(14f, 22f, chromaticAberration = true)
        })

    /** R4.3: the menu images (three backdrops and Solid) and the dialog. */
    fun renderPopupImages(): List<File> = listOf(
        renderPopupImage("Popup-Menu-Bright", 0xFFD5A548, GlassQuality.Full, veil = false),
        renderPopupImage("Popup-Menu-Dark", 0xFF151823, GlassQuality.Full, veil = false),
        renderPopupImage("Popup-Menu-White", 0xFFFFFFFF, GlassQuality.Full, veil = false),
        renderPopupImage("Popup-Dialog-Dark", 0xFF151823, GlassQuality.Full, veil = true),
        renderPopupImage("Popup-Solid", 0xFF151823, GlassQuality.Solid, veil = false),
    )

    private fun renderPopupImage(name: String, rgb: Long, quality: GlassQuality, veil: Boolean): File = withOffscreenUi { ui ->
        val file = File(output, "03-popup-host/$name.png").apply { parentFile.mkdirs() }
        val scene = ImageComposeScene(1280, 800, Density(1f), ui) {
            PopupStage(expanded = true, quality = quality, rgb = rgb, veil = veil)
        }
        try {
            var frame = 0L
            // 45 frames is 750 ms: the settle spring has landed well before the capture.
            repeat(45) { Snapshot.sendApplyNotifications(); scene.render(frame++ * 16_666_667L).close(); kotlinx.coroutines.delay(6) }
            val start = System.nanoTime()
            scene.render(frame * 16_666_667L).use { image -> image.encodeToData()!!.use { file.writeBytes(it.bytes) } }
            renderTimes[file.name] = System.nanoTime() - start
            println("RENDERED ${file.name}")
            file
        } finally { scene.close() }
    }

    /** R4.3: M46 (the unfold) and M49 (the dialog arriving over its veil) at 0, 25, 50 and 100 %. */
    fun renderPopupStrips(): List<File> = listOf(
        PhaseFourGallery.renderMotionStrip("M46-unfold", IntSize(720, 560), durationMs = 320, folder = "03-popup-host") { trigger ->
            PopupStage(expanded = trigger, quality = GlassQuality.Full, rgb = 0xFF151823, veil = false)
        },
        PhaseFourGallery.renderMotionStrip("M49-dialog", IntSize(720, 560), durationMs = 320, folder = "03-popup-host") { trigger ->
            PopupStage(expanded = trigger, quality = GlassQuality.Full, rgb = 0xFF151823, veil = true)
        },
    ).also { renderTimes.putAll(PhaseFourGallery.renderTimes) }

    /**
     * A page of Home's shelves inside the shell, recorded for the pop-up's layer, with the glass menu (or a dialog) over
     * it. Mirrors what the host does inside `DesktopWorkspace`: the page is the recorded node, the pop-up is not.
     */
    @Composable
    private fun PopupStage(expanded: Boolean, quality: GlassQuality, rgb: Long, veil: Boolean) {
        RiffTheme(false) {
            // The user's own glass settings, as the app provides them: full intensity, frosted at 10 %.
            CompositionLocalProvider(LocalGlassStyle provides desktopGlassStyle(quality)) {
            RiffShellSurface({ FixtureTracks.all.first().copy(deckMesh = coverMesh(rgb)) }, quality) {
                val backdrop = LocalRiffBackdrop.current
                Box(Modifier.fillMaxSize()) {
                    Box(Modifier.fillMaxSize().then(if (backdrop != null) Modifier.kyantPageSource(backdrop) else Modifier)) {
                        BoxWithConstraints(Modifier.fillMaxSize()) {
                            val density = androidx.compose.ui.platform.LocalDensity.current
                            val anchorX = with(density) { maxWidth.toPx() } * .42f
                            val anchorY = with(density) { maxHeight.toPx() } * .26f
                            HomeShelves()
                            // The ⋮ the menu opens from, so the picture shows where the unfold starts.
                            Box(Modifier.offset(with(density) { (anchorX - 6f).toDp() }, with(density) { (anchorY - 52f).toDp() })
                                .size(36.dp).background(Color.White.copy(alpha = .14f), androidx.compose.foundation.shape.CircleShape),
                                contentAlignment = Alignment.Center) {
                                RiffIcon(RiffIcons.More, tint = RiffColors.white)
                            }
                            if (backdrop != null) {
                                if (veil) {
                                    RiffGlassPopup(expanded = expanded, onDismissRequest = {}, anchor = null, veil = true,
                                        width = 420.dp, paneTitle = "Remove from library") {
                                        RiffGlassMenuTitle("Remove from library?")
                                        RiffText("Cinnamon Girl leaves your library. You can add it back at any time.",
                                            style = RiffText.body, color = RiffColors.muted, maxLines = 3,
                                            modifier = Modifier.padding(horizontal = RiffMenu.edge, vertical = 4.dp))
                                        Row(Modifier.fillMaxWidth().padding(horizontal = RiffMenu.edge, vertical = 10.dp),
                                            horizontalArrangement = Arrangement.End) {
                                            Box(Modifier.height(36.dp).padding(horizontal = 6.dp), contentAlignment = Alignment.Center) {
                                                RiffText("Cancel", style = RiffText.rowTitle, color = RiffColors.muted)
                                            }
                                            Box(Modifier.height(36.dp).padding(horizontal = 6.dp), contentAlignment = Alignment.Center) {
                                                RiffText("Remove", style = RiffText.rowTitle, color = RiffColors.pink)
                                            }
                                        }
                                    }
                                } else {
                                    RiffGlassPopup(expanded = expanded, onDismissRequest = {},
                                        anchor = Rect(anchorX, anchorY, anchorX + 24f, anchorY + 24f),
                                        placement = PopupPlacement.Below, paneTitle = "Song options", clearPlayerBar = false) {
                                        RiffGlassMenuTitle("Cinnamon Girl")
                                        RiffGlassMenuRow("Play next", RiffIcons.Next, onClick = {})
                                        RiffGlassMenuRow("Add to queue", RiffIcons.Queue, onClick = {})
                                        RiffGlassMenuRow("Add to playlist", RiffIcons.Add, onClick = {})
                                        RiffGlassMenuDivider()
                                        RiffGlassMenuRow("Download song", RiffIcons.Download, onClick = {})
                                        RiffGlassMenuRow("Remove from queue", RiffIcons.Close, onClick = {})
                                    }
                                }
                            }
                        }
                    }
                }
            }
            }
        }
    }

    /** Two shelves of album tiles with straight bands across them, so a lens has edges to bend. */
    @Composable
    private fun HomeShelves() {
        Column(Modifier.fillMaxSize().padding(40.dp), verticalArrangement = Arrangement.spacedBy(24.dp)) {
            RiffText("Home", style = RiffText.largeTitle)
            Column(verticalArrangement = Arrangement.spacedBy(20.dp)) {
                listOf("Evening rotation", "Made for you").forEachIndexed { shelf, title ->
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        RiffText(title, style = RiffText.sectionHeading)
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                            repeat(5) { col ->
                                // The gallery's own fixture songs: no invented titles or artists.
                                val song = FixtureTracks.all[(shelf * 5 + col) % FixtureTracks.all.size]
                                Column(Modifier.weight(1f)) {
                                    Box(Modifier.fillMaxWidth().aspectRatio(1f).clip(RoundedCornerShape(16.dp))
                                        .background(song.dominantColor)) {
                                        Box(Modifier.matchParentSize().background(
                                            Brush.linearGradient(listOf(Color.White.copy(alpha = .22f), Color.Transparent))))
                                        // A straight band across the cover: the lens edge bends it visibly.
                                        Box(Modifier.fillMaxWidth().height(12.dp).offset(y = 44.dp)
                                            .background(Color.White.copy(alpha = .34f)))
                                    }
                                    Spacer(Modifier.height(8.dp))
                                    RiffText(song.title, style = RiffText.subtitle)
                                    RiffText(song.artist, style = RiffText.subtitle, color = RiffColors.muted)
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    /**
     * The roles: three columns (Bright, Dark, White) with one sample of each role, at one quality.
     */
    fun renderRoles(): List<File> = GlassQuality.entries.map { quality ->
        val file = File(output, "02-glass-kit/Roles-${quality.name}-1440x900.png").apply { parentFile.mkdirs() }
        withOffscreenUi { ui ->
            val scene = ImageComposeScene(1440, 900, Density(1f), ui) {
                RiffTheme(false) {
                    Box(Modifier.fillMaxSize().background(RiffColors.ink)) {
                        Row(Modifier.fillMaxSize()) {
                            RoleColumn(0xFF151823, quality)
                            RoleColumn(0xFFD5A548, quality)
                            RoleColumn(0xFFFFFFFF, quality)
                        }
                    }
                }
            }
            try {
                repeat(4) { Snapshot.sendApplyNotifications(); scene.render(it * 16_000_000L).close() }
                val start = System.nanoTime()
                scene.render(5 * 16_000_000L).use { image -> image.encodeToData()!!.use { file.writeBytes(it.bytes) } }
                renderTimes[file.name] = System.nanoTime() - start
                println("RENDERED ${file.name}")
                file
            } finally { scene.close() }
        }
    }

    /** A 6x6 artwork grid around one cover colour: flat colour has nothing for a lens to bend. */
    private fun coverMesh(rgb: Long): IntArray {
        val r = (rgb shr 16) and 0xff; val g = (rgb shr 8) and 0xff; val b = rgb and 0xff
        return IntArray(36) { index ->
            val f = if (((index / 6) + (index % 6)) % 2 == 0) 1f else .82f
            (0xFF shl 24) or ((r * f).toInt() shl 16) or ((g * f).toInt() shl 8) or (b * f).toInt()
        }
    }

    @Composable
    private fun RoleColumn(rgb: Long, quality: GlassQuality) {
        val backdrop = rememberRiffBackdrop()
        CompositionLocalProvider(LocalRiffBackdrop provides backdrop, LocalGlassStyle provides desktopGlassStyle(quality)) {
            Box(Modifier.fillMaxHeight().width(480.dp)) {
                // The shell's own backdrop plus fine lines, so a lens has something to bend (the phone's proof pattern).
                Box(Modifier.fillMaxSize().kyantBackdropSource(backdrop)) {
                    ShellBackdrop({ FixtureTracks.all.first().copy(deckMesh = coverMesh(rgb)) }, quality, modifier = Modifier.fillMaxSize())
                    androidx.compose.foundation.Canvas(Modifier.fillMaxSize()) {
                        val step = 12f
                        var y = 0f
                        while (y < size.height) {
                            drawLine(Color.White.copy(alpha = .16f), androidx.compose.ui.geometry.Offset(0f, y),
                                androidx.compose.ui.geometry.Offset(size.width, y), strokeWidth = 2f)
                            y += step
                        }
                    }
                }
                Column(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    // Chrome: a wide pill (440 dp here, so three columns fit the 1440 image).
                    Box(Modifier.width(440.dp).height(64.dp).riffGlass(RiffGlassRole.Chrome), contentAlignment = Alignment.Center) {
                        RiffText("Chrome")
                    }
                    Column(Modifier.width(320.dp).height(140.dp).riffGlass(RiffGlassRole.Card).padding(16.dp)) {
                        RiffText("Card", style = RiffText.sectionHeading)
                        RiffText("A card's heading and one line under it", style = RiffText.subtitle, color = RiffColors.muted)
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(44.dp).riffGlass(RiffGlassRole.Pill), contentAlignment = Alignment.Center) {
                            RiffIcon(RiffIcons.Shuffle, tint = RiffColors.white)
                        }
                        Box(Modifier.height(44.dp).riffGlass(RiffGlassRole.Pill).padding(horizontal = 20.dp), contentAlignment = Alignment.Center) {
                            RiffText("Shuffle")
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Box(Modifier.height(34.dp).riffGlass(RiffGlassRole.Chip, tint = Color.White.copy(alpha = .92f)).padding(horizontal = 14.dp), contentAlignment = Alignment.Center) {
                            RiffText("All", style = RiffText.subtitle, color = RiffColors.ink)
                        }
                        Box(Modifier.height(34.dp).riffGlass(RiffGlassRole.Chip).padding(horizontal = 14.dp), contentAlignment = Alignment.Center) {
                            RiffText("Chill", style = RiffText.subtitle)
                        }
                    }
                    Box(Modifier.width(280.dp).height(42.dp).riffGlass(RiffGlassRole.Field), contentAlignment = Alignment.CenterStart) {
                        RiffText("Search", style = RiffText.subtitle, color = RiffColors.muted, modifier = Modifier.padding(horizontal = 14.dp))
                    }
                    Column(Modifier.width(260.dp).riffGlass(RiffGlassRole.Popup).padding(vertical = 6.dp)) {
                        listOf("Add to queue", "Add to playlist", "Download song").forEachIndexed { index, label ->
                            if (index == 2) Box(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp)
                                .height(1.dp).background(RiffMenu.dividerColor))
                            Row(Modifier.fillMaxWidth().height(36.dp).padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                                RiffText(label, style = RiffText.subtitle)
                            }
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
                        // Control: switches on and off, a slider at 40 %, and a two-option segmented control.
                        Box(Modifier.width(44.dp).height(24.dp).riffGlass(RiffGlassRole.Control)) {
                            Box(Modifier.align(Alignment.CenterEnd).padding(end = 2.dp).size(20.dp)
                                .background(RiffColors.white, androidx.compose.foundation.shape.CircleShape))
                        }
                        Box(Modifier.width(44.dp).height(24.dp).riffGlass(RiffGlassRole.Control)) {
                            Box(Modifier.align(Alignment.CenterStart).padding(start = 2.dp).size(20.dp)
                                .background(RiffColors.muted, androidx.compose.foundation.shape.CircleShape))
                        }
                        Box(Modifier.width(120.dp).height(24.dp).riffGlass(RiffGlassRole.Control)) {
                            Box(Modifier.align(Alignment.CenterStart).padding(start = 2.dp).offset(x = 40.dp).size(28.dp)
                                .background(RiffColors.white, androidx.compose.foundation.shape.CircleShape))
                        }
                        Box(Modifier.height(30.dp).riffGlass(RiffGlassRole.Control).padding(horizontal = 4.dp), contentAlignment = Alignment.Center) {
                            Row(Modifier.fillMaxHeight(), verticalAlignment = Alignment.CenterVertically) {
                                Box(Modifier.riffGlass(RiffGlassRole.Control, RoundedCornerShape(50)).padding(horizontal = 10.dp, vertical = 4.dp)) {
                                    RiffText("Calm", style = RiffText.subtitle)
                                }
                                RiffText("Quick", style = RiffText.subtitle, color = RiffColors.muted, modifier = Modifier.padding(horizontal = 10.dp))
                            }
                        }
                    }
                }
            }
        }
    }


}
