package com.example.ui.components

import android.graphics.Paint
import android.graphics.Typeface
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.core.content.res.ResourcesCompat
import com.example.R
import com.example.model.AuraUiState
import com.example.model.GeoAssets
import com.example.model.GeoPoint
import com.example.model.ManeuverType
import com.example.model.RoadClass
import com.example.ui.theme.AppColorTheme
import com.example.ui.theme.AuraVoidBlack
import com.example.ui.theme.LocalAuraPalette
import com.example.util.GeoUtils
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin

private const val METERS_PER_DEG_LAT = 111_320.0

private data class ProjectedHudPt(
    val offset: Offset,
    val invDistScale: Float,
    val visible: Boolean
)

private data class RouteLockResult(
    val lat: Double,
    val lon: Double,
    val headingDeg: Float,
    val closestSegIdx: Int
)

private class RouteRibbonBuffers {
    var xs = DoubleArray(256)
    var ys = DoubleArray(256)
    var snx = DoubleArray(256)
    var sny = DoubleArray(256)
    var dlx = DoubleArray(256)
    var dly = DoubleArray(256)
    var drx = DoubleArray(256)
    var dry = DoubleArray(256)
    var clx = DoubleArray(256)
    var cly = DoubleArray(256)
    var crx = DoubleArray(256)
    var cry = DoubleArray(256)

    // Scratch arrays for Sutherland-Hodgman near-plane clipping of convex quads (max 5 output vertices)
    val inX = DoubleArray(4)
    val inY = DoubleArray(4)
    val outX = DoubleArray(6)
    val outY = DoubleArray(6)

    // Scratch segment clip buffer: [x1, y1, x2, y2]
    val clipBuf = DoubleArray(4)

    // Reusable paths to avoid per-frame allocations
    val deckPath = Path()
    val carpetPath = Path()
    val leftRailPath = Path()
    val rightRailPath = Path()
    val centerPath = Path()
    val borderPath = Path()
    val trackPath = Path()
    val altRoutePath = Path()
    val scratchPath = Path()
    val arrowTriPath = Path()
    val arrowRingPath = Path()
    val offlinePaths = Array(3) { Path() }
    val liveRoadPaths = Array(5) { Path() }

    fun ensureCapacity(n: Int) {
        if (n <= xs.size) return
        val newCap = max(n, xs.size * 2)
        xs = DoubleArray(newCap)
        ys = DoubleArray(newCap)
        snx = DoubleArray(newCap)
        sny = DoubleArray(newCap)
        dlx = DoubleArray(newCap)
        dly = DoubleArray(newCap)
        drx = DoubleArray(newCap)
        dry = DoubleArray(newCap)
        clx = DoubleArray(newCap)
        cly = DoubleArray(newCap)
        crx = DoubleArray(newCap)
        cry = DoubleArray(newCap)
    }
}

