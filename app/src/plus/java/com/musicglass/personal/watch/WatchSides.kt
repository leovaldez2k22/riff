package com.musicglass.personal.watch

import com.musicglass.personal.ListenShows
import com.musicglass.personal.QuietStart
import androidx.compose.runtime.DisposableEffect
import androidx.compose.foundation.Image
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.layout.ContentScale
import com.musicglass.personal.AppShortcut
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.filterNotNull
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.IntSize
import com.musicglass.personal.OtherSide
import java.time.LocalDate
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.withContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.Dispatchers
import com.musicglass.personal.rememberMotionPolicy
import com.musicglass.personal.AccessibilitySettings
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.runtime.withFrameNanos
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.key
import android.graphics.Bitmap
import android.content.Context
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.runtime.staticCompositionLocalOf
import com.musicglass.personal.GlassMotion
import com.musicglass.personal.Ink
import com.musicglass.personal.LocalMotionPolicy
import com.musicglass.personal.LocalOtherSide
import com.musicglass.personal.LocalSideDoor
import com.musicglass.personal.LocalStartCovered
import com.musicglass.personal.SideDoor
import com.musicglass.personal.SharedLinkInbox
import kotlinx.coroutines.flow.combine
import android.content.res.Configuration

internal enum class AppSide { Listen, Watch }

private const val SIDE_PREFS = "watch"
internal fun savedSide(context: Context): AppSide = context.getSharedPreferences(SIDE_PREFS, Context.MODE_PRIVATE).getString("side", null).let { name -> AppSide.entries.firstOrNull { it.name == name } ?: AppSide.Listen }
internal fun saveSide(context: Context, side: AppSide) = context.getSharedPreferences(SIDE_PREFS, Context.MODE_PRIVATE).edit().putString("side", side.name).apply()

/** A television has no finger to answer the chooser with, and is there to be watched. */
internal fun onTelevision(context: Context): Boolean = context.resources.configuration.uiMode and Configuration.UI_MODE_TYPE_MASK == Configuration.UI_MODE_TYPE_TELEVISION
/** The side an opened Riff begins with: where it was left, unless the user chose one. */
internal fun firstSide(context: Context): AppSide = if (WatchInbox.value != null || KidsMode.on(context) || onTelevision(context) && WatchChoices(context).onlySide == null) AppSide.Watch else WatchChoices(context).onlySide ?: when (WatchChoices(context).pick(WatchPick.Start)) { 1 -> AppSide.Listen; 2 -> AppSide.Watch; else -> savedSide(context) }

/** The chooser stands before the app when it opens: always when the user wants to be asked, and once on the first start with two sides. A link or a shortcut knows its side. */
internal fun asksFirst(context: Context, choices: WatchChoices): Boolean = choices.onlySide == null && !onTelevision(context) && !KidsMode.on(context) && (choices.pick(WatchPick.Start) == 3 || !context.getSharedPreferences(SIDE_PREFS, Context.MODE_PRIVATE).getBoolean("side_asked", false)) &&
    WatchInbox.value == null && SharedLinkInbox.pending.value == null && SharedLinkInbox.shortcut.value == null && SharedLinkInbox.syncPair.value == null
/** What the first start was told: [last], to open the side that was left from then on; otherwise it asks again. */
internal fun saveAsked(context: Context, choices: WatchChoices, last: Boolean) { val prefs = context.getSharedPreferences(SIDE_PREFS, Context.MODE_PRIVATE)
    if (!prefs.getBoolean("side_asked", false)) { prefs.edit().putBoolean("side_asked", true).apply(); if (!last) choices.set(WatchPick.Start, 3) } }
/** One showing of the chooser. [cross]: leaves the side that shows; null before the app has begun. */
private class SideQuestion(val cross: (() -> Unit)?, val first: Boolean, val intro: Boolean) { val motion = ChooserMotion(if (intro) 0f else Intro.DONE) }
/** Plays the intro again, and then asks; its answer crosses as told. Null where it cannot be shown. */
internal val LocalIntro = staticCompositionLocalOf<((cross: () -> Unit) -> Unit)?> { null }

/** Makes the next crossing to Listen one without a shower, which opens at its settings: the account is kept there. */
internal val LocalQuietly = staticCompositionLocalOf<(() -> Unit)?> { null }

/** Notes a crossing and says how long its meteor shower is: in full, or short after the first of the day when that was asked for. */
internal fun meteorLength(context: Context, choices: WatchChoices, today: Long = LocalDate.now().toEpochDay()): Float {
    val prefs = context.getSharedPreferences(SIDE_PREFS, Context.MODE_PRIVATE); val again = prefs.getLong("meteor_day", -1) == today; prefs.edit().putLong("meteor_day", today).apply()
    return if (again && choices.on(WatchSwitch.MeteorsBrief)) METEOR_SHORT_MS else METEOR_MS
}

