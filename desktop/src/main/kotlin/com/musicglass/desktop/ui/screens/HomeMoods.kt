package com.musicglass.desktop

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.loadImageBitmap
import kotlinx.coroutines.*
import java.time.*

@Composable internal fun HomeMoods(moods:List<HomeMood>,selected:HomeMood?,dispatch:HostCommandSink) {
    RiffLazyRow(Modifier.fillMaxWidth().height(RiffDesktop.desktopRowHeight),horizontalArrangement=Arrangement.spacedBy(RiffSpace.item)) {
        item {DataAction("All",selected==null){dispatch(DesktopCommand.SelectHomeMood(null))}}
        items(moods,key={it.title}){mood->DataAction(mood.title,mood==selected){dispatch(DesktopCommand.SelectHomeMood(mood))}}
    }
}
@Composable internal fun MoodPhotograph(mood:String,repository:DailyMoodPhotos) {
    val photo by produceState<MoodPhoto?>(null,mood,repository) {
        while(isActive) {
            value=repository.obtain(mood)
            val next=LocalDate.now().plusDays(1).atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
            delay((next-System.currentTimeMillis()).coerceAtLeast(60_000))
        }
    }
    val image by produceState<ImageBitmap?>(null,photo?.file?.path,photo?.day) {
        value=withContext(Dispatchers.IO){photo?.file?.let{file->runCatching{file.inputStream().use(::loadImageBitmap)}.getOrNull()}}
    }
    val current=photo?:return
    Box(Modifier.fillMaxWidth().height(RiffDesktop.moodHeroHeight)) {
        image?.let{Image(it,current.mood,Modifier.fillMaxSize(),contentScale=ContentScale.Crop)}
        Column(Modifier.fillMaxSize().background(RiffColors.ink.copy(alpha=RiffOpacity.photoScrim)).padding(RiffSpace.screenEdge),verticalArrangement=Arrangement.Bottom) {
            RiffText(mood,style=RiffText.headline)
            val label="${current.author} · ${current.license}"
            val uri=runCatching{java.net.URI(current.page)}.getOrNull()
            if(uri?.scheme=="https")DataAction(label,textColor=RiffColors.white){java.awt.Desktop.getDesktop().browse(uri)}else RiffText(label,style=RiffText.subtitle)
            val license=runCatching{java.net.URI(current.licenseUrl)}.getOrNull()
            if(license?.scheme=="https")DataAction("License",textColor=RiffColors.white){java.awt.Desktop.getDesktop().browse(license)}
        }
    }
}
