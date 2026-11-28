package com.musicglass.desktop

import androidx.compose.runtime.*
import androidx.compose.ui.Modifier

/** R4.13: the phone's podcast chips, exactly as listed. "For you" is the podcast feed; each other chip loads that genre's shows. */
internal val podcastChips = listOf("For you", "Tech", "True crime", "Politics", "Science", "History", "Comedy",
    "Business", "Health", "Education", "Sports")

@Composable internal fun PodcastsStage(feed:com.musicglass.data.PageState<ProviderHomeSection>,dispatch:HostCommandSink,modifier:Modifier=Modifier,personalized:Boolean=false,owner:String="guest",genre:String="For you") {
    // The host keeps the chip, so leaving the page or changing account does not fall back to For you.
    val selected = podcastChips.indexOf(genre).coerceAtLeast(0)
    CatalogPage(title = "Podcasts", subtitle = "Shows and episodes for you", chips = podcastChips, selected = selected,
        onChip = { index ->
            dispatch(DesktopCommand.LoadPublicFeed(true, podcastChips[index]))
        },
        feed = feed, dispatch = dispatch, retry = DesktopCommand.LoadPublicFeed(true, podcastChips[selected]), endLink = "Find a podcast",
        onEndLink = {
            dispatch(DesktopCommand.SetRoute(WorkspaceRoute.Search))
            dispatch(DesktopCommand.SubmitSearch("podcasts"))
        }, modifier = modifier, owner = owner, empty = CatalogEmpty("shows", "Search podcasts",
            "Try another category, or search for a show."))
}
