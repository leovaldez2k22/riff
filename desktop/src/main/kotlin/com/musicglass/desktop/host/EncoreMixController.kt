package com.musicglass.desktop

import com.musicglass.data.*
import com.musicglass.data.encore.*
import java.time.*
import kotlinx.coroutines.*

/** Derived lists only: ranking runs on a separate read-only snapshot, never the playback writer. */
internal class EncoreMixController(private val host:HostContext) {
    private val cache=EncoreMixCache()
    private var job:Job?=null
    private var generation=0L
    fun accountChanged(){job?.cancel();generation++;cache.clear();host.mutableState.value=host.snapshot.copy(encoreMixes=emptyList(),homeRecent=null)}
    /** Home is on show again: after a reconnect on another page, "Start here" and the mixes stayed away. */
    fun shown(){if(host.snapshot.initialized&&host.snapshot.homeRecent==null&&job?.isActive!=true)load()}
    fun load():Unit=with(host){
        val authority=library?:return
        job?.cancel();val ticket=++generation;val token=accounts.token.value
        val blocks=snapshot.neverPlayEntries.toList();val privacy=snapshot.historyPrivacy
        val scopes=listOf(token.scope,Scopes.LOCAL).distinct()
        fun current()=snapshot.running&&accounts.isCurrent(token)&&ticket==generation&&snapshot.neverPlayEntries==blocks&&snapshot.historyPrivacy==privacy
        job=scope.launch(Dispatchers.IO){
            val recent=try {
                authority.history.recentOccurrences(scopes,limit=HOME_RECENT_ROWS).asSequence().map{it.track}
                    .filter{it.available&&!it.isEpisode&&!it.isLive}.distinctBy{it.id}.map{authority.song(it).copy(isVideo=false)}
                    .filterNot{neverPlayBlocks(it,blocks)}.take(HOME_RECENT_SONGS).toList()
            }catch(cancel:CancellationException){throw cancel}catch(_:Exception){emptyList()}
            try {
                val zone=ZoneId.systemDefault();val now=ZonedDateTime.now(zone)
                val genresOn=privacy.genreLookup
                val value=EncoreRepository(EncoreReadDatabase(authority.store)).use{repository->
                    repository.database().snapshot {
                        val scopeIn=scopes.joinToString(",","scope IN (",")"){"?"}
                        val plays=repository.database().read("SELECT COALESCE(SUM(plays),0) FROM encore_daily WHERE $scopeIn AND kind='song'",scopes.toTypedArray()){c->if(c.moveToFirst())c.getLong(0)else 0L}
                        val key=EncoreMixKey(scopes,now.toLocalDate(),DayPart.of(now.hour),zone,repository.historyStart(scopes),genresOn,
                            scopes.map{owner->repository.database().read("SELECT epoch FROM history_epoch WHERE scope=?",arrayOf(owner)){c->if(c.moveToFirst())c.getLong(0)else 0L}},blocks,plays)
                        ensureActive()
                        cache.load(key){
                            EncoreMixer(repository.database(),scopes,now.toLocalDate(),now.hour,zone,
                                {names->if(genresOn)authority.genres.cached(scopes,names)else emptyMap()},
                                {song->neverPlayBlocks(song,blocks)},
                                {id->scopes.firstNotNullOfOrNull{authority.store.get(it,id)}?.takeIf{it.sourceKind=="youtube"&&it.id.startsWith("youtube:")&&!it.isEpisode&&it.available}?.let{authority.song(it).copy(isVideo=false)}?.takeIf{neverPlayVideoId(it)?.matches(Regex("[A-Za-z0-9_-]{11}"))==true}}
                            ).build().also{ensureActive()}
                        }
                    }
                }
                enqueue{if(current())mutableState.value=snapshot.copy(encoreMixes=value,homeRecent=recent)}
            }catch(cancel:CancellationException){throw cancel}
            catch(_:Exception){enqueue{if(current())mutableState.value=snapshot.copy(encoreMixes=emptyList(),homeRecent=recent)}}
        }
    }
}

/** Plays read for [HOME_RECENT_SONGS] different songs. */
private const val HOME_RECENT_ROWS=300
