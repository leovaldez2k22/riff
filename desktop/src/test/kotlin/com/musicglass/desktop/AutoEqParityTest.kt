package com.musicglass.desktop
import com.musicglass.desktop.androidreference.eqCurve as androidCurve
import com.musicglass.desktop.androidreference.eqSections as androidSections
import com.musicglass.desktop.androidreference.EqualizerConfig as AndroidConfig
import com.musicglass.desktop.androidreference.EqMode as AndroidMode
import org.junit.Test
import kotlin.test.*
import kotlin.math.*
class AutoEqParityTest {
    @Test fun bundledCurvesEqualAndroidAtBothRates() {
        val profiles=AutoEqLibrary.load().filterIndexed{i,_->i%173==0}
        for(entry in profiles)for(rate in listOf(44100,48000)) {
            val gains=entry.fit().gains;val desktop=eqCurve(eqSections(EqualizerConfig(true,EqMode.Manual,manual=gains)),rate)
            val android=androidCurve(androidSections(AndroidConfig(true,AndroidMode.Manual,manual=gains)),rate)
            desktop.indices.forEach{assertTrue(abs(desktop[it]-android[it])<=1.5e-5f,"${entry.label} rate=$rate probe=$it")}
        }
    }
    @Test fun generatedPcmHeadroomSweepsDoNotClipAt44100Or48000() {
        // Pure DSP: no decoder, WASAPI output, native endpoint or app window.
        val entries=listOf("sennheiser hd 600","WH-1000XM4","AirPods Pro").map{AutoEqLibrary.search(AutoEqLibrary.load(),it).first()}
        for(entry in entries)for(rate in listOf(44100,48000)) {
            val frames=rate*2;var phase=0.0
            val pcm=FloatArray(frames*2)
            for(i in 0 until frames){val frequency=20.0*1000.0.pow(i.toDouble()/(frames-1));phase+=2*PI*frequency/rate;val sample=(.8*sin(phase)).toFloat();pcm[i*2]=sample;pcm[i*2+1]=sample}
            CanonicalFloatEqualizer(rate).apply{configure(prepareEqualizer(EqualizerConfig(true,EqMode.Manual,manual=entry.fit().gains),rate));reset()}.process(pcm,frames)
            assertTrue(pcm.all{it.isFinite()&&abs(it)<1f},"${entry.label} at $rate peak=${pcm.maxOf{abs(it)}}")
        }
    }
}
