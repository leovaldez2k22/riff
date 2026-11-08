package com.musicglass.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.*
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
internal fun NavigationSidebar(currentRoute: WorkspaceRoute, isCompactRail: Boolean, onNavigate: (WorkspaceRoute) -> Unit, modifier: Modifier = Modifier) {
    recompositionProbe("sidebar")
    Column(
        modifier = modifier
            .fillMaxHeight()
            .riffGlassPanel()
            .padding(vertical = 16.dp, horizontal = if (isCompactRail) 8.dp else 12.dp),
        horizontalAlignment = if (isCompactRail) Alignment.CenterHorizontally else Alignment.Start
    ) {
        // App header / Logo mark
        if (!isCompactRail) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(28.dp)
                        .background(Color.Transparent, RoundedCornerShape(8.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    RiffIcon(RiffIcons.Logo,tint=RiffColors.pink)
                }
                Spacer(Modifier.width(12.dp))
                RiffText("RIFF", style=RiffMenu.title, color=RiffColors.white)
            }
            Spacer(Modifier.height(16.dp))
        } else {
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .background(Color.Transparent, RoundedCornerShape(10.dp)),
                contentAlignment = Alignment.Center
            ) {
                RiffIcon(RiffIcons.Logo,tint=RiffColors.pink)
            }
            Spacer(Modifier.height(20.dp))
        }

        // Navigation routes (primary sections)
        val primaryRoutes = listOf(
            WorkspaceRoute.Home,
            WorkspaceRoute.Search,
            WorkspaceRoute.Library,
            WorkspaceRoute.Podcasts,
            WorkspaceRoute.Radio,
            WorkspaceRoute.Settings,
            WorkspaceRoute.Encore
        )
        primaryRoutes.forEach { route ->
            val isSelected = currentRoute == route
            SidebarItem(route = route, isSelected = isSelected, isCompact = isCompactRail, onClick = { onNavigate(route) })
            Spacer(Modifier.height(6.dp))
        }

        Spacer(Modifier.weight(1f))

        // Mini shortcut guide on expanded sidebar
        if (!isCompactRail) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 8.dp)
                    .background(RiffColors.white.copy(alpha = 0.04f), RoundedCornerShape(10.dp))
                    .padding(10.dp)
            ) {
                Column {
                    RiffText("Search shortcut", style=RiffText.subtitle, color=RiffColors.muted)
                    Spacer(Modifier.height(4.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .background(RiffColors.white.copy(alpha = 0.12f), RoundedCornerShape(4.dp))
                                .padding(horizontal = 6.dp, vertical = 2.dp)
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
    val itemShape = RoundedCornerShape(14.dp)

    val backgroundModifier = if (isSelected) {
        Modifier
            .background(RiffColors.white.copy(alpha = 0.12f), itemShape)
            .border(1.dp, RiffColors.white.copy(alpha = 0.18f), itemShape)
    } else if (isFocused) {
        Modifier
            .background(RiffColors.white.copy(alpha = 0.06f), itemShape)
            .border(1.dp, RiffColors.pink.copy(alpha = 0.6f), itemShape)
    } else {
        Modifier
    }

    RiffTooltip(route.label) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(if (isCompact) 56.dp else 48.dp)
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
            .padding(horizontal = if (isCompact) 8.dp else 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = if (isCompact) Arrangement.Center else Arrangement.Start
    ) {
        // Icon indicator
        val iconColor = if (isSelected) RiffColors.pink else if (isFocused) RiffColors.white else RiffColors.muted
        Box(
            modifier = Modifier
                .size(if (isCompact) 28.dp else 24.dp),
            contentAlignment = Alignment.Center
        ) {
            SidebarIcon(route = route, color = iconColor)
        }

        if (!isCompact) {
            Spacer(Modifier.width(16.dp))
            val textColor = if (isSelected) RiffColors.white else RiffColors.muted
            RiffText(route.label, style=RiffText.body, color=textColor)
        }
    }
}
}

@Composable private fun SidebarIcon(route:WorkspaceRoute,color:Color) { RiffIcon(RiffIcons.route(route),tint=color) }
