package com.example.data

import com.example.model.PlaceSearchResult
import com.example.util.GeoUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import kotlin.math.abs

/**
 * Hybrid geocoding repository combining:
 * 1) Official Polish GUGiK UUG (PRG / TERYT) address register — exact building numbers,
 *    villages, colonies, postcodes, and counties across all of Poland (free, no API key).
 * 2) Enhanced OpenStreetMap Nominatim — typo tolerance, POIs, rich Polish administrative
 *    fallback fields (hamlet, suburb, neighbourhood, county), and European coverage.
 */
class NominatimGeocodingRepository {
    private val client = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(12, TimeUnit.SECONDS)
        .build()

    private val queryCache = ConcurrentHashMap<String, List<PlaceSearchResult>>()

    suspend fun searchAddress(
        query: String,
        biasLat: Double? = null,
        biasLon: Double? = null
    ): Result<List<PlaceSearchResult>> = withContext(Dispatchers.IO) {
        val trimmed = query.trim().replace(Regex("\\s+"), " ")
        if (trimmed.length < 3) return@withContext Result.success(emptyList())

        val cacheKey = buildString {
            append(trimmed.lowercase(Locale.forLanguageTag("pl-PL")))
            if (biasLat != null && biasLon != null) {
                append('|')
                append(String.format(Locale.US, "%.1f,%.1f", biasLat, biasLon))
            }
        }
        queryCache[cacheKey]?.let { return@withContext Result.success(it) }

        val shouldQueryPoland = isLikelyPolandQuery(trimmed, biasLat, biasLon)

        val merged = coroutineScope {
            val gugikDeferred = if (shouldQueryPoland) {
                async { runCatching { queryGugikUug(trimmed) } }
            } else {
                null
            }
            val osmDeferred = async {
                runCatching { queryNominatim(trimmed, biasLat, biasLon) }
            }

            val gugikRes = gugikDeferred?.await()
            val osmRes = osmDeferred.await()

            val gugikList = gugikRes?.getOrNull().orEmpty()
            val osmList = osmRes.getOrNull().orEmpty()

            if (gugikList.isEmpty() && osmList.isEmpty()) {
                val err = osmRes.exceptionOrNull() ?: gugikRes?.exceptionOrNull()
                if (err != null) return@coroutineScope Result.failure(err)
                return@coroutineScope Result.success(emptyList())
            }

            val combined = mergeAndRankResults(
                query = trimmed,
                gugikResults = gugikList,
                osmResults = osmList,
                biasLat = biasLat,
                biasLon = biasLon
            )
            Result.success(combined)
        }

        merged.onSuccess { list ->
            if (list.isNotEmpty()) {
                if (queryCache.size > 100) queryCache.clear()
                queryCache[cacheKey] = list
            }
        }
        merged
    }

    private fun isLikelyPolandQuery(query: String, biasLat: Double?, biasLon: Double?): Boolean {
        val inPolandBounds = biasLat != null && biasLon != null &&
            biasLat in 48.8..55.1 && biasLon in 14.0..24.3
        if (inPolandBounds) return true
        val lower = query.lowercase(Locale.forLanguageTag("pl-PL"))
        return lower.any { it in "ąćęłńóśźż" } ||
            lower.contains("ul.") ||
            lower.contains("al.") ||
            lower.contains("pl.") ||
            lower.contains("os.") ||
            lower.contains("polska")
    }

    private fun queryGugikUug(rawQuery: String): List<PlaceSearchResult> {
        val variants = buildGugikQueryVariants(rawQuery)
        val collected = ArrayList<PlaceSearchResult>()

        for (variant in variants) {
            val encoded = URLEncoder.encode(variant, Charsets.UTF_8.name())
            val url = "https://services.gugik.gov.pl/uug/?request=GetAddress&address=$encoded&srid=4326"
            val request = Request.Builder()
                .url(url)
                .header("User-Agent", "AuraGPS-CarNav-Android/1.1 (https://auragps.local)")
                .header("Accept", "application/json")
                .get()
                .build()

            val hit = runCatching {
                client.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) error("GUGiK HTTP ${response.code}")
                    val raw = response.body?.string() ?: return@use emptyList()
                    parseGugikResponse(raw)
                }
            }.getOrDefault(emptyList())

