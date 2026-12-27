package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AltRoute
import androidx.compose.material.icons.outlined.CenterFocusStrong
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.CloudDownload
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Explore
import androidx.compose.material.icons.outlined.FiberManualRecord
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Landscape
import androidx.compose.material.icons.outlined.Menu
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.Public
import androidx.compose.material.icons.outlined.Stop
import androidx.compose.material.icons.outlined.SwapHoriz
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.model.AuraUiState
import com.example.ui.theme.AppColorTheme
import com.example.ui.theme.AuraRecGlow
import com.example.ui.theme.AuraRecRed
import com.example.ui.theme.AuraRecText
import com.example.ui.theme.LocalAuraPalette
import com.example.ui.theme.paletteForTheme

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NavMenuSheet(
    state: AuraUiState,
    onDismiss: () -> Unit,
    onSelectTheme: (AppColorTheme) -> Unit,
    onOpenRouteOptions: () -> Unit,
    onOpenCompass3D: () -> Unit,
    onSwitchToGlobe: () -> Unit,
    onToggleRec: () -> Unit,
    onReverseRoute: () -> Unit,
    onOpenTracks: () -> Unit,
    onOpenOfflineMaps: () -> Unit,
    onToggleHorizonTilt: () -> Unit,
    onCalibrateSensors: () -> Unit,
    onExportGpx: () -> Unit
) {
    val pal = LocalAuraPalette.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = pal.surfaceSheet,
        contentColor = pal.textPrimary
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .padding(bottom = 26.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Menu,
                        contentDescription = null,
                        tint = pal.primary,
                        modifier = Modifier.size(20.dp)
                    )
                    Text(
                        text = stringResource(R.string.menu_title),
                        style = MaterialTheme.typography.titleMedium,
                        color = pal.textPrimary
                    )
                }
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier.testTag("nav_menu_close")
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Close,
                        contentDescription = stringResource(R.string.cd_close_sheet),
                        tint = pal.textSubtle
                    )
                }
            }

            // Color Theme Selector (Green / Amber / White)
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Palette,
                        contentDescription = null,
                        tint = pal.textSubtle,
                        modifier = Modifier.size(15.dp)
                    )
                    Text(
                        text = stringResource(R.string.menu_color_section),
                        style = MaterialTheme.typography.labelSmall,
                        color = pal.textSubtle
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    AppColorTheme.entries.forEach { theme ->
                        val previewPal = paletteForTheme(theme)
                        val selected = state.colorTheme == theme
                        Surface(
                            onClick = { onSelectTheme(theme) },
                            shape = RoundedCornerShape(12.dp),
                            color = if (selected) previewPal.dim.copy(alpha = 0.45f) else pal.surfaceElevated,
                            border = BorderStroke(
                                width = if (selected) 1.5.dp else 1.dp,
                                color = if (selected) previewPal.routeBright else pal.borderDim
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 54.dp)
                                .testTag("theme_option_${theme.storageKey}")
                        ) {
                            Column(
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 10.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Box(
                                        modifier = Modifier
                                            .size(11.dp)
                                            .clip(CircleShape)
                                            .background(previewPal.primary)
                                    )
                                    Box(
                                        modifier = Modifier
                                            .size(11.dp)
                                            .clip(CircleShape)
                                            .background(previewPal.routeBright)
                                            .border(0.5.dp, pal.textPrimary.copy(alpha = 0.35f), CircleShape)
                                    )
                                }
                                Text(
                                    text = theme.label,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = if (selected) previewPal.routeBright else pal.textPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }

            HorizontalDivider(color = pal.borderDim)

            // Hidden Bottom Actions organized cleanly in a 2-column grid
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    MenuActionCard(
                        label = stringResource(R.string.btn_compass_3d),
                        icon = Icons.Outlined.Explore,
                        onClick = {
                            onDismiss()
                            onOpenCompass3D()
                        },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("menu_compass_button")
                    )
                    MenuActionCard(
                        label = stringResource(R.string.btn_globe_view),
                        icon = Icons.Outlined.Public,
                        onClick = {
                            onDismiss()
                            onSwitchToGlobe()
                        },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("menu_globe_button")
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    MenuActionCard(
                        label = stringResource(R.string.btn_route_options),
                        icon = Icons.Outlined.AltRoute,
                        enabled = state.isNaviActive,
                        onClick = {
                            onDismiss()
                            onOpenRouteOptions()
                        },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("menu_route_options_button")
                    )
                    MenuActionCard(
                        label = if (state.isRecording) {
                            "STOP REC (${state.currentTrack.size})"
                        } else {
                            "Zapis trasy"
                        },
                        icon = if (state.isRecording) Icons.Outlined.Stop else Icons.Outlined.FiberManualRecord,
                        isAlert = state.isRecording,
                        onClick = {
                            onDismiss()
                            onToggleRec()
                        },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("menu_record_button")
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    MenuActionCard(
                        label = "Odwróć trasę",
                        icon = Icons.Outlined.SwapHoriz,
                        onClick = {
                            onDismiss()
                            onReverseRoute()
                        },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("menu_reverse_button")
                    )
                    MenuActionCard(
                        label = if (state.savedTracks.isNotEmpty()) {
                            "Archiwum (${state.savedTracks.size})"
                        } else {
                            "Archiwum tras"
                        },
                        icon = Icons.Outlined.History,
                        onClick = {
                            onDismiss()
                            onOpenTracks()
                        },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("menu_tracks_button")
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    MenuActionCard(
                        label = stringResource(
                            if (state.horizonTiltEnabled) R.string.btn_horizon_tilt_on else R.string.btn_horizon_tilt_off
                        ),
                        icon = Icons.Outlined.Landscape,
                        enabled = state.compass.hasHorizonSensor,
                        onClick = onToggleHorizonTilt,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("menu_horizon_toggle_button")
                    )
                    MenuActionCard(
                        label = stringResource(R.string.btn_calibrate_sensors),
                        icon = Icons.Outlined.CenterFocusStrong,
                        enabled = state.compass.hasHorizonSensor || state.compass.hasSensorData || state.compass.hasMagnetometer,
                        onClick = {
                            onCalibrateSensors()
                            onDismiss()
                        },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("menu_calibrate_sensors_button")
                    )
                }

                val downloadedCountries = state.offlinePacks.count { it.isDownloaded }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    MenuActionCard(
                        label = if (downloadedCountries > 0) {
                            "${stringResource(R.string.btn_offline_maps)} ($downloadedCountries)"
                        } else {
                            stringResource(R.string.btn_offline_maps)
                        },
                        icon = Icons.Outlined.CloudDownload,
                        onClick = {
                            onDismiss()
                            onOpenOfflineMaps()
                        },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("menu_offline_maps_button")
                    )
                    MenuActionCard(
                        label = "Eksport GPX",
                        icon = Icons.Outlined.Download,
                        onClick = {
                            onDismiss()
                            onExportGpx()
                        },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("menu_export_gpx_button")
                    )
                }
            }
        }
    }
}

@Composable
private fun MenuActionCard(
    label: String,
    icon: ImageVector,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    isAlert: Boolean = false
) {
    val pal = LocalAuraPalette.current
    val borderColor = when {
        isAlert -> AuraRecRed
        !enabled -> pal.borderDim.copy(alpha = 0.5f)
        else -> pal.line
    }
    val bgColor = when {
        isAlert -> AuraRecGlow.copy(alpha = 0.25f)
        else -> pal.surfaceElevated
    }
    val fgColor = when {
        isAlert -> AuraRecText
        !enabled -> pal.textMuted.copy(alpha = 0.45f)
        else -> pal.textPrimary
    }
    val iconColor = when {
        isAlert -> AuraRecRed
        !enabled -> pal.textMuted.copy(alpha = 0.45f)
        else -> pal.primary
    }

    Surface(
        onClick = onClick,
        enabled = enabled,
        shape = RoundedCornerShape(13.dp),
        color = bgColor,
        border = BorderStroke(1.dp, borderColor),
        modifier = modifier.heightIn(min = 52.dp)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(9.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = iconColor,
                modifier = Modifier.size(19.dp)
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                color = fgColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
