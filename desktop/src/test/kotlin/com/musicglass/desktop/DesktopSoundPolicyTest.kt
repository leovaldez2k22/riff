package com.musicglass.desktop

import kotlinx.serialization.json.*
import org.junit.Rule
import org.junit.Test
import java.util.concurrent.TimeUnit
import kotlin.test.*

class DesktopSoundPolicyTest {
    @get:Rule internal val hosts=DesktopHostTestFixture()
    @Test fun boostClampsLikeAndroidAndLegacyEnabledSettingsKeepTheirExistingLevel(){
        assertEquals(1f,desktopBoostGain(false,300));assertEquals(1f,desktopBoostGain(true,1));assertEquals(3f,desktopBoostGain(true,999))
        assertEquals(200,DesktopSettings().boostPercent)
        assertEquals(150,DesktopSettings.fromJson(buildJsonObject{put("volumeBoost",true)}).boostPercent)
        assertEquals(100,DesktopSettings.fromJson(buildJsonObject{put("boostPercent",-1)}).boostPercent)
        assertEquals(300,DesktopSettings.fromJson(buildJsonObject{put("boostPercent",999)}).boostPercent)
    }
    @Test fun hostAmountReachesTheActualDspWithoutChangingQueueOrPlayIntent(){
        val host=hosts.create();host.awaitIdle().get(20,TimeUnit.SECONDS)
        val before=host.snapshot
        host.dispatch(DesktopCommand.SetVolumeBoost(true));host.dispatch(DesktopCommand.SetBoostPercent(250));host.awaitIdle().get(20,TimeUnit.SECONDS)
        val result=host.audioBridge.sendCommand(AudioCommand.QueryDiagnostics(host.audioBridge.nextId()))
        val facts=Json.parseToJsonElement(assertNotNull(result.details)).jsonObject
        assertEquals(2.5f,facts.getValue("dspGain").jsonPrimitive.float)
        assertEquals(before.queueEntries,host.snapshot.queueEntries);assertEquals(before.playWhenReady,host.snapshot.playWhenReady)
    }
}
