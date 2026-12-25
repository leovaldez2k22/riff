package com.musicglass.personal.watch

import android.content.Context
import android.os.Build
import android.os.CancellationSignal
import android.view.textclassifier.TextClassificationManager
import android.view.textclassifier.TextLanguage
import android.view.translation.TranslationCapability
import android.view.translation.TranslationContext
import android.view.translation.TranslationManager
import android.view.translation.TranslationRequest
import android.view.translation.TranslationRequestValue
import android.view.translation.TranslationResponse
import android.view.translation.TranslationResponseValue
import android.view.translation.TranslationSpec
import android.view.translation.Translator
import androidx.annotation.RequiresApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import com.musicglass.personal.R
import com.musicglass.personal.string
import com.musicglass.personal.uiHaptic
import java.util.Locale
import java.util.concurrent.Executor
import java.util.function.Consumer
import kotlin.coroutines.resume
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/** What turns lines into another language, and says which one a text is in. */
internal interface TextTurner {
    /** The language of [text] as "de"; null where that cannot be told. */
    suspend fun languageOf(text: String): String?
    /** [lines] from [from] to [to], as many as there were; null when it cannot be done here. */
    suspend fun turned(lines: List<String>, from: String, to: String): List<String>?
}

/** Nothing here could translate the text. */
internal class NotTranslated : Exception("Not translated")

/**
 * What people wrote, in the phone's language and in its place. Only Android's own translator is asked (Android 12 and later),
 * which works on the phone: nothing is sent anywhere, and no language is loaded for it. Where the phone has none, or not that
 * language, [translated] fails and [TranslateLine] opens Google Translate instead, as Riff did before.
 */
@Stable internal class WatchTranslations(private val turner: TextTurner, private val languages: () -> List<String> = { phoneLanguages() }) {
    constructor(context: Context) : this(PhoneTurner(context.applicationContext))
    private val done = kept<String>(); private val foreign = kept<Boolean>()
    private fun <V> kept() = object : LinkedHashMap<Pair<String, String>, V>(16, .75f, true) { override fun removeEldestEntry(eldest: MutableMap.MutableEntry<Pair<String, String>, V>?) = size > KEPT }
    private fun key(text: String) = languages().firstOrNull().orEmpty() to text

    /** [text] in the phone's language, from the last time when it was asked for before. */
    suspend fun translated(text: String): Result<String> {
        known(text)?.let { return Result.success(it) }
        val key = key(text); val lines = text.split('\n'); val worded = lines.indices.filter { at -> lines[at].any(Char::isLetter) }
        if (key.first.isEmpty() || worded.isEmpty()) return Result.failure(NotTranslated())
        val answer = try { turner.languageOf(text)?.takeIf { it != key.first }?.let { from -> turner.turned(worded.map(lines::get), from, key.first) } } catch (e: CancellationException) { throw e } catch (_: Exception) { null }
        if (answer == null || answer.size != worded.size) return Result.failure(NotTranslated())
        // Empty lines and lines of signs stay where they are.
        val all = lines.toMutableList(); worded.forEachIndexed { at, line -> all[line] = answer[at] }
        return Result.success(all.joinToString("\n").also { synchronized(done) { done[key] = it } })
    }
    /** The translation, if there was one already. */
    fun known(text: String): String? = synchronized(done) { done[key(text)] }
    /** Whether [text] is in none of the phone's languages. A phone that cannot tell says yes: then the user decides. */
    suspend fun isForeign(text: String): Boolean { if (text.none(Char::isLetter)) return false
        val key = key(text); synchronized(foreign) { foreign[key] }?.let { return it }
        val from = try { turner.languageOf(text) } catch (e: CancellationException) { throw e } catch (_: Exception) { null }
        return (from == null || from !in languages()).also { synchronized(foreign) { foreign[key] = it } } }

    companion object {
        private const val KEPT = 200
        @Volatile private var shared: WatchTranslations? = null
        /** The one for all of Watch, so that a text is translated once. */
        fun of(context: Context): WatchTranslations = shared ?: synchronized(this) { shared ?: WatchTranslations(context).also { shared = it } }
    }
}
/** The languages the phone is set to, the first one first. */
internal fun phoneLanguages(): List<String> { val all = android.os.LocaleList.getDefault(); return (0 until all.size()).map { all[it].plain() }.ifEmpty { listOf(Locale.getDefault().plain()) }.distinct() }
/** "id" also where Java still says "in". */
private fun Locale.plain() = toLanguageTag().substringBefore('-')

