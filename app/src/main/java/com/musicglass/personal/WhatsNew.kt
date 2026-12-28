package com.musicglass.personal

import androidx.compose.ui.semantics.testTagsAsResourceId
import androidx.compose.ui.semantics.semantics
import android.content.Context
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/*
 * Feature 29: after an update, the release's main features once, from res/raw/whats_new.json (written for each
 * release beside the changelog). A fresh install gets the first-run tips instead. Both are in Settings → About.
 * 0.20.0 is the exception: its new signing key makes every install a fresh one, so the owner asked (31 Oct) that a
 * fresh install of it shows the release's cards too, with the tips after them.
 */

internal data class WhatsNewCard(val title: String, val body: String, val action: String = "", val button: Int = R.string.try_it)
internal data class WhatsNewRelease(val version: Int, val cards: List<WhatsNewCard>)

/** [Edition]: only what the edition itself has to say ([EditionFeatures.updateCards]). */
internal enum class WhatsNewShow { None, Release, Tips, ReleaseAndTips, Edition }

/** The version code whose installs are all fresh (0.20.0, signed with a new key): they get [WhatsNewShow.ReleaseAndTips]. */
internal const val NEW_KEY_RELEASE = 34

/**
 * What to show at start. [lastSeen] is the version code Riff last started as (0: never recorded), [current] this one,
 * [release] the version the sheet's content was written for. An update shows the sheet once, and only when its
 * content is newer than what was seen; a fresh install shows the tips, and of [NEW_KEY_RELEASE] the release's cards too.
 */
internal fun whatsNewDue(lastSeen: Int, current: Int, freshInstall: Boolean, release: Int): WhatsNewShow = when {
    lastSeen >= current -> WhatsNewShow.None
    lastSeen == 0 && freshInstall && current == NEW_KEY_RELEASE && release == current -> WhatsNewShow.ReleaseAndTips
    lastSeen == 0 && freshInstall -> WhatsNewShow.Tips
    release > lastSeen && release <= current -> WhatsNewShow.Release
    else -> WhatsNewShow.None
}

/** The release's cards, or null when the file is not as described (a card without a title or text is left out). */
internal fun parseWhatsNew(text: String): WhatsNewRelease? = try {
    val root = Json.parseToJsonElement(text).jsonObject
    WhatsNewRelease(root.getValue("version").jsonPrimitive.int, root.getValue("cards").jsonArray.mapNotNull { element ->
        val card = element as? JsonObject ?: return@mapNotNull null
        fun text(key: String) = card[key]?.jsonPrimitive?.content.orEmpty()
        WhatsNewCard(text("title"), text("body"), text("action")).takeIf { it.title.isNotBlank() && it.body.isNotBlank() }
    })
} catch (_: IllegalArgumentException) { null } catch (_: NoSuchElementException) { null }

private const val SEEN_VERSION = "whats_new_seen_version"

/** The last version (0.50.1) in which the small edition was called Riff and the full one Riff+. */
internal const val LAST_BEFORE_LITE = 40
/** Whether an update from [lastSeen] (0: an update from before versions were kept) is the first with the new names. */
internal fun renamedSince(lastSeen: Int, current: Int = BuildConfig.VERSION_CODE) = lastSeen <= LAST_BEFORE_LITE && current > LAST_BEFORE_LITE

/** What the edition says in the sheet that is showing. Said once: opening the sheet again from About leaves it out. */
internal var whatsNewEdition by mutableStateOf<List<WhatsNewCard>>(emptyList())

/** What to show now, recording this version as seen so it shows once. */
internal fun whatsNewAtStart(context: Context, current: Int = BuildConfig.VERSION_CODE): WhatsNewShow {
    val prefs = context.applicationContext.getSharedPreferences("music_collections", Context.MODE_PRIVATE)
    val info = context.packageManager.getPackageInfo(context.packageName, 0)
    val release = loadWhatsNew(context)?.version ?: 0
    val lastSeen = prefs.getInt(SEEN_VERSION, 0); val fresh = info.firstInstallTime == info.lastUpdateTime
    val show = whatsNewDue(lastSeen, current, fresh, release)
    prefs.edit().putInt(SEEN_VERSION, current).apply()
    if (lastSeen < current && !(lastSeen == 0 && fresh)) whatsNewEdition = Edition.updateCards(lastSeen)
    return if (show == WhatsNewShow.None && whatsNewEdition.isNotEmpty()) WhatsNewShow.Edition else show
}

internal fun loadWhatsNew(context: Context): WhatsNewRelease? =
    context.resources.openRawResource(R.raw.whats_new).bufferedReader().use { parseWhatsNew(it.readText()) }

