package com.musicglass.desktop
import kotlinx.serialization.json.*

/** Display-only profile. No email, stable provider ID or credential is exposed here. */
internal data class AccountProfile(val name:String,val handle:String?=null,val avatarUrl:String?=null)
internal sealed interface AccountState {
    data object SignedOut:AccountState
    data object Restoring:AccountState
    data class SignedIn(val profile:AccountProfile):AccountState
    data class Expired(val profile:AccountProfile?=null,val reason:SessionProblem=SessionProblem.Unverified):AccountState
}
internal enum class SessionProblem { Refused,Unverified,Corrupt }
/** Bounded adaptation of Android's active-header/selected-account profile reader. */
internal fun parseAccountProfile(root:JsonElement):AccountProfile? {
    var visited=0
    fun find(node:JsonElement,depth:Int=0):JsonObject? {
        if(depth>40||++visited>20000)return null
        return when(node){
            is JsonObject->(node["activeAccountHeaderRenderer"] as? JsonObject)?: (node["accountHeaderRenderer"] as? JsonObject)
                ?: (node["accountItemRenderer"] as? JsonObject)?.takeIf{it["isSelected"]?.jsonPrimitive?.booleanOrNull==true}
                ?:node.values.firstNotNullOfOrNull{find(it,depth+1)}
            is JsonArray->node.firstNotNullOfOrNull{find(it,depth+1)}
            else->null
        }
    }
    fun text(node:JsonElement?):String=when(node){is JsonPrimitive->node.content;is JsonObject->(node["simpleText"] as? JsonPrimitive)?.content?: (node["runs"] as? JsonArray)?.joinToString(""){(it as? JsonObject)?.get("text")?.jsonPrimitive?.content.orEmpty()}.orEmpty();else->""}
    val h=find(root)?:return null
    val name=listOf("accountName","channelName","displayName","name").firstNotNullOfOrNull{text(h[it]).trim().takeIf{it.isNotBlank()&&!it.contains('@')}}.orEmpty().take(80)
    val handle=text(h["channelHandle"]).trim().takeIf{it.length in 2..100&&it.startsWith('@')&&it.count{c->c=='@'}==1&&!it.any(Char::isWhitespace)}
    val avatar=listOf("accountPhoto","channelAvatar","avatar","photo").firstNotNullOfOrNull{providerThumbnail(h[it])}?.takeIf{runCatching{val u=java.net.URI(it);u.scheme=="https"&&u.userInfo==null&&u.port==-1}.getOrDefault(false)}
    return if(name.isBlank()&&avatar==null)null else AccountProfile(name,handle,avatar)
}
internal fun AccountProfile.toSessionJson()=buildJsonObject{put("name",name);handle?.let{put("handle",it)};avatarUrl?.let{put("avatar",it)}}
internal fun profileFromSessionJson(o:JsonObject)=AccountProfile(o.getValue("name").jsonPrimitive.content.take(80),o["handle"]?.jsonPrimitive?.contentOrNull?.take(100),o["avatar"]?.jsonPrimitive?.contentOrNull?.take(2000))
