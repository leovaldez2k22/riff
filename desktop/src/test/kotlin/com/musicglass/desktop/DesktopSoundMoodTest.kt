package com.musicglass.desktop

import org.junit.Test
import org.junit.Rule
import org.junit.rules.TemporaryFolder
import kotlin.test.*
import com.musicglass.desktop.automix.BlendMode

class DesktopSoundMoodTest {
    @get:Rule val temporary=TemporaryFolder()
    @get:Rule internal val hosts=DesktopHostTestFixture()
    @Test fun soundPresetsChangeSoundSettingsWithoutChangingHomeCategoryOrStartingPlayback() {
        val host=hosts.create()
        val before=host.snapshot
        val focus=desktopSoundMoods.first{it.name=="Focus"}
        host.dispatch(DesktopCommand.ApplySoundMood(focus))
        val after=host.snapshot
        assertTrue(after.crossfadeEnabled);assertEquals(BlendMode.Smart,after.blendMode)
        assertFalse(after.volumeBoost);assertTrue(after.normalizationEnabled)
        assertEquals(before.homeMood,after.homeMood)
        assertEquals(before.queueEntries,after.queueEntries)
        assertEquals(before.playWhenReady,after.playWhenReady)
        assertEquals("Focus",activeSoundMood(DesktopSettings.from(after))?.name)
    }
    @Test fun leavingAMoodPutsBackTheSoundFromBeforeIt() {
        val dir=temporary.newFolder()
        val host=hosts.create(dir)
        host.dispatch(DesktopCommand.SetBlend(BlendMode.Crossfade,3000,true))
        host.dispatch(DesktopCommand.SetNormalization(false))
        val before=currentSoundMood(DesktopSettings.from(host.snapshot),"x")
        host.dispatch(DesktopCommand.ApplySoundMood(desktopSoundMoods.first{it.name=="Party"}))
        // A second mood on top still leads back to the listener's own sound, also after a restart.
        host.dispatch(DesktopCommand.ApplySoundMood(desktopSoundMoods.first{it.name=="Focus"}))
        assertEquals("Focus",activeSoundMood(DesktopSettings.from(host.snapshot))?.name)
        host.close()
        val reopened=hosts.create(dir)
        reopened.dispatch(DesktopCommand.LeaveSoundMood)
        assertEquals(before,currentSoundMood(DesktopSettings.from(reopened.snapshot),"x"))
        assertNull(activeSoundMood(DesktopSettings.from(reopened.snapshot)))
        reopened.dispatch(DesktopCommand.ApplySoundMood(desktopSoundMoods.first{it.boost!=null}));reopened.dispatch(DesktopCommand.LeaveSoundMood)
        assertEquals(100,reopened.snapshot.boostPercent);assertFalse(reopened.snapshot.volumeBoost)
    }
    @Test fun keptSoundSettingsSurviveRestartAndRemainIndependentOfProviderMoods() {
        val dir=temporary.newFolder()
        val host=hosts.create(dir)
        host.dispatch(DesktopCommand.ApplySoundMood(desktopSoundMoods.first{it.name=="Commute"}))
        host.dispatch(DesktopCommand.KeepSoundMood("On the train"))
        val mood=host.snapshot.savedSoundMoods.single()
        assertEquals("On the train",mood.name);assertEquals(true,mood.dataSaver);assertEquals(130,mood.boost)
        host.close()
        val reopened=hosts.create(dir)
        assertEquals(listOf(mood),reopened.snapshot.savedSoundMoods)
        assertEquals("On the train",activeSoundMood(DesktopSettings.from(reopened.snapshot))?.name)
        reopened.dispatch(DesktopCommand.SetNormalization(false))
        assertNull(activeSoundMood(DesktopSettings.from(reopened.snapshot)))
    }
    @Test fun serializedMoodsAreBoundedAndKeepTheLastChosenPresetWhenPresetsOverlap() {
        val focus=desktopSoundMoods.first{it.name=="Focus"}
        val state=DesktopSettings(crossfadeEnabled=true,blendMode=focus.mode,normalizationEnabled=true,
            dataSaver=false,chosenSoundMood="Focus",savedSoundMoods=(1..24).map{focus.copy(name="Saved $it")})
        val restored=DesktopSettings.fromJson(state.toJson())
        assertEquals(20,restored.savedSoundMoods.size)
        assertEquals("Focus",activeSoundMood(restored)?.name)
    }
}
