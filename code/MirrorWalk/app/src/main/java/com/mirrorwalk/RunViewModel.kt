package com.mirrorwalk

import android.annotation.SuppressLint
import android.app.Application
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.os.SystemClock.elapsedRealtime
import com.mirrorwalk.data.*
import kotlinx.coroutines.flow.*
import androidx.core.content.ContextCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.room.Room
import com.google.android.gms.location.FusedLocationProviderClient
import com.google.android.gms.location.LocationCallback
import com.google.android.gms.location.LocationRequest
import com.google.android.gms.location.LocationResult
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.mirrorwalk.data.MirrorWalkDatabase
import com.mirrorwalk.data.RecordedPoint
import com.mirrorwalk.data.RunRepository
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

enum class RunStatus { IDLE, RUNNING, PAUSED, FINISHED }

data class RunUiState(
    val status: RunStatus = RunStatus.IDLE,
    val points: List<RecordedPoint> = emptyList(),
    val totalDistanceMeters: Double = 0.0,
    val elapsedMillis: Long = 0L,
    val startedAt: Long? = null,
    val segmentStartedAt: Long? = null,
    val ghost: GhostRun? = null,
    val runCount: Int = -1,
    val ghostModeEnabled: Boolean = true,
    val savedRunId: Long? = null,
    val currentPaceSecondsPerKm: Double = 0.0,
    val error: String? = null
)

class RunViewModel(application: Application) : AndroidViewModel(application) {
    private val fusedClient: FusedLocationProviderClient = LocationServices.getFusedLocationProviderClient(application)
    private val auth = com.google.firebase.auth.FirebaseAuth.getInstance()
    private val uid = requireNotNull(auth.currentUser).uid
    private val database = Room.databaseBuilder(application, MirrorWalkDatabase::class.java, "mirrorwalk.db")
        .addMigrations(ownerMigration, achievementMigration).build()
    private val repository = RunRepository(
        database.runDao(), uid
    )
    private val _uiState = MutableStateFlow(RunUiState())
    val uiState: StateFlow<RunUiState> = _uiState.asStateFlow()
    private var ticker: Job? = null

    private val locationCallback = object : LocationCallback() {
        override fun onLocationResult(result: LocationResult) {
            result.locations.forEach(::addLocation)
        }
    }

