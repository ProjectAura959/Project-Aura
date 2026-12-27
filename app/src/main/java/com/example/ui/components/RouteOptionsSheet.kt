package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AltRoute
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Navigation
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.model.DrivingRoute
import com.example.model.RouteOptions
import com.example.ui.theme.AuraAmberWarn
import com.example.ui.theme.AuraVoidBlack
import com.example.ui.theme.LocalAuraPalette
import com.example.util.GeoUtils

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RouteOptionsSheet(
    destinationName: String?,
    options: RouteOptions,
    routes: List<DrivingRoute>,
    selectedIndex: Int,
    isLoading: Boolean,
    onDismiss: () -> Unit,
    onToggleAvoidMotorways: () -> Unit,
    onToggleAvoidTolls: () -> Unit,
    onToggleAvoidFerries: () -> Unit,
    onSelectRoute: (Int) -> Unit,
    onConfirmRoute: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val pal = LocalAuraPalette.current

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
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.AltRoute,
                        contentDescription = null,
                        tint = pal.primary,
                        modifier = Modifier.size(20.dp)
                    )
                    Column {
                        Text(
                            text = stringResource(R.string.route_options_title),
                            style = MaterialTheme.typography.titleMedium,
                            color = pal.textPrimary
                        )
                        if (!destinationName.isNullOrBlank()) {
                            Text(
                                text = "Cel: $destinationName",
                                style = MaterialTheme.typography.labelSmall,
                                color = pal.primary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier.testTag("route_options_close")
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Close,
                        contentDescription = stringResource(R.string.cd_close_sheet),
                        tint = pal.textSubtle
                    )
                }
            }

            // Avoidance filter chips
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                RouteAvoidChip(
                    label = stringResource(R.string.avoid_motorways),
                    selected = options.avoidMotorways,
                    onClick = onToggleAvoidMotorways,
                    testTag = "avoid_motorways_chip"
                )
                RouteAvoidChip(
                    label = stringResource(R.string.avoid_tolls),
                    selected = options.avoidTolls,
                    onClick = onToggleAvoidTolls,
                    testTag = "avoid_tolls_chip"
                )
                RouteAvoidChip(
                    label = stringResource(R.string.avoid_ferries),
                    selected = options.avoidFerries,
                    onClick = onToggleAvoidFerries,
                    testTag = "avoid_ferries_chip"
                )
            }

            HorizontalDivider(color = pal.borderDim)

            if (isLoading) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 24.dp),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(22.dp),
                        color = pal.primary,
                        strokeWidth = 2.dp
                    )
                    Text(
                        text = "   Obliczanie tras alternatywnych…",
                        style = MaterialTheme.typography.labelLarge,
                        color = pal.textPrimary
                    )
                }
            } else if (routes.isEmpty()) {
                Text(
                    text = "Wybierz cel przez START NAVI, aby zobaczyć trasy alternatywne.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = pal.textSubtle,
                    modifier = Modifier.padding(vertical = 18.dp)
                )
            } else {
                val note = routes.firstOrNull()?.excludeAppliedNote
                if (!note.isNullOrBlank()) {
                    Text(
                        text = note,
                        style = MaterialTheme.typography.labelSmall,
                        color = AuraAmberWarn
                    )
                }

                val shortestIdx = routes.indices.minByOrNull { routes[it].totalDistanceMeters } ?: 0
                val fastestIdx = routes.indices.minByOrNull { routes[it].totalDurationSeconds } ?: 0

                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 280.dp),
                    contentPadding = PaddingValues(vertical = 2.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    itemsIndexed(routes) { idx, route ->
                        val isSelected = idx == selectedIndex
                        val badge = when {
                            idx == fastestIdx && idx == shortestIdx -> "NAJSZYBSZA · NAJKRÓTSZA"
                            idx == fastestIdx -> "NAJSZYBSZA"
                            idx == shortestIdx -> "NAJKRÓTSZA"
                            else -> "ALTERNATYWA ${idx + 1}"
                        }
                        Surface(
                            onClick = { onSelectRoute(idx) },
                            shape = RoundedCornerShape(14.dp),
                            color = if (isSelected) pal.dim.copy(alpha = 0.45f) else pal.surfaceElevated,
                            border = BorderStroke(
                                width = if (isSelected) 1.6.dp else 1.dp,
                                color = if (isSelected) pal.routeBright else pal.borderDim
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("route_option_card_$idx")
                        ) {
                            Column(
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = badge,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (isSelected) pal.routeBright else pal.primary
                                    )
                                    Text(
                                        text = when {
                                            route.isOfflineFallback -> "OFFLINE"
                                            route.usesMotorway -> "AUTOSTRADA"
                                            else -> "BEZ AUTOSTRAD"
                                        },
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (route.usesMotorway) AuraAmberWarn else pal.routeBright
                                    )
                                }
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "${GeoUtils.formatDrivingDuration(route.totalDurationSeconds)} · ${GeoUtils.formatDistance(route.totalDistanceMeters)}",
                                        style = MaterialTheme.typography.titleSmall,
                                        color = pal.textPrimary
                                    )
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Text(
                                            text = "META ${GeoUtils.formatEtaClock(route.totalDurationSeconds)}",
                                            style = MaterialTheme.typography.labelMedium,
                                            color = pal.textSubtle
                                        )
                                        if (isSelected) {
                                            Icon(
                                                imageVector = Icons.Outlined.CheckCircle,
                                                contentDescription = null,
                                                tint = pal.routeBright,
                                                modifier = Modifier.size(16.dp)
                                            )
                                        }
                                    }
                                }
                                if (route.summary.isNotBlank()) {
                                    Text(
                                        text = route.summary,
                                        style = MaterialTheme.typography.labelMedium,
                                        color = pal.textSubtle,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                }

                Button(
                    onClick = onConfirmRoute,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = pal.primary,
                        contentColor = AuraVoidBlack
                    ),
                    shape = RoundedCornerShape(13.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 50.dp)
                        .testTag("confirm_route_button")
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Navigation,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = "  ${stringResource(R.string.btn_drive_selected_route)}",
                        style = MaterialTheme.typography.labelLarge
                    )
                }
            }
        }
    }
}

@Composable
private fun RouteAvoidChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    testTag: String
) {
    val pal = LocalAuraPalette.current
    FilterChip(
        selected = selected,
        onClick = onClick,
        label = {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                maxLines = 1
            )
        },
        colors = FilterChipDefaults.filterChipColors(
            containerColor = pal.surfaceElevated,
            labelColor = pal.textPrimary,
            selectedContainerColor = pal.dim.copy(alpha = 0.65f),
            selectedLabelColor = pal.routeBright
        ),
        border = FilterChipDefaults.filterChipBorder(
            enabled = true,
            selected = selected,
            borderColor = pal.line,
            selectedBorderColor = pal.primary
        ),
        modifier = Modifier
            .heightIn(min = 48.dp)
            .testTag(testTag)
    )
}
