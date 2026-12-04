package com.mirrorwalk.data

import org.junit.Assert.*
import org.junit.Test

class GhostTest {
    private fun fix(t: Long, m: Double, segment: Int = 0) =
        RecordedPoint(0.0,m/100000,t+60000*segment,t,m,if (m>0) 500.0 else 0.0,segment)
    private fun run(m: Double = 20.0, t: Long = 10000) =
        RunEntity(1,0,t,m,t/m,"$m","a",t)

    @Test fun interpolationAndClamping() {
        val g = GhostRun(run(),listOf(fix(0,0.0),fix(10000,20.0)))
        assertEquals(g.points.first(),g.at(0))
        assertEquals(10.0,g.at(5000).meters,0.0)
        assertEquals(0.0001,g.at(5000).longitude,1e-10)
        assertEquals(g.points.last(),g.at(90000))
        assertEquals(5000L,crossing(g.points,10.0))
        assertNull(crossing(g.points,21.0))
    }

    @Test fun pausedWallTimeAndSegmentJumpAreExcluded() {
        val g = GhostRun(run(),listOf(fix(100,0.0),fix(4000,10.0),
            fix(6000,10.0,1).copy(latitude=1.0,pace=0.0),fix(10000,20.0,1).copy(latitude=1.0)))
        assertEquals(g.points.first(),g.at(0))
        assertEquals(g.points[1],g.at(5000))
        assertEquals(15.0,g.at(8000).meters,0.0)
        assertEquals(0.0,g.at(8000).pace,0.0)
        assertEquals(g.points.last(),g.at(11000))
    }

    @Test fun selectionFiltersOwnershipAndInvalidRoutes() {
        val short = run(100.0,20000)
        val ranked = run(1200.0,600000)
        fun pick(vararg runs:RunEntity) = RoomGhostSource("a",runs.toList()) {
            if (it=="broken") listOf(fix(0,0.0)) else listOf(fix(0,0.0),fix(1000,it.toDouble()))
        }.loadGhostRun()?.run
        assertEquals(ranked,pick(short,ranked,run(1500.0,900000)))
        assertEquals(short,pick(short,run(),ranked.copy(ownerUid="b"),ranked.copy(pathJson="broken")))
        assertNull(pick(ranked.copy(ownerUid=null)))
    }
}
