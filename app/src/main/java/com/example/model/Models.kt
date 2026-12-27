package com.example.model

enum class AppStage {
    INTRO_ZOOM,
    CAR_NAV,
    GLOBE_VIEW,
    COMPASS_3D
}

enum class DisplayMode {
    EARTH,
    RADAR
}

enum class ConstellationType(val shortLabel: String, val fullName: String) {
    GPS("GPS", "GPS (USA)"),
    GALILEO("GAL", "Galileo (EU)"),
    GLONASS("GLO", "GLONASS (RU)"),
    BEIDOU("BDS", "BeiDou (CN)"),
    QZSS("QZS", "QZSS (JP)"),
    SBAS("SBA", "SBAS"),
    IRNSS("IRN", "NavIC (IN)"),
    UNKNOWN("OTH", "Inne")
}

enum class RoadClass {
    MOTORWAY,
    PRIMARY,
    SECONDARY,
    TERTIARY,
    LOCAL
}

data class RoadSegment(
    val roadClass: RoadClass,
    val points: List<Pair<Double, Double>>
)

enum class ManeuverType {
    DEPART,
    STRAIGHT,
    TURN_LEFT,
    TURN_RIGHT,
    SLIGHT_LEFT,
    SLIGHT_RIGHT,
    SHARP_LEFT,
    SHARP_RIGHT,
    UTURN,
    ROUNDABOUT,
    ARRIVE
}

data class NavStep(
    val instruction: String,
    val streetName: String,
    val maneuverType: ManeuverType,
    val location: GeoPoint,
    val distanceFromStartStepM: Double
)

data class RouteOptions(
    val avoidMotorways: Boolean = false,
    val avoidTolls: Boolean = false,
    val avoidFerries: Boolean = false
)

data class DrivingRoute(
    val geometry: List<GeoPoint>,
    val totalDistanceMeters: Double,
    val totalDurationSeconds: Double,
    val steps: List<NavStep>,
    val summary: String = "",
    val usesMotorway: Boolean = false,
    val isOfflineFallback: Boolean = false,
    val excludeAppliedNote: String? = null
)

data class PlaceSearchResult(
    val title: String,
    val subtitle: String,
    val lat: Double,
    val lon: Double,
    val isOnlineAddress: Boolean,
    val isAuthoritativePl: Boolean = false,
    val sourceLabel: String = ""
)

data class CompassSnapshot(
    val azimuthDeg: Float = 0f,
    val pitchDeg: Float = 0f,
    val rollDeg: Float = 0f,
    val horizonRollDeg: Float = 0f,
    val horizonPitchDeg: Float = 0f,
    val hasSensorData: Boolean = false,
    val hasHorizonSensor: Boolean = false,
    val hasMagnetometer: Boolean = true
)

data class GeoPoint(
    val lat: Double,
    val lon: Double,
    val timestampMs: Long = System.currentTimeMillis(),
    val altitudeM: Double? = null
)

data class CityItem(
    val name: String,
    val lat: Double,
    val lon: Double,
    val pop: Int
)

data class SatelliteInfo(
    val svid: Int,
    val constellation: ConstellationType,
    val azimuthDeg: Float,
    val elevationDeg: Float,
    val cn0DbHz: Float,
    val usedInFix: Boolean
)

data class GnssSnapshot(
    val lat: Double? = null,
    val lon: Double? = null,
    val speedKmh: Float = 0f,
    val accelMs2: Float = 0f,
    val accelG: Float = 0f,
    val hasAccelEstimate: Boolean = false,
    val bearingDeg: Float? = null,
    val accuracyM: Float? = null,
    val altitudeM: Double? = null,
    val satVisible: Int = 0,
    val satUsed: Int = 0,
    val satellites: List<SatelliteInfo> = emptyList(),
    val provider: String? = null,
    val lastFixTimeMs: Long? = null,
    val hasFix: Boolean = false,
    val isGpsEnabled: Boolean = true
)

sealed interface RoadFetchStatus {
    data object Idle : RoadFetchStatus
    data object Loading : RoadFetchStatus
    data class Ready(val wayCount: Int) : RoadFetchStatus
    data class Error(val message: String) : RoadFetchStatus
}

sealed interface AddressSearchStatus {
    data object Idle : AddressSearchStatus
    data object Loading : AddressSearchStatus
    data class Error(val message: String) : AddressSearchStatus
}

