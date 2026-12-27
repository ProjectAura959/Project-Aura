package com.example.util

import com.example.model.GeoPoint
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

object GeoUtils {
    private const val EARTH_RADIUS_M = 6_371_000.0

    fun haversineMeters(a: GeoPoint, b: GeoPoint): Double =
        haversineMeters(a.lat, a.lon, b.lat, b.lon)

    fun haversineMeters(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
        val dLat = Math.toRadians(lat2 - lat1)
        val dLon = Math.toRadians(lon2 - lon1)
        val sinLat = sin(dLat / 2.0)
        val sinLon = sin(dLon / 2.0)
        val h = sinLat * sinLat +
            cos(Math.toRadians(lat1)) * cos(Math.toRadians(lat2)) * sinLon * sinLon
        return 2.0 * EARTH_RADIUS_M * asin(sqrt(h.coerceIn(0.0, 1.0)))
    }

    fun bearingDegrees(fromLat: Double, fromLon: Double, toLat: Double, toLon: Double): Double {
        val phi1 = Math.toRadians(fromLat)
        val phi2 = Math.toRadians(toLat)
        val dLon = Math.toRadians(toLon - fromLon)
        val y = sin(dLon) * cos(phi2)
        val x = cos(phi1) * sin(phi2) - sin(phi1) * cos(phi2) * cos(dLon)
        return ((atan2(y, x) * 180.0 / PI) + 360.0) % 360.0
    }

    fun totalDistanceMeters(points: List<GeoPoint>): Double {
        if (points.size < 2) return 0.0
        var total = 0.0
        for (i in 1 until points.size) {
            total += haversineMeters(points[i - 1], points[i])
        }
        return total
    }

    fun formatDistance(meters: Double): String {
        return if (meters >= 1000.0) {
            String.format(Locale.US, "%.1f km", meters / 1000.0)
        } else {
            "${meters.roundToInt()} m"
        }
    }

    fun formatCoord(lat: Double, lon: Double, useDms: Boolean): String {
        return if (!useDms) {
            val latDir = if (lat >= 0.0) "N" else "S"
            val lonDir = if (lon >= 0.0) "E" else "W"
            String.format(Locale.US, "%.4f°%s, %.4f°%s", abs(lat), latDir, abs(lon), lonDir)
        } else {
            "${toDms(lat, "N", "S")}, ${toDms(lon, "E", "W")}"
        }
    }

    private fun toDms(value: Double, pos: String, neg: String): String {
        val a = abs(value)
        val d = floor(a).toInt()
        val mFloat = (a - d) * 60.0
        val m = floor(mFloat).toInt()
        val s = ((mFloat - m) * 60.0).roundToInt()
        val adjS = if (s == 60) 0 else s
        val adjM = if (s == 60) m + 1 else m
        val finalM = if (adjM == 60) 0 else adjM
        val finalD = if (adjM == 60) d + 1 else d
        val dir = if (value >= 0.0) pos else neg
        return "$finalD°$finalM'$adjS\"$dir"
    }

    fun formatDuration(durationMs: Long): String {
        val totalSec = (durationMs / 1000L).coerceAtLeast(0L)
        val h = totalSec / 3600L
        val m = (totalSec % 3600L) / 60L
        val s = totalSec % 60L
        return if (h > 0) {
            String.format(Locale.US, "%d:%02d:%02d", h, m, s)
        } else {
            String.format(Locale.US, "%02d:%02d", m, s)
        }
    }

    fun formatDrivingDuration(durationSec: Double): String {
        val totalMin = (durationSec / 60.0).roundToInt().coerceAtLeast(1)
        val h = totalMin / 60
        val m = totalMin % 60
        return if (h > 0) "${h}h ${m}m" else "$m min"
    }

    fun formatEtaClock(durationSec: Double): String {
        val arrivalMs = System.currentTimeMillis() + (durationSec * 1000.0).toLong()
        return SimpleDateFormat("HH:mm", Locale.forLanguageTag("pl-PL")).format(Date(arrivalMs))
    }

    fun formatTrackDate(timestampMs: Long): String {
        val sdf = SimpleDateFormat("dd.MM HH:mm", Locale.forLanguageTag("pl-PL"))
        return sdf.format(Date(timestampMs))
    }

    fun suggestGpxFileName(trackName: String? = null): String {
        val stamp = SimpleDateFormat("yyyyMMdd_HHmm", Locale.US).format(Date())
        val base = trackName
            ?.lowercase(Locale.US)
            ?.replace(Regex("[^a-z0-9]+"), "_")
            ?.trim('_')
            ?.take(24)
            .orEmpty()
        return if (base.isNotEmpty()) "aura_${base}_$stamp.gpx" else "aura_trasa_$stamp.gpx"
    }

    fun buildGpxXml(points: List<GeoPoint>, trackName: String): String {
        val iso = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }
        val safeName = trackName
            .replace("&", "&amp;")
            .replace("<", "&lt;")
            .replace(">", "&gt;")
        return buildString(capacity = 256 + points.size * 96) {
            append("""<?xml version="1.0" encoding="UTF-8"?>""")
            append('\n')
            append("""<gpx version="1.1" creator="AuraGPS" xmlns="http://www.topografix.com/GPX/1/1">""")
            append('\n')
            append("  <trk><name>").append(safeName).append("</name><trkseg>\n")
            for (pt in points) {
                append(String.format(Locale.US, """    <trkpt lat="%.7f" lon="%.7f">""", pt.lat, pt.lon))
                if (pt.altitudeM != null) {
                    append(String.format(Locale.US, "<ele>%.1f</ele>", pt.altitudeM))
                }
                append("<time>").append(iso.format(Date(pt.timestampMs))).append("</time>")
                append("</trkpt>\n")
            }
            append("  </trkseg></trk>\n")
            append("</gpx>\n")
        }
    }
}
