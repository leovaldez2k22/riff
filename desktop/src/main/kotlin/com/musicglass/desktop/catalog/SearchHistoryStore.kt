package com.musicglass.desktop

/** The host session repository persists this per-account slice; never mix searches across account scopes. */
internal object SearchHistoryStore {
    fun record(previous:Map<String,List<String>>,scope:String,query:String):Map<String,List<String>> {
        com.musicglass.data.Scopes.validate(scope)
        val clean=query.trim().take(200);if(clean.isBlank())return previous
        val entries=(listOf(clean)+previous[scope].orEmpty()).distinct().take(20)
        return (previous+(scope to entries)).entries.toList().takeLast(20).associate{it.toPair()}
    }

    /** R4.12: removing one past search leaves the other scopes and entries alone. */
    fun remove(previous:Map<String,List<String>>,scope:String,query:String):Map<String,List<String>> {
        com.musicglass.data.Scopes.validate(scope)
        val remaining=previous[scope].orEmpty().filterNot{it==query}
        return if(remaining.isEmpty())previous-scope else previous+(scope to remaining)
    }
}
