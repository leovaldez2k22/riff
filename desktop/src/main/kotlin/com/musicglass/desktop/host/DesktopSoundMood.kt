package com.musicglass.desktop

import com.musicglass.desktop.automix.BlendMode
import kotlinx.serialization.json.*

/** Same four sound moods as the phone's Moods.kt; a saved mood contains settings only, never account data. */
internal data class DesktopSoundMood(val name:String,val blend:Boolean,val mode:BlendMode,val durationMs:Int,
    val boost:Int?,val normalize:Boolean,val dataSaver:Boolean?=null)
internal val desktopSoundMoods=listOf(
    DesktopSoundMood("Party",true,BlendMode.Automix,6000,150,false),
    DesktopSoundMood("Focus",true,BlendMode.Smart,6000,null,true),
    DesktopSoundMood("Commute",true,BlendMode.Crossfade,3000,130,true,true),
    DesktopSoundMood("Night",true,BlendMode.Smart,6000,null,true,false))
internal fun currentSoundMood(state:DesktopSettings,name:String)=DesktopSoundMood(name,state.crossfadeEnabled,
    state.blendMode,state.blendLengthMs,state.boostPercent.takeIf{state.volumeBoost},state.normalizationEnabled,state.dataSaver)
internal fun DesktopSoundMood.matches(state:DesktopSettings)=blend==state.crossfadeEnabled&&
    (!blend||mode==state.blendMode)&&(mode!=BlendMode.Crossfade||durationMs==state.blendLengthMs)&&
    boost==state.boostPercent.takeIf{state.volumeBoost}&&normalize==state.normalizationEnabled&&
    (dataSaver==null||dataSaver==state.dataSaver)
internal fun activeSoundMood(state:DesktopSettings):DesktopSoundMood? {
    val all=desktopSoundMoods+state.savedSoundMoods
    return all.firstOrNull{it.name==state.chosenSoundMood&&it.matches(state)}?:all.lastOrNull{it.matches(state)}
}
internal fun encodeSoundMoods(moods:List<DesktopSoundMood>)=buildJsonArray {
    moods.take(20).forEach{m->add(buildJsonObject{
        put("name",m.name.take(80));put("blend",m.blend);put("mode",m.mode.wire);put("ms",m.durationMs)
        m.boost?.let{put("boost",it)};put("normalize",m.normalize);m.dataSaver?.let{put("dataSaver",it)}
    })}
}
internal fun decodeSoundMoods(value:JsonElement?):List<DesktopSoundMood> = (value as? JsonArray).orEmpty().take(20).mapNotNull { item->
    runCatching {
        val o=item.jsonObject
        val name=o.getValue("name").jsonPrimitive.content.trim().takeIf{it.length in 1..80&&!it.any(Char::isISOControl)}?:return@runCatching null
        val mode=BlendMode.entries.firstOrNull{it.wire==o["mode"]?.jsonPrimitive?.contentOrNull}?:return@runCatching null
        val ms=o["ms"]?.jsonPrimitive?.intOrNull?.takeIf{it in 1000..12000}?:return@runCatching null
        val boost=o["boost"]?.jsonPrimitive?.intOrNull?.takeIf{it in 100..300}
        DesktopSoundMood(name,o.getValue("blend").jsonPrimitive.boolean,mode,ms,boost,
            o.getValue("normalize").jsonPrimitive.boolean,o["dataSaver"]?.jsonPrimitive?.booleanOrNull)
    }.getOrNull()
}.distinctBy{it.name}
