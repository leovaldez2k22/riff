@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
package com.musicglass.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import kotlin.math.roundToInt

internal enum class SettingsSection(val label:String) { Appearance("Look & feel"),Sound("Sound"),Playback("Playback"),Privacy("Privacy"),Library("Library"),Desktop("Desktop"),Shortcuts("Shortcuts"),About("About"),Scrobbling("Scrobbling"),DataTransfer("Data transfer"),WifiSync("Wi-Fi sync"),Lyrics("Lyrics"),Downloads("Downloads & data") }

internal val LocalSettingsTint=compositionLocalOf{RiffSettingsHome.look}

/** The phone's sixteen presets by name; the swatches are settings-only, so they live here rather than in the kit. */
private fun accentName(preset:AccentPreset)=accentDisplayName(preset)

@Composable internal fun AccentSwatch(preset:AccentPreset,selected:Boolean,onClick:()->Unit) {
    Column(Modifier.semantics{this.selected=selected;role=Role.RadioButton}.riffClickable(role=Role.RadioButton,label=accentName(preset),onClick=onClick)
        .padding(RiffSpace.tight),horizontalAlignment=Alignment.CenterHorizontally) {
        Box(Modifier.size(RiffDesktop.iconTarget).clip(CircleShape).background(Color(preset.ui))
            .then(if(selected)Modifier.border(RiffRevamp.dropStroke*2,RiffColors.white,CircleShape)else Modifier))
        Spacer(Modifier.height(RiffSpace.tight))
        RiffText(accentName(preset),style=RiffText.subtitle,color=if(selected)RiffColors.white else RiffColors.muted)
    }
}

@Composable internal fun IconDesignSwatch(design: IconDesign, colour: AccentPreset, selected: Boolean, onClick: () -> Unit) {
    val shape = androidx.compose.foundation.shape.RoundedCornerShape(RiffRadius.card)
    Column(
        Modifier.semantics { this.selected = selected; role = Role.RadioButton }
            .riffClickable(role = Role.RadioButton, label = design.label, onClick = onClick)
            .padding(RiffSpace.tight).testTag("settings_icon_${design.key}"),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            Modifier.size(RiffDesktop.touchTarget).clip(shape)
                .then(if (selected) Modifier.border(RiffRevamp.dropStroke * 2, LocalAccent.current, shape) else Modifier),
        ) {
            AppIconPreview(design, colour, sizePx = 64, modifier = Modifier.fillMaxSize())
        }
        Spacer(Modifier.height(RiffSpace.tight))
        RiffText(design.label, style = RiffText.subtitle, color = if (selected) RiffColors.white else RiffColors.muted)
    }
}

@Composable internal fun CustomAccentPicker(argb: Long, nearest: AccentPreset, onChange: (Long) -> Unit) {
    val red = ((argb shr 16) and 0xFF).toFloat()
    val green = ((argb shr 8) and 0xFF).toFloat()
    val blue = (argb and 0xFF).toFloat()
    fun update(r: Float, g: Float, b: Float) {
        val next = 0xFF000000L or ((r.roundToInt().coerceIn(0, 255).toLong() shl 16) or
            (g.roundToInt().coerceIn(0, 255).toLong() shl 8) or b.roundToInt().coerceIn(0, 255).toLong())
        onChange(next)
    }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(RiffSpace.tight)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(RiffSpace.item)) {
            Box(Modifier.size(RiffDesktop.iconTarget).clip(CircleShape).background(readableAppAccent(Color(argb))))
            RiffText("${formatAccentHex(argb)} · Icon uses ${accentDisplayName(nearest)}", style = RiffText.subtitle, color = RiffColors.muted)
        }
        RiffSlider("Red", red, 0f..255f, { update(it, green, blue) }, Modifier.fillMaxWidth(), step = 5f, valueText = { "${it.roundToInt()}" })
        RiffSlider("Green", green, 0f..255f, { update(red, it, blue) }, Modifier.fillMaxWidth(), step = 5f, valueText = { "${it.roundToInt()}" })
        RiffSlider("Blue", blue, 0f..255f, { update(red, green, it) }, Modifier.fillMaxWidth(), step = 5f, valueText = { "${it.roundToInt()}" })
    }
}

