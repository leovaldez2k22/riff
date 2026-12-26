package com.musicglass.desktop

import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import java.io.File
import java.io.IOException
import java.net.URI
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption

/*
 * Owner, 26 December 2026: Riff for Windows says when a newer version is out, as the phone does. It reads the public
 * GitHub release list and opens the release page; the user downloads and runs the installer. Nothing is downloaded or
 * installed here: the signed pipeline (DesktopUpdateClient, DesktopUpdatePipeline) stays unused until it has a key, a
 * feed and a tested installer step.
 */

/** A published Riff for Windows: its version and its page on GitHub. */
internal data class WindowsRelease(val version: UpdateVersion, val page: String)

internal const val WINDOWS_RELEASE_HOST = "api.github.com"
internal const val WINDOWS_RELEASE_FEED = "https://$WINDOWS_RELEASE_HOST/repos/leovaldez2k22/riff/releases?per_page=20"
internal const val MAX_WINDOWS_RELEASE_FEED_BYTES = 2 * 1024 * 1024
private val releasePage = Regex("""https://github\.com/leovaldez2k22/riff/releases/tag/[A-Za-z0-9._-]{1,64}""")
private val installerName = Regex("""Riff-(\d+\.\d+\.\d+)\.msi""")

/**
 * The newest published Windows version in GitHub's release list, or null when it lists none. The version is the
 * installer's own, not the tag's: `v0.50.1` carried the 0.50.0 installer, and `v0.50.1-windows` the 0.50.1 one. Drafts,
 * prereleases and releases without an installer do not count. Throws [IOException] when the answer is not a list.
 */
internal fun newestWindowsRelease(body: String): WindowsRelease? {
    val list = try { Json.parseToJsonElement(body) } catch (error: IllegalArgumentException) { throw IOException("release list", error) }
    if (list !is JsonArray) throw IOException("release list")
    return list.mapNotNull { entry ->
        val release = entry as? JsonObject ?: return@mapNotNull null
        if (release.flag("draft") || release.flag("prerelease")) return@mapNotNull null
        val page = release.text("html_url")?.takeIf(releasePage::matches) ?: return@mapNotNull null
        val version = (release["assets"] as? JsonArray).orEmpty().mapNotNull { asset ->
            (asset as? JsonObject)?.text("name")?.let(installerName::matchEntire)?.let { UpdateVersion.parse(it.groupValues[1]) }
        }.maxOrNull() ?: return@mapNotNull null
        WindowsRelease(version, page)
    }.maxByOrNull { it.version }
}

private fun JsonObject.text(key: String) = (this[key] as? JsonPrimitive)?.takeIf { it.isString }?.content
private fun JsonObject.flag(key: String) = (this[key] as? JsonPrimitive)?.booleanOrNull == true

/** Reads the release list over HTTPS from GitHub only: no cookie, no account and not the installed version. */
internal suspend fun fetchWindowsReleases(): String = UpdateHttpCollector(
    UpdateHttpClient(UpdateRoutePolicy(setOf(WINDOWS_RELEASE_HOST)), userAgent = "Riff-update-check"), MAX_WINDOWS_RELEASE_FEED_BYTES,
).collect(URI(WINDOWS_RELEASE_FEED), mapOf("Accept" to "application/vnd.github+json")).bytes.toString(Charsets.UTF_8)

