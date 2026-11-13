package com.musicglass.desktop
import org.junit.Test
import kotlin.test.*
class AutoEqHostTest {
    @Test fun profileAndOriginalCurveSurviveRestartAndFaderChangesForgetTheProfile(){
        val f=DesktopHostTestFixture();val dir=kotlin.io.path.createTempDirectory("riff-autoeq-host-").toFile();f.before()
        try{val h=f.create(dir);val mine=EqualizerConfig(toneX=2,manual=listOf(1f,0f,0f,0f,0f,0f,0f),preset="Custom")
            h.dispatch(DesktopCommand.SetEqualizer(mine))
            h.dispatch(DesktopCommand.ApplyHeadphoneProfile(AutoEqFit("Fixture A",List(7){2f},.5f)))
            h.dispatch(DesktopCommand.ApplyHeadphoneProfile(AutoEqFit("Fixture B",List(7){-1f},.9f)))
            assertEquals(mine,h.snapshot.headphoneProfile?.before);h.close()
            val restored=f.create(dir);assertEquals("Fixture B",restored.snapshot.headphoneProfile?.name)
            restored.dispatch(DesktopCommand.RevertHeadphoneProfile);assertEquals(mine,restored.snapshot.equalizerConfig);assertNull(restored.snapshot.headphoneProfile)
            restored.dispatch(DesktopCommand.ApplyHeadphoneProfile(AutoEqFit("Fixture A",List(7){2f},.5f)))
            restored.dispatch(DesktopCommand.SetEqualizer(restored.snapshot.equalizerConfig.copy(balance=-.5f)));assertNotNull(restored.snapshot.headphoneProfile)
            restored.dispatch(DesktopCommand.SetEqualizer(restored.snapshot.equalizerConfig.copy(manual=List(7){3f})));assertNull(restored.snapshot.headphoneProfile)
        }finally{f.after();dir.deleteRecursively()}
    }
}
