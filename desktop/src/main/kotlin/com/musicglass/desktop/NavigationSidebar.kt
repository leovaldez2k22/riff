package com.musicglass.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics

/** Recovery R3.5: a playlist row in the sidebar; [account] playlists follow the local ones. */
internal data class SidebarPlaylist(val id:String,val title:String,val account:Boolean)

private sealed interface SidebarRow {
    data class Heading(val label:String):SidebarRow
    data class Route(val route:WorkspaceRoute):SidebarRow
    data class Playlist(val playlist:SidebarPlaylist):SidebarRow
    data object SeeAll:SidebarRow
}

/**
 * Recovery R3.5 (finding F2): Listen and Your music groups, the user's playlists, and a pinned footer with Account and
 * Settings. Diagnostics is reachable from Settings > About instead. The compact rail keeps only the two groups' icons
 * and the footer, with no playlists.
 */
@Composable
internal fun NavigationSidebar(currentRoute: WorkspaceRoute, isCompactRail: Boolean, onNavigate: (WorkspaceRoute) -> Unit,
    modifier: Modifier = Modifier, account:AccountState=AccountState.SignedOut,
    playlists:List<SidebarPlaylist> = emptyList(), onOpenPlaylist:(String)->Unit = {}) {
    recompositionProbe("sidebar")
    val listen=listOf(WorkspaceRoute.Home,WorkspaceRoute.Search,WorkspaceRoute.Discover,WorkspaceRoute.Radio,WorkspaceRoute.Podcasts)
    val music=listOf(WorkspaceRoute.Library,WorkspaceRoute.Downloads,WorkspaceRoute.Encore)
    val rows=remember(isCompactRail,playlists){
        val shown=if(isCompactRail)emptyList() else playlists.take(50)
        buildList {
            if(!isCompactRail)add(SidebarRow.Heading("Listen"))
            listen.forEach{add(SidebarRow.Route(it))}
            if(!isCompactRail)add(SidebarRow.Heading("Your music"))
            music.forEach{add(SidebarRow.Route(it))}
            if(shown.isNotEmpty()){
                add(SidebarRow.Heading("Playlists"))
                shown.forEach{add(SidebarRow.Playlist(it))}
                if(playlists.size>shown.size)add(SidebarRow.SeeAll)
            }
        }
    }
    val selectedIndex=rows.indexOfFirst{it is SidebarRow.Route&&it.route==currentRoute}
    // One list state for the sidebar's life (R1.8): a state per route made the list jump on every navigation.
    val routeList=remember{LazyListState(selectedIndex.coerceAtLeast(0),0)}
    LaunchedEffect(currentRoute,rows){
        val layout=routeList.layoutInfo
        if(selectedIndex>=0&&layout.visibleItemsInfo.isNotEmpty()&&layout.visibleItemsInfo.none{it.index==selectedIndex&&it.offset>=layout.viewportStartOffset&&it.offset+it.size<=layout.viewportEndOffset})
            routeList.animateScrollToItem(selectedIndex)
    }
    Column(
        modifier = modifier.fillMaxHeight().riffGlassPanel()
            .padding(vertical = RiffDesktop.panelRadius, horizontal = if (isCompactRail) RiffDesktop.smallRadius else RiffDesktop.rowInset),
        horizontalAlignment = if (isCompactRail) Alignment.CenterHorizontally else Alignment.Start
    ) {
        if (!isCompactRail) {
            Row(Modifier.fillMaxWidth().padding(horizontal = RiffDesktop.rowInset, vertical = RiffDesktop.smallRadius),verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(RiffDesktop.sectionGap).background(Color.Transparent, RoundedCornerShape(RiffDesktop.smallRadius)),contentAlignment = Alignment.Center) {
                    RiffIcon(RiffIcons.Logo,tint=RiffColors.pink)
                }
                Spacer(Modifier.width(RiffDesktop.rowInset))
                RiffText("RIFF", style=RiffMenu.title, color=RiffColors.white)
            }
            Spacer(Modifier.height(RiffDesktop.panelRadius))
        } else {
            Box(Modifier.size(RiffDesktop.compactArtwork).background(Color.Transparent, RoundedCornerShape(RiffDesktop.cardInset)),contentAlignment = Alignment.Center) {
                RiffIcon(RiffIcons.Logo,tint=RiffColors.pink)
            }
            Spacer(Modifier.height(RiffDesktop.largeArtworkRadius))
        }
        RiffLazyColumn(Modifier.fillMaxWidth().weight(1f),state=routeList,verticalArrangement=Arrangement.spacedBy(RiffDesktop.compactGap)) {
            itemsIndexed(rows,key={_,row->when(row){
                is SidebarRow.Heading->"heading:${row.label}"
                is SidebarRow.Route->"route:${row.route.name}"
                is SidebarRow.Playlist->"playlist:${row.playlist.id}"
                SidebarRow.SeeAll->"see-all"
            }}){_,row->
                when(row){
                    is SidebarRow.Heading->RiffText(row.label.uppercase(),style=RiffText.subtitle,color=RiffColors.muted,
                        modifier=Modifier.padding(start=RiffDesktop.rowInset,top=RiffDesktop.detailGap))
                    is SidebarRow.Route->SidebarItem(route=row.route,isSelected=currentRoute==row.route,isCompact=isCompactRail,onClick={onNavigate(row.route)})
                    is SidebarRow.Playlist->SidebarPlaylistItem(row.playlist,isCompactRail){onOpenPlaylist(row.playlist.id)}
                    SidebarRow.SeeAll->RiffLink("See all",{onNavigate(WorkspaceRoute.Library)},Modifier.padding(start=RiffDesktop.rowInset))
                }
            }
        }
        if (!isCompactRail) {
            Box(Modifier.fillMaxWidth().padding(horizontal = RiffDesktop.rowInset, vertical = RiffDesktop.smallRadius)
                .background(RiffColors.white.copy(alpha = RiffOpacity.faint), RoundedCornerShape(RiffDesktop.cardInset)).padding(RiffDesktop.cardInset)) {
                Column {
                    RiffText("Search shortcut", style=RiffText.subtitle, color=RiffColors.muted)
                    Spacer(Modifier.height(RiffDesktop.microInset))
                    Box(Modifier.background(RiffColors.white.copy(alpha = RiffOpacity.selectionWash), RoundedCornerShape(RiffDesktop.microInset))
                        .padding(horizontal = RiffDesktop.compactGap, vertical = RiffDesktop.detailGap)) {
                        RiffText("Ctrl + K", style=RiffText.subtitle, color=RiffColors.white)
                    }
                }
            }
        }
        // The pinned footer: the account entry, then Settings. It sits outside the list, so it never scrolls.
        Column(Modifier.fillMaxWidth(),verticalArrangement=Arrangement.spacedBy(RiffDesktop.compactGap)) {
            if(!isCompactRail){
                val accountLabel=if(account==AccountState.SignedOut)"Sign in" else accountSummary(account)
                Row(Modifier.fillMaxWidth().riffClickable{onNavigate(WorkspaceRoute.Account)}.padding(RiffDesktop.rowInset).semantics{contentDescription="Account"},verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(RiffSpace.item)){
                    RiffIcon(RiffIcons.Account)
                    Column{RiffText("Account");RiffText(accountLabel,style=RiffText.subtitle,color=RiffColors.muted,maxLines=1)}
                }
            }else RiffIconButton(RiffIcons.Account,"Account"){onNavigate(WorkspaceRoute.Account)}
            if(!isCompactRail)SidebarItem(route=WorkspaceRoute.Settings,isSelected=currentRoute==WorkspaceRoute.Settings,isCompact=false){onNavigate(WorkspaceRoute.Settings)}
            else RiffIconButton(RiffIcons.Settings,"Settings"){onNavigate(WorkspaceRoute.Settings)}
        }
    }
}

