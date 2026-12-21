package com.musicglass.desktop

import java.time.LocalDate
import java.time.ZoneId

internal data class EncoreMixKey(val scopes:List<String>,val day:LocalDate,val part:DayPart,val zone:ZoneId,
    val historyStart:LocalDate?,val genresOn:Boolean,val epochs:List<Long>,val blocks:List<com.musicglass.data.NeverPlayEntry>,
    val plays:Long=0L)
internal class EncoreMixCache {
    private val buildLock=Any()
    private var revision=0L
    private var key:EncoreMixKey?=null
    private var mixes:List<EncoreMix> = emptyList()
    @Synchronized fun get(key:EncoreMixKey):List<EncoreMix>? = mixes.takeIf{this.key==key}
    @Synchronized fun put(key:EncoreMixKey,value:List<EncoreMix>){this.key=key;mixes=value}
    @Synchronized fun clear(){revision++;key=null;mixes=emptyList()}
    fun load(key:EncoreMixKey,build:()->List<EncoreMix>):List<EncoreMix> = synchronized(buildLock){
        get(key)?:run {
            val ticket=synchronized(this){revision}
            val value=build()
            synchronized(this){if(ticket==revision)put(key,value)}
            value
        }
    }
}
