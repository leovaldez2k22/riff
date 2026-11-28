package com.musicglass.desktop.sync

import com.musicglass.desktop.DesktopCommand
import com.musicglass.desktop.EqMode
import com.musicglass.desktop.EqualizerConfig
import com.musicglass.desktop.HostSnapshot
import com.musicglass.desktop.ShellBackground
import com.musicglass.desktop.automix.BlendMode
import com.musicglass.sync.CopiedSettings
import kotlin.math.roundToInt
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.floatOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

/**
 * PLAN.md Task 14.8: one-time settings copy between phone and desktop (`CopiedSettings`: background, equalizer,
 * crossfade, Automix). Device settings never sync automatically; unknown keys are skipped safely.
 */
internal object SyncSettingsCopy {
    /** Encodes desktop's selected device settings in the phone's `phoneCopyableSettings` JSON format. */
    fun captureFromDesktop(
        snapshot: HostSnapshot,
        choices: Set<String> = CopiedSettings.names,
    ): Map<String, String> = buildMap {
        if (CopiedSettings.BACKGROUND in choices) {
            put(CopiedSettings.BACKGROUND, ShellBackground.of(snapshot.shellBackground).key)
        }
        if (CopiedSettings.CROSSFADE in choices) {
            put(
                CopiedSettings.CROSSFADE,
                buildJsonObject {
                    put("enabled", snapshot.crossfadeEnabled)
                    put("seconds", (snapshot.blendLengthMs / 1000.0).roundToInt().coerceIn(1, 12))
                    put("mode", snapshot.blendMode.wire)
                }.toString(),
            )
        }
        if (CopiedSettings.AUTOMIX in choices) {
            put(
                CopiedSettings.AUTOMIX,
                buildJsonObject {
                    put("enabled", snapshot.crossfadeEnabled && snapshot.blendMode == BlendMode.Automix)
                    put("mode", snapshot.blendMode.wire)
                }.toString(),
            )
        }
        if (CopiedSettings.EQUALIZER in choices) {
            val eq = snapshot.equalizerConfig
            put(
                CopiedSettings.EQUALIZER,
                buildJsonObject {
                    put("enabled", eq.enabled)
                    put("mode", eq.mode.key)
                    put("preset", eq.preset)
                    put("toneX", eq.toneX)
                    put("toneY", eq.toneY)
                    put("focused", eq.focused)
                    put("balance", eq.balance.toDouble())
                    put("manual", buildJsonArray { eq.manual.forEach { add(kotlinx.serialization.json.JsonPrimitive(it.toDouble())) } })
                }.toString(),
            )
        }
    }

    /**
     * Converts incoming copied settings (from the phone) into [DesktopCommand]s. Unknown keys or malformed
     * payloads are skipped without failing the rest of the copy.
     */
    fun commandsForIncoming(
        values: Map<String, String>,
        current: HostSnapshot,
    ): List<DesktopCommand> {
        val commands = mutableListOf<DesktopCommand>()

        values[CopiedSettings.BACKGROUND]?.let { rawKey ->
            val matched = ShellBackground.entries.firstOrNull { it.key == rawKey }
            if (matched != null) {
                commands += DesktopCommand.SetShellBackground(matched.key)
            }
        }

        var nextMode = current.blendMode
        var nextDurationMs = current.blendLengthMs
        var nextCrossfade = current.crossfadeEnabled
        var blendChanged = false

        values[CopiedSettings.CROSSFADE]?.let { raw ->
            runCatching { Json.parseToJsonElement(raw).jsonObject }.getOrNull()?.let { o ->
                o["enabled"]?.jsonPrimitive?.booleanOrNull?.let { nextCrossfade = it; blendChanged = true }
                o["seconds"]?.jsonPrimitive?.intOrNull?.takeIf { it in 1..12 }?.let {
                    nextDurationMs = it * 1000
                    blendChanged = true
                }
                o["mode"]?.jsonPrimitive?.contentOrNull?.let { wire ->
                    BlendMode.entries.firstOrNull { it.wire == wire }?.let {
                        nextMode = it
                        blendChanged = true
                    }
                }
            }
        }

        values[CopiedSettings.AUTOMIX]?.let { raw ->
            runCatching { Json.parseToJsonElement(raw).jsonObject }.getOrNull()?.let { o ->
                val enabled = o["enabled"]?.jsonPrimitive?.booleanOrNull
                val modeWire = o["mode"]?.jsonPrimitive?.contentOrNull
                val parsedMode = modeWire?.let { w -> BlendMode.entries.firstOrNull { it.wire == w } }
                if (enabled == true) {
                    nextCrossfade = true
                    nextMode = BlendMode.Automix
                    blendChanged = true
                } else if (parsedMode != null) {
                    nextMode = parsedMode
                    blendChanged = true
                } else if (enabled == false && nextMode == BlendMode.Automix) {
                    nextMode = BlendMode.Crossfade
                    blendChanged = true
                }
            }
        }

        if (blendChanged) {
            commands += DesktopCommand.SetBlend(nextMode, nextDurationMs, nextCrossfade)
        }

        values[CopiedSettings.EQUALIZER]?.let { raw ->
            runCatching { Json.parseToJsonElement(raw).jsonObject }.getOrNull()?.let { o ->
                val base = current.equalizerConfig
                val enabled = o["enabled"]?.jsonPrimitive?.booleanOrNull ?: base.enabled
                val mode = o["mode"]?.jsonPrimitive?.contentOrNull
                    ?.let { key -> EqMode.entries.firstOrNull { it.key == key } } ?: base.mode
                val preset = o["preset"]?.jsonPrimitive?.contentOrNull?.take(64) ?: base.preset
                val toneX = o["toneX"]?.jsonPrimitive?.intOrNull?.coerceIn(-5, 5) ?: base.toneX
                val toneY = o["toneY"]?.jsonPrimitive?.intOrNull?.coerceIn(-5, 5) ?: base.toneY
                val focused = o["focused"]?.jsonPrimitive?.booleanOrNull ?: base.focused
                val balance = o["balance"]?.jsonPrimitive?.floatOrNull
                    ?.takeIf(Float::isFinite)?.coerceIn(-1f, 1f) ?: base.balance
                val manual = runCatching {
                    val arr = o["manual"]?.jsonArray ?: JsonArray(emptyList())
                    if (arr.size == 7) {
                        arr.map { el ->
                            el.jsonPrimitive.doubleOrNull?.toFloat()?.takeIf(Float::isFinite)?.coerceIn(-12f, 12f)
                                ?: return@runCatching null
                        }
                    } else null
                }.getOrNull() ?: base.manual
                commands += DesktopCommand.SetEqualizer(
                    EqualizerConfig(
                        enabled = enabled,
                        mode = mode,
                        toneX = toneX,
                        toneY = toneY,
                        focused = focused,
                        manual = manual,
                        preset = preset,
                        balance = balance,
                    ),
                )
            }
        }

        return commands
    }
}
