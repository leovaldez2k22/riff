package com.musicglass.desktop

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import java.io.File

@Composable internal fun DataTransferStage(state:DataTransferState,dispatch:HostCommandSink,modifier:Modifier=Modifier,
    chooseFile:(()->File?)?=null,chooseSaveFile:(()->File?)?=null){
    val owner=LocalDesktopWindow.current
    RiffLazyColumn(modifier.fillMaxSize(),verticalArrangement=Arrangement.spacedBy(RiffSpace.item)){
        item{RiffText("Import Android backup",style=RiffText.largeTitle)}
        item{RiffText("Import a backup exported by Riff on your phone.",color=RiffColors.muted,maxLines=2)}
        item{RiffText("Export backup",style=RiffText.rowTitle)}
        item{RiffText("Exports compatible history, playlists, pins and settings.",color=RiffColors.muted,maxLines=2)}
        item{RiffText(BACKUP_NOT_ENCRYPTED,color=RiffColors.muted,maxLines=4)}
        if(!state.busy)item{RiffButton("Export backup",{
            val file=if(chooseSaveFile!=null)chooseSaveFile()else chooseDesktopSaveFile(owner,"Export Riff backup","riff-desktop-backup.jsonl")
            file?.let{dispatch(DesktopCommand.ExportDesktopBackup(it))}
        })}
        state.exportResult?.let{result->
            item{RiffText("Exported ${result.counts.values.sum()} records",style=RiffText.rowTitle)}
            items(result.counts.entries.toList()){(type,count)->RiffText("${backupRecordLabel(type)}: $count")}
            items(result.skipped.entries.toList()){(type,count)->RiffText("${backupRecordLabel(type)}: $count — not exported",color=RiffColors.muted,maxLines=3)}
        }
        if(!state.busy)item{RiffButton("Choose backup file",{
            val file=if(chooseFile!=null)chooseFile()else chooseDesktopOpenFile(owner,"Import Riff Android backup")
            file?.let{dispatch(DesktopCommand.PreviewAndroidBackup(it))}
        })}
        state.preview?.let{preview->
            item{RiffText(preview.file.name,style=RiffText.rowTitle)}
            items(preview.counts.entries.toList()){(type,count)->RiffText("${backupRecordLabel(type)}: $count")}
            items(preview.owners){ownerEntry->RiffText(when(ownerEntry.kind){"device"->"Phone-local data → this device";"guest"->"Signed-out data → signed-out listening";else->"Account data → separate account storage; never merged into guest"},color=RiffColors.muted,maxLines=3)}
            items(preview.notImported.entries.toList()){(type,count)->RiffText("${backupRecordLabel(type)}: $count — not imported yet",color=RiffColors.muted)}
            if(preview.skippedSettings.isNotEmpty())item{RiffText("Skipped settings: "+preview.skippedSettings.joinToString(transform=::backupSettingLabel),color=RiffColors.muted,maxLines=12)}
            items(preview.problems){problem->RiffText(problem,color=RiffColors.muted,maxLines=4)}
            item{RiffText("Existing data is kept; audio files are not included.",color=RiffColors.muted,maxLines=2)}
            if(preview.valid&&!state.busy)item{RiffButton("Import backup",{dispatch(DesktopCommand.ImportAndroidBackup)},emphasis=ButtonEmphasis.Primary)}
        }
        if(state.busy)item{RiffText("${(state.progress*100).toInt()}%",style=RiffText.rowTitle)}
        // Android's Cancel (LocalDataTransferScreen): the work answers, so the message shown is what happened.
        if(state.busy)item{RiffButton("Cancel",{dispatch(DesktopCommand.CancelDataTransfer)})}
        state.message?.let{message->item{RiffText(message,color=RiffColors.muted,maxLines=8)}}
    }
}

internal fun backupRecordLabel(type:String)=when(type){
    "setting"->"Settings";"hidden"->"Hidden items";"track"->"Saved songs";"search"->"Recent searches";"play"->"Listening history";"download"->"Download list";"pin"->"Pinned items";"never_play"->"Never-play entries";"phone_list"->"Phone playlists";"phone_song"->"Songs in phone playlists";"expired_play"->"Older history entries";"history_full"->"History entries above the storage limit";"unmapped_owner"->"Records without a verified Android owner";"playlist_entry"->"Desktop playlist entries";"library_track"->"Windows library files";"device_record"->"Unsupported device data";else->"Other records"
}
private fun backupSettingLabel(name:String):String {
    val group=when(name.substringBefore('.')){"accessibility_display"->"Appearance";"audio_boost"->"Sound";"riff_equalizer"->"Equalizer";"streaming_data"->"Streaming";"crossfade"->"Transitions";"music_collections"->"History";else->return "Unrecognized setting"}
    return group+": "+name.substringAfter('.').replace('_',' ')
}

/** Android's words before an export (the_file_is_not_encrypted_it_contains). */
internal const val BACKUP_NOT_ENCRYPTED="The file is not encrypted. It contains your listening history and searches, and anyone who has the file can read it. It holds no passwords or sign-in data, and no audio."
