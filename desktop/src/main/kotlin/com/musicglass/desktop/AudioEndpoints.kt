package com.musicglass.desktop

import kotlinx.serialization.json.*

/** Windows endpoint identifiers are opaque and survive changes to a device's friendly name. */
internal data class AudioEndpoint(val id:String,val name:String,val isDefault:Boolean=false)
internal data class OutputDeviceState(val endpoints:List<AudioEndpoint> = emptyList(),val loading:Boolean=false,val error:String?=null,val enumerated:Boolean=false)
internal fun checkedOutputDeviceId(id:String?):String? {
    require(id==null || (id.isNotBlank() && '\u0000' !in id && id.toByteArray(Charsets.UTF_8).size<=4096)){"Invalid output device identifier"}
    return id
}
internal fun checkedAudioEndpoints(endpoints:List<AudioEndpoint>):List<AudioEndpoint> {
    require(endpoints.size<=128 && endpoints.map{it.id}.distinct().size==endpoints.size && endpoints.count{it.isDefault}<=1){"Invalid output device list"}
    endpoints.forEach{checkedOutputDeviceId(it.id);require(it.name.isNotBlank() && it.name.toByteArray(Charsets.UTF_8).size<=1024 && '\u0000' !in it.name){"Invalid output device name"}}
    return endpoints
}
internal fun encodeAudioEndpoints(endpoints:List<AudioEndpoint>):String {
    val encoded=buildJsonObject {
    put("endpoints",buildJsonArray{checkedAudioEndpoints(endpoints).forEach{endpoint->add(buildJsonObject{put("id",endpoint.id);put("name",endpoint.name);put("default",endpoint.isDefault)})}})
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
        AudioEndpoint(id.content,name.content,it.getValue("default").jsonPrimitive.boolean)
    }})
}
