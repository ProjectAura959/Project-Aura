package com.example.data

import com.example.model.DrivingRoute
import com.example.model.GeoPoint
import com.example.model.ManeuverType
import com.example.model.NavStep
import com.example.model.RouteOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.util.Locale
import java.util.concurrent.TimeUnit

class OsrmRoutingRepository {
    private val client = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .build()

    suspend fun fetchDrivingRoutes(
        fromLat: Double,
        fromLon: Double,
        toLat: Double,
        toLon: Double,
        options: RouteOptions = RouteOptions()
    ): Result<List<DrivingRoute>> = withContext(Dispatchers.IO) {
        val excludes = buildList {
            if (options.avoidMotorways) add("motorway")
            if (options.avoidTolls) add("toll")
            if (options.avoidFerries) add("ferry")
        }

        // First attempt with requested exclude filters & alternatives
        val primaryAttempt = executeRouteQuery(fromLat, fromLon, toLat, toLon, excludes)
        if (primaryAttempt.isSuccess) {
            return@withContext primaryAttempt
        }

        // If public OSRM rejects exclude parameter (e.g. HTTP 400), retry without exclude & inform caller
        if (excludes.isNotEmpty()) {
            val fallbackAttempt = executeRouteQuery(fromLat, fromLon, toLat, toLon, emptyList())
            return@withContext fallbackAttempt.map { routes ->
                routes.map {
                    it.copy(
                        excludeAppliedNote = "Serwer OSRM nie obsługuje tego filtra — pokazano trasy alternatywne"
                    )
                }
            }
        }
        primaryAttempt
    }

