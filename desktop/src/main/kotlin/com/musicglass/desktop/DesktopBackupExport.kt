package com.musicglass.desktop

import com.musicglass.data.*
import kotlinx.coroutines.*
import kotlinx.serialization.json.*
import java.io.File

/** Capture device data on the host actor; the exporter never reads a session file or credential vault. */
internal fun HostContext.backupExportDeviceRecords():List<BackupDeviceRecord> {
    val settings=DesktopSettings.from(snapshot)
    return buildList {
        fun setting(key:String,value:JsonPrimitive){add(BackupDeviceRecord(Scopes.LOCAL,"setting",buildJsonObject{put("k",key);put("v",value)}))}
        setting("accessibility_display.reduce_motion",JsonPrimitive(settings.reducedMotion))
        // Only exact values travel: Reduced glass has no equivalent boolean on Android.
        setting("accessibility_display.frosted_glass",if(settings.glassQuality in setOf(GlassQuality.Full,GlassQuality.Solid))JsonPrimitive(settings.glassQuality==GlassQuality.Full)else JsonPrimitive("unsupported"))
        setting("audio_boost.enabled",JsonPrimitive(settings.volumeBoost));setting("audio_boost.percent",JsonPrimitive(settings.boostPercent))
        setting("audio_boost.bluetooth_resume",JsonPrimitive(settings.resumeOutput));setting("audio_boost.pause_on_mute",JsonPrimitive(settings.pauseOnMute))
        setting("audio_boost.normalize",JsonPrimitive(settings.normalizationEnabled));setting("audio_boost.skip_all_silence",JsonPrimitive(settings.skipAllSilence));setting("audio_boost.skip_end_silence",JsonPrimitive(settings.skipEndSilence))
        setting("crossfade.enabled",JsonPrimitive(settings.crossfadeEnabled));setting("crossfade.mode",JsonPrimitive(settings.blendMode.wire))
        setting("crossfade.seconds",if(settings.blendLengthMs%1000==0)JsonPrimitive(settings.blendLengthMs/1000)else JsonPrimitive(settings.blendLengthMs/1000f))
        setting("streaming_data.enabled",JsonPrimitive(settings.dataSaver))
        setting("streaming_data.song_quality_unmetered",JsonPrimitive(settings.unmeteredQuality.key));setting("streaming_data.song_quality_metered",JsonPrimitive(settings.meteredQuality.key))
        setting("music_collections.history_enabled",JsonPrimitive(snapshot.historyPrivacy.saveHistory))
        setting("music_collections.history_retention_days",JsonPrimitive(snapshot.historyPrivacy.retentionDays))
        with(settings.equalizer){
            setting("riff_equalizer.enabled",JsonPrimitive(enabled));setting("riff_equalizer.mode",JsonPrimitive(mode.key))
            setting("riff_equalizer.tone_x",JsonPrimitive(toneX));setting("riff_equalizer.tone_y",JsonPrimitive(toneY))
            setting("riff_equalizer.focused",JsonPrimitive(focused));setting("riff_equalizer.balance",JsonPrimitive(balance))
            setting("riff_equalizer.preset",JsonPrimitive(preset));setting("riff_equalizer.manual",JsonPrimitive(manual.joinToString(",")))
        }
        settings.speedDialPins.forEach{card->add(BackupDeviceRecord(Scopes.LOCAL,"pin",buildJsonObject{
            put("title",card.title);put("subtitle",card.subtitle);put("kind",card.kind.name)
            card.videoId?.let{put("id",it)};card.browseId?.let{put("browse",it)};card.artworkUrl?.let{put("artwork",it)}
            card.artistId?.let{put("artistId",it)};card.albumId?.let{put("albumId",it)};put("album",card.album)
        }))}
        snapshot.recentSearches.forEach{(scope,queries)->queries.forEach{q->add(BackupDeviceRecord(scope,"search",buildJsonObject{put("q",q)}))}}
    }
}
internal fun HostContext.exportDesktopBackup(file:File){
    if(snapshot.dataTransfer.busy)return
    val data=library?:run{mutableState.value=snapshot.copy(dataTransfer=DataTransferState(message="Library storage is unavailable"));return}
    val records=backupExportDeviceRecords()
    mutableState.value=snapshot.copy(dataTransfer=DataTransferState(busy=true,message="Exporting backup…"))
    transferStop.set(false)
    transferJob=tracked{scope.launch(Dispatchers.IO){
        try{
            require(!file.canonicalFile.toPath().startsWith(directory.canonicalFile.toPath())){"Choose a destination outside application storage"}
            val result=DesktopBackupExporter(data.store,records).export(file)
            enqueue{if(snapshot.running)mutableState.value=snapshot.copy(dataTransfer=DataTransferState(progress=1f,message="Export saved. Audio files and account sign-in are not included.",exportResult=result))}
        }catch(_:CancellationException){enqueue{if(snapshot.running)mutableState.value=snapshot.copy(dataTransfer=DataTransferState(message="Export cancelled. No backup was replaced."))}}
        catch(_:Exception){enqueue{if(snapshot.running)mutableState.value=snapshot.copy(dataTransfer=DataTransferState(message=if(transferStop.get())"Export cancelled. No backup was replaced." else "Export failed. No backup was replaced. Check the destination and try again."))}}
    }}
}
