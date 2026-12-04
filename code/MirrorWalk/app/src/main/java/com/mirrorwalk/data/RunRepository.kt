package com.mirrorwalk.data

import org.json.JSONArray
import org.json.JSONObject

class RunRepository(private val dao: RunDao, private val uid: String) {
    suspend fun save(
        startedAt: Long,
        endedAt: Long,
        distanceMeters: Double,
        averagePace: Double, activeMs: Long, ghostId: Long?,
        points: List<RecordedPoint>, ghostWon: Boolean, localDay: String
    ): Long = dao.insert(RunEntity(
        startedAt = startedAt,
        endedAt = endedAt,
        totalDistanceMeters = distanceMeters,
        averagePaceSecondsPerKm = averagePace,
        ownerUid = uid, activeMs = activeMs, ghostId = ghostId,
        pathJson = encode(points), ghostWon = ghostWon, localDay = localDay
    ))

    fun observeRun(id: Long) = dao.observeById(id, uid)
    fun observeRuns() = dao.observeAll(uid)
    suspend fun deleteRun(id: Long) = dao.deleteById(id, uid)

    fun decodePath(json: String): List<RecordedPoint> = JSONArray(json).let { array ->
        List(array.length()) { index ->
            array.getJSONObject(index).let { point ->
                RecordedPoint(point.getDouble("lat"), point.getDouble("lng"), point.getLong("time"),
                    point.optLong("active"), point.optDouble("meters",0.0),
                    point.optDouble("pace",0.0), point.optInt("segment"))
            }
        }
    }

    private fun encode(points: List<RecordedPoint>): String = JSONArray().also { array ->
        points.forEach { point ->
            array.put(JSONObject().apply {
                put("lat", point.latitude)
                put("lng", point.longitude)
                put("time", point.timestamp)
                put("active", point.active)
                put("meters", point.meters)
                put("pace", point.pace)
                put("segment", point.segment)
            })
        }
    }.toString()
}
