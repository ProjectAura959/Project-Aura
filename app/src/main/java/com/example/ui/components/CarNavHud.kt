package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.VolumeOff
import androidx.compose.material.icons.automirrored.outlined.VolumeUp
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.ArrowUpward
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Flag
import androidx.compose.material.icons.outlined.Fullscreen
import androidx.compose.material.icons.outlined.Menu
import androidx.compose.material.icons.outlined.MyLocation
import androidx.compose.material.icons.outlined.Navigation
import androidx.compose.material.icons.outlined.Remove
import androidx.compose.material.icons.outlined.RoundaboutRight
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.outlined.TurnLeft
import androidx.compose.material.icons.outlined.TurnRight
import androidx.compose.material.icons.outlined.TurnSharpLeft
import androidx.compose.material.icons.outlined.TurnSharpRight
import androidx.compose.material.icons.outlined.TurnSlightLeft
import androidx.compose.material.icons.outlined.TurnSlightRight
import androidx.compose.material.icons.outlined.UTurnLeft
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.model.AuraUiState
import com.example.model.ManeuverType
import com.example.model.RoadFetchStatus
import com.example.ui.theme.AuraBoxBg
import com.example.ui.theme.AuraPanelBg
import com.example.ui.theme.AuraRecRed
import com.example.ui.theme.LocalAuraPalette
import com.example.ui.theme.Michroma
import com.example.util.GeoUtils
import java.util.Locale
import kotlin.math.roundToInt

private fun maneuverIcon(type: ManeuverType): ImageVector = when (type) {
    ManeuverType.TURN_LEFT -> Icons.Outlined.TurnLeft
    ManeuverType.TURN_RIGHT -> Icons.Outlined.TurnRight
    ManeuverType.SLIGHT_LEFT -> Icons.Outlined.TurnSlightLeft
    ManeuverType.SLIGHT_RIGHT -> Icons.Outlined.TurnSlightRight
    ManeuverType.SHARP_LEFT -> Icons.Outlined.TurnSharpLeft
    ManeuverType.SHARP_RIGHT -> Icons.Outlined.TurnSharpRight
    ManeuverType.UTURN -> Icons.Outlined.UTurnLeft
    ManeuverType.ROUNDABOUT -> Icons.Outlined.RoundaboutRight
    ManeuverType.ARRIVE -> Icons.Outlined.Flag
    else -> Icons.Outlined.ArrowUpward
}

