package com.example.ui.components

import android.graphics.Paint
import android.graphics.Typeface
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.core.content.res.ResourcesCompat
import com.example.R
import com.example.model.ConstellationType
import com.example.model.SatelliteInfo
import com.example.ui.theme.AuraConstellationBeidou
import com.example.ui.theme.AuraConstellationGalileo
import com.example.ui.theme.AuraConstellationGlonass
import com.example.ui.theme.AuraConstellationGps
import com.example.ui.theme.AuraConstellationOther
import com.example.ui.theme.AuraVoidBlack
import com.example.ui.theme.LocalAuraPalette
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

fun constellationColor(type: ConstellationType): Color = when (type) {
    ConstellationType.GPS -> AuraConstellationGps
    ConstellationType.GALILEO -> AuraConstellationGalileo
    ConstellationType.GLONASS -> AuraConstellationGlonass
    ConstellationType.BEIDOU -> AuraConstellationBeidou
    else -> AuraConstellationOther
}

@Composable
fun RadarSkyplotCanvas(
    satellites: List<SatelliteInfo>,
    radarContentDescription: String,
    onUserTap: () -> Unit,
    modifier: Modifier = Modifier,
    verticalOffsetPx: Float = 42f,
    radiusFactor: Float = 0.42f
) {
    val context = LocalContext.current
    val pal = LocalAuraPalette.current
    val monoTypeface = remember(context) {
        ResourcesCompat.getFont(context, R.font.jetbrains_mono) ?: Typeface.MONOSPACE
    }

    val cardinalPaint = remember(monoTypeface, pal.primary) {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = pal.primary.toArgb()
            typeface = monoTypeface
            textSize = 28f
            textAlign = Paint.Align.CENTER
        }
    }
    val ringPaint = remember(monoTypeface, pal.textMuted) {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = pal.textMuted.toArgb()
            typeface = monoTypeface
            textSize = 20f
        }
    }
    val satPaint = remember(monoTypeface, pal.textPrimary) {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = pal.textPrimary.toArgb()
            typeface = monoTypeface
            textSize = 20f
        }
    }

    val sweepTransition = rememberInfiniteTransition(label = "radar_sweep")
    val sweepAngle by sweepTransition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 4800, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "sweep_deg"
    )

    Canvas(
        modifier = modifier
            .fillMaxSize()
            .semantics { contentDescription = radarContentDescription }
            .pointerInput(Unit) {
                detectTapGestures(onTap = { onUserTap() })
            }
    ) {
        drawRect(color = AuraVoidBlack)

        val cx = size.width * 0.5f
        val cy = size.height * 0.5f + verticalOffsetPx
        val maxR = (min(size.width, size.height) * radiusFactor).coerceAtLeast(40f)

        // Subtle radar background glow
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(pal.dim.copy(alpha = 0.25f), AuraVoidBlack),
                center = Offset(cx, cy),
                radius = maxR
            ),
            radius = maxR,
            center = Offset(cx, cy)
        )

        // Elevation rings (0°, 30°, 60°)
        listOf(1f to "0°", 0.667f to "30°", 0.333f to "60°").forEach { (ratio, label) ->
            val rr = maxR * ratio
            drawCircle(
                color = if (ratio == 1f) pal.primary.copy(alpha = 0.5f) else pal.grid,
                radius = rr,
                center = Offset(cx, cy),
                style = Stroke(width = if (ratio == 1f) 1.3.dp.toPx() else 0.9.dp.toPx())
            )
            ringPaint.textSize = 9.5f * density
            drawContext.canvas.nativeCanvas.drawText(
                label,
                cx + 4.dp.toPx(),
                cy - rr + 11.dp.toPx(),
                ringPaint
            )
        }

        // Crosshair axes
        drawLine(
            color = pal.grid,
            start = Offset(cx - maxR, cy),
            end = Offset(cx + maxR, cy),
            strokeWidth = 0.9.dp.toPx()
        )
        drawLine(
            color = pal.grid,
            start = Offset(cx, cy - maxR),
            end = Offset(cx, cy + maxR),
            strokeWidth = 0.9.dp.toPx()
        )

        // Rotating sweep arm
        val sweepRad = Math.toRadians(sweepAngle.toDouble() - 90.0)
        drawLine(
            color = pal.primary.copy(alpha = 0.38f),
            start = Offset(cx, cy),
            end = Offset(
                cx + (cos(sweepRad) * maxR).toFloat(),
                cy + (sin(sweepRad) * maxR).toFloat()
            ),
            strokeWidth = 1.4.dp.toPx()
        )

        // Cardinal directions
        cardinalPaint.textSize = 11f * density
        val pad = 16.dp.toPx()
        drawContext.canvas.nativeCanvas.drawText("N", cx, cy - maxR - pad * 0.45f, cardinalPaint)
        drawContext.canvas.nativeCanvas.drawText("S", cx, cy + maxR + pad, cardinalPaint)
        drawContext.canvas.nativeCanvas.drawText("E", cx + maxR + pad * 0.8f, cy + 4.dp.toPx(), cardinalPaint)
        drawContext.canvas.nativeCanvas.drawText("W", cx - maxR - pad * 0.8f, cy + 4.dp.toPx(), cardinalPaint)

        // Real satellites plotted by azimuth & elevation
        satPaint.textSize = 9.5f * density
        for (sat in satellites) {
            val elev = sat.elevationDeg.coerceIn(0f, 90f)
            val dist = maxR * (1f - elev / 90f)
            val azRad = Math.toRadians(sat.azimuthDeg.toDouble() - 90.0)
            val sx = cx + (cos(azRad) * dist).toFloat()
            val sy = cy + (sin(azRad) * dist).toFloat()
            val col = constellationColor(sat.constellation)

            if (sat.usedInFix) {
                drawCircle(color = col.copy(alpha = 0.25f), radius = 10.dp.toPx(), center = Offset(sx, sy))
                drawCircle(color = col, radius = 4.6.dp.toPx(), center = Offset(sx, sy))
            } else {
                drawCircle(
                    color = col.copy(alpha = 0.85f),
                    radius = 4.2.dp.toPx(),
                    center = Offset(sx, sy),
                    style = Stroke(width = 1.5.dp.toPx())
                )
            }
            val tag = "${sat.constellation.shortLabel.first()}${sat.svid}"
            satPaint.color = col.copy(alpha = if (sat.usedInFix) 1f else 0.72f).toArgb()
            drawContext.canvas.nativeCanvas.drawText(tag, sx + 6.dp.toPx(), sy + 3.dp.toPx(), satPaint)
        }
    }
}