    private var candidate: GhostRun? = null
    private var resumedAt = 0L
    private var newSegment = true
    private val accountListener = com.google.firebase.auth.FirebaseAuth.AuthStateListener {
        if (it.currentUser?.uid != uid) pause()
    }
    init {
        auth.addAuthStateListener(accountListener)
        viewModelScope.launch {
            repository.observeRuns().collectLatest { runs ->
                candidate = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
                    RoomGhostSource(uid,runs,repository::decodePath).loadGhostRun()
                }
                val state = _uiState.value.copy(runCount = runs.size)
                _uiState.value = when {
                    state.status == RunStatus.IDLE -> state.copy(ghost = candidate,
                        error = if (state.ghost != null && runs.none { it.id == state.ghost.run.id })
                            "Previous ghost deleted. Check your race selection." else null)
                    state.ghost != null && runs.none { it.id == state.ghost.run.id } ->
                        state.copy(ghost = null, ghostModeEnabled = false, error = "Ghost deleted. Recording continues without a ghost.")
                    else -> state
                }
            }
        }
    }

    fun observeGhost(id: Long) = observeRun(id).map {
        RoomGhostSource(uid,listOfNotNull(it),repository::decodePath).loadGhostRun()
    }.flowOn(kotlinx.coroutines.Dispatchers.Default)

    fun hasLocationPermission(context: Context): Boolean =
        ContextCompat.checkSelfPermission(context, android.Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
            ContextCompat.checkSelfPermission(context, android.Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED

    @SuppressLint("MissingPermission")
    fun startOrResume(context: Context) {
        if (!hasLocationPermission(context)) {
            _uiState.value = _uiState.value.copy(error = "Location permission is required to record a route.")
            return
        }
        val old = _uiState.value
        val freshStart = old.status == RunStatus.IDLE || old.status == RunStatus.FINISHED
        val now = elapsedRealtime()
        if (auth.currentUser?.uid != uid || old.status == RunStatus.RUNNING || old.runCount < 0) return
        resumedAt = now
        newSegment = true
        _uiState.value = if (freshStart) {
            RunUiState(status = RunStatus.RUNNING, startedAt = System.currentTimeMillis(), segmentStartedAt = now,
                runCount = old.runCount, ghost = candidate.takeIf { old.ghostModeEnabled },
                ghostModeEnabled = old.ghostModeEnabled && candidate != null)
        } else {
            old.copy(status = RunStatus.RUNNING, segmentStartedAt = now, error = null)
        }
        fusedClient.requestLocationUpdates(locationRequest, locationCallback, context.mainLooper)
        startTicker()
    }

    fun pause() {
        if (_uiState.value.status != RunStatus.RUNNING) return
        fusedClient.removeLocationUpdates(locationCallback)
        ticker?.cancel()
        _uiState.value = freezeElapsed(_uiState.value).copy(status = RunStatus.PAUSED, segmentStartedAt = null)
    }

    fun stop() {
        val current = if (_uiState.value.status == RunStatus.RUNNING) freezeElapsed(_uiState.value) else _uiState.value
        if (current.status != RunStatus.RUNNING && current.status != RunStatus.PAUSED) return
        fusedClient.removeLocationUpdates(locationCallback)
        ticker?.cancel()
        val endedAt = System.currentTimeMillis()
        val averagePace = if (current.totalDistanceMeters < 10) 0.0 else
            current.elapsedMillis / 1000.0 / (current.totalDistanceMeters / 1000.0)
        _uiState.value = current.copy(status = RunStatus.FINISHED)
        viewModelScope.launch {
            val start = current.startedAt ?: endedAt
            val day = java.time.Instant.ofEpochMilli(start).atZone(java.time.ZoneId.systemDefault()).toLocalDate()
            val won = current.ghost?.let { beatGhost(current.points, it.points) } ?: false
            val id = repository.save(start, endedAt, current.totalDistanceMeters, averagePace, current.elapsedMillis,
                current.ghost?.run?.id, current.points, won, day.toString())
            if (_uiState.value.startedAt == current.startedAt) _uiState.value = _uiState.value.copy(savedRunId = id)
        }
    }

    fun clearForNewRun() {
        if (_uiState.value.status != RunStatus.RUNNING) _uiState.value = RunUiState(ghost = candidate, runCount = _uiState.value.runCount)
    }

    /** Ghost mode is chosen before a session and locked once recording begins. */
    fun setGhostModeEnabled(enabled: Boolean) {
        if (_uiState.value.status == RunStatus.IDLE) {
            _uiState.value = _uiState.value.copy(ghostModeEnabled = enabled)
        }
    }

    fun observeRun(id: Long) = repository.observeRun(id)
    fun observeRuns() = repository.observeRuns()
    fun decodePath(json: String) = repository.decodePath(json)
    fun deleteRun(id: Long) = viewModelScope.launch { repository.deleteRun(id) }

    private fun addLocation(location: Location) {
        if (_uiState.value.status != RunStatus.RUNNING || !location.hasAccuracy() || location.accuracy > MAX_ACCURACY_METERS) return
        val point = RecordedPoint(location.latitude, location.longitude, location.time)
        val state = _uiState.value
        val fix = location.elapsedRealtimeNanos / 1_000_000
        if (fix < resumedAt || fix > elapsedRealtime() || auth.currentUser?.uid != uid) return
        val active = state.elapsedMillis + fix - state.segmentStartedAt!!
        val lastFix = state.points.lastOrNull()
        if (lastFix != null && active <= lastFix.active) return
        val prior = lastFix?.takeUnless { newSegment || active - it.active > 30_000 }
        val increment = prior?.let { last ->
            val results = FloatArray(1)
            Location.distanceBetween(last.latitude, last.longitude, point.latitude, point.longitude, results)
            val secondsSinceLastPoint = ((active - last.active) / 1_000.0).coerceAtLeast(0.0)
            val plausibleDistance = MAX_GROUND_SPEED_MPS * secondsSinceLastPoint.coerceAtMost(10.0) + 15.0
            // Drop GPS jitter, car-speed readings, and teleport-style fixes.
            if (results[0] >= MIN_SEGMENT_METERS && results[0] <= plausibleDistance && (!location.hasSpeed() || location.speed <= MAX_GROUND_SPEED_MPS)) results[0].toDouble() else 0.0
        } ?: 0.0
        if (prior != null && increment == 0.0) return
        newSegment = false
        val segment = prior?.segment ?: ((lastFix?.segment ?: -1) + 1)
        val meters = state.totalDistanceMeters + increment
        val first = state.points.asReversed().asSequence()
            .takeWhile { it.segment == segment && active-it.active <= ROLLING_PACE_WINDOW_MILLIS }.lastOrNull()
        val pace = if (first == null || meters-first.meters < 10) 0.0 else (active-first.active)/(meters-first.meters)
        val points = state.points + point.copy(active=active,meters=meters,pace=pace,segment=segment)
        _uiState.value = state.copy(
            points = points,
            totalDistanceMeters = state.totalDistanceMeters + increment,
            currentPaceSecondsPerKm = pace,
            elapsedMillis = active, segmentStartedAt = fix
        )
    }

    private fun startTicker() {
        ticker?.cancel()
        ticker = viewModelScope.launch {
            while (true) {
                val state = _uiState.value
                if (state.status == RunStatus.RUNNING && state.startedAt != null) {
                    val segmentStart = state.segmentStartedAt
                    if (segmentStart != null) {
                        val now = elapsedRealtime()
                        _uiState.value = state.copy(elapsedMillis = state.elapsedMillis + now - segmentStart, segmentStartedAt = now)
                    }
                }
                delay(1_000)
            }
        }
    }

    private val locationRequest = LocationRequest.Builder(Priority.PRIORITY_HIGH_ACCURACY, 2_000)
        .setMinUpdateDistanceMeters(2f)
        .setMinUpdateIntervalMillis(1_000)
        .setWaitForAccurateLocation(true)
        .build()

    private fun freezeElapsed(state: RunUiState): RunUiState {
        val segmentStart = state.segmentStartedAt ?: return state
        return state.copy(elapsedMillis = state.elapsedMillis + elapsedRealtime() - segmentStart)
    }

    private companion object {
        const val MAX_ACCURACY_METERS = 25f
        const val MIN_SEGMENT_METERS = 2f
        const val MAX_GROUND_SPEED_MPS = 12f
        const val ROLLING_PACE_WINDOW_MILLIS = 30_000L
    }

    override fun onCleared() {
        fusedClient.removeLocationUpdates(locationCallback)
        ticker?.cancel()
        auth.removeAuthStateListener(accountListener)
        super.onCleared()
    }
}
