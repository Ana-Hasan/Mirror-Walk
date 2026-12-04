package com.mirrorwalk.ui

import android.Manifest
import android.content.*
import android.content.pm.PackageManager
import android.os.SystemClock
import android.opengl.Matrix
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.google.ar.core.*
import com.mirrorwalk.RunStatus
import com.mirrorwalk.RunUiState
import com.mirrorwalk.ui.theme.NeonGreen
import io.github.sceneview.ar.ARSceneView
import io.github.sceneview.rememberEngine
import io.github.sceneview.rememberMaterialLoader
import kotlinx.coroutines.delay
import kotlin.math.*

private fun pace(value:Double):String {
    if (!value.isFinite() || value<=0) return "— /km"
    val s=value.roundToInt()
    return "%d:%02d /km".format(s/60,s%60)
}

private class Preview(val motion:RunnerMotion) {
    var anchor by mutableStateOf<Anchor?>(null)
    var rig = RunnerRig()
    var width = 0
    var height = 0
    var place = false
    var hint by mutableStateOf("Scan a flat, textured floor.")
    var stats by mutableStateOf("")
    var details by mutableStateOf("Waiting for AR frames")
    var error by mutableStateOf<String?>(null)
    private var last = 0L
    private var report = 0L
    private var frames = 0
    private var placementError = ""
    private val model = FloatArray(16)
    private val view = FloatArray(16)
    private val projection = FloatArray(16)
    private val local = floatArrayOf(0f,.9f,0f,1f)
    private val world = FloatArray(4)
    private val eye = FloatArray(4)
    private val clip = FloatArray(4)

    fun suspendFrames() {
        last=0
        report=0
        frames=0
        hint="Tracking paused. Move your phone slowly."
    }

    fun frame(session:Session, frame:Frame, state:RunUiState) {
        val now=SystemClock.elapsedRealtimeNanos()
        val dt=if (last==0L) 0.0 else (now-last)/1e9
        last=now
        frames++
        val running=state.status==RunStatus.RUNNING
        val clock=state.elapsedMillis + if (running) now/1000000-(state.segmentStartedAt ?: now/1000000) else 0L
        val camera=frame.camera
        val tracking=camera.trackingState==TrackingState.TRACKING
        if (place && tracking && width>0) {
            place=false
            val pose=camera.displayOrientedPose
            val axis=pose.zAxis
            val hit=frame.hitTest(width*.5f,height*.5f).firstOrNull {
                val plane=it.trackable as? Plane
                plane?.type==Plane.Type.HORIZONTAL_UPWARD_FACING &&
                    plane.trackingState==TrackingState.TRACKING && plane.isPoseInPolygon(it.hitPose) &&
                    pose.ty()-it.hitPose.ty() in .5f..2.3f && it.distance<=6f
            }
            placementError="Aim at the floor 2–3 m ahead and tap Place again."
            if (hit!=null && abs(axis[1])<.97f) {
                motion.place(clock)
                val half=(atan2(axis[0].toDouble(),axis[2].toDouble())-motion.yaw)/2
                val next=hit.trackable.createAnchor(Pose(hit.hitPose.translation,
                    floatArrayOf(0f,sin(half).toFloat(),0f,cos(half).toFloat())))
                anchor?.detach()
                rig=RunnerRig()
                anchor=next
                placementError=""
            }
        }
        val ground=anchor
        val ready=tracking && ground?.trackingState==TrackingState.TRACKING
        if (ready) {
            motion.frame(clock,dt,running,true)
            rig.draw(motion)
        } else rig.root?.isVisible=false

        // Keep Compose, projection and string formatting off the high-frequency animation path.
        if (report!=0L && now-report<400000000L) return
        val fps=if (report==0L) "…" else (frames*1e9/(now-report)).roundToInt().toString()
        report=now
        frames=0
        val plane=session.getAllTrackables(Plane::class.java).any {
            it.trackingState==TrackingState.TRACKING && it.type==Plane.Type.HORIZONTAL_UPWARD_FACING
        }
        var range="—"
        var direction=""
        if (ready && ground!=null) {
            ground.pose.toMatrix(model,0)
            camera.getViewMatrix(view,0)
            camera.getProjectionMatrix(projection,0,.1f,100f)
            local[0]=motion.x.toFloat()
            local[2]=motion.z.toFloat()
            Matrix.multiplyMV(world,0,model,0,local,0)
            Matrix.multiplyMV(eye,0,view,0,world,0)
            Matrix.multiplyMV(clip,0,projection,0,eye,0)
            val pose=camera.displayOrientedPose
            range="%.1f m".format(hypot(world[0]-pose.tx(),world[2]-pose.tz()))
            direction=when {
                clip[3]<=0 -> "Ghost behind you · $range"
                clip[0]<-clip[3] -> "← Ghost left · $range"
                clip[0]>clip[3] -> "Ghost right → · $range"
                clip[1]>clip[3] -> "Tilt up · $range"
                clip[1]<-clip[3] -> "Tilt down · $range"
                else -> "Ghost · $range away"
            }
        }
        val lag=max(0.0,min(clock,motion.end)-motion.time)/1000
        val status=when {
            !tracking -> "Move your phone slowly · ${camera.trackingFailureReason}"
            placementError.isNotEmpty() -> placementError
            ground==null && !plane -> "Move your phone slowly to scan the floor."
            ground==null -> "Aim + at the floor 2–3 m ahead. Tap Place."
            ground.trackingState==TrackingState.STOPPED -> "Anchor lost. Place again."
            !ready -> "Move your phone slowly to recover the ground."
            !running -> "Run paused"
            lag>.3 -> "Catching up · %.1f s behind clock".format(lag)
            motion.time>=motion.ghost.points.last().active -> "Ghost finished"
            !motion.moving -> "Waiting for recorded GPS movement"
            else -> ""
        }
        hint=listOf(status,direction).filter { it.isNotEmpty() }.joinToString("\n")
        if (ground==null) motion.place(clock)
        stats="You   %.1f m · %s\nGhost   %.1f m · %s".format(state.totalDistanceMeters,
            pace(state.currentPaceSecondsPerKm),motion.meters,pace(motion.pace))
        details="Camera ${camera.trackingState} · ${camera.trackingFailureReason}\n" +
            "Plane ${if (plane) "yes" else "no"} · Anchor ${ground?.trackingState ?: "none"}\n" +
            "Ghost %.1f / %.1f s · Run %.1f s\n".format(motion.time/1000,motion.end/1000.0,clock/1000.0) +
            "Range $range · AR FPS $fps · ${state.status}\n" +
            "Local %.1f, %.1f m · Heading %.0f°".format(motion.x,motion.z,Math.toDegrees(motion.yaw))
    }
}

