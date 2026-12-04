package com.mirrorwalk.data

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "runs")
data class RunEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val startedAt: Long,
    val endedAt: Long,
    val totalDistanceMeters: Double,
    val averagePaceSecondsPerKm: Double,
    /** JSON array retaining every latitude, longitude, and captured timestamp. */
    val pathJson: String,
    val ownerUid: String? = null,
    val activeMs: Long? = null,
    val ghostId: Long? = null,
    val ghostWon: Boolean? = null,
    val localDay: String? = null
)

data class RecordedPoint(val latitude: Double, val longitude: Double, val timestamp: Long,
    val active: Long = 0, val meters: Double = 0.0, val pace: Double = 0.0, val segment: Int = 0)
