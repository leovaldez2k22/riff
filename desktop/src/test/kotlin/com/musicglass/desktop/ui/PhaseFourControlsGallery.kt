package com.musicglass.desktop

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Alignment
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import java.io.File

/**
 * Recovery R4.4: the liquid controls in the gallery. Three columns (the same Bright, Dark and White shell backdrops the
 * role family uses) carry every control at each quality; the strips show the switch's travel, the segmented pill's
 * glide and the sidebar lens; the last image is today's Settings screen, drawn with the new faces without an edit.
 */
internal object PhaseFourControlsGallery {
    var output = File("../artifacts/desktop/gallery/phase4")
    val renderTimes = linkedMapOf<String, Long>()

    /** `Controls-{Full,Frost,Solid}`: switches, three sliders and a vertical one, a segmented control and a chip row. */
    fun renderControls(): List<File> = GlassQuality.entries.map { quality -> renderControls(quality) }

    private fun renderControls(quality: GlassQuality): File = withOffscreenUi { ui ->
        val file = File(output, "04-liquid-controls/Controls-${quality.name}.png").apply { parentFile.mkdirs() }
        val scene = ImageComposeScene(1440, 900, Density(1f), ui) {
            RiffTheme(false) {
                CompositionLocalProvider(LocalGlassStyle provides desktopGlassStyle(quality)) {
                    Box(Modifier.fillMaxSize().background(RiffColors.ink)) {
                        Row(Modifier.fillMaxSize()) {
                            ControlColumn(0xFFD5A548, quality)
                            ControlColumn(0xFF151823, quality)
                            ControlColumn(0xFFFFFFFF, quality)
                        }
                    }
                }
            }
        }
        try {
            repeat(40) { index -> Snapshot.sendApplyNotifications(); scene.render(index * 16_666_667L).close(); kotlinx.coroutines.delay(4) }
            val start = System.nanoTime()
            scene.render(41 * 16_666_667L).use { image -> image.encodeToData()!!.use { file.writeBytes(it.bytes) } }
            renderTimes[file.name] = System.nanoTime() - start
            println("RENDERED ${file.name}")
            file
        } finally {
            scene.close()
        }
    }