@Composable
fun CarNavHud(
    state: AuraUiState,
    onOpenCitySearch: () -> Unit,
    onStopNavi: () -> Unit,
    onOpenMenu: () -> Unit,
    onToggle3dMode: () -> Unit,
    onToggleHeadingUp: () -> Unit,
    onToggleVoice: () -> Unit,
    onRecenterCar: () -> Unit,
    onZoomIn: () -> Unit,
    onZoomOut: () -> Unit,
    onOpenSatellites: () -> Unit,
    onToggleCoordFormat: () -> Unit,
    onRequestPermission: () -> Unit,
    isFullscreen: Boolean,
    onToggleFullscreen: () -> Unit,
    onToggleTopSpeedo: () -> Unit,
    modifier: Modifier = Modifier
) {
    val pal = LocalAuraPalette.current
    val safeTopInsets = WindowInsets.statusBars.union(WindowInsets.displayCutout)
    val safeBottomInsets = WindowInsets.navigationBars.union(WindowInsets.displayCutout)
    var toolsExpanded by rememberSaveable { mutableStateOf(false) }
    val currentOnToggleFullscreen by rememberUpdatedState(onToggleFullscreen)

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .then(
                if (isFullscreen) {
                    Modifier.pointerInput(Unit) {
                        detectTapGestures {
                            currentOnToggleFullscreen()
                        }
                    }
                } else Modifier
            )
    ) {
        val isLandscape = maxWidth > maxHeight
        val spd = if (state.gnss.speedKmh < 1.5f) 0 else state.gnss.speedKmh.roundToInt()
        val topSpeedoWidth = (maxWidth * (4f / 9f)).coerceAtMost(if (isLandscape) 420.dp else 280.dp)

        // TOP: Turn-by-turn maneuver banner OR cruising status bar
        AnimatedVisibility(
            visible = !isFullscreen,
            enter = fadeIn(animationSpec = tween(220)),
            exit = fadeOut(animationSpec = tween(220)),
            modifier = Modifier
                .align(if (isLandscape) Alignment.TopStart else Alignment.TopCenter)
                .fillMaxWidth()
                .widthIn(max = if (isLandscape) 480.dp else 840.dp)
        ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .windowInsetsPadding(safeTopInsets)
                .padding(horizontal = 12.dp, vertical = if (isLandscape) 6.dp else 10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            if (state.isNaviActive) {
                val route = state.drivingRoute
                val step = route?.steps?.getOrNull(state.currentStepIndex)
                val destPt = state.destinationPoint ?: state.activeRoute.lastOrNull()
                val stepDistM = when {
                    step != null && state.gnss.hasFix && state.gnss.lat != null && state.gnss.lon != null ->
                        GeoUtils.haversineMeters(
                            state.gnss.lat,
                            state.gnss.lon,
                            step.location.lat,
                            step.location.lon
                        )
                    step != null -> step.distanceFromStartStepM
                    destPt != null && state.gnss.hasFix && state.gnss.lat != null && state.gnss.lon != null ->
                        GeoUtils.haversineMeters(
                            state.gnss.lat,
                            state.gnss.lon,
                            destPt.lat,
                            destPt.lon
                        )
                    else -> null
                }

                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = AuraPanelBg,
                    border = BorderStroke(1.5.dp, pal.primary),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("maneuver_banner")
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(54.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(pal.dim.copy(alpha = 0.55f))
                                .border(1.dp, pal.primary, RoundedCornerShape(12.dp)),
                            contentAlignment = Alignment.Center
                        ) {
                            if (state.isRouteLoading) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(24.dp),
                                    color = pal.routeBright,
                                    strokeWidth = 2.dp
                                )
                            } else {
                                Icon(
                                    imageVector = maneuverIcon(step?.maneuverType ?: ManeuverType.STRAIGHT),
                                    contentDescription = null,
                                    tint = pal.primary,
                                    modifier = Modifier.size(32.dp)
                                )
                            }
                        }

                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            val distHeadline = when {
                                state.isRouteLoading -> "Wyznaczanie trasy…"
                                stepDistM != null -> GeoUtils.formatDistance(stepDistM)
                                else -> state.destinationName ?: "CEL"
                            }
                            Text(
                                text = distHeadline,
                                style = MaterialTheme.typography.displaySmall.copy(fontSize = 22.sp),
                                color = pal.primary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            val instr = when {
                                state.isRouteLoading -> "Łączenie z routingiem drogowym"
                                step != null -> step.instruction
                                route?.isOfflineFallback == true -> "Kierunek na: ${state.destinationName ?: "cel"}"
                                else -> "Nawigacja aktywna"
                            }
                            Text(
                                text = instr,
                                style = MaterialTheme.typography.titleSmall,
                                color = pal.textPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            val sub = when {
                                step != null && step.streetName.isNotBlank() -> step.streetName
                                route?.isOfflineFallback == true -> "tryb offline · linia prosta"
                                state.destinationName != null -> "Cel: ${state.destinationName}"
                                else -> null
                            }
                            if (sub != null) {
                                Text(
                                    text = sub,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = pal.textSubtle,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            } else {
                // Free-drive cruising top strip
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(
                        onClick = onOpenSatellites,
                        shape = RoundedCornerShape(12.dp),
                        color = AuraBoxBg,
                        border = BorderStroke(1.dp, pal.line),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("car_satellites_pill")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(9.dp)
                                    .clip(CircleShape)
                                    .background(if (state.gnss.hasFix) pal.primary else pal.noFixDot)
                            )
                            Text(
                                text = "GNSS ${state.gnss.satUsed}/${state.gnss.satVisible}",
                                style = MaterialTheme.typography.labelLarge,
                                color = pal.primary
                            )
                        }
                    }

                    val coordsOrPrompt = when {
                        !state.hasLocationPermission -> stringResource(R.string.status_permission_needed)
                        state.gnss.hasFix && state.gnss.lat != null && state.gnss.lon != null ->
                            GeoUtils.formatCoord(state.gnss.lat, state.gnss.lon, state.useDms)
                        !state.gnss.isGpsEnabled -> "GPS wyłączony"
                        else -> "Szukam fixa GNSS…"
                    }

                    Surface(
                        onClick = {
                            if (!state.hasLocationPermission) onRequestPermission() else onToggleCoordFormat()
                        },
                        shape = RoundedCornerShape(12.dp),
                        color = AuraBoxBg,
                        border = BorderStroke(1.dp, pal.line),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("car_position_pill")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = coordsOrPrompt,
                                style = MaterialTheme.typography.labelLarge,
                                color = pal.textPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            if (state.roadFetchStatus is RoadFetchStatus.Loading) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(14.dp),
                                    color = pal.primary,
                                    strokeWidth = 1.6.dp
                                )
                            }
                        }
                    }
                }
            }

            if (!isLandscape) {
                TopAlienSpeedometer(
                    speedKmh = spd,
                    enabled = state.topSpeedoEnabled,
                    width = topSpeedoWidth,
                    compact = false,
                    onToggle = onToggleTopSpeedo,
                    modifier = Modifier.align(Alignment.CenterHorizontally)
                )
            }

            if (!state.hasLocationPermission) {
                Surface(
                    onClick = onRequestPermission,
                    shape = RoundedCornerShape(12.dp),
                    color = AuraPanelBg,
                    border = BorderStroke(1.dp, pal.primary),
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("car_grant_permission_button")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .clip(CircleShape)
                                .background(pal.primary)
                        )
                        Text(
                            text = "${stringResource(R.string.btn_grant_location)} — wymagane do nawigacji samochodowej",
                            style = MaterialTheme.typography.labelLarge,
                            color = pal.textPrimary
                        )
                    }
                }
            }
        }
        }

        // LANDSCAPE: Centered 1/3-width alien-font speedometer beneath the top-start boxes
        if (isLandscape) {
            AnimatedVisibility(
                visible = !isFullscreen,
                enter = fadeIn(animationSpec = tween(220)),
                exit = fadeOut(animationSpec = tween(220)),
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .windowInsetsPadding(safeTopInsets)
                    .padding(top = if (state.isNaviActive) 92.dp else 62.dp)
            ) {
                TopAlienSpeedometer(
                    speedKmh = spd,
                    enabled = state.topSpeedoEnabled,
                    width = topSpeedoWidth,
                    compact = true,
                    onToggle = onToggleTopSpeedo
                )
            }
        }

        // BOTTOM: Telemetry + ultra-clean 2-button bar (compact single row in landscape!)
        AnimatedVisibility(
            visible = !isFullscreen,
            enter = fadeIn(animationSpec = tween(220)),
            exit = fadeOut(animationSpec = tween(220)),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .widthIn(max = if (isLandscape) 960.dp else 840.dp)
        ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .windowInsetsPadding(safeBottomInsets)
                .padding(horizontal = 12.dp, vertical = if (isLandscape) 8.dp else 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (!state.followCar) {
                Surface(
                    onClick = onRecenterCar,
                    shape = RoundedCornerShape(14.dp),
                    color = AuraPanelBg,
                    border = BorderStroke(1.5.dp, pal.primary),
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("recenter_car_button")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.MyLocation,
                            contentDescription = null,
                            tint = pal.primary,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = stringResource(R.string.btn_recenter_car),
                            style = MaterialTheme.typography.labelLarge,
                            color = pal.primary
                        )
                    }
                }
            }

            if (isLandscape) {
                // Single compact dashboard row in landscape so the 3D road stays wide open
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = AuraPanelBg,
                        border = BorderStroke(1.dp, pal.line),
                        modifier = Modifier.weight(1.25f)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Column(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(9.dp))
                                    .background(pal.surfaceElevated)
                                    .border(1.dp, pal.borderDim, RoundedCornerShape(9.dp))
                                    .padding(horizontal = 10.dp, vertical = 3.dp)
                                    .testTag("car_speedometer"),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Text(
                                    text = "$spd",
                                    style = MaterialTheme.typography.displaySmall.copy(
                                        fontSize = 22.sp,
                                        fontWeight = FontWeight.Bold
                                    ),
                                    color = pal.primary
                                )
                                Text(
                                    text = "km/h",
                                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp),
                                    color = pal.textMuted
                                )
                            }
                            GpsAccelBadge(
                                accelMs2 = state.gnss.accelMs2,
                                accelG = state.gnss.accelG,
                                hasEstimate = state.gnss.hasAccelEstimate,
                                compact = true
                            )
                            CockpitTelemetryRow(state = state, spd = spd, modifier = Modifier.weight(1f))
                        }
                    }

                    NaviActionButton(
                        state = state,
                        onOpenCitySearch = onOpenCitySearch,
                        onStopNavi = onStopNavi,
                        modifier = Modifier.weight(0.9f)
                    )

                    MenuActionButton(
                        isRecording = state.isRecording,
                        onOpenMenu = onOpenMenu
                    )
                }
            } else {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = AuraPanelBg,
                    border = BorderStroke(1.dp, pal.line),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Column(
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .background(pal.surfaceElevated)
                                .border(1.dp, pal.borderDim, RoundedCornerShape(10.dp))
                                .padding(horizontal = 12.dp, vertical = 6.dp)
                                .testTag("car_speedometer"),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Text(
                                text = "$spd",
                                style = MaterialTheme.typography.displaySmall.copy(
                                    fontSize = 28.sp,
                                    fontWeight = FontWeight.Bold
                                ),
                                color = pal.primary
                            )
                            Text(
                                text = "km/h",
                                style = MaterialTheme.typography.labelSmall,
                                color = pal.textMuted
                            )
                        }
                        GpsAccelBadge(
                            accelMs2 = state.gnss.accelMs2,
                            accelG = state.gnss.accelG,
                            hasEstimate = state.gnss.hasAccelEstimate,
                            compact = false
                        )
                        CockpitTelemetryRow(state = state, spd = spd, modifier = Modifier.weight(1f))
                    }
                }

                // ONLY Start Navi & Menu on the bottom bar (all other actions live inside Menu!)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    NaviActionButton(
                        state = state,
                        onOpenCitySearch = onOpenCitySearch,
                        onStopNavi = onStopNavi,
                        modifier = Modifier.weight(1f)
                    )
                    MenuActionButton(
                        isRecording = state.isRecording,
                        onOpenMenu = onOpenMenu
                    )
                }
            }
        }
        }

        // RIGHT SIDE (drawn LAST so nothing can overlap it!): 3D/2D, heading-up, voice,
        // and ONE slide-out-to-center drawer holding Zoom + / Zoom - / Fullscreen
        AnimatedVisibility(
            visible = !isFullscreen,
            enter = fadeIn(animationSpec = tween(220)),
            exit = fadeOut(animationSpec = tween(220)),
            modifier = Modifier.align(if (isLandscape) Alignment.TopEnd else Alignment.CenterEnd)
        ) {
        Column(
            modifier = Modifier
                .windowInsetsPadding(WindowInsets.displayCutout.union(WindowInsets.navigationBars))
                .padding(
                    top = if (isLandscape) 10.dp else 0.dp,
                    end = 12.dp,
                    bottom = if (isLandscape) 68.dp else 96.dp
                ),
            verticalArrangement = Arrangement.spacedBy(if (isLandscape) 6.dp else 8.dp),
            horizontalAlignment = Alignment.End
        ) {
            Surface(
                onClick = onToggle3dMode,
                shape = RoundedCornerShape(12.dp),
                color = AuraPanelBg,
                border = BorderStroke(1.dp, if (state.car3dMode) pal.primary else pal.line),
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("car_3d_mode_toggle")
            ) {
                Box(
                    modifier = Modifier.padding(horizontal = 13.dp, vertical = 12.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = stringResource(if (state.car3dMode) R.string.btn_3d_mode else R.string.btn_2d_mode),
                        style = MaterialTheme.typography.labelLarge,
                        color = if (state.car3dMode) pal.primary else pal.textPrimary
                    )
                }
            }

            Surface(
                onClick = onToggleHeadingUp,
                shape = RoundedCornerShape(12.dp),
                color = AuraPanelBg,
                border = BorderStroke(1.dp, if (state.headingUp) pal.primary else pal.line),
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("heading_up_toggle")
            ) {
                Box(
                    modifier = Modifier.padding(horizontal = 11.dp, vertical = 12.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = stringResource(if (state.headingUp) R.string.btn_heading_up else R.string.btn_north_up),
                        style = MaterialTheme.typography.labelLarge,
                        color = if (state.headingUp) pal.primary else pal.textPrimary
                    )
                }
            }

            Surface(
                shape = RoundedCornerShape(12.dp),
                color = AuraPanelBg,
                border = BorderStroke(1.dp, if (state.voiceEnabled) pal.primary else pal.line)
            ) {
                IconButton(
                    onClick = onToggleVoice,
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("voice_toggle_button")
                ) {
                    Icon(
                        imageVector = if (state.voiceEnabled) {
                            Icons.AutoMirrored.Outlined.VolumeUp
                        } else {
                            Icons.AutoMirrored.Outlined.VolumeOff
                        },
                        contentDescription = stringResource(
                            if (state.voiceEnabled) R.string.btn_voice_on else R.string.btn_voice_off
                        ),
                        tint = if (state.voiceEnabled) pal.primary else pal.textSubtle
                    )
                }
            }

            // Collapsible horizontal drawer sliding out TOWARD THE CENTER containing Zoom + / - / Fullscreen
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                AnimatedVisibility(
                    visible = toolsExpanded,
                    enter = slideInHorizontally(
                        animationSpec = tween(200),
                        initialOffsetX = { it / 2 }
                    ) + fadeIn(animationSpec = tween(180)),
                    exit = slideOutHorizontally(
                        animationSpec = tween(160),
                        targetOffsetX = { it / 2 }
                    ) + fadeOut(animationSpec = tween(140))
                ) {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = AuraPanelBg,
                        border = BorderStroke(1.dp, pal.primary)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(2.dp),
                            modifier = Modifier.padding(horizontal = 2.dp)
                        ) {
                            IconButton(
                                onClick = onZoomIn,
                                modifier = Modifier
                                    .size(48.dp)
                                    .testTag("car_zoom_in")
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Add,
                                    contentDescription = stringResource(R.string.cd_zoom_in),
                                    tint = pal.textPrimary
                                )
                            }
                            IconButton(
                                onClick = onZoomOut,
                                modifier = Modifier
                                    .size(48.dp)
                                    .testTag("car_zoom_out")
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Remove,
                                    contentDescription = stringResource(R.string.cd_zoom_out),
                                    tint = pal.textPrimary
                                )
                            }
                            IconButton(
                                onClick = {
                                    toolsExpanded = false
                                    onToggleFullscreen()
                                },
                                modifier = Modifier
                                    .size(48.dp)
                                    .testTag("car_fullscreen_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Fullscreen,
                                    contentDescription = stringResource(R.string.cd_fullscreen),
                                    tint = pal.primary
                                )
                            }
                        }
                    }
                }

                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = AuraPanelBg,
                    border = BorderStroke(1.dp, if (toolsExpanded) pal.primary else pal.line)
                ) {
                    IconButton(
                        onClick = { toolsExpanded = !toolsExpanded },
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("car_tools_toggle")
                    ) {
                        Icon(
                            imageVector = if (toolsExpanded) Icons.Outlined.Close else Icons.Outlined.Tune,
                            contentDescription = stringResource(R.string.cd_tools_toggle),
                            tint = if (toolsExpanded) pal.primary else pal.textPrimary
                        )
                    }
                }
            }
        }
        }

        // FULLSCREEN: Top alien speedometer (+1/3 size) remains prominently available at top center
        AnimatedVisibility(
            visible = isFullscreen,
            enter = fadeIn(animationSpec = tween(220)),
            exit = fadeOut(animationSpec = tween(220)),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .windowInsetsPadding(safeTopInsets)
                .padding(top = 10.dp)
        ) {
            TopAlienSpeedometer(
                speedKmh = spd,
                enabled = state.topSpeedoEnabled,
                width = topSpeedoWidth,
                compact = isLandscape,
                onToggle = onToggleTopSpeedo
            )
        }
    }
}