            if (hit.isNotEmpty()) {
                collected.addAll(hit)
                // Stop after first variant that yields exact street/building results
                if (hit.any { it.title.any(Char::isDigit) } || collected.size >= 6) {
                    break
                }
            }
        }
        return collected
    }

    /**
     * Generates UUG-friendly Polish address formats, since GUGiK expects
     * "Miejscowość, Ulica Numer" or "Miejscowość Numer" rather than free-form strings.
     */
    private fun buildGugikQueryVariants(query: String): List<String> {
        val cleaned = query
            .replace(Regex("\\b(ul|ulica)\\.?\\s*", RegexOption.IGNORE_CASE), "")
            .replace(Regex("\\s*,\\s*"), ", ")
            .replace(Regex("\\s+"), " ")
            .trim()
        val variants = LinkedHashSet<String>()
        if (cleaned.isNotBlank()) variants.add(cleaned)

        // If no comma is present and query has >= 2 words, try inserting comma after city name:
        // e.g. "Warszawa Marszałkowska 1" -> "Warszawa, Marszałkowska 1"
        if (!cleaned.contains(',')) {
            val tokens = cleaned.split(' ')
            if (tokens.size >= 2) {
                val hasNumber = tokens.last().any(Char::isDigit)
                if (tokens.size >= 3 || !hasNumber) {
                    variants.add("${tokens[0]}, ${tokens.drop(1).joinToString(" ")}")
                }
                if (tokens.size >= 3) {
                    // Support 2-word Polish city names like "Nowy Sącz", "Zielona Góra", "Bielsko Biała"
                    variants.add("${tokens[0]} ${tokens[1]}, ${tokens.drop(2).joinToString(" ")}")
                    // Also try reversed street-first input: "Marszałkowska 1 Warszawa" -> "Warszawa, Marszałkowska 1"
                    if (tokens.last().none(Char::isDigit)) {
                        variants.add("${tokens.last()}, ${tokens.dropLast(1).joinToString(" ")}")
                    }
                }
            }
        }
        return variants.toList().take(3)
    }

    private fun parseGugikResponse(raw: String): List<PlaceSearchResult> {
        val root = JSONObject(raw)
        val status = root.optString("status", "")
        if (status.isNotEmpty() && !status.equals("OK", ignoreCase = true) && !status.equals("ok", ignoreCase = true)) {
            return emptyList()
        }

        val items = ArrayList<JSONObject>()
        when (val resAny = root.opt("results")) {
            is JSONArray -> {
                for (i in 0 until resAny.length()) {
                    resAny.optJSONObject(i)?.let(items::add)
                }
            }
            is JSONObject -> {
                val keys = resAny.keys()
                while (keys.hasNext()) {
                    val key = keys.next()
                    resAny.optJSONObject(key)?.let(items::add)
                }
            }
            else -> return emptyList()
        }

        val parsed = ArrayList<PlaceSearchResult>(items.size)
        for (obj in items) {
            val coords = extractGugikCoords(obj) ?: continue
            val (lat, lon) = coords
            // Sanity check for WGS84 coordinates in/near Poland
            if (lat !in 48.0..56.0 || lon !in 13.0..25.5) continue

            val city = obj.optString("city").trim()
            val street = obj.optString("street").trim()
            val number = obj.optString("number").trim()
            val postcode = obj.optString("code").ifBlank { obj.optString("postal_code") }.trim()
            val county = obj.optString("county").trim()
            val commune = obj.optString("commune").trim()
            val voivodeship = obj.optString("voivodeship").trim()
            val rawAddress = obj.optString("address").trim()
            val objType = obj.optString("type").trim()

            val title = when {
                street.isNotBlank() && number.isNotBlank() -> "$street $number"
                street.isNotBlank() -> street
                city.isNotBlank() && number.isNotBlank() -> "$city $number"
                rawAddress.isNotBlank() -> rawAddress.substringAfter(",").trim().ifBlank { rawAddress }
                city.isNotBlank() -> city
                else -> continue
            }

            val subtitleParts = mutableListOf<String>()
            val cityLabel = when {
                postcode.isNotBlank() && city.isNotBlank() -> "$postcode $city"
                city.isNotBlank() -> city
                postcode.isNotBlank() -> postcode
                else -> ""
            }
            if (cityLabel.isNotBlank() && !title.equals(city, ignoreCase = true)) {
                subtitleParts.add(cityLabel)
            }
            if (commune.isNotBlank() && !commune.equals(city, ignoreCase = true)) {
                subtitleParts.add("gm. $commune")
            }
            if (county.isNotBlank() && !county.equals(city, ignoreCase = true) && !county.equals(commune, ignoreCase = true)) {
                subtitleParts.add("pow. $county")
            }
            if (voivodeship.isNotBlank()) {
                subtitleParts.add("woj. ${voivodeship.lowercase(Locale.forLanguageTag("pl-PL"))}")
            }
            val sourceTag = when {
                objType.contains("adres", ignoreCase = true) || number.isNotBlank() -> "PRG adres"
                street.isNotBlank() -> "PRG ulica"
                else -> "PRG"
            }
            subtitleParts.add(sourceTag)

            parsed.add(
                PlaceSearchResult(
                    title = title,
                    subtitle = subtitleParts.joinToString(" · "),
                    lat = lat,
                    lon = lon,
                    isOnlineAddress = true,
                    isAuthoritativePl = true,
                    sourceLabel = "PRG"
                )
            )
            if (parsed.size >= 8) break
        }
        return parsed
    }

    private fun extractGugikCoords(obj: JSONObject): Pair<Double, Double>? {
        val x = obj.optString("x").toDoubleOrNull()
        val y = obj.optString("y").toDoubleOrNull()
        if (x != null && y != null && y in 48.0..56.0 && x in 13.0..25.5) {
            return y to x
        }
        val wkt = obj.optString("geometry_wkt").ifBlank { obj.optString("geom") }.trim()
        if (wkt.isBlank()) return null

        // Parse POINT(lon lat) or compute centroid for LINESTRING/POLYGON
        val pairRegex = Regex("""(-?\d+\.\d+)\s+(-?\d+\.\d+)""")
        val matches = pairRegex.findAll(wkt).toList()
        if (matches.isEmpty()) return null
        var sumLon = 0.0
        var sumLat = 0.0
        var count = 0
        for (m in matches) {
            val lon = m.groupValues[1].toDoubleOrNull() ?: continue
            val lat = m.groupValues[2].toDoubleOrNull() ?: continue
            sumLon += lon
            sumLat += lat
            count++
        }
        if (count == 0) return null
        return (sumLat / count) to (sumLon / count)
    }

    private fun queryNominatim(
        trimmed: String,
        biasLat: Double?,
        biasLon: Double?
    ): List<PlaceSearchResult> {
        val encoded = URLEncoder.encode(trimmed, Charsets.UTF_8.name())
        val viewboxParam = if (biasLat != null && biasLon != null) {
            String.format(
                Locale.US,
                "&viewbox=%.3f,%.3f,%.3f,%.3f&bounded=0",
                biasLon - 2.2,
                biasLat + 1.6,
                biasLon + 2.2,
                biasLat - 1.6
            )
        } else {
            ""
        }
        val url =
            "https://nominatim.openstreetmap.org/search?q=$encoded&format=jsonv2&addressdetails=1&dedupe=1&limit=10&accept-language=pl$viewboxParam"

        val request = Request.Builder()
            .url(url)
            .header("User-Agent", "AuraGPS-CarNav-Android/1.1 (https://auragps.local)")
            .header("Accept", "application/json")
            .get()
            .build()

        return client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                error("HTTP ${response.code}")
            }
            val raw = response.body?.string() ?: error("Pusta odpowiedź")
            val arr = JSONArray(raw)
            val results = ArrayList<PlaceSearchResult>(arr.length())
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val lat = obj.optString("lat").toDoubleOrNull() ?: continue
                val lon = obj.optString("lon").toDoubleOrNull() ?: continue
                val displayName = obj.optString("display_name", "")
                val addr = obj.optJSONObject("address")

                val title = if (addr != null) {
                    val road = addr.optString("road")
                        .ifBlank { addr.optString("pedestrian") }
                        .ifBlank { addr.optString("square") }
                        .ifBlank { addr.optString("residential") }
                    val house = addr.optString("house_number")
                    val locality = addr.optString("city")
                        .ifBlank { addr.optString("town") }
                        .ifBlank { addr.optString("village") }
                        .ifBlank { addr.optString("hamlet") }
                        .ifBlank { addr.optString("isolated_dwelling") }
                        .ifBlank { addr.optString("municipality") }
                    val poiName = obj.optString("name")
                    when {
                        road.isNotBlank() && house.isNotBlank() -> "$road $house"
                        road.isNotBlank() -> road
                        poiName.isNotBlank() && house.isNotBlank() -> "$poiName $house"
                        poiName.isNotBlank() -> poiName
                        locality.isNotBlank() && house.isNotBlank() -> "$locality $house"
                        locality.isNotBlank() -> locality
                        else -> displayName.substringBefore(",").trim()
                    }
                } else {
                    displayName.substringBefore(",").trim()
                }

                val subtitleParts = mutableListOf<String>()
                if (addr != null) {
                    val district = addr.optString("suburb")
                        .ifBlank { addr.optString("city_district") }
                        .ifBlank { addr.optString("quarter") }
                        .ifBlank { addr.optString("neighbourhood") }
                    val city = addr.optString("city")
                        .ifBlank { addr.optString("town") }
                        .ifBlank { addr.optString("village") }
                        .ifBlank { addr.optString("hamlet") }
                        .ifBlank { addr.optString("isolated_dwelling") }
                        .ifBlank { addr.optString("municipality") }
                    val county = addr.optString("county")
                    val postcode = addr.optString("postcode")
                    val state = addr.optString("state")
                    val country = addr.optString("country")

                    if (district.isNotBlank() && !title.contains(district, ignoreCase = true)) {
                        subtitleParts.add(district)
                    }
                    if (city.isNotBlank() && !title.equals(city, ignoreCase = true)) {
                        subtitleParts.add(if (postcode.isNotBlank()) "$postcode $city" else city)
                    } else if (postcode.isNotBlank()) {
                        subtitleParts.add(postcode)
                    }
                    if (county.isNotBlank() && !county.equals(city, ignoreCase = true)) {
                        subtitleParts.add(county)
                    }
                    if (state.isNotBlank()) {
                        subtitleParts.add(state)
                    }
                    if (country.isNotBlank() && !country.equals("Polska", ignoreCase = true)) {
                        subtitleParts.add(country)
                    }
                }
                val subtitle = if (subtitleParts.isNotEmpty()) {
                    subtitleParts.joinToString(" · ")
                } else {
                    displayName.substringAfter(",", "").trim()
                }

                results.add(
                    PlaceSearchResult(
                        title = title.ifBlank { displayName },
                        subtitle = subtitle,
                        lat = lat,
                        lon = lon,
                        isOnlineAddress = true,
                        isAuthoritativePl = false,
                        sourceLabel = "OSM"
                    )
                )
            }
            results
        }
    }

    private fun mergeAndRankResults(
        query: String,
        gugikResults: List<PlaceSearchResult>,
        osmResults: List<PlaceSearchResult>,
        biasLat: Double?,
        biasLon: Double?
    ): List<PlaceSearchResult> {
        val normQuery = normalizePl(query)
        val queryHasDigits = normQuery.any(Char::isDigit)

        val deduped = ArrayList<PlaceSearchResult>(gugikResults.size + osmResults.size)

        // Authoritative Polish GUGiK PRG points go in first so duplicates keep PRG coordinates
        for (item in gugikResults + osmResults) {
            val itemNorm = normalizePl(item.title)
            val isDup = deduped.any { existing ->
                val close = GeoUtils.haversineMeters(existing.lat, existing.lon, item.lat, item.lon) < 40.0
                if (!close) return@any false
                val existingNorm = normalizePl(existing.title)
                existingNorm == itemNorm ||
                    (existing.isAuthoritativePl && (itemNorm.contains(existingNorm) || existingNorm.contains(itemNorm)))
            }
            if (!isDup) {
                deduped.add(item)
            }
        }

        val scored = deduped.map { item ->
            val normTitle = normalizePl(item.title)
            val normSub = normalizePl(item.subtitle)
            val itemHasDigits = normTitle.any(Char::isDigit)
            val distKm = if (biasLat != null && biasLon != null) {
                GeoUtils.haversineMeters(biasLat, biasLon, item.lat, item.lon) / 1000.0
            } else {
                0.0
            }

            var score = 0.0
            if (item.isAuthoritativePl) score += 120.0
            if (queryHasDigits && itemHasDigits) score += 45.0
            if (normTitle == normQuery) score += 60.0
            else if (normTitle.contains(normQuery) || normQuery.contains(normTitle)) score += 25.0
            if (normQuery.split(' ').count { it.length >= 2 && (normTitle.contains(it) || normSub.contains(it)) } >= 2) {
                score += 20.0
            }
            // Gently prefer closer results when match quality is similar
            score -= (distKm.coerceAtMost(600.0) * 0.06)
            // Tiny tie-breaker for clean coordinate precision
            if (abs(item.lat) > 0.0 && abs(item.lon) > 0.0 && item.subtitle.contains("-")) {
                score += 5.0
            }
            score to item
        }

        return scored
            .sortedByDescending { it.first }
            .map { it.second }
            .take(12)
    }

    private fun normalizePl(input: String): String {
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
            .replace(Regex("[^a-z0-9\\s]"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
    }
}