/** One gradient as a small rounded preview of its mesh, with its name under it. */
@Composable internal fun GradientSwatch(gradient:ShellBackground,selected:Boolean,onClick:()->Unit) {
    val image=remember(gradient){opaqueArtworkBitmap(gradient.mesh!!,6,6)}
    val shape=androidx.compose.foundation.shape.RoundedCornerShape(RiffRadius.card)
    Column(Modifier.semantics{this.selected=selected;role=Role.RadioButton}.riffClickable(role=Role.RadioButton,label=gradient.label,onClick=onClick)
        .padding(RiffSpace.tight),horizontalAlignment=Alignment.CenterHorizontally) {
        androidx.compose.foundation.Image(image,null,Modifier.size(RiffRevamp.gradientSwatchWidth,RiffRevamp.gradientSwatchHeight).clip(shape)
            .then(if(selected)Modifier.border(RiffRevamp.dropStroke*2,RiffColors.white,shape)else Modifier),
            contentScale=androidx.compose.ui.layout.ContentScale.FillBounds,filterQuality=androidx.compose.ui.graphics.FilterQuality.High)
        Spacer(Modifier.height(RiffSpace.tight))
        RiffText(gradient.label,style=RiffText.subtitle,color=if(selected)RiffColors.white else RiffColors.muted)
    }
}

@Composable private fun StudioSectionEyebrow(title: String) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(RiffSettingsStudio.labelGap)) {
        Box(Modifier.size(RiffSettingsStudio.eyebrowDot).clip(CircleShape).background(LocalAccent.current))
        RiffText(title, style = RiffText.rowTitle, color = RiffSettingsStudio.eyebrowText)
    }
}

/** Frosted translucent studio bench (Design B + C): clean glass fill, hairline rim, accent eyebrow dot. */
@Composable internal fun SettingsCard(title:String?,modifier:Modifier=Modifier,content:@Composable ColumnScope.()->Unit) {
    val shape = RoundedCornerShape(RiffDesktop.panelRadius)
    val surface = RiffSettingsStudio.benchFill
    Column(
        modifier.fillMaxWidth()
            .riffGlass(RiffGlassRole.Card, shape, tint = surface)
            .border(RiffDesktop.hairline, RiffSettingsStudio.benchRim, shape)
            .padding(RiffSettingsStudio.benchInset),
        verticalArrangement=Arrangement.spacedBy(RiffSpace.item),
    ) {
        if(!title.isNullOrBlank()) StudioSectionEyebrow(title)
        content()
    }
}

/** A sleek frosted glass navigation row showing its current value beside a chevron. */
@Composable internal fun SettingsLinkCard(title:String,value:String,modifier:Modifier=Modifier,onClick:()->Unit) {
    val shape=RoundedCornerShape(RiffSettingsStudio.linkRadius)
    val surface=RiffSettingsStudio.benchFill
    Row(modifier.fillMaxWidth()
        .riffGlass(RiffGlassRole.Card, shape, tint = surface)
        .border(RiffDesktop.hairline,RiffSettingsStudio.benchRim,shape)
        .riffClickable(label="$title, $value",onClick=onClick).padding(horizontal=RiffSettingsStudio.benchInset,vertical=RiffDesktop.compactInset).testTag("settings_link:$title"),
        verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(RiffSpace.item)) {
        RiffText(title,style=RiffText.rowTitle,modifier=Modifier.weight(1f))
        RiffText(value,style=RiffText.subtitle,color=RiffColors.muted,maxLines=1)
        RiffIcon(RiffIcons.ChevronRight,tint=RiffColors.muted)
    }
}

@Composable internal fun OutputDeviceControls(selected:String?,devices:OutputDeviceState,dispatch:HostCommandSink) {
    SettingsCard("Audio output") {
        FlowRow(horizontalArrangement=Arrangement.spacedBy(RiffSpace.item),verticalArrangement=Arrangement.spacedBy(RiffSpace.tight)) {
            val heard=heardOutputId(selected,null,devices.endpoints)
            RiffChip("Follow Windows default",heard==null,{dispatch(DesktopCommand.SetOutputDevice(null))})
            devices.endpoints.forEach{endpoint->RiffChip(endpoint.name+if(endpoint.isDefault)" · Windows default"else "",heard==endpoint.id,{dispatch(DesktopCommand.SetOutputDevice(endpoint.id))})}
        }
        if(selected!=null&&devices.endpoints.none{it.id==selected})RiffText(
            if(devices.enumerated)"Selected device is unavailable. Riff will wait for it when you play."else "An audio output is saved. Refresh to see available devices.",color=RiffColors.muted,maxLines=3)
        RiffButton(if(devices.loading)"Refreshing outputs…"else "Refresh audio outputs",{dispatch(DesktopCommand.RefreshOutputDevices)},emphasis=ButtonEmphasis.Secondary,enabled=!devices.loading)
        devices.error?.let{RiffText(it,color=RiffColors.muted,maxLines=3)}
    }
}