    private fun executeRouteQuery(
        fromLat: Double,
        fromLon: Double,
        toLat: Double,
        toLon: Double,
        excludes: List<String>
    ): Result<List<DrivingRoute>> {
        val excludeParam = if (excludes.isNotEmpty()) {
            "&exclude=${excludes.joinToString(",")}"
        } else {
            ""
        }
        val url = String.format(
            Locale.US,
            "https://router.project-osrm.org/route/v1/driving/%.6f,%.6f;%.6f,%.6f?overview=full&geometries=geojson&steps=true&alternatives=3%s",
            fromLon,
            fromLat,
            toLon,
            toLat,
            excludeParam
        )

        return runCatching {
            val request = Request.Builder()
                .url(url)
                .header("User-Agent", "AuraGPS-CarNav-Android/1.0")
                .get()
                .build()

            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) error("HTTP ${response.code}")
                val raw = response.body?.string() ?: error("Pusta odpowiedź OSRM")
                val root = JSONObject(raw)
                if (root.optString("code") != "Ok") {
                    error("Brak trasy drogowej")
                }
                val routesArr = root.optJSONArray("routes") ?: error("Brak tras")
                if (routesArr.length() == 0) error("Brak tras")

                val parsed = ArrayList<DrivingRoute>(routesArr.length())
                for (rIdx in 0 until routesArr.length()) {
                    val route = routesArr.getJSONObject(rIdx)
                    val totalDist = route.optDouble("distance", 0.0)
                    val totalDur = route.optDouble("duration", 0.0)

                    val geometry = ArrayList<GeoPoint>()
                    val coords = route.optJSONObject("geometry")?.optJSONArray("coordinates")
                    if (coords != null) {
                        for (i in 0 until coords.length()) {
                            val pt = coords.optJSONArray(i) ?: continue
                            if (pt.length() < 2) continue
                            geometry.add(GeoPoint(lat = pt.getDouble(1), lon = pt.getDouble(0)))
                        }
                    }
                    if (geometry.isEmpty()) {
                        geometry.add(GeoPoint(fromLat, fromLon))
                        geometry.add(GeoPoint(toLat, toLon))
                    }

                    val steps = ArrayList<NavStep>()
                    val refCounts = mutableMapOf<String, Double>()
                    var legSummary = ""
                    var usesMotorway = false

                    val legs = route.optJSONArray("legs")
                    if (legs != null) {
                        for (l in 0 until legs.length()) {
                            val legObj = legs.optJSONObject(l) ?: continue
                            if (legSummary.isBlank()) {
                                legSummary = legObj.optString("summary", "")
                            }
                            val legSteps = legObj.optJSONArray("steps") ?: continue
                            for (s in 0 until legSteps.length()) {
                                val st = legSteps.optJSONObject(s) ?: continue
                                val man = st.optJSONObject("maneuver") ?: continue
                                val loc = man.optJSONArray("location") ?: continue
                                val typeStr = man.optString("type", "")
                                val modStr = man.optString("modifier", "")
                                val exitNum = if (man.has("exit")) man.optInt("exit", 0) else 0
                                val refStr = st.optString("ref", "")
                                val nameStr = st.optString("name", "")
                                val street = nameStr.ifBlank { refStr }
                                val dist = st.optDouble("distance", 0.0)

                                // Track primary highway refs to detect motorways & summarize route
                                if (refStr.isNotBlank()) {
                                    val firstRef = refStr.substringBefore(";").trim()
                                    if (firstRef.startsWith("A") && firstRef.drop(1).all { it.isDigit() }) {
                                        usesMotorway = true
                                    }
                                    refCounts[firstRef] = (refCounts[firstRef] ?: 0.0) + dist
                                }

                                val (mType, text) = mapManeuverToPolish(typeStr, modStr, exitNum)
                                steps.add(
                                    NavStep(
                                        instruction = text,
                                        streetName = street,
                                        maneuverType = mType,
                                        location = GeoPoint(lat = loc.getDouble(1), lon = loc.getDouble(0)),
                                        distanceFromStartStepM = dist
                                    )
                                )
                            }
                        }
                    }

                    val topRefs = refCounts.entries
                        .sortedByDescending { it.value }
                        .take(2)
                        .map { it.key }
                    val summary = when {
                        topRefs.isNotEmpty() -> "przez ${topRefs.joinToString(", ")}"
                        legSummary.isNotBlank() -> "przez $legSummary"
                        else -> if (rIdx == 0) "Trasa główna" else "Trasa alternatywna"
                    }

                    parsed.add(
                        DrivingRoute(
                            geometry = geometry,
                            totalDistanceMeters = totalDist,
                            totalDurationSeconds = totalDur,
                            steps = steps,
                            summary = summary,
                            usesMotorway = usesMotorway,
                            isOfflineFallback = false
                        )
                    )
                }
                parsed
            }
        }
    }

    private fun mapManeuverToPolish(
        type: String,
        modifier: String,
        exit: Int
    ): Pair<ManeuverType, String> {
        return when (type) {
            "depart" -> ManeuverType.DEPART to "Jedź prosto"
            "arrive" -> ManeuverType.ARRIVE to "Jesteś u celu"
            "roundabout", "rotary" -> {
                val txt = if (exit > 0) "Rondo: zjedź $exit. zjazdem" else "Wjedź na rondo"
                ManeuverType.ROUNDABOUT to txt
            }
            "exit roundabout", "exit rotary" -> ManeuverType.SLIGHT_RIGHT to "Zjedź z ronda"
            "off ramp" -> when (modifier) {
                "left", "slight left" -> ManeuverType.SLIGHT_LEFT to "Zjedź w lewo"
                else -> ManeuverType.SLIGHT_RIGHT to "Zjedź w prawo"
            }
            "fork", "merge", "on ramp" -> when (modifier) {
                "left", "slight left", "sharp left" -> ManeuverType.SLIGHT_LEFT to "Trzymaj się lewej"
                "right", "slight right", "sharp right" -> ManeuverType.SLIGHT_RIGHT to "Trzymaj się prawej"
                else -> ManeuverType.STRAIGHT to "Jedź prosto"
            }
            else -> when (modifier) {
                "left" -> ManeuverType.TURN_LEFT to "Skręć w lewo"
                "right" -> ManeuverType.TURN_RIGHT to "Skręć w prawo"
                "slight left" -> ManeuverType.SLIGHT_LEFT to "Lekko w lewo"
                "slight right" -> ManeuverType.SLIGHT_RIGHT to "Lekko w prawo"
                "sharp left" -> ManeuverType.SHARP_LEFT to "Ostro w lewo"
                "sharp right" -> ManeuverType.SHARP_RIGHT to "Ostro w prawo"
                "uturn" -> ManeuverType.UTURN to "Zawróć"
                else -> ManeuverType.STRAIGHT to "Jedź prosto"
            }
        }
    }
}
