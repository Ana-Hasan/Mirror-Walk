package com.mirrorwalk.ui

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import androidx.compose.foundation.clickable
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.mirrorwalk.RunStatus
import com.mirrorwalk.RunUiState
import com.mirrorwalk.RunViewModel
import com.mirrorwalk.data.RunEntity
import com.mirrorwalk.ui.theme.NeonGreen
import com.mirrorwalk.ui.theme.LightGreenText
import com.mirrorwalk.ui.theme.LocalMirrorWalkDarkTheme
import com.mirrorwalk.ui.theme.PitchBlack
import java.util.Locale
import kotlin.math.roundToInt
import org.maplibre.android.MapLibre
import org.maplibre.android.camera.CameraPosition
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.geometry.LatLngBounds
import org.maplibre.android.maps.MapView
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.style.layers.CircleLayer
import org.maplibre.android.style.layers.LineLayer
import org.maplibre.android.style.layers.PropertyFactory.circleColor
import org.maplibre.android.style.layers.PropertyFactory.circleRadius
import org.maplibre.android.style.layers.PropertyFactory.circleStrokeColor
import org.maplibre.android.style.layers.PropertyFactory.circleStrokeWidth
import org.maplibre.android.style.layers.PropertyFactory.lineCap
import org.maplibre.android.style.layers.PropertyFactory.lineColor
import org.maplibre.android.style.layers.PropertyFactory.lineJoin
import org.maplibre.android.style.layers.PropertyFactory.lineWidth
import org.maplibre.geojson.FeatureCollection
import org.maplibre.android.style.layers.Property.LINE_CAP_ROUND
import org.maplibre.android.style.layers.Property.LINE_JOIN_ROUND
import org.maplibre.android.style.sources.GeoJsonSource
import org.maplibre.geojson.Feature
import org.maplibre.geojson.LineString
import androidx.compose.foundation.verticalScroll
import com.mirrorwalk.data.GhostRun
import com.mirrorwalk.data.crossing
import org.maplibre.geojson.Point

@Composable
fun RunScreen(
    state: RunUiState,
    onStartOrResume: (Context) -> Unit,
    onPause: () -> Unit,
    onStop: () -> Unit,
    onNewRun: () -> Unit,
    onShowSavedRun: (Long) -> Unit,
    onOpenArGhost: () -> Unit,
    onGhostModeChanged: (Boolean) -> Unit,
    onOpenRuns: () -> Unit,
    profileSetupPending: Boolean = false,
    savedRunCount: Int = 0
) {
    val context = LocalContext.current
    var hasPermission by remember { mutableStateOf(hasLocationPermission(context)) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { grants ->
        hasPermission = grants[Manifest.permission.ACCESS_FINE_LOCATION] == true || grants[Manifest.permission.ACCESS_COARSE_LOCATION] == true
        if (hasPermission) onStartOrResume(context)
    }
    val requestStart = {
        if (hasPermission) onStartOrResume(context)
        else launcher.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
    }

    Scaffold(containerColor = MaterialTheme.colorScheme.background) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).verticalScroll(androidx.compose.foundation.rememberScrollState()).padding(horizontal = 20.dp)) {
            Spacer(Modifier.height(18.dp))
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                Column(Modifier.weight(1f)) {
                    MirrorWalkWordmark(
                        label = "MIRRORWALK",
                        logoSize = 24.dp,
                        fontSize = 13.sp,
                        letterSpacing = 1.5.sp,
                        color = MaterialTheme.colorScheme.secondary
                    )
                    Text(
                        when (state.status) {
                            RunStatus.RUNNING -> "Keep moving."
                            RunStatus.PAUSED -> "Run paused"
                            RunStatus.FINISHED -> "Run saved"
                            RunStatus.IDLE -> "Ready when you are"
                        },
                        style = MaterialTheme.typography.headlineMedium,
                        fontWeight = FontWeight.Bold
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = onOpenRuns, modifier = Modifier.tapFeedback(), colors = mirrorTextButtonColors()) {
                        Icon(Icons.Default.LocationOn, contentDescription = null)
                        Text("Runs", modifier = Modifier.padding(start = 4.dp))
                    }
                }
            }
            if (profileSetupPending) {
                Text(
                    "Cloud profile setup is pending. Runs still save on this device; open Profile from the bottom navigation to retry.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp)
                )
            }
            if (state.status == RunStatus.IDLE && state.ghost != null) {
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text("Race ghost", style = MaterialTheme.typography.titleSmall)
                            Text(
                                state.ghost.description(),
                                color = MaterialTheme.colorScheme.onSurface,
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                        Switch(
                            checked = state.ghostModeEnabled,
                            onCheckedChange = onGhostModeChanged,
                            modifier = Modifier.tapFeedback()
                        )
                    }
                }
            } else if (state.status == RunStatus.IDLE) {
                Text(
                    when {
                        savedRunCount < 0 -> "Checking saved runs…"
                        savedRunCount > 0 -> "Ghost unavailable. Record at least two GPS fixes with movement."
                        else -> "Complete your first run to unlock ghost racing. Only runs saved to this account qualify. Older device-only runs are excluded."
                    },
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp)
                )
            } else if (state.ghostModeEnabled && (state.status == RunStatus.RUNNING || state.status == RunStatus.PAUSED)) {
                androidx.compose.material3.TextButton(onClick = onOpenArGhost, modifier = Modifier.tapFeedback(), colors = mirrorTextButtonColors()) { Text("Open AR ghost preview") }
            }
            Spacer(Modifier.height(16.dp))
            RouteMap(points = state.points, myLocation = hasPermission, modifier = Modifier.fillMaxWidth().height(270.dp))
            Spacer(Modifier.height(16.dp))
            StatsCard(state)
            if (state.status != RunStatus.IDLE) state.ghost?.let { ghost ->
                val sample = ghost.at(state.elapsedMillis)
                Row(Modifier.fillMaxWidth().padding(vertical = 10.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
                    Stat("YOU", metrics(state.totalDistanceMeters,state.currentPaceSecondsPerKm))
                    Stat("GHOST", metrics(sample.meters,sample.pace))
                }
                Text(if (state.status == RunStatus.FINISHED) result(state.points,ghost)
                    else lead(state.totalDistanceMeters-sample.meters), fontWeight = FontWeight.Bold)
            }
            state.error?.let { Text(it, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(top = 8.dp)) }
            Spacer(Modifier.weight(1f))
            Controls(state, requestStart, onPause, onStop, onNewRun, onShowSavedRun)
            Spacer(Modifier.height(16.dp))
        }
    }
}

