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

    /** The installer's last step runs Riff once with only this argument: it writes the archive and exits, without a window. */
    const val PREPARE_ARGUMENT = "--prepare-class-archive"

    /**
     * D6 (23 December 2026): the archive used to be written as the first whole session ended, so the first launch after
     * each install or update read every class from the jar (46-68 s on the owner's laptop). It cannot ship in the
     * installer: the JVM accepts it only beside the same jar, at the same path and with the same file time. So the
     * installer runs this instead. Riff's classes are loaded, never initialised, and the JVM writes them out as it exits.
     *
     * A JVM that started with an out-of-date archive writes no new one, so after an update the old file is removed and
     * [again] runs the step once more in a fresh process.
     */
    fun prepare(archive: File, again: () -> Unit, appDir: File = archive.absoluteFile.parentFile,
        classPath: List<File> = System.getProperty("java.class.path").orEmpty().split(File.pathSeparatorChar).map(::File),
        minBytes: Long = MIN_WHOLE_ARCHIVE_BYTES): Int = when (check(archive, appDir, minBytes)) {
        Outcome.Kept, Outcome.Failed -> 0
        Outcome.Removed -> { again(); 0 }
        Outcome.WillBeWritten -> load(classNames(classPath), PackagedClassArchive::class.java.classLoader)
    }

    /** Every class of the app in [classPath], Riff's own and Compose's first, so a slow computer still gets those. */
    fun classNames(classPath: List<File>): List<String> = classPath.filter { it.isFile && it.name.endsWith(".jar") }.flatMap { jar ->
        java.util.zip.ZipFile(jar).use { zip ->
            zip.entries().asSequence().map { it.name }.filter { it.endsWith(".class") && !it.startsWith("META-INF/") && !it.endsWith("module-info.class") }
                .map { it.removeSuffix(".class").replace('/', '.') }.filter { name -> RARELY_USED.none(name::startsWith) }.toList()
        }
    }.distinct().sortedBy { name -> FIRST.indexOfFirst(name::startsWith).let { if (it < 0) FIRST.size else it } }

    /**
     * Loads [names], in order, until [budgetMs] is spent; a class that cannot be loaded is passed over. Returns how many were
     * loaded. Several [threads], because the JVM loads far more slowly while it is to write an archive: all 23,000 classes
     * took 94 s on one thread and 34 s on four (24 December 2026). On one, the budget ran out after 14,000 to 22,000 of them,
     * and the first visit to Search read the rest from the jar in one frame of 199 ms.
     */
    fun load(names: List<String>, loader: ClassLoader, budgetMs: Long = PREPARE_BUDGET_MS,
        threads: Int = Runtime.getRuntime().availableProcessors().coerceIn(1, PREPARE_THREADS)): Int {
        val until = System.nanoTime() + budgetMs * 1_000_000L
        val next = java.util.concurrent.atomic.AtomicInteger()
        val loaded = java.util.concurrent.atomic.AtomicInteger()
        List(threads) {
            kotlin.concurrent.thread(name = "class-archive-$it") {
                while (System.nanoTime() < until) {
                    val name = names.getOrNull(next.getAndIncrement()) ?: break
                    try { Class.forName(name, false, loader); loaded.incrementAndGet() } catch (_: Exception) {} catch (_: LinkageError) {}
                }
            }
        }.forEach { it.join() }
        return loaded.get()
    }

    private const val PREPARE_THREADS = 4
    private const val PREPARE_BUDGET_MS = 40_000L
    private val FIRST = listOf("com.musicglass.", "kotlin.", "kotlinx.", "androidx.", "org.jetbrains.", "io.ktor.")
    /** Large libraries that Riff uses rarely (ICU, to spell lyrics in Latin letters) or never; they are read when they are needed. */
    private val RARELY_USED = listOf("com.ibm.icu.", "io.ktor.openapi.", "it.krzeminski.")
}
