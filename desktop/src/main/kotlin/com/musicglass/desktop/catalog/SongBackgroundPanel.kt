package com.musicglass.desktop

import androidx.compose.runtime.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.ui.Modifier
import androidx.compose.foundation.background
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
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
    // Features 26 and 38: YouTube Music's own credits and the other versions, above what MusicBrainz and Wikipedia say.
    val about by produceState<SongAbout?>(null,track.id,token) {
        value=null
        value=try {host?.songAbout(track)} catch(c:CancellationException) {throw c} catch(_:Exception) {null}
    }
    Column(Modifier.fillMaxSize().riffVerticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(RiffSpace.rowGap)) {
        RiffText("About this song",style=RiffText.sectionHeading,maxLines=2)
        RiffText("${track.title} · ${track.artist}",maxLines=3,color=RiffColors.muted)
        about?.let {AboutTop(it,track,host!!::dispatch)}
        host?.let {h->SongFamilySection(track,h::songFamily,h::familySong,h::dispatch)}
        BackgroundContent(found,openLink= openLink,onRetry=if(actual==null)null else ({attempt++}))
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable internal fun AboutTop(about:SongAbout,track:SongItem,dispatch:HostCommandSink) {
    about.shownCredits(track.artist).forEach {credit->
        RiffText(credit.role,color=RiffColors.muted)
        FlowRow(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(RiffSpace.tight)) {
            credit.names.forEachIndexed {i,name->
                RowLink(if(i<credit.names.lastIndex)"$name," else name,"Search for $name",RiffText.body,RiffColors.white) {
                    dispatch(DesktopCommand.CloseSongBackground);dispatch(DesktopCommand.SetRoute(WorkspaceRoute.Search))
                    dispatch(DesktopCommand.SetSearchQuery(name));dispatch(DesktopCommand.SubmitSearch(name,exact=true))
                }
            }
        }
    }
    about.rights?.let {RiffText(it.line(),color=RiffColors.muted,maxLines=3)}
    if(about.versions.isNotEmpty()) {
        RiffText("Other versions",style=RiffText.rowTitle)
        Column(Modifier.fillMaxWidth()) {about.versions.take(8).forEach {song->VersionRow(song,dispatch)}}
    }
}
@Composable private fun VersionRow(song:SongItem,dispatch:HostCommandSink) {
    val shape=androidx.compose.foundation.shape.RoundedCornerShape(RiffRedesignShell.songRowCorner)
    SongRowFrame(song,dispatch,onPlay={dispatch(DesktopCommand.PlayTrack(song))},label="Play ${song.title}") {row->
        Row(Modifier.fillMaxWidth().clip(shape).background(row.background(Color.Transparent),shape).then(row.touch).padding(RiffSpace.tight),
            verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(RiffSpace.item)) {
            Box(Modifier.size(RiffSpace.touch).clip(androidx.compose.foundation.shape.RoundedCornerShape(RiffRadius.artwork)).trackArtwork(song))
            Column(Modifier.weight(1f)) {
                RiffText(song.title,style=RiffText.body)
                SongLine(song,dispatch,RiffText.subtitle,RiffColors.muted)
            }
            SongRowMore(row,RiffSpace.touch,RiffSpace.icon,RiffColors.white)
        }
    }
}

private data class FamilyGroup(val heading:String,val songs:List<SongItem>)
/**
 * Feature 56. MusicBrainz is asked with the panel; YouTube Music only after a press, one song after the other, and only
 * what it has is shown. A song with no known relations has no such section.
 */
@Composable internal fun SongFamilySection(track:SongItem,family:suspend(SongItem)->SongFamily,find:suspend(FamilySong)->SongItem?,dispatch:HostCommandSink) {
    val known by produceState<SongFamily?>(null,track.id) {value=null;value=family(track)}
    val found=known?.takeIf{!it.isEmpty}?:return
    var asked by remember(track.id) {mutableStateOf(false)}
    var looking by remember(track.id) {mutableStateOf(false)}
    val groups=remember(track.id) {mutableStateListOf<FamilyGroup>()}
    RiffText("Song family",style=RiffText.rowTitle)
    RiffText(familyWords(found),color=RiffColors.muted,maxLines=3)
    if(!asked)BackgroundLink("Show them") {asked=true}
    else LaunchedEffect(track.id,found) {
        looking=true;groups.clear()
        try {
            for((heading,songs) in listOf("Samples" to found.samples,"The original" to listOfNotNull(found.original),"Sampled by" to found.sampledBy,"Covers" to found.covers))for(wanted in songs) {
                val song=try {find(wanted)} catch(c:CancellationException) {throw c} catch(_:Exception) {null}?:continue
                if(song.id==track.id||groups.any{g->g.songs.any{it.id==song.id}})continue
                val at=groups.indexOfFirst{it.heading==heading}
                if(at<0)groups+=FamilyGroup(heading,listOf(song)) else groups[at]=groups[at].copy(songs=groups[at].songs+song)
            }
        } finally {looking=false}
    }
    groups.forEach {group->
        RiffText(group.heading,color=RiffColors.muted)
        Column(Modifier.fillMaxWidth()) {group.songs.forEach {song->VersionRow(song,dispatch)}}
    }
    if(looking)RiffText("Looking for them on YouTube Music\u2026",color=RiffColors.muted)
    else if(asked&&groups.isEmpty())RiffText("YouTube Music has none of them.",color=RiffColors.muted)
    RiffText("Facts: MusicBrainz",color=RiffColors.muted)
}
internal fun familyWords(family:SongFamily):String=listOfNotNull(
    family.samples.takeIf{it.isNotEmpty()}?.let{"samples "+it.joinToString(" and "){s->"\u201c${s.title}\u201d by ${s.artist}"}},
    family.original?.let{"first by ${it.artist}"},
    family.sampledBy.takeIf{it.isNotEmpty()}?.let{"sampled by ${it.size}"+(if(it.size==1)" song" else " songs")},
    family.coverCount.takeIf{it>0}?.let{"covered by "+counted(it,"artist")},
).joinToString(", ").replaceFirstChar{it.uppercase()}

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
