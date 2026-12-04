package com.mirrorwalk.data

import androidx.annotation.DrawableRes
import com.mirrorwalk.R
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

internal data class BadgeProgress(val value: Double, val target: Double, val unit: String, val met: Boolean = value >= target)

internal data class Badge(
    val id: String,
    val title: String,
    val requirement: String,
    @DrawableRes val artwork: Int,
    val progress: (BadgeFacts) -> BadgeProgress
)

internal data class BadgeFacts(
    val runs: Int = 0,
    val longestKm: Double = 0.0,
    val wins: Int = 0,
    val streak: Int = 0,
    val longestStreak: Int = 0,
    val publicPost: String? = null
)

internal val badges = listOf(
    Badge("first_steps", "First Steps", "Save your first run.", R.drawable.badge_first_steps) { BadgeProgress(it.runs.toDouble(), 1.0, "runs") },
    Badge("five_k_finisher", "5K Finisher", "Finish a single run of at least 5 km.", R.drawable.badge_five_k_finisher) { BadgeProgress(it.longestKm, 5.0, "km") },
    Badge("ghost_buster", "Ghost Buster", "Reach the ghost’s finish distance before it does.", R.drawable.badge_ghost_buster) { BadgeProgress(it.wins.toDouble(), 1.0, "wins") },
    Badge("going_public", "Going Public", "Share your first run while your account is public.", R.drawable.badge_going_public) { BadgeProgress(if (it.publicPost == null) 0.0 else 1.0, 1.0, "posts") },
    Badge("hot_streak", "Hot Streak", "Save a run on three consecutive calendar days.", R.drawable.badge_hot_streak) { BadgeProgress(it.streak.toDouble(), 3.0, "days", it.longestStreak >= 3) }
)

internal fun runFacts(runs: List<RunEntity>, decode: (String) -> List<RecordedPoint>): BadgeFacts {
    val zone = ZoneId.systemDefault()
    val today = LocalDate.now(zone)
    val days = runs.map { run ->
        run.localDay?.let(LocalDate::parse) ?: Instant.ofEpochMilli(run.startedAt).atZone(zone).toLocalDate()
    }.distinct().sorted()
    var streak = 0
    var longest = 0
    var previous: LocalDate? = null
    for (day in days) {
        streak = if (previous?.plusDays(1) == day) streak + 1 else 1
        longest = maxOf(longest, streak)
        previous = day
    }

    val byId = runs.associateBy { it.id }
    val wins = runs.count { run ->
        run.ghostWon ?: run.ghostId?.let(byId::get)?.let { reference ->
            runCatching { beatGhost(decode(run.pathJson), decode(reference.pathJson)) }.getOrDefault(false)
        } ?: false
    }
    return BadgeFacts(
        runs = runs.size,
        longestKm = (runs.maxOfOrNull { it.totalDistanceMeters } ?: 0.0) / 1000,
        wins = wins,
        streak = if (previous == today || previous == today.minusDays(1)) streak else 0,
        longestStreak = longest
    )
}
