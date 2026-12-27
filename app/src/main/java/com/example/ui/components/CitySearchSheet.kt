package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.LocationOn
import androidx.compose.material.icons.outlined.Navigation
import androidx.compose.material.icons.outlined.Public
import androidx.compose.material.icons.outlined.Route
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.model.AddressSearchStatus
import com.example.model.CityItem
import com.example.model.PlaceSearchResult
import com.example.ui.theme.LocalAuraPalette
import com.example.util.GeoUtils
import kotlinx.coroutines.delay
import java.util.Locale

private fun normalizePolish(input: String): String {
    return input.lowercase(Locale.forLanguageTag("pl-PL"))
        .replace('ą', 'a')
        .replace('ć', 'c')
        .replace('ę', 'e')
        .replace('ł', 'l')
        .replace('ń', 'n')
        .replace('ó', 'o')
        .replace('ś', 's')
        .replace('ź', 'z')
        .replace('ż', 'z')
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CitySearchSheet(
    cities: List<CityItem>,
    addressResults: List<PlaceSearchResult>,
    recentAddresses: List<PlaceSearchResult>,
    addressSearchStatus: AddressSearchStatus,
    hasFix: Boolean,
    currentLat: Double?,
    currentLon: Double?,
    recordedTrackPointCount: Int,
    onQueryAddress: (String) -> Unit,
    onClearAddressResults: () -> Unit,
    onDismiss: () -> Unit,
    onSelectPlace: (PlaceSearchResult) -> Unit,
    onStartRecordedTrackNavi: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val pal = LocalAuraPalette.current
    var query by rememberSaveable { mutableStateOf("") }
    val focusRequester = remember { FocusRequester() }

    LaunchedEffect(Unit) {
        runCatching { focusRequester.requestFocus() }
    }

    // Debounced live hybrid geocoding (GUGiK PRG + OpenStreetMap Nominatim)
    LaunchedEffect(query) {
        val trimmed = query.trim()
        if (trimmed.length < 3) {
            onClearAddressResults()
            return@LaunchedEffect
        }
        delay(420L)
        onQueryAddress(trimmed)
    }

    val filteredRecent by remember(recentAddresses, query, addressResults) {
        derivedStateOf {
            val normQ = normalizePolish(query.trim())
            recentAddresses.filter { item ->
                val matches = normQ.isEmpty() ||
                    normalizePolish(item.title).contains(normQ) ||
                    normalizePolish(item.subtitle).contains(normQ)
                val dupInLive = addressResults.any { live ->
                    GeoUtils.haversineMeters(live.lat, live.lon, item.lat, item.lon) < 50.0 &&
                        normalizePolish(live.title) == normalizePolish(item.title)
                }
                matches && !dupInLive
            }.take(if (normQ.isEmpty()) 5 else 6)
        }
    }

    val filteredCities by remember(cities, query) {
        derivedStateOf {
            val normalizedQuery = normalizePolish(query.trim())
            if (normalizedQuery.isEmpty()) {
                cities.sortedByDescending { it.pop }.take(25)
            } else {
                cities
                    .mapNotNull { city ->
                        val normName = normalizePolish(city.name)
                        val score = when {
                            normName.startsWith(normalizedQuery) -> 0
                            normName.contains(" $normalizedQuery") -> 1
                            normName.contains(normalizedQuery) -> 2
                            else -> return@mapNotNull null
                        }
                        score to city
                    }
                    .sortedWith(compareBy({ it.first }, { -it.second.pop }))
                    .map { it.second }
                    .take(15)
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
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Navigation,
                        contentDescription = null,
                        tint = pal.primary,
                        modifier = Modifier.size(20.dp)
                    )
                    Text(
                        text = stringResource(R.string.navi_search_title),
                        style = MaterialTheme.typography.titleMedium,
                        color = pal.textPrimary
                    )
                }
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier.testTag("city_search_close")
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Close,
                        contentDescription = stringResource(R.string.cd_close_sheet),
                        tint = pal.textSubtle
                    )
                }
            }

            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                placeholder = {
                    Text(
                        text = stringResource(R.string.navi_search_hint_address),
                        style = MaterialTheme.typography.bodyMedium,
                        color = pal.textMuted
                    )
                },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Outlined.Search,
                        contentDescription = null,
                        tint = pal.primary
                    )
                },
                trailingIcon = {
                    if (addressSearchStatus is AddressSearchStatus.Loading) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            color = pal.primary,
                            strokeWidth = 2.dp
                        )
                    } else if (query.isNotEmpty()) {
                        IconButton(
                            onClick = {
                                query = ""
                                onClearAddressResults()
                            },
                            modifier = Modifier.testTag("city_search_clear")
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Close,
                                contentDescription = stringResource(R.string.cd_clear_search),
                                tint = pal.textSubtle
                            )
                        }
                    }
                },
                singleLine = true,
                textStyle = MaterialTheme.typography.bodyMedium.copy(color = pal.textPrimary),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(
                    onSearch = {
                        val firstOnline = addressResults.firstOrNull()
                        val firstCity = filteredCities.firstOrNull()
                        when {
                            query.trim().length >= 3 && firstOnline != null -> onSelectPlace(firstOnline)
                            firstCity != null -> onSelectPlace(
                                PlaceSearchResult(
                                    title = firstCity.name,
                                    subtitle = "ok. ${firstCity.pop / 1000} tys. mieszk.",
                                    lat = firstCity.lat,
                                    lon = firstCity.lon,
                                    isOnlineAddress = false
                                )
                            )
                            query.trim().length >= 3 -> onQueryAddress(query.trim())
                        }
                    }
                ),
                shape = RoundedCornerShape(12.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = pal.primary,
                    unfocusedBorderColor = pal.line,
                    cursorColor = pal.primary,
                    focusedContainerColor = pal.surfaceElevated,
                    unfocusedContainerColor = pal.surfaceElevated
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .focusRequester(focusRequester)
                    .testTag("city_search_input")
            )

            if (recordedTrackPointCount >= 2 && query.isBlank()) {
                Surface(
                    onClick = onStartRecordedTrackNavi,
                    shape = RoundedCornerShape(12.dp),
                    color = pal.dim.copy(alpha = 0.45f),
                    border = BorderStroke(1.dp, pal.primary),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("navi_recorded_track_button")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Route,
                            contentDescription = null,
                            tint = pal.primary,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = "${stringResource(R.string.navi_use_recorded_track)} ($recordedTrackPointCount pkt)",
                            style = MaterialTheme.typography.labelLarge,
                            color = pal.textPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            HorizontalDivider(color = pal.borderDim)

            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 390.dp),
                contentPadding = PaddingValues(vertical = 2.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                // Live OpenStreetMap Nominatim addresses section
                if (addressResults.isNotEmpty() || addressSearchStatus is AddressSearchStatus.Error) {
                    item(key = "header_osm") {
                        Text(
                            text = stringResource(R.string.search_section_addresses),
                            style = MaterialTheme.typography.labelSmall,
                            color = pal.primary,
                            modifier = Modifier.padding(top = 2.dp, bottom = 2.dp)
                        )
                    }
                }

                if (addressSearchStatus is AddressSearchStatus.Error && query.trim().length >= 3) {
                    item(key = "osm_err") {
                        Text(
                            text = "Offline lub błąd mapy (${addressSearchStatus.message}) — pokazano miasta lokalne.",
                            style = MaterialTheme.typography.labelSmall,
                            color = pal.textMuted,
                            modifier = Modifier.padding(bottom = 4.dp)
                        )
                    }
                }

                items(
                    items = addressResults,
                    key = { "addr_${it.sourceLabel}_${it.lat}_${it.lon}_${it.title}" }
                ) { place ->
                    PlaceResultRow(
                        place = place,
                        hasFix = hasFix,
                        currentLat = currentLat,
                        currentLon = currentLon,
                        onClick = { onSelectPlace(place) }
                    )
                }

                // Offline recent addresses section
                if (filteredRecent.isNotEmpty()) {
                    item(key = "header_recent") {
                        Text(
                            text = stringResource(R.string.search_section_recent),
                            style = MaterialTheme.typography.labelSmall,
                            color = pal.textSubtle,
                            modifier = Modifier.padding(top = if (addressResults.isNotEmpty()) 8.dp else 2.dp, bottom = 2.dp)
                        )
                    }
                    items(
                        items = filteredRecent,
                        key = { "recent_${it.lat}_${it.lon}_${it.title}" }
                    ) { place ->
                        PlaceResultRow(
                            place = place,
                            hasFix = hasFix,
                            currentLat = currentLat,
                            currentLon = currentLon,
                            isRecent = true,
                            onClick = { onSelectPlace(place) }
                        )
                    }
                }

                // Offline Polish cities section
                if (filteredCities.isNotEmpty()) {
                    item(key = "header_cities") {
                        Text(
                            text = stringResource(R.string.search_section_cities),
                            style = MaterialTheme.typography.labelSmall,
                            color = pal.textSubtle,
                            modifier = Modifier.padding(
                                top = if (addressResults.isNotEmpty() || filteredRecent.isNotEmpty()) 8.dp else 2.dp,
                                bottom = 2.dp
                            )
                        )
                    }
                    items(
                        items = filteredCities,
                        key = { "city_${it.name}_${it.lat}_${it.lon}" }
                    ) { city ->
                        val place = PlaceSearchResult(
                            title = city.name,
                            subtitle = "ok. ${city.pop / 1000} tys. mieszk.",
                            lat = city.lat,
                            lon = city.lon,
                            isOnlineAddress = false
                        )
                        PlaceResultRow(
                            place = place,
                            hasFix = hasFix,
                            currentLat = currentLat,
                            currentLon = currentLon,
                            onClick = { onSelectPlace(place) }
                        )
                    }
                }

                if (
                    filteredCities.isEmpty() &&
                    addressResults.isEmpty() &&
                    filteredRecent.isEmpty() &&
                    addressSearchStatus !is AddressSearchStatus.Loading
                ) {
                    item(key = "empty_state") {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 28.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.LocationOn,
                                contentDescription = null,
                                tint = pal.primary.copy(alpha = 0.45f),
                                modifier = Modifier.size(32.dp)
                            )
                            Text(
                                text = stringResource(R.string.navi_search_empty),
                                style = MaterialTheme.typography.titleSmall,
                                color = pal.textPrimary
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PlaceResultRow(
    place: PlaceSearchResult,
    hasFix: Boolean,
    currentLat: Double?,
    currentLon: Double?,
    isRecent: Boolean = false,
    onClick: () -> Unit
) {
    val pal = LocalAuraPalette.current
    val distanceText = if (hasFix && currentLat != null && currentLon != null) {
        GeoUtils.formatDistance(
            GeoUtils.haversineMeters(currentLat, currentLon, place.lat, place.lon)
        )
    } else {
        null
    }

    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(12.dp),
        color = pal.surfaceElevated,
        border = BorderStroke(
            width = if (place.isAuthoritativePl && !isRecent) 1.2.dp else 1.dp,
            color = when {
                place.isAuthoritativePl && !isRecent -> pal.primary.copy(alpha = 0.7f)
                place.isOnlineAddress -> pal.line
                else -> pal.borderDim
            }
        ),
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .testTag("place_item_${normalizePolish(place.title).take(20)}")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.weight(1f)
            ) {
                Icon(
                    imageVector = when {
                        isRecent -> Icons.Outlined.History
                        place.isOnlineAddress -> Icons.Outlined.Public
                        else -> Icons.Outlined.LocationOn
                    },
                    contentDescription = stringResource(R.string.cd_navigate_to_city),
                    tint = if (place.isAuthoritativePl) pal.routeBright else pal.primary,
                    modifier = Modifier.size(18.dp)
                )
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = place.title,
                            style = MaterialTheme.typography.titleSmall,
                            color = pal.textPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        if (place.isAuthoritativePl) {
                            Surface(
                                shape = RoundedCornerShape(4.dp),
                                color = pal.dim.copy(alpha = 0.65f),
                                border = BorderStroke(0.8.dp, pal.primary.copy(alpha = 0.75f))
                            ) {
                                Text(
                                    text = "PRG",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = pal.routeBright,
                                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp)
                                )
                            }
                        }
                    }
                    if (place.subtitle.isNotBlank()) {
                        Text(
                            text = place.subtitle,
                            style = MaterialTheme.typography.labelSmall,
                            color = pal.textSubtle,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
            if (distanceText != null) {
                Text(
                    text = distanceText,
                    style = MaterialTheme.typography.labelLarge,
                    color = pal.primary,
                    modifier = Modifier.padding(start = 8.dp)
                )
            }
        }
    }
}
