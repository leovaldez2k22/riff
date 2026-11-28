package com.musicglass.data
/** Remove fields absent from the old schema before a test downgrades its version marker. */
internal fun java.sql.Statement.dropTransitionFacts(){
    dropLyricsLifecycle()
 val columns=executeQuery("PRAGMA table_info(track)").use{r->buildSet{while(r.next())add(r.getString("name"))}}
 for(name in listOf("track_number","is_live","is_video"))if(name in columns)execute("ALTER TABLE track DROP COLUMN $name")
}

internal fun java.sql.Statement.dropLyricsLifecycle(){
    dropSyncLog()
    execute("DROP TABLE downloaded_lyrics");execute("DROP TABLE lyrics_preferences");execute("DROP TABLE lyrics_retry");execute("DROP INDEX lyrics_cache_age")
}

internal fun java.sql.Statement.dropSyncLog(){
    dropSearchable()
    execute("DROP INDEX IF EXISTS sync_change_log_seq")
    execute("DROP TABLE IF EXISTS sync_change_log")
    execute("DROP TABLE IF EXISTS sync_peer_cursor")
    execute("DROP TABLE IF EXISTS sync_hidden_item")
}

internal fun java.sql.Statement.dropSearchable(){
    execute("DROP TRIGGER IF EXISTS track_ai")
    execute("DROP TRIGGER IF EXISTS track_ad")
    execute("DROP TRIGGER IF EXISTS track_au")
    execute("DROP TABLE IF EXISTS track_fts")
    val columns=executeQuery("PRAGMA table_info(track)").use{r->buildSet{while(r.next())add(r.getString("name"))}}
    if("searchable" in columns)execute("ALTER TABLE track DROP COLUMN searchable")
}
