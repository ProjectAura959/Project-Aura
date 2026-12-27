package com.example.ui.components

import android.graphics.Paint
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.dp
import com.example.ui.theme.AuraPalette
import java.util.Locale
import kotlin.math.roundToInt

/**
 * Draws automotive windshield AR-HUD glass overlay elements:
 * - subtle curved hood silhouette near the bottom edge
 * - crisp split horizon line & central windshield aiming reticle
 * - scrolling real-time heading compass tape above the horizon
 * - delicate left/right glass edge alignment ticks
 */
internal fun DrawScope.drawWindshieldHudChrome(
    pal: AuraPalette,
    tilt: Float,
    horizonY: Float,
    headingDeg: Float,
    hudLabelPaint: Paint,
    hudValuePaint: Paint,
    scratchPath: Path = Path(),
    rollDeg: Float = 0f,
    pitchDeg: Float = 0f,
    showTiltReadout: Boolean = false
) {
    if (tilt <= 0.05f) return
    val w = size.width
    val h = size.height
    val cx = w * 0.5f

    // 1. Split fighter/automotive horizon line & central forward aiming reticle
    val gap = 42.dp.toPx()
    val wingLen = (w * 0.30f).coerceAtMost(180.dp.toPx())
    drawLine(
        brush = Brush.horizontalGradient(
            colors = listOf(
                Color.Transparent,
                pal.primary.copy(alpha = 0.64f * tilt)
            ),
            startX = cx - gap - wingLen,
            endX = cx - gap
        ),
        start = Offset(cx - gap - wingLen, horizonY),
        end = Offset(cx - gap, horizonY),
        strokeWidth = 1.8.dp.toPx()
    )
    drawLine(
        brush = Brush.horizontalGradient(
            colors = listOf(
                pal.primary.copy(alpha = 0.64f * tilt),
                Color.Transparent
            ),
            startX = cx + gap,
            endX = cx + gap + wingLen
        ),
        start = Offset(cx + gap, horizonY),
        end = Offset(cx + gap + wingLen, horizonY),
        strokeWidth = 1.8.dp.toPx()
    )

    // Center windshield aiming bracket (forward pitch indicator)
    val retW = 19.dp.toPx()
    val retDrop = 7.dp.toPx()
    scratchPath.reset()
    scratchPath.moveTo(cx - retW, horizonY)
    scratchPath.lineTo(cx - 7.dp.toPx(), horizonY)
    scratchPath.lineTo(cx, horizonY + retDrop)
    scratchPath.lineTo(cx + 7.dp.toPx(), horizonY)
    scratchPath.lineTo(cx + retW, horizonY)
    drawPath(
        path = scratchPath,
        color = pal.primary.copy(alpha = 0.90f * tilt),
        style = Stroke(width = 2.0.dp.toPx(), cap = StrokeCap.Round)
    )

    // 3. Prominent high-contrast Heading Compass Tape above the horizon
    val tapeY = (horizonY - 38.dp.toPx()).coerceAtLeast(52.dp.toPx())
    val tapeHalfW = (w * 0.44f).coerceAtMost(290.dp.toPx())
    val visibleSpanDeg = 100f // ±50° across tape
    val pxPerDeg = (tapeHalfW * 2f) / visibleSpanDeg
    val normHeading = ((headingDeg % 360f) + 360f) % 360f

    // Subtle dark backing strip so the compass grid pops sharply against sky & roads
    drawRect(
        brush = Brush.verticalGradient(
            colorStops = arrayOf(
                0.0f to Color.Transparent,
                0.28f to Color.Black.copy(alpha = 0.46f * tilt),
                0.78f to Color.Black.copy(alpha = 0.46f * tilt),
                1.0f to Color.Transparent
            ),
            startY = tapeY - 34.dp.toPx(),
            endY = tapeY + 28.dp.toPx()
        ),
        topLeft = Offset(cx - tapeHalfW, tapeY - 34.dp.toPx()),
        size = androidx.compose.ui.geometry.Size(tapeHalfW * 2f, 62.dp.toPx())
    )

    // Crisp horizontal compass baseline
    drawLine(
        brush = Brush.horizontalGradient(
            colors = listOf(
                Color.Transparent,
                pal.primary.copy(alpha = 0.72f * tilt),
                pal.primary.copy(alpha = 0.72f * tilt),
                Color.Transparent
            ),
            startX = cx - tapeHalfW,
            endX = cx + tapeHalfW
        ),
        start = Offset(cx - tapeHalfW, tapeY),
        end = Offset(cx + tapeHalfW, tapeY),
        strokeWidth = 1.8.dp.toPx()
    )

    val startTick = ((normHeading - visibleSpanDeg * 0.55f) / 5f).toInt() * 5
    val endTick = ((normHeading + visibleSpanDeg * 0.55f) / 5f).toInt() * 5 + 5
    val cardinalSize = 15.5f * density
    val interSize = 12.5f * density
    val labelBaseColor = pal.primary.toArgb()
    hudLabelPaint.setShadowLayer(4f * density, 0f, 0f, android.graphics.Color.BLACK)

    for (degRaw in startTick..endTick step 5) {
        val deltaDeg = degRaw - normHeading
        if (deltaDeg < -visibleSpanDeg * 0.52f || deltaDeg > visibleSpanDeg * 0.52f) continue
        val tx = cx + deltaDeg * pxPerDeg
        val edgeFade = (1f - (kotlin.math.abs(deltaDeg) / (visibleSpanDeg * 0.52f))).coerceIn(0f, 1f)
        // Keep central ~70% of the tape bright & sharp, fading smoothly only at outer edges
        val alpha = (edgeFade * 1.45f).coerceIn(0f, 1f) * tilt
        val wrapped = ((degRaw % 360) + 360) % 360
        val isCardinal = wrapped % 90 == 0
        val isMajor = wrapped % 15 == 0
        val tickH = when {
            isCardinal -> 14.dp.toPx()
            isMajor -> 10.dp.toPx()
            else -> 5.5.dp.toPx()
        }
        val tickAlpha = when {
            isCardinal -> 1.0f
            isMajor -> 0.90f
            else -> 0.62f
        }
        drawLine(
            color = (if (isCardinal) pal.routeBright else pal.primary).copy(alpha = tickAlpha * alpha),
            start = Offset(tx, tapeY - tickH),
            end = Offset(tx, tapeY),
            strokeWidth = when {
                isCardinal -> 2.6.dp.toPx()
                isMajor -> 2.0.dp.toPx()
                else -> 1.3.dp.toPx()
            }
        )
        if (wrapped % 45 == 0) {
            val label = when (wrapped) {
                0 -> "N"
                45 -> "NE"
                90 -> "E"
                135 -> "SE"
                180 -> "S"
                225 -> "SW"
                270 -> "W"
                315 -> "NW"
                else -> ""
            }
            hudLabelPaint.textSize = if (isCardinal) cardinalSize else interSize
            hudLabelPaint.color = (if (isCardinal) pal.routeBright else pal.soft)
                .copy(alpha = (if (isCardinal) 1.0f else 0.92f) * alpha).toArgb()
            drawContext.canvas.nativeCanvas.drawText(
                label,
                tx,
                tapeY - (if (isCardinal) 17.5.dp.toPx() else 14.5.dp.toPx()),
                hudLabelPaint
            )
        }
    }
    hudLabelPaint.clearShadowLayer()
    hudLabelPaint.color = labelBaseColor

    // Larger center heading lubber caret + high-contrast framed degree readout badge
    scratchPath.reset()
    scratchPath.moveTo(cx, tapeY + 1.dp.toPx())
    scratchPath.lineTo(cx - 7.dp.toPx(), tapeY + 10.dp.toPx())
    scratchPath.lineTo(cx + 7.dp.toPx(), tapeY + 10.dp.toPx())
    scratchPath.close()
    drawPath(scratchPath, color = pal.routeBright.copy(alpha = 0.98f * tilt))

    val badgeW = 54.dp.toPx()
    val badgeH = 21.dp.toPx()
    val badgeTop = tapeY + 12.dp.toPx()
    val badgeCorner = androidx.compose.ui.geometry.CornerRadius(6.dp.toPx(), 6.dp.toPx())
    drawRoundRect(
        color = Color.Black.copy(alpha = 0.72f * tilt),
        topLeft = Offset(cx - badgeW * 0.5f, badgeTop),
        size = androidx.compose.ui.geometry.Size(badgeW, badgeH),
        cornerRadius = badgeCorner
    )
    drawRoundRect(
        color = pal.routeBright.copy(alpha = 0.85f * tilt),
        topLeft = Offset(cx - badgeW * 0.5f, badgeTop),
        size = androidx.compose.ui.geometry.Size(badgeW, badgeH),
        cornerRadius = badgeCorner,
        style = Stroke(width = 1.4.dp.toPx())
    )
    hudValuePaint.textSize = 13.5f * density
    hudValuePaint.isFakeBoldText = true
    hudValuePaint.color = pal.routeBright.copy(alpha = 1.0f * tilt).toArgb()
    drawContext.canvas.nativeCanvas.drawText(
        String.format(Locale.US, "%03d°", normHeading.roundToInt() % 360),
        cx,
        badgeTop + badgeH * 0.72f,
        hudValuePaint
    )

    // 4. Delicate left/right windshield frame alignment ticks
    val sideMargin = 16.dp.toPx()
    val cornerLen = 14.dp.toPx()
    val frameTop = (horizonY - 46.dp.toPx()).coerceAtLeast(18.dp.toPx())
    val frameBot = (horizonY + 86.dp.toPx()).coerceAtMost(h - 18.dp.toPx())
    val frameCol = pal.primary.copy(alpha = 0.30f * tilt)
    val fw = 1.2.dp.toPx()
    // Top-left & bottom-left brackets
    drawLine(frameCol, Offset(sideMargin, frameTop), Offset(sideMargin + cornerLen, frameTop), fw)
    drawLine(frameCol, Offset(sideMargin, frameTop), Offset(sideMargin, frameTop + cornerLen), fw)
    drawLine(frameCol, Offset(sideMargin, frameBot), Offset(sideMargin + cornerLen, frameBot), fw)
    drawLine(frameCol, Offset(sideMargin, frameBot), Offset(sideMargin, frameBot - cornerLen), fw)
    // Top-right & bottom-right brackets
    drawLine(frameCol, Offset(w - sideMargin, frameTop), Offset(w - sideMargin - cornerLen, frameTop), fw)
    drawLine(frameCol, Offset(w - sideMargin, frameTop), Offset(w - sideMargin, frameTop + cornerLen), fw)
    drawLine(frameCol, Offset(w - sideMargin, frameBot), Offset(w - sideMargin - cornerLen, frameBot), fw)
    drawLine(frameCol, Offset(w - sideMargin, frameBot), Offset(w - sideMargin, frameBot - cornerLen), fw)

    // Optional live roll/pitch tilt readout next to the horizon brackets
    if (showTiltReadout) {
        hudValuePaint.textSize = 10f * density
        hudValuePaint.isFakeBoldText = true
        hudValuePaint.color = pal.soft.copy(alpha = 0.88f * tilt).toArgb()
        drawContext.canvas.nativeCanvas.drawText(
            String.format(Locale.US, "R %+d°", rollDeg.roundToInt()),
            sideMargin + 22.dp.toPx(),
            frameBot - 6.dp.toPx(),
            hudValuePaint
        )
        drawContext.canvas.nativeCanvas.drawText(
            String.format(Locale.US, "P %+d°", pitchDeg.roundToInt()),
            w - sideMargin - 22.dp.toPx(),
            frameBot - 6.dp.toPx(),
            hudValuePaint
        )
    }
}
