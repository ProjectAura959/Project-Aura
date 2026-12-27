package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.SatelliteAlt
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.model.GnssSnapshot
import com.example.ui.theme.LocalAuraPalette
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SatellitesSheet(
    gnss: GnssSnapshot,
    hasPermission: Boolean,
    onDismiss: () -> Unit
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
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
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
                        imageVector = Icons.Outlined.SatelliteAlt,
                        contentDescription = null,
                        tint = pal.primary,
                        modifier = Modifier.size(20.dp)
                    )
                    Text(
                        text = "Satelity GNSS (${gnss.satUsed}/${gnss.satVisible})",
                        style = MaterialTheme.typography.titleMedium,
                        color = pal.textPrimary
                    )
                }
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier.testTag("satellites_sheet_close")
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Close,
                        contentDescription = stringResource(R.string.cd_close_sheet),
                        tint = pal.textSubtle
                    )
                }
            }

            if (gnss.altitudeM != null || gnss.accuracyM != null) {
                val altStr = gnss.altitudeM?.let { "${it.roundToInt()} m n.p.m." } ?: "--"
                val accStr = gnss.accuracyM?.let { "±${it.roundToInt()} m" } ?: "--"
                Text(
                    text = "Wysokość: $altStr · Dokładność: $accStr · Źródło: ${gnss.provider ?: "--"}",
                    style = MaterialTheme.typography.labelMedium,
                    color = pal.textSubtle
                )
            }

            HorizontalDivider(color = pal.borderDim)

            if (gnss.satellites.isEmpty()) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 28.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.SatelliteAlt,
                        contentDescription = null,
                        tint = pal.primary.copy(alpha = 0.45f),
                        modifier = Modifier.size(34.dp)
                    )
                    Text(
                        text = if (!hasPermission) {
                            "Wymagana zgoda na lokalizację"
                        } else {
                            "Oczekiwanie na sygnał GNSS"
                        },
                        style = MaterialTheme.typography.titleSmall,
                        color = pal.textPrimary
                    )
                    Text(
                        text = "Wyjdź na otwartą przestrzeń, aby zobaczyć siłę sygnału (C/N0) i konstelacje.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = pal.textSubtle
                    )
                }
            } else {
                val byConstellation = gnss.satellites.groupBy { it.constellation }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    byConstellation.entries.take(4).forEach { (constellation, list) ->
                        val col = constellationColor(constellation)
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = pal.surfaceElevated,
                            border = BorderStroke(1.dp, col.copy(alpha = 0.4f))
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(6.dp)
                                        .clip(CircleShape)
                                        .background(col)
                                )
                                Text(
                                    text = "${constellation.shortLabel} ${list.count { it.usedInFix }}/${list.size}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = pal.textPrimary
                                )
                            }
                        }
                    }
                }

                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 320.dp),
                    contentPadding = PaddingValues(vertical = 4.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    items(gnss.satellites, key = { "${it.constellation.name}_${it.svid}" }) { sat ->
                        val col = constellationColor(sat.constellation)
                        val strength = (sat.cn0DbHz / 50f).coerceIn(0f, 1f)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(pal.surfaceElevated)
                                .padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(8.dp)
                                    .clip(CircleShape)
                                    .background(if (sat.usedInFix) col else col.copy(alpha = 0.25f))
                            )
                            Text(
                                text = "${sat.constellation.shortLabel} #${sat.svid}",
                                style = MaterialTheme.typography.labelLarge,
                                color = if (sat.usedInFix) col else pal.textSubtle,
                                modifier = Modifier.width(68.dp)
                            )
                            LinearProgressIndicator(
                                progress = { strength },
                                modifier = Modifier
                                    .weight(1f)
                                    .height(6.dp)
                                    .clip(RoundedCornerShape(3.dp)),
                                color = col,
                                trackColor = pal.dim
                            )
                            Text(
                                text = "${sat.cn0DbHz.roundToInt()} dB",
                                style = MaterialTheme.typography.labelMedium,
                                color = pal.textPrimary,
                                modifier = Modifier.width(44.dp)
                            )
                            Text(
                                text = "${sat.elevationDeg.roundToInt()}°",
                                style = MaterialTheme.typography.labelSmall,
                                color = pal.textSubtle,
                                modifier = Modifier.width(30.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}
