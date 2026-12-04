package com.mirrorwalk.ui

import com.mirrorwalk.data.GhostRun
import kotlin.math.*

// Local -Z is forward. Stitch segments without inventing travel during a GPS outage.
internal class RunnerMotion(val ghost: GhostRun) {
    private val points = ghost.points
    private val east = DoubleArray(points.size)
    private val north = DoubleArray(points.size)
    private val angles = DoubleArray(points.size)
    private var originX = 0.0
    private var originZ = 0.0
    var x = 0.0; private set
    var z = 0.0; private set
    var yaw = 0.0; private set
    var meters = 0.0; private set
    var pace = 0.0; private set
    var time = 0.0; private set
    var stride = 0.0; private set
    var effort = 0.0; private set
    var moving = false; private set
    val end = ghost.run.activeMs!!
    private var index = 0

    init {
        var first: Double? = null
        for (i in 1..points.lastIndex) {
            val a = points[i-1]
            val b = points[i]
            val distance = b.meters-a.meters
            if (distance > 0 && a.segment == b.segment) {
                val lon = (b.longitude-a.longitude+540)%360-180
                val bearing = atan2(lon*cos(Math.toRadians((a.latitude+b.latitude)/2)), b.latitude-a.latitude)
                if (first == null) first = bearing
                angles[i] = first-bearing
                east[i] = east[i-1]-sin(angles[i])*distance
                north[i] = north[i-1]-cos(angles[i])*distance
            } else {
                east[i] = east[i-1]; north[i] = north[i-1]; angles[i] = angles[i-1]
            }
        }
    }

    private fun sample(ms: Double) {
        time = ms.coerceIn(0.0,end.toDouble())
        while (index < points.lastIndex && points[index+1].active <= time) index++
        while (index > 0 && points[index].active > time) index--
        val j = min(index+1,points.lastIndex)
        val a = points[index]
        val b = points[j]
        moving = time >= a.active && b.meters > a.meters && a.segment == b.segment
        val f = if (moving) (time-a.active)/(b.active-a.active) else 0.0
        x = east[index]+(east[j]-east[index])*f-originX
        z = north[index]+(north[j]-north[index])*f-originZ
        meters = a.meters+(b.meters-a.meters)*f
        pace = a.pace
    }

    // Place the current playback position on the selected spot, even on late entry.
    fun place(ms: Long) {
        originX = 0.0; originZ = 0.0
        sample(ms.toDouble())
        originX = x; originZ = z
        x = 0.0; z = 0.0
        yaw = angles[if (moving) index+1 else index]
        stride = 0.0; effort = 0.0
    }

    fun frame(clock: Long, dt: Double, running: Boolean, tracking: Boolean) {
        if (!tracking) return
        val step = dt.coerceIn(0.0,0.05)
        val old = meters
        if (running) sample(min(clock.toDouble().coerceAtLeast(time),time+step*1500))
        val active = moving && running
        if (active) yaw += turn(angles[index+1]-yaw,step)
        effort += ((if (active) 1.0 else 0.0)-effort)*(1-exp(-12*step))
        stride = (stride + min((meters-old).coerceAtLeast(0.0)/2.0,step*1.8)*2*PI)%(2*PI)
    }
}

internal fun turn(delta: Double, dt: Double): Double =
    (atan2(sin(delta),cos(delta))*(1-exp(-6*dt))).coerceIn(-3*dt,3*dt)
