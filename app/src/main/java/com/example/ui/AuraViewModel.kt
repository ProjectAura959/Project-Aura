package com.example.ui

import androidx.core.content.edit
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.data.CompassSensorManager
import com.example.data.GeoAssetsRepository
import com.example.data.GnssLocationManager
import com.example.data.NominatimGeocodingRepository
import com.example.data.OfflineMapsRepository
import com.example.data.OsrmRoutingRepository
import com.example.data.OverpassRepository
import com.example.data.db.TrackDao
import com.example.data.db.toGeoPoint
import com.example.data.db.toSummary
import com.example.model.AddressSearchStatus
import com.example.model.AppStage
import com.example.model.AuraUiState
import com.example.model.DisplayMode
import com.example.model.DrivingRoute
import com.example.model.GeoAssets
import com.example.model.GeoPoint
import com.example.model.ManeuverType
import com.example.model.OfflineDownloadState
import com.example.model.PlaceSearchResult
import com.example.model.RoadFetchStatus
import com.example.model.RouteOptions
import com.example.model.SavedTrackSummary
import com.example.util.GeoUtils
import com.example.util.VoiceNavigator
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.PI
import kotlin.math.roundToInt

class AuraViewModel(
    private val gnssManager: GnssLocationManager,
    private val compassManager: CompassSensorManager,
    private val overpassRepo: OverpassRepository,
    private val osrmRepo: OsrmRoutingRepository,
    private val nominatimRepo: NominatimGeocodingRepository,
    private val geoAssetsRepo: GeoAssetsRepository,
    private val offlineMapsRepo: OfflineMapsRepository,
    private val trackDao: TrackDao,
    private val voiceNavigator: VoiceNavigator,
    private val prefs: android.content.SharedPreferences
) : ViewModel() {

    private val _uiState = MutableStateFlow(
        AuraUiState(
            hasLocationPermission = gnssManager.hasLocationPermission(),
            colorTheme = com.example.ui.theme.AppColorTheme.fromKey(prefs.getString("color_theme", null)),
            horizonTiltEnabled = prefs.getBoolean("horizon_tilt_enabled", true),
            topSpeedoEnabled = prefs.getBoolean("top_speedo_enabled", true),
            recentAddresses = loadRecentAddresses()
        )
    )
    val uiState: StateFlow<AuraUiState> = _uiState.asStateFlow()

    private val _geoAssets = MutableStateFlow(GeoAssets())
    val geoAssets: StateFlow<GeoAssets> = _geoAssets.asStateFlow()

    private var lastRoadFetchKey: String? = null
    private var roadFetchJob: Job? = null
    private var routeFetchJob: Job? = null
    private var addressSearchJob: Job? = null
    private var offlineDownloadJob: Job? = null

    private val announcedFarSteps = mutableSetOf<Int>()
    private val announcedNearSteps = mutableSetOf<Int>()

    init {
        viewModelScope.launch {
            _geoAssets.value = geoAssetsRepo.loadAssets()
        }

        viewModelScope.launch {
            refreshOfflineMapsState()
        }

        viewModelScope.launch {
            trackDao.observeTracks().collect { entities ->
                _uiState.update { state ->
                    state.copy(savedTracks = entities.map { it.toSummary() })
                }
            }
        }

        viewModelScope.launch {
            compassManager.snapshot.collect { compassSnap ->
                _uiState.update { it.copy(compass = compassSnap) }
            }
        }

        viewModelScope.launch {
            gnssManager.snapshot.collect { snap ->
                var stepToAnnounce: String? = null

                _uiState.update { state ->
                    var nextTrack = state.currentTrack
                    var nextRouteIdx = state.routeIndex
                    var nextStepIdx = state.currentStepIndex

                    if (snap.hasFix && snap.lat != null && snap.lon != null) {
                        val fixPoint = GeoPoint(
                            lat = snap.lat,
                            lon = snap.lon,
                            timestampMs = snap.lastFixTimeMs ?: System.currentTimeMillis(),
                            altitudeM = snap.altitudeM
                        )

                        if (state.isRecording) {
                            val last = state.currentTrack.lastOrNull()
                            if (last == null || GeoUtils.haversineMeters(last, fixPoint) >= 8.0) {
                                nextTrack = state.currentTrack + fixPoint
                            }
                        }

                        if (state.isNaviActive) {
                            val driving = state.drivingRoute
                            if (driving != null && driving.steps.isNotEmpty()) {
                                var idx = state.currentStepIndex
                                while (idx < driving.steps.lastIndex) {
                                    val stLoc = driving.steps[idx].location
                                    if (GeoUtils.haversineMeters(fixPoint, stLoc) < 35.0) {
                                        idx++
                                    } else {
                                        break
                                    }
                                }
                                nextStepIdx = idx
                                val activeStep = driving.steps[idx]
                                val distToTurn = GeoUtils.haversineMeters(fixPoint, activeStep.location)

                                if (state.voiceEnabled) {
                                    if (activeStep.maneuverType == ManeuverType.ARRIVE && distToTurn < 40.0 && announcedNearSteps.add(idx)) {
                                        stepToAnnounce = "Jesteś u celu."
                                    } else if (distToTurn in 160.0..320.0 && announcedFarSteps.add(idx)) {
                                        val rounded = ((distToTurn / 50.0).roundToInt() * 50).coerceAtLeast(100)
                                        val streetSuffix = if (activeStep.streetName.isNotBlank()) " w ${activeStep.streetName}" else ""
                                        stepToAnnounce = "Za $rounded metrów ${activeStep.instruction.lowercase(Locale.forLanguageTag("pl-PL"))}$streetSuffix"
                                    } else if (distToTurn < 75.0 && activeStep.maneuverType != ManeuverType.DEPART && announcedNearSteps.add(idx)) {
                                        stepToAnnounce = activeStep.instruction
                                    }
                                }
                            } else if (state.activeRoute.isNotEmpty()) {
                                var idx = state.routeIndex
                                while (
                                    idx < state.activeRoute.lastIndex &&
                                    GeoUtils.haversineMeters(fixPoint, state.activeRoute[idx]) < 25.0
                                ) {
                                    idx++
                                }
                                nextRouteIdx = idx
                            }
                        }
                    }

                    state.copy(
                        gnss = snap,
                        currentTrack = nextTrack,
                        routeIndex = nextRouteIdx,
                        currentStepIndex = nextStepIdx
                    )
                }

                stepToAnnounce?.let { voiceNavigator.speak(it) }

                val current = _uiState.value
                if (current.showRoads && snap.hasFix && snap.lat != null && snap.lon != null) {
                    maybeFetchOsmRoads(snap.lat, snap.lon)
                }
            }
        }

        if (_uiState.value.hasLocationPermission) {
            gnssManager.start()
        }
    }

    fun onPermissionResult(granted: Boolean) {
        _uiState.update { it.copy(hasLocationPermission = granted) }
        if (granted) {
            gnssManager.start()
            val s = _uiState.value
            maybeFetchOsmRoads(s.cameraRefLat, s.cameraRefLon)
        } else {
            _uiState.update {
                it.copy(statusMessage = "Brak uprawnień lokalizacji — włącz GPS do nawigacji")
            }
        }
    }

    fun startGnssIfPermitted() {
        val permitted = gnssManager.hasLocationPermission()
        _uiState.update { it.copy(hasLocationPermission = permitted) }
        if (permitted) gnssManager.start()
    }

    fun stopGnss() {
        gnssManager.stop()
    }

    fun startCompass() {
        compassManager.start()
    }

    fun stopCompass() {
        compassManager.stop()
    }

    fun prefetchRoadsForCurrentArea() {
        val s = _uiState.value
        maybeFetchOsmRoads(s.cameraRefLat, s.cameraRefLon)
    }

    fun completeIntroZoom() {
        _uiState.update { state ->
            if (state.appStage != AppStage.INTRO_ZOOM) state
            else state.copy(
                appStage = AppStage.CAR_NAV,
                autoRotate = false,
                followCar = true,
                carPanOffsetLat = 0.0,
                carPanOffsetLon = 0.0,
                yawRad = -Math.toRadians(state.cameraRefLon),
                pitchRad = Math.toRadians(state.cameraRefLat).coerceIn(-PI / 2.0, PI / 2.0),
                zoom = 1.15f
            )
        }
        val s = _uiState.value
        maybeFetchOsmRoads(s.cameraRefLat, s.cameraRefLon)
    }

    fun switchToGlobeView() {
        _uiState.update { state ->
            state.copy(
                appStage = AppStage.GLOBE_VIEW,
                displayMode = DisplayMode.EARTH,
                autoRotate = false,
                yawRad = -Math.toRadians(state.cameraRefLon),
                pitchRad = Math.toRadians(state.cameraRefLat).coerceIn(-PI / 2.0, PI / 2.0),
                zoom = 0.62f
            )
        }
    }

    fun switchToCarNav() {
        _uiState.update { state ->
            state.copy(
                appStage = AppStage.CAR_NAV,
                displayMode = DisplayMode.EARTH,
                autoRotate = false,
                followCar = true,
                carPanOffsetLat = 0.0,
                carPanOffsetLon = 0.0
            )
        }
        val s = _uiState.value
        maybeFetchOsmRoads(s.cameraRefLat, s.cameraRefLon)
    }

    fun switchToCompass3D() {
        _uiState.update { it.copy(appStage = AppStage.COMPASS_3D) }
    }

    fun toggleDisplayMode() {
        _uiState.update { state ->
            val next = if (state.displayMode == DisplayMode.EARTH) DisplayMode.RADAR else DisplayMode.EARTH
            state.copy(displayMode = next)
        }
    }

    fun centerOnPosition() {
        _uiState.update { state ->
            val lat = state.cameraRefLat
            val lon = state.cameraRefLon
            state.copy(
                displayMode = DisplayMode.EARTH,
                autoRotate = false,
                followCar = true,
                carPanOffsetLat = 0.0,
                carPanOffsetLon = 0.0,
                yawRad = -Math.toRadians(lon),
                pitchRad = Math.toRadians(lat).coerceIn(-PI / 2.0, PI / 2.0)
            )
        }
    }

    fun onCarMapPan(deltaLat: Double, deltaLon: Double) {
        _uiState.update { state ->
            state.copy(
                followCar = false,
                carPanOffsetLat = state.carPanOffsetLat + deltaLat,
                carPanOffsetLon = state.carPanOffsetLon + deltaLon
            )
        }
    }

    fun multiplyCarMapRange(factor: Float) {
        _uiState.update { state ->
            state.copy(carMapHalfRangeM = (state.carMapHalfRangeM * factor).coerceIn(320f, 320_000f))
        }
    }

    fun toggleHeadingUp() {
        _uiState.update { it.copy(headingUp = !it.headingUp) }
    }

    fun toggleCar3dMode() {
        _uiState.update { it.copy(car3dMode = !it.car3dMode) }
    }

    fun setColorTheme(theme: com.example.ui.theme.AppColorTheme) {
        prefs.edit { putString("color_theme", theme.storageKey) }
        _uiState.update { it.copy(colorTheme = theme) }
    }

    fun openMenuSheet() = _uiState.update { it.copy(showMenuSheet = true) }
    fun closeMenuSheet() = _uiState.update { it.copy(showMenuSheet = false) }

    fun openOfflineMapsSheet() {
        _uiState.update { it.copy(showOfflineMapsSheet = true) }
        viewModelScope.launch {
            val packs = offlineMapsRepo.loadCatalogWithStatus()
            _uiState.update { it.copy(offlinePacks = packs) }
        }
    }

    fun closeOfflineMapsSheet() = _uiState.update { it.copy(showOfflineMapsSheet = false) }

    fun downloadOfflineCountry(isoCode: String) {
        if (offlineDownloadJob?.isActive == true) return
        offlineDownloadJob = viewModelScope.launch {
            _uiState.update {
                it.copy(
                    offlineDownloadState = OfflineDownloadState.Downloading(
                        isoCode = isoCode,
                        stepLabel = "Łączenie z OpenStreetMap…"
                    )
                )
            }
            val result = offlineMapsRepo.downloadCountry(isoCode) { step ->
                _uiState.update {
                    it.copy(offlineDownloadState = OfflineDownloadState.Downloading(isoCode, step))
                }
            }
            result.fold(
                onSuccess = { pack ->
                    refreshOfflineMapsState()
                    _uiState.update {
                        it.copy(
                            offlineDownloadState = OfflineDownloadState.Idle,
                            statusMessage = "Pobrano mapę offline: ${pack.namePl}"
                        )
                    }
                },
                onFailure = { err ->
                    _uiState.update {
                        it.copy(
                            offlineDownloadState = OfflineDownloadState.Error(
                                isoCode = isoCode,
                                message = err.message ?: "Błąd pobierania mapy"
                            )
                        )
                    }
                }
            )
        }
    }

    fun deleteOfflineCountry(isoCode: String) {
        viewModelScope.launch {
            val name = _uiState.value.offlinePacks.firstOrNull { it.isoCode == isoCode }?.namePl ?: isoCode
            offlineMapsRepo.deleteCountry(isoCode)
            refreshOfflineMapsState()
            _uiState.update { it.copy(statusMessage = "Usunięto mapę offline: $name") }
        }
    }

    private suspend fun refreshOfflineMapsState() {
        val packs = offlineMapsRepo.loadCatalogWithStatus()
        val data = offlineMapsRepo.loadAllDownloadedData()
        _uiState.update {
            it.copy(
                offlinePacks = packs,
                offlineCities = data.cities,
                offlineRoads = data.roads
            )
        }
    }

    fun toggleVoice() {
        val next = !_uiState.value.voiceEnabled
        _uiState.update {
            it.copy(
                voiceEnabled = next,
                statusMessage = if (next) "Komunikaty głosowe włączone" else "Komunikaty głosowe wyciszone"
            )
        }
        if (!next) voiceNavigator.stop()
    }

    fun toggleHorizonTilt() {
        val next = !_uiState.value.horizonTiltEnabled
        prefs.edit { putBoolean("horizon_tilt_enabled", next) }
        _uiState.update {
            it.copy(
                horizonTiltEnabled = next,
                statusMessage = if (next) "Przechył horyzontu z czujnika włączony" else "Przechył horyzontu wyłączony"
            )
        }
    }

    fun calibrateSensors() {
        compassManager.calibrateSensors()
        _uiState.update {
            it.copy(statusMessage = "Skalibrowano czujniki (poziom horyzontu i kompas)")
        }
    }

    fun calibrateHorizon() = calibrateSensors()

    fun toggleTopSpeedo() {
        val next = !_uiState.value.topSpeedoEnabled
        prefs.edit { putBoolean("top_speedo_enabled", next) }
        _uiState.update { it.copy(topSpeedoEnabled = next) }
    }

    fun toggleAutoRotate() {
        _uiState.update { it.copy(autoRotate = !it.autoRotate) }
    }

    fun advanceAutoRotate(deltaYawRad: Double) {
        _uiState.update { state ->
            if (!state.autoRotate || state.displayMode != DisplayMode.EARTH) state
            else state.copy(yawRad = state.yawRad + deltaYawRad)
        }
    }

    fun onGlobeDrag(deltaXRad: Double, deltaYRad: Double) {
        _uiState.update { state ->
            val nextPitch = (state.pitchRad + deltaYRad).coerceIn(-PI / 2.05, PI / 2.05)
            state.copy(
                autoRotate = false,
                yawRad = state.yawRad + deltaXRad,
                pitchRad = nextPitch
            )
        }
    }

    fun stepZoom(delta: Float) {
        _uiState.update { state ->
            val scaleFactor = if (state.zoom >= 1.2f) delta * 2.2f else delta
            state.copy(zoom = (state.zoom + scaleFactor).coerceIn(0.32f, 3.60f))
        }
    }

    fun multiplyZoom(factor: Float) {
        _uiState.update { state ->
            state.copy(zoom = (state.zoom * factor).coerceIn(0.32f, 3.60f))
        }
    }

    fun toggleHud() {
        _uiState.update { it.copy(showHud = !it.showHud) }
    }

    fun toggleCities() {
        _uiState.update { it.copy(showCities = !it.showCities) }
    }

    fun toggleRoads() {
        val nextShow = !_uiState.value.showRoads
        _uiState.update { it.copy(showRoads = nextShow) }
        if (nextShow) {
            val state = _uiState.value
            maybeFetchOsmRoads(state.cameraRefLat, state.cameraRefLon, force = true)
        }
    }

    fun toggleCoordFormat() {
        _uiState.update { it.copy(useDms = !it.useDms) }
    }

    // Live OpenStreetMap Nominatim address search
    fun searchAddresses(query: String) {
        addressSearchJob?.cancel()
        val trimmed = query.trim()
        if (trimmed.length < 3) {
            clearAddressResults()
            return
        }
        addressSearchJob = viewModelScope.launch {
            _uiState.update { it.copy(addressSearchStatus = AddressSearchStatus.Loading) }
            val state = _uiState.value
            val result = nominatimRepo.searchAddress(
                query = trimmed,
                biasLat = state.gnss.lat ?: state.cameraRefLat,
                biasLon = state.gnss.lon ?: state.cameraRefLon
            )
            result.fold(
                onSuccess = { list ->
                    _uiState.update {
                        it.copy(
                            addressResults = list,
                            addressSearchStatus = AddressSearchStatus.Idle
                        )
                    }
                },
                onFailure = { err ->
                    _uiState.update {
                        it.copy(
                            addressResults = emptyList(),
                            addressSearchStatus = AddressSearchStatus.Error(err.message ?: "błąd sieci")
                        )
                    }
                }
            )
        }
    }

    fun clearAddressResults() {
        addressSearchJob?.cancel()
        _uiState.update {
            it.copy(
                addressResults = emptyList(),
                addressSearchStatus = AddressSearchStatus.Idle
            )
        }
    }

    fun toggleRecording() {
        val state = _uiState.value
        if (!state.isRecording) {
            val startPt = if (state.gnss.hasFix && state.gnss.lat != null && state.gnss.lon != null) {
                listOf(
                    GeoPoint(
                        lat = state.gnss.lat,
                        lon = state.gnss.lon,
                        timestampMs = System.currentTimeMillis(),
                        altitudeM = state.gnss.altitudeM
                    )
                )
            } else {
                emptyList()
            }
            _uiState.update {
                it.copy(
                    isRecording = true,
                    currentTrack = startPt,
                    recordingStartedAtMs = System.currentTimeMillis(),
                    statusMessage = if (startPt.isEmpty()) "Zapis rozpoczęty — oczekiwanie na fix GNSS" else "Zapis trasy aktywny"
                )
            }
        } else {
            val points = state.currentTrack
            val startedAt = state.recordingStartedAtMs ?: System.currentTimeMillis()
            val endedAt = System.currentTimeMillis()
            _uiState.update { it.copy(isRecording = false, recordingStartedAtMs = null) }
            if (points.size >= 2) {
                val dist = GeoUtils.totalDistanceMeters(points)
                val label = "Trasa " + SimpleDateFormat("dd.MM HH:mm", Locale.US).format(Date(startedAt))
                viewModelScope.launch {
                    trackDao.saveTrackWithPoints(label, startedAt, endedAt, dist, points)
                    _uiState.update {
                        it.copy(statusMessage = "Zapisano trasę (${points.size} pkt · ${GeoUtils.formatDistance(dist)})")
                    }
                }
            } else {
                _uiState.update { it.copy(statusMessage = "Zapis zatrzymany (zbyt mało punktów)") }
            }
        }
    }

    fun toggleNavigation() {
        if (!_uiState.value.isNaviActive) {
            _uiState.update { it.copy(showCitySearchSheet = true) }
        } else {
            stopNavigation()
        }
    }

    fun stopNavigation() {
        routeFetchJob?.cancel()
        voiceNavigator.stop()
        announcedFarSteps.clear()
        announcedNearSteps.clear()
        _uiState.update {
            it.copy(
                isNaviActive = false,
                isRouteLoading = false,
                isRouteReversed = false,
                drivingRoute = null,
                alternativeRoutes = emptyList(),
                selectedRouteIndex = 0,
                destinationName = null,
                destinationPoint = null,
                showRouteOptionsSheet = false,
                currentStepIndex = 0,
                statusMessage = "Nawigacja zatrzymana"
            )
        }
    }

    fun openCitySearchSheet() {
        _uiState.update { it.copy(showCitySearchSheet = true) }
    }

    fun closeCitySearchSheet() {
        _uiState.update { it.copy(showCitySearchSheet = false) }
    }

    fun openRouteOptionsSheet() {
        _uiState.update { it.copy(showRouteOptionsSheet = true) }
    }

    fun closeRouteOptionsSheet() {
        _uiState.update { it.copy(showRouteOptionsSheet = false) }
    }

    fun navigateToPlace(place: PlaceSearchResult) {
        if (place.isOnlineAddress) {
            recordRecentAddress(place)
        }
        val targetPoint = GeoPoint(lat = place.lat, lon = place.lon)
        announcedFarSteps.clear()
        announcedNearSteps.clear()

        _uiState.update {
            it.copy(
                appStage = AppStage.CAR_NAV,
                displayMode = DisplayMode.EARTH,
                autoRotate = false,
                followCar = true,
                car3dMode = true,
                carPanOffsetLat = 0.0,
                carPanOffsetLon = 0.0,
                activeRoute = listOf(targetPoint),
                drivingRoute = null,
                alternativeRoutes = emptyList(),
                selectedRouteIndex = 0,
                currentStepIndex = 0,
                routeIndex = 0,
                isNaviActive = true,
                isRouteReversed = false,
                destinationName = place.title,
                destinationPoint = targetPoint,
                showCitySearchSheet = false,
                showRouteOptionsSheet = true
            )
        }
        recalculateRoutesForCurrentDestination()
    }

    fun toggleAvoidMotorways() {
        _uiState.update {
            it.copy(routeOptions = it.routeOptions.copy(avoidMotorways = !it.routeOptions.avoidMotorways))
        }
        recalculateRoutesForCurrentDestination()
    }

    fun toggleAvoidTolls() {
        _uiState.update {
            it.copy(routeOptions = it.routeOptions.copy(avoidTolls = !it.routeOptions.avoidTolls))
        }
        recalculateRoutesForCurrentDestination()
    }

    fun toggleAvoidFerries() {
        _uiState.update {
            it.copy(routeOptions = it.routeOptions.copy(avoidFerries = !it.routeOptions.avoidFerries))
        }
        recalculateRoutesForCurrentDestination()
    }

    fun selectAlternativeRoute(index: Int) {
        _uiState.update { state ->
            val route = state.alternativeRoutes.getOrNull(index) ?: return@update state
            state.copy(
                selectedRouteIndex = index,
                drivingRoute = route,
                activeRoute = route.geometry,
                currentStepIndex = 0
            )
        }
        announcedFarSteps.clear()
        announcedNearSteps.clear()
    }

    fun confirmSelectedRoute() {
        val state = _uiState.value
        val route = state.drivingRoute
        val destName = state.destinationName ?: "cel"
        _uiState.update {
            it.copy(
                showRouteOptionsSheet = false,
                carMapHalfRangeM = 1800f,
                car3dMode = true,
                followCar = true,
                carPanOffsetLat = 0.0,
                carPanOffsetLon = 0.0,
                statusMessage = if (route != null) {
                    "Trasa: $destName · ${GeoUtils.formatDistance(route.totalDistanceMeters)} · ${GeoUtils.formatDrivingDuration(route.totalDurationSeconds)}"
                } else {
                    "Nawigacja do: $destName"
                }
            )
        }
        if (state.voiceEnabled && route != null) {
            val mins = (route.totalDurationSeconds / 60.0).roundToInt().coerceAtLeast(1)
            val firstStep = route.steps.firstOrNull { it.maneuverType != ManeuverType.DEPART }
                ?: route.steps.firstOrNull()
            val turn = if (firstStep != null && firstStep.maneuverType != ManeuverType.ARRIVE) {
                " ${firstStep.instruction}."
            } else ""
            voiceNavigator.speak("Prowadzę do $destName, czas około $mins minut.$turn")
        }
    }

    private fun recalculateRoutesForCurrentDestination() {
        val state = _uiState.value
        val target = state.destinationPoint ?: return
        val startLat = state.cameraRefLat
        val startLon = state.cameraRefLon
        val options: RouteOptions = state.routeOptions

        routeFetchJob?.cancel()
        _uiState.update { it.copy(isRouteLoading = true) }

        routeFetchJob = viewModelScope.launch {
            val result = osrmRepo.fetchDrivingRoutes(
                fromLat = startLat,
                fromLon = startLon,
                toLat = target.lat,
                toLon = target.lon,
                options = options
            )
            result.fold(
                onSuccess = { routes ->
                    val chosen = routes.first()
                    _uiState.update { cur ->
                        cur.copy(
                            alternativeRoutes = routes,
                            selectedRouteIndex = 0,
                            drivingRoute = chosen,
                            activeRoute = chosen.geometry,
                            currentStepIndex = 0,
                            isRouteLoading = false
                        )
                    }
                },
                onFailure = {
                    val directDist = GeoUtils.haversineMeters(startLat, startLon, target.lat, target.lon)
                    val fallback = DrivingRoute(
                        geometry = listOf(GeoPoint(startLat, startLon), target),
                        totalDistanceMeters = directDist,
                        totalDurationSeconds = directDist / 16.6,
                        steps = emptyList(),
                        summary = "Namiar bezpośredni",
                        isOfflineFallback = true
                    )
                    _uiState.update { cur ->
                        cur.copy(
                            alternativeRoutes = listOf(fallback),
                            selectedRouteIndex = 0,
                            drivingRoute = fallback,
                            activeRoute = fallback.geometry,
                            isRouteLoading = false,
                            statusMessage = "Tryb offline: linia prosta do celu"
                        )
                    }
                }
            )
        }
    }

    fun startRecordedTrackNavigation() {
        val state = _uiState.value
        val src = if (state.currentTrack.size >= 2) state.currentTrack else state.activeRoute
        if (src.size < 2) {
            _uiState.update {
                it.copy(showCitySearchSheet = false, statusMessage = "Nagraj lub załaduj trasę (min. 2 punkty)")
            }
            return
        }
        routeFetchJob?.cancel()
        _uiState.update {
            it.copy(
                appStage = AppStage.CAR_NAV,
                activeRoute = src,
                drivingRoute = null,
                alternativeRoutes = emptyList(),
                selectedRouteIndex = 0,
                routeIndex = 0,
                currentStepIndex = 0,
                isNaviActive = true,
                isRouteLoading = false,
                isRouteReversed = false,
                destinationName = "Nagrana trasa",
                destinationPoint = src.last(),
                showCitySearchSheet = false,
                followCar = true,
                carPanOffsetLat = 0.0,
                carPanOffsetLon = 0.0,
                statusMessage = "Nawigacja po nagranej trasie"
            )
        }
    }

    fun reverseRouteAndNavigate() {
        val state = _uiState.value
        val src = if (state.currentTrack.size >= 2) state.currentTrack else state.activeRoute
        if (src.size < 2) {
            _uiState.update { it.copy(statusMessage = "Brak trasy do odwrócenia (min. 2 punkty)") }
            return
        }
        val rev = src.reversed()
        routeFetchJob?.cancel()
        _uiState.update {
            it.copy(
                appStage = AppStage.CAR_NAV,
                activeRoute = rev,
                drivingRoute = null,
                alternativeRoutes = emptyList(),
                selectedRouteIndex = 0,
                routeIndex = 0,
                currentStepIndex = 0,
                isNaviActive = true,
                isRouteLoading = false,
                isRouteReversed = true,
                destinationName = "Powrót",
                destinationPoint = rev.last(),
                followCar = true,
                carPanOffsetLat = 0.0,
                carPanOffsetLon = 0.0,
                statusMessage = "Trasa odwrócona — prowadzenie powrotne"
            )
        }
    }

    fun openTracksSheet() = _uiState.update { it.copy(showTracksSheet = true) }
    fun closeTracksSheet() = _uiState.update { it.copy(showTracksSheet = false) }
    fun openSatellitesSheet() = _uiState.update { it.copy(showSatellitesSheet = true) }
    fun closeSatellitesSheet() = _uiState.update { it.copy(showSatellitesSheet = false) }

    fun loadSavedTrack(track: SavedTrackSummary, reverse: Boolean) {
        viewModelScope.launch {
            val pts = trackDao.getPoints(track.id).map { it.toGeoPoint() }
            if (pts.size < 2) return@launch
            val route = if (reverse) pts.reversed() else pts
            routeFetchJob?.cancel()
            _uiState.update {
                it.copy(
                    appStage = AppStage.CAR_NAV,
                    currentTrack = pts,
                    activeRoute = route,
                    drivingRoute = null,
                    alternativeRoutes = emptyList(),
                    selectedRouteIndex = 0,
                    routeIndex = 0,
                    currentStepIndex = 0,
                    isNaviActive = reverse,
                    isRouteLoading = false,
                    isRouteReversed = reverse,
                    destinationName = if (reverse) "Powrót: ${track.name}" else null,
                    destinationPoint = if (reverse) route.last() else null,
                    showTracksSheet = false,
                    displayMode = DisplayMode.EARTH,
                    autoRotate = false,
                    followCar = true,
                    carPanOffsetLat = 0.0,
                    carPanOffsetLon = 0.0,
                    statusMessage = if (reverse) "Powrót po: ${track.name}" else "Załadowano: ${track.name}"
                )
            }
        }
    }

    fun deleteSavedTrack(trackId: Long) {
        viewModelScope.launch {
            trackDao.deleteTrack(trackId)
            _uiState.update { it.copy(statusMessage = "Usunięto trasę z archiwum") }
        }
    }

    suspend fun buildGpxForCurrent(): Pair<String, String> {
        val state = _uiState.value
        val pts = when {
            state.currentTrack.isNotEmpty() -> state.currentTrack
            state.activeRoute.isNotEmpty() -> state.activeRoute
            state.gnss.hasFix && state.gnss.lat != null && state.gnss.lon != null -> listOf(
                GeoPoint(state.gnss.lat, state.gnss.lon, altitudeM = state.gnss.altitudeM)
            )
            else -> listOf(GeoPoint(state.cameraRefLat, state.cameraRefLon))
        }
        val name = state.destinationName ?: if (state.isRouteReversed) "AuraGPS_Powrot" else "AuraGPS_Trasa"
        return GeoUtils.suggestGpxFileName(name) to GeoUtils.buildGpxXml(pts, name)
    }

    suspend fun buildGpxForTrack(track: SavedTrackSummary): Pair<String, String> {
        val pts = trackDao.getPoints(track.id).map { it.toGeoPoint() }
        return GeoUtils.suggestGpxFileName(track.name) to GeoUtils.buildGpxXml(pts, track.name)
    }

    fun notifyMessage(msg: String) = _uiState.update { it.copy(statusMessage = msg) }
    fun clearMessage() = _uiState.update { it.copy(statusMessage = null) }

    private fun maybeFetchOsmRoads(lat: Double, lon: Double, force: Boolean = false) {
        val key = String.format(Locale.US, "%.2f,%.2f", lat, lon)
        if (!force && key == lastRoadFetchKey) return
        lastRoadFetchKey = key
        roadFetchJob?.cancel()
        roadFetchJob = viewModelScope.launch {
            _uiState.update { it.copy(roadFetchStatus = RoadFetchStatus.Loading) }
            val result = overpassRepo.fetchRoadsAround(lat, lon)
            result.fold(
                onSuccess = { segments ->
                    _uiState.update {
                        it.copy(
                            roadSegments = segments,
                            roadFetchStatus = RoadFetchStatus.Ready(segments.size)
                        )
                    }
                },
                onFailure = { err ->
                    _uiState.update {
                        it.copy(roadFetchStatus = RoadFetchStatus.Error(err.message ?: "błąd sieci"))
                    }
                }
            )
        }
    }

    private fun loadRecentAddresses(): List<PlaceSearchResult> {
        val raw = prefs.getString("recent_addresses_json", null) ?: return emptyList()
        return runCatching {
            val arr = org.json.JSONArray(raw)
            val list = ArrayList<PlaceSearchResult>(arr.length())
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val title = obj.optString("title").ifBlank { continue }
                val lat = obj.optDouble("lat", Double.NaN)
                val lon = obj.optDouble("lon", Double.NaN)
                if (lat.isNaN() || lon.isNaN()) continue
                list.add(
                    PlaceSearchResult(
                        title = title,
                        subtitle = obj.optString("subtitle"),
                        lat = lat,
                        lon = lon,
                        isOnlineAddress = true,
                        isAuthoritativePl = obj.optBoolean("isAuthoritativePl", false),
                        sourceLabel = obj.optString("sourceLabel", "")
                    )
                )
            }
            list
        }.getOrDefault(emptyList())
    }

    private fun recordRecentAddress(place: PlaceSearchResult) {
        val current = _uiState.value.recentAddresses
        val updated = buildList {
            add(place)
            current.forEach { existing ->
                val same = existing.title.equals(place.title, ignoreCase = true) &&
                    GeoUtils.haversineMeters(existing.lat, existing.lon, place.lat, place.lon) < 50.0
                if (!same && size < 40) add(existing)
            }
        }
        val arr = org.json.JSONArray()
        updated.forEach { item ->
            arr.put(
                org.json.JSONObject().apply {
                    put("title", item.title)
                    put("subtitle", item.subtitle)
                    put("lat", item.lat)
                    put("lon", item.lon)
                    put("isAuthoritativePl", item.isAuthoritativePl)
                    put("sourceLabel", item.sourceLabel)
                }
            )
        }
        prefs.edit { putString("recent_addresses_json", arr.toString()) }
        _uiState.update { it.copy(recentAddresses = updated) }
    }

    override fun onCleared() {
        super.onCleared()
        gnssManager.stop()
        compassManager.stop()
        voiceNavigator.stop()
    }

    class Factory(
        private val gnssManager: GnssLocationManager,
        private val compassManager: CompassSensorManager,
        private val overpassRepo: OverpassRepository,
        private val osrmRepo: OsrmRoutingRepository,
        private val nominatimRepo: NominatimGeocodingRepository,
        private val geoAssetsRepo: GeoAssetsRepository,
        private val offlineMapsRepo: OfflineMapsRepository,
        private val trackDao: TrackDao,
        private val voiceNavigator: VoiceNavigator,
        private val prefs: android.content.SharedPreferences
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return AuraViewModel(
                gnssManager,
                compassManager,
                overpassRepo,
                osrmRepo,
                nominatimRepo,
                geoAssetsRepo,
                offlineMapsRepo,
                trackDao,
                voiceNavigator,
                prefs
            ) as T
        }
    }
}
