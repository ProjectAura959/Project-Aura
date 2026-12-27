package com.example.ui.components

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.example.model.AuraUiState
import com.example.model.GeoAssets
import com.example.ui.theme.AuraVoidBlack
import com.example.ui.theme.LocalAuraPalette
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

private data class ProjectedPoint(
    val x: Float,
    val y: Float,
    val visible: Boolean,
    val depth: Double
)

@Composable
fun GlobeCanvas(
    state: AuraUiState,
    assets: GeoAssets,
    globeContentDescription: String,
    onDrag: (deltaYawRad: Double, deltaPitchRad: Double) -> Unit,
    onPinchZoom: (zoomFactor: Float) -> Unit,
    onUserTap: () -> Unit,
    modifier: Modifier = Modifier
) {
    val pal = LocalAuraPalette.current
    val starfield = remember {
        val rng = java.util.Random(42L)
        List(72) {
            Triple(rng.nextFloat(), rng.nextFloat(), 0.5f + rng.nextFloat() * 1.1f)
        }
    }

    val pulseTransition = rememberInfiniteTransition(label = "gnss_pulse")
    val pulse by pulseTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1800, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "pulse_ring"
    )

    val graticuleLatRings = remember {
        (-60..60 step 30).map { lat ->
            (-180..180 step 6).map { lon -> lat.toDouble() to lon.toDouble() }
        }
    }
    val graticuleMeridians = remember {
        (-180 until 180 step 30).map { lon ->
            (-90..90 step 6).map { lat -> lat.toDouble() to lon.toDouble() }
        }
    }

    val graticulePath = remember { Path() }
    val borderPath = remember { Path() }
    val offlineRoadPaths = remember { Array(3) { Path() } }
    val liveRoadPaths = remember { Array(4) { Path() } }
    val scratchPath = remember { Path() }

    val currentZoom by rememberUpdatedState(state.zoom)
    Canvas(
        modifier = modifier
            .fillMaxSize()
            .semantics { contentDescription = globeContentDescription }
            .pointerInput(Unit) {
                detectTapGestures(onTap = { onUserTap() })
            }
            .pointerInput(Unit) {
                detectTransformGestures { _, pan, zoom, _ ->
                    onUserTap()
                    if (zoom != 1f) {
                        onPinchZoom(zoom)
                    }
                    if (pan.x != 0f || pan.y != 0f) {
                        val sens = (0.0042 / currentZoom.coerceAtLeast(0.4f))
                        onDrag(pan.x * sens, pan.y * sens)
                    }
                }
            }
    ) {
        val w = size.width
        val h = size.height
        val cx = w * 0.5f
        val cy = h * 0.5f + 54.dp.toPx() * 0.65f
        val r = min(w, h) * 0.56f * state.zoom

        // Pitch black base
        drawRect(color = AuraVoidBlack)

        // Subtle starfield outside globe
        for ((sx, sy, sr) in starfield) {
            val px = sx * w
            val py = sy * h
            val dx = px - cx
            val dy = py - cy
            if (dx * dx + dy * dy > r * r * 1.03f) {
                drawCircle(
                    color = pal.primary.copy(alpha = 0.12f + 0.08f * sr),
                    radius = sr.dp.toPx() * 0.6f,
                    center = Offset(px, py)
                )
            }
        }

        // Atmospheric outer glow + subtle dark sphere fill
        drawCircle(
            brush = Brush.radialGradient(
                colorStops = arrayOf(
                    0.0f to pal.obsidian.copy(alpha = 0.92f),
                    0.78f to pal.dim.copy(alpha = 0.16f),
                    0.96f to pal.primary.copy(alpha = 0.20f),
                    1.0f to Color.Transparent
                ),
                center = Offset(cx, cy),
                radius = (r * 1.12f).coerceAtLeast(1f)
            ),
            radius = r * 1.12f,
            center = Offset(cx, cy)
        )

        drawCircle(
            color = AuraVoidBlack,
            radius = r,
            center = Offset(cx, cy)
        )
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    pal.primary.copy(alpha = 0.07f),
                    pal.obsidian.copy(alpha = 0.6f),
                    pal.primary.copy(alpha = 0.16f)
                ),
                center = Offset(cx - r * 0.22f, cy - r * 0.25f),
                radius = r.coerceAtLeast(1f)
            ),
            radius = r,
            center = Offset(cx, cy)
        )

        val yaw = state.yawRad
        val cp = cos(state.pitchRad)
        val sp = sin(state.pitchRad)

        // Graticule grid (batched into 1 draw call)
        graticulePath.reset()
        for (ring in graticuleLatRings) {
            appendGeoPolyline(graticulePath, ring, r, cx, cy, yaw, cp, sp)
        }
        for (mer in graticuleMeridians) {
            appendGeoPolyline(graticulePath, mer, r, cx, cy, yaw, cp, sp)
        }
        drawPath(
            path = graticulePath,
            color = pal.grid,
            style = Stroke(width = 0.9.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
        )

        // Sphere horizon rim
        drawCircle(
            color = pal.primary.copy(alpha = 0.52f),
            radius = r,
            center = Offset(cx, cy),
            style = Stroke(width = 1.2.dp.toPx())
        )

        // World & Europe country borders (batched into 1 draw call)
        borderPath.reset()
        for (line in assets.countries) {
            appendGeoPolylineFloat(borderPath, line, r, cx, cy, yaw, cp, sp)
        }
        drawPath(
            path = borderPath,
            color = pal.primary.copy(alpha = 0.44f),
            style = Stroke(width = 1.1.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
        )

        // Downloaded offline country major roads when zoomed in (batched by road class)
        if (state.showRoads && state.zoom >= 0.72f && state.offlineRoads.isNotEmpty()) {
            offlineRoadPaths[0].reset()
            offlineRoadPaths[1].reset()
            offlineRoadPaths[2].reset()
            for (seg in state.offlineRoads) {
                val rc = seg.roadClass
                if (state.zoom < 1.15f && rc != com.example.model.RoadClass.MOTORWAY) continue
                val bucket = when (rc) {
                    com.example.model.RoadClass.MOTORWAY -> 0
                    com.example.model.RoadClass.PRIMARY -> 1
                    else -> 2
                }
                appendGeoPolyline(offlineRoadPaths[bucket], seg.points, r, cx, cy, yaw, cp, sp)
            }
            drawPath(
                path = offlineRoadPaths[2],
                color = pal.primary.copy(alpha = 0.30f),
                style = Stroke(width = 0.75.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
            )
            drawPath(
                path = offlineRoadPaths[1],
                color = pal.primary.copy(alpha = 0.42f),
                style = Stroke(width = 1.0.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
            )
            drawPath(
                path = offlineRoadPaths[0],
                color = pal.primary.copy(alpha = 0.56f),
                style = Stroke(width = 1.35.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
            )
        }

        // Live OSM roads when toggled and sufficiently zoomed (batched by road class)
        if (state.showRoads && state.zoom >= 0.85f && state.roadSegments.isNotEmpty()) {
            for (p in liveRoadPaths) p.reset()
            for (seg in state.roadSegments) {
                val bucket = when (seg.roadClass) {
                    com.example.model.RoadClass.MOTORWAY -> 0
                    com.example.model.RoadClass.PRIMARY -> 1
                    com.example.model.RoadClass.SECONDARY -> 2
                    else -> 3
                }
                appendGeoPolyline(liveRoadPaths[bucket], seg.points, r, cx, cy, yaw, cp, sp)
            }
            drawPath(
                path = liveRoadPaths[3],
                color = pal.soft.copy(alpha = 0.42f),
                style = Stroke(width = 0.85.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
            )
            drawPath(
                path = liveRoadPaths[2],
                color = pal.soft.copy(alpha = 0.42f),
                style = Stroke(width = 1.15.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
            )
            drawPath(
                path = liveRoadPaths[1],
                color = pal.soft.copy(alpha = 0.72f),
                style = Stroke(width = 1.4.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
            )
            drawPath(
                path = liveRoadPaths[0],
                color = pal.soft.copy(alpha = 0.72f),
                style = Stroke(width = 1.8.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
            )
        }

        // Polish 10k+ cities + downloaded offline country cities with LOD (dots only, no text labels)
        if (state.showCities && (assets.cities.isNotEmpty() || state.offlineCities.isNotEmpty())) {
            val minPop = when {
                state.zoom < 0.65f -> 100_000
                state.zoom < 0.90f -> 30_000
                else -> 10_000
            }
            val bigR = 2.8.dp.toPx()
            val smallR = 1.8.dp.toPx()
            val smallCol = pal.primary.copy(alpha = 0.58f)

            for (city in assets.cities) {
                if (city.pop < minPop) continue
                val lat = Math.toRadians(city.lat)
                val lon = Math.toRadians(city.lon) + yaw
                val cosLat = cos(lat)
                val y = sin(lat)
                val z = cosLat * cos(lon)
                if (y * sp + z * cp <= 0.0) continue
                val x = cosLat * sin(lon)
                val y2 = y * cp - z * sp
                val big = city.pop >= 250_000
                drawCircle(
                    color = if (big) pal.primary else smallCol,
                    radius = if (big) bigR else smallR,
                    center = Offset(cx + (x * r).toFloat(), cy - (y2 * r).toFloat())
                )
            }
            for (city in state.offlineCities) {
                if (city.pop < minPop) continue
                val lat = Math.toRadians(city.lat)
                val lon = Math.toRadians(city.lon) + yaw
                val cosLat = cos(lat)
                val y = sin(lat)
                val z = cosLat * cos(lon)
                if (y * sp + z * cp <= 0.0) continue
                val x = cosLat * sin(lon)
                val y2 = y * cp - z * sp
                val big = city.pop >= 250_000
                drawCircle(
                    color = if (big) pal.primary else smallCol,
                    radius = if (big) bigR else smallR,
                    center = Offset(cx + (x * r).toFloat(), cy - (y2 * r).toFloat())
                )
            }
        }

        // Recorded track polyline
        if (state.currentTrack.size > 1) {
            scratchPath.reset()
            appendGeoPoints(scratchPath, state.currentTrack, r, cx, cy, yaw, cp, sp)
            drawPath(
                path = scratchPath,
                color = pal.primary.copy(alpha = 0.78f),
                style = Stroke(width = 2.2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
            )
        }

        // Active / reversed navigation route or destination city target (always +20% brighter)
        if (state.isNaviActive && state.activeRoute.isNotEmpty()) {
            if (state.activeRoute.size > 1) {
                scratchPath.reset()
                appendGeoPoints(scratchPath, state.activeRoute, r, cx, cy, yaw, cp, sp)
                drawPath(
                    path = scratchPath,
                    color = pal.routeBright,
                    style = Stroke(width = 2.8.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
                )
            }

            // Target waypoint & bearing vector line
            val target = state.activeRoute.getOrNull(state.routeIndex)
            if (target != null) {
                val tp = project(target.lat, target.lon, r, cx, cy, yaw, cp, sp)
                if (tp.visible) {
                    val sz = 7.dp.toPx()
                    val diamond = Path().apply {
                        moveTo(tp.x, tp.y - sz)
                        lineTo(tp.x + sz, tp.y)
                        lineTo(tp.x, tp.y + sz)
                        lineTo(tp.x - sz, tp.y)
                        close()
                    }
                    drawCircle(
                        color = pal.routeBright.copy(alpha = (1f - pulse) * 0.55f),
                        radius = 7.dp.toPx() + pulse * 13.dp.toPx(),
                        center = Offset(tp.x, tp.y),
                        style = Stroke(width = 1.4.dp.toPx())
                    )
                    drawPath(diamond, color = pal.routeBright, style = Stroke(width = 2.dp.toPx()))
                    if (state.gnss.hasFix && state.gnss.lat != null && state.gnss.lon != null) {
                        val gp = project(state.gnss.lat, state.gnss.lon, r, cx, cy, yaw, cp, sp)
                        if (gp.visible) {
                            drawLine(
                                color = pal.routeBright.copy(alpha = 0.78f),
                                start = Offset(gp.x, gp.y),
                                end = Offset(tp.x, tp.y),
                                strokeWidth = 1.8.dp.toPx(),
                                pathEffect = PathEffect.dashPathEffect(floatArrayOf(12f, 8f))
                            )
                        }
                    }
                }
            }
        }

        // Subtle orbiting satellite indicators for real tracked GNSS satellites
        val orbitSats = state.gnss.satellites.take(12)
        if (orbitSats.isNotEmpty() && state.zoom <= 1.25f) {
            val orbitR = r * 1.07f
            for (sat in orbitSats) {
                val azRad = Math.toRadians(sat.azimuthDeg.toDouble() - 90.0)
                val sx = cx + (cos(azRad) * orbitR).toFloat()
                val sy = cy + (sin(azRad) * orbitR).toFloat()
                drawCircle(
                    color = if (sat.usedInFix) pal.soft.copy(alpha = 0.85f) else pal.primary.copy(alpha = 0.35f),
                    radius = if (sat.usedInFix) 2.2.dp.toPx() else 1.5.dp.toPx(),
                    center = Offset(sx, sy)
                )
            }
        }

        // Real GNSS fix marker with breathing ring
        if (state.gnss.hasFix && state.gnss.lat != null && state.gnss.lon != null) {
            val pt = project(state.gnss.lat, state.gnss.lon, r, cx, cy, yaw, cp, sp)
            if (pt.visible) {
                val pulseRadius = 8.dp.toPx() + pulse * 14.dp.toPx()
                val pulseAlpha = (1f - pulse) * 0.7f
                drawCircle(
                    color = pal.primary.copy(alpha = pulseAlpha),
                    radius = pulseRadius,
                    center = Offset(pt.x, pt.y),
                    style = Stroke(width = 1.5.dp.toPx())
                )
                drawCircle(
                    color = pal.primary.copy(alpha = 0.72f),
                    radius = 10.dp.toPx(),
                    center = Offset(pt.x, pt.y),
                    style = Stroke(width = 1.4.dp.toPx())
                )
                drawCircle(
                    color = pal.primary,
                    radius = 4.5.dp.toPx(),
                    center = Offset(pt.x, pt.y)
                )
            }
        }
    }
}

private fun project(
    latDeg: Double,
    lonDeg: Double,
    r: Float,
    cx: Float,
    cy: Float,
    yaw: Double,
    cp: Double,
    sp: Double
): ProjectedPoint {
    val lat = Math.toRadians(latDeg)
    val lon = Math.toRadians(lonDeg) + yaw
    val cosLat = cos(lat)
    val x = cosLat * sin(lon)
    val y = sin(lat)
    val z = cosLat * cos(lon)
    val y2 = y * cp - z * sp
    val z2 = y * sp + z * cp
    return ProjectedPoint(
        x = cx + (x * r).toFloat(),
        y = cy - (y2 * r).toFloat(),
        visible = z2 > 0.0,
        depth = z2
    )
}

private fun appendGeoPolyline(
    path: Path,
    coords: List<Pair<Double, Double>>,
    r: Float,
    cx: Float,
    cy: Float,
    yaw: Double,
    cp: Double,
    sp: Double
) {
    if (coords.size < 2) return
    var started = false
    for (i in coords.indices) {
        val pt = coords[i]
        val lat = Math.toRadians(pt.first)
        val lon = Math.toRadians(pt.second) + yaw
        val cosLat = cos(lat)
        val y = sin(lat)
        val z = cosLat * cos(lon)
        if (y * sp + z * cp <= 0.0) {
            started = false
            continue
        }
        val x = cosLat * sin(lon)
        val y2 = y * cp - z * sp
        val sx = cx + (x * r).toFloat()
        val sy = cy - (y2 * r).toFloat()
        if (!started) {
            path.moveTo(sx, sy)
            started = true
        } else {
            path.lineTo(sx, sy)
        }
    }
}

private fun appendGeoPoints(
    path: Path,
    coords: List<com.example.model.GeoPoint>,
    r: Float,
    cx: Float,
    cy: Float,
    yaw: Double,
    cp: Double,
    sp: Double
) {
    if (coords.size < 2) return
    var started = false
    for (i in coords.indices) {
        val pt = coords[i]
        val lat = Math.toRadians(pt.lat)
        val lon = Math.toRadians(pt.lon) + yaw
        val cosLat = cos(lat)
        val y = sin(lat)
        val z = cosLat * cos(lon)
        if (y * sp + z * cp <= 0.0) {
            started = false
            continue
        }
        val x = cosLat * sin(lon)
        val y2 = y * cp - z * sp
        val sx = cx + (x * r).toFloat()
        val sy = cy - (y2 * r).toFloat()
        if (!started) {
            path.moveTo(sx, sy)
            started = true
        } else {
            path.lineTo(sx, sy)
        }
    }
}

private fun appendGeoPolylineFloat(
    path: Path,
    coords: List<Pair<Float, Float>>,
    r: Float,
    cx: Float,
    cy: Float,
    yaw: Double,
    cp: Double,
    sp: Double
) {
    if (coords.size < 2) return
    var started = false
    for (i in coords.indices) {
        val pt = coords[i]
        val lat = Math.toRadians(pt.first.toDouble())
        val lon = Math.toRadians(pt.second.toDouble()) + yaw
        val cosLat = cos(lat)
        val y = sin(lat)
        val z = cosLat * cos(lon)
        if (y * sp + z * cp <= 0.0) {
            started = false
            continue
        }
        val x = cosLat * sin(lon)
        val y2 = y * cp - z * sp
        val sx = cx + (x * r).toFloat()
        val sy = cy - (y2 * r).toFloat()
        if (!started) {
            path.moveTo(sx, sy)
            started = true
        } else {
            path.lineTo(sx, sy)
        }
    }
}
