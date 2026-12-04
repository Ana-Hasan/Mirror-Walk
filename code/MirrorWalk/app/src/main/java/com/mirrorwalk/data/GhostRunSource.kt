package com.mirrorwalk.data

const val RANKED_MIN_METERS = 1000.0

interface GhostRunSource {
    fun loadGhostRun(): GhostRun?
}

class RoomGhostSource(private val uid: String, private val runs: List<RunEntity>,
    private val decode: (String) -> List<RecordedPoint>) : GhostRunSource {
    override fun loadGhostRun(): GhostRun? = runs.asSequence()
        .filter { it.ownerUid == uid && it.totalDistanceMeters > 0 && (it.activeMs ?: 0) > 0 }
        .sortedWith(compareBy<RunEntity> {
            if (it.totalDistanceMeters >= RANKED_MIN_METERS) it.activeMs!! / it.totalDistanceMeters
            else Double.POSITIVE_INFINITY
        }.thenByDescending { it.totalDistanceMeters }.thenByDescending { it.startedAt })
        .mapNotNull { run ->
            val points = try { decode(run.pathJson) } catch (_: Exception) { emptyList() }
            if (points.size < 2 || points.first().meters != 0.0 || points.first().active < 0 ||
                points.last().meters != run.totalDistanceMeters || points.last().active > run.activeMs!! ||
                points.any { !it.meters.isFinite() || it.latitude !in -90.0..90.0 || it.longitude !in -180.0..180.0 } ||
                (1 until points.size).any { points[it].active <= points[it-1].active ||
                    points[it].meters < points[it-1].meters }) null
            else GhostRun(run, points)
        }.firstOrNull()
}

class GhostRun(val run: RunEntity, val points: List<RecordedPoint>) {
    val label = if (run.totalDistanceMeters >= RANKED_MIN_METERS) "Fastest average pace"
        else "Longest usable run (below ${RANKED_MIN_METERS.toInt()} m)"

    // Replay the displayed rolling pace as a step function. Interpolate only within a GPS segment.
    fun at(ms: Long): RecordedPoint {
        val i = points.binarySearchBy(ms) { it.active }
        if (i >= 0) return points[i]
        val next = -i - 1
        if (next == 0) return points.first()
        if (next == points.size) return points.last()
        val a = points[next - 1]
        val b = points[next]
        if (a.segment != b.segment) return a
        val fraction = (ms - a.active).toDouble() / (b.active - a.active)
        fun lerp(x: Double, y: Double) = x + fraction * (y - x)
        return a.copy(active = ms, latitude = lerp(a.latitude,b.latitude),
            longitude = lerp(a.longitude,b.longitude), meters = lerp(a.meters,b.meters))
    }
}

// Compare first crossings of the same finish distance, excluding time spent waiting to tap Stop.
fun crossing(points: List<RecordedPoint>, meters: Double): Long? {
    val i = points.indexOfFirst { it.meters >= meters }
    if (i < 0) return null
    if (i == 0) return points.first().active
    val a = points[i-1]
    val b = points[i]
    return a.active + kotlin.math.round((b.active-a.active)*(meters-a.meters)/(b.meters-a.meters)).toLong()
}

internal fun beatGhost(run: List<RecordedPoint>, ghost: List<RecordedPoint>): Boolean {
    val finish = ghost.lastOrNull()?.meters?.takeIf { it > 0 } ?: return false
    val time = crossing(run, finish) ?: return false
    val ghostTime = crossing(ghost, finish) ?: return false
    return time < ghostTime
}