    @Composable
    private fun ControlColumn(rgb: Long, quality: GlassQuality) {
        val backdrop = rememberRiffBackdrop()
        CompositionLocalProvider(LocalRiffBackdrop provides backdrop) {
            Box(Modifier.fillMaxHeight().width(480.dp)) {
                Box(Modifier.fillMaxSize().kyantBackdropSource(backdrop)) {
                    ShellBackdrop({ FixtureTracks.all.first().copy(deckMesh = coverMesh(rgb)) }, quality, modifier = Modifier.fillMaxSize())
                    Canvas(Modifier.fillMaxSize()) {
                        var y = 0f
                        while (y < size.height) {
                            drawLine(Color.White.copy(alpha = .14f), Offset(0f, y), Offset(size.width, y), strokeWidth = 2f)
                            y += 12f
                        }
                    }
                }
                Column(Modifier.fillMaxSize().padding(20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    RiffText("Liquid controls", style = RiffText.sectionHeading)
                    // Switches, on and off, beside their labels.
                    ControlCard {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            RiffText("Wifi", style = RiffText.body, modifier = Modifier.weight(1f))
                            RiffLiquidSwitch(checked = true)
                        }
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            RiffText("Bluetooth", style = RiffText.body, modifier = Modifier.weight(1f))
                            RiffLiquidSwitch(checked = false)
                        }
                    }
                    // Three sliders at 0, 40 and 100 %, then a vertical one at 60 %.
                    ControlCard {
                        listOf(0f to "0 %", .4f to "40 %", 1f to "100 %").forEach { (fraction, label) ->
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Box(Modifier.weight(1f).height(32.dp), contentAlignment = Alignment.Center) {
                                    LiquidSliderFace(fraction, held = false)
                                }
                                RiffText(label, style = RiffText.subtitle, color = RiffColors.muted,
                                    modifier = Modifier.width(48.dp).padding(start = 10.dp))
                            }
                        }
                        Row(Modifier.height(140.dp), horizontalArrangement = Arrangement.spacedBy(16.dp),
                            verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.width(32.dp).fillMaxHeight(), contentAlignment = Alignment.Center) {
                                LiquidSliderFace(.6f, held = false, orientation = LiquidSliderOrientation.Vertical)
                            }
                            RiffText("Volume, vertical", style = RiffText.subtitle, color = RiffColors.muted)
                        }
                    }
                    // A three-option segmented control and the category chips.
                    RiffSegmented(listOf("Low", "High", "Lossless"), 0, {}, "gallery_seg")
                    RiffChipGroup(listOf("All", "Chill", "Focus"), 0, {})
                }
            }
        }
    }

    @Composable
    private fun ControlCard(content: @Composable ColumnScope.() -> Unit) {
        RiffGlassSurface(RiffGlassRole.Card, Modifier.fillMaxWidth()) {
            Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp), content = content)
        }
    }

    /** M31 (off → on), M30 (the pill from the first option to the third) and M12 (the lens down four items). */
    fun renderStrips(): List<File> = listOf(
        PhaseFourGallery.renderMotionStrip("M31-switch", IntSize(260, 120), durationMs = 240, folder = "04-liquid-controls") { trigger ->
            Stage {
                Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
                    RiffLiquidSwitch(checked = trigger)
                }
            }
        },
        PhaseFourGallery.renderMotionStrip("M30-segmented", IntSize(420, 120), durationMs = 260, folder = "04-liquid-controls") { trigger ->
            Stage {
                Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.Center) {
                    Box(Modifier.padding(horizontal = 24.dp)) {
                        RiffSegmented(listOf("Low", "High", "Lossless"), if (trigger) 2 else 0, {}, "gallery_seg")
                    }
                }
            }
        },
        PhaseFourGallery.renderMotionStrip("M12-lens", IntSize(280, 300), durationMs = 260, folder = "04-liquid-controls") { trigger ->
            Stage(cover = 0xFFD5A548, quality = GlassQuality.Full) { TabLensDemo(selected = if (trigger) 3 else 0) }
        },
    ).also { renderTimes.putAll(PhaseFourGallery.renderTimes) }

    @Composable
    private fun Stage(cover: Long = 0xFF151823, quality: GlassQuality = GlassQuality.Full, content: @Composable () -> Unit) {
        RiffTheme(false) {
            CompositionLocalProvider(LocalGlassStyle provides desktopGlassStyle(quality)) {
                RiffShellSurface({ FixtureTracks.all.first().copy(deckMesh = coverMesh(cover)) }, quality) {
                    Box(Modifier.fillMaxSize()) { content() }
                }
            }
        }
    }

    @Composable
    private fun TabLensDemo(selected: Int) {
        val bounds = (0 until 4).map { index -> Rect(0f, (24 + index * 62).toFloat(), 200f, (24 + index * 62 + 48).toFloat()) }
        // The sidebar's own glass panel, recorded for its lens: the lens bends the panel, never the page under it.
        val panel = rememberRiffBackdrop()
        Box(Modifier.fillMaxSize()) {
            Box(Modifier.matchParentSize().kyantBackdropSource(panel).background(
                androidx.compose.ui.graphics.Brush.verticalGradient(listOf(Color(0xFF7A3E5C), Color(0xFF2E4B73)))))
            CompositionLocalProvider(LocalRiffBackdrop provides panel) {
                // The lens is behind the labels: the selection sits under its item, not over its words.
                RiffSidebarLens(bounds, selected, Modifier.offset(x = 24.dp))
                Column(Modifier.padding(24.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    repeat(4) { index ->
                        Box(Modifier.width(200.dp).height(48.dp), contentAlignment = Alignment.CenterStart) {
                            RiffText(listOf("Home", "Search", "Library", "Settings")[index], style = RiffText.body,
                                modifier = Modifier.padding(start = 20.dp))
                        }
                    }
                }
            }
        }
    }

    /** A 6x6 cover in one colour with a lighter checker, so the lens and the tracks have something to bend. */
    private fun coverMesh(rgb: Long): IntArray {
        val r = (rgb shr 16) and 0xff; val g = (rgb shr 8) and 0xff; val b = rgb and 0xff
        return IntArray(36) { index ->
            val f = if (((index / 6) + (index % 6)) % 2 == 0) 1f else .82f
            (0xFF shl 24) or ((r * f).toInt() shl 16) or ((g * f).toInt() shl 8) or (b * f).toInt()
        }
    }

    /** Today's Settings screen, Appearance section, with the liquid faces and no screen edit. */
    fun renderSettingsToday(): File = withOffscreenUi { ui ->
        val file = File(output, "04-liquid-controls/Settings-today.png").apply { parentFile.mkdirs() }
        val scene = ImageComposeScene(1280, 900, Density(1f), ui) {
            RiffTheme(false) {
                CompositionLocalProvider(LocalGlassStyle provides desktopGlassStyle(GlassQuality.Full)) {
                    RiffShellSurface({ FixtureTracks.all.first() }, GlassQuality.Full) {
                        SettingsStage(DesktopSettings(), {}, initialSection = SettingsSection.Appearance)
                    }
                }
            }
        }
        try {
            repeat(45) { index -> Snapshot.sendApplyNotifications(); scene.render(index * 16_666_667L).close(); kotlinx.coroutines.delay(4) }
            val start = System.nanoTime()
            scene.render(46 * 16_666_667L).use { image -> image.encodeToData()!!.use { file.writeBytes(it.bytes) } }
            renderTimes[file.name] = System.nanoTime() - start
            println("RENDERED ${file.name}")
            file
        } finally {
            scene.close()
        }
    }
}
