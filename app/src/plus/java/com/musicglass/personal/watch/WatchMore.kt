package com.musicglass.personal.watch

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.runtime.Composable

/** The smaller pages of Watch, each in a file of its own. */
internal enum class WatchPageKind { Hashtag, Sound, Explore, Place, Films, Games, Game, Feed, Inbox, Join, Shop, EditList, Time, Clips, Notices, Podcasts, Marks, Order, Study, Groups, Move, Quiet, Popular, Smart, Said, PastShorts, Stats, Year, Data }

@Composable internal fun WatchMoreScreen(route: WatchRoute.More, model: WatchModel, nav: WatchNav, padding: PaddingValues, onMenu: (WatchVideo) -> Unit) = when (route.page) {
    WatchPageKind.Hashtag -> WatchHashtagScreen(route, model, nav, padding, onMenu)
    WatchPageKind.Sound -> WatchSoundScreen(route, model, nav, padding, onMenu)
    WatchPageKind.Explore -> WatchExploreScreen(route, model, nav, padding, onMenu)
    WatchPageKind.Place -> WatchPlaceScreen(route, model, nav, padding, onMenu)
    WatchPageKind.Films -> WatchFilmsScreen(route, model, nav, padding, onMenu)
    WatchPageKind.Games -> WatchGamesScreen(route, model, nav, padding, onMenu)
    WatchPageKind.Game -> WatchGameScreen(route, model, nav, padding, onMenu)
    WatchPageKind.Feed -> WatchFeedScreen(route, model, nav, padding, onMenu)
    WatchPageKind.Inbox -> WatchInboxScreen(route, model, nav, padding, onMenu)
    WatchPageKind.Join -> WatchJoinScreen(route, model, nav, padding, onMenu)
    WatchPageKind.Shop -> WatchShopScreen(route, model, nav, padding, onMenu)
    WatchPageKind.EditList -> WatchEditListScreen(route, model, nav, padding, onMenu)
    WatchPageKind.Clips -> WatchClipsScreen(route, model, nav, padding)
    WatchPageKind.Notices -> WatchNoticeSettingsScreen(model, nav, padding)
    WatchPageKind.Podcasts -> WatchPodcastsScreen(model, nav, padding, onMenu)
    WatchPageKind.Marks -> WatchMarksScreen(model, nav, padding)
    WatchPageKind.Study -> WatchStudyScreen(model, nav, padding)
    WatchPageKind.Groups -> WatchGroupsScreen(model, nav, padding)
    WatchPageKind.Move -> WatchMoveScreen(model, nav, padding)
    WatchPageKind.Quiet -> WatchQuietScreen(model, nav, padding)
    WatchPageKind.Popular -> WatchPopularScreen(model, nav, padding, onMenu)
    WatchPageKind.Smart -> WatchSmartScreen(route, model, nav, padding, onMenu)
    WatchPageKind.Said -> WatchSaidScreen(model, nav, padding)
    WatchPageKind.PastShorts -> WatchHistoryScreen(model, nav, padding, onMenu, onlyShorts = true)
    WatchPageKind.Stats -> WatchStatsScreen(model, nav, padding)
    WatchPageKind.Year -> WatchYearScreen(model, nav, padding)
    WatchPageKind.Data -> WatchDataScreen(model, nav, padding)
    WatchPageKind.Order -> WatchOrderScreen(model, nav, padding)
    WatchPageKind.Time -> WatchTimeScreen(route, model, nav, padding, onMenu)
}
