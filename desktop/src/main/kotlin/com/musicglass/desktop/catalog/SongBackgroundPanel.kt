package com.musicglass.desktop

import androidx.compose.runtime.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import kotlinx.coroutines.CancellationException
import java.util.Locale
import java.net.URI

internal typealias BackgroundQuery = suspend (String,String,String)->SongBackground
internal data class BackgroundSection(val heading:String,val name:String,val facts:List<String>,val article:BackgroundArticle?,val musicBrainz:String)
internal fun backgroundSections(value:SongBackground):List<BackgroundSection> = buildList {
    value.song?.takeIf { backgroundLink(it.musicBrainzUrl) }?.let { s -> add(BackgroundSection("Song",s.title,listOfNotNull(s.released?.let {"Released: $it"},s.album?.let {"Album: $it"},s.writers.takeIf {it.isNotEmpty()}?.let {"Writers: ${it.joinToString(", ")}"}),s.article?.takeIf {backgroundLink(it.url)},s.musicBrainzUrl)) }
    value.artist?.takeIf { backgroundLink(it.musicBrainzUrl) }?.let { a -> add(BackgroundSection("Artist",a.name,listOfNotNull(a.disambiguation,listOfNotNull(a.kind,a.country).joinToString(" · ").ifBlank {null},a.begin?.let {"Started: $it"}),a.article?.takeIf {backgroundLink(it.url)},a.musicBrainzUrl)) }
}

/** Only composed for the open Background tab. Leaving it cancels the request and discards the result. */
@Composable internal fun SongBackgroundPanel(track:SongItem, lookup:BackgroundQuery?=null,
    lang:String=Locale.getDefault().language.lowercase(Locale.ROOT),
    openLink:(String)->Unit={ java.awt.Desktop.getDesktop().browse(URI(it)) }) {
    val host=LocalDesktopHost.current
    val token=host?.accounts?.token?.collectAsState()?.value
    val actual:BackgroundQuery?=lookup ?: host?.let { remember(it) { it::songBackground } }
    var attempt by remember { mutableIntStateOf(0) }
    var found by remember(track.id,track.scope,track.title,track.artist,lang,token,attempt) { mutableStateOf<SongBackground?>(null) }
    LaunchedEffect(track.id,track.scope,track.title,track.artist,lang,token,attempt,actual) {
        found=try { if(track.title.isBlank() || track.artist.isBlank())SongBackground(BackgroundStatus.NotFound)
            else actual?.invoke(track.title,track.artist,lang) ?: SongBackground(BackgroundStatus.Unavailable)
        } catch(c:CancellationException) {throw c} catch(_:Exception) {SongBackground(BackgroundStatus.Unavailable)}
    }
    Column(Modifier.fillMaxSize().riffVerticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(RiffSpace.rowGap)) {
        RiffText("About this song",style=RiffText.sectionHeading,maxLines=2)
        RiffText("${track.title} · ${track.artist}",maxLines=3,color=RiffColors.muted)
        BackgroundContent(found,openLink= openLink,onRetry=if(actual==null)null else ({attempt++}))
    }
}

@Composable internal fun BackgroundContent(found:SongBackground?,openLink:(String)->Unit,onRetry:(()->Unit)?=null) {
    var linkError by remember { mutableStateOf(false) }
    fun open(url:String) { if(backgroundLink(url))linkError=runCatching {openLink(url)}.isFailure }
    when(found?.status) {
        null -> RiffText("Looking up song and artist background…",maxLines=3)
        BackgroundStatus.NotFound -> RiffText("No matching song or artist found.",maxLines=3)
        BackgroundStatus.Ambiguous -> RiffText("More than one artist has this name. No match was guessed.",maxLines=4)
        BackgroundStatus.Unavailable -> {
            RiffText("Background is unavailable. Check your connection and try again.",maxLines=4)
            onRetry?.let { BackgroundLink("Retry",it) }
        }
        BackgroundStatus.Found -> {
            val sections=backgroundSections(found)
            if(sections.isEmpty())RiffText("No matching song or artist found.",maxLines=3)
            sections.forEach { s ->
                RiffText(s.heading,color=RiffColors.muted)
                RiffText(s.name,maxLines=4)
                s.facts.forEach {RiffText(it,maxLines=Int.MAX_VALUE)}
                RiffText("Facts: MusicBrainz",color=RiffColors.muted)
                BackgroundLink("Open MusicBrainz") {open(s.musicBrainz)}
                s.article?.let {a ->
                    RiffText(a.extract,maxLines=Int.MAX_VALUE)
                    RiffText("Wikipedia (${a.lang})" + if(a.fallback)" · fallback language" else "",maxLines=3,color=RiffColors.muted)
                    BackgroundLink("Open Wikipedia article") {open(a.url)}
                } ?: RiffText("No Wikipedia article found.",maxLines=3,color=RiffColors.muted)
            }
        }
    }
    if(linkError)RiffText("Could not open the source link.",maxLines=3)
}
@Composable private fun BackgroundLink(label:String,onClick:()->Unit) {
    RiffText(label,modifier=Modifier.fillMaxWidth().riffClickable(role=Role.Button,onClickLabel=label,onClick=onClick).heightIn(min=RiffSpace.touch).padding(vertical=RiffSpace.item),maxLines=3)
}
