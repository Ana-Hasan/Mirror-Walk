package com.mirrorwalk.ui

import androidx.compose.runtime.Composable
import com.google.android.filament.MaterialInstance
import io.github.sceneview.NodeScope
import io.github.sceneview.math.Position
import io.github.sceneview.math.Rotation
import io.github.sceneview.node.Node
import kotlin.math.*

internal class RunnerRig {
    var root: Node? = null
    val hips = arrayOfNulls<Node>(2)
    val knees = arrayOfNulls<Node>(2)
    val shoulders = arrayOfNulls<Node>(2)
    val ankles = arrayOfNulls<Node>(2)
    private val rotation = Rotation(0f,0f,0f)
    private val position = Position(0f,0f,0f)

    private fun bend(node: Node?, degrees: Double) {
        rotation.x = degrees.toFloat()
        node?.rotation = rotation
    }

    fun draw(m: RunnerMotion) {
        rotation.y = 0f
        var height = 0.0
        for (i in 0..1) {
            val phase = m.stride + i*PI
            val thigh = (9+29*sin(phase))*m.effort
            val knee = -(10+54*max(0.0,cos(phase)))*m.effort
            bend(hips[i],thigh)
            bend(knees[i],knee)
            bend(ankles[i],-thigh-knee)
            bend(shoulders[i],(-18-32*sin(phase))*m.effort)
            height = max(height,0.42*cos(Math.toRadians(thigh))+0.42*cos(Math.toRadians(thigh+knee)))
        }
        rotation.x = 0f
        rotation.y = Math.toDegrees(m.yaw).toFloat()
        root?.rotation = rotation
        position.x = m.x.toFloat()
        position.y = (height+0.055).toFloat()
        position.z = m.z.toFloat()
        root?.position = position
        if (root?.isVisible == false) root?.isVisible = true
    }
}

@Composable
private fun NodeScope.part(mat: MaterialInstance,r:Float,h:Float,y:Float,z:Float=0f,tilt:Float=0f) {
    CapsuleNode(radius=r,height=h,capStacks=4,sideSlices=12,materialInstance=mat,
        position=Position(0f,y,z),rotation=Rotation(tilt,0f,0f))
}

@Composable
internal fun NodeScope.Figure(rig:RunnerRig, mat:MaterialInstance) {
    Node(isVisible=false,apply={ rig.root=this }) {
        part(mat,.175f,.28f,.245f,-.035f,-8f)
        part(mat,.115f,.055f,.69f,-.092f)
        part(mat,.063f,.06f,.54f,-.075f)
        for (i in 0..1) {
            val side = if (i==0) -1 else 1
            Node(position=Position(side*.09f,0f,0f),apply={ rig.hips[i]=this }) {
                part(mat,.078f,.32f,-.21f)
                Node(position=Position(0f,-.42f,0f),apply={ rig.knees[i]=this }) {
                    part(mat,.054f,.34f,-.21f)
                    Node(position=Position(0f,-.42f,0f),apply={ rig.ankles[i]=this }) {
                        part(mat,.055f,.14f,0f,-.06f,90f)
                    }
                }
            }
            Node(position=Position(side*.19f,.41f,-.066f),apply={ rig.shoulders[i]=this }) {
                part(mat,.058f,.23f,-.145f)
                Node(position=Position(0f,-.29f,0f),rotation=Rotation(68f,0f,0f)) {
                    part(mat,.046f,.21f,-.14f)
                    part(mat,.052f,.025f,-.29f)
                }
            }
        }
    }
}
