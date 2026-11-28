package com.musicglass.desktop

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import kotlin.test.*
import kotlin.math.*

class FloatProductionDspTest {
    // PLAN.md Task 3.9: FloatDesktopDsp is the output stage only (gain, volume, limiter). Its old 10-band equalizer and
    // the legacy DesktopEqualizer it was compared with are deleted; CanonicalFloatEqualizer is the only equalizer.
    @Test fun boostLimiterAndResetStayFiniteAndBoundedOnRealLevelChanges() {
        val dsp=FloatDesktopDsp().apply{volume=1f;gain=3f;reset()}
        val samples=FloatArray(48000*2){index->(.9*sin(2*PI*1000*(index/2)/48000)).toFloat()}
        dsp.process(samples,48000)
        assertTrue(samples.all{it.isFinite()&&abs(it)<=.976563f})
        assertTrue(samples.any{abs(it)>.9f},"Boost reached the limiter")
        dsp.reset();val silence=FloatArray(2048);dsp.process(silence,1024);assertTrue(silence.all{it==0f},"Silence stayed silent after a reset")
    }
    @Test fun everyVisiblePresetChangesTheCanonicalProductionFilter() {
        val probe=FloatArray(4096).apply{this[0]=.01f;this[1]=.01f}
        val outputs=EQ_PRESETS.map{(name,gains)->probe.copyOf().also{samples->
            CanonicalFloatEqualizer().apply{configure(prepareEqualizer(EqualizerConfig(true,EqMode.Manual,manual=gains,preset=name)));reset()}.process(samples,samples.size/2)
        }}
        assertTrue(outputs.drop(1).all{!it.contentEquals(outputs.first())})
        assertEquals(outputs.size,outputs.map{it.contentHashCode()}.distinct().size)
    }
    /** A saved settings file from before the canonical equalizer still names an old preset; it still migrates. */
    @Test fun oldDesktopPresetNamesStillMigrate() {
        assertEquals(EqualizerConfig(),migrateLegacyEqualizer("Flat"))
        for(name in listOf("Bass Boost","Vocal","Acoustic","Club","Rock","Electronic")) {
            val migrated=migrateLegacyEqualizer(name)
            assertTrue(migrated.enabled,name);assertEquals(EqMode.Manual,migrated.mode,name)
            assertTrue(migrated.manual.any{it!=0f},"$name migrated to a flat curve")
        }
        assertFailsWith<IllegalStateException>{migrateLegacyEqualizer("Unknown")}
    }
    /** Protocol 2.11: a frame of a removed command or event is an unknown tag, not a silently ignored message. */
    @Test fun removedMessagesAreUnknownTags() {
        for(tag in listOf(0x06,0x07)) {
            val frame=ByteArrayOutputStream().also{DataOutputStream(it).apply{writeInt(9);writeByte(tag);writeLong(1);flush()}}.toByteArray()
            assertFailsWith<java.io.IOException>{AudioIpcTransport.readCommand(DataInputStream(ByteArrayInputStream(frame)))}
        }
        val event=ByteArrayOutputStream().also{DataOutputStream(it).apply{writeInt(9);writeByte(0x24);writeLong(1);flush()}}.toByteArray()
        assertFailsWith<java.io.IOException>{AudioIpcTransport.readEvent(DataInputStream(ByteArrayInputStream(event)))}
    }
}
