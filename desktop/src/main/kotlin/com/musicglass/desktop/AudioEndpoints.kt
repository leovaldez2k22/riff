package com.musicglass.desktop

import kotlinx.serialization.json.*
import java.util.Locale

/**
 * Windows endpoint identifiers are opaque and survive changes to a device's friendly name. [formFactor] is
 * `PKEY_AudioEndpoint_FormFactor` (the Win32 `EndpointFormFactor` enum) when the audio worker reports it; a current
 * Windows worker reports 10 (`UnknownFormFactor`) if Windows has no property, while 0 is both "RemoteNetworkDevice" and
 * the backward-compatible default for an older worker or a cached list, so the friendly name decides there
 * (0.50.0 Phase 2.2, T4.2/T8.3).
 */
internal data class AudioEndpoint(val id:String,val name:String,val isDefault:Boolean=false,val formFactor:Int=0)
/**
 * Owner, 10 December 2026 (AO2): the output Riff is heard on. A pick becomes Windows' default and the saved choice goes
 * back to "follow Windows" (owner, 27 November), so a picker must not read the saved choice alone: it marks the pick,
 * else the device the audio worker reports it is playing on, else Windows' current default.
 */
internal fun heardOutputId(chosen:String?,route:String?,endpoints:List<AudioEndpoint>):String? =
    chosen?:route?.takeIf{r->endpoints.any{it.id==r}}?:endpoints.firstOrNull{it.isDefault}?.id
internal data class OutputDeviceState(val endpoints:List<AudioEndpoint> = emptyList(),val loading:Boolean=false,val error:String?=null,val enumerated:Boolean=false)

/** The six output shapes the two-tone player family draws (0.50.0 Phase 2.2, T4.2). */
internal enum class OutputDeviceKind { Speaker, Headphones, WirelessEarphones, WiredEarphones, Laptop, Tv }

/**
 * `EndpointFormFactor` (Windows `mmdeviceapi.h`): 0 remote/network, 1 speakers, 2 line level, 3 headphones, 4 microphone,
 * 5 headset, 6 handset, 7 digital passthrough, 8 S/PDIF, 9 digital display (HDMI/TV), 10 unknown.
 */
internal const val ENDPOINT_FORM_FACTOR_MAX = 10

/**
 * Which two-tone icon an output gets. A device's own name wins where it is explicit ("AirPods", "Internal Speakers",
 * "Samsung TV"); the form factor is the fallback, because Windows often reports generic "Speakers" for Bluetooth buds.
 */
internal fun classifyOutputDevice(formFactor: Int, name: String): OutputDeviceKind {
    val n = name.lowercase(Locale.ROOT)
    fun has(vararg keys: String) = keys.any { it in n }
    // Earphones first: "wired earphones", "Galaxy Buds" and "AirPods" are all this family.
    if (has("earbud", "earbuds", "earphone", "earphones", "in-ear", "in ear", "buds"))
        return if (has("wired", "3.5", "jack", "analog")) OutputDeviceKind.WiredEarphones else OutputDeviceKind.WirelessEarphones
    if (has("headphone", "headphones", "headset", "over-ear", "over ear", "on-ear", "on ear")) return OutputDeviceKind.Headphones
    // A laptop's own speakers are the laptop's, not a room speaker.
    if (has("laptop", "notebook", "internal", "built-in", "built in", "builtin")) return OutputDeviceKind.Laptop
    if (has("tv", "television", "hdmi", "display", "monitor")) return OutputDeviceKind.Tv
    if (has("speaker", "speakers", "line out", "line-out", "spdif", "s/pdif", "digital output")) return OutputDeviceKind.Speaker
    if (has("airpods", "bluetooth", "wireless")) return OutputDeviceKind.WirelessEarphones
    if (has("wired", "3.5", "jack")) return OutputDeviceKind.WiredEarphones
    return when (formFactor) {
        3, 5 -> OutputDeviceKind.Headphones
        // Digital pass-through (7, the HDMI shape Windows reports for some receivers) and a digital display (9)
        // are the TV shape; S/PDIF (8) and line level (2) stay speakers.
        7, 9 -> OutputDeviceKind.Tv
        else -> OutputDeviceKind.Speaker
    }
}

internal fun checkedOutputDeviceId(id:String?):String? {
    require(id==null || (id.isNotBlank() && '\u0000' !in id && id.toByteArray(Charsets.UTF_8).size<=4096)){"Invalid output device identifier"}
    return id
}
internal fun checkedAudioEndpoints(endpoints:List<AudioEndpoint>):List<AudioEndpoint> {
    require(endpoints.size<=128 && endpoints.map{it.id}.distinct().size==endpoints.size && endpoints.count{it.isDefault}<=1){"Invalid output device list"}
    endpoints.forEach{
        checkedOutputDeviceId(it.id)
        require(it.name.isNotBlank() && it.name.toByteArray(Charsets.UTF_8).size<=1024 && '\u0000' !in it.name){"Invalid output device name"}
        require(it.formFactor in 0..ENDPOINT_FORM_FACTOR_MAX){"Invalid output device form factor"}
    }
    return endpoints
}
internal fun encodeAudioEndpoints(endpoints:List<AudioEndpoint>):String {
    val encoded=buildJsonObject {
    put("endpoints",buildJsonArray{checkedAudioEndpoints(endpoints).forEach{endpoint->add(buildJsonObject{
        put("id",endpoint.id);put("name",endpoint.name);put("default",endpoint.isDefault)
        // Absent on 0, so an older reader and an older worker's cached list stay byte-compatible (T4.2).
        if(endpoint.formFactor!=0)put("formFactor",endpoint.formFactor)
    })}})
    }.toString()
    require(encoded.toByteArray(Charsets.UTF_8).size<=512*1024){"Output device response too large"}
    return encoded
}
internal fun decodeAudioEndpoints(json:String):List<AudioEndpoint> {
    require(json.toByteArray(Charsets.UTF_8).size<=512*1024){"Output device response too large"}
    val entries=Json.parseToJsonElement(json).jsonObject.getValue("endpoints").jsonArray
    require(entries.size<=128){"Too many output devices"}
    return checkedAudioEndpoints(entries.map{value->value.jsonObject.let{
        val id=it.getValue("id").jsonPrimitive;val name=it.getValue("name").jsonPrimitive
        require(id.isString&&name.isString){"Invalid output device fields"}
        // A list written before form factors existed has no key and reads as 0 (unknown), never as a wrong device.
        val formFactor=(it["formFactor"] as? JsonPrimitive)?.intOrNull ?: 0
        AudioEndpoint(id.content,name.content,it.getValue("default").jsonPrimitive.boolean,formFactor)
    }})
}
