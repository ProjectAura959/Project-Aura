package com.example.data

import com.example.model.RoadClass
import com.example.model.RoadSegment
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.net.URLEncoder
import java.util.Locale
import java.util.concurrent.TimeUnit

class OverpassRepository {
    private val client = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .build()

    private val endpoints = listOf(
        "https://overpass-api.de/api/interpreter",
        "https://lz4.overpass-api.de/api/interpreter",
        "https://overpass.kumi.systems/api/interpreter"
    )

    private val cache = mutableMapOf<String, List<RoadSegment>>()

    suspend fun fetchRoadsAround(
        lat: Double,
        lon: Double,
        radiusMeters: Int = 5800
    ): Result<List<RoadSegment>> = withContext(Dispatchers.IO) {
        val key = String.format(Locale.US, "%.2f,%.2f", lat, lon)
        cache[key]?.let { return@withContext Result.success(it) }

        val localRadius = radiusMeters.coerceAtMost(3800)
        val accessRadius = radiusMeters.coerceAtMost(2200)

        // Multi-tier Polish road fetch:
        // - Major/secondary/tertiary roads across wide area for route context
        // - Residential, unclassified & living_street (strefa zamieszkania) closer in
        // - Service/access roads (excluding huge parking aisles) & paved rural tracks for last-mile accuracy
        val query = String.format(
            Locale.US,
            "[out:json][timeout:16];(" +
                "way[\"highway\"~\"motorway|trunk|primary|secondary|tertiary|motorway_link|trunk_link|primary_link|secondary_link|tertiary_link\"](around:%d,%.4f,%.4f);" +
                "way[\"highway\"~\"residential|unclassified|living_street\"](around:%d,%.4f,%.4f);" +
                "way[\"highway\"=\"service\"][\"service\"!~\"parking_aisle|drive-through\"](around:%d,%.4f,%.4f);" +
                "way[\"highway\"=\"track\"][\"tracktype\"~\"grade1|grade2\"](around:%d,%.4f,%.4f);" +
                ");out geom;",
            radiusMeters, lat, lon,
            localRadius, lat, lon,
            accessRadius, lat, lon,
            accessRadius, lat, lon
        )

        val encoded = "data=" + URLEncoder.encode(query, Charsets.UTF_8.name())
        val body = encoded.toRequestBody("application/x-www-form-urlencoded".toMediaType())

        var lastError: Throwable? = null
        for (url in endpoints) {
            val attempt = runCatching {
                val request = Request.Builder()
                    .url(url)
                    .header("User-Agent", "AuraGPS-CarNav-Android/1.1")
                    .post(body)
                    .build()

                client.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) {
                        error("HTTP ${response.code}")
                    }
                    val raw = response.body?.string() ?: error("Pusta odpowiedź")
                    val root = JSONObject(raw)
                    val elements = root.optJSONArray("elements") ?: return@use emptyList()
                    val ways = ArrayList<RoadSegment>(elements.length())
                    for (i in 0 until elements.length()) {
                        val el = elements.optJSONObject(i) ?: continue
                        if (el.optString("type") != "way") continue
                        val geom = el.optJSONArray("geometry") ?: continue
                        if (geom.length() < 2) continue
                        val highwayTag = el.optJSONObject("tags")?.optString("highway").orEmpty()
                        val roadClass = when (highwayTag) {
                            "motorway", "trunk", "motorway_link", "trunk_link" -> RoadClass.MOTORWAY
                            "primary", "primary_link" -> RoadClass.PRIMARY
                            "secondary", "secondary_link" -> RoadClass.SECONDARY
                            "tertiary", "tertiary_link" -> RoadClass.TERTIARY
                            else -> RoadClass.LOCAL
                        }
                        val pts = ArrayList<Pair<Double, Double>>(geom.length())
                        for (j in 0 until geom.length()) {
                            val pt = geom.optJSONObject(j) ?: continue
                            pts.add(pt.getDouble("lat") to pt.getDouble("lon"))
                        }
                        if (pts.size >= 2) {
                            ways.add(RoadSegment(roadClass = roadClass, points = pts))
                        }
                    }
                    // Sort so local/access streets draw first and highways render cleanly on top
                    ways.sortByDescending { it.roadClass.ordinal }
                    cache[key] = ways
                    ways
                }
            }
            if (attempt.isSuccess) return@withContext attempt
            lastError = attempt.exceptionOrNull()
        }

        Result.failure(lastError ?: IllegalStateException("Błąd pobierania sieci dróg"))
    }
}
