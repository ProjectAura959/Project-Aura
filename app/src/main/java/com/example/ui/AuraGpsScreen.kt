package com.example.ui

import android.Manifest
import android.app.Activity
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.model.AppStage
import com.example.model.DisplayMode
import com.example.ui.components.AuraHudOverlay
import com.example.ui.components.CarNavCanvas
import com.example.ui.components.CarNavHud
import com.example.ui.components.CitySearchSheet
import com.example.ui.components.Compass3DScreen
import com.example.ui.components.GlobeCanvas
import com.example.ui.components.NavMenuSheet
import com.example.ui.components.OfflineMapsSheet
import com.example.ui.components.RadarSkyplotCanvas
import com.example.ui.components.RouteOptionsSheet
import com.example.ui.components.SatellitesSheet
import com.example.ui.components.TracksSheet
import com.example.ui.theme.AuraPanelBg
import com.example.ui.theme.AuraVoidBlack
import com.example.ui.theme.LocalAuraPalette
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.PI
import kotlin.math.pow

@Composable
fun AuraGpsScreen(viewModel: AuraViewModel) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val assets by viewModel.geoAssets.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()
    val pal = LocalAuraPalette.current

    val introProgress = remember { Animatable(0f) }

    var uiVisible by remember { mutableStateOf(true) }
    var bumpCounter by remember { mutableIntStateOf(0) }
    var carFullscreen by rememberSaveable { mutableStateOf(false) }
    var pendingGpxContent by remember { mutableStateOf<String?>(null) }
    val fullscreenHint = stringResource(R.string.status_fullscreen_hint)

    val view = LocalView.current
    LaunchedEffect(carFullscreen, state.appStage) {
        val window = (context as? Activity)?.window ?: return@LaunchedEffect
        val controller = WindowCompat.getInsetsController(window, view)
        if (carFullscreen && state.appStage == AppStage.CAR_NAV) {
            controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            controller.hide(WindowInsetsCompat.Type.systemBars())
        } else {
            controller.show(WindowInsetsCompat.Type.systemBars())
        }
    }
    DisposableEffect(Unit) {
        onDispose {
            val window = (context as? Activity)?.window ?: return@onDispose
            WindowCompat.getInsetsController(window, view).show(WindowInsetsCompat.Type.systemBars())
        }
    }

    val bumpUi: () -> Unit = {
        uiVisible = true
        bumpCounter++
    }

    // Keep screen awake while driving or using the 3D compass
    DisposableEffect(state.appStage) {
        val window = (context as? Activity)?.window
        if (state.appStage == AppStage.CAR_NAV || state.appStage == AppStage.COMPASS_3D) {
            window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        } else {
            window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
        onDispose {
            window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }

    // Start/stop accelerometer & compass sensors during 3D car nav and compass screens
    DisposableEffect(state.appStage) {
        if (state.appStage == AppStage.COMPASS_3D || state.appStage == AppStage.CAR_NAV) {
            viewModel.startCompass()
        } else {
            viewModel.stopCompass()
        }
        onDispose {
            viewModel.stopCompass()
        }
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { result ->
        val granted = result[Manifest.permission.ACCESS_FINE_LOCATION] == true ||
            result[Manifest.permission.ACCESS_COARSE_LOCATION] == true
        viewModel.onPermissionResult(granted)
        bumpUi()
    }

    val requestLocationPermissions: () -> Unit = {
        permissionLauncher.launch(
            arrayOf(
                Manifest.permission.ACCESS_FINE_LOCATION,
                Manifest.permission.ACCESS_COARSE_LOCATION
            )
        )
    }

    val gpxExportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/gpx+xml")
    ) { uri ->
        val xml = pendingGpxContent
        pendingGpxContent = null
        if (uri != null && xml != null) {
            scope.launch {
                val ok = withContext(Dispatchers.IO) {
                    runCatching {
                        context.contentResolver.openOutputStream(uri)?.use { out ->
                            out.write(xml.toByteArray(Charsets.UTF_8))
                        } ?: error("Nie można otworzyć pliku")
                    }.isSuccess
                }
                viewModel.notifyMessage(
                    if (ok) "Wyeksportowano plik GPX" else "Nie udało się zapisać pliku GPX"
                )
            }
        }
    }

    LaunchedEffect(Unit) {
        if (!state.hasLocationPermission) {
            requestLocationPermissions()
        } else {
            viewModel.prefetchRoadsForCurrentArea()
        }
    }

    LaunchedEffect(state.appStage) {
        if (state.appStage != AppStage.INTRO_ZOOM) return@LaunchedEffect
        introProgress.snapTo(0f)
        introProgress.animateTo(
            targetValue = 1f,
            animationSpec = tween(durationMillis = 3600, easing = FastOutSlowInEasing)
        )
        viewModel.completeIntroZoom()
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> {
                    viewModel.startGnssIfPermitted()
                    val stage = viewModel.uiState.value.appStage
                    if (stage == AppStage.COMPASS_3D || stage == AppStage.CAR_NAV) {
                        viewModel.startCompass()
                    }
                }
                Lifecycle.Event.ON_STOP -> {
                    viewModel.stopCompass()
                    if (!viewModel.uiState.value.isRecording && !viewModel.uiState.value.isNaviActive) {
                        viewModel.stopGnss()
                    }
                }
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    LaunchedEffect(state.appStage, state.autoRotate, state.displayMode) {
        if (state.appStage != AppStage.GLOBE_VIEW || !state.autoRotate || state.displayMode != DisplayMode.EARTH) {
            return@LaunchedEffect
        }
        var lastNs = 0L
        while (isActive) {
            withFrameNanos { frameNs ->
                if (lastNs != 0L) {
                    val dt = (frameNs - lastNs) / 1_000_000_000.0
                    viewModel.advanceAutoRotate(dt * 0.18)
                }
                lastNs = frameNs
            }
        }
    }

    LaunchedEffect(
        state.appStage,
        bumpCounter,
        state.showTracksSheet,
        state.showSatellitesSheet,
        state.showCitySearchSheet,
        state.showRouteOptionsSheet,
        state.showMenuSheet,
        state.showOfflineMapsSheet,
        state.hasLocationPermission
    ) {
        if (
            state.appStage != AppStage.GLOBE_VIEW ||
            state.showTracksSheet ||
            state.showSatellitesSheet ||
            state.showCitySearchSheet ||
            state.showRouteOptionsSheet ||
            state.showMenuSheet ||
            state.showOfflineMapsSheet ||
            !state.hasLocationPermission
        ) {
            uiVisible = true
            return@LaunchedEffect
        }
        delay(6_000L)
        uiVisible = false
    }

    LaunchedEffect(state.statusMessage) {
        if (state.statusMessage != null) {
            delay(3_200L)
            viewModel.clearMessage()
        }
    }

    BackHandler(
        enabled = (carFullscreen && state.appStage == AppStage.CAR_NAV) ||
            state.appStage == AppStage.GLOBE_VIEW ||
            state.appStage == AppStage.COMPASS_3D
    ) {
        when {
            carFullscreen && state.appStage == AppStage.CAR_NAV -> carFullscreen = false
            state.appStage == AppStage.COMPASS_3D -> viewModel.switchToCarNav()
            state.displayMode == DisplayMode.RADAR -> viewModel.toggleDisplayMode()
            else -> viewModel.switchToCarNav()
        }
    }

    val safeBottomInsets = WindowInsets.navigationBars.union(WindowInsets.displayCutout)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(AuraVoidBlack)
    ) {
        when (state.appStage) {
            AppStage.INTRO_ZOOM -> {
                val p = introProgress.value
                val targetYaw = -Math.toRadians(state.cameraRefLon)
                val targetPitch = Math.toRadians(state.cameraRefLat).coerceIn(-PI / 2.0, PI / 2.0)

                val startYaw = targetYaw - 1.35
                val startPitch = 0.25

                val flyT = ((p - 0.22f) / 0.66f).coerceIn(0f, 1f)
                val easedFly = FastOutSlowInEasing.transform(flyT)
                val zoomExp = flyT.toDouble().pow(2.45).toFloat()

                val animYaw = if (p < 0.22f) {
                    startYaw + (p / 0.22f) * 0.24
                } else {
                    (startYaw + 0.24) + (targetYaw - (startYaw + 0.24)) * easedFly
                }
                val animPitch = if (p < 0.22f) {
                    startPitch
                } else {
                    startPitch + (targetPitch - startPitch) * easedFly
                }
                val animZoom = 0.42f + zoomExp * 3.85f
                val carRevealAlpha = ((p - 0.78f) / 0.22f).coerceIn(0f, 1f)

                val introGlobeState = state.copy(
                    yawRad = animYaw,
                    pitchRad = animPitch,
                    zoom = animZoom,
                    showRoads = p > 0.55f
                )

                if (carRevealAlpha > 0f) {
                    CarNavCanvas(
                        state = state.copy(carMapHalfRangeM = 1600f + (1f - carRevealAlpha) * 2800f),
                        assets = assets,
                        mapContentDescription = stringResource(R.string.cd_car_map_canvas),
                        onPanMap = { _, _ -> },
                        onPinchZoom = { _ -> },
                        modifier = Modifier.graphicsLayer { alpha = carRevealAlpha }
                    )
                }

                GlobeCanvas(
                    state = introGlobeState,
                    assets = assets,
                    globeContentDescription = stringResource(R.string.cd_globe_canvas),
                    onDrag = { _, _ -> },
                    onPinchZoom = { _ -> },
                    onUserTap = { viewModel.completeIntroZoom() },
                    modifier = Modifier.graphicsLayer { alpha = 1f - carRevealAlpha }
                )

                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = { viewModel.completeIntroZoom() }
                        )
                        .windowInsetsPadding(safeBottomInsets)
                        .padding(bottom = 42.dp),
                    contentAlignment = Alignment.BottomCenter
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                        modifier = Modifier.graphicsLayer { alpha = (1f - carRevealAlpha * 1.4f).coerceIn(0f, 1f) }
                    ) {
                        Text(
                            text = "AURA GPS",
                            style = MaterialTheme.typography.titleMedium.copy(
                                fontSize = 20.sp,
                                letterSpacing = 4.sp
                            ),
                            color = pal.primary
                        )
                        Text(
                            text = stringResource(
                                if (p < 0.35f) R.string.intro_locating else R.string.intro_zooming
                            ),
                            style = MaterialTheme.typography.labelMedium.copy(letterSpacing = 1.6.sp),
                            color = pal.primary
                        )
                        Text(
                            text = stringResource(R.string.intro_skip_hint),
                            style = MaterialTheme.typography.labelSmall,
                            color = pal.textMuted,
                            modifier = Modifier.padding(top = 6.dp)
                        )
                    }
                }
            }

            AppStage.CAR_NAV -> {
                CarNavCanvas(
                    state = state,
                    assets = assets,
                    mapContentDescription = stringResource(R.string.cd_car_map_canvas),
                    onPanMap = viewModel::onCarMapPan,
                    onPinchZoom = viewModel::multiplyCarMapRange,
                    onUserTap = {
                        if (carFullscreen) carFullscreen = false
                    }
                )
                CarNavHud(
                    state = state,
                    onOpenCitySearch = viewModel::openCitySearchSheet,
                    onStopNavi = viewModel::stopNavigation,
                    onOpenMenu = viewModel::openMenuSheet,
                    onToggle3dMode = viewModel::toggleCar3dMode,
                    onToggleHeadingUp = viewModel::toggleHeadingUp,
                    onToggleVoice = viewModel::toggleVoice,
                    onRecenterCar = viewModel::centerOnPosition,
                    onZoomIn = { viewModel.multiplyCarMapRange(0.68f) },
                    onZoomOut = { viewModel.multiplyCarMapRange(1.48f) },
                    onOpenSatellites = viewModel::openSatellitesSheet,
                    onToggleCoordFormat = viewModel::toggleCoordFormat,
                    onRequestPermission = requestLocationPermissions,
                    isFullscreen = carFullscreen,
                    onToggleFullscreen = {
                        carFullscreen = !carFullscreen
                        if (carFullscreen) {
                            viewModel.notifyMessage(fullscreenHint)
                        }
                    },
                    onToggleTopSpeedo = viewModel::toggleTopSpeedo
                )
            }

            AppStage.COMPASS_3D -> {
                Compass3DScreen(
                    state = state,
                    onSwitchToCarNav = viewModel::switchToCarNav,
                    onSwitchToGlobe = viewModel::switchToGlobeView,
                    onOpenCitySearch = viewModel::openCitySearchSheet
                )
            }

            AppStage.GLOBE_VIEW -> {
                when (state.displayMode) {
                    DisplayMode.EARTH -> {
                        GlobeCanvas(
                            state = state,
                            assets = assets,
                            globeContentDescription = stringResource(R.string.cd_globe_canvas),
                            onDrag = { dx, dy -> viewModel.onGlobeDrag(dx, dy) },
                            onPinchZoom = { factor -> viewModel.multiplyZoom(factor) },
                            onUserTap = bumpUi
                        )
                    }
                    DisplayMode.RADAR -> {
                        RadarSkyplotCanvas(
                            satellites = state.gnss.satellites,
                            radarContentDescription = stringResource(R.string.cd_radar_canvas),
                            onUserTap = bumpUi
                        )
                    }
                }

                AuraHudOverlay(
                    state = state,
                    uiVisible = uiVisible,
                    onBumpUi = bumpUi,
                    onToggleMode = viewModel::toggleDisplayMode,
                    onCenter = viewModel::switchToCarNav,
                    onToggleAutoRotate = viewModel::toggleAutoRotate,
                    onToggleHud = viewModel::toggleHud,
                    onToggleCities = viewModel::toggleCities,
                    onToggleRoads = viewModel::toggleRoads,
                    onOpenTracks = viewModel::openTracksSheet,
                    onOpenCompass3D = viewModel::switchToCompass3D,
                    onZoomIn = { viewModel.stepZoom(0.08f) },
                    onZoomOut = { viewModel.stepZoom(-0.08f) },
                    onOpenSatellites = viewModel::openSatellitesSheet,
                    onToggleCoordFormat = viewModel::toggleCoordFormat,
                    onToggleNavi = viewModel::toggleNavigation,
                    onToggleRec = viewModel::toggleRecording,
                    onReverseRoute = viewModel::reverseRouteAndNavigate,
                    onExportGpx = {
                        scope.launch {
                            val (fileName, xml) = viewModel.buildGpxForCurrent()
                            pendingGpxContent = xml
                            gpxExportLauncher.launch(fileName)
                        }
                    },
                    onRequestPermission = requestLocationPermissions
                )
            }
        }

        AnimatedVisibility(
            visible = state.statusMessage != null && state.appStage != AppStage.INTRO_ZOOM,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .windowInsetsPadding(safeBottomInsets)
                .padding(
                    bottom = when {
                        state.appStage == AppStage.CAR_NAV && carFullscreen -> 28.dp
                        state.appStage == AppStage.CAR_NAV -> 154.dp
                        else -> 76.dp
                    },
                    start = 20.dp,
                    end = 20.dp
                )
        ) {
            state.statusMessage?.let { msg ->
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = AuraPanelBg,
                    border = BorderStroke(1.dp, pal.primary),
                    modifier = Modifier.widthIn(max = 520.dp)
                ) {
                    Text(
                        text = msg,
                        style = MaterialTheme.typography.labelLarge,
                        color = pal.textPrimary,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 9.dp)
                    )
                }
            }
        }

        if (state.showTracksSheet) {
            TracksSheet(
                tracks = state.savedTracks,
                onDismiss = viewModel::closeTracksSheet,
                onLoadTrack = { track, reverse -> viewModel.loadSavedTrack(track, reverse) },
                onExportTrack = { track ->
                    scope.launch {
                        val (fileName, xml) = viewModel.buildGpxForTrack(track)
                        pendingGpxContent = xml
                        gpxExportLauncher.launch(fileName)
                    }
                },
                onDeleteTrack = viewModel::deleteSavedTrack
            )
        }

        if (state.showSatellitesSheet) {
            SatellitesSheet(
                gnss = state.gnss,
                hasPermission = state.hasLocationPermission,
                onDismiss = viewModel::closeSatellitesSheet
            )
        }

        if (state.showCitySearchSheet) {
            val allCities = remember(assets.cities, state.offlineCities) {
                assets.cities + state.offlineCities
            }
            CitySearchSheet(
                cities = allCities,
                addressResults = state.addressResults,
                recentAddresses = state.recentAddresses,
                addressSearchStatus = state.addressSearchStatus,
                hasFix = state.gnss.hasFix,
                currentLat = state.gnss.lat,
                currentLon = state.gnss.lon,
                recordedTrackPointCount = state.currentTrack.size,
                onQueryAddress = viewModel::searchAddresses,
                onClearAddressResults = viewModel::clearAddressResults,
                onDismiss = viewModel::closeCitySearchSheet,
                onSelectPlace = { place ->
                    viewModel.navigateToPlace(place)
                    bumpUi()
                },
                onStartRecordedTrackNavi = {
                    viewModel.startRecordedTrackNavigation()
                    bumpUi()
                }
            )
        }

        if (state.showRouteOptionsSheet) {
            RouteOptionsSheet(
                destinationName = state.destinationName,
                options = state.routeOptions,
                routes = state.alternativeRoutes,
                selectedIndex = state.selectedRouteIndex,
                isLoading = state.isRouteLoading,
                onDismiss = viewModel::closeRouteOptionsSheet,
                onToggleAvoidMotorways = viewModel::toggleAvoidMotorways,
                onToggleAvoidTolls = viewModel::toggleAvoidTolls,
                onToggleAvoidFerries = viewModel::toggleAvoidFerries,
                onSelectRoute = viewModel::selectAlternativeRoute,
                onConfirmRoute = {
                    viewModel.confirmSelectedRoute()
                    bumpUi()
                }
            )
        }

        if (state.showMenuSheet) {
            NavMenuSheet(
                state = state,
                onDismiss = viewModel::closeMenuSheet,
                onSelectTheme = viewModel::setColorTheme,
                onOpenRouteOptions = {
                    viewModel.closeMenuSheet()
                    viewModel.openRouteOptionsSheet()
                },
                onOpenCompass3D = {
                    viewModel.closeMenuSheet()
                    viewModel.switchToCompass3D()
                },
                onSwitchToGlobe = {
                    viewModel.closeMenuSheet()
                    viewModel.switchToGlobeView()
                },
                onToggleRec = {
                    viewModel.toggleRecording()
                    viewModel.closeMenuSheet()
                },
                onReverseRoute = {
                    viewModel.reverseRouteAndNavigate()
                    viewModel.closeMenuSheet()
                },
                onOpenTracks = {
                    viewModel.closeMenuSheet()
                    viewModel.openTracksSheet()
                },
                onOpenOfflineMaps = {
                    viewModel.closeMenuSheet()
                    viewModel.openOfflineMapsSheet()
                },
                onToggleHorizonTilt = viewModel::toggleHorizonTilt,
                onCalibrateSensors = viewModel::calibrateSensors,
                onExportGpx = {
                    viewModel.closeMenuSheet()
                    scope.launch {
                        val (fileName, xml) = viewModel.buildGpxForCurrent()
                        pendingGpxContent = xml
                        gpxExportLauncher.launch(fileName)
                    }
                }
            )
        }

        if (state.showOfflineMapsSheet) {
            OfflineMapsSheet(
                packs = state.offlinePacks,
                downloadState = state.offlineDownloadState,
                onDownloadCountry = viewModel::downloadOfflineCountry,
                onDeleteCountry = viewModel::deleteOfflineCountry,
                onDismiss = viewModel::closeOfflineMapsSheet
            )
        }
    }
}
