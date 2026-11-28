package com.musicglass.desktop

import java.awt.Point
import java.awt.Rectangle
import org.junit.Test
import kotlin.test.*

class TrayPlacementTest {
    @Test fun trayControlsStayInsideTheWorkAreaOnEveryEdgeAndNegativeMonitor() {
        val work=Rectangle(-1920,40,1920,1040)
        for(point in listOf(Point(-1920,0),Point(0,1080),Point(-800,500),Point(-1920,1080))) {
            val at=trayPanelPosition(point,work,360,520)
            assertTrue(work.contains(Rectangle(at.x,at.y,360,520)),"$point -> $at")
        }
        assertEquals(Point(0,0),trayPanelPosition(Point(0,0),Rectangle(0,0,200,200),360,520))
    }
}
