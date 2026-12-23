package com.musicglass.personal.watch

import android.media.MediaCodecList
import android.os.Bundle
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import com.musicglass.personal.PlaybackGateway
import com.musicglass.personal.codecName
import java.util.Locale
import kotlinx.coroutines.delay

/** The kinds of picture only this phone's processor can play, not its video chip: they cost battery and stutter. */
internal object SoftKinds { val of: Set<String> by lazy { runCatching { val hard = MediaCodecList(MediaCodecList.REGULAR_CODECS).codecInfos.filter { !it.isEncoder && it.isHardwareAccelerated }.flatMap { it.supportedTypes.toList() }.map(String::lowercase).toSet()
    if (hard.none { it.startsWith("video/") }) emptySet() else mapOf("av01" to "video/av01", "vp9" to "video/x-vnd.on2.vp9").filterValues { it !in hard }.keys }.getOrDefault(emptySet()) } }

/** "1920×1080 · 60 fps · VP9 · Opus", then how it comes and how much waits. */
internal fun facts(stats: Bundle): String = listOf(
    listOfNotNull(stats.getInt("width").takeIf { it > 0 }?.let { "$it×${stats.getInt("height")}" }, stats.getFloat("frames").takeIf { it > 0 }?.let { "${Math.round(it)} fps" }, videoName(stats.getString("videoMime")), codecName(stats.getString("mime"))),
    listOfNotNull(stats.getString("delivery")?.ifEmpty { null }, "%.0f s ahead".format(Locale.ROOT, stats.getLong("bufferAhead") / 1000.0), stats.getLong("bandwidth").takeIf { it > 0 }?.let { "%.1f Mbps".format(Locale.ROOT, it / 1e6) }),
).filter { it.isNotEmpty() }.joinToString("\n") { it.joinToString(" · ") }
private fun videoName(mime: String?) = when { mime == null -> null; mime.contains("vp9") -> "VP9"; mime.contains("av01") -> "AV1"; mime.contains("avc") -> "H.264"; mime.contains("hevc") -> "H.265"; mime.contains("vp8") -> "VP8"; else -> mime.substringAfter('/').uppercase() }

@Composable internal fun WatchFacts(playback: PlaybackGateway, id: String, modifier: Modifier) {
    var said by remember(id) { mutableStateOf("") }
    LaunchedEffect(playback, id) { while (true) { playback.nerdStats()?.let { said = facts(it) }; delay(1_000) } }
    if (said.isNotBlank()) Text(said, color = Color.White, style = WatchLook.length, modifier = modifier.clip(RoundedCornerShape(WatchLook.badgeCorner)).background(WatchLook.badge).padding(horizontal = WatchLook.badgePadH, vertical = WatchLook.badgePadV).testTag("watch_facts"))
}