@Composable
fun GhostArScreen(runState:RunUiState,onBack:()->Unit,onPause:()->Unit,onResume:(Context)->Unit) {
    val ghost=runState.ghost ?: return
    val ctx=LocalContext.current
    val latest by rememberUpdatedState(runState)
    val preview=remember(ghost) { Preview(RunnerMotion(ghost)) }
    var debug by remember { mutableStateOf(false) }
    var ready by remember { mutableStateOf(false) }
    val permission=rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        if (it) ready=true else preview.error="Camera denied. Enable Camera in Android Settings → Apps → MirrorWalk → Permissions, then reopen AR."
    }
    LaunchedEffect(Unit) {
        val api=ArCoreApk.getInstance()
        var result=api.checkAvailability(ctx)
        var tries=0
        while (result.isTransient && tries++<40) { delay(200); result=api.checkAvailability(ctx) }
        when(result) {
            ArCoreApk.Availability.SUPPORTED_INSTALLED ->
                if (ctx.checkSelfPermission(Manifest.permission.CAMERA)==PackageManager.PERMISSION_GRANTED) ready=true
                else permission.launch(Manifest.permission.CAMERA)
            ArCoreApk.Availability.SUPPORTED_NOT_INSTALLED,ArCoreApk.Availability.SUPPORTED_APK_TOO_OLD ->
                preview.error="Install or update Google Play Services for AR in Play Store, then reopen AR."
            ArCoreApk.Availability.UNSUPPORTED_DEVICE_NOT_CAPABLE -> preview.error="This phone does not support ARCore. Live race stats still work."
            else -> preview.error="Could not check ARCore ($result). Check internet and reopen AR."
        }
    }
    Box(Modifier.fillMaxSize()) {
        if (ready && preview.error==null) {
            val engine=rememberEngine()
            val loader=rememberMaterialLoader(engine)
            val material=remember(loader) { loader.createColorInstance(NeonGreen.copy(alpha=.62f),metallic=0f,roughness=.8f) }
            ARSceneView(modifier=Modifier.fillMaxSize().onSizeChanged { preview.width=it.width; preview.height=it.height },
                engine=engine,planeRenderer=preview.anchor==null,
                sessionConfiguration={ _,config -> config.planeFindingMode=Config.PlaneFindingMode.HORIZONTAL },
                onSessionPaused={ preview.suspendFrames() },
                onSessionFailed={ preview.error="AR camera failed · ${it.javaClass.simpleName}. Check camera access and reopen AR." },
                onSessionUpdated={ session,frame ->
                    try { preview.frame(session,frame,latest) }
                    catch (e:com.google.ar.core.exceptions.NotTrackingException) { preview.suspendFrames() }
                    catch (e:Exception) { preview.error="AR frame failed · ${e.javaClass.simpleName}. Reopen AR." }
                }) {
                preview.anchor?.let { ground -> key(ground) {
                    AnchorNode(anchor=ground,apply={ isEditable=false }) { Figure(preview.rig,material) }
                } }
            }
            DisposableEffect(preview) { onDispose { preview.anchor?.detach() } }
            Text("+",Modifier.align(Alignment.Center),color=NeonGreen,style=MaterialTheme.typography.headlineLarge)
        }
        Card(Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(8.dp)) {
            Column(Modifier.padding(horizontal=12.dp)) {
                Row {
                    TextButton(onBack) { Text("Back") }
                    TextButton({ debug=!debug }) { Text(if(debug) "Hide debug" else "Debug") }
                    if (ready && preview.error==null) TextButton({ preview.place=true }) {
                        Text(if (preview.anchor==null) "Place" else "Reposition")
                    }
                }
                Text(preview.error ?: if(ready) preview.hint else "Checking AR and camera…")
            }
        }
        Card(Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(8.dp)) {
            Column(Modifier.heightIn(max=280.dp).verticalScroll(rememberScrollState()).padding(12.dp)) {
                Text(preview.stats)
                if(debug) Text(preview.details,style=MaterialTheme.typography.bodySmall)
                Row {
                    TextButton({ if(latest.status==RunStatus.RUNNING) onPause() else onResume(ctx) }) {
                        Text(if(runState.status==RunStatus.RUNNING) "Pause run" else "Resume run")
                    }
                    if(debug || preview.error!=null) TextButton({
                        val info=ctx.packageManager.getPackageInfo(ctx.packageName,0)
                        val report="MirrorWalk ${info.versionName} · ${android.os.Build.MODEL}\n" +
                            "${preview.error ?: preview.hint}\n${preview.stats}\n${preview.details}"
                        ctx.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("AR",report))
                    }) { Text("Copy details") }
                }
            }
        }
    }
}
