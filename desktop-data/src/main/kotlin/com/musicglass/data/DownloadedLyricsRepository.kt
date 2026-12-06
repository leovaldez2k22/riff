package com.musicglass.data

/** Only scoped complete-download associations with an existing saved lyric payload; never scans files or providers. */
data class DownloadedLyricRow(val track:TrackRecord,val payload:String)
data class DownloadedLyricsSnapshot(val revision:Long,val rows:List<DownloadedLyricRow>)
class DownloadedLyricsRepository(private val store:SqliteLibraryRepository) {
    val revisions get()=store.lyricsSearchRevisions
    fun snapshot(scope:String,limit:Int=2000):DownloadedLyricsSnapshot {
        Scopes.validate(scope);require(limit in 1..2000)
        return store.readSnapshot {
            val rows=store.query("""SELECT d.track_id,saved.payload FROM download_job d
                JOIN downloaded_lyrics saved ON saved.scope=d.scope AND saved.track_id=d.track_id AND saved.audio_sha256=d.sha256
                WHERE d.scope=? AND d.state='Complete' ORDER BY d.updated_ms DESC,d.track_id LIMIT ?""",scope,limit){it.getString(1) to it.getString(2)}
            DownloadedLyricsSnapshot(revisions.value,rows.mapNotNull {(id,payload)->store.get(scope,id)?.let {DownloadedLyricRow(it,payload)}})
        }
    }
}

/** Derived FTS5 candidate data. Distinct folded UTF-16 grams become ASCII terms. This deliberately admits candidates; the exact matcher confirms order. */
class LyricsPhraseCandidates(private val store:SqliteLibraryRepository) {
    // Ranking hints only: stale/missing counts may select less useful terms, never reject a song.
    private var frequencies:Map<String,Int> = emptyMap()
    companion object {
        private const val HEX="0123456789abcdef"
        /** NET-08: the hint map is a bounded ranking aid, never an authoritative index. */
        private const val MAX_FREQUENCIES=100_000
        // Deduplicated grams keep the derived index small. Order is confirmed by Android's matcher.
        private fun grams(text:String,width:Int):Sequence<String> = sequence {
            for(i in 0..text.length-width)yield(buildString {
                append(if(width==3)'t'else'b')
                for(j in i until i+width)for(shift in 12 downTo 0 step 4)append(HEX[(text[j].code shr shift) and 15])
            })
        }
        fun tokens(text:String)=grams(text,if(text.length>=3)3 else 2).distinct().joinToString(" ")
        fun songTokens(keys:List<String>):String = buildSet {
            fun addText(text:String){addAll(grams(text,3));addAll(grams(text,2))}
            if(keys.size==1)addText(keys.single())else for(i in 0 until keys.size-1)addText(keys[i]+keys[i+1])
        }.joinToString(" ")
    }

    fun replace(scope:String,rows:Sequence<Pair<String,String>>) {
        val counts=mutableMapOf<String,Int>()
        store.transaction {
            Scopes.validate(scope)
            // NET-08: a rebuild belongs to one scope; other owners' saved-lyric candidates survive it.
            execute("DELETE FROM lyrics_phrase_fts WHERE scope=?",scope)
            addBatch("INSERT INTO lyrics_phrase_fts(scope,track,tokens) VALUES(?,?,?)",rows.asIterable()){statement,(id,tokens)->
                require(id.length in 1..32768)
                tokens.split(' ').filter{it.isNotEmpty()}.distinct().forEach{gram->
                    if(counts.size<MAX_FREQUENCIES||counts.containsKey(gram))counts[gram]=(counts[gram]?:0)+1
                }
                statement.setString(1,scope);statement.setString(2,id);statement.setString(3,tokens)
            }
        }
        frequencies=counts
    }
    fun clear(){store.transaction {execute("DELETE FROM lyrics_phrase_fts")};frequencies=emptyMap()}
    fun candidates(scope:String,key:String,offset:Int=0,limit:Int=128):List<String> {
        Scopes.validate(scope);require(key.length>=2 && key.length<=4096 && offset>=0 && limit in 1..512)
        val terms=tokens(key).split(' ')
        // A small rare-term conjunction avoids walking dense postings for every character in a long query.
        // Counts are gathered while building, so warm queries do not scan the FTS vocabulary.
        // Every chosen term is necessary; only the caller's exact matcher admits a hit.
        val phrase=terms.sortedWith(compareBy<String>{frequencies[it]?:0}.thenBy{it}).take(4).joinToString(" AND "){"\"$it\""}
        return store.query("SELECT track FROM lyrics_phrase_fts WHERE lyrics_phrase_fts MATCH ? AND scope=? ORDER BY rowid LIMIT ? OFFSET ?",phrase,scope,limit,offset){it.getString(1)}
    }
}
