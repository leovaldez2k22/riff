package com.musicglass.personal

import android.app.Application
import android.content.Context
import android.content.res.Resources
import androidx.annotation.PluralsRes
import androidx.annotation.StringRes
import java.util.Locale
import javax.xml.parsers.DocumentBuilderFactory
import org.w3c.dom.Element

/**
 * Where every sentence and label the app shows or speaks comes from (Q13): res/values/strings.xml, read through
 * the application's resources so that a change of language reaches text made outside a screen as well - a
 * notification, an error raised by a repository, a queue subtitle.
 *
 * Words the code compares or looks things up by ("Songs", "Add to queue") stay literals; [keyLabel] gives the
 * text to show for one.
 */
internal object AppStrings {
    @Volatile private var resources: Resources? = null
    fun install(source: Resources) { resources = source }

    fun text(@StringRes id: Int, args: Array<out Any?>): String {
        val source = resources ?: return DefaultStrings.text(id, args)
        return if (args.isEmpty()) source.getString(id) else source.getString(id, *args)
    }
    fun quantity(@PluralsRes id: Int, count: Int, args: Array<out Any?>): String {
        val source = resources ?: return DefaultStrings.quantity(id, count, args)
        return source.getQuantityString(id, count, *args)
    }
}

internal fun string(@StringRes id: Int, vararg args: Any?): String = AppStrings.text(id, args)
/** "1 song", "3 songs": [count] chooses the form and is the first thing the text can show. */
internal fun quantity(@PluralsRes id: Int, count: Int, vararg args: Any?): String = AppStrings.quantity(id, count, arrayOf(count, *args))

class RiffApplication : Application() {
    override fun attachBaseContext(base: Context) { super.attachBaseContext(base); AppStrings.install(resources) }

    private var role = ProcessRole.Main

    /**
     * Q15A: every process records its own uncaught exceptions; the main process also reads, off the main thread,
     * how earlier processes ended. Neither waits for anything or sends anything.
     */
    override fun onCreate() {
        super.onCreate()
        role = processRole(getProcessName(), packageName)
        StartupDiagnostics.installTraceFile(this, role.name.lowercase())
        CrashRecorder.install(this, role)
        // Before anyone can ask for a picture: a widget or a headset button starts the app without its window.
        if (role == ProcessRole.Main) configureArtworkLoader(this)
        // The preference files the first frames read are parsed while the activity is still being made.
        if (role == ProcessRole.Main) warmStartupPreferences(this)
        if (role == ProcessRole.Main) Edition.appStarted(this)
        if (role == ProcessRole.Main) Thread({ runCatching { recordProcessExits(this) } }, "riff-exit-records").start()
    }

    /** Android wants memory back: only caches that are a convenience are dropped ([trimProcessMemory]). */
    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (role == ProcessRole.Main) trimProcessMemory(level)
    }
}

/**
 * The default text, read from strings.xml itself. Only a test that runs without Android reaches this: the
 * file is on the test classpath and never in the app. StringResourcesTest holds it to what Android returns.
 */
internal object DefaultStrings {
    /** Watch keeps the words of its larger parts apart; an edition without them has no such file. */
    private val WATCH_PARTS = listOf("history", "player", "places", "channels", "lists", "video", "find", "talk", "pages", "accounts", "more14")
    private val names: Map<Int, String> by lazy {
        (R.string::class.java.fields.asSequence() + R.plurals::class.java.fields.asSequence()).associate { it.getInt(null) to it.name }
    }
    private val entries: Map<String, Map<String, String>> by lazy {
        val loader = DefaultStrings::class.java.classLoader
        val shared = checkNotNull(loader?.getResourceAsStream("strings.xml")) { "Strings were asked for before the application started" }
        val streams = listOfNotNull(shared, loader.getResourceAsStream("edition.xml"), loader.getResourceAsStream("watch.xml"), loader.getResourceAsStream("jellyfin.xml"), loader.getResourceAsStream("playlist_link.xml")) + WATCH_PARTS.mapNotNull { loader.getResourceAsStream("watch_$it.xml") }
        buildMap {
            for (stream in streams) {
                val root = stream.use { DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(it).documentElement }
                val nodes = root.childNodes
                for (i in 0 until nodes.length) {
                    val node = nodes.item(i) as? Element ?: continue
                    when (node.tagName) {
                        "string" -> put(node.getAttribute("name"), mapOf("other" to unescape(node.textContent)))
                        "plurals" -> put(node.getAttribute("name"), buildMap {
                            val items = node.getElementsByTagName("item")
                            for (j in 0 until items.length) (items.item(j) as Element).let { put(it.getAttribute("quantity"), unescape(it.textContent)) }
                        })
                    }
                }
            }
        }
    }
    private fun raw(id: Int, quantity: String): String {
        val forms = entries.getValue(names.getValue(id))
        return forms[quantity] ?: forms.getValue("other")
    }
    fun text(id: Int, args: Array<out Any?>): String = raw(id, "other").let { if (args.isEmpty()) it else String.format(Locale.getDefault(), it, *args) }
    fun quantity(id: Int, count: Int, args: Array<out Any?>): String = String.format(Locale.getDefault(), raw(id, if (count == 1) "one" else "other"), *args)

    /** What the resource compiler does to the text between the tags, for the forms this file uses. */
    private fun unescape(text: String): String {
        val body = if (text.length >= 2 && text.startsWith('"') && text.endsWith('"')) text.substring(1, text.length - 1) else text
        val out = StringBuilder()
        var i = 0
        while (i < body.length) {
            val c = body[i]
            if (c == '\\' && i + 1 < body.length) {
                when (val next = body[i + 1]) {
                    'n' -> out.append('\n'); 't' -> out.append('\t')
                    'u' -> { out.append(body.substring(i + 2, i + 6).toInt(16).toChar()); i += 4 }
                    else -> out.append(next)
                }
                i += 2
            } else { out.append(c); i++ }
        }
        return out.toString()
    }
}
