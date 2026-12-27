package com.example

import android.app.Application
import com.example.data.CompassSensorManager
import com.example.data.GeoAssetsRepository
import com.example.data.GnssLocationManager
import com.example.data.NominatimGeocodingRepository
import com.example.data.OfflineMapsRepository
import com.example.data.OsrmRoutingRepository
import com.example.data.OverpassRepository
import com.example.data.db.TrackDatabase
import com.example.util.VoiceNavigator

class AppContainer(application: Application) {
    val trackDatabase: TrackDatabase = TrackDatabase.getInstance(application)
    val trackDao = trackDatabase.trackDao()
    val gnssLocationManager = GnssLocationManager(application)
    val compassSensorManager = CompassSensorManager(application)
    val overpassRepository = OverpassRepository()
    val osrmRoutingRepository = OsrmRoutingRepository()
    val nominatimRepository = NominatimGeocodingRepository()
    val geoAssetsRepository = GeoAssetsRepository(application)
    val offlineMapsRepository = OfflineMapsRepository(application)
    val voiceNavigator = VoiceNavigator(application)
    val prefs = application.getSharedPreferences("aura_gps_prefs", android.content.Context.MODE_PRIVATE)
}

class AuraGpsApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
    }

    override fun onTerminate() {
        container.compassSensorManager.stop()
        container.voiceNavigator.shutdown()
        super.onTerminate()
    }
}
