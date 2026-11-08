package com.musicglass.desktop

import com.musicglass.desktop.automix.*
import org.junit.Test
import java.lang.management.ManagementFactory
import java.io.File
import kotlin.test.*

/** Counts allocations only, with preallocated PCM. This does not replace recorded-mixer JFR or timing acceptance. */
class SteadyRenderAllocationTest {
    @Test fun spanRetentionAndPlainAndSmartRenderingAllocateNoObjectsAfterWarmup() {
        val bean=ManagementFactory.getThreadMXBean() as com.sun.management.ThreadMXBean
        assertTrue(bean.isThreadAllocatedMemorySupported)
        if(!bean.isThreadAllocatedMemoryEnabled)bean.isThreadAllocatedMemoryEnabled=true
        val thread=Thread.currentThread().threadId()
        fun allocated(work:()->Unit):Long {
            repeat(5){work()}
            val start=bean.getThreadAllocatedBytes(thread);work()
            return bean.getThreadAllocatedBytes(thread)-start
        }
        val ring=MixerSpanRing();var timeline=0L
        val ringBytes=allocated {
            repeat(10000) {
                ring.discardBefore(timeline)
                ring.addLast(timeline,timeline+64,"outgoing",timeline,"incoming",timeline/2,rateUnits=100,secondaryRateUnits=50)
                timeline+=64
            }
        }
        val renderBytes=mutableListOf<Long>()
        for(smart in listOf(false,true)) {
            val a=FloatArray(128);val b=FloatArray(128)
            val eqA=CanonicalFloatEqualizer();val eqB=CanonicalFloatEqualizer()
            val renderer=DesktopTransitionRenderer(SmartPlan(0,6000,0),smart)
            renderBytes+=allocated {
                repeat(10000){index->
                    a.fill(.15f);b.fill(.1f)
                    renderer.render(a,b,64,64,(index%4000)*64L,eqA,eqB,true,true,.8f)
                }
            }
        }
        val receipt=File("../artifacts/desktop/phase7/component-allocations.json").apply{parentFile.mkdirs()}
        receipt.writeText("""{"measurement":"component allocation counters after warmup; not full mixer JFR, timing or audible acceptance","blocks":10000,"framesPerBlock":64,"spanRingBytes":$ringBytes,"plainRenderBytes":${renderBytes[0]},"smartRenderBytes":${renderBytes[1]}}""")
        assertEquals(0L,ringBytes,"Timeline retention allocated objects while reusing slots")
        assertEquals(listOf(0L,0L),renderBytes,"Steady renderer allocated objects")
    }
}
