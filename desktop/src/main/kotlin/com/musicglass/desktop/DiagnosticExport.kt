package com.musicglass.desktop

import kotlinx.serialization.json.*

/**
 * Export only diagnostics, never the session/configuration. Strings lose paths, network identifiers and secrets.
 * Parity with Android's DiagnosticEvent (22 November 2026): a string value is kept only with the shape of a number,
 * word, code or class name ([diagnosticShape]); a title, a device ID or a message is not.
 */
internal fun redactDiagnostics(value:JsonElement):JsonElement {
    fun path(text:String)=Regex("""(?i)\\\\[^\s]+|(?:https?|file)://|[a-z]:[\\/]|(?:^|[\s=])/(?:[^\s/]+/)""").containsMatchIn(text)
    fun cleanKey(text:String):String=if(path(text))"[redacted path or address]"else text
    fun clean(text:String):String=when{path(text)->"[redacted path or address]";!diagnosticShape(text)->"[redacted]";else->text}
    return when(value) {
        is JsonObject->JsonObject(value.entries.associate{(key,item)->cleanKey(key) to
            if(Regex("(?i)token|cookie|credential|authorization|password|visitor|email|secret|api[_-]?key|session[_-]?key|^sk$").containsMatchIn(key))JsonPrimitive("[redacted]")else redactDiagnostics(item)
        })
        is JsonArray->JsonArray(value.map(::redactDiagnostics))
        is JsonPrimitive->if(value.isString)JsonPrimitive(clean(value.content))else value
        else->value
    }
}