data class OfflineCountryPack(
    val isoCode: String,
    val namePl: String,
    val region: String,
    val includePrimaryRoads: Boolean,
    val isDownloaded: Boolean = false,
    val sizeBytes: Long = 0L,
    val cityCount: Int = 0,
    val roadCount: Int = 0,
    val downloadedAtMs: Long? = null
)

sealed interface OfflineDownloadState {
    data object Idle : OfflineDownloadState
    data class Downloading(val isoCode: String, val stepLabel: String) : OfflineDownloadState
    data class Error(val isoCode: String, val message: String) : OfflineDownloadState
}

data class SavedTrackSummary(
    val id: Long,
    val name: String,
    val startedAtMs: Long,
    val endedAtMs: Long,
    val distanceMeters: Double,
    val pointCount: Int
)

data class GeoAssets(
    val countries: List<List<Pair<Float, Float>>> = emptyList(),
    val cities: List<CityItem> = emptyList(),
    val isLoaded: Boolean = false
)

data class AuraUiState(
    val appStage: AppStage = AppStage.INTRO_ZOOM,
    val displayMode: DisplayMode = DisplayMode.EARTH,
    val hasLocationPermission: Boolean = false,
    val gnss: GnssSnapshot = GnssSnapshot(),
    val compass: CompassSnapshot = CompassSnapshot(),
    // Globe camera state
    val zoom: Float = 0.42f,
    val yawRad: Double = -0.32,
    val pitchRad: Double = 0.85,
    val autoRotate: Boolean = false,
    // Car navigation map state
    val carMapHalfRangeM: Float = 1600f,
    val car3dMode: Boolean = true,
    val headingUp: Boolean = true,
    val followCar: Boolean = true,
    val carPanOffsetLat: Double = 0.0,
    val carPanOffsetLon: Double = 0.0,
    val voiceEnabled: Boolean = true,
    val horizonTiltEnabled: Boolean = true,
    val topSpeedoEnabled: Boolean = true,
    // Shared UI toggles
    val showHud: Boolean = true,
    val showCities: Boolean = true,
    val showRoads: Boolean = true,
    val useDms: Boolean = false,
    // Recording & routing state
    val isRecording: Boolean = false,
    val isNaviActive: Boolean = false,
    val isRouteLoading: Boolean = false,
    val isRouteReversed: Boolean = false,
    val routeOptions: RouteOptions = RouteOptions(),
    val alternativeRoutes: List<DrivingRoute> = emptyList(),
    val selectedRouteIndex: Int = 0,
    val currentTrack: List<GeoPoint> = emptyList(),
    val activeRoute: List<GeoPoint> = emptyList(),
    val drivingRoute: DrivingRoute? = null,
    val currentStepIndex: Int = 0,
    val routeIndex: Int = 0,
    val recordingStartedAtMs: Long? = null,
    // Roads & tracks
    val roadSegments: List<RoadSegment> = emptyList(),
    val roadFetchStatus: RoadFetchStatus = RoadFetchStatus.Idle,
    val offlinePacks: List<OfflineCountryPack> = emptyList(),
    val offlineDownloadState: OfflineDownloadState = OfflineDownloadState.Idle,
    val offlineCities: List<CityItem> = emptyList(),
    val offlineRoads: List<RoadSegment> = emptyList(),
    val savedTracks: List<SavedTrackSummary> = emptyList(),
    // Address search state
    val addressResults: List<PlaceSearchResult> = emptyList(),
    val recentAddresses: List<PlaceSearchResult> = emptyList(),
    val addressSearchStatus: AddressSearchStatus = AddressSearchStatus.Idle,
    // Sheets & messages
    val showTracksSheet: Boolean = false,
    val showSatellitesSheet: Boolean = false,
    val showCitySearchSheet: Boolean = false,
    val showRouteOptionsSheet: Boolean = false,
    val showMenuSheet: Boolean = false,
    val showOfflineMapsSheet: Boolean = false,
    val colorTheme: com.example.ui.theme.AppColorTheme = com.example.ui.theme.AppColorTheme.GREEN,
    val destinationName: String? = null,
    val destinationPoint: GeoPoint? = null,
    val statusMessage: String? = null
) {
    // Camera reference falls back to Konin, PL before first real fix (never sets hasFix = true)
    val cameraRefLat: Double get() = gnss.lat ?: 52.2234
    val cameraRefLon: Double get() = gnss.lon ?: 18.2512
    val mapCenterLat: Double get() = if (followCar) cameraRefLat else cameraRefLat + carPanOffsetLat
    val mapCenterLon: Double get() = if (followCar) cameraRefLon else cameraRefLon + carPanOffsetLon
}
