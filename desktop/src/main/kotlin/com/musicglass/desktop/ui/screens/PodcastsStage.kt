package com.musicglass.desktop

import androidx.compose.runtime.*
import androidx.compose.ui.Modifier

/** R4.13: the phone's podcast chips, exactly as listed. The desktop provider has no per-chip podcast feed yet. */
internal val podcastChips = listOf("For you", "Tech", "True crime", "Politics", "Science", "History", "Comedy",
    "Business", "Health", "Education", "Sports")

@Composable internal fun PodcastsStage(feed:com.musicglass.data.PageState<ProviderHomeSection>,dispatch:HostCommandSink,modifier:Modifier=Modifier,personalized:Boolean=false,owner:String="guest") {
    var selected by remember { mutableIntStateOf(0) }
    CatalogPage(title = "Podcasts", subtitle = "Shows and episodes for you", chips = podcastChips, selected = selected,
        onChip = { index ->
            selected = index
            // R4.13: the provider currently sends one personalised podcast feed; the chip is kept for the phone's shape.
            dispatch(DesktopCommand.LoadPublicFeed(true, podcastChips[index]))
        },
        feed = feed, dispatch = dispatch, retry = DesktopCommand.LoadPublicFeed(true), endLink = "Find a podcast",
        onEndLink = {
            dispatch(DesktopCommand.SetRoute(WorkspaceRoute.Search))
            dispatch(DesktopCommand.SubmitSearch("podcasts"))
        }, modifier = modifier, owner = owner, empty = CatalogEmpty("shows", "Search podcasts",
            "Try another category, or search for a show."))
}
