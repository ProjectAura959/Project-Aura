package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.CloudDownload
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Public
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.model.OfflineCountryPack
import com.example.model.OfflineDownloadState
import com.example.ui.theme.AuraRecRed
import com.example.ui.theme.LocalAuraPalette
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OfflineMapsSheet(
    packs: List<OfflineCountryPack>,
    downloadState: OfflineDownloadState,
    onDownloadCountry: (String) -> Unit,
    onDeleteCountry: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val pal = LocalAuraPalette.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var searchQuery by rememberSaveable { mutableStateOf("") }

    val downloadedCount by remember(packs) {
        derivedStateOf { packs.count { it.isDownloaded } }
    }
    val totalBytes by remember(packs) {
        derivedStateOf { packs.filter { it.isDownloaded }.sumOf { it.sizeBytes } }
    }
    val filteredPacks by remember(packs, searchQuery) {
        derivedStateOf {
            val q = searchQuery.trim().lowercase(Locale.forLanguageTag("pl-PL"))
            if (q.isEmpty()) {
                packs.sortedWith(compareByDescending<OfflineCountryPack> { it.isDownloaded }.thenBy { it.namePl })
            } else {
                packs.filter {
                    it.namePl.lowercase(Locale.forLanguageTag("pl-PL")).contains(q) ||
                        it.isoCode.lowercase(Locale.ROOT).contains(q) ||
                        it.region.lowercase(Locale.forLanguageTag("pl-PL")).contains(q)
                }
            }
        }
    }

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
                .padding(bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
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
                        imageVector = Icons.Outlined.CloudDownload,
                        contentDescription = null,
                        tint = pal.primary,
                        modifier = Modifier.size(21.dp)
                    )
                    Text(
                        text = stringResource(R.string.offline_maps_title),
                        style = MaterialTheme.typography.titleMedium,
                        color = pal.textPrimary
                    )
                }
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier.testTag("offline_maps_close")
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Close,
                        contentDescription = stringResource(R.string.cd_close_sheet),
                        tint = pal.textSubtle
                    )
                }
            }

            // Built-in Poland info + downloaded summary
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = pal.surfaceElevated,
                border = BorderStroke(1.dp, pal.borderDim),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                    verticalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Public,
                            contentDescription = null,
                            tint = pal.routeBright,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = stringResource(R.string.offline_maps_pl_included),
                            style = MaterialTheme.typography.labelMedium,
                            color = pal.textPrimary
                        )
                    }
                    Text(
                        text = if (downloadedCount > 0) {
                            "Dodatkowe kraje offline: $downloadedCount · ${formatFileSize(totalBytes)} (OpenStreetMap: miasta + drogi główne)"
                        } else {
                            "Pobierz kraje poniżej, aby wyszukiwać miasta i widzieć drogi główne bez internetu."
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = pal.textSubtle
                    )
                }
            }

            // Download progress or error banner
            when (downloadState) {
                is OfflineDownloadState.Downloading -> {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = pal.dim.copy(alpha = 0.42f),
                        border = BorderStroke(1.dp, pal.routeBright),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp,
                                color = pal.routeBright
                            )
                            Text(
                                text = downloadState.stepLabel,
                                style = MaterialTheme.typography.labelMedium,
                                color = pal.routeBright,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
                is OfflineDownloadState.Error -> {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = pal.surfaceElevated,
                        border = BorderStroke(1.dp, AuraRecRed),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = downloadState.message,
                            style = MaterialTheme.typography.labelMedium,
                            color = AuraRecRed,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp)
                        )
                    }
                }
                OfflineDownloadState.Idle -> Unit
            }

            // Country search input
            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                placeholder = { Text(stringResource(R.string.offline_maps_search_hint)) },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Outlined.Search,
                        contentDescription = null,
                        tint = pal.textSubtle
                    )
                },
                trailingIcon = {
                    if (searchQuery.isNotEmpty()) {
                        IconButton(onClick = { searchQuery = "" }) {
                            Icon(
                                imageVector = Icons.Outlined.Close,
                                contentDescription = stringResource(R.string.cd_clear_search),
                                tint = pal.textSubtle
                            )
                        }
                    }
                },
                singleLine = true,
                shape = RoundedCornerShape(12.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = pal.primary,
                    unfocusedBorderColor = pal.line,
                    focusedTextColor = pal.textPrimary,
                    unfocusedTextColor = pal.textPrimary,
                    cursorColor = pal.primary
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("offline_maps_search_input")
            )

            HorizontalDivider(color = pal.borderDim)

            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 380.dp),
                contentPadding = PaddingValues(bottom = 16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(filteredPacks, key = { it.isoCode }) { pack ->
                    val isThisDownloading =
                        downloadState is OfflineDownloadState.Downloading && downloadState.isoCode == pack.isoCode
                    val isAnyDownloading = downloadState is OfflineDownloadState.Downloading

                    Surface(
                        shape = RoundedCornerShape(13.dp),
                        color = if (pack.isDownloaded) pal.dim.copy(alpha = 0.25f) else pal.surfaceElevated,
                        border = BorderStroke(
                            1.dp,
                            if (pack.isDownloaded) pal.routeBright.copy(alpha = 0.65f) else pal.borderDim
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("offline_pack_${pack.isoCode}")
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(38.dp)
                                    .clip(CircleShape)
                                    .background(if (pack.isDownloaded) pal.dim.copy(alpha = 0.6f) else pal.surfaceSheet)
                                    .border(
                                        1.dp,
                                        if (pack.isDownloaded) pal.routeBright else pal.line,
                                        CircleShape
                                    ),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = pack.isoCode,
                                    style = MaterialTheme.typography.labelMedium.copy(
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 11.sp
                                    ),
                                    color = if (pack.isDownloaded) pal.routeBright else pal.primary
                                )
                            }

                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                Text(
                                    text = pack.namePl,
                                    style = MaterialTheme.typography.titleSmall,
                                    color = pal.textPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                val subtitle = if (pack.isDownloaded) {
                                    "${pack.cityCount} miast · ${pack.roadCount} dróg · ${formatFileSize(pack.sizeBytes)}"
                                } else {
                                    val roadsHint = if (pack.includePrimaryRoads) "autostrady + główne + miasta" else "autostrady + ekspres. + miasta"
                                    "${pack.region} · $roadsHint"
                                }
                                Text(
                                    text = subtitle,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (pack.isDownloaded) pal.soft else pal.textSubtle,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }

                            when {
                                isThisDownloading -> {
                                    Box(
                                        modifier = Modifier.size(48.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        CircularProgressIndicator(
                                            modifier = Modifier.size(22.dp),
                                            strokeWidth = 2.dp,
                                            color = pal.routeBright
                                        )
                                    }
                                }
                                pack.isDownloaded -> {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Icon(
                                            imageVector = Icons.Outlined.CheckCircle,
                                            contentDescription = null,
                                            tint = pal.routeBright,
                                            modifier = Modifier.size(20.dp)
                                        )
                                        IconButton(
                                            onClick = { onDeleteCountry(pack.isoCode) },
                                            enabled = !isAnyDownloading,
                                            modifier = Modifier
                                                .size(48.dp)
                                                .testTag("offline_delete_${pack.isoCode}")
                                        ) {
                                            Icon(
                                                imageVector = Icons.Outlined.DeleteOutline,
                                                contentDescription = stringResource(R.string.offline_maps_delete_cd),
                                                tint = pal.textSubtle
                                            )
                                        }
                                    }
                                }
                                else -> {
                                    Surface(
                                        onClick = { onDownloadCountry(pack.isoCode) },
                                        enabled = !isAnyDownloading,
                                        shape = RoundedCornerShape(10.dp),
                                        color = pal.dim.copy(alpha = 0.48f),
                                        border = BorderStroke(1.dp, if (isAnyDownloading) pal.borderDim else pal.primary),
                                        modifier = Modifier
                                            .heightIn(min = 48.dp)
                                            .testTag("offline_download_${pack.isoCode}")
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Outlined.CloudDownload,
                                                contentDescription = null,
                                                tint = if (isAnyDownloading) pal.textMuted else pal.primary,
                                                modifier = Modifier.size(16.dp)
                                            )
                                            Text(
                                                text = stringResource(R.string.offline_maps_download),
                                                style = MaterialTheme.typography.labelMedium,
                                                color = if (isAnyDownloading) pal.textMuted else pal.textPrimary
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun formatFileSize(bytes: Long): String {
    return when {
        bytes >= 1_048_576L -> String.format(Locale.US, "%.1f MB", bytes / 1_048_576.0)
        bytes >= 1_024L -> "${bytes / 1_024L} KB"
        else -> "$bytes B"
    }
}
