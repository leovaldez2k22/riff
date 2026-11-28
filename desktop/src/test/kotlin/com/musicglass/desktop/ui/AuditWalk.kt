@file:OptIn(androidx.compose.ui.InternalComposeUiApi::class)
package com.musicglass.desktop

import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.input.pointer.PointerButtons
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntSize
import kotlinx.coroutines.delay
import kotlinx.serialization.json.*
import java.io.File

/**
 * Owner, 22 November 2026 (overnight): the walk through every page that replaced the live-window pass, because computer
 * use cannot reach a development window. Each screen of [AuditSweep] is composed at 1280 x 800 and 125 %, every
 * clickable on it is pressed in a fresh scene, and whatever the press opens in place (a menu, a pop-up, a settings page,
 * a dialog) is saved as a picture and a semantics dump in the sweep's format, so `audit_layout.py` measures it too.
 * A press that throws is recorded. Presses that would sign in (a WebView2 window) or leave the app are skipped; the
 * host is the offline test fixture and the JVM is headless, so no file picker, browser, clipboard or sound is reached.
 */
internal object AuditWalk {
    private val skip = Regex("(?i)sign in|sign-in|manage account|open in browser|minimi[sz]e|maximi[sz]e|close riff|^close$|export|choose|save image|folder|change picture|browse|^copy")
    private val size = IntSize(1280, 800)
    private const val SCALE = 1.25f

    private fun nodes(scene: ImageComposeScene): List<SemanticsNode> {
        fun walk(node: SemanticsNode): List<SemanticsNode> = listOf(node) + node.children.flatMap(::walk)
        return scene.semanticsOwners.flatMap { walk(it.unmergedRootSemanticsNode) }
    }

    private fun label(node: SemanticsNode): String {
        val c = node.config
        val own = c.getOrNull(SemanticsProperties.ContentDescription)?.joinToString(" ")
            ?: c.getOrNull(SemanticsProperties.Text)?.joinToString(" ") { it.text }
        if (!own.isNullOrBlank()) return own
        fun texts(n: SemanticsNode): List<String> = (n.config.getOrNull(SemanticsProperties.Text)?.map { it.text } ?: emptyList()) +
            (n.config.getOrNull(SemanticsProperties.ContentDescription) ?: emptyList()) + n.children.flatMap(::texts)
        return texts(node).joinToString(" ").take(60).ifBlank { "?" }
    }

    private fun texts(scene: ImageComposeScene) = nodes(scene).mapNotNull { n ->
        n.config.getOrNull(SemanticsProperties.Text)?.joinToString(" ") { it.text }?.takeIf(String::isNotBlank) }.toSet()

    private suspend fun settle(scene: ImageComposeScene, frames: Int, start: Long): Long {
        var frame = start
        repeat(frames) { Snapshot.sendApplyNotifications(); scene.render(frame++ * 16_000_000L).close(); delay(2) }
        return frame
    }

    private fun scene(host: DesktopHost, snapshot: HostSnapshot, ui: kotlin.coroutines.CoroutineContext) =
        ImageComposeScene((size.width * SCALE).toInt(), (size.height * SCALE).toInt(), Density(SCALE), ui) {
            AuditSweep.Window(host, snapshot, size, 74_000L)
        }

