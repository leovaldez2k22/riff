package com.musicglass.desktop

import com.musicglass.data.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.serialization.json.*
import java.io.File

internal data class DataTransferState(val preview:ImportPreview?=null,val busy:Boolean=false,val progress:Float=0f,val message:String?=null,val exportResult:ExportResult?=null)

/** Host owns all UI/settings changes. Parsing and database staging run on the IO dispatcher. */
internal fun HostContext.previewAndroidBackup(file:File){
    if(snapshot.dataTransfer.busy)return
    val data=library?:run{mutableState.value=snapshot.copy(dataTransfer=DataTransferState(message="Library storage is unavailable"));return}
    mutableState.value=snapshot.copy(dataTransfer=DataTransferState(busy=true,message="Reading backup…"))
    tracked { scope.launch(Dispatchers.IO){
        val preview=AndroidBackupImporter(data.store).preview(file)
        enqueue{if(snapshot.running)mutableState.value=snapshot.copy(dataTransfer=DataTransferState(preview=preview,message=if(preview.valid)"Ready to import"else"Backup rejected. Nothing changed."))}
    }}
}
/** Android's Cancel: an import stops between records, before its copy replaces the library; an export's job is cancelled. */
internal fun HostContext.cancelDataTransfer(){
    if(!snapshot.dataTransfer.busy)return
    transferStop.set(true)
    if(snapshot.dataTransfer.message?.startsWith("Exporting")==true)transferJob?.cancel()
    mutableState.value=snapshot.copy(dataTransfer=snapshot.dataTransfer.copy(message="Stopping…"))
}
internal fun HostContext.importAndroidBackup(){
    if(snapshot.dataTransfer.busy)return
    val preview=snapshot.dataTransfer.preview?.takeIf{it.valid}?:return
    val data=library?:return
    mutableState.value=snapshot.copy(dataTransfer=snapshot.dataTransfer.copy(busy=true,message="Importing backup…"))
    val stop=transferStop.apply{set(false)}
    transferJob=tracked {scope.launch(Dispatchers.IO){
        try{
            val result=AndroidBackupImporter(data.store).import(preview,{progress->enqueue{if(snapshot.running)mutableState.value=snapshot.copy(dataTransfer=snapshot.dataTransfer.copy(progress=progress))}},stop::get)
            enqueue{if(snapshot.running){
                try{
                    encoreMixes.accountChanged()
                    if(snapshot.currentRoute==WorkspaceRoute.Home)encoreMixes.load()
                    refreshNeverPlay()
                    applyBackupDeviceRecords(result.deviceRecords)
                    saveSettings();persistPlaybackSnapshot()
                    mutableState.value=snapshot.copy(dataTransfer=snapshot.dataTransfer.copy(busy=false,progress=1f,
                        message="Imported ${result.added} entries; ${result.present} already present. Settings, recent searches and pinned items merged. "+result.notImported.filterKeys{it in setOf("expired_play","history_full","never_play_full")}.entries.joinToString{"${backupRecordLabel(it.key)}: ${it.value} not imported. "}+"Your previous library was backed up."))
                }catch(_:Exception){mutableState.value=snapshot.copy(dataTransfer=snapshot.dataTransfer.copy(busy=false,progress=1f,message="Database imported; some settings or device data could not be saved. The previous database backup is available; retry this file."))}
            }}
        }catch(_:kotlinx.coroutines.CancellationException){enqueue{if(snapshot.running)mutableState.value=snapshot.copy(dataTransfer=snapshot.dataTransfer.copy(busy=false,progress=0f,message="Import cancelled. Nothing was changed."))}}
        catch(error:Exception){enqueue{if(snapshot.running)mutableState.value=snapshot.copy(dataTransfer=snapshot.dataTransfer.copy(busy=false,message=if(error.message==NEWER_BACKUP)NEWER_BACKUP else "Import could not finish. Check the file and storage, then retry. If replacement began, the previous database backup is retained."))}}
    }}
}

/**
 * T2/T5.1: applies `episode_progress` device records to the local library. Every field is validated here as well as in
 * the exporter, so a hand-made backup cannot store a negative position, an unbounded id or an unknown scope.
 */