@Composable
private fun SidebarPlaylistItem(playlist:SidebarPlaylist,isCompact:Boolean,onClick:()->Unit){
    if(isCompact)return
    Row(Modifier.fillMaxWidth().height(RiffDesktop.touchTarget).clip(RoundedCornerShape(RiffDesktop.compactInset))
        .riffClickable(role=Role.Button,onClickLabel=playlist.title,onClick=onClick).focusable()
        .semantics{role=Role.Button;contentDescription=playlist.title}
        .padding(horizontal=RiffDesktop.panelRadius),verticalAlignment=Alignment.CenterVertically) {
        RiffIcon(RiffIcons.Library,tint=RiffColors.muted,modifier=Modifier.size(RiffDesktop.screenVerticalInset))
        Spacer(Modifier.width(RiffDesktop.panelRadius))
        RiffText(playlist.title,style=RiffText.body,color=RiffColors.muted,maxLines=1)
    }
}

@Composable
private fun SidebarItem(route: WorkspaceRoute, isSelected: Boolean, isCompact: Boolean, onClick: () -> Unit) {
    var isFocused by remember { mutableStateOf(false) }
    val itemShape = RoundedCornerShape(RiffDesktop.compactInset)
    val backgroundModifier = if (isSelected) {
        Modifier.background(RiffColors.white.copy(alpha = RiffOpacity.selectionWash), itemShape)
            .border(RiffDesktop.hairline, RiffColors.white.copy(alpha = RiffOpacity.activeRim), itemShape)
    } else if (isFocused) {
        Modifier.background(RiffColors.white.copy(alpha = RiffOpacity.card), itemShape)
            .border(RiffDesktop.hairline, RiffColors.pink.copy(alpha = RiffOpacity.secondary), itemShape)
    } else Modifier
    RiffTooltip(route.label) {
    Row(
        modifier = Modifier.fillMaxWidth().height(if (isCompact) RiffDesktop.transportPrimary else RiffDesktop.touchTarget)
            .clip(itemShape).then(backgroundModifier)
            .riffClickable(role = Role.Tab, onClickLabel = route.label, onClick = onClick)
            .onFocusChanged { isFocused = it.isFocused }.focusable()
            .semantics { role = Role.Tab; selected = isSelected; contentDescription = route.label }
            .padding(horizontal = if (isCompact) RiffDesktop.smallRadius else RiffDesktop.panelRadius),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = if (isCompact) Arrangement.Center else Arrangement.Start
    ) {
        val iconColor = if (isSelected) RiffColors.pink else if (isFocused) RiffColors.white else RiffColors.muted
        Box(Modifier.size(if (isCompact) RiffDesktop.sectionGap else RiffDesktop.screenVerticalInset),contentAlignment = Alignment.Center) {
            SidebarIcon(route = route, color = iconColor)
        }
        if (!isCompact) {
            Spacer(Modifier.width(RiffDesktop.panelRadius))
            RiffText(route.label, style=RiffText.body, color=if (isSelected) RiffColors.white else RiffColors.muted)
        }
    }
    }
}

@Composable private fun SidebarIcon(route:WorkspaceRoute,color:Color) { RiffIcon(RiffIcons.route(route),tint=color) }
