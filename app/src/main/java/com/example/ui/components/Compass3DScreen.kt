package com.example.ui.components

import android.graphics.Paint
import android.graphics.Typeface
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Explore
import androidx.compose.material.icons.outlined.Navigation
import androidx.compose.material.icons.outlined.Public
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.res.ResourcesCompat
import com.example.R
import com.example.model.AuraUiState
import com.example.ui.theme.AuraPanelBg
import com.example.ui.theme.AuraRecRed
import com.example.ui.theme.AuraVoidBlack
import com.example.ui.theme.LocalAuraPalette
import com.example.util.GeoUtils
import java.util.Locale
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

private fun cardinalPolish(deg: Float): String {
    val norm = ((deg % 360f) + 360f) % 360f
    return when {
        norm < 22.5f || norm >= 337.5f -> "N"
        norm < 67.5f -> "NE"
        norm < 112.5f -> "E"
        norm < 157.5f -> "SE"
        norm < 202.5f -> "S"
        norm < 247.5f -> "SW"
        norm < 292.5f -> "W"
        else -> "NW"
    }
}

@Composable
fun Compass3DScreen(
    state: AuraUiState,
    onSwitchToCarNav: () -> Unit,
    onSwitchToGlobe: () -> Unit,
    onOpenCitySearch: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val pal = LocalAuraPalette.current
    val monoTypeface = remember(context) {
        ResourcesCompat.getFont(context, R.font.jetbrains_mono) ?: Typeface.MONOSPACE
    }

    val cardinalPaint = remember(monoTypeface) {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = monoTypeface
            textAlign = Paint.Align.CENTER
            isFakeBoldText = true
        }
    }
    val degreePaint = remember(monoTypeface, pal.textMuted) {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = pal.textMuted.toArgb()
            typeface = monoTypeface
            textAlign = Paint.Align.CENTER
        }
    }

    val hasMag = state.compass.hasSensorData
    val headingDeg = when {
        hasMag -> state.compass.azimuthDeg
        state.gnss.bearingDeg != null -> state.gnss.bearingDeg
        else -> 0f
    }
    val pitchDeg = if (hasMag) state.compass.pitchDeg else 0f
    val rollDeg = if (hasMag) state.compass.rollDeg else 0f

    val destPt = state.destinationPoint ?: state.activeRoute.lastOrNull()
    val destBearingDeg = if (
        state.isNaviActive &&
        destPt != null &&
        state.gnss.hasFix &&
        state.gnss.lat != null &&
        state.gnss.lon != null
    ) {
        GeoUtils.bearingDegrees(state.gnss.lat, state.gnss.lon, destPt.lat, destPt.lon).toFloat()
    } else null
    val destDistM = if (
        state.isNaviActive &&
        destPt != null &&
        state.gnss.hasFix &&
        state.gnss.lat != null &&
        state.gnss.lon != null
    ) {
        GeoUtils.haversineMeters(state.gnss.lat, state.gnss.lon, destPt.lat, destPt.lon)
    } else null

    val safeTop = WindowInsets.statusBars.union(WindowInsets.displayCutout)
    val safeBottom = WindowInsets.navigationBars.union(WindowInsets.displayCutout)
    val compassCd = stringResource(R.string.cd_compass_3d)

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(AuraVoidBlack)
    ) {
        // 3D Perspective Tiltable Compass Canvas
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .semantics { contentDescription = compassCd }
        ) {
            val w = size.width
            val h = size.height
            val cx = w * 0.5f
            val cy = h * 0.49f
            val baseR = min(w, h) * 0.37f

            // Subtle cosmic backdrop
            drawRect(color = AuraVoidBlack)
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(pal.dim.copy(alpha = 0.24f), pal.obsidian, AuraVoidBlack),
                    center = Offset(cx, cy),
                    radius = (baseR * 1.45f).coerceAtLeast(1f)
                ),
                radius = baseR * 1.45f,
                center = Offset(cx, cy)
            )

            // 3D perspective squash driven by real device pitch (gives genuine floating 3D gimbal tilt!)
            val tiltFactor = (cos(Math.toRadians(pitchDeg.coerceIn(-68f, 68f).toDouble()))).toFloat()
                .coerceIn(0.42f, 1.0f)
            val rollShiftX = (sin(Math.toRadians(rollDeg.coerceIn(-55f, 55f).toDouble())) * baseR * 0.14).toFloat()

            fun ringPoint(worldAzimuthDeg: Float, radius: Float, zDepthOffsetPx: Float = 0f): Offset {
                val relDeg = worldAzimuthDeg - headingDeg - 90f
                val rad = Math.toRadians(relDeg.toDouble())
                val x = cx + rollShiftX * 0.25f + (cos(rad) * radius).toFloat()
                val rawY = (sin(rad) * radius).toFloat()
                val perspectiveScale = 1f + (rawY / baseR) * (1f - tiltFactor) * 0.22f
                val xPersp = cx + (x - cx) * perspectiveScale
                val yPersp = cy + rawY * tiltFactor + zDepthOffsetPx
                return Offset(xPersp, yPersp)
            }

            // Bottom depth shadow ring (3D bevel extrusion feel!)
            val extrusionPx = (1f - tiltFactor) * 26.dp.toPx() + 6.dp.toPx()
            drawOval(
                color = pal.dim.copy(alpha = 0.38f),
                topLeft = Offset(cx - baseR, cy - baseR * tiltFactor + extrusionPx),
                size = Size(baseR * 2f, baseR * 2f * tiltFactor),
                style = Stroke(width = 3.dp.toPx())
            )
            drawOval(
                color = pal.primary.copy(alpha = 0.16f),
                topLeft = Offset(cx - baseR * 0.82f, cy - baseR * 0.82f * tiltFactor + extrusionPx * 0.6f),
                size = Size(baseR * 1.64f, baseR * 1.64f * tiltFactor),
                style = Stroke(width = 1.5.dp.toPx())
            )

            // Outer 3D bezel ring
            drawOval(
                color = pal.primary.copy(alpha = 0.65f),
                topLeft = Offset(cx - baseR, cy - baseR * tiltFactor),
                size = Size(baseR * 2f, baseR * 2f * tiltFactor),
                style = Stroke(width = 2.dp.toPx())
            )
            // Inner gimbal ring
            drawOval(
                color = pal.grid.copy(alpha = 0.45f),
                topLeft = Offset(cx - baseR * 0.72f, cy - baseR * 0.72f * tiltFactor),
                size = Size(baseR * 1.44f, baseR * 1.44f * tiltFactor),
                style = Stroke(width = 1.dp.toPx())
            )
            // Core horizon ring
            drawOval(
                color = pal.line,
                topLeft = Offset(cx - baseR * 0.40f, cy - baseR * 0.40f * tiltFactor),
                size = Size(baseR * 0.80f, baseR * 0.80f * tiltFactor),
                style = Stroke(width = 1.dp.toPx())
            )

            // Degree ticks around 3D ring every 5°
            degreePaint.textSize = 10f * density
            cardinalPaint.textSize = 16f * density
            for (deg in 0 until 360 step 5) {
                val isMajor = deg % 30 == 0
                val isMid = deg % 15 == 0
                val innerRatio = when {
                    isMajor -> 0.84f
                    isMid -> 0.89f
                    else -> 0.93f
                }
                val outer = ringPoint(deg.toFloat(), baseR)
                val inner = ringPoint(deg.toFloat(), baseR * innerRatio)
                val isNorth = deg == 0
                drawLine(
                    color = when {
                        isNorth -> AuraRecRed
                        isMajor -> pal.primary
                        else -> pal.primary.copy(alpha = 0.42f)
                    },
                    start = inner,
                    end = outer,
                    strokeWidth = if (isMajor) 2.2.dp.toPx() else 1.dp.toPx()
                )

                // Cardinal & 30° degree labels
                if (deg % 90 == 0) {
                    val label = when (deg) {
                        0 -> "N"
                        90 -> "E"
                        180 -> "S"
                        else -> "W"
                    }
                    val lp = ringPoint(deg.toFloat(), baseR * 0.70f)
                    cardinalPaint.color = (if (isNorth) AuraRecRed else pal.primary).toArgb()
                    drawContext.canvas.nativeCanvas.drawText(label, lp.x, lp.y + 6.dp.toPx(), cardinalPaint)
                } else if (isMajor) {
                    val dpPt = ringPoint(deg.toFloat(), baseR * 0.73f)
                    drawContext.canvas.nativeCanvas.drawText(deg.toString(), dpPt.x, dpPt.y + 4.dp.toPx(), degreePaint)
                }
            }

            // 3D Floating Compass Needle (North crimson tip + South dim emerald tail)
            val northTip = ringPoint(0f, baseR * 0.56f, zDepthOffsetPx = -4.dp.toPx())
            val southTip = ringPoint(180f, baseR * 0.52f, zDepthOffsetPx = -2.dp.toPx())
            val westWing = ringPoint(270f, baseR * 0.11f, zDepthOffsetPx = -3.dp.toPx())
            val eastWing = ringPoint(90f, baseR * 0.11f, zDepthOffsetPx = -3.dp.toPx())

            val northNeedle = Path().apply {
                moveTo(northTip.x, northTip.y)
                lineTo(eastWing.x, eastWing.y)
                lineTo(westWing.x, westWing.y)
                close()
            }
            val southNeedle = Path().apply {
                moveTo(southTip.x, southTip.y)
                lineTo(eastWing.x, eastWing.y)
                lineTo(westWing.x, westWing.y)
                close()
            }
            drawPath(northNeedle, color = AuraRecRed)
            drawPath(northNeedle, color = Color.White.copy(alpha = 0.25f), style = Stroke(1.dp.toPx()))
            drawPath(southNeedle, color = pal.dim.copy(alpha = 0.8f))
            drawPath(southNeedle, color = pal.line, style = Stroke(1.dp.toPx()))

            // Destination bearing diamond pointer on outer ring when navigating (+20% brighter)
            if (destBearingDeg != null) {
                val targetOuter = ringPoint(destBearingDeg, baseR * 1.09f)
                val targetInner = ringPoint(destBearingDeg, baseR * 0.96f)
                drawLine(
                    color = pal.routeBright,
                    start = targetInner,
                    end = targetOuter,
                    strokeWidth = 3.dp.toPx()
                )
                val sz = 8.dp.toPx()
                val diamond = Path().apply {
                    moveTo(targetOuter.x, targetOuter.y - sz)
                    lineTo(targetOuter.x + sz, targetOuter.y)
                    lineTo(targetOuter.x, targetOuter.y + sz)
                    lineTo(targetOuter.x - sz, targetOuter.y)
                    close()
                }
                drawPath(diamond, color = pal.routeBright)
            }

            // Center artificial horizon / spirit bubble level
            val bubbleOffsetX = (rollDeg.coerceIn(-45f, 45f) / 45f) * (baseR * 0.24f)
            val bubbleOffsetY = (pitchDeg.coerceIn(-45f, 45f) / 45f) * (baseR * 0.24f * tiltFactor)
            val bubbleCenter = Offset(cx + bubbleOffsetX, cy + bubbleOffsetY)
            val isLevel = abs(rollDeg) < 3.5f && abs(pitchDeg) < 3.5f

            drawCircle(
                color = (if (isLevel) pal.soft else pal.primary).copy(alpha = 0.25f),
                radius = 16.dp.toPx(),
                center = bubbleCenter
            )
            drawCircle(
                color = if (isLevel) pal.soft else pal.primary,
                radius = 5.dp.toPx(),
                center = bubbleCenter
            )
            // Fixed center reticle
            drawCircle(
                color = pal.textPrimary.copy(alpha = 0.7f),
                radius = 9.dp.toPx(),
                center = Offset(cx, cy),
                style = Stroke(width = 1.dp.toPx())
            )

            // Fixed top lubber triangle showing current phone heading
            val lubberY = cy - baseR * tiltFactor - 12.dp.toPx()
            val lubber = Path().apply {
                moveTo(cx, lubberY + 10.dp.toPx())
                lineTo(cx - 7.dp.toPx(), lubberY - 2.dp.toPx())
                lineTo(cx + 7.dp.toPx(), lubberY - 2.dp.toPx())
                close()
            }
            drawPath(lubber, color = pal.primary)
        }

        // Top Digital Heading Header
        Column(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .widthIn(max = 600.dp)
                .windowInsetsPadding(safeTop)
                .padding(top = 18.dp, start = 16.dp, end = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(
                    imageVector = Icons.Outlined.Explore,
                    contentDescription = null,
                    tint = pal.primary,
                    modifier = Modifier.size(16.dp)
                )
                Text(
                    text = stringResource(R.string.compass_title),
                    style = MaterialTheme.typography.labelLarge.copy(letterSpacing = 2.sp),
                    color = pal.textSubtle
                )
            }
            Text(
                text = "${String.format(Locale.US, "%03d", ((headingDeg.roundToInt() % 360) + 360) % 360)}° ${cardinalPolish(headingDeg)}",
                style = MaterialTheme.typography.displaySmall.copy(
                    fontSize = 36.sp,
                    fontWeight = FontWeight.Bold
                ),
                color = pal.primary,
                modifier = Modifier.testTag("compass_heading_readout")
            )
            if (!state.compass.hasMagnetometer) {
                Text(
                    text = stringResource(R.string.compass_no_sensor),
                    style = MaterialTheme.typography.labelSmall,
                    color = pal.textMuted
                )
            }
            if (destBearingDeg != null && destDistM != null) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = AuraPanelBg,
                    border = BorderStroke(1.dp, pal.routeBright)
                ) {
                    Text(
                        text = "CEL ${state.destinationName ?: ""}: ${destBearingDeg.roundToInt()}° · ${GeoUtils.formatDistance(destDistM)}",
                        style = MaterialTheme.typography.labelLarge,
                        color = pal.routeBright,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                    )
                }
            }
        }

        // Bottom Telemetry & Switch Controls
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .widthIn(max = 640.dp)
                .windowInsetsPadding(safeBottom)
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(AuraPanelBg)
                    .border(1.dp, pal.borderDim, RoundedCornerShape(14.dp))
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.SpaceEvenly
            ) {
                CompassStat("POCHYL.", "${pitchDeg.roundToInt()}°")
                CompassStat("PRZECHYŁ", "${rollDeg.roundToInt()}°")
                CompassStat("WYS.", state.gnss.altitudeM?.let { "${it.roundToInt()} m" } ?: "--")
                CompassStat("PRĘDK.", "${state.gnss.speedKmh.roundToInt()} km/h")
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Surface(
                    onClick = onSwitchToCarNav,
                    shape = RoundedCornerShape(13.dp),
                    color = pal.dim.copy(alpha = 0.45f),
                    border = BorderStroke(1.dp, pal.primary),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 50.dp)
                        .testTag("compass_back_car_button")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 12.dp),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Navigation,
                            contentDescription = null,
                            tint = pal.primary,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = "  ${stringResource(R.string.btn_car_view)}",
                            style = MaterialTheme.typography.labelLarge,
                            color = pal.textPrimary
                        )
                    }
                }
                Surface(
                    onClick = onSwitchToGlobe,
                    shape = RoundedCornerShape(13.dp),
                    color = pal.surfaceElevated,
                    border = BorderStroke(1.dp, pal.line),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 50.dp)
                        .testTag("compass_to_globe_button")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 12.dp),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Public,
                            contentDescription = null,
                            tint = pal.textPrimary,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = "  ${stringResource(R.string.btn_globe_view)}",
                            style = MaterialTheme.typography.labelLarge,
                            color = pal.textPrimary
                        )
                    }
                }
                Surface(
                    onClick = onOpenCitySearch,
                    shape = RoundedCornerShape(13.dp),
                    color = pal.surfaceElevated,
                    border = BorderStroke(1.dp, pal.line),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 50.dp)
                        .testTag("compass_navi_button")
                ) {
                    Box(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 12.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "CEL",
                            style = MaterialTheme.typography.labelLarge,
                            color = pal.primary
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun CompassStat(label: String, value: String) {
    val pal = LocalAuraPalette.current
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(text = label, style = MaterialTheme.typography.labelSmall, color = pal.textSubtle)
        Text(text = value, style = MaterialTheme.typography.titleSmall, color = pal.primary)
    }
}