/**
 * The two sides of the app. Only the one that shows is composed, so neither costs the other anything; where each was is
 * saved while it is away. Between them the old page is swept away by a meteor shower and the new one lands out of it.
 */
@Composable internal fun WatchSides(listen: @Composable () -> Unit, watch: @Composable (toListen: () -> Unit) -> Unit = { WatchApp(it) }) {
    val context = LocalContext.current; val choices = remember(context) { WatchChoices(context) }
    var side by rememberSaveable { mutableStateOf(firstSide(context)) }
    // This stands above both sides, so it asks for their motion settings itself, anew at every crossing.
    val settings = remember(side) { AccessibilitySettings(context) }; val policy = rememberMotionPolicy(settings.reduceMotion, settings.motionPace)
    var shown by remember { mutableStateOf(side) }
    var window by remember { mutableStateOf(IntSize.Zero) }; val seen = remember { Animatable(1f) }; val kept = rememberSaveableStateHolder()
    val page = rememberGraphicsLayer(); val lesser = rememberGraphicsLayer(); var taking by remember { mutableStateOf(false) }; var crossing by remember { mutableStateOf<MeteorCrossing?>(null) }
    /** What became of the chosen side: true under the meteors, false when it simply stands there. */
    var covered by remember { mutableStateOf<Boolean?>(null) }
    var asked by rememberSaveable { mutableStateOf(false) }; var last by rememberSaveable { mutableStateOf(true) }
    val upright = LocalConfiguration.current.let { it.screenHeightDp > it.screenWidthDp }
    // The first start with two sides plays the intro once; it is made for a screen held upright and leaves out who asked for less motion.
    var asking by remember { mutableStateOf(if (!asked && asksFirst(context, choices)) (!context.getSharedPreferences(SIDE_PREFS, Context.MODE_PRIVATE).getBoolean("side_asked", false)).let { SideQuestion(null, it, it && upright && !policy.reduced) } else null) }
    SideEffect { asked = true; ListenShows.now = shown == AppSide.Listen && asking == null }
    var quietly by remember { mutableStateOf(false) }; val door = remember { SideDoor() }
    /** On the very first start the app is put together only once a side is chosen and covers the screen: nothing is to make the film, or the way it opens on the chooser, stumble. */
    val begins = remember { side }; var built by remember { mutableStateOf(false) }
    val held by remember { derivedStateOf { asking?.let { it.cross == null && it.intro && !built && shown == begins } == true } }
    // The same for a crossing: what only warms up for later can wait until the new page has landed.
    val calm = held || crossing != null; DisposableEffect(Unit) { onDispose { QuietStart.hold(false) } }; LaunchedEffect(calm) { if (!calm) delay(LANDED_RESTS_MS); QuietStart.hold(calm) }
    /** One tap on the icon: there at once, with the page that is left going off to its own side. */
    var swiftly by remember { mutableStateOf(false) }; var note by rememberSaveable { mutableStateOf(false) }
    fun go(to: AppSide) { if (to == AppSide.Listen && KidsMode.on(context)) { SharedLinkInbox.pending.value = null; SharedLinkInbox.shortcut.value = null; SharedLinkInbox.syncPair.value = null; return }; if (to != side) door.leaves?.invoke(); side = to; if (choices.onlySide.let { it == null || it == to }) saveSide(context, to); if (quietly && to == AppSide.Listen) SharedLinkInbox.shortcut.value = AppShortcut.Settings }
    val quiet: () -> Unit = { quietly = true }
    /** Between the two settings pages: the page that is left, over the one being put together. */
    var veil by remember { mutableStateOf<Bitmap?>(null) }; val veiled = remember { Animatable(1f) }
    val ask: (() -> Unit) -> Unit = { cross -> if (asking == null && crossing == null) { swiftly = false; note = false; countChooser(context); asking = SideQuestion(cross, false, false) } }
    val swift: (() -> Unit) -> Unit = { cross -> if (asking == null && crossing == null && veil == null) { swiftly = true; cross() } }
    val atOnce = { choices.on(WatchSwitch.OneTap) }
    val intro: ((() -> Unit) -> Unit)? = if (!upright || policy.reduced) null else { cross -> if (asking == null && crossing == null) asking = SideQuestion(cross, false, true) }
    /** The page as it stands on the screen. Null when this phone will not say. */
    suspend fun picture(): Bitmap? { taking = true; repeat(2) { withFrameNanos {} }
        return try { runCatching { page.toImageBitmap().asAndroidBitmap() }.getOrNull() } finally { taking = false } }
    /** The same for the meteors, no larger than they are drawn: a whole one is ten million bytes, handed over in the middle of the flight. */
    suspend fun pieces(): Bitmap? { taking = true; repeat(2) { withFrameNanos {} }
        return try { runCatching { lesser.toImageBitmap().asAndroidBitmap() }.getOrNull()?.let { withContext(Dispatchers.Default) { it.copy(Bitmap.Config.ARGB_8888, false) } } } finally { taking = false } }
    LaunchedEffect(side) {
        if (shown == side) { door.stays?.invoke(); if (seen.value < 1f) seen.animateTo(1f, GlassMotion.timed(GlassMotion.screenMs, policy)); return@LaunchedEffect }
        note = false
        // The shower is made for a screen held upright, and leaves out who asked for less motion.
        val chosen = asking?.motion?.won != null; val quick = swiftly && !chosen; val showers = !quietly && !quick && !policy.reduced && choices.on(WatchSwitch.Meteors) && window.height > window.width
        val old = if (chosen || !showers) null else pieces()
        val shower = if (!showers || (old == null && !chosen)) null else MeteorCrossing(old, back = side == AppSide.Listen, meteorLength(context, choices), settings.lightEffects)
        crossing = shower
        try {
            if (quietly || quick) picture()?.let { left -> veiled.snapTo(1f); veil = left; shown = side; repeat(2) { withFrameNanos {} }; if (quick) calms(SWIFT_SETTLES_MS, SWIFT_MOST_MS) else calms(SETTLES_MS, SETTLES_MOST_MS); if (!policy.reduced) veiled.animateTo(0f, GlassMotion.timed(GlassMotion.screenMs, policy)); return@LaunchedEffect }
            if (shower == null || withTimeoutOrNull(if (chosen) BEGINS_COVERED_MS else BEGINS_MS) { shower.begun.await() } != true) {
                crossing = null; if (chosen) { shown = side; repeat(2) { withFrameNanos {} }; covered = false; return@LaunchedEffect }; if (!policy.reduced) seen.animateTo(0f, GlassMotion.timed(GlassMotion.selectionMs, policy)); shown = side
                seen.animateTo(1f, GlassMotion.timed(GlassMotion.screenMs, policy)); return@LaunchedEffect
            }
            if (chosen) { asking?.motion?.under = true; delay(METEOR_COMES_MS.toLong()); covered = true }
            shown = side; repeat(2) { withFrameNanos {} }; shower.built = true; calms(SETTLES_MS, SETTLES_MOST_MS); shower.land(pieces()); shower.over.await()
        } finally { crossing = null; quietly = false; swiftly = false; veil = null }
    }
    // Once, after the chooser has been used from the icon, and never over it or a crossing.
    LaunchedEffect(asking == null, crossing == null, shown == side) { if (asking == null && crossing == null && shown == side && oneTapNoteDue(context, choices)) { oneTapNoteSaid(context); note = true } }
    // A YouTube Music link, an app shortcut or a pairing code belongs to Listen, whichever side is open.
    LaunchedEffect(Unit) {
        combine(SharedLinkInbox.pending, SharedLinkInbox.shortcut, SharedLinkInbox.syncPair) { a, b, c -> a != null || b != null || c != null }.collect { if (it && side == AppSide.Watch) go(AppSide.Listen) }
    }
    LaunchedEffect(Unit) { WatchInbox.collect { if (it != null && side == AppSide.Listen) go(AppSide.Watch) } }
    Box(Modifier.fillMaxSize().background(Ink).onSizeChanged { window = it }) {
        Box(Modifier.fillMaxSize().graphicsLayer { val behind = asking?.motion?.takeIf { it.won == null }?.open ?: 0f; alpha = seen.value * (1 - .55f * behind); val far = if (policy.reduced) 0f else 1 - seen.value; val near = 1 - PLAIN_SHRINKS * far; scaleX = (1 - .16f * behind) * near; scaleY = scaleX; translationX = size.width * PLAIN_MOVES * far * (if (shown == AppSide.Watch) 1 else -1) }.drawWithContent { if (!taking && asking?.let { it.motion.covers && (it.motion.intro < Intro.LANDED || it.motion.won == null || it.cross != null) } == true) return@drawWithContent; if (taking) { page.record { this@drawWithContent.drawContent() }; val part = (LIGHTS_FULL / size.width).coerceAtMost(1f); lesser.record(size = IntSize((size.width * part).toInt().coerceAtLeast(1), (size.height * part).toInt().coerceAtLeast(1))) { scale(part, part, Offset.Zero) { drawLayer(page) } }; drawLayer(page) } else drawContent() }) {
            CompositionLocalProvider(LocalSideDoor provides door, LocalStartCovered provides (asking != null || crossing != null)) { if (!held) kept.SaveableStateProvider(shown.name) {
                if (shown == AppSide.Listen) CompositionLocalProvider(LocalOtherSide provides if (choices.onlySide == AppSide.Listen) null else OtherSide(ask, swift, atOnce) { go(AppSide.Watch) }) { listen() } else CompositionLocalProvider(LocalOtherSide provides OtherSide(ask, swift, atOnce) { go(AppSide.Listen) }, LocalIntro provides intro, LocalQuietly provides quiet) { watch { go(AppSide.Listen) } }
            } }
        }
        veil?.let { left -> Image(remember(left) { left.asImageBitmap() }, null, Modifier.fillMaxSize().graphicsLayer { alpha = veiled.value; val far = 1 - veiled.value; if (swiftly) translationX = size.width * PLAIN_MOVES * far * (if (side == AppSide.Watch) -1 else 1) else { scaleX = 1 + VEIL_GROWS * far; scaleY = scaleX } }.pointerInput(Unit) { awaitPointerEventScope { while (true) awaitPointerEvent().changes.forEach { it.consume() } } }.clearAndSetSemantics {}, contentScale = ContentScale.FillBounds) }
        SideNote(note, shown == AppSide.Listen, policy, { note = false; choices.set(WatchSwitch.OneTap, true) }) { note = false }
        crossing?.let { now -> key(now) { AndroidView({ MeteorView(it, now) }, Modifier.fillMaxSize().pointerInput(Unit) { awaitPointerEventScope { while (true) awaitPointerEvent().changes.forEach { it.consume() } } }.clearAndSetSemantics {}.testTag("meteors")) } }
        asking?.let { question -> key(question) { SideChooser(side.takeIf { question.cross != null }, policy.reduced, settings.lightEffects, question.motion, last = last.takeIf { question.first }, onLast = { last = it },
            onChosen = { to -> saveAsked(context, choices, last); covered = null; if (to == side) { if (held) { built = true; repeat(2) { withFrameNanos {} }; delay(SETTLES_MS) }; false } else { question.cross?.invoke() ?: go(to); withTimeoutOrNull(CROSSES_MS) { snapshotFlow { covered }.filterNotNull().first() } == true } }) { asking = null } } }
    }
}
/** Without a shower a side goes, and the other comes, a little smaller and to its own side: Listen left, Watch right. */
private const val PLAIN_SHRINKS = .05f; private const val PLAIN_MOVES = .07f; private const val VEIL_GROWS = .05f
/** Leaving Watch brings Listen's queue back first. */
private const val CROSSES_MS = 4_000L
/** A phone that has not begun by then gets the plain fade. */
private const val BEGINS_MS = 700L
/** Under the chooser nothing seems to stand still, and the two share the graphics chip. */
private const val BEGINS_COVERED_MS = 2_500L
/** What the new page gets to put itself together before its picture is taken; the sky covers it meanwhile. */
private const val SETTLES_MS = 320L
/** Where it needs longer, the sky or the page that is left waits so long at most: landing on a page that is still being built is what stumbled (owner, 28 December). */
private const val SETTLES_MOST_MS = 750L
/** The first moments on the new page belong to the finger and the eye; what waited for the crossing begins after them. */
private const val LANDED_RESTS_MS = 900L
/** One tap is to be felt at once, so the new page gets less. */
private const val SWIFT_SETTLES_MS = 120L; private const val SWIFT_MOST_MS = 320L
/** Waits [least] and then until the screen is drawn in time again, [most] in all. */
private suspend fun calms(least: Long, most: Long) { val began = withFrameNanos { it }; val calm = Calm(); while (true) { val now = withFrameNanos { it }; val even = calm.even(now); val passed = (now - began) / 1_000_000; if (passed >= most || even && passed >= least) return } }
/** Tells when several pictures in a row came in time. */
internal class Calm { private var last = 0L; private var row = 0
    fun even(now: Long): Boolean { row = if (last != 0L && now - last < EVEN_NS) row + 1 else 0; last = now; return row >= EVEN_ROW }
    private companion object { const val EVEN_NS = 25_000_000L; const val EVEN_ROW = 6 } }
