package com.mirrorwalk.ui

import com.mirrorwalk.data.*
import org.junit.Assert.*
import org.junit.Test
import kotlin.math.PI

class RunnerMotionTest {
    private val points = listOf(
        RecordedPoint(0.0,0.0,0,0),
        RecordedPoint(0.0,.0001,5000,5000,10.0,500.0),
        RecordedPoint(1.0,1.0,67000,7000,10.0,0.0,1),
        RecordedPoint(1.0001,1.0,72000,12000,20.0,500.0,1))
    private val ghost = GhostRun(RunEntity(1,0,72000,20.0,600.0,"",activeMs=12000),points)
    private val m = RunnerMotion(ghost)

    @Test fun followsTimelineAcrossPauseWithoutTeleport() {
        m.place(0)
        for (t in 0L..15000L step 20) {
            m.frame(t,.02,true,true)
            assertEquals(ghost.at(t).meters,m.meters,1e-8)
            assertEquals(ghost.at(t).pace,m.pace,1e-8)
            if (t==2500L) assertEquals(-5.0,m.z,1e-8)
            if (t==7000L) assertEquals(0.0,m.x,1e-8)
        }
        assertFalse(m.moving)
        assertEquals(-10.0,m.x,1e-8)
        assertEquals(-10.0,m.z,1e-8)
    }

    @Test fun latePlacementAndRecovery() {
        m.place(2500)
        assertEquals(0.0,m.z,0.0)
        m.frame(3500,1.0,true,false)
        m.frame(3500,.02,false,true)
        assertEquals(2500.0,m.time,0.0)
        m.frame(3500,1.0,true,true)
        assertTrue(m.time in 2501.0..2575.0)
        repeat(150) { m.frame(3500+20L*it,.02,true,true) }
        assertEquals(6480.0,m.time,0.0)
    }

    @Test fun turnsAcrossNorthWithBoundedSpeed() {
        assertTrue(turn(-2*PI+.02,.02) in 0.00001..0.02)
        assertEquals(.06,turn(PI,.02),1e-8)
    }
}
