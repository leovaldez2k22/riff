package com.musicglass.desktop
import org.junit.Test
import kotlin.test.*
import java.io.File
class AutoEqImportTest {
    @Test fun parametricAndGraphicFilesFitAndMalformedOrOversizedFilesFail() {
        val text="Preamp: -6.4 dB\nFilter 1: ON LSC Fc 105 Hz Gain 5.5 dB Q 0.70\nFilter 2: ON PK Fc 180 Hz Gain -2.4 dB Q 0.80\nFilter 3: ON PK Fc 2400 Hz Gain 3.1 dB Q 1.20\nFilter 4: ON PK Fc 5600 Hz Gain -4.0 dB Q 2.10\nFilter 5: ON HSC Fc 10000 Hz Gain -2.0 dB Q 0.70\nFilter 6: ON XX Fc 300 Hz Gain 1 dB Q 1"
        val target=readAutoEq("Fixture Cans ParametricEQ.txt",text)!!;assertEquals("Fixture Cans",target.name);assertEquals(1,target.skipped)
        val fit=fitAutoEq(target);assertTrue(fit.errorDb<2);assertTrue(fit.gains.all{it in -12f..12f});assertTrue(kotlin.math.abs(fitAutoEq(target,44100).errorDb-fit.errorDb)<.3)
        val graphic=readAutoEq("Fixture GraphicEQ.txt","GraphicEQ: 20 6; 100 6; 1000 0; 10000 -3; 20000 -3")!!
        assertEquals(6f,graphic.curve.first());assertEquals(-3f,graphic.curve.last())
        assertNull(readAutoEq("bad","hello"));assertNull(readAutoEq("bad","x".repeat(AUTOEQ_MAX_BYTES+1)))
        val dir=kotlin.io.path.createTempDirectory().toFile()
        try{val f=File(dir,"profile.txt");f.writeText(text);assertNotNull(readPickedAutoEq(f));f.writeBytes(ByteArray(AUTOEQ_MAX_BYTES+1));assertNull(readPickedAutoEq(f));assertNull(readPickedAutoEq(dir))}finally{dir.deleteRecursively()}
    }
    @Test fun exactCurvesFitAndNarrowCurvesReportPoor() {
        val made=listOf(4f,-2f,1f,0f,3f,-3f,2f)
        val fit=fitAutoEq(AutoEqTarget("Exact",eqCurve(eqSections(EqualizerConfig(true,EqMode.Manual,manual=made))),0))
        assertTrue(fit.errorDb<.2);made.indices.forEach{assertTrue(kotlin.math.abs(made[it]-fit.gains[it])<.4)}
        val narrow=readAutoEq("Spiky.txt",(1..8).joinToString("\n"){"Filter $it: ON PK Fc ${it*900} Hz Gain ${if(it%2==0)10 else -10} dB Q 8"})!!
        assertEquals(FitQuality.Poor,fitAutoEq(narrow).quality)
    }
    @Test fun subsequentProfilesStillRevertToTheListenersOriginalAndKeepLaterBalance() {
        val mine=EqualizerConfig(toneX=2,manual=listOf(1f,0f,0f,0f,0f,0f,0f),preset="Custom")
        val (a,saved)=applyHeadphoneProfile(mine,null,AutoEqFit("A",List(7){2f},.5f))
        val (b,second)=applyHeadphoneProfile(a,saved,AutoEqFit("B",List(7){-1f},.9f))
        assertEquals(mine,revertHeadphoneProfile(b,second));assertEquals(-.5f,revertHeadphoneProfile(b.copy(balance=-.5f),second).balance)
        assertEquals(second,headphoneProfileFromJson(second.toJson()));assertNull(headphoneProfileFromJson(kotlinx.serialization.json.JsonNull))
        assertFailsWith<IllegalArgumentException>{checkedAutoEqFit(AutoEqFit("Bad",List(7){Float.NaN},1f))}
    }
}