@Composable
private fun CockpitTelemetryRow(
    state: AuraUiState,
    spd: Int,
    modifier: Modifier = Modifier
) {
    if (state.isNaviActive) {
        val route = state.drivingRoute
        val destPt = state.destinationPoint ?: state.activeRoute.lastOrNull()
        val directDist = if (destPt != null && state.gnss.hasFix && state.gnss.lat != null && state.gnss.lon != null) {
            GeoUtils.haversineMeters(state.gnss.lat, state.gnss.lon, destPt.lat, destPt.lon)
        } else {
            null
        }
        val totalDist = route?.totalDistanceMeters ?: directDist
        val totalDurSec = route?.totalDurationSeconds

        Row(
            modifier = modifier,
            horizontalArrangement = Arrangement.SpaceEvenly
        ) {
            CockpitStatCell(
                label = stringResource(R.string.label_remaining_dist),
                value = totalDist?.let { GeoUtils.formatDistance(it) } ?: "--"
            )
            CockpitStatCell(
                label = stringResource(R.string.label_remaining_time),
                value = totalDurSec?.let { GeoUtils.formatDrivingDuration(it) } ?: "--"
            )
            CockpitStatCell(
                label = stringResource(R.string.label_eta),
                value = totalDurSec?.let { GeoUtils.formatEtaClock(it) } ?: "--:--"
            )
        }
    } else {
        val brgStr = if (state.gnss.bearingDeg != null && spd > 2) {
            "${state.gnss.bearingDeg.roundToInt()}°"
        } else {
            "---°"
        }
        val accStr = state.gnss.accuracyM?.let { "±${it.roundToInt()}m" } ?: "--m"
        val distTrack = if (state.isRecording && state.currentTrack.size >= 2) {
            GeoUtils.formatDistance(GeoUtils.totalDistanceMeters(state.currentTrack))
        } else {
            GeoUtils.formatDistance(state.carMapHalfRangeM.toDouble())
        }

        Row(
            modifier = modifier,
            horizontalArrangement = Arrangement.SpaceEvenly
        ) {
            CockpitStatCell(label = "KURS", value = brgStr)
            CockpitStatCell(
                label = if (state.isRecording) "ŚLAD" else "ZASIĘG",
                value = distTrack
            )
            CockpitStatCell(label = "DOKŁ.", value = accStr)
        }
    }
}