internal fun HostContext.applyBackupEpisodeProgressRecords(records:List<BackupDeviceRecord>){
    val store=library?.store?:return
    val repo=EpisodeProgressRepository(store)
    for(record in records){
        if(record.type!="episode_progress")continue
        val scope=runCatching{Scopes.validate(record.scope)}.getOrNull()?:continue
        if(scope!=Scopes.LOCAL&&scope!=Scopes.GUEST&&!scope.startsWith("account_"))continue
        val o=record.value
        fun text(key:String)=(o[key] as? JsonPrimitive)?.takeIf{it.isString}?.content
        val episode=text("episode")?.takeIf{it.length in 1..32768}?:continue
        val show=text("show")?.takeIf{it.length in 1..32768}
        val position=(o["position"] as? JsonPrimitive)?.longOrNull?.coerceAtLeast(0L)?:continue
        val duration=(o["duration"] as? JsonPrimitive)?.longOrNull?.coerceAtLeast(0L)?:continue
        val completed=(o["completed"] as? JsonPrimitive)?.booleanOrNull?:false
        val updated=(o["updated"] as? JsonPrimitive)?.longOrNull?.coerceAtLeast(0L)?:System.currentTimeMillis()
        runCatching{repo.save(EpisodeProgressRecord(scope,episode,show,position,duration,completed,updated))}
    }
}

