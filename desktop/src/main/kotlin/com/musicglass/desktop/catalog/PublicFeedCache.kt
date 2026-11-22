package com.musicglass.desktop

import kotlinx.serialization.json.*

internal fun encodePublicFeed(sections:List<ProviderHomeSection>)=JsonArray(sections.take(100).map{shelf->buildJsonObject {
    put("title",shelf.title.take(500))
    put("cards",JsonArray(shelf.cards.take(1000).map{card->
        val fields=encodeSpeedDialPins(listOf(card)).single().jsonObject.toMutableMap()
        card.durationMs?.let{fields["duration"]=JsonPrimitive(it)}
        JsonObject(fields)
    }))
    shelf.more?.let{more->put("browse",more.browseId);more.params?.let{put("params",it)}}
}})
internal fun decodePublicFeed(value:JsonElement):List<ProviderHomeSection> = value.jsonArray.take(100).map{node->
    val shelf=node.jsonObject
    val cards=(shelf["cards"] as? JsonArray).orEmpty().take(1000).mapNotNull{card->
        decodeSpeedDialPins(JsonArray(listOf(card))).singleOrNull()?.copy(durationMs=card.jsonObject["duration"]?.jsonPrimitive?.longOrNull?.takeIf{it>=0})
    }
    val id=shelf["browse"]?.jsonPrimitive?.contentOrNull?.takeIf{it.matches(Regex("[A-Za-z0-9_-]{1,300}"))}
    ProviderHomeSection(shelf.getValue("title").jsonPrimitive.content,cards,id?.let{ProviderMoreEndpoint(it,shelf["params"]?.jsonPrimitive?.contentOrNull?.takeIf{it.length<=32768})})
}

internal fun publicFeedKey(scope:String,podcasts:Boolean,category:String)=ScopedFeedKey(if(podcasts)scope else com.musicglass.data.Scopes.GUEST,if(podcasts)(if(category=="For you")"public-podcasts"else"public-podcasts:$category")else"public-radio:$category")
