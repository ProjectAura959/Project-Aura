package com.example

import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.ui.AuraGpsScreen
import com.example.ui.AuraViewModel
import com.example.ui.theme.AuraGpsTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT)
        )
        val container = (application as AuraGpsApp).container
        setContent {
            val vm: AuraViewModel = viewModel(
                factory = AuraViewModel.Factory(
                    gnssManager = container.gnssLocationManager,
                    compassManager = container.compassSensorManager,
                    overpassRepo = container.overpassRepository,
                    osrmRepo = container.osrmRoutingRepository,
                    nominatimRepo = container.nominatimRepository,
                    geoAssetsRepo = container.geoAssetsRepository,
                    offlineMapsRepo = container.offlineMapsRepository,
                    trackDao = container.trackDao,
                    voiceNavigator = container.voiceNavigator,
                    prefs = container.prefs
                )
            )
            val uiState by vm.uiState.collectAsStateWithLifecycle()
            AuraGpsTheme(colorTheme = uiState.colorTheme) {
                AuraGpsScreen(viewModel = vm)
            }
        }
    }
}
