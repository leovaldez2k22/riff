package com.musicglass.desktop

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.loadImageBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.ZoneId

/**
 * Recovery R4.11 (vision 2.1, M10): the picked mood's photo behind Home - full width, the top 60 % of the page, fading
 * to transparent over its lower half with smoothstep stops. It cross-fades over `ambientMs` when the mood changes and
 * fades out when "All" is picked (the caller stops drawing it). The photo source is the provider's own daily mood photo;
 * nothing is invented when it is missing.
 */
@Composable internal fun MoodBackdrop(mood:HomeMood,repository:DailyMoodPhotos) {
    val motion=LocalMotionPolicy.current
    val photo by produceState<MoodPhoto?>(null,mood.title,repository) {
        while(isActive) {
            value=repository.obtain(mood.title)
            val next=LocalDate.now().plusDays(1).atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
            delay((next-System.currentTimeMillis()).coerceAtLeast(60_000))
        }
    }
    val image by produceState<ImageBitmap?>(null,photo?.file?.path,photo?.day) {
        value=withContext(Dispatchers.IO){photo?.file?.let{file->runCatching{file.inputStream().use(::loadImageBitmap)}.getOrNull()}}
    }
    AnimatedContent(targetState=image,label="mood photo",
        transitionSpec={
            fadeIn(GlassMotion.timed(GlassMotion.ambientMs,motion)) togetherWith
                fadeOut(GlassMotion.timed(GlassMotion.ambientMs,motion))
        }) {bitmap->
        if(bitmap==null)Box(Modifier.fillMaxSize()) else BoxWithConstraints(Modifier.fillMaxSize()) {
            Image(bitmap,photo?.mood,Modifier.fillMaxWidth().height(maxHeight*RiffHome.photoShare).fadeToTransparent(),
                contentScale=ContentScale.Crop)
        }
    }
}

/** A smoothstep alpha mask: opaque through the top half, gone by the photo's bottom edge. */
private fun Modifier.fadeToTransparent():Modifier=graphicsLayer{compositingStrategy=CompositingStrategy.Offscreen}
    .drawWithContent {
        drawContent()
        // Smoothstep: fully opaque through the top half, gone by the photo's bottom edge.
        drawRect(Brush.verticalGradient(0f to Color.Black,.35f to Color.Black,.62f to Color.Black.copy(alpha=RiffHome.photoFadeDeepAlpha),
            1f to Color.Transparent),blendMode=BlendMode.DstIn)
    }
