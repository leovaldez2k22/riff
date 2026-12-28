package com.musicglass.personal
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp

@Composable internal fun SongActionMenu(expanded:Boolean,onDismissRequest:()->Unit,modifier:Modifier=Modifier,content:@Composable ColumnScope.()->Unit) {
    // The pop-out look (RiffMenu); the glass draws its own rim.
    val panel=modifier.widthIn(min=RiffMenu.minWidth,max=RiffMenu.maxWidth).clip(RoundedCornerShape(RiffMenu.corner))
    DropdownMenu(expanded,onDismissRequest,if(expanded) panel.frostedPopupBackground(RiffMenu.corner) else panel,shape=RoundedCornerShape(RiffMenu.corner),
        containerColor=androidx.compose.ui.graphics.Color.Transparent,tonalElevation=0.dp,shadowElevation=16.dp) {
        androidx.compose.runtime.CompositionLocalProvider(LocalRiffBackdrop provides null, LocalPageBackdrop provides null) {
            content()
        }
    }
}
@Composable internal fun SongActionItem(label:String,onClick:()->Unit) {
    val icon=when(label) {
        "Edit"->Icons.Rounded.Edit;"Delete"->Icons.Rounded.DeleteOutline;"Keep as a playlist"->Icons.Rounded.PlaylistAdd;"Sing"->Icons.Rounded.Mic;"Sound effects"->Icons.Rounded.SurroundSound
        "View artist"->Icons.Rounded.Person;"View album"->Icons.Rounded.Album
        "Add to queue"->Icons.Rounded.QueueMusic
        "Add to playlist"->Icons.Rounded.PlaylistAdd;"Share song","Share song.link","Share YouTube Music link","Share"->Icons.Rounded.Share;"Playback tools"->Icons.Rounded.Tune
        "Sleep timer"->Icons.Rounded.Bedtime;"Playback speed"->Icons.Rounded.Speed;"Stats for nerds"->Icons.Rounded.Analytics;"Show visualizer","Hide visualizer"->Icons.Rounded.GraphicEq;"Equalizer"->Icons.Rounded.Equalizer;"View credits"->Icons.Rounded.Info;"About this song"->Icons.Rounded.AutoStories;"Favorite"->Icons.Rounded.StarBorder
        "Download details"->Icons.Rounded.Info;"Resume download","Retry missing assets"->Icons.Rounded.Refresh
        "Keep downloaded"->Icons.Rounded.DownloadDone;"Pause download"->Icons.Rounded.Pause;"Remove download"->Icons.Rounded.DeleteOutline
        "Download song"->Icons.Rounded.Download;"Not interested","Never play this song","Never play this artist"->Icons.Rounded.Block;"Play this song again","Play this artist again"->Icons.AutoMirrored.Rounded.Undo;"Open"->Icons.Rounded.OpenInNew;"Select"->Icons.Rounded.CheckCircleOutline;"Set as ringtone"->Icons.Rounded.RingVolume;"Export as M4A"->Icons.Rounded.IosShare;"Shuffle"->Icons.Rounded.Shuffle;"Copy to YouTube Music"->Icons.Rounded.CloudUpload;"Remove from this phone"->Icons.Rounded.DeleteOutline;"Remove from queue"->Icons.Rounded.DeleteOutline
        "Your history with this"->Icons.Rounded.History;"Play"->Icons.Rounded.PlayArrow;"Pin to speed dial"->Icons.Rounded.PushPin;"Unpin from speed dial"->Icons.Rounded.PushPin;else->Icons.Rounded.LibraryMusic
    }
    // The pop-out look (RiffMenu): the icon leads, the words are regular, and rows are not ruled one from the next.
    val tint=if(label.startsWith("Remove")) Pink else White
    DropdownMenuItem(text={Text(keyLabel(label),color=tint,style=RiffMenu.text)},onClick = if(label in setOf("Favorite","Add to queue","Add to playlist")) onClick else hapticClick(onClick),
        // Material leaves 12 dp after the icon; the reference has 16.
        leadingIcon={Icon(icon,null,tint=tint,modifier=Modifier.padding(end=RiffMenu.iconGap-12.dp).size(RiffMenu.icon))},
        modifier=Modifier.heightIn(min=RiffMenu.row),contentPadding=PaddingValues(horizontal=RiffMenu.edge))
}

/** A hairline between groups of rows, as the reference has. */
@Composable internal fun SongActionDivider() =
    HorizontalDivider(color=RiffMenu.dividerColor,modifier=Modifier.padding(horizontal=RiffMenu.dividerInset,vertical=4.dp))

/**
 * Owner, 24 November 2026: share only the YouTube Music link directly (song.link removed from menus).
 */
@Composable internal fun ShareSongChoice(title: String, artist: String, videoId: String, onShare: (String) -> Unit, onDismiss: () -> Unit) {
    val music = songShareText(title, artist, videoId)
    LaunchedEffect(music) {
        onDismiss()
        music?.let(onShare)
    }
}