    fun walk(host: DesktopHost, output: File, only: String?): JsonArray {
        val log = mutableListOf<JsonObject>()
        // The sidebar, top bar and player bar are on every page: each of their buttons (and any label seen before) is
        // pressed once, on the first page that shows it.
        val pressed = mutableSetOf<String>()
        val screens = AuditSweep.screens(host).filterKeys { (only == null || it in only.split(',')) &&
            it !in setOf("HomeTall", "LibraryTall", "MiniCompact", "MiniExpanded") }
        for ((name, snapshot) in screens) withOffscreenUi { ui ->
            // One scene per page, rebuilt only after a press that changed what it shows: rebuilding is the slow part.
            var s = scene(host, snapshot, ui)
            var frame = settle(s, 40, 0)
            var base = texts(s)
            var dirty = false
            try {
                // The clickables of the page as it first appears, in reading order.
                val targets = nodes(s).filter { it.config.contains(SemanticsActions.OnClick) }
                    .map { label(it) to it.boundsInRoot }
                    .filter { (_, b) -> b.width > 1f && b.height > 1f && b.center.x in 0f..size.width * SCALE && b.center.y in 0f..size.height * SCALE }
                    .distinctBy { it.first + "@" + it.second.center.x.toInt() / 8 + "," + it.second.center.y.toInt() / 8 }
                println("WALK $name ${targets.size} targets")
                for ((index, target) in targets.withIndex()) {
                    val (what, bounds) = target
                    if (skip.containsMatchIn(what)) { log += buildJsonObject { put("screen", name); put("target", what); put("result", "skipped") }; continue }
                    if (!pressed.add(what)) continue
                    val routeBefore = host.state.value.currentRoute
                    val entry = try {
                        if (dirty) { s.close(); s = scene(host, snapshot, ui); frame = settle(s, 30, 0); base = texts(s); dirty = false }
                        s.sendPointerEvent(PointerEventType.Press, bounds.center, buttons = PointerButtons(isPrimaryPressed = true))
                        s.sendPointerEvent(PointerEventType.Release, bounds.center, buttons = PointerButtons())
                        frame = settle(s, 24, frame)
                        val after = texts(s)
                        val appeared = after - base
                        if (appeared.isNotEmpty() || (base - after).isNotEmpty()) dirty = true
                        val route = host.state.value.currentRoute
                        buildJsonObject {
                            put("screen", name); put("target", what); put("appeared", appeared.size)
                            if (route != routeBefore) put("route", route.name)
                            if (appeared.size >= 2) {
                                val stem = "$name--${"%03d".format(index)}-${what.replace(Regex("[^A-Za-z0-9]+"), "_").take(40)}"
                                val png = File(output, "$stem.png").apply { parentFile.mkdirs() }
                                s.render(frame * 16_000_000L).use { image -> image.encodeToData()!!.use { png.writeBytes(it.bytes) } }
                                File(output, "$stem.json").writeText(buildJsonObject {
                                    put("name", stem); put("width", size.width); put("height", size.height); put("scale", SCALE)
                                    put("quality", snapshot.glassQuality.name); put("nodes", AuditSweep.dump(s))
                                }.toString())
                                put("shot", stem)
                                put("sample", JsonArray(appeared.take(6).map(::JsonPrimitive)))
                            }
                            put("result", "ok")
                        }
                    } catch (error: Throwable) {
                        dirty = true
                        buildJsonObject { put("screen", name); put("target", what); put("result", "threw"); put("error", "${error::class.simpleName}: ${error.message}".take(300)) }
                    }
                    log += entry
                    println("WALK-PRESS $name #$index ${entry["result"]} ${what.take(50)}")
                    // A press that navigated the host is put back, so the next press starts from the page as rendered.
                    if (host.state.value.currentRoute != routeBefore) host.dispatch(DesktopCommand.SetRoute(routeBefore))
                }
            } finally { s.close() }
        }
        return JsonArray(log)
    }

    @JvmStatic fun main(args: Array<String>) {
        val output = File(args.first()); output.mkdirs()
        val fixtures = DesktopHostTestFixture(); fixtures.before()
        try {
            val log = walk(fixtures.create(enableDataLayer = true), output, args.getOrNull(1))
            File(output, "walk.json").writeText(log.toString())
            println("WALK-DONE presses=${log.size} threw=${log.count { it.jsonObject["result"]?.jsonPrimitive?.content == "threw" }}")
        } finally { fixtures.after() }
        println("WALK-WINDOWS ${java.awt.Window.getWindows().size}")
        kotlin.system.exitProcess(0)
    }
}