/** Android's own translator and its own way to tell languages apart, both on the phone. */
private class PhoneTurner(private val context: Context) : TextTurner {
    override suspend fun languageOf(text: String): String? = withContext(Dispatchers.Default) {
        val told = context.getSystemService(TextClassificationManager::class.java)?.textClassifier?.detectLanguage(TextLanguage.Request.Builder(text.take(ENOUGH)).build()) ?: return@withContext null
        if (told.localeHypothesisCount == 0) return@withContext null
        told.getLocale(0).takeIf { told.getConfidenceScore(it) >= SURE }?.language?.takeIf { it.isNotEmpty() && it != "und" } }

    override suspend fun turned(lines: List<String>, from: String, to: String): List<String>? = if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) null else withTimeoutOrNull(PATIENCE_MS) { asked(lines, from, to) }

    @RequiresApi(Build.VERSION_CODES.S) private suspend fun asked(lines: List<String>, from: String, to: String): List<String>? {
        val manager = context.getSystemService(TranslationManager::class.java) ?: return null; val text = TranslationSpec.DATA_FORMAT_TEXT
        val way = runInterruptible(Dispatchers.IO) { manager.getOnDeviceTranslationCapabilities(text, text) }.firstOrNull { it.state == TranslationCapability.STATE_ON_DEVICE && it.sourceSpec.locale.language == from && it.targetSpec.locale.language == to } ?: return null
        val translator = suspendCancellableCoroutine<Translator?> { waits -> manager.createOnDeviceTranslator(TranslationContext.Builder(way.sourceSpec, way.targetSpec).build(), HERE, Consumer<Translator?> { made -> if (waits.isActive) waits.resume(made) else made?.destroy() }) } ?: return null
        try {
            val request = TranslationRequest.Builder().setTranslationRequestValues(lines.map { TranslationRequestValue.forText(it) }).build()
            val answer = suspendCancellableCoroutine<TranslationResponse?> { waits -> val stop = CancellationSignal(); waits.invokeOnCancellation { stop.cancel() }
                translator.translate(request, stop, HERE, Consumer<TranslationResponse?> { came -> if (waits.isActive && (came == null || came.isFinalResponse)) waits.resume(came) }) } ?: return null
            if (answer.translationStatus != TranslationResponse.TRANSLATION_STATUS_SUCCESS) return null
            val values = answer.translationResponseValues
            return lines.indices.map { at -> values[at]?.takeIf { it.statusCode == TranslationResponseValue.STATUS_SUCCESS }?.text?.toString() ?: return null }
        } finally { translator.destroy() }
    }
    private companion object { const val ENOUGH = 600; const val SURE = .5f; const val PATIENCE_MS = 12_000L; val HERE = Executor { it.run() } }
}

/** The [links] of [text] in its [translation]: each where its words stand there too. YouTube shortens what an address says, so without this it would lead nowhere. */
internal fun linksAfter(text: String, links: List<WatchTextLink>, translation: String): List<WatchTextLink> { var from = 0
    return links.sortedBy { it.from }.mapNotNull { link -> if (link.from < 0 || link.to > text.length || link.from >= link.to) return@mapNotNull null
        val words = text.substring(link.from, link.to); val at = translation.indexOf(words, from).takeIf { it >= 0 } ?: return@mapNotNull null
        from = at + words.length; WatchTextLink(at, from, link.url) } }

/**
 * The way to the translation of [text] and back. It shows only under what is in another language than the phone's. [onToggle] is
 * called once the translation is there, so with [shown] [WatchTranslations.known] always has it; where the phone cannot
 * translate, Google Translate opens with the text and nothing changes here.
 */
@Composable internal fun TranslateLine(text: String, shown: Boolean, onToggle: () -> Unit) {
    val context = LocalContext.current; val all = remember(context) { WatchTranslations.of(context) }; val scope = rememberCoroutineScope()
    var offered by remember(text) { mutableStateOf(shown || all.known(text) != null) }; var waits by remember(text) { mutableStateOf(false) }
    LaunchedEffect(text) { if (!offered) offered = all.isForeign(text) }
    if (!offered && !shown) return
    Row(Modifier.heightIn(min = WatchLook.touch).clickable(enabled = !waits, role = Role.Button) { uiHaptic()
        if (shown) onToggle() else { waits = true; scope.launch { try { all.translated(text).fold({ onToggle() }, { translateWritten(context, text) }) } finally { waits = false } } } }.testTag("watch_translate"), Arrangement.spacedBy(WatchLook.badgePadH), Alignment.CenterVertically) {
        Icon(Icons.Rounded.Translate, null, tint = WatchLook.dim, modifier = Modifier.size(WatchLook.inset))
        Text(string(if (shown) R.string.watch_show_original else if (waits) R.string.watch_translating else R.string.watch_translate), color = WatchLook.dim, style = WatchLook.small) }
}
