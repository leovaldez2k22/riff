package com.musicglass.desktop

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

@Composable internal fun EncoreStage(state:EncoreScreenState,source:EncoreDataSource,dispatch:HostCommandSink,modifier:Modifier=Modifier)=DesktopEncoreStage(state,source,dispatch,modifier)
