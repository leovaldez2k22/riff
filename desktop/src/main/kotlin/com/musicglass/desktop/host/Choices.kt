package com.musicglass.desktop

import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable

/** The most that is kept: one word per page, and the order of the lists that were sorted last. */
internal const val KEPT_CHOICES = 200
internal const val PAGE_CHOICE = "page"

/** A name and a value fit to keep, or null. */
internal fun keptChoice(name: String, value: String): Pair<String, String>? =
    if (name.length in 1..200 && value.length in 1..80 && (name + value).none { it.isISOControl() }) name to value else null

/** [this] with [name] set, the last one set at the end; the oldest go first when there are too many. */
internal fun Map<String, String>.keeping(name: String, value: String): Map<String, String> {
    val (n, v) = keptChoice(name, value) ?: return this
    if (this[n] == v) return this
    return (this - n + (n to v)).entries.toList().takeLast(KEPT_CHOICES).associate { it.key to it.value }
}

/** The pages Riff can open on again. An album, artist or playlist page needs its account and an answer first, so the page it was opened from comes back. */
internal val KEPT_PAGES = setOf(WorkspaceRoute.Home, WorkspaceRoute.Podcasts, WorkspaceRoute.Radio, WorkspaceRoute.Library, WorkspaceRoute.Search,
    WorkspaceRoute.Downloads, WorkspaceRoute.Encore, WorkspaceRoute.ThisPc, WorkspaceRoute.History, WorkspaceRoute.Charts, WorkspaceRoute.Jellyfin)
internal fun keptPage(choices: Map<String, String>): WorkspaceRoute? = choices[PAGE_CHOICE]?.let { name -> KEPT_PAGES.firstOrNull { it.name == name } }

/** What a page was set to, kept for the next start. [allowed] turns away a word that an older Riff wrote; without a host it lasts as long as the page. */
@Composable
internal fun rememberChoice(name: String, first: String, allowed: (String) -> Boolean): MutableState<String> {
    val host = LocalDesktopHost.current
    val held = rememberSaveable(name) { mutableStateOf(host?.snapshot?.choices?.get(name)?.takeIf(allowed) ?: first) }
    return remember(held, host, name) {
        object : MutableState<String> {
            override var value: String
                get() = held.value
                set(next) { if (next != held.value) { held.value = next; host?.dispatch(DesktopCommand.KeepChoice(name, next)) } }
            override fun component1() = value
            override fun component2(): (String) -> Unit = { value = it }
        }
    }
}