@Composable
fun RouteMap(
    points: List<com.mirrorwalk.data.RecordedPoint>,
    myLocation: Boolean,
    modifier: Modifier = Modifier,
    fitRoute: Boolean = false,
    ghostPoints: List<com.mirrorwalk.data.RecordedPoint> = emptyList()
) {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val isDarkTheme = LocalMirrorWalkDarkTheme.current
    val mapStyleUrl = if (isDarkTheme) OPEN_FREE_MAP_DARK_STYLE else OPEN_FREE_MAP_LIGHT_STYLE
    val routeColor = if (isDarkTheme || fitRoute) NeonGreen else LightGreenText
    val routeColorHex = remember(routeColor) { routeColor.toStyleHex() }
    val markerOutlineHex = if (isDarkTheme) PitchBlack.toStyleHex() else Color.White.toStyleHex()
    val mapView = remember {
        MapLibre.getInstance(context)
        MapView(context).also { it.onCreate(null) }
    }
    var mapAndStyle by remember { mutableStateOf<Pair<MapLibreMap, org.maplibre.android.maps.Style>?>(null) }
    var mapInstance by remember { mutableStateOf<MapLibreMap?>(null) }
    var loadedStyleUrl by remember { mutableStateOf<String?>(null) }
    val path = remember(points) { points.map { LatLng(it.latitude, it.longitude) } }

    DisposableEffect(mapView, lifecycle) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> mapView.onStart()
                Lifecycle.Event.ON_RESUME -> mapView.onResume()
                Lifecycle.Event.ON_PAUSE -> mapView.onPause()
                Lifecycle.Event.ON_STOP -> mapView.onStop()
                else -> Unit
            }
        }
        lifecycle.addObserver(observer)
        // Lifecycle observers do not receive past events. Compose can mount this
        // MapView after the Activity is already resumed, so start it explicitly.
        if (lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) mapView.onStart()
        if (lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) mapView.onResume()
        onDispose {
            lifecycle.removeObserver(observer)
            mapView.onDestroy()
        }
    }
    LaunchedEffect(mapInstance, mapStyleUrl) {
        val map = mapInstance ?: return@LaunchedEffect
        if (loadedStyleUrl != mapStyleUrl) {
            map.setStyle(mapStyleUrl) { style ->
                loadedStyleUrl = mapStyleUrl
                mapAndStyle = map to style
            }
        }
    }
    LaunchedEffect(mapAndStyle, points, ghostPoints, mapStyleUrl, routeColorHex, markerOutlineHex, fitRoute) {
        val (map, style) = mapAndStyle ?: return@LaunchedEffect
        if (loadedStyleUrl != mapStyleUrl) return@LaunchedEffect
        fun draw(id: String, layer: String, track: List<com.mirrorwalk.data.RecordedPoint>,
                 color: String, width: Float, opacity: Float) {
            val features = FeatureCollection.fromFeatures(track.groupBy { it.segment }.values
                .filter { it.size >= 2 }.map { segment ->
                    Feature.fromGeometry(LineString.fromLngLats(segment.map { Point.fromLngLat(it.longitude,it.latitude) }))
                })
            val source = style.getSourceAs<GeoJsonSource>(id) ?: GeoJsonSource(id, features).also {
                style.addSource(it)
                style.addLayer(LineLayer(layer,id).withProperties(lineColor(color),lineWidth(width),
                    org.maplibre.android.style.layers.PropertyFactory.lineOpacity(opacity),
                    lineCap(LINE_CAP_ROUND),lineJoin(LINE_JOIN_ROUND)))
            }
            source.setGeoJson(features)
        }
        draw("ghost-route","ghost-line",ghostPoints,"#78BFFF",11f,0.72f)
        draw(MAP_PATH_SOURCE,MAP_PATH_LAYER,points,routeColorHex,5f,1f)
        val combined = path + ghostPoints.map { LatLng(it.latitude,it.longitude) }
        if (path.isEmpty()) style.getSourceAs<GeoJsonSource>(MAP_MARKER_SOURCE)
            ?.setGeoJson(FeatureCollection.fromFeatures(emptyList<Feature>()))
        if (path.isNotEmpty()) {
            val endpoints = listOfNotNull(path.firstOrNull(), path.lastOrNull()).distinct()
            val markers = FeatureCollection.fromFeatures(endpoints.map { endpoint ->
                Feature.fromGeometry(Point.fromLngLat(endpoint.longitude, endpoint.latitude))
            })
            val markerSource = style.getSourceAs<GeoJsonSource>(MAP_MARKER_SOURCE)
                ?: GeoJsonSource(MAP_MARKER_SOURCE, markers).also {
                    style.addSource(it)
                    style.addLayer(
                        CircleLayer(MAP_MARKER_LAYER, MAP_MARKER_SOURCE).withProperties(
                            circleRadius(7f),
                            circleColor(routeColorHex),
                            circleStrokeColor(markerOutlineHex),
                            circleStrokeWidth(2f)
                        )
                    )
                }
            markerSource.setGeoJson(markers)
        }
        combined.lastOrNull()?.let { lastPoint ->
            if (fitRoute && combined.size > 1) {
                runCatching {
                    val bounds = LatLngBounds.Builder().also { builder -> combined.forEach(builder::include) }.build()
                    map.animateCamera(CameraUpdateFactory.newLatLngBounds(bounds, 48))
                }.onFailure {
                    map.animateCamera(CameraUpdateFactory.newLatLngZoom(lastPoint, 16.0))
                }
            } else {
                map.animateCamera(CameraUpdateFactory.newLatLngZoom(lastPoint, 17.0))
            }
        }
    }
    Card(modifier = modifier, shape = MaterialTheme.shapes.large) {
        AndroidView(
            factory = {
                mapView.apply {
                    getMapAsync { map ->
                        map.moveCamera(CameraUpdateFactory.newCameraPosition(
                            CameraPosition.Builder().target(LatLng(12.9716, 77.5946)).zoom(13.0).build()
                        ))
                        mapInstance = map
                    }
                }
            },
            modifier = Modifier.fillMaxSize()
        )
    }
}

