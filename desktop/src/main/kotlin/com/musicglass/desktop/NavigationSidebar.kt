package com.musicglass.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
internal fun NavigationSidebar(currentRoute: WorkspaceRoute, isCompactRail: Boolean, onNavigate: (WorkspaceRoute) -> Unit, modifier: Modifier = Modifier,account:AccountState=AccountState.SignedOut) {
    recompositionProbe("sidebar")
    Column(
        modifier = modifier
            .fillMaxHeight()
            .riffGlassPanel()
            .padding(vertical = RiffDesktop.panelRadius, horizontal = if (isCompactRail) RiffDesktop.smallRadius else RiffDesktop.rowInset),
        horizontalAlignment = if (isCompactRail) Alignment.CenterHorizontally else Alignment.Start
    ) {
        // App header / Logo mark
        if (!isCompactRail) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = RiffDesktop.rowInset, vertical = RiffDesktop.smallRadius),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(RiffDesktop.sectionGap)
                        .background(Color.Transparent, RoundedCornerShape(RiffDesktop.smallRadius)),
                    contentAlignment = Alignment.Center
                ) {
                    RiffIcon(RiffIcons.Logo,tint=RiffColors.pink)
                }
                Spacer(Modifier.width(RiffDesktop.rowInset))
                RiffText("RIFF", style=RiffMenu.title, color=RiffColors.white)
            }
            Spacer(Modifier.height(RiffDesktop.panelRadius))
        } else {
            Box(
                modifier = Modifier
                    .size(RiffDesktop.compactArtwork)
                    .background(Color.Transparent, RoundedCornerShape(RiffDesktop.cardInset)),
                contentAlignment = Alignment.Center
            ) {
                RiffIcon(RiffIcons.Logo,tint=RiffColors.pink)
            }
            Spacer(Modifier.height(RiffDesktop.largeArtworkRadius))
        }

        // Navigation routes (primary sections)
        val primaryRoutes = listOf(
            WorkspaceRoute.Home,
            WorkspaceRoute.Search,
            WorkspaceRoute.Discover,
            WorkspaceRoute.Library,
            WorkspaceRoute.Downloads,
            WorkspaceRoute.Podcasts,
            WorkspaceRoute.Radio,
            WorkspaceRoute.Settings,
            WorkspaceRoute.Diagnostics,
            WorkspaceRoute.Encore,
            WorkspaceRoute.Account
        )
        // One list state for the sidebar's life, seeded at the first route; a state per route made the list jump on
        // every navigation. Seed layout directly: scrolling from a first-layout continuation can re-enter offscreen
        // measurement, so the effect scrolls only once a layout exists, and only when the selected route is cut off.
        val routeList=remember{LazyListState(primaryRoutes.indexOf(currentRoute).coerceAtLeast(0),0)}
        LaunchedEffect(currentRoute){
            val index=primaryRoutes.indexOf(currentRoute)
            val layout=routeList.layoutInfo
            if(index>=0&&layout.visibleItemsInfo.isNotEmpty()&&layout.visibleItemsInfo.none{it.index==index&&it.offset>=layout.viewportStartOffset&&it.offset+it.size<=layout.viewportEndOffset})
                routeList.animateScrollToItem(index)
        }
        RiffLazyColumn(Modifier.fillMaxWidth().weight(1f),state=routeList,verticalArrangement=Arrangement.spacedBy(RiffDesktop.compactGap)) {
            items(primaryRoutes,key={it.name}) {route->
                if(route==WorkspaceRoute.Account){
                Row(Modifier.fillMaxWidth().riffClickable{onNavigate(WorkspaceRoute.Account)}.padding(RiffDesktop.rowInset).semantics{contentDescription="Account"},verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(RiffSpace.item)){
            RiffIcon(RiffIcons.Account)
            if(!isCompactRail)Column{RiffText("Account");RiffText(accountSummary(account),style=RiffText.subtitle,color=RiffColors.muted,maxLines=1)}
        }
                }else SidebarItem(route=route,isSelected=currentRoute==route,isCompact=isCompactRail,onClick={onNavigate(route)})
            }
        }

        // Mini shortcut guide on expanded sidebar
        if (!isCompactRail) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = RiffDesktop.rowInset, vertical = RiffDesktop.smallRadius)
                    .background(RiffColors.white.copy(alpha = RiffOpacity.faint), RoundedCornerShape(RiffDesktop.cardInset))
                    .padding(RiffDesktop.cardInset)
            ) {
                Column {
                    RiffText("Search shortcut", style=RiffText.subtitle, color=RiffColors.muted)
                    Spacer(Modifier.height(RiffDesktop.microInset))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .background(RiffColors.white.copy(alpha = RiffOpacity.selectionWash), RoundedCornerShape(RiffDesktop.microInset))
                                .padding(horizontal = RiffDesktop.compactGap, vertical = RiffDesktop.detailGap)
                        ) {
                            RiffText("Ctrl + K", style=RiffText.subtitle, color=RiffColors.white)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SidebarItem(route: WorkspaceRoute, isSelected: Boolean, isCompact: Boolean, onClick: () -> Unit) {
    var isFocused by remember { mutableStateOf(false) }
    val itemShape = RoundedCornerShape(RiffDesktop.compactInset)

    val backgroundModifier = if (isSelected) {
        Modifier
            .background(RiffColors.white.copy(alpha = RiffOpacity.selectionWash), itemShape)
            .border(RiffDesktop.hairline, RiffColors.white.copy(alpha = RiffOpacity.activeRim), itemShape)
    } else if (isFocused) {
        Modifier
            .background(RiffColors.white.copy(alpha = RiffOpacity.card), itemShape)
            .border(RiffDesktop.hairline, RiffColors.pink.copy(alpha = RiffOpacity.secondary), itemShape)
    } else {
        Modifier
    }

    RiffTooltip(route.label) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(if (isCompact) RiffDesktop.transportPrimary else RiffDesktop.touchTarget)
            .clip(itemShape)
            .then(backgroundModifier)
            .riffClickable(role = Role.Tab, onClickLabel = route.label, onClick = onClick)
            .onFocusChanged { isFocused = it.isFocused }
            .focusable()
            .semantics {
                role = Role.Tab
                selected = isSelected
                contentDescription = route.label
            }
            .padding(horizontal = if (isCompact) RiffDesktop.smallRadius else RiffDesktop.panelRadius),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = if (isCompact) Arrangement.Center else Arrangement.Start
    ) {
        // Icon indicator
        val iconColor = if (isSelected) RiffColors.pink else if (isFocused) RiffColors.white else RiffColors.muted
        Box(
            modifier = Modifier
                .size(if (isCompact) RiffDesktop.sectionGap else RiffDesktop.screenVerticalInset),
            contentAlignment = Alignment.Center
        ) {
            SidebarIcon(route = route, color = iconColor)
        }

        if (!isCompact) {
            Spacer(Modifier.width(RiffDesktop.panelRadius))
            val textColor = if (isSelected) RiffColors.white else RiffColors.muted
            RiffText(route.label, style=RiffText.body, color=textColor)
        }
    }
}
}

@Composable private fun SidebarIcon(route:WorkspaceRoute,color:Color) { RiffIcon(RiffIcons.route(route),tint=color) }
