package com.musicglass.desktop

import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Test
import java.io.File
import java.io.IOException
import java.nio.file.Files
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotSame
import kotlin.test.assertTrue

/**
 * Riff Desktop 0.50.0 Wave D native hardening:
 * - T8.2/AUDIO-19: a failed decoder rewind fails the linear seek instead of decoding stale frames;
 * - T8.3: the native endpoint row's Windows `EndpointFormFactor` reaches [AudioEndpoint] and [OutputDeviceKind];
 * - T8.4/HOST-08: a sign-in attempt that never reports completion still releases its slot.
 */
class WaveDNativeHardeningTest {
    @Test fun endpointRowsCarryTheWindowsFormFactorAndRejectMalformedRows() {
        val endpoints=decodeEndpointList(listOf(
            "out-1","Output one","1","1",
            "out-2","Output two","0","3",
            "out-3","Output three","0","5",
            "out-4","Output four","0","2",
            "out-5","Output five","0","7",
            "out-6","Output six","0","10",
        ))
        assertEquals(listOf(1,3,5,2,7,10),endpoints.map{it.formFactor})
        assertTrue(endpoints.first().isDefault)

        // The form factor decides the two-tone shape when the friendly name is not explicit.
        assertEquals(OutputDeviceKind.Speaker,classifyOutputDevice(endpoints[0].formFactor,endpoints[0].name))
        assertEquals(OutputDeviceKind.Headphones,classifyOutputDevice(endpoints[1].formFactor,endpoints[1].name))
        assertEquals(OutputDeviceKind.Headphones,classifyOutputDevice(endpoints[2].formFactor,endpoints[2].name))
        assertEquals(OutputDeviceKind.Speaker,classifyOutputDevice(endpoints[3].formFactor,endpoints[3].name))
        assertEquals(OutputDeviceKind.Tv,classifyOutputDevice(endpoints[4].formFactor,endpoints[4].name))
        assertEquals(OutputDeviceKind.Speaker,classifyOutputDevice(endpoints[5].formFactor,endpoints[5].name))
        // Bluetooth is a name heuristic: Windows often reports UnknownFormFactor (10) for buds.
        assertEquals(OutputDeviceKind.WirelessEarphones,classifyOutputDevice(endpoints[5].formFactor,"Bluetooth audio"))

        for(bad in listOf(
            listOf("id","Name","0"),                  // a three-field row from before T8.3
            listOf("id","Name","0","11"),             // outside the EndpointFormFactor range
            listOf("id","Name","2","3"),              // bad default flag
            listOf("id","Name","0","form-factor"),    // not a decimal integer
        ))assertFails{decodeEndpointList(bad)}
    }

    @Test fun endpointJsonReadsFormFactorAndAnOldListStillDecodes() {
        val legacy="""{"endpoints":[{"id":"a","name":"Output","default":true}]}"""
        assertEquals(0,decodeAudioEndpoints(legacy).single().formFactor)

        val json="""{"endpoints":[
            {"id":"a","name":"Output one","default":false,"formFactor":3},
            {"id":"b","name":"Output two","default":false,"formFactor":5},
            {"id":"c","name":"Output three","default":false,"formFactor":1},
            {"id":"d","name":"Output four","default":false,"formFactor":2},
            {"id":"e","name":"Output five","default":false,"formFactor":7},
            {"id":"f","name":"Bluetooth audio","default":false,"formFactor":10}
        ]}"""
        val endpoints=decodeAudioEndpoints(json)
        assertEquals(listOf(3,5,1,2,7,10),endpoints.map{it.formFactor})
        assertEquals(OutputDeviceKind.Headphones,classifyOutputDevice(3,"Output one"))
        assertEquals(OutputDeviceKind.Headphones,classifyOutputDevice(5,"Output two"))
        assertEquals(OutputDeviceKind.Speaker,classifyOutputDevice(1,"Output three"))
        assertEquals(OutputDeviceKind.Speaker,classifyOutputDevice(2,"Output four"))
        assertEquals(OutputDeviceKind.Tv,classifyOutputDevice(7,"Output five"))
        assertEquals(OutputDeviceKind.WirelessEarphones,classifyOutputDevice(10,"Bluetooth audio"))

        // 0 stays off the wire, so an older reader and an older worker's cached list still agree.
        assertFalse(encodeAudioEndpoints(listOf(AudioEndpoint("a","Output"))).contains("formFactor"))
        assertTrue(encodeAudioEndpoints(listOf(AudioEndpoint("a","Output",false,9))).contains("\"formFactor\":9"))
    }

    @Test fun aFailedRewindFailsTheSeekInsteadOfReturningStaleFrames() {
        var ran=false
        requireRewound{ran=true;true}
        assertTrue(ran)

        val failure=assertFailsWith<IOException>{requireRewound{false}}
        assertTrue(failure.message.orEmpty().contains("rewound"))
        // A native IOException is never swallowed and decoded from the already-consumed position.
        val native=assertFailsWith<IOException>{requireRewound{throw IOException("Audio source could not be rewound")}}
        assertTrue(native.message.orEmpty().contains("rewound"))
    }

    @Test fun aSignInWhoseShutdownNeverCompletesStillReleasesTheSlotAndCleanup()=runBlocking {
        val root=Files.createTempDirectory("riff-wave-d-signin-").toFile()
        try{
            val profile=File(root,"webview2-profile").apply{mkdirs();File(this,"data.bin").writeText("fixture")}
            val native=FakeSignInNative(1)
            val browser=NativeMusicSignInBrowser(root,native,environmentReady={true},shutdownTimeoutMs=50)
            val first=browser.open(1,false){}
            assertTrue(browser.hasActiveAttempt)
            assertFailsWith<TimeoutCancellationException>{first.stop()}

            // The slot was released even though no native kind 5 completion arrived.
            assertFalse(browser.hasActiveAttempt)
            val second=browser.open(1,false){}
            assertNotSame(first,second)

            // clearData now uses the live second attempt, whose close completes, and deletes the profile.
            withTimeout(5_000){browser.clearData()}
            assertFalse(profile.exists())
        }finally{root.deleteRecursively()}
    }

    @Test fun aNormalSignInStopCompletesPromptlyAndAllowsTheNextAttempt()=runBlocking {
        val root=Files.createTempDirectory("riff-wave-d-signin-ok-").toFile()
        try{
            val native=FakeSignInNative(0)
            val browser=NativeMusicSignInBrowser(root,native,environmentReady={true},shutdownTimeoutMs=1000)
            val first=browser.open(1,false){}
            withTimeout(2_000){first.stop()}
            assertEquals(1,native.closes)

            val second=browser.open(1,false){}
            assertNotSame(first,second)
            withTimeout(2_000){second.stop()}
            assertEquals(2,native.closes)
        }finally{root.deleteRecursively()}
    }

    private class FakeSignInNative(private var wedgedCloses:Int) : MusicSignInNative {
        override val available=true
        var closes=0;private set
        override fun open(folder:File,url:String,owner:Long,event:(Int,String)->Int):MusicSignInNativeAttempt =
            object:MusicSignInNativeAttempt {
                override fun capture(){}
                override fun close(){
                    closes++
                    val complete=wedgedCloses<=0
                    if(wedgedCloses>0)wedgedCloses--
                    if(complete)event(5,"")
                }
            }
    }
}