private const val OPEN_FREE_MAP_LIGHT_STYLE = "https://tiles.openfreemap.org/styles/positron"
private const val OPEN_FREE_MAP_DARK_STYLE = "https://tiles.openfreemap.org/styles/dark"
private const val MAP_PATH_SOURCE = "mirrorwalk-recorded-path"
private const val MAP_PATH_LAYER = "mirrorwalk-recorded-path-line"
private const val MAP_MARKER_SOURCE = "mirrorwalk-route-markers"
private const val MAP_MARKER_LAYER = "mirrorwalk-route-marker-circles"

private fun androidx.compose.ui.graphics.Color.toStyleHex(): String =
    String.format(Locale.US, "#%06X", 0xFFFFFF and toArgb())

@Composable
private fun StatsCard(state: RunUiState) {
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
        Row(Modifier.fillMaxWidth().padding(20.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
            Stat("DISTANCE", String.format(Locale.US, "%.2f km", state.totalDistanceMeters / 1000.0))
            Stat("PACE", formatPace(state.currentPaceSecondsPerKm))
            Stat("TIME", formatTime(state.elapsedMillis))
        }
    }
}

@Composable
private fun Stat(label: String, value: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(label, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.labelSmall, letterSpacing = 1.sp)
        Spacer(Modifier.height(6.dp))
        Text(value, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium)
    }
}