internal fun HostContext.applyBackupDeviceRecords(records:List<BackupDeviceRecord>){
    val old=DesktopSettings.from(snapshot)
    val fields=old.toJson().toMutableMap();var eq=old.equalizer
    var privacy=snapshot.historyPrivacy
    var searches=snapshot.recentSearches
    var pins=old.speedDialPins
    val hiddenImports=mutableListOf<NotInterestedEntry>()
    var limited=0
    for(record in records)when(record.type){
        "setting"->{
            val name=(record.value["k"] as JsonPrimitive).content
            val raw=record.value["v"] as JsonPrimitive
            // T5.1: the living backdrop travels as its own setting; Android has no equivalent field to validate it.
            if(name==LIVING_BACKDROP_BACKUP_SETTING){
                if(!raw.isString)raw.booleanOrNull?.let{fields["livingBackdrop"]=JsonPrimitive(it)}
                continue
            }
            val value=AndroidBackupSettings.value(name,raw)?:continue
            when(val field=AndroidBackupSettings.field(name)){
                "historyEnabled"->privacy=privacy.copy(saveHistory=value.boolean)
                "historyRetentionDays"->{if(privacy.retentionDays!=0&&value.int>=privacy.retentionDays)privacy=privacy.copy(retentionDays=value.int)else limited++}
                "legacyQuality"->{if(records.none{it.type=="setting"&&(it.value["k"] as? JsonPrimitive)?.content=="streaming_data.song_quality_unmetered"})fields["unmeteredQuality"]=value;if(records.none{it.type=="setting"&&(it.value["k"] as? JsonPrimitive)?.content=="streaming_data.song_quality_metered"})fields["meteredQuality"]=value}
                "legacySmart"->{if(records.none{it.type=="setting"&&(it.value["k"] as? JsonPrimitive)?.content=="crossfade.mode"})fields["blendMode"]=JsonPrimitive(if(value.boolean)"smart"else"crossfade")}
                "equalizer.enabled"->eq=eq.copy(enabled=value.boolean)
                "equalizer.mode"->eq=eq.copy(mode=EqMode.entries.first{it.key==value.content})
                "equalizer.tone_x"->eq=eq.copy(toneX=value.int)
                "equalizer.tone_y"->eq=eq.copy(toneY=value.int)
                "equalizer.focused"->eq=eq.copy(focused=value.boolean)
                "equalizer.balance"->eq=eq.copy(balance=value.float)
                "equalizer.manual"->eq=eq.copy(manual=value.content.split(',').map(String::toFloat))
                "equalizer.preset"->{if(value.content in EQ_PRESETS||value.content=="Custom")eq=eq.copy(preset=value.content)}
                null->Unit
                else->fields[field]=value
            }
        }
        "pin"->{
            val o=record.value
            fun text(key:String)=(o[key] as? JsonPrimitive)?.contentOrNull
            val pin=ProviderHomeCard(text("title").orEmpty(),text("subtitle").orEmpty(),text("artwork"),text("id"),text("browse"),CatalogKind.entries.firstOrNull{it.name==text("kind")}?:if(text("id")!=null)CatalogKind.Song else CatalogKind.Playlist,text("artistId")?.ifBlank{null},text("albumId")?.ifBlank{null},text("album").orEmpty())
            if(pins.none{it.key()==pin.key()}){if(pins.size<SPEED_DIAL_SIZE)pins=pins+pin else limited++}
        }
        "search"->{val q=(record.value["q"] as JsonPrimitive).content;val existing=searches[record.scope].orEmpty();if(q !in existing){if(existing.size<20&&(record.scope in searches||searches.size<20))searches=searches+(record.scope to (existing+q)) else limited++}}
        "hidden"->{
            val o=record.value
            val key=(o["key"] as? JsonPrimitive)?.contentOrNull.orEmpty()
            if(key.isNotBlank()) {
                hiddenImports += NotInterestedEntry(
                    key = key,
                    title = (o["title"] as? JsonPrimitive)?.contentOrNull.orEmpty(),
                    subtitle = (o["subtitle"] as? JsonPrimitive)?.contentOrNull.orEmpty(),
                    artworkUrl = (o["artwork"] as? JsonPrimitive)?.contentOrNull?.takeIf { it.startsWith("https://") },
                    song = (o["song"] as? JsonPrimitive)?.booleanOrNull ?: true,
                    at = (o["at"] as? JsonPrimitive)?.longOrNull ?: 0L,
                )
            }
        }
    }
    if (hiddenImports.isNotEmpty()) { notInterested.addAll(hiddenImports); mutableState.value = snapshot.copy(notInterestedEntries = notInterested.entries()) }
    // T2/T5.1: podcast episode progress (position, duration, completed) round-trips as its own device record type.
    applyBackupEpisodeProgressRecords(records)
    val next=DesktopSettings.fromJson(JsonObject(fields)).copy(equalizer=eq,eqPreset=eq.preset,speedDialPins=pins)
    if(old.livingBackdrop!=next.livingBackdrop)handle(DesktopCommand.SetLivingBackdrop(next.livingBackdrop))
    if(old.reducedMotion!=next.reducedMotion)handle(DesktopCommand.SetReducedMotion(next.reducedMotion))
    if(old.glassQuality!=next.glassQuality)handle(DesktopCommand.SetGlassQuality(next.glassQuality))
    if(old.volumeBoost!=next.volumeBoost)handle(DesktopCommand.SetVolumeBoost(next.volumeBoost))
    if(old.boostPercent!=next.boostPercent)handle(DesktopCommand.SetBoostPercent(next.boostPercent))
    if(old.normalizationEnabled!=next.normalizationEnabled)handle(DesktopCommand.SetNormalization(next.normalizationEnabled))
    if(old.resumeOutput!=next.resumeOutput||old.pauseOnMute!=next.pauseOnMute)handle(DesktopCommand.SetRouteOptions(next.resumeOutput,next.pauseOnMute))
    if(old.skipAllSilence!=next.skipAllSilence)handle(DesktopCommand.SetSkipAllSilence(next.skipAllSilence))
    if(old.skipEndSilence!=next.skipEndSilence)handle(DesktopCommand.SetSkipEndSilence(next.skipEndSilence))
    if(old.equalizer!=next.equalizer)handle(DesktopCommand.SetEqualizer(next.equalizer))
    if(old.crossfadeEnabled!=next.crossfadeEnabled||old.blendMode!=next.blendMode||old.blendLengthMs!=next.blendLengthMs)handle(DesktopCommand.SetBlend(next.blendMode,next.blendLengthMs,next.crossfadeEnabled))
    if(old.unmeteredQuality!=next.unmeteredQuality||old.meteredQuality!=next.meteredQuality||old.dataSaver!=next.dataSaver)handle(DesktopCommand.SetStreamingPolicy(DesktopStreamingPolicy(next.unmeteredQuality,next.meteredQuality,next.dataSaver,next.cacheSizeBytes)))
    if(privacy!=snapshot.historyPrivacy){
        // Import is additive: changing the preference must not run the normal pruning command.
        checkNotNull(library).store.transaction(durable=true){setPrivacy(Scopes.LOCAL,privacy);setPrivacy(Scopes.GUEST,privacy)}
        mutableState.value=snapshot.copy(historyPrivacy=privacy)
    }
    mutableState.value=snapshot.copy(recentSearches=searches,speedDialPins=pins,eqPreset=next.eqPreset,
        notificationMessage=if(limited>0)"Backup: $limited settings, searches or pins were kept unchanged to preserve existing data or desktop limits."else snapshot.notificationMessage)
}
