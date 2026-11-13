package com.musicglass.desktop
import kotlinx.serialization.json.*
import java.io.File

internal data class HeadphoneProfileState(val name:String,val errorDb:Float,val before:EqualizerConfig) {
    fun toJson()=buildJsonObject{put("name",name);put("error",errorDb);put("before",before.toJson())}
}
internal fun headphoneProfileFromJson(value:JsonElement?):HeadphoneProfileState?=runCatching {
    val o=value?.jsonObject?:return null
    val name=o.getValue("name").jsonPrimitive.content;val error=o.getValue("error").jsonPrimitive.float
    require(name.isNotBlank()&&name.length<=300&&error.isFinite()&&error in 0f..100f)
    HeadphoneProfileState(name,error,equalizerFromJson(o.getValue("before").jsonObject))
}.getOrNull()
internal fun checkedAutoEqFit(fit:AutoEqFit):AutoEqFit {
    require(fit.name.isNotBlank()&&fit.name.length<=300&&fit.errorDb.isFinite()&&fit.errorDb in 0f..100f)
    checkedEqualizer(EqualizerConfig(manual=fit.gains));return fit.copy(gains=fit.gains.toList())
}
internal fun applyHeadphoneProfile(current:EqualizerConfig,previous:HeadphoneProfileState?,fit:AutoEqFit):Pair<EqualizerConfig,HeadphoneProfileState> {
    val checked=checkedAutoEqFit(fit)
    return current.copy(enabled=true,mode=EqMode.Manual,manual=checked.gains,preset="Custom") to HeadphoneProfileState(checked.name,checked.errorDb,previous?.before?:current)
}
internal fun revertHeadphoneProfile(current:EqualizerConfig,profile:HeadphoneProfileState)=current.copy(manual=profile.before.manual,mode=profile.before.mode,preset=profile.before.preset,enabled=profile.before.enabled)
/** Bounded local file only. No network path, directory or audio endpoint is opened. */
internal fun readPickedAutoEq(file:File):Pair<AutoEqTarget,AutoEqFit>?=runCatching {
    require(!file.path.startsWith("\\\\")&&!file.path.startsWith("//")&&file.isFile)
    val bytes=file.inputStream().use{it.readNBytes(AUTOEQ_MAX_BYTES+1)};require(bytes.size<=AUTOEQ_MAX_BYTES)
    val target=readAutoEq(file.name,bytes.toString(Charsets.UTF_8))?:return null
    target to fitAutoEq(target)
}.getOrNull()
