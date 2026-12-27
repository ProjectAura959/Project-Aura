package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.model.AuraUiState
import com.example.model.DisplayMode
import com.example.model.RoadFetchStatus
import com.example.ui.theme.AuraBoxBg
import com.example.ui.theme.AuraPanelBg
import com.example.ui.theme.AuraRecGlow
import com.example.ui.theme.AuraRecRed
import com.example.ui.theme.AuraRecText
import com.example.ui.theme.AuraTileBg
import com.example.ui.theme.LocalAuraPalette
import com.example.util.GeoUtils
import kotlin.math.roundToInt

@Composable
fun AuraHudOverlay(
    state: AuraUiState,
    uiVisible: Boolean,
    onBumpUi: () -> Unit,
    onToggleMode: () -> Unit,
    onCenter: () -> Unit,
    onToggleAutoRotate: () -> Unit,
    onToggleHud: () -> Unit,
    onToggleCities: () -> Unit,
    onToggleRoads: () -> Unit,
    onOpenTracks: () -> Unit,
    onOpenCompass3D: () -> Unit,
    onZoomIn: () -> Unit,
    onZoomOut: () -> Unit,
    onOpenSatellites: () -> Unit,
    onToggleCoordFormat: () -> Unit,
    onToggleNavi: () -> Unit,
    onToggleRec: () -> Unit,
    onReverseRoute: () -> Unit,
    onExportGpx: () -> Unit,
    onRequestPermission: () -> Unit,
    modifier: Modifier = Modifier
) {
    val safeTopInsets = WindowInsets.statusBars.union(WindowInsets.displayCutout)
    val safeBottomInsets = WindowInsets.navigationBars.union(WindowInsets.displayCutout)
    val pal = LocalAuraPalette.current

    Box(modifier = modifier.fillMaxSize()) {
        // Always-visible top-right GNSS fix status dot
        val dotColor = if (state.gnss.hasFix) pal.primary else pal.noFixDot
        val dotCd = stringResource(
            if (state.gnss.hasFix) R.string.cd_fix_status_active else R.string.cd_fix_status_inactive
        )
        Box(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .windowInsetsPadding(safeTopInsets)
                .padding(top = 10.dp, end = 16.dp)
                .size(10.dp)
                .then(
                    if (state.gnss.hasFix) {
                        Modifier.shadow(8.dp, CircleShape, ambientColor = pal.glow, spotColor = pal.glow)
                    } else {
                        Modifier
                    }
                )
                .clip(CircleShape)
                .background(dotColor)
                .semantics { contentDescription = dotCd }
        )

        // Auto-hiding UI layer
        AnimatedVisibility(
            visible = uiVisible,
            enter = fadeIn(tween(260)),
            exit = fadeOut(tween(350)),
            modifier = Modifier.fillMaxSize()
        ) {
            Box(modifier = Modifier.fillMaxSize()) {
                // Top Control Stack
                Column(
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .fillMaxWidth()
                        .widthIn(max = 840.dp)
                        .windowInsetsPadding(safeTopInsets)
                        .padding(start = 12.dp, end = 12.dp, top = 28.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    // Toolbar row
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        HudChipButton(
                            label = stringResource(
                                if (state.displayMode == DisplayMode.EARTH) R.string.mode_earth else R.string.mode_radar
                            ),
                            active = true,
                            onClick = {
                                onBumpUi()
                                onToggleMode()
                            },
                            testTag = "mode_button"
                        )
                        HudChipButton(
                            label = stringResource(R.string.btn_car_view),
                            onClick = {
                                onBumpUi()
                                onCenter()
                            },
                            testTag = "center_button"
                        )
                        HudChipButton(
                            label = stringResource(R.string.btn_compass_3d),
                            onClick = {
                                onBumpUi()
                                onOpenCompass3D()
                            },
                            testTag = "globe_compass_button"
                        )
                        HudChipButton(
                            label = stringResource(R.string.btn_auto_rotate),
                            active = state.autoRotate,
                            onClick = {
                                onBumpUi()
                                onToggleAutoRotate()
                            },
                            testTag = "auto_rotate_button"
                        )
                        HudChipButton(
                            label = stringResource(R.string.btn_hud),
                            active = state.showHud,
                            onClick = {
                                onBumpUi()
                                onToggleHud()
                            },
                            testTag = "hud_toggle_button"
                        )
                        HudChipButton(
                            label = stringResource(R.string.btn_cities),
                            active = state.showCities,
                            onClick = {
                                onBumpUi()
                                onToggleCities()
                            },
                            testTag = "cities_toggle_button"
                        )
                        HudChipButton(
                            label = stringResource(R.string.btn_roads),
                            active = state.showRoads,
                            isLoading = state.roadFetchStatus is RoadFetchStatus.Loading,
                            onClick = {
                                onBumpUi()
                                onToggleRoads()
                            },
                            testTag = "roads_toggle_button"
                        )
                        HudChipButton(
                            label = if (state.savedTracks.isNotEmpty()) {
                                "${stringResource(R.string.btn_tracks)} (${state.savedTracks.size})"
                            } else {
                                stringResource(R.string.btn_tracks)
                            },
                            active = state.showTracksSheet,
                            onClick = {
                                onBumpUi()
                                onOpenTracks()
                            },
                            testTag = "tracks_button"
                        )
                        HudIconStepButton(
                            text = "-",
                            contentDesc = stringResource(R.string.cd_zoom_out),
                            onClick = {
                                onBumpUi()
                                onZoomOut()
                            },
                            testTag = "zoom_out_button"
                        )
                        HudReadoutPill(
                            text = "${(state.zoom * 100f).roundToInt()}%",
                            testTag = "zoom_value_text"
                        )
                        HudIconStepButton(
                            text = "+",
                            contentDesc = stringResource(R.string.cd_zoom_in),
                            onClick = {
                                onBumpUi()
                                onZoomIn()
                            },
                            testTag = "zoom_in_button"
                        )
                    }

                    // GNSS readout boxes (1 : 1.65 grid matching prototype)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        // Left: Visible satellites
                        GnssInfoBox(
                            label = stringResource(R.string.label_sat_visible),
                            value = state.gnss.satVisible.toString(),
                            sub = "użyte w fixie: ${state.gnss.satUsed}",
                            onClick = {
                                onBumpUi()
                                onOpenSatellites()
                            },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("satellites_box")
                        )

                        // Right: Coordinates (clickable DD/DMS or permission trigger)
                        val coordsText = if (state.gnss.hasFix && state.gnss.lat != null && state.gnss.lon != null) {
                            GeoUtils.formatCoord(state.gnss.lat, state.gnss.lon, state.useDms)
                        } else {
                            stringResource(R.string.no_coords_placeholder)
                        }
                        val metaText = when {
                            !state.hasLocationPermission -> stringResource(R.string.status_permission_needed)
                            state.gnss.hasFix -> {
                                val accTxt = state.gnss.accuracyM?.let { "±${it.roundToInt()} m" } ?: "dokł. --"
                                val fmt = if (state.useDms) "DMS" else "DD"
                                "fix GNSS · $accTxt · $fmt"
                            }
                            !state.gnss.isGpsEnabled -> "GPS wyłączony w systemie"
                            else -> stringResource(R.string.status_no_fix)
                        }

                        GnssInfoBox(
                            label = stringResource(R.string.label_position_gnss),
                            value = coordsText,
                            sub = metaText,
                            onClick = {
                                onBumpUi()
                                if (!state.hasLocationPermission) {
                                    onRequestPermission()
                                } else {
                                    onToggleCoordFormat()
                                }
                            },
                            modifier = Modifier
                                .weight(1.65f)
                                .testTag("position_box")
                        )
                    }

                    // Navigation bar row
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        HudChipButton(
                            label = if (state.isNaviActive) {
                                val stopBase = stringResource(R.string.btn_navi_stop)
                                if (state.destinationName != null) "$stopBase · ${state.destinationName}" else stopBase
                            } else {
                                stringResource(R.string.btn_navi_start)
                            },
                            active = state.isNaviActive,
                            onClick = {
                                onBumpUi()
                                onToggleNavi()
                            },
                            testTag = "navi_button"
                        )
                        HudChipButton(
                            label = if (state.isRecording) {
                                "${stringResource(R.string.btn_rec_stop)} (${state.currentTrack.size})"
                            } else {
                                stringResource(R.string.btn_rec_start)
                            },
                            isRecording = state.isRecording,
                            onClick = {
                                onBumpUi()
                                onToggleRec()
                            },
                            testTag = "record_button"
                        )
                        HudChipButton(
                            label = stringResource(R.string.btn_reverse),
                            active = state.isNaviActive && state.isRouteReversed,
                            onClick = {
                                onBumpUi()
                                onReverseRoute()
                            },
                            testTag = "reverse_route_button"
                        )
                        HudChipButton(
                            label = stringResource(R.string.btn_export_gpx),
                            onClick = {
                                onBumpUi()
                                onExportGpx()
                            },
                            testTag = "export_gpx_button"
                        )
                    }

                    // Compact permission action pill if location permission isn't granted yet
                    if (!state.hasLocationPermission) {
                        Surface(
                            onClick = {
                                onBumpUi()
                                onRequestPermission()
                            },
                            shape = RoundedCornerShape(12.dp),
                            color = AuraPanelBg,
                            border = BorderStroke(1.dp, pal.primary),
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("grant_permission_button")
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
                                    text = "${stringResource(R.string.btn_grant_location)} — zezwól na dostęp do sygnału GNSS",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = pal.textPrimary
                                )
                            }
                        }
                    }
                }

                // Bottom Telemetry HUD tiles
                AnimatedVisibility(
                    visible = state.showHud,
                    enter = fadeIn(tween(220)),
                    exit = fadeOut(tween(220)),
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .widthIn(max = 840.dp)
                        .windowInsetsPadding(safeBottomInsets)
                        .padding(start = 12.dp, end = 12.dp, bottom = 14.dp)
                ) {
                    val spd = if (state.gnss.speedKmh < 1.5f) 0 else state.gnss.speedKmh.roundToInt()
                    val accStr = state.gnss.accuracyM?.let { "${it.roundToInt()}m" } ?: "--m"

                    val (bearingText, distAccText) = if (
                        state.isNaviActive &&
                        state.activeRoute.isNotEmpty()
                    ) {
                        val target = state.activeRoute.getOrElse(state.routeIndex) { state.activeRoute.last() }
                        if (state.gnss.hasFix && state.gnss.lat != null && state.gnss.lon != null) {
                            val distM = GeoUtils.haversineMeters(
                                state.gnss.lat,
                                state.gnss.lon,
                                target.lat,
                                target.lon
                            )
                            val brg = GeoUtils.bearingDegrees(
                                state.gnss.lat,
                                state.gnss.lon,
                                target.lat,
                                target.lon
                            ).roundToInt()
                            "${brg}° CEL" to "${GeoUtils.formatDistance(distM)} / $accStr"
                        } else {
                            (state.destinationName ?: "CEL") to "brak fixa / $accStr"
                        }
                    } else if (state.isRecording && state.currentTrack.size >= 2) {
                        val brgStr = if (state.gnss.bearingDeg != null && spd > 2) {
                            "${state.gnss.bearingDeg.roundToInt()}°"
                        } else {
                            "---°"
                        }
                        val trackDist = GeoUtils.totalDistanceMeters(state.currentTrack)
                        brgStr to "${GeoUtils.formatDistance(trackDist)} / $accStr"
                    } else {
                        val brgStr = if (state.gnss.bearingDeg != null && spd > 2) {
                            "${state.gnss.bearingDeg.roundToInt()}°"
                        } else {
                            "---°"
                        }
                        brgStr to "-- / $accStr"
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        HudMetricTile(
                            label = stringResource(R.string.label_speed),
                            value = "$spd km/h",
                            modifier = Modifier
                                .weight(1f)
                                .testTag("hud_speed_tile")
                        )
                        HudMetricTile(
                            label = stringResource(R.string.label_bearing),
                            value = bearingText,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("hud_bearing_tile")
                        )
                        HudMetricTile(
                            label = stringResource(R.string.label_dist_acc),
                            value = distAccText,
                            modifier = Modifier
                                .weight(1.15f)
                                .testTag("hud_dist_acc_tile")
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun HudChipButton(
    label: String,
    onClick: () -> Unit,
    testTag: String,
    active: Boolean = false,
    isRecording: Boolean = false,
    isLoading: Boolean = false
) {
    val pal = LocalAuraPalette.current
    val borderColor = when {
        isRecording -> AuraRecRed
        active -> pal.primary
        else -> pal.line
    }
    val textColor = when {
        isRecording -> AuraRecText
        else -> pal.textPrimary
    }
    val bgColor = when {
        isRecording -> AuraRecGlow.copy(alpha = 0.25f)
        active -> pal.dim.copy(alpha = 0.45f)
        else -> AuraPanelBg
    }

    // Reserve 48.dp touch target height while drawing compact 34.dp pill visually
    Box(
        modifier = Modifier
            .heightIn(min = 48.dp)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = ripple(bounded = false, radius = 26.dp, color = pal.primary),
                onClick = onClick
            )
            .testTag(testTag),
        contentAlignment = Alignment.Center
    ) {
        Row(
            modifier = Modifier
                .clip(RoundedCornerShape(13.dp))
                .background(bgColor)
                .border(1.dp, borderColor, RoundedCornerShape(13.dp))
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            if (isLoading) {
                CircularProgressIndicator(
                    modifier = Modifier.size(11.dp),
                    color = pal.primary,
                    strokeWidth = 1.5.dp
                )
            }
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                color = textColor,
                maxLines = 1,
                softWrap = false
            )
        }
    }
}

@Composable
private fun HudIconStepButton(
    text: String,
    contentDesc: String,
    onClick: () -> Unit,
    testTag: String
) {
    val pal = LocalAuraPalette.current
    Box(
        modifier = Modifier
            .size(48.dp)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = ripple(bounded = false, radius = 24.dp, color = pal.primary),
                onClick = onClick
            )
            .semantics { contentDescription = contentDesc }
            .testTag(testTag),
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(13.dp))
                .background(AuraPanelBg)
                .border(1.dp, pal.line, RoundedCornerShape(13.dp))
                .padding(horizontal = 13.dp, vertical = 8.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = text,
                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                color = pal.textPrimary
            )
        }
    }
}

