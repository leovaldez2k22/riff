package com.musicglass.desktop

internal const val OUTPUT_RESUME_WINDOW_MS=10*60000L
internal enum class RouteDecision { None,Pause,Resume }
/** Actor-owned ticket; only an automatic pause can arm a single-use resume. */
internal class OutputResume(private val windowMs:Long=OUTPUT_RESUME_WINDOW_MS){
    private data class Ticket(val id:String,val at:Long,val mute:Boolean)
    private var ticket:Ticket?=null
    private var last:AudioEvent.OutputRoute?=null
    fun cancel(){ticket=null}
    fun reset(){cancel();last=null}
    fun lost(now:Long,playing:Boolean,enabled:Boolean){if(ticket?.mute==true)cancel();if(playing&&enabled)last?.let{ticket=Ticket(it.endpointId,now,false)}}
    fun event(value:AudioEvent.OutputRoute,now:Long,playing:Boolean,resume:Boolean,mute:Boolean):RouteDecision {
        val old=last;last=value
        if(value.interrupted)cancel()
        if(!value.available){
            if(ticket?.mute==true)cancel()
            if(playing&&resume&&!value.interrupted){ticket=Ticket(value.endpointId,now,false);return RouteDecision.Pause}
            if(playing)return RouteDecision.Pause
            return RouteDecision.None
        }
        if(ticket?.let{it.mute&&it.id!=value.endpointId}==true)cancel()
        val silent=value.muted||value.volume<=0f
        val changed=old==null||old.endpointId!=value.endpointId||old.available!=value.available||old.muted!=value.muted||(old.volume<=0)!=(value.volume<=0)
        if(mute&&playing&&silent&&changed){if(!value.interrupted)ticket=Ticket(value.endpointId,now,true);return RouteDecision.Pause}
        val armed=ticket?:return RouteDecision.None
        if(!armed.mute&&now-armed.at>windowMs){cancel();return RouteDecision.None}
        if(armed.id!=value.endpointId||playing||(silent&&(mute||armed.mute)))return RouteDecision.None
        if((armed.mute&&mute)||(!armed.mute&&resume)){cancel();return RouteDecision.Resume}
        return RouteDecision.None
    }
}
