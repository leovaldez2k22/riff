package com.musicglass.desktop

import java.io.File

/**
 * Start-up audit (11 December 2026): the installed app's runtime shipped only the JDK's own class-data archive
 * (`classes.jsa`, BOOT-03), so each launch loaded and verified Riff's ~11,000 Kotlin, Compose, Skiko, Ktor and SQLDelight
 * classes from the jars, and each first visit to a page loaded that page's few hundred more on the UI thread (0.2-0.5 s
 * per page, NavigationFirstVisitMeasurement). The packaged launcher now asks the JVM to keep an application archive beside
 * the jars (`-XX:+AutoCreateSharedArchive -XX:SharedArchiveFile=$APPDIR/riff-app.jsa`): the first session writes it as it
 * exits, later launches map those classes ready-made, as the dev run has done since 10 December.
 *
 * Measured with JDK 21.0.12 (11 December 2026): the JVM maps an archive after the app folder has moved (the build folder
 * against the install folder), but it never replaces one that has gone out of date (the jars changed on an update): it
 * runs without it and, the file being read-only, writes no new one. Any process that exits early (a second launch handing
 * over to the first, `--desktop-build-identity`) also writes one if none exists, holding only its few classes. So before
 * anything else, [check] removes an archive that was made for other jars or is too small to be a whole session's; the
 * next session that runs to the end writes a new one. A mapped archive can be deleted on Windows. Nothing here can stop
 * the app: any failure leaves the JVM to run without the archive, as before.
 */
internal object PackagedClassArchive {
    /** A whole session's archive is about 90 MB; an early exit's is a few. */
    const val MIN_WHOLE_ARCHIVE_BYTES = 20L * 1024 * 1024

    /** Set by the packaged launcher (`Riff.cfg`); absent in dev runs and tests. */
    fun configured(): File? = System.getProperty("riff.cds.archive")?.takeIf { it.isNotBlank() }?.let(::File)

    /** The jars the archive was made from: name, size and time of each, so an update's new jars never match. */
    fun fingerprint(appDir: File): String =
        appDir.listFiles { file -> file.isFile && file.name.endsWith(".jar") }.orEmpty().sortedBy { it.name }
            .joinToString("\n") { "${it.name} ${it.length()} ${it.lastModified()}" }

    enum class Outcome { Kept, Removed, WillBeWritten, Failed }

    fun check(archive: File, appDir: File = archive.absoluteFile.parentFile, minBytes: Long = MIN_WHOLE_ARCHIVE_BYTES): Outcome = runCatching {
        val key = File(archive.path + ".key")
        val current = fingerprint(appDir)
        when {
            !archive.exists() -> { key.writeText(current); Outcome.WillBeWritten }
            key.isFile && key.readText() == current && archive.length() >= minBytes -> Outcome.Kept
            else -> {
                archive.setWritable(true)
                check(archive.delete() || !archive.exists()) { "could not remove ${archive.name}" }
                key.writeText(current)
                Outcome.Removed
            }
        }
    }.getOrElse { Outcome.Failed }
}
