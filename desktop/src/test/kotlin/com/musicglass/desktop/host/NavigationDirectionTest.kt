package com.musicglass.desktop

import org.junit.Test
import kotlin.test.assertEquals

/**
 * Recovery R4.5: how the controller records a move, so `RouteHost` can pick the phone's transition. A sidebar
 * destination is a root change, a detail is deeper, Back is back, Forward counts as deeper again.
 */
class NavigationDirectionTest {
    @Test fun aSidebarDestinationIsARootChange() {
        val navigation = NavigationController()
        navigation.push(WorkspaceRoute.Library)
        assertEquals(NavMove.Root, navigation.lastMove)
    }

    @Test fun aDetailFromLibraryIsDeeper() {
        val navigation = NavigationController()
        navigation.push(WorkspaceRoute.Library)
        navigation.push(WorkspaceRoute.AlbumDetail, RouteArgs(albumId = "album-1"))
        assertEquals(NavMove.Deeper, navigation.lastMove)
    }

    @Test fun backIsBack() {
        val navigation = NavigationController()
        navigation.push(WorkspaceRoute.Library)
        navigation.push(WorkspaceRoute.AlbumDetail, RouteArgs(albumId = "album-1"))
        navigation.back()
        assertEquals(NavMove.Back, navigation.lastMove, "going back arrives from the start")
        assertEquals(WorkspaceRoute.Library, navigation.current.route)
    }

    @Test fun forwardCountsAsDeeper() {
        val navigation = NavigationController()
        navigation.push(WorkspaceRoute.Library)
        navigation.push(WorkspaceRoute.AlbumDetail, RouteArgs(albumId = "album-1"))
        navigation.back()
        navigation.forward()
        assertEquals(NavMove.Deeper, navigation.lastMove)
    }

    @Test fun backThenASidebarClickIsARootChangeAgain() {
        val navigation = NavigationController()
        navigation.push(WorkspaceRoute.Library)
        navigation.push(WorkspaceRoute.AlbumDetail, RouteArgs(albumId = "album-1"))
        navigation.back()
        navigation.push(WorkspaceRoute.Radio)
        assertEquals(NavMove.Root, navigation.lastMove)
        assertEquals(WorkspaceRoute.Radio, navigation.current.route)
    }

    @Test fun everyRootRouteIsListed() {
        assertEquals(
            setOf(WorkspaceRoute.Home, WorkspaceRoute.Podcasts, WorkspaceRoute.Radio, WorkspaceRoute.Library,
                WorkspaceRoute.Settings, WorkspaceRoute.Account, WorkspaceRoute.Search, WorkspaceRoute.Downloads, WorkspaceRoute.Encore),
            ROOT_ROUTES,
            "the brief's sidebar destinations",
        )
    }
}