@Composable
private fun Controls(
    state: RunUiState, onStart: () -> Unit, onPause: () -> Unit, onStop: () -> Unit,
    onNewRun: () -> Unit, onShowSavedRun: (Long) -> Unit
) {
    when (state.status) {
        RunStatus.IDLE -> WideButton("Start run", onStart)
        RunStatus.RUNNING -> Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            OutlinedButton(onClick = onPause, modifier = Modifier.weight(1f).height(54.dp).tapFeedback(), colors = mirrorOutlinedButtonColors()) { Text("Pause") }
            Button(onClick = onStop, modifier = Modifier.weight(1f).height(54.dp).tapFeedback(), colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error, contentColor = MaterialTheme.colorScheme.onError)) { Text("Stop") }
        }
        RunStatus.PAUSED -> Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            OutlinedButton(onClick = onStop, modifier = Modifier.weight(1f).height(54.dp).tapFeedback(), colors = mirrorOutlinedButtonColors()) { Text("Stop") }
            Button(onClick = onStart, modifier = Modifier.weight(1f).height(54.dp).tapFeedback()) { Text("Resume") }
        }
        RunStatus.FINISHED -> Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            state.savedRunId?.let { WideButton("View saved route") { onShowSavedRun(it) } }
            OutlinedButton(onClick = onNewRun, modifier = Modifier.fillMaxWidth().height(48.dp).tapFeedback(), colors = mirrorOutlinedButtonColors()) { Text("Record another run") }
        }
    }
}

@Composable
private fun WideButton(label: String, onClick: () -> Unit) = Button(onClick = onClick, modifier = Modifier.fillMaxWidth().height(54.dp).tapFeedback()) { Text(label, fontWeight = FontWeight.Bold) }

@Composable
fun RunSummaryScreen(runId: Long, viewModel: RunViewModel, onBack: () -> Unit) {
    val run by viewModel.observeRun(runId).collectAsStateWithLifecycle(initialValue = null)
    Scaffold(containerColor = MaterialTheme.colorScheme.background) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).padding(20.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack, modifier = Modifier.tapFeedback()) { Icon(Icons.Default.ArrowBack, "Back") }
                Text("Saved route", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
            }
            Spacer(Modifier.height(12.dp))
            if (run == null) Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Text("Loading route…", color = MaterialTheme.colorScheme.onSurfaceVariant) }
            else {
                val points = remember(run!!.pathJson) { viewModel.decodePath(run!!.pathJson) }
                val id = run!!.ghostId
                val ghost = if (id == null) null else remember(id) { viewModel.observeGhost(id) }
                    .collectAsStateWithLifecycle(initialValue = null).value
                if (ghost != null) {
                    Text("You (green) · ${formatTime(run!!.activeMs ?: 0)}")
                    Text("Ghost (blue) · ${formatTime(ghost.run.activeMs!!)} · ${ghost.description()}")
                    Text(result(points,ghost),fontWeight = FontWeight.Bold)
                } else if (id != null) Text("Ghost route unavailable or deleted.")
                RouteMap(points, myLocation = false, modifier = Modifier.fillMaxWidth().weight(1f),
                    fitRoute = true, ghostPoints = ghost?.points.orEmpty())
                Spacer(Modifier.height(16.dp))
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
                    Row(Modifier.fillMaxWidth().padding(18.dp), horizontalArrangement = Arrangement.SpaceAround) {
                        Stat("DISTANCE", String.format(Locale.US, "%.2f km", run!!.totalDistanceMeters / 1000.0))
                        Stat("AVG PACE", formatPace(run!!.averagePaceSecondsPerKm))
                    }
                }
            }
        }
    }
}

