package com.musicglass.desktop

/** Android PlaybackSpeed/PitchControl: session-only whole semitones, apart from tempo. */
internal const val PITCH_MIN_STEPS = -6
internal const val PITCH_MAX_STEPS = 6
internal fun checkedPitchSteps(steps:Int):Int { require(steps in PITCH_MIN_STEPS..PITCH_MAX_STEPS) { "Pitch must be between −6 and +6 semitones" };return steps }
internal fun pitchRatio(steps:Int):Float=Math.pow(2.0,steps.coerceIn(PITCH_MIN_STEPS,PITCH_MAX_STEPS)/12.0).toFloat()
internal fun pitchSteps(ratio:Float):Int=if(!ratio.isFinite()||ratio<=0f)0 else Math.round(12*Math.log(ratio.toDouble())/Math.log(2.0)).toInt().coerceIn(PITCH_MIN_STEPS,PITCH_MAX_STEPS)
internal fun pitchLabel(steps:Int)=when { steps>0->"+$steps";steps<0->"−${-steps}";else->"0" }
internal fun pitchUnavailable(song:SongItem):String?=when {
 song.isLive->"Pitch is unavailable for live streams."
 song.isEpisode->"Pitch is for songs only."
 song.durationMs>14400000L->"Pitch is unavailable for recordings longer than four hours."
 else->null
}
internal fun effectivePitchSteps(state:HostSnapshot,song:SongItem=state.currentTrack)=if(pitchUnavailable(song)==null)state.musicPitchSemitones else 0
/** Keep the bypass exact: even constructing a SoundTouch processor is unnecessary at neutral. */
internal fun playbackDecoder(source:PcmDecoder,rate:Float,pitch:Int,music:Boolean,process:(PcmDecoder,Float,Int)->PcmDecoder):PcmDecoder {
 val steps=checkedPitchSteps(pitch).takeIf{music&&source.sourceKind!="live"&&source.durationMs<=14400000L}?:0
 return if(rate==1f&&steps==0)source else process(source,rate,steps)
}