@Composable
fun CarNavCanvas(
    state: AuraUiState,
    assets: GeoAssets,
    mapContentDescription: String,
    onPanMap: (deltaLat: Double, deltaLon: Double) -> Unit,
    onPinchZoom: (factor: Float) -> Unit,
    modifier: Modifier = Modifier,
    onUserTap: () -> Unit = {}
) {
    val context = LocalContext.current
    val pal = LocalAuraPalette.current
    val buffers = remember { RouteRibbonBuffers() }

    val monoTypeface = remember(context) {
        ResourcesCompat.getFont(context, R.font.jetbrains_mono) ?: Typeface.MONOSPACE
    }
    val ringTextPaint = remember(monoTypeface, pal.textMuted) {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = pal.textMuted.toArgb()
            typeface = monoTypeface
            textSize = 24f
        }
    }
    val hudLabelPaint = remember(monoTypeface) {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = monoTypeface
            textAlign = Paint.Align.CENTER
            isFakeBoldText = true
        }
    }
    val hudValuePaint = remember(monoTypeface) {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = monoTypeface
            textAlign = Paint.Align.CENTER
        }
    }

    val dashedAltEffect = remember { PathEffect.dashPathEffect(floatArrayOf(14f, 10f)) }
    val dashedCenterEffect = remember { PathEffect.dashPathEffect(floatArrayOf(22f, 20f)) }
    val dashedFallbackEffect = remember { PathEffect.dashPathEffect(floatArrayOf(18f, 12f)) }
    val dashedDirectEffect = remember { PathEffect.dashPathEffect(floatArrayOf(16f, 10f)) }

    // Smooth blend between 2D top-down map (0f) and true inside-vehicle Windshield AR-HUD (1f)
    val tilt by animateFloatAsState(
        targetValue = if (state.car3dMode) 1f else 0f,
        animationSpec = tween(durationMillis = 520, easing = FastOutSlowInEasing),
        label = "windshield_hud_tilt"
    )

    val infiniteTransition = rememberInfiniteTransition(label = "hud_anim")
    val pulse by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1900, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "pulse_ring"
    )
    val flowOffset by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 3800, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "route_flow"
    )

    // Continuous segment-projected route lock + exact arc-length look-ahead (zero vertex snapping!)
    val routeLock = remember(
        state.headingUp,
        state.followCar,
        state.isNaviActive,
        state.gnss.bearingDeg,
        state.mapCenterLat,
        state.mapCenterLon,
        state.drivingRoute,
        state.activeRoute,
        state.destinationPoint
    ) {
        computeContinuousRouteLock(state)
    }

    // Smooth shortest-angle heading rotation while driving so turns glide smoothly instead of jerking
    val headingAnim = remember { Animatable(routeLock.headingDeg) }
    LaunchedEffect(routeLock.headingDeg, state.headingUp, state.followCar) {
        val target = routeLock.headingDeg
        if (!state.headingUp || !state.followCar) {
            headingAnim.snapTo(target)
        } else {
            val current = headingAnim.value
            val diff = ((target - current + 540f) % 360f) - 180f
            if (abs(diff) > 100f) {
                headingAnim.snapTo(target)
            } else if (abs(diff) > 0.25f) {
                headingAnim.animateTo(
                    targetValue = current + diff,
                    animationSpec = tween(durationMillis = 280, easing = FastOutSlowInEasing)
                )
            }
        }
    }

    val centerLatLock = routeLock.lat
    val centerLonLock = routeLock.lon
    val effectiveHeadingDeg = headingAnim.value

    val currentRangeM by rememberUpdatedState(state.carMapHalfRangeM)
    val currentCenterLat by rememberUpdatedState(centerLatLock)
    val currentHeadingUp by rememberUpdatedState(state.headingUp)
    val currentBearing by rememberUpdatedState(effectiveHeadingDeg)
    val currentOnUserTap by rememberUpdatedState(onUserTap)

    Canvas(
        modifier = modifier
            .fillMaxSize()
            .semantics { contentDescription = mapContentDescription }
            .pointerInput(Unit) {
                detectTapGestures { currentOnUserTap() }
            }
            .pointerInput(Unit) {
                detectTransformGestures { _, pan, zoom, _ ->
                    if (zoom != 1f) {
                        onPinchZoom(1f / zoom)
                    }
                    if (pan.x != 0f || pan.y != 0f) {
                        val minDim = min(size.width, size.height).coerceAtLeast(1)
                        val metersPerPx = (currentRangeM * 2f) / minDim
                        val rotDeg = if (currentHeadingUp) currentBearing.toDouble() else 0.0
                        val rad = Math.toRadians(rotDeg)
                        val sx = -pan.x.toDouble() * metersPerPx
                        val sy = pan.y.toDouble() * metersPerPx
                        val eastM = sx * cos(rad) - sy * sin(rad)
                        val northM = sx * sin(rad) + sy * cos(rad)
                        val cosLat = cos(Math.toRadians(currentCenterLat)).coerceAtLeast(0.15)
                        onPanMap(
                            northM / METERS_PER_DEG_LAT,
                            eastM / (METERS_PER_DEG_LAT * cosLat)
                        )
                    }
                }
            }
    ) {
        val w = size.width
        val h = size.height
        val minDim = min(w, h)
        val halfRangeM = state.carMapHalfRangeM.coerceIn(320f, 350_000f)
        val pxPerMeter2D = (minDim * 0.5f) / halfRangeM

        // Inside-vehicle Windshield AR-HUD camera (exact isotropic pinhole lens + live accelerometer horizon tilt)
        val anchorX = w * 0.5f
        val anchorY2D = if (state.followCar && state.headingUp) h * 0.62f else h * 0.52f
        val tiltActive = state.horizonTiltEnabled && state.compass.hasHorizonSensor && tilt > 0.05f
        val activeRollDeg = if (tiltActive) state.compass.horizonRollDeg.coerceIn(-25f, 25f) else 0f
        val activePitchDeg = if (tiltActive) state.compass.horizonPitchDeg.coerceIn(-22f, 22f) else 0f
        val baseHorizonY = h * 0.43f
        val pitchShiftPx = (activePitchDeg / 22f) * (h * 0.12f) * tilt
        val horizonY = (baseHorizonY + pitchShiftPx).coerceIn(h * 0.28f, h * 0.56f)
        val carArrowY3D = h * 0.72f
        val fPx = minDim * 0.88f

        val camHeightM = if (halfRangeM <= 1800f) {
            2.4
        } else {
            (2.4 + ((halfRangeM - 1800.0) / 1400.0).pow(0.85) * 4.5)
                .coerceAtMost(halfRangeM * 0.14)
        }
        val ryArrow = (camHeightM * fPx / (carArrowY3D - horizonY).coerceAtLeast(80f)).coerceAtLeast(2.2)
        val ryBottom = (camHeightM * fPx / (h - horizonY).coerceAtLeast(120f)).coerceAtLeast(1.0)
        val nearClipM = (ryBottom * 0.92).coerceAtLeast(0.85)
        val clipY = nearClipM + 0.01

        val centerLat = centerLatLock
        val centerLon = centerLonLock
        val cosLat = cos(Math.toRadians(centerLat)).coerceAtLeast(0.15)
        val metersPerDegLon = METERS_PER_DEG_LAT * cosLat
        val mapRad = Math.toRadians(effectiveHeadingDeg.toDouble())
        val cosR = cos(mapRad)
        val sinR = sin(mapRad)
        val screenPad = max(w, h) * 1.4f

        fun toLocalX(lat: Double, lon: Double): Double {
            val northM = (lat - centerLat) * METERS_PER_DEG_LAT
            val eastM = (lon - centerLon) * metersPerDegLon
            return eastM * cosR - northM * sinR
        }

        fun toLocalY(lat: Double, lon: Double): Double {
            val northM = (lat - centerLat) * METERS_PER_DEG_LAT
            val eastM = (lon - centerLon) * metersPerDegLon
            return eastM * sinR + northM * cosR + ryArrow
        }

        fun projectX(rx: Double, ry: Double): Float {
            val x2d = anchorX + (rx * pxPerMeter2D).toFloat()
            val safeRy = ry.coerceAtLeast(nearClipM)
            val x3d = anchorX + rx.toFloat() * (fPx / safeRy).toFloat()
            return x2d + (x3d - x2d) * tilt
        }

        fun projectY(ry: Double, wzMeters: Double = 0.0): Float {
            val y2d = anchorY2D - ((ry - ryArrow) * pxPerMeter2D).toFloat()
            val safeRy = ry.coerceAtLeast(nearClipM)
            val y3d = horizonY + (camHeightM - wzMeters).toFloat() * (fPx / safeRy).toFloat()
            return y2d + (y3d - y2d) * tilt
        }

        fun projectLocal(rx: Double, ry: Double, wzMeters: Double = 0.0): ProjectedHudPt {
            val ryWorld = ry - ryArrow
            val x2d = anchorX + (rx * pxPerMeter2D).toFloat()
            val y2d = anchorY2D - (ryWorld * pxPerMeter2D).toFloat()
            if (tilt > 0.05f && ry < nearClipM - 1e-3) {
                return ProjectedHudPt(Offset(x2d, y2d), 1f, false)
            }
            val safeRy = ry.coerceAtLeast(nearClipM)
            val invZ = (fPx / safeRy).toFloat()
            val x3d = anchorX + rx.toFloat() * invZ
            val y3d = horizonY + (camHeightM - wzMeters).toFloat() * invZ
            val finalX = x2d + (x3d - x2d) * tilt
            val finalY = y2d + (y3d - y2d) * tilt
            val scaleRef = (ryArrow / safeRy).toFloat().coerceIn(0.28f, 1.85f)
            return ProjectedHudPt(Offset(finalX, finalY), 1f + (scaleRef - 1f) * tilt, true)
        }

        fun toScreen(lat: Double, lon: Double, wzMeters: Double = 0.0): ProjectedHudPt {
            val northM = (lat - centerLat) * METERS_PER_DEG_LAT
            val eastM = (lon - centerLon) * metersPerDegLon
            return projectLocal(eastM * cosR - northM * sinR, eastM * sinR + northM * cosR + ryArrow, wzMeters)
        }

        // Exact near-plane clipping helper reusing buffers.clipBuf (zero allocations)
        fun clipSegment(ax: Double, ay: Double, bx: Double, by: Double): Boolean {
            if (tilt <= 0.05f) {
                buffers.clipBuf[0] = ax; buffers.clipBuf[1] = ay
                buffers.clipBuf[2] = bx; buffers.clipBuf[3] = by
                return true
            }
            if (ay <= clipY && by <= clipY) return false
            var x1 = ax; var y1 = ay; var x2 = bx; var y2 = by
            if (y1 < clipY && y2 > clipY) {
                val t = (clipY - y1) / (y2 - y1)
                x1 += (x2 - x1) * t
                y1 = clipY
            } else if (y2 < clipY && y1 > clipY) {
                val t = (clipY - y1) / (y2 - y1)
                x2 = x1 + (x2 - x1) * t
                y2 = clipY
            }
            buffers.clipBuf[0] = x1; buffers.clipBuf[1] = y1
            buffers.clipBuf[2] = x2; buffers.clipBuf[3] = y2
            return true
        }

        // Fast viewport bounding-box overlap test so long segments crossing the screen are NEVER dropped
        fun segIntersectsViewport(p1x: Float, p1y: Float, p2x: Float, p2y: Float): Boolean {
            val minX = min(p1x, p2x)
            val maxX = max(p1x, p2x)
            if (maxX < -screenPad || minX > w + screenPad) return false
            val minY = min(p1y, p2y)
            val maxY = max(p1y, p2y)
            return maxY >= -screenPad && minY <= h + screenPad
        }

        fun appendLocalArraysToPath(
            path: Path,
            xs: DoubleArray,
            ys: DoubleArray,
            count: Int,
            wzMeters: Double = 0.0
        ) {
            if (count < 2) return
            var penDown = false
            for (i in 1 until count) {
                val ax = xs[i - 1]; val ay = ys[i - 1]
                val bx = xs[i]; val by = ys[i]
                if (!clipSegment(ax, ay, bx, by)) {
                    penDown = false
                    continue
                }
                if (tilt > 0.05f && ay < clipY) penDown = false
                val cx1 = buffers.clipBuf[0]; val cy1 = buffers.clipBuf[1]
                val cx2 = buffers.clipBuf[2]; val cy2 = buffers.clipBuf[3]
                val sx1 = projectX(cx1, cy1); val sy1 = projectY(cy1, wzMeters)
                val sx2 = projectX(cx2, cy2); val sy2 = projectY(cy2, wzMeters)
                if (segIntersectsViewport(sx1, sy1, sx2, sy2)) {
                    if (!penDown) {
                        path.moveTo(sx1, sy1)
                        penDown = true
                    }
                    path.lineTo(sx2, sy2)
                } else {
                    penDown = false
                }
            }
        }

        fun appendGeoPairsToPath(
            path: Path,
            coords: List<Pair<Double, Double>>,
            wzMeters: Double = 0.0
        ) {
            val sizePts = coords.size
            if (sizePts < 2) return
            var penDown = false
            var prev = coords[0]
            var prevLat = prev.first
            var prevLon = prev.second
            var prevN = (prevLat - centerLat) * METERS_PER_DEG_LAT
            var prevE = (prevLon - centerLon) * metersPerDegLon
            var prevX = prevE * cosR - prevN * sinR
            var prevY = prevE * sinR + prevN * cosR + ryArrow

            for (i in 1 until sizePts) {
                val curr = coords[i]
                val curN = (curr.first - centerLat) * METERS_PER_DEG_LAT
                val curE = (curr.second - centerLon) * metersPerDegLon
                val curX = curE * cosR - curN * sinR
                val curY = curE * sinR + curN * cosR + ryArrow

                if (!clipSegment(prevX, prevY, curX, curY)) {
                    penDown = false
                } else {
                    if (tilt > 0.05f && prevY < clipY) penDown = false
                    val cx1 = buffers.clipBuf[0]; val cy1 = buffers.clipBuf[1]
                    val cx2 = buffers.clipBuf[2]; val cy2 = buffers.clipBuf[3]
                    val sx1 = projectX(cx1, cy1); val sy1 = projectY(cy1, wzMeters)
                    val sx2 = projectX(cx2, cy2); val sy2 = projectY(cy2, wzMeters)
                    if (segIntersectsViewport(sx1, sy1, sx2, sy2)) {
                        if (!penDown) {
                            path.moveTo(sx1, sy1)
                            penDown = true
                        }
                        path.lineTo(sx2, sy2)
                    } else {
                        penDown = false
                    }
                }
                prevX = curX
                prevY = curY
            }
        }

        fun appendGeoPointsToPath(
            path: Path,
            coords: List<GeoPoint>,
            wzMeters: Double = 0.0
        ) {
            val sizePts = coords.size
            if (sizePts < 2) return
            var penDown = false
            val first = coords[0]
            var prevN = (first.lat - centerLat) * METERS_PER_DEG_LAT
            var prevE = (first.lon - centerLon) * metersPerDegLon
            var prevX = prevE * cosR - prevN * sinR
            var prevY = prevE * sinR + prevN * cosR + ryArrow

            for (i in 1 until sizePts) {
                val curr = coords[i]
                val curN = (curr.lat - centerLat) * METERS_PER_DEG_LAT
                val curE = (curr.lon - centerLon) * metersPerDegLon
                val curX = curE * cosR - curN * sinR
                val curY = curE * sinR + curN * cosR + ryArrow

                if (!clipSegment(prevX, prevY, curX, curY)) {
                    penDown = false
                } else {
                    if (tilt > 0.05f && prevY < clipY) penDown = false
                    val cx1 = buffers.clipBuf[0]; val cy1 = buffers.clipBuf[1]
                    val cx2 = buffers.clipBuf[2]; val cy2 = buffers.clipBuf[3]
                    val sx1 = projectX(cx1, cy1); val sy1 = projectY(cy1, wzMeters)
                    val sx2 = projectX(cx2, cy2); val sy2 = projectY(cy2, wzMeters)
                    if (segIntersectsViewport(sx1, sy1, sx2, sy2)) {
                        if (!penDown) {
                            path.moveTo(sx1, sy1)
                            penDown = true
                        }
                        path.lineTo(sx2, sy2)
                    } else {
                        penDown = false
                    }
                }
                prevX = curX
                prevY = curY
            }
        }

        // Exact Sutherland-Hodgman clip of a convex ground quad against y >= clipY (zero skew on curves!)
        fun appendClippedGroundQuad(
            path: Path,
            x0: Double, y0: Double,
            x1: Double, y1: Double,
            x2: Double, y2: Double,
            x3: Double, y3: Double,
            wzMeters: Double = 0.0
        ) {
            if (tilt <= 0.05f) {
                path.moveTo(projectX(x0, y0), projectY(y0, wzMeters))
                path.lineTo(projectX(x1, y1), projectY(y1, wzMeters))
                path.lineTo(projectX(x2, y2), projectY(y2, wzMeters))
                path.lineTo(projectX(x3, y3), projectY(y3, wzMeters))
                path.close()
                return
            }
            if (y0 < clipY && y1 < clipY && y2 < clipY && y3 < clipY) return

            val inX = buffers.inX
            val inY = buffers.inY
            val outX = buffers.outX
            val outY = buffers.outY
            inX[0] = x0; inY[0] = y0
            inX[1] = x1; inY[1] = y1
            inX[2] = x2; inY[2] = y2
            inX[3] = x3; inY[3] = y3

            var outCount = 0
            var sx = inX[3]
            var sy = inY[3]
            var sIn = sy >= clipY
            for (i in 0 until 4) {
                val ex = inX[i]
                val ey = inY[i]
                val eIn = ey >= clipY
                if (eIn) {
                    if (!sIn) {
                        val t = (clipY - sy) / (ey - sy)
                        outX[outCount] = sx + (ex - sx) * t
                        outY[outCount] = clipY
                        outCount++
                    }
                    outX[outCount] = ex
                    outY[outCount] = ey
                    outCount++
                } else if (sIn) {
                    val t = (clipY - sy) / (ey - sy)
                    outX[outCount] = sx + (ex - sx) * t
                    outY[outCount] = clipY
                    outCount++
                }
                sx = ex; sy = ey; sIn = eIn
            }
            if (outCount < 3) return

            var anyInX = false
            var minPx = Float.MAX_VALUE
            var maxPx = -Float.MAX_VALUE
            var minPy = Float.MAX_VALUE
            var maxPy = -Float.MAX_VALUE
            for (i in 0 until outCount) {
                val px = projectX(outX[i], outY[i])
                val py = projectY(outY[i], wzMeters)
                if (px in -w..(w * 2f)) anyInX = true
                if (px < minPx) minPx = px
                if (px > maxPx) maxPx = px
                if (py < minPy) minPy = py
                if (py > maxPy) maxPy = py
                outX[i] = px.toDouble()
                outY[i] = py.toDouble()
            }
            if (!anyInX && (maxPx < -screenPad || minPx > w + screenPad)) return
            if (maxPy < -screenPad || minPy > h + screenPad) return

            path.moveTo(outX[0].toFloat(), outY[0].toFloat())
            for (i in 1 until outCount) {
                path.lineTo(outX[i].toFloat(), outY[i].toFloat())
            }
            path.close()
        }

        // Unrotated solid black base so tilted horizon corners never expose gaps
        drawRect(color = AuraVoidBlack)

        // Rotate the 3D world, sky gradient, road plane, and artificial horizon by accelerometer roll
        rotate(degrees = -activeRollDeg * tilt, pivot = Offset(anchorX, horizonY)) {
        if (tilt > 0.02f) {
            drawRect(
                brush = Brush.verticalGradient(
                    colorStops = arrayOf(
                        0.0f to AuraVoidBlack,
                        0.34f to pal.obsidian.copy(alpha = 0.85f * tilt),
                        0.43f to pal.dim.copy(alpha = 0.32f * tilt),
                        0.56f to pal.obsidian.copy(alpha = 0.40f * tilt),
                        1.0f to AuraVoidBlack
                    ),
                    startY = horizonY - h * 0.43f,
                    endY = horizonY + h * 0.57f
                ),
                topLeft = Offset(-w * 0.4f, -h * 0.4f),
                size = Size(w * 1.8f, h * 1.8f)
            )
        }

        val hasActive3dRoute = state.isNaviActive &&
            (state.drivingRoute?.geometry?.size ?: state.activeRoute.size) > 1 &&
            state.drivingRoute?.isOfflineFallback != true

        // Road-scale foreground perspective grid & ego road corridor in Windshield HUD mode
        // In landscape, widen half-width to cover the full bottom screen edge just like in portrait
        val bottomHalfSpanM = (w * 0.5 * camHeightM) / (h - horizonY).coerceAtLeast(120f)
        val edgeToEdgeHalfW = bottomHalfSpanM * 1.08
        if (tilt > 0.15f) {
            val laneScale = (camHeightM / 2.4).coerceAtLeast(1.0)
            val laneHalfW = max(1.38 * laneScale, edgeToEdgeHalfW)
            val farRoadM = 360.0 * laneScale

            if (!hasActive3dRoute) {
                val roadLNear = projectLocal(-laneHalfW * 1.45, clipY)
                val roadRNear = projectLocal(laneHalfW * 1.45, clipY)
                val roadLFar = projectLocal(-laneHalfW * 1.45, farRoadM)
                val roadRFar = projectLocal(laneHalfW * 1.45, farRoadM)
                if (roadLNear.visible && roadRNear.visible && roadLFar.visible && roadRFar.visible) {
                    val deck = buffers.scratchPath
                    deck.reset()
                    deck.moveTo(roadLNear.offset.x, roadLNear.offset.y)
                    deck.lineTo(roadRNear.offset.x, roadRNear.offset.y)
                    deck.lineTo(roadRFar.offset.x, roadRFar.offset.y)
                    deck.lineTo(roadLFar.offset.x, roadLFar.offset.y)
                    deck.close()
                    drawPath(
                        path = deck,
                        brush = Brush.verticalGradient(
                            colorStops = arrayOf(
                                0.0f to pal.dim.copy(alpha = 0.08f * tilt),
                                0.35f to pal.obsidian.copy(alpha = 0.55f * tilt),
                                1.0f to pal.obsidian.copy(alpha = 0.85f * tilt)
                            ),
                            startY = horizonY,
                            endY = h
                        )
                    )
                }
            }

            val rails = if (hasActive3dRoute) {
                doubleArrayOf(-2.8, -1.0, 1.0, 2.8)
            } else {
                doubleArrayOf(-2.8, -1.45, -1.0, 1.0, 1.45, 2.8)
            }
            for (mult in rails) {
                val lx = laneHalfW * mult
                val isCenterLane = mult == -1.0 || mult == 1.0
                val isShoulder = mult == -1.45 || mult == 1.45
                val pNear = projectLocal(lx, clipY)
                val pFar = projectLocal(lx, farRoadM)
                if (pNear.visible && pFar.visible) {
                    val lineAlpha = when {
                        hasActive3dRoute && isCenterLane -> 0.20f
                        hasActive3dRoute -> 0.10f
                        isCenterLane -> 0.46f
                        isShoulder -> 0.26f
                        else -> 0.14f
                    }
                    val strokeW = when {
                        !hasActive3dRoute && isCenterLane -> 1.6.dp
                        !hasActive3dRoute && isShoulder -> 1.1.dp
                        isCenterLane -> 1.0.dp
                        else -> 0.8.dp
                    }
                    drawLine(
                        color = (if (!hasActive3dRoute && isCenterLane) pal.primary else pal.grid)
                            .copy(alpha = lineAlpha * tilt),
                        start = pNear.offset,
                        end = pFar.offset,
                        strokeWidth = strokeW.toPx()
                    )
                }
            }

            if (!hasActive3dRoute) {
                val cNear = projectLocal(0.0, clipY)
                val cFar = projectLocal(0.0, farRoadM * 0.65)
                if (cNear.visible && cFar.visible) {
                    drawLine(
                        color = pal.soft.copy(alpha = 0.36f * tilt),
                        start = cNear.offset,
                        end = cFar.offset,
                        strokeWidth = 1.6.dp.toPx(),
                        pathEffect = dashedCenterEffect
                    )
                }
            }

            ringTextPaint.textSize = 9.5f * density
            val baseMarks = doubleArrayOf(8.0, 16.0, 32.0, 65.0, 130.0, 260.0)
            for (mBase in baseMarks) {
                val distM = mBase * laneScale
                if (distM <= nearClipM * 1.1) continue
                val pL = projectLocal(-laneHalfW * 3.0, distM)
                val pR = projectLocal(laneHalfW * 3.0, distM)
                if (pL.visible && pR.visible && pL.offset.y in (horizonY + 4f)..(h - 140f)) {
                    drawLine(
                        color = pal.grid.copy(alpha = 0.22f * tilt),
                        start = pL.offset,
                        end = pR.offset,
                        strokeWidth = 0.9.dp.toPx()
                    )
                    drawContext.canvas.nativeCanvas.drawText(
                        GeoUtils.formatDistance(distM),
                        pR.offset.x.coerceAtMost(w - 54.dp.toPx()) + 6.dp.toPx(),
                        pR.offset.y - 2.dp.toPx(),
                        ringTextPaint
                    )
                }
            }
        } else {
            val gridStep = pickNiceRingStep(halfRangeM)
            ringTextPaint.textSize = 9.5f * density
            val ringPath = buffers.scratchPath
            for (i in 1..4) {
                val distM = (gridStep * i).toDouble()
                ringPath.reset()
                var started = false
                for (s in 0..36) {
                    val ang = (s.toDouble() / 36) * Math.PI * 2.0
                    val p = projectLocal(cos(ang) * distM, sin(ang) * distM + ryArrow)
                    if (!p.visible) { started = false; continue }
                    if (!started) { ringPath.moveTo(p.offset.x, p.offset.y); started = true }
                    else { ringPath.lineTo(p.offset.x, p.offset.y) }
                }
                drawPath(
                    path = ringPath,
                    color = pal.grid.copy(alpha = (0.18f - i * 0.025f).coerceAtLeast(0.06f)),
                    style = Stroke(width = 0.9.dp.toPx())
                )
                val lp = projectLocal(0.0, distM + ryArrow)
                if (lp.visible && lp.offset.y in 80f..(h - 160f)) {
                    drawContext.canvas.nativeCanvas.drawText(
                        GeoUtils.formatDistance(distM),
                        lp.offset.x + 6.dp.toPx(),
                        lp.offset.y - 3.dp.toPx(),
                        ringTextPaint
                    )
                }
            }
        }

        // Bundled country borders visible at wide zooms (batched into 1 draw call)
        if (halfRangeM >= 10_000f && assets.countries.isNotEmpty()) {
            val borderPath = buffers.borderPath
            borderPath.reset()
            val latPad = (halfRangeM * 3.5) / METERS_PER_DEG_LAT
            val lonPad = latPad / cosLat
            val minLat = centerLat - latPad
            val maxLat = centerLat + latPad
            val minLon = centerLon - lonPad
            val maxLon = centerLon + lonPad

            for (line in assets.countries) {
                if (line.size < 2) continue
                var penDown = false
                val first = line[0]
                var pLat = first.first.toDouble()
                var pLon = first.second.toDouble()
                var pN = (pLat - centerLat) * METERS_PER_DEG_LAT
                var pE = (pLon - centerLon) * metersPerDegLon
                var prevX = pE * cosR - pN * sinR
                var prevY = pE * sinR + pN * cosR + ryArrow

                for (i in 1 until line.size) {
                    val cur = line[i]
                    val cLat = cur.first.toDouble()
                    val cLon = cur.second.toDouble()
                    val cN = (cLat - centerLat) * METERS_PER_DEG_LAT
                    val cE = (cLon - centerLon) * metersPerDegLon
                    val curX = cE * cosR - cN * sinR
                    val curY = cE * sinR + cN * cosR + ryArrow

                    val segHits =
                        max(pLat, cLat) >= minLat && min(pLat, cLat) <= maxLat &&
                            max(pLon, cLon) >= minLon && min(pLon, cLon) <= maxLon
                    if (segHits && clipSegment(prevX, prevY, curX, curY)) {
                        if (tilt > 0.05f && prevY < clipY) penDown = false
                        val sx1 = projectX(buffers.clipBuf[0], buffers.clipBuf[1])
                        val sy1 = projectY(buffers.clipBuf[1])
                        val sx2 = projectX(buffers.clipBuf[2], buffers.clipBuf[3])
                        val sy2 = projectY(buffers.clipBuf[3])
                        if (segIntersectsViewport(sx1, sy1, sx2, sy2)) {
                            if (!penDown) {
                                borderPath.moveTo(sx1, sy1)
                                penDown = true
                            }
                            borderPath.lineTo(sx2, sy2)
                        } else {
                            penDown = false
                        }
                    } else {
                        penDown = false
                    }
                    pLat = cLat; pLon = cLon; prevX = curX; prevY = curY
                }
            }
            drawPath(
                path = borderPath,
                color = pal.primary.copy(alpha = 0.34f),
                style = Stroke(width = 1.2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
            )
        }

        // Shared lat/lon bbox for road culling
        val roadLatPad = (halfRangeM * 2.8) / METERS_PER_DEG_LAT
        val roadLonPad = roadLatPad / cosLat
        val rMinLat = centerLat - roadLatPad
        val rMaxLat = centerLat + roadLatPad
        val rMinLon = centerLon - roadLonPad
        val rMaxLon = centerLon + roadLonPad

        // Downloaded offline country major roads (batched into 3 draw calls)
        if (state.showRoads && state.offlineRoads.isNotEmpty() && halfRangeM <= 180_000f) {
            val offlinePaths = buffers.offlinePaths
            offlinePaths[0].reset()
            offlinePaths[1].reset()
            offlinePaths[2].reset()
            for (seg in state.offlineRoads) {
                val pts = seg.points
                if (pts.size < 2) continue
                if (seg.roadClass == RoadClass.PRIMARY && halfRangeM > 65_000f) continue
                val first = pts[0]
                val last = pts[pts.size - 1]
                val mid = pts[pts.size ushr 1]
                val maybeVisible =
                    (first.first in rMinLat..rMaxLat && first.second in rMinLon..rMaxLon) ||
                        (last.first in rMinLat..rMaxLat && last.second in rMinLon..rMaxLon) ||
                        (mid.first in rMinLat..rMaxLat && mid.second in rMinLon..rMaxLon)
                if (!maybeVisible) continue
                val bucket = when (seg.roadClass) {
                    RoadClass.MOTORWAY -> 0
                    RoadClass.PRIMARY -> 1
                    else -> 2
                }
                appendGeoPairsToPath(offlinePaths[bucket], pts)
            }
            drawPath(
                offlinePaths[2],
                color = pal.primary.copy(alpha = 0.30f),
                style = Stroke(width = 1.25.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
            )
            drawPath(
                offlinePaths[1],
                color = pal.primary.copy(alpha = 0.42f),
                style = Stroke(width = 1.65.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
            )
            drawPath(
                offlinePaths[0],
                color = pal.primary.copy(alpha = 0.56f),
                style = Stroke(width = 2.2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
            )
        }

        // Live OSM road network (batched into max 5 draw calls instead of hundreds!)
        if (state.showRoads && state.roadSegments.isNotEmpty() && halfRangeM <= 26_000f) {
            val livePaths = buffers.liveRoadPaths
            for (p in livePaths) p.reset()
            for (seg in state.roadSegments) {
                val rc = seg.roadClass
                if (rc == RoadClass.LOCAL && halfRangeM > 3_800f) continue
                if (rc == RoadClass.TERTIARY && halfRangeM > 9_000f) continue
                val pts = seg.points
                if (pts.size < 2) continue
                val first = pts[0]
                val last = pts[pts.size - 1]
                val mid = pts[pts.size ushr 1]
                val maybeVisible =
                    (first.first in rMinLat..rMaxLat && first.second in rMinLon..rMaxLon) ||
                        (last.first in rMinLat..rMaxLat && last.second in rMinLon..rMaxLon) ||
                        (mid.first in rMinLat..rMaxLat && mid.second in rMinLon..rMaxLon)
                if (!maybeVisible) continue
                appendGeoPairsToPath(livePaths[rc.ordinal], pts)
            }
            if (halfRangeM <= 3_800f) {
                drawPath(
                    livePaths[RoadClass.LOCAL.ordinal],
                    color = pal.primary.copy(alpha = 0.16f),
                    style = Stroke(width = 0.85.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
                )
            }
            if (halfRangeM <= 9_000f) {
                drawPath(
                    livePaths[RoadClass.TERTIARY.ordinal],
                    color = pal.soft.copy(alpha = 0.25f),
                    style = Stroke(width = 1.0.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
                )
            }
            drawPath(
                livePaths[RoadClass.SECONDARY.ordinal],
                color = pal.primary.copy(alpha = 0.39f),
                style = Stroke(width = 1.4.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
            )
            drawPath(
                livePaths[RoadClass.PRIMARY.ordinal],
                color = pal.primary.copy(alpha = 0.54f),
                style = Stroke(width = 1.9.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
            )
            drawPath(
                livePaths[RoadClass.MOTORWAY.ordinal],
                color = pal.primary.copy(alpha = 0.70f),
                style = Stroke(width = 2.5.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
            )
        }

        // Polish 10k+ cities + downloaded offline country cities (dots only — no names!)
        if (state.showCities && (assets.cities.isNotEmpty() || state.offlineCities.isNotEmpty()) && halfRangeM >= 5_000f) {
            val minPop = when {
                halfRangeM > 140_000f -> 80_000
                halfRangeM > 45_000f -> 25_000
                else -> 10_000
            }
            val bigR = 3.4.dp.toPx()
            val smallR = 2.2.dp.toPx()
            val smallCol = pal.primary.copy(alpha = 0.58f)
            for (city in assets.cities) {
                if (city.pop < minPop) continue
                val p = toScreen(city.lat, city.lon)
                if (!p.visible || p.offset.x !in -30f..(w + 30f) || p.offset.y !in -30f..(h + 30f)) continue
                val big = city.pop >= 250_000
                drawCircle(
                    color = if (big) pal.primary else smallCol,
                    radius = (if (big) bigR else smallR) * p.invDistScale.coerceIn(0.55f, 1.4f),
                    center = p.offset
                )
            }
            for (city in state.offlineCities) {
                if (city.pop < minPop) continue
                val p = toScreen(city.lat, city.lon)
                if (!p.visible || p.offset.x !in -30f..(w + 30f) || p.offset.y !in -30f..(h + 30f)) continue
                val big = city.pop >= 250_000
                drawCircle(
                    color = if (big) pal.primary else smallCol,
                    radius = (if (big) bigR else smallR) * p.invDistScale.coerceIn(0.55f, 1.4f),
                    center = p.offset
                )
            }
        }

        // Recorded track polyline
        if (state.currentTrack.size > 1) {
            buffers.trackPath.reset()
            appendGeoPointsToPath(buffers.trackPath, state.currentTrack)
            drawPath(
                path = buffers.trackPath,
                color = pal.primary.copy(alpha = 0.62f),
                style = Stroke(width = 2.6.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
            )
        }

        // Active driving route — seamless mitered 3D Windshield AR Lane Carpet + Animated Triangles
        if (state.isNaviActive) {
            if (state.alternativeRoutes.size > 1) {
                buffers.altRoutePath.reset()
                state.alternativeRoutes.forEachIndexed { idx, altRoute ->
                    if (idx == state.selectedRouteIndex || altRoute.geometry.size < 2) return@forEachIndexed
                    appendGeoPointsToPath(buffers.altRoutePath, altRoute.geometry)
                }
                drawPath(
                    path = buffers.altRoutePath,
                    color = pal.primary.copy(alpha = 0.28f),
                    style = Stroke(
                        width = 2.8.dp.toPx(),
                        cap = StrokeCap.Round,
                        join = StrokeJoin.Round,
                        pathEffect = dashedAltEffect
                    )
                )
            }

            val drivingRoute = state.drivingRoute
            val routePoints = drivingRoute?.geometry ?: state.activeRoute

            if (routePoints.size > 1) {
                val isFallback = drivingRoute?.isOfflineFallback == true

                if (!isFallback && tilt > 0.10f) {
                    val laneScale = (camHeightM / 2.4).coerceAtLeast(1.0)
                    val carpetHalfW = max(1.35 * laneScale, edgeToEdgeHalfW)
                        .coerceAtMost(halfRangeM * 0.045)
                    val shoulderHalfW = carpetHalfW * 1.42
                    val maxRibbonDistM = (halfRangeM * 2.4).coerceIn(1450.0, 22_000.0)
                    val backKeepM = (120.0 * laneScale).coerceAtLeast(90.0)

                    // Find closest segment to the vehicle (0, ryArrow) so we only build the visible route slice
                    var bestSeg = routeLock.closestSegIdx.coerceIn(1, routePoints.lastIndex)
                    var bestCarDist = Double.MAX_VALUE
                    val searchStart = (bestSeg - 12).coerceAtLeast(1)
                    val searchEnd = (bestSeg + 12).coerceAtMost(routePoints.lastIndex)
                    for (i in searchStart..searchEnd) {
                        val ax = toLocalX(routePoints[i - 1].lat, routePoints[i - 1].lon)
                        val ay = toLocalY(routePoints[i - 1].lat, routePoints[i - 1].lon)
                        val bx = toLocalX(routePoints[i].lat, routePoints[i].lon)
                        val by = toLocalY(routePoints[i].lat, routePoints[i].lon)
                        val dx = bx - ax; val dy = by - ay
                        val lenSq = dx * dx + dy * dy
                        val t = if (lenSq > 1e-4) {
                            (((0.0 - ax) * dx + (ryArrow - ay) * dy) / lenSq).coerceIn(0.0, 1.0)
                        } else 0.0
                        val d = hypot(ax + dx * t, ay + dy * t - ryArrow)
                        if (d < bestCarDist) {
                            bestCarDist = d
                            bestSeg = i
                        }
                    }

                    // If user panned far from locked segment, do a full route scan once
                    if (bestCarDist > 300.0) {
                        for (i in 1 until routePoints.size) {
                            val ax = toLocalX(routePoints[i - 1].lat, routePoints[i - 1].lon)
                            val ay = toLocalY(routePoints[i - 1].lat, routePoints[i - 1].lon)
                            val bx = toLocalX(routePoints[i].lat, routePoints[i].lon)
                            val by = toLocalY(routePoints[i].lat, routePoints[i].lon)
                            val dx = bx - ax; val dy = by - ay
                            val lenSq = dx * dx + dy * dy
                            val t = if (lenSq > 1e-4) {
                                (((0.0 - ax) * dx + (ryArrow - ay) * dy) / lenSq).coerceIn(0.0, 1.0)
                            } else 0.0
                            val d = hypot(ax + dx * t, ay + dy * t - ryArrow)
                            if (d < bestCarDist) {
                                bestCarDist = d
                                bestSeg = i
                            }
                        }
                    }

                    // Slice backwards ~120 m behind the car and forwards up to maxRibbonDistM
                    var sliceStart = bestSeg - 1
                    var backDist = 0.0
                    while (sliceStart > 0 && backDist < backKeepM) {
                        backDist += GeoUtils.haversineMeters(
                            routePoints[sliceStart - 1], routePoints[sliceStart]
                        )
                        sliceStart--
                    }
                    var sliceEnd = bestSeg
                    var fwdDist = 0.0
                    while (sliceEnd < routePoints.lastIndex && fwdDist < maxRibbonDistM) {
                        fwdDist += GeoUtils.haversineMeters(
                            routePoints[sliceEnd], routePoints[sliceEnd + 1]
                        )
                        sliceEnd++
                    }

                    // Deduplicate tiny sub-0.3m vertices into compact local meter arrays for clean miter normals
                    val rawCount = sliceEnd - sliceStart + 1
                    buffers.ensureCapacity(rawCount)
                    val xs = buffers.xs
                    val ys = buffers.ys
                    var n = 0
                    for (idx in sliceStart..sliceEnd) {
                        val pt = routePoints[idx]
                        val lx = toLocalX(pt.lat, pt.lon)
                        val ly = toLocalY(pt.lat, pt.lon)
                        if (n == 0 || hypot(lx - xs[n - 1], ly - ys[n - 1]) >= 0.35) {
                            xs[n] = lx
                            ys[n] = ly
                            n++
                        }
                    }

                    if (n >= 2) {
                        // Compute unit segment normals (pointing to the RIGHT of forward direction)
                        val snx = buffers.snx
                        val sny = buffers.sny
                        for (i in 0 until n - 1) {
                            val dx = xs[i + 1] - xs[i]
                            val dy = ys[i + 1] - ys[i]
                            val segLen = hypot(dx, dy).coerceAtLeast(1e-6)
                            snx[i] = dy / segLen
                            sny[i] = -dx / segLen
                        }

                        // Compute clamped miter normals at every vertex (seamless curves, zero gaps or X-overlaps!)
                        val dlx = buffers.dlx; val dly = buffers.dly
                        val drx = buffers.drx; val dry = buffers.dry
                        val clx = buffers.clx; val cly = buffers.cly
                        val crx = buffers.crx; val cry = buffers.cry

                        for (k in 0 until n) {
                            val mx: Double
                            val my: Double
                            val miterScale: Double
                            when (k) {
                                0 -> {
                                    mx = snx[0]; my = sny[0]; miterScale = 1.0
                                }
                                n - 1 -> {
                                    mx = snx[n - 2]; my = sny[n - 2]; miterScale = 1.0
                                }
                                else -> {
                                    val ax = snx[k - 1] + snx[k]
                                    val ay = sny[k - 1] + sny[k]
                                    val alen = hypot(ax, ay)
                                    if (alen < 1e-4) {
                                        mx = snx[k]; my = sny[k]; miterScale = 1.0
                                    } else {
                                        val ux = ax / alen
                                        val uy = ay / alen
                                        val dot = ux * snx[k] + uy * sny[k]
                                        mx = ux; my = uy
                                        miterScale = if (abs(dot) > 0.25) {
                                            (1.0 / dot).coerceIn(0.65, 2.2)
                                        } else {
                                            2.2
                                        }
                                    }
                                }
                            }
                            val cw = carpetHalfW * miterScale
                            val sw = shoulderHalfW * miterScale
                            clx[k] = xs[k] - mx * cw
                            cly[k] = ys[k] - my * cw
                            crx[k] = xs[k] + mx * cw
                            cry[k] = ys[k] + my * cw
                            dlx[k] = xs[k] - mx * sw
                            dly[k] = ys[k] - my * sw
                            drx[k] = xs[k] + mx * sw
                            dry[k] = ys[k] + my * sw
                        }

                        // Batch entire road deck into 1 Path and glowing carpet into 1 Path (exact ground wz = 0.0!)
                        val deckPath = buffers.deckPath
                        val carpetPath = buffers.carpetPath
                        deckPath.reset()
                        carpetPath.reset()

                        for (k in 0 until n - 1) {
                            appendClippedGroundQuad(
                                deckPath,
                                dlx[k], dly[k],
                                drx[k], dry[k],
                                drx[k + 1], dry[k + 1],
                                dlx[k + 1], dly[k + 1],
                                wzMeters = 0.0
                            )
                            appendClippedGroundQuad(
                                carpetPath,
                                clx[k], cly[k],
                                crx[k], cry[k],
                                crx[k + 1], cry[k + 1],
                                clx[k + 1], cly[k + 1],
                                wzMeters = 0.0
                            )
                        }

                        drawPath(deckPath, color = pal.obsidian.copy(alpha = 0.80f * tilt))
                        drawPath(carpetPath, color = pal.routeBright.copy(alpha = 0.28f * tilt))

                        // Left & right rails share the EXACT SAME mitered vertices as the carpet!
                        val leftRailPath = buffers.leftRailPath
                        val rightRailPath = buffers.rightRailPath
                        val centerPath = buffers.centerPath
                        leftRailPath.reset()
                        rightRailPath.reset()
                        centerPath.reset()
                        appendLocalArraysToPath(leftRailPath, clx, cly, n, wzMeters = 0.0)
                        appendLocalArraysToPath(rightRailPath, crx, cry, n, wzMeters = 0.0)
                        appendLocalArraysToPath(centerPath, xs, ys, n, wzMeters = 0.0)

                        drawPath(
                            leftRailPath,
                            color = pal.routeBright.copy(alpha = 0.94f),
                            style = Stroke(width = 2.8.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
                        )
                        drawPath(
                            rightRailPath,
                            color = pal.routeBright.copy(alpha = 0.94f),
                            style = Stroke(width = 2.8.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
                        )
                        drawPath(
                            centerPath,
                            color = pal.routeBright.copy(alpha = 0.22f),
                            style = Stroke(width = 5.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
                        )
                        drawPath(
                            centerPath,
                            color = pal.routeBright.copy(alpha = 0.45f),
                            style = Stroke(width = 1.6.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
                        )

                        // White glowing triangular directional arrows every 100 m (green on White theme)
                        val roadArrowColor = if (pal.theme == AppColorTheme.WHITE) Color(0xFF38E58D) else Color.White
                        val arrowSpacing = 100.0
                        val maxDrawDist = 1200.0
                        val arrowWz = 0.08
                        val arrowProject: (Double, Double) -> Pair<Offset, Boolean> = { rx, ry ->
                            val p = projectLocal(rx, ry, wzMeters = arrowWz)
                            val onScreen = p.visible &&
                                p.offset.x in -140f..(w + 140f) &&
                                p.offset.y in (horizonY - 24f)..(h + 120f)
                            p.offset to onScreen
                        }

                        // Locate closest segment inside our compact local slice
                        var startSegIdx = 1
                        var sliceBestDist = Double.MAX_VALUE
                        for (i in 1 until n) {
                            val ax = xs[i - 1]; val ay = ys[i - 1]
                            val dx = xs[i] - ax; val dy = ys[i] - ay
                            val lenSq = dx * dx + dy * dy
                            val t = if (lenSq > 1e-4) {
                                (((0.0 - ax) * dx + (ryArrow - ay) * dy) / lenSq).coerceIn(0.0, 1.0)
                            } else 0.0
                            val d = hypot(ax + dx * t, ay + dy * t - ryArrow)
                            if (d < sliceBestDist) {
                                sliceBestDist = d
                                startSegIdx = i
                            }
                        }

                        data class RouteSegSpan(
                            val ax: Double, val ay: Double,
                            val ux: Double, val uy: Double,
                            val len: Double,
                            val startDist: Double
                        )

                        val segSpans = ArrayList<RouteSegSpan>()
                        var builtDist = 0.0
                        for (i in startSegIdx until n) {
                            val ax = xs[i - 1]; val ay = ys[i - 1]
                            val dx = xs[i] - ax; val dy = ys[i] - ay
                            val segLen = hypot(dx, dy)
                            if (segLen < 0.2) continue
                            val ux = dx / segLen
                            val uy = dy / segLen
                            var segAx = ax
                            var segAy = ay
                            var effectiveLen = segLen
                            if (i == startSegIdx) {
                                val projT = ((0.0 - ax) * ux + (ryArrow - ay) * uy).coerceIn(0.0, segLen)
                                segAx = ax + ux * projT
                                segAy = ay + uy * projT
                                effectiveLen = segLen - projT
                                if (effectiveLen < 0.2) continue
                            }
                            segSpans.add(RouteSegSpan(segAx, segAy, ux, uy, effectiveLen, builtDist))
                            builtDist += effectiveLen
                            if (builtDist > maxDrawDist + 100.0 * laneScale) break
                        }

                        data class RoadTurnMarker(
                            val arcDist: Double,
                            val cx: Double, val cy: Double,
                            val outUx: Double, val outUy: Double,
                            val maneuver: ManeuverType
                        )

                        val turnMarkers = ArrayList<RoadTurnMarker>()
                        val steps = drivingRoute?.steps.orEmpty()
                        if (steps.isNotEmpty() && segSpans.isNotEmpty()) {
                            val startStep = state.currentStepIndex.coerceIn(0, steps.lastIndex)
                            for (sIdx in startStep until steps.size) {
                                val step = steps[sIdx]
                                if (step.maneuverType == ManeuverType.DEPART || step.maneuverType == ManeuverType.STRAIGHT) {
                                    continue
                                }
                                val slx = toLocalX(step.location.lat, step.location.lon)
                                val sly = toLocalY(step.location.lat, step.location.lon)
                                var bestSpanIdx = -1
                                var bestSpanDist = Double.MAX_VALUE
                                var bestArc = 0.0
                                var bestPx = 0.0
                                var bestPy = 0.0
                                for (i in segSpans.indices) {
                                    val span = segSpans[i]
                                    val t = ((slx - span.ax) * span.ux + (sly - span.ay) * span.uy).coerceIn(0.0, span.len)
                                    val px = span.ax + span.ux * t
                                    val py = span.ay + span.uy * t
                                    val d = hypot(slx - px, sly - py)
                                    if (d < bestSpanDist) {
                                        bestSpanDist = d
                                        bestSpanIdx = i
                                        bestArc = span.startDist + t
                                        bestPx = px
                                        bestPy = py
                                    }
                                }
                                if (bestSpanIdx >= 0 && bestSpanDist <= 38.0 * laneScale && bestPy > nearClipM + 0.8) {
                                    val targetArc = bestArc + 18.0
                                    var outX = bestPx + segSpans[bestSpanIdx].ux * 10.0
                                    var outY = bestPy + segSpans[bestSpanIdx].uy * 10.0
                                    for (k in bestSpanIdx until segSpans.size) {
                                        val sp = segSpans[k]
                                        val spEnd = sp.startDist + sp.len
                                        if (spEnd >= targetArc) {
                                            val off = (targetArc - sp.startDist).coerceIn(0.0, sp.len)
                                            outX = sp.ax + sp.ux * off
                                            outY = sp.ay + sp.uy * off
                                            break
                                        } else {
                                            outX = sp.ax + sp.ux * sp.len
                                            outY = sp.ay + sp.uy * sp.len
                                        }
                                    }
                                    val odx = outX - bestPx
                                    val ody = outY - bestPy
                                    val olen = hypot(odx, ody)
                                    val (oux, ouy) = if (olen > 1.0) {
                                        (odx / olen) to (ody / olen)
                                    } else {
                                        segSpans[bestSpanIdx].ux to segSpans[bestSpanIdx].uy
                                    }
                                    turnMarkers.add(
                                        RoadTurnMarker(bestArc, bestPx, bestPy, oux, ouy, step.maneuverType)
                                    )
                                }
                            }
                        }

                        var nextArrowAt = (1f - flowOffset) * arrowSpacing
                        val laneArrowScale = (carpetHalfW * 0.88).coerceIn(1.25, 3.6 * laneScale)

                        for (span in segSpans) {
                            val spanEnd = span.startDist + span.len
                            while (nextArrowAt <= spanEnd && nextArrowAt <= maxDrawDist) {
                                val d = nextArrowAt - span.startDist
                                val cx = span.ax + span.ux * d
                                val cy = span.ay + span.uy * d
                                if (cy > ryArrow + 1.2) {
                                    val overlapsTurnMarker = turnMarkers.any {
                                        abs(it.arcDist - nextArrowAt) < 18.0
                                    }
                                    if (!overlapsTurnMarker) {
                                        val distRatio = (nextArrowAt / maxDrawDist).toFloat().coerceIn(0f, 1f)
                                        val fade = (1f - distRatio * 0.68f).coerceIn(0.35f, 1f)
                                        val nearFade = ((cy - (ryArrow + 1.2)) / (2.8 * laneScale)).toFloat().coerceIn(0f, 1f)
                                        val coreStroke = (2.1.dp.toPx() * (0.60f + 0.40f * fade)).coerceAtLeast(1.2.dp.toPx())
                                        val distBoost = 1.0 + (nextArrowAt / 220.0).coerceAtMost(1.8)
                                        drawGlowingRoadArrow(
                                            cx = cx,
                                            cy = cy,
                                            ux = span.ux,
                                            uy = span.uy,
                                            maneuver = ManeuverType.STRAIGHT,
                                            scaleMeters = laneArrowScale * distBoost,
                                            color = roadArrowColor,
                                            alpha = 0.90f * fade * nearFade * tilt,
                                            coreStrokePx = coreStroke,
                                            project = arrowProject,
                                            scratchTriangle = buffers.arrowTriPath,
                                            scratchRing = buffers.arrowRingPath
                                        )
                                    }
                                }
                                nextArrowAt += arrowSpacing
                            }
                            if (spanEnd > maxDrawDist) break
                        }

                        val breathe = 0.80f + 0.20f * sin(pulse * Math.PI * 2.0).toFloat()
                        for (marker in turnMarkers) {
                            if (marker.arcDist > maxDrawDist * 1.15) continue
                            val distRatio = (marker.arcDist / (maxDrawDist * 1.15)).toFloat().coerceIn(0f, 1f)
                            val fade = (1f - distRatio * 0.58f).coerceIn(0.42f, 1f)
                            val distBoost = 1.0 + (marker.arcDist / 220.0).coerceAtMost(1.8)
                            val markerScale = (carpetHalfW * 1.05).coerceIn(1.8, 4.6 * laneScale) * distBoost
                            val coreStroke = (2.4.dp.toPx() * (0.65f + 0.35f * fade)).coerceAtLeast(1.3.dp.toPx())
                            val markerVisual = when (marker.maneuver) {
                                ManeuverType.ROUNDABOUT -> ManeuverType.ROUNDABOUT
                                ManeuverType.ARRIVE -> ManeuverType.ARRIVE
                                else -> ManeuverType.STRAIGHT
                            }
                            drawGlowingRoadArrow(
                                cx = marker.cx,
                                cy = marker.cy,
                                ux = marker.outUx,
                                uy = marker.outUy,
                                maneuver = markerVisual,
                                scaleMeters = markerScale,
                                color = roadArrowColor,
                                alpha = 0.96f * breathe * fade * tilt,
                                coreStrokePx = coreStroke,
                                project = arrowProject,
                                scratchTriangle = buffers.arrowTriPath,
                                scratchRing = buffers.arrowRingPath
                            )
                        }
                    }
                } else {
                    buffers.centerPath.reset()
                    appendGeoPointsToPath(buffers.centerPath, routePoints)
                    drawPath(
                        path = buffers.centerPath,
                        color = pal.routeBright,
                        style = Stroke(
                            width = if (isFallback) 3.0.dp.toPx() else 4.8.dp.toPx(),
                            cap = StrokeCap.Round,
                            join = StrokeJoin.Round,
                            pathEffect = if (isFallback) dashedFallbackEffect else null
                        )
                    )
                }
            } else if (state.destinationPoint != null) {
                buffers.centerPath.reset()
                appendGeoPairsToPath(
                    buffers.centerPath,
                    listOf(
                        state.cameraRefLat to state.cameraRefLon,
                        state.destinationPoint.lat to state.destinationPoint.lon
                    ),
                    wzMeters = if (tilt > 0.1f) 0.4 else 0.0
                )
                drawPath(
                    path = buffers.centerPath,
                    color = pal.routeBright.copy(alpha = 0.88f),
                    style = Stroke(
                        width = 2.8.dp.toPx(),
                        cap = StrokeCap.Round,
                        join = StrokeJoin.Round,
                        pathEffect = dashedDirectEffect
                    )
                )
            }

            // Next maneuver floating holographic turn pylon straight ahead on the road
            val nextStep = drivingRoute?.steps?.getOrNull(state.currentStepIndex)
            if (nextStep != null && drivingRoute.steps.size > 1 && state.currentStepIndex < drivingRoute.steps.lastIndex) {
                val pylonH = 3.2 * (camHeightM / 2.4).coerceAtLeast(1.0)
                val baseP = toScreen(nextStep.location.lat, nextStep.location.lon, 0.0)
                val topP = toScreen(nextStep.location.lat, nextStep.location.lon, pylonH)
                if (baseP.visible && topP.visible && baseP.offset.x in -60f..(w + 60f) && topP.offset.y in -60f..(h + 60f)) {
                    drawLine(
                        color = pal.routeBright.copy(alpha = 0.65f),
                        start = baseP.offset,
                        end = topP.offset,
                        strokeWidth = 1.8.dp.toPx()
                    )
                    drawCircle(
                        color = pal.routeBright.copy(alpha = 0.30f),
                        radius = 12.dp.toPx() * baseP.invDistScale.coerceIn(0.6f, 1.3f),
                        center = topP.offset
                    )
                    drawCircle(
                        color = pal.routeBright,
                        radius = 5.dp.toPx() * baseP.invDistScale.coerceIn(0.6f, 1.3f),
                        center = topP.offset
                    )
                }
            }

            // Tall luminous Destination Beacon Pillar visible far down the windshield horizon
            val targetPt = state.destinationPoint ?: state.activeRoute.lastOrNull()
            if (targetPt != null) {
                val pillarWorldH = (camHeightM * 4.2).coerceAtLeast(10.0)
                val baseT = toScreen(targetPt.lat, targetPt.lon, 0.0)
                val topT = toScreen(targetPt.lat, targetPt.lon, pillarWorldH)
                if (baseT.visible && topT.visible && baseT.offset.x in -80f..(w + 80f)) {
                    drawLine(
                        brush = Brush.verticalGradient(
                            colors = listOf(pal.routeBright, pal.primary.copy(alpha = 0.16f)),
                            startY = topT.offset.y,
                            endY = baseT.offset.y
                        ),
                        start = baseT.offset,
                        end = topT.offset,
                        strokeWidth = 2.8.dp.toPx()
                    )
                    val sz = 9.dp.toPx() * baseT.invDistScale.coerceIn(0.75f, 1.35f)
                    val diamond = buffers.scratchPath
                    diamond.reset()
                    diamond.moveTo(topT.offset.x, topT.offset.y - sz)
                    diamond.lineTo(topT.offset.x + sz, topT.offset.y)
                    diamond.lineTo(topT.offset.x, topT.offset.y + sz)
                    diamond.lineTo(topT.offset.x - sz, topT.offset.y)
                    diamond.close()
                    drawCircle(
                        color = pal.routeBright.copy(alpha = (1f - pulse) * 0.55f),
                        radius = sz + pulse * 14.dp.toPx(),
                        center = topT.offset,
                        style = Stroke(width = 1.6.dp.toPx())
                    )
                    drawPath(diamond, color = pal.routeBright.copy(alpha = 0.34f))
                    drawPath(diamond, color = pal.routeBright, style = Stroke(width = 2.2.dp.toPx()))
                }
            }
        }

        // Automotive Windshield HUD Glass Overlay
        drawWindshieldHudChrome(
            pal = pal,
            tilt = tilt,
            horizonY = horizonY,
            headingDeg = effectiveHeadingDeg,
            hudLabelPaint = hudLabelPaint,
            hudValuePaint = hudValuePaint,
            scratchPath = buffers.scratchPath,
            rollDeg = activeRollDeg,
            pitchDeg = activePitchDeg,
            showTiltReadout = tiltActive
        )
        } // End horizon roll rotation block (vehicle arrow stays level with the car/windshield)

        // Always-visible Vehicle Arrow sitting directly on the road centerline in both 2D & 3D HUD modes
        val carPos = Offset(anchorX, anchorY2D + (carArrowY3D - anchorY2D) * tilt)
        val chevronAngle = if (state.headingUp) 0f else effectiveHeadingDeg
        val ringSquashY = 1f - 0.62f * tilt
        val pulseRx = 20.dp.toPx() + pulse * 18.dp.toPx()
        val pulseRy = pulseRx * ringSquashY
        drawOval(
            color = pal.primary.copy(alpha = (1f - pulse) * 0.44f),
            topLeft = Offset(carPos.x - pulseRx, carPos.y - pulseRy),
            size = Size(pulseRx * 2f, pulseRy * 2f),
            style = Stroke(width = 1.5.dp.toPx())
        )

        val chevSquashY = 1f - 0.28f * tilt
        rotate(degrees = chevronAngle, pivot = carPos) {
            val cx = carPos.x
            val tipY = carPos.y - 18.dp.toPx() * chevSquashY
            val baseY = carPos.y + 12.dp.toPx() * chevSquashY
            val notchY = carPos.y + 4.dp.toPx() * chevSquashY
            val wingX = 15.dp.toPx()
            val p = buffers.scratchPath

            p.reset()
            p.moveTo(cx, tipY + 3.dp.toPx()); p.lineTo(cx + wingX, baseY + 3.dp.toPx())
            p.lineTo(cx, notchY + 3.dp.toPx()); p.lineTo(cx - wingX, baseY + 3.dp.toPx()); p.close()
            drawPath(p, color = AuraVoidBlack.copy(alpha = 0.72f))

            p.reset()
            p.moveTo(cx, tipY); p.lineTo(cx - wingX, baseY); p.lineTo(cx, notchY); p.close()
            drawPath(p, color = if (state.gnss.hasFix) pal.primary else pal.primary.copy(alpha = 0.55f))

            p.reset()
            p.moveTo(cx, tipY); p.lineTo(cx + wingX, baseY); p.lineTo(cx, notchY); p.close()
            drawPath(p, color = if (state.gnss.hasFix) pal.primary.copy(alpha = 0.72f) else pal.primary.copy(alpha = 0.30f))

            p.reset()
            p.moveTo(cx, tipY); p.lineTo(cx + wingX, baseY); p.lineTo(cx, notchY); p.lineTo(cx - wingX, baseY); p.close()
            drawPath(p, color = pal.soft, style = Stroke(width = 1.6.dp.toPx(), join = StrokeJoin.Round))
        }
    }
}

private fun computeContinuousRouteLock(state: AuraUiState): RouteLockResult {
    val defaultLat = state.mapCenterLat
    val defaultLon = state.mapCenterLon
    val defaultBearing = if (state.headingUp) (state.gnss.bearingDeg ?: 0f) else 0f
    if (!state.headingUp || !state.followCar || !state.isNaviActive) {
        return RouteLockResult(defaultLat, defaultLon, defaultBearing, 1)
    }

    val pts = state.drivingRoute?.geometry ?: state.activeRoute
    if (pts.size >= 2) {
        val cosLat = cos(Math.toRadians(defaultLat)).coerceAtLeast(0.15)
        val mPerLon = METERS_PER_DEG_LAT * cosLat

        var bestSeg = 1
        var bestT = 0.0
        var bestPx = 0.0
        var bestPy = 0.0
        var bestDist = Double.MAX_VALUE

        for (i in 1 until pts.size) {
            val ax = (pts[i - 1].lon - defaultLon) * mPerLon
            val ay = (pts[i - 1].lat - defaultLat) * METERS_PER_DEG_LAT
            val bx = (pts[i].lon - defaultLon) * mPerLon
            val by = (pts[i].lat - defaultLat) * METERS_PER_DEG_LAT
            val dx = bx - ax
            val dy = by - ay
            val lenSq = dx * dx + dy * dy
            val t = if (lenSq > 1e-4) ((-ax * dx - ay * dy) / lenSq).coerceIn(0.0, 1.0) else 0.0
            val px = ax + dx * t
            val py = ay + dy * t
            val d = hypot(px, py)
            if (d < bestDist) {
                bestDist = d
                bestSeg = i
                bestT = t
                bestPx = px
                bestPy = py
            }
        }

        val originLat = if (bestDist <= 140.0) defaultLat + bestPy / METERS_PER_DEG_LAT else defaultLat
        val originLon = if (bestDist <= 140.0) defaultLon + bestPx / mPerLon else defaultLon
        val ox = if (bestDist <= 140.0) bestPx else 0.0
        val oy = if (bestDist <= 140.0) bestPy else 0.0

        // Sample exact 28 m arc-length look-ahead point along the polyline for silky curve transitions
        var lookAheadRem = 28.0
        var lx = (pts[bestSeg].lon - defaultLon) * mPerLon
        var ly = (pts[bestSeg].lat - defaultLat) * METERS_PER_DEG_LAT
        var segPx = ox
        var segPy = oy
        var segIdx = bestSeg
        while (segIdx < pts.size) {
            val ex = (pts[segIdx].lon - defaultLon) * mPerLon
            val ey = (pts[segIdx].lat - defaultLat) * METERS_PER_DEG_LAT
            val segLen = hypot(ex - segPx, ey - segPy)
            if (segLen >= lookAheadRem && segLen > 1e-4) {
                val frac = lookAheadRem / segLen
                lx = segPx + (ex - segPx) * frac
                ly = segPy + (ey - segPy) * frac
                break
            } else {
                lookAheadRem -= segLen
                segPx = ex
                segPy = ey
                lx = ex
                ly = ey
                segIdx++
            }
        }

        val headingDeg = if (hypot(lx - ox, ly - oy) > 0.5) {
            val angleRad = kotlin.math.atan2(lx - ox, ly - oy)
            (((Math.toDegrees(angleRad)) + 360.0) % 360.0).toFloat()
        } else {
            defaultBearing
        }
        return RouteLockResult(originLat, originLon, headingDeg, bestSeg)
    } else if (state.destinationPoint != null) {
        val destBearing = GeoUtils.bearingDegrees(
            defaultLat, defaultLon,
            state.destinationPoint.lat, state.destinationPoint.lon
        ).toFloat()
        return RouteLockResult(defaultLat, defaultLon, destBearing, 1)
    }
    return RouteLockResult(defaultLat, defaultLon, defaultBearing, 1)
}

private fun pickNiceRingStep(halfRangeM: Float): Float {
    val target = halfRangeM / 2.2f
    return when {
        target < 250f -> 200f
        target < 600f -> 500f
        target < 1500f -> 1000f
        target < 3500f -> 2500f
        target < 7500f -> 5000f
        target < 18000f -> 10_000f
        target < 40000f -> 25_000f
        target < 90000f -> 50_000f
        else -> 100_000f
    }
}