@Composable
fun RunsListScreen(
    viewModel: RunViewModel,
    publicRunIds: Set<Long>,
    onBack: () -> Unit,
    onOpenRun: (Long) -> Unit,
    onPostRun: (Long) -> Unit
) {
    val runs by viewModel.observeRuns().collectAsStateWithLifecycle(initialValue = emptyList())
    Scaffold(containerColor = MaterialTheme.colorScheme.background) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).padding(20.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack, modifier = Modifier.tapFeedback()) { Icon(Icons.Default.ArrowBack, "Back") }
                Text("Your runs", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
            }
            if (runs.isEmpty()) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Text("No recorded runs yet.", color = MaterialTheme.colorScheme.onSurfaceVariant) }
            } else LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(top = 12.dp)) {
                items(runs, key = { it.id }) { run ->
                    SavedRunItem(run, run.id in publicRunIds, onOpenRun, onPostRun, viewModel::deleteRun)
                }
            }
        }
    }
}

@Composable
private fun SavedRunItem(
    run: RunEntity,
    isPublic: Boolean,
    onOpenRun: (Long) -> Unit,
    onPostRun: (Long) -> Unit,
    onDeleteRun: (Long) -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
    ) {
        Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f).tapFeedback().clickable { onOpenRun(run.id) }) {
                Text(java.text.DateFormat.getDateTimeInstance(java.text.DateFormat.MEDIUM, java.text.DateFormat.SHORT).format(java.util.Date(run.startedAt)), fontWeight = FontWeight.Bold)
                Text("${String.format(Locale.US, "%.2f km", run.totalDistanceMeters / 1000.0)}  ·  ${formatPace(run.averagePaceSecondsPerKm)}", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
            }
            if (isPublic) {
                Text("Public", color = MaterialTheme.colorScheme.secondary, style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(horizontal = 8.dp))
            } else {
                TextButton(onClick = { onPostRun(run.id) }, modifier = Modifier.tapFeedback(), colors = mirrorTextButtonColors()) {
                    Icon(Icons.Default.Share, contentDescription = null)
                    Text("Post", modifier = Modifier.padding(start = 4.dp))
                }
            }
            IconButton(onClick = { onDeleteRun(run.id) }, modifier = Modifier.tapFeedback()) { Icon(Icons.Default.Delete, "Delete run", tint = MaterialTheme.colorScheme.error) }
        }
    }
}


private fun hasLocationPermission(context: Context) = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED || ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
private fun formatTime(millis: Long): String { val seconds = millis / 1000; return String.format(Locale.US, "%02d:%02d", seconds / 60, seconds % 60) }
private fun formatPace(seconds: Double): String { if (seconds <= 0 || !seconds.isFinite()) return "--:--"; return String.format(Locale.US, "%d:%02d /km", (seconds / 60).toInt(), (seconds.roundToInt() % 60)) }

private fun metrics(meters: Double, pace: Double) =
    String.format(Locale.US,"%.2f km",meters/1000) + " · " + formatPace(pace)

private fun GhostRun.description() = label + " · " +
    java.text.DateFormat.getDateTimeInstance(java.text.DateFormat.MEDIUM,java.text.DateFormat.SHORT)
        .format(java.util.Date(run.startedAt)) + " · " + metrics(run.totalDistanceMeters,run.averagePaceSecondsPerKm)

private fun lead(delta: Double): String = when {
    kotlin.math.abs(delta) < 0.5 -> "Level with your ghost"
    delta > 0 -> "Ahead by ${Math.round(delta)} m"
    else -> "Behind by ${Math.round(-delta)} m"
}

private fun result(points: List<com.mirrorwalk.data.RecordedPoint>, ghost: GhostRun): String {
    val finish = ghost.run.totalDistanceMeters
    val time = crossing(points,finish) ?: return "Race incomplete · ${kotlin.math.ceil(finish-(points.lastOrNull()?.meters ?: 0.0)).toLong()} m short"
    val delta = time - crossing(ghost.points,finish)!!
    val gap = if (kotlin.math.abs(delta)<1000) "under 1 s" else formatTime(kotlin.math.abs(delta))
    return when {
        delta < 0 -> "You beat your ghost by $gap"
        delta > 0 -> "Ghost won by $gap"
        else -> "Tie at the ghost finish"
    }
}
