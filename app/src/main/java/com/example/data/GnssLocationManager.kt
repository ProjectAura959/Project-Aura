package com.example.data

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.location.GnssStatus
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import androidx.core.content.ContextCompat
import com.example.model.ConstellationType
import com.example.model.GnssSnapshot
import com.example.model.SatelliteInfo
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

class GnssLocationManager(private val context: Context) {
    private val locationManager =
        context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager

    private val mainHandler = Handler(Looper.getMainLooper())

    private val _snapshot = MutableStateFlow(GnssSnapshot())
    val snapshot: StateFlow<GnssSnapshot> = _snapshot.asStateFlow()

    private var prevGpsSpeedMs: Double? = null
    private var prevGpsElapsedNanos: Long? = null
    private var smoothAccelMs2: Double = 0.0
    private var isStarted = false

    private val locationListener = object : LocationListener {
        override fun onLocationChanged(location: Location) {
            applyLocation(location)
        }

        override fun onProviderEnabled(provider: String) {
            if (provider == LocationManager.GPS_PROVIDER) {
                _snapshot.update { it.copy(isGpsEnabled = true) }
            }
        }

        override fun onProviderDisabled(provider: String) {
            if (provider == LocationManager.GPS_PROVIDER) {
                _snapshot.update { it.copy(isGpsEnabled = false) }
            }
        }

        @Deprecated("Deprecated in Java")
        override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) = Unit
    }

    private val gnssStatusCallback = object : GnssStatus.Callback() {
        override fun onSatelliteStatusChanged(status: GnssStatus) {
            val count = status.satelliteCount
            var used = 0
            val list = ArrayList<SatelliteInfo>(count)
            for (i in 0 until count) {
                val isUsed = status.usedInFix(i)
                if (isUsed) used++
                list.add(
                    SatelliteInfo(
                        svid = status.getSvid(i),
                        constellation = mapConstellation(status.getConstellationType(i)),
                        azimuthDeg = status.getAzimuthDegrees(i),
                        elevationDeg = status.getElevationDegrees(i),
                        cn0DbHz = status.getCn0DbHz(i),
                        usedInFix = isUsed
                    )
                )
            }
            list.sortWith(
                compareByDescending<SatelliteInfo> { it.usedInFix }
                    .thenByDescending { it.cn0DbHz }
            )
            _snapshot.update {
                it.copy(
                    satVisible = count,
                    satUsed = used,
                    satellites = list
                )
            }
        }
    }

    fun hasLocationPermission(): Boolean {
        val fine = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        val coarse = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.ACCESS_COARSE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        return fine || coarse
    }

    fun start() {
        val lm = locationManager ?: return
        if (!hasLocationPermission()) return
        if (isStarted) return

        val fineGranted = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED

        val gpsEnabled = runCatching { lm.isProviderEnabled(LocationManager.GPS_PROVIDER) }
            .getOrDefault(false)
        _snapshot.update { it.copy(isGpsEnabled = gpsEnabled) }

        try {
            if (fineGranted && lm.allProviders.contains(LocationManager.GPS_PROVIDER)) {
                lm.requestLocationUpdates(
                    LocationManager.GPS_PROVIDER,
                    500L,
                    0f,
                    locationListener,
                    Looper.getMainLooper()
                )
                lm.getLastKnownLocation(LocationManager.GPS_PROVIDER)?.let { applyLocation(it, isCached = true) }
            }
            if (lm.allProviders.contains(LocationManager.NETWORK_PROVIDER)) {
                lm.requestLocationUpdates(
                    LocationManager.NETWORK_PROVIDER,
                    3000L,
                    5f,
                    locationListener,
                    Looper.getMainLooper()
                )
                if (!_snapshot.value.hasFix) {
                    lm.getLastKnownLocation(LocationManager.NETWORK_PROVIDER)?.let { applyLocation(it, isCached = true) }
                }
            }
            if (fineGranted) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    lm.registerGnssStatusCallback(
                        ContextCompat.getMainExecutor(context),
                        gnssStatusCallback
                    )
                } else {
                    @Suppress("DEPRECATION")
                    lm.registerGnssStatusCallback(gnssStatusCallback, mainHandler)
                }
            }
            isStarted = true
        } catch (_: SecurityException) {
            isStarted = false
        } catch (_: IllegalArgumentException) {
            isStarted = false
        }
    }

    fun stop() {
        val lm = locationManager ?: return
        if (!isStarted) return
        runCatching { lm.removeUpdates(locationListener) }
        runCatching { lm.unregisterGnssStatusCallback(gnssStatusCallback) }
        prevGpsSpeedMs = null
        prevGpsElapsedNanos = null
        smoothAccelMs2 = 0.0
        isStarted = false
    }

    private fun applyLocation(location: Location, isCached: Boolean = false) {
        val current = _snapshot.value
        val isFromGps = location.provider == LocationManager.GPS_PROVIDER
        val fixTimeMs = location.time.takeIf { it > 0L } ?: System.currentTimeMillis()
        // Avoid overwriting a fresh GPS fix with a coarse network location
        if (!isFromGps && current.provider == LocationManager.GPS_PROVIDER) {
            val ageMs = System.currentTimeMillis() - (current.lastFixTimeMs ?: 0L)
            if (ageMs < 10_000L) return
        }

        val speedMs = if (location.hasSpeed()) location.speed.toDouble().coerceAtLeast(0.0) else 0.0
        val speedKmh = (speedMs * 3.6).toFloat()

        // Pure GPS longitudinal acceleration derived strictly from consecutive live GPS speed deltas
        var hasAccelEst = current.hasAccelEstimate
        if (isFromGps && !isCached) {
            val nowNanos = location.elapsedRealtimeNanos
            if (location.hasSpeed()) {
                val prevSpd = prevGpsSpeedMs
                val prevTime = prevGpsElapsedNanos
                if (prevSpd != null && prevTime != null) {
                    val dtSec = (nowNanos - prevTime) / 1_000_000_000.0
                    if (dtSec in 0.25..4.5) {
                        val rawAccel = ((speedMs - prevSpd) / dtSec).coerceIn(-12.0, 12.0)
                        smoothAccelMs2 = if (!hasAccelEst) {
                            rawAccel
                        } else if (speedKmh < 1.5f && prevSpd < 0.42) {
                            0.0
                        } else {
                            smoothAccelMs2 + (rawAccel - smoothAccelMs2) * 0.45
                        }
                        hasAccelEst = true
                    } else if (dtSec > 4.5) {
                        smoothAccelMs2 = 0.0
                        hasAccelEst = false
                    }
                }
                prevGpsSpeedMs = speedMs
                prevGpsElapsedNanos = nowNanos
            } else if (prevGpsElapsedNanos != null && (nowNanos - (prevGpsElapsedNanos ?: nowNanos)) > 4_500_000_000L) {
                smoothAccelMs2 = 0.0
                hasAccelEst = false
                prevGpsSpeedMs = null
                prevGpsElapsedNanos = null
            }
        }
        val accelMs2 = if (hasAccelEst && kotlin.math.abs(smoothAccelMs2) >= 0.05) {
            smoothAccelMs2.toFloat()
        } else {
            0f
        }
        val accelG = accelMs2 / 9.80665f

        // Ignore wandering GPS bearings while stopped or creeping below 2.5 km/h
        val bearing = when {
            location.hasBearing() && (speedKmh >= 2.5f || current.bearingDeg == null) -> location.bearing
            else -> current.bearingDeg
        }
        val acc = if (location.hasAccuracy()) location.accuracy else current.accuracyM
        val alt = if (location.hasAltitude()) location.altitude else current.altitudeM

        _snapshot.update {
            it.copy(
                lat = location.latitude,
                lon = location.longitude,
                speedKmh = speedKmh.coerceAtLeast(0f),
                accelMs2 = accelMs2,
                accelG = accelG,
                hasAccelEstimate = hasAccelEst,
                bearingDeg = bearing,
                accuracyM = acc,
                altitudeM = alt,
                provider = location.provider,
                lastFixTimeMs = fixTimeMs,
                hasFix = true
            )
        }
    }

    private fun mapConstellation(type: Int): ConstellationType = when (type) {
        GnssStatus.CONSTELLATION_GPS -> ConstellationType.GPS
        GnssStatus.CONSTELLATION_GALILEO -> ConstellationType.GALILEO
        GnssStatus.CONSTELLATION_GLONASS -> ConstellationType.GLONASS
        GnssStatus.CONSTELLATION_BEIDOU -> ConstellationType.BEIDOU
        GnssStatus.CONSTELLATION_QZSS -> ConstellationType.QZSS
        GnssStatus.CONSTELLATION_SBAS -> ConstellationType.SBAS
        GnssStatus.CONSTELLATION_IRNSS -> ConstellationType.IRNSS
        else -> ConstellationType.UNKNOWN
    }
}