@Composable
private fun HudReadoutPill(text: String, testTag: String) {
    val pal = LocalAuraPalette.current
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(13.dp))
            .background(AuraPanelBg)
            .border(1.dp, pal.line, RoundedCornerShape(13.dp))
            .padding(horizontal = 10.dp, vertical = 8.dp)
            .testTag(testTag),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelLarge,
            color = pal.textPrimary,
            maxLines = 1
        )
    }
}

@Composable
private fun GnssInfoBox(
    label: String,
    value: String,
    sub: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val pal = LocalAuraPalette.current
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(12.dp),
        color = AuraBoxBg,
        border = BorderStroke(1.dp, pal.line),
        modifier = modifier.heightIn(min = 56.dp)
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = pal.textMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = value,
                style = MaterialTheme.typography.titleSmall.copy(fontSize = 12.5.sp),
                color = pal.primary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = sub,
                style = MaterialTheme.typography.labelSmall,
                color = pal.textSubtle,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun HudMetricTile(
    label: String,
    value: String,
    modifier: Modifier = Modifier
) {
    val pal = LocalAuraPalette.current
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(AuraTileBg)
            .border(1.dp, pal.borderDim, RoundedCornerShape(12.dp))
            .padding(horizontal = 9.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = pal.textSubtle,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            text = value,
            style = MaterialTheme.typography.titleSmall,
            color = pal.primary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}