@Composable
private fun NaviActionButton(
    state: AuraUiState,
    onOpenCitySearch: () -> Unit,
    onStopNavi: () -> Unit,
    modifier: Modifier = Modifier
) {
    val pal = LocalAuraPalette.current
    Box(
        modifier = modifier
            .heightIn(min = 50.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(pal.dim.copy(alpha = 0.55f))
            .border(1.5.dp, pal.primary, RoundedCornerShape(14.dp))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = ripple(color = pal.primary),
                onClick = if (state.isNaviActive) onStopNavi else onOpenCitySearch
            )
            .testTag("car_navi_button"),
        contentAlignment = Alignment.Center
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(
                imageVector = Icons.Outlined.Navigation,
                contentDescription = null,
                tint = pal.primary,
                modifier = Modifier.size(18.dp)
            )
            Text(
                text = if (state.isNaviActive) {
                    val stopBase = stringResource(R.string.btn_navi_stop)
                    if (state.destinationName != null) "$stopBase · ${state.destinationName}" else stopBase
                } else {
                    stringResource(R.string.btn_navi_start)
                },
                style = MaterialTheme.typography.labelLarge,
                color = pal.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun MenuActionButton(
    isRecording: Boolean,
    onOpenMenu: () -> Unit
) {
    val pal = LocalAuraPalette.current
    Box(
        modifier = Modifier
            .heightIn(min = 50.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(AuraPanelBg)
            .border(1.dp, if (isRecording) AuraRecRed else pal.line, RoundedCornerShape(14.dp))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = ripple(color = pal.primary),
                onClick = onOpenMenu
            )
            .testTag("car_menu_button"),
        contentAlignment = Alignment.Center
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (isRecording) {
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(AuraRecRed)
                )
            }
            Icon(
                imageVector = Icons.Outlined.Menu,
                contentDescription = stringResource(R.string.btn_menu),
                tint = pal.primary,
                modifier = Modifier.size(20.dp)
            )
            Text(
                text = stringResource(R.string.btn_menu),
                style = MaterialTheme.typography.labelLarge,
                color = pal.textPrimary,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun GpsAccelBadge(
    accelMs2: Float,
    accelG: Float,
    hasEstimate: Boolean,
    compact: Boolean
) {
    val pal = LocalAuraPalette.current
    val valueColor = when {
        !hasEstimate -> pal.textMuted
        accelMs2 <= -2.2f -> AuraRecRed
        accelMs2 >= 0.4f -> pal.routeBright
        else -> pal.textPrimary
    }
    val valueStr = if (hasEstimate) {
        String.format(Locale.US, "%+.1f", accelMs2)
    } else {
        "--"
    }
    val subStr = if (hasEstimate) {
        String.format(Locale.US, "%.2fG", kotlin.math.abs(accelG))
    } else {
        "m/s²"
    }

    Column(
        modifier = Modifier
            .clip(RoundedCornerShape(if (compact) 8.dp else 10.dp))
            .background(pal.surfaceElevated)
            .border(1.dp, pal.borderDim, RoundedCornerShape(if (compact) 8.dp else 10.dp))
            .padding(
                horizontal = if (compact) 7.dp else 9.dp,
                vertical = if (compact) 3.dp else 6.dp
            )
            .testTag("car_gps_accel"),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = stringResource(R.string.label_gps_accel),
            style = MaterialTheme.typography.labelSmall.copy(fontSize = if (compact) 7.5.sp else 8.5.sp),
            color = pal.textSubtle,
            maxLines = 1
        )
        Text(
            text = valueStr,
            style = MaterialTheme.typography.titleSmall.copy(
                fontSize = if (compact) 14.sp else 16.sp,
                fontWeight = FontWeight.Bold
            ),
            color = valueColor,
            maxLines = 1
        )
        Text(
            text = subStr,
            style = MaterialTheme.typography.labelSmall.copy(fontSize = if (compact) 8.sp else 9.sp),
            color = pal.textMuted,
            maxLines = 1
        )
    }
}

@Composable
private fun TopAlienSpeedometer(
    speedKmh: Int,
    enabled: Boolean,
    width: Dp,
    compact: Boolean,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier
) {
    val pal = LocalAuraPalette.current
    val desc = stringResource(
        if (enabled) R.string.cd_top_speedo_on else R.string.cd_top_speedo_off
    )
    val shape = RoundedCornerShape(14.dp)

    Box(
        modifier = modifier
            .width(width)
            .heightIn(min = if (compact) 54.dp else 64.dp)
            .alpha(if (enabled) 1f else 0.34f)
            .clip(shape)
            .background(if (enabled) AuraPanelBg.copy(alpha = 0.88f) else AuraBoxBg.copy(alpha = 0.45f))
            .border(
                width = if (enabled) 1.2.dp else 0.8.dp,
                color = if (enabled) pal.primary.copy(alpha = 0.78f) else pal.borderDim,
                shape = shape
            )
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = ripple(color = pal.primary),
                onClick = onToggle
            )
            .semantics { contentDescription = desc }
            .testTag("top_alien_speedometer")
            .padding(horizontal = 8.dp, vertical = if (compact) 5.dp else 7.dp),
        contentAlignment = Alignment.Center
    ) {
        if (enabled) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(0.dp)
            ) {
                Text(
                    text = "$speedKmh",
                    fontFamily = Michroma,
                    fontWeight = FontWeight.Normal,
                    fontSize = if (compact) 31.sp else 36.sp,
                    lineHeight = if (compact) 32.sp else 38.sp,
                    letterSpacing = 2.sp,
                    color = pal.routeBright,
                    maxLines = 1,
                    softWrap = false,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.graphicsLayer {
                        scaleX = 1.08f
                        scaleY = 0.74f
                    }
                )
                Text(
                    text = "KM/H",
                    fontFamily = Michroma,
                    fontSize = if (compact) 8.5.sp else 10.sp,
                    lineHeight = if (compact) 11.sp else 13.sp,
                    letterSpacing = 2.4.sp,
                    color = pal.textSubtle,
                    maxLines = 1,
                    softWrap = false,
                    textAlign = TextAlign.Center
                )
            }
        } else {
            Text(
                text = "KM/H OFF",
                fontFamily = Michroma,
                fontSize = 11.sp,
                letterSpacing = 1.8.sp,
                color = pal.textMuted,
                maxLines = 1,
                softWrap = false,
                textAlign = TextAlign.Center
            )
        }
    }
}

@Composable
private fun CockpitStatCell(label: String, value: String) {
    val pal = LocalAuraPalette.current
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = pal.textSubtle,
            maxLines = 1
        )
        Text(
            text = value,
            style = MaterialTheme.typography.titleSmall.copy(fontSize = 14.sp),
            color = pal.primary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}
