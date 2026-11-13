package com.musicglass.desktop

import kotlinx.serialization.json.*

/** Export only diagnostics, never the session/configuration. Strings lose paths, network identifiers and secrets. */
internal fun redactDiagnostics(value:JsonElement):JsonElement {
    fun clean(text:String):String=if(
        Regex("""(?i)\\\\[^\s]+|(?:https?|file)://|[a-z]:[\\/]|(?:^|[\s=])/(?:[^\s/]+/)""").containsMatchIn(text)
    )"[redacted path or address]"else text
    return when(value) {
        is JsonObject->JsonObject(value.entries.associate{(key,item)->clean(key) to
            if(Regex("(?i)token|cookie|credential|authorization|password|visitor|email|secret|api[_-]?key|session[_-]?key|^sk$").containsMatchIn(key))JsonPrimitive("[redacted]")else redactDiagnostics(item)
        })
        is JsonArray->JsonArray(value.map(::redactDiagnostics))
        is JsonPrimitive->if(value.isString)JsonPrimitive(clean(value.content))else value
        else->value
    }
}