/** The sheet showing, if any. Settings → About opens it again. */
internal var whatsNewShowing by mutableStateOf(WhatsNewShow.None)

/** Where "Try it" goes. An unknown action only closes the sheet. */
internal fun tryWhatsNew(action: String, model: ShellModel) {
    when (action) {
        "encore" -> model.push(Route.Encore)
        "equalizer" -> model.push(Route.Settings(if (Edition.plus) SettingsSection.Equalizer else SettingsSection.Sound))
        "settings" -> model.push(Route.Settings())
        "player" -> if (model.sheet.isEmpty()) model.sheet = "mini"
    }
}

/** The action of a card that offers the other edition. */
internal const val GET_OTHER = "other_edition"

/**
 * Offers the other edition of the installed version, asking the release feed first when nothing is known of it yet. Where
 * the app cannot fetch it (no connection, update checks off, a build of one's own), the releases open in the browser.
 */
internal suspend fun getOtherEdition(context: Context, updates: UpdateChecker, installer: UpdateInstaller, open: (String) -> Unit = { openWebPage(context, it, listOf("github.com")) }) {
    if (updates.switchAvailable == null) updates.checkNow()
    val target = updates.switchTarget
    if (target != null) installer.offer(target) else open(updates.switchAvailable?.release?.page ?: RELEASES_PAGE)
}
private const val RELEASES_PAGE = "https://github.com/leovaldez2k22/riff/releases/latest"

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun WhatsNewSheet(model: ShellModel, updates: UpdateChecker, installer: UpdateInstaller) {
    val context = LocalContext.current
    val covered = LocalStartCovered.current
    LaunchedEffect(covered) { if (!covered) { if (whatsNewShowing == WhatsNewShow.None) whatsNewShowing = whatsNewAtStart(context); StartQuestions.whatsNewAsked = true } }
    SideEffect { StartQuestions.whatsNewOpen = whatsNewShowing != WhatsNewShow.None }
    val show = whatsNewShowing
    if (show == WhatsNewShow.None) return
    val cards = remember(show) {
        val release = if (show == WhatsNewShow.Tips || show == WhatsNewShow.Edition) emptyList() else loadWhatsNew(context)?.cards.orEmpty()
        val tips = if (show == WhatsNewShow.Release || show == WhatsNewShow.Edition) emptyList()
            else listOf(WhatsNewCard(string(R.string.tip_links_title), "", "links"),
                WhatsNewCard(string(R.string.tip_car_title), ""))
        whatsNewEdition + release + tips
    }
    val close = { whatsNewShowing = WhatsNewShow.None; whatsNewEdition = emptyList() }
    val scope = rememberCoroutineScope(); var asking by remember { mutableStateOf(false) }
    GlassSheet(onDismissRequest = close) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = RiffSpace.screenEdge)
            .padding(bottom = RiffSpace.block * 2).testTag("whats_new")
            // The sheet is a window of its own, outside RiffApp's semantics, so its tags are named here for UI Automator.
            .semantics { testTagsAsResourceId = true }, verticalArrangement = Arrangement.spacedBy(RiffSpace.item)) {
            Text(string(if (show == WhatsNewShow.Tips) R.string.tips else R.string.whats_new), color = White, style = RiffText.sectionHeading)
            cards.forEach { card ->
                Column(Modifier.fillMaxWidth().riffGlass(GlassRole.Menu, RiffRadius.card).padding(RiffSpace.block),
                    verticalArrangement = Arrangement.spacedBy(RiffSpace.tight)) {
                    Text(card.title, color = White, style = RiffText.sectionHeading)
                    if (card.body.isNotBlank()) Text(card.body, color = White.copy(alpha = .7f))
                    if (card.action.isNotEmpty()) Text(string(if (card.action == GET_OTHER && asking) R.string.checking else card.button), color = Pink, modifier = Modifier.clickable(enabled = !asking) {
                        uiHaptic()
                        if (card.action == GET_OTHER) { asking = true; scope.launch { getOtherEdition(context, updates, installer); asking = false; close() }; return@clickable }
                        close()
                        if (card.action == "links") openLinkSettings(context) else tryWhatsNew(card.action, model)
                    }.padding(vertical = RiffSpace.tight).testTag("whats_new_try_${card.action}"))
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically) {
                Text(string(R.string.not_now), color = White, modifier = Modifier.clickable { uiHaptic(); close() }
                    .padding(RiffSpace.rowGap).testTag("whats_new_close"))
            }
        }
    }
}