/** A small file in Riff's folder, replaced whole, so an interrupted write never leaves half of one. */
internal fun saveUpdateFile(file: File, value: String) {
    val directory = file.absoluteFile.parentFile.toPath()
    Files.createDirectories(directory)
    val temporary = Files.createTempFile(directory, "update-", ".tmp")
    try {
        Files.writeString(temporary, value)
        try {
            Files.move(temporary, file.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
        } catch (_: AtomicMoveNotSupportedException) {
            Files.move(temporary, file.toPath(), StandardCopyOption.REPLACE_EXISTING)
        }
    } finally {
        Files.deleteIfExists(temporary)
    }
}

/**
 * Asks GitHub for the newest Windows version: by itself on the first start of a day (and once a day while Riff stays
 * open), and whenever **Check now** is pressed. What it found is kept, so the pop-up needs no connection next time.
 *
 * [installedApp] is false for a copy run from the source: it never asks by itself. [held] is Data saver on a metered
 * network. Constructing it reads one small file, so it is made off the UI thread.
 */
internal class WindowsUpdateChecker(
    directory: File,
    val installed: UpdateVersion?,
    private val installedApp: Boolean,
    private val today: () -> Long = { java.time.LocalDate.now().toEpochDay() },
    private val held: () -> Boolean = { false },
    private val fetch: suspend () -> String = ::fetchWindowsReleases,
) {
    private val file = File(directory, "update-check.json")
    private val lock = Mutex()
    private var askedDay: Long? = null

    /** Settings, About: whether Riff asks by itself. On unless switched off. */
    var enabled by mutableStateOf(true)
        private set
    /** The newest version known to be newer than this one. */
    var available by mutableStateOf<DesktopUpdateNotice.Newer?>(null)
        private set
    /** True while GitHub is being asked. */
    var checking by mutableStateOf(false)
        private set

    init {
        runCatching {
            if (file.isFile && file.length() <= 4096) {
                val saved = Json.parseToJsonElement(file.readText()) as JsonObject
                enabled = (saved["enabled"] as? JsonPrimitive)?.booleanOrNull ?: true
                askedDay = (saved["askedDay"] as? JsonPrimitive)?.longOrNull
                val version = saved.text("version")?.let(UpdateVersion::parse)
                val page = saved.text("page")?.takeIf(releasePage::matches)
                if (version != null && page != null) available = newer(WindowsRelease(version, page))
            }
        }
    }

    private fun newer(release: WindowsRelease?): DesktopUpdateNotice.Newer? =
        release?.takeIf { installed != null && it.version > installed }?.let { DesktopUpdateNotice.Newer(it.version.toString(), "", it.page) }

    suspend fun changeEnabled(value: Boolean) {
        enabled = value
        lock.withLock { save() }
    }

    /** The automatic check. A day counts as asked once GitHub has answered, so a start without a connection asks again. */
    suspend fun checkIfDue() {
        if (!enabled || !installedApp || installed == null) return
        lock.withLock {
            if (askedDay == today() || withContext(Dispatchers.IO) { held() }) return
            ask()
        }
    }

    /** **Check now**: asks whatever the day and the setting, and says what it found. */
    suspend fun checkNow(): DesktopUpdateNotice = if (installed == null) DesktopUpdateNotice.LocalBuild else lock.withLock { ask() }

    private suspend fun ask(): DesktopUpdateNotice {
        checking = true
        try {
            val body = try { withContext(Dispatchers.IO) { fetch() } } catch (cancel: CancellationException) { throw cancel }
            catch (error: UpdateTransportException) {
                // Refused (GitHub allows an address so many questions an hour) is an answer; no connection is not.
                if (error.code == UpdateTransportError.HTTP_STATUS && error.message.orEmpty().startsWith("HTTP 4")) { askedDay = today(); save() }
                return DesktopUpdateNotice.Unavailable
            } catch (_: IOException) { return DesktopUpdateNotice.Unavailable }
            askedDay = today()
            val newest = try { withContext(Dispatchers.Default) { newestWindowsRelease(body) } } catch (_: IOException) {
                save()
                return DesktopUpdateNotice.Unavailable
            }
            available = newer(newest)
            save()
            return available ?: if (installedApp) DesktopUpdateNotice.Current else DesktopUpdateNotice.LocalBuild
        } finally {
            checking = false
        }
    }

    /** Losing this file only means asking again, so a folder that cannot be written is not an error. */
    private suspend fun save() {
        val text = buildJsonObject {
            put("enabled", enabled); askedDay?.let { put("askedDay", it) }
            available?.let { put("version", it.version); put("page", it.page) }
        }.toString()
        withContext(Dispatchers.IO) { runCatching { saveUpdateFile(file, text) } }
    }
}

/** The app's one checker once it is ready; the holder never changes, so providing it recomposes nothing. */
internal val LocalUpdateChecker = staticCompositionLocalOf<State<WindowsUpdateChecker?>> { mutableStateOf(null) }

/** Opens a release's page in the user's browser. False when Windows could not. */
internal suspend fun openReleasePage(page: String): Boolean = releasePage.matches(page) && withContext(Dispatchers.IO) {
    runCatching { java.awt.Desktop.getDesktop().browse(URI(page)) }.isSuccess
}
