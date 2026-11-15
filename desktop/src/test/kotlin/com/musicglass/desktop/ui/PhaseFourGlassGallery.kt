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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import java.io.File

/**
 * Recovery R4.2: one image per quality of the glass family. Three columns (Bright, Dark, White cover backdrops as the
 * shell draws them) each carry one sample of every role, over fine lines so a lens has something to bend.
 */
internal object PhaseFourGlassGallery {
    /** Where the images go, and their raster times for the gallery manifest. */
    var output = File("../artifacts/desktop/gallery/phase4")
    val renderTimes = linkedMapOf<String, Long>()

    /** The roles: three columns (Bright, Dark, White) with one sample of each role, at one quality. */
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
                Box(Modifier.fillMaxSize().riffBackdropSource(backdrop)) {
                    ShellBackdrop({ FixtureTracks.all.first().copy(deckMesh = coverMesh(rgb)) }, quality, Modifier.fillMaxSize())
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
