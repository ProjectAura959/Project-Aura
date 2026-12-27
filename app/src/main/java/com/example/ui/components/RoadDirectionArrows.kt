package com.example.ui.components

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import com.example.model.ManeuverType
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * Draws a softly illuminated directional triangle painted flat onto the 3D road plane.
 * The triangle smoothly rotates to match [maneuver] (straight, turns, U-turn, roundabout, arrive).
 * Coordinates inside this helper use (fwd, right) normalized to [scaleMeters], where
 * +fwd follows the unit road tangent (ux, uy) and +right follows (uy, -ux).
 */
internal fun DrawScope.drawGlowingRoadArrow(
    cx: Double,
    cy: Double,
    ux: Double,
    uy: Double,
    maneuver: ManeuverType,
    scaleMeters: Double,
    color: Color,
    alpha: Float,
    coreStrokePx: Float,
    project: (rx: Double, ry: Double) -> Pair<Offset, Boolean>,
    scratchTriangle: Path = Path(),
    scratchRing: Path = Path()
) {
    if (alpha <= 0.02f) return
    val nx = uy
    val ny = -ux

    fun pt(fwd: Double, right: Double): Offset? {
        val rx = cx + ux * (fwd * scaleMeters) + nx * (right * scaleMeters)
        val ry = cy + uy * (fwd * scaleMeters) + ny * (right * scaleMeters)
        val (offset, visible) = project(rx, ry)
        return if (visible) offset else null
    }

    // Angle in radians clockwise from straight ahead (+fwd): negative = left, positive = right
    val rotRad = when (maneuver) {
        ManeuverType.DEPART, ManeuverType.STRAIGHT -> 0.0
        ManeuverType.SLIGHT_LEFT -> Math.toRadians(-40.0)
        ManeuverType.SLIGHT_RIGHT -> Math.toRadians(40.0)
        ManeuverType.TURN_LEFT -> Math.toRadians(-90.0)
        ManeuverType.TURN_RIGHT -> Math.toRadians(90.0)
        ManeuverType.SHARP_LEFT -> Math.toRadians(-132.0)
        ManeuverType.SHARP_RIGHT -> Math.toRadians(132.0)
        ManeuverType.UTURN -> Math.toRadians(180.0)
        ManeuverType.ROUNDABOUT -> 0.0
        ManeuverType.ARRIVE -> 0.0
    }
    val cosA = cos(rotRad)
    val sinA = sin(rotRad)

    fun rotPt(localF: Double, localR: Double): Offset? {
        val f = localF * cosA - localR * sinA
        val r = localF * sinA + localR * cosA
        return pt(f, r)
    }

    // Clean elongated directional triangle pointing unmistakably along +localF in 3D perspective
    val tip = rotPt(1.32, 0.0) ?: return
    val left = rotPt(-0.62, -0.64) ?: return
    val right = rotPt(-0.62, 0.64) ?: return

    scratchTriangle.reset()
    scratchTriangle.moveTo(tip.x, tip.y)
    scratchTriangle.lineTo(right.x, right.y)
    scratchTriangle.lineTo(left.x, left.y)
    scratchTriangle.close()
    val triangle = scratchTriangle

    val w = coreStrokePx.coerceAtLeast(1f)

    // Optional subtle ring cue on roundabouts while preserving the crisp triangle shape
    if (maneuver == ManeuverType.ROUNDABOUT) {
        scratchRing.reset()
        val steps = 16
        val radius = 1.05
        var ok = true
        for (s in 0..steps) {
            val ang = (s.toDouble() / steps) * (PI * 2.0)
            val rp = pt(cos(ang) * radius, sin(ang) * radius)
            if (rp == null) {
                ok = false
                break
            }
            if (s == 0) scratchRing.moveTo(rp.x, rp.y) else scratchRing.lineTo(rp.x, rp.y)
        }
        if (ok) {
            drawPath(
                path = scratchRing,
                color = color.copy(alpha = (0.14f * alpha).coerceIn(0f, 1f)),
                style = Stroke(width = w * 2.2f, cap = StrokeCap.Round, join = StrokeJoin.Round)
            )
            drawPath(
                path = scratchRing,
                color = color.copy(alpha = (0.42f * alpha).coerceIn(0f, 1f)),
                style = Stroke(width = w * 0.7f, cap = StrokeCap.Round, join = StrokeJoin.Round)
            )
        }
    }

    // Delicate multi-pass outer glow
    drawPath(
        path = triangle,
        color = color.copy(alpha = (0.14f * alpha).coerceIn(0f, 1f)),
        style = Stroke(width = w * 3.0f, cap = StrokeCap.Round, join = StrokeJoin.Round)
    )
    drawPath(
        path = triangle,
        color = color.copy(alpha = (0.28f * alpha).coerceIn(0f, 1f)),
        style = Stroke(width = w * 1.7f, cap = StrokeCap.Round, join = StrokeJoin.Round)
    )
    // Soft translucent triangle fill
    drawPath(
        path = triangle,
        color = color.copy(alpha = (0.36f * alpha).coerceIn(0f, 1f))
    )
    // Crisp luminous triangle outline
    drawPath(
        path = triangle,
        color = color.copy(alpha = (0.94f * alpha).coerceIn(0f, 1f)),
        style = Stroke(width = w, cap = StrokeCap.Round, join = StrokeJoin.Round)
    )

    // Arrival accent dot centered cleanly inside the triangle
    if (maneuver == ManeuverType.ARRIVE) {
        val centerDot = pt(-0.08, 0.0)
        if (centerDot != null) {
            drawCircle(
                color = color.copy(alpha = (0.92f * alpha).coerceIn(0f, 1f)),
                radius = (w * 1.5f).coerceAtLeast(3f),
                center = centerDot
            )
        }
    }
}
