package com.musicglass.data
/** Remove fields absent from the old schema before a test downgrades its version marker. */
internal fun java.sql.Statement.dropTransitionFacts(){
 val columns=executeQuery("PRAGMA table_info(track)").use{r->buildSet{while(r.next())add(r.getString("name"))}}
 for(name in listOf("track_number","is_live","is_video"))if(name in columns)execute("ALTER TABLE track DROP COLUMN $name")
}
