package com.example.data

import android.content.Context
import com.example.model.CityItem
import com.example.model.OfflineCountryPack
import com.example.model.RoadClass
import com.example.model.RoadSegment
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.URLEncoder
import java.util.Locale
import java.util.concurrent.TimeUnit
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream

data class OfflineCountryData(
    val isoCode: String,
    val cities: List<CityItem>,
    val roads: List<RoadSegment>
)

private data class CountryDef(
    val isoCode: String,
    val namePl: String,
    val region: String,
    val includePrimaryRoads: Boolean
)

class OfflineMapsRepository(private val context: Context) {

    private val storageDir: File
        get() = File(context.filesDir, "offline_maps").apply { mkdirs() }

    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(55, TimeUnit.SECONDS)
        .build()

    private val catalog = listOf(
        CountryDef("DE", "Niemcy", "Europa Środkowa", includePrimaryRoads = false),
        CountryDef("CZ", "Czechy", "Europa Środkowa", includePrimaryRoads = true),
        CountryDef("SK", "Słowacja", "Europa Środkowa", includePrimaryRoads = true),
        CountryDef("AT", "Austria", "Europa Środkowa", includePrimaryRoads = true),
        CountryDef("LT", "Litwa", "Europa Północna", includePrimaryRoads = true),
        CountryDef("LV", "Łotwa", "Europa Północna", includePrimaryRoads = true),
        CountryDef("EE", "Estonia", "Europa Północna", includePrimaryRoads = true),
        CountryDef("HU", "Węgry", "Europa Środkowa", includePrimaryRoads = true),
        CountryDef("HR", "Chorwacja", "Europa Południowa", includePrimaryRoads = true),
        CountryDef("SI", "Słowenia", "Europa Południowa", includePrimaryRoads = true),
        CountryDef("IT", "Włochy", "Europa Południowa", includePrimaryRoads = false),
        CountryDef("FR", "Francja", "Europa Zachodnia", includePrimaryRoads = false),
        CountryDef("ES", "Hiszpania", "Europa Południowa", includePrimaryRoads = false),
        CountryDef("NL", "Holandia", "Europa Zachodnia", includePrimaryRoads = true),
        CountryDef("BE", "Belgia", "Europa Zachodnia", includePrimaryRoads = true),
        CountryDef("CH", "Szwajcaria", "Europa Środkowa", includePrimaryRoads = true),
        CountryDef("DK", "Dania", "Europa Północna", includePrimaryRoads = true),
        CountryDef("SE", "Szwecja", "Europa Północna", includePrimaryRoads = false),
        CountryDef("NO", "Norwegia", "Europa Północna", includePrimaryRoads = false),
        CountryDef("GB", "Wielka Brytania", "Europa Zachodnia", includePrimaryRoads = false),
        CountryDef("UA", "Ukraina", "Europa Wschodnia", includePrimaryRoads = false)
    )

    private fun dataFile(isoCode: String): File = File(storageDir, "${isoCode.lowercase(Locale.ROOT)}.json.gz")
    private fun metaFile(isoCode: String): File = File(storageDir, "${isoCode.lowercase(Locale.ROOT)}.meta.json")

    suspend fun loadCatalogWithStatus(): List<OfflineCountryPack> = withContext(Dispatchers.IO) {
        catalog.map { def ->
            val df = dataFile(def.isoCode)
            val mf = metaFile(def.isoCode)
            if (df.exists() && mf.exists()) {
                val meta = runCatching { JSONObject(mf.readText()) }.getOrNull()
                OfflineCountryPack(
                    isoCode = def.isoCode,
                    namePl = def.namePl,
                    region = def.region,
                    includePrimaryRoads = def.includePrimaryRoads,
                    isDownloaded = true,
                    sizeBytes = df.length(),
                    cityCount = meta?.optInt("cityCount", 0) ?: 0,
                    roadCount = meta?.optInt("roadCount", 0) ?: 0,
                    downloadedAtMs = meta?.optLong("downloadedAtMs", 0L)?.takeIf { it > 0L }
                )
            } else {
                OfflineCountryPack(
                    isoCode = def.isoCode,
                    namePl = def.namePl,
                    region = def.region,
                    includePrimaryRoads = def.includePrimaryRoads
                )
            }
        }
    }

    suspend fun loadAllDownloadedData(): OfflineCountryData = withContext(Dispatchers.IO) {
        val allCities = ArrayList<CityItem>()
        val allRoads = ArrayList<RoadSegment>()

        for (def in catalog) {
            val df = dataFile(def.isoCode)
            if (!df.exists()) continue
            runCatching {
                val raw = GZIPInputStream(df.inputStream().buffered()).bufferedReader().use { it.readText() }
                val root = JSONObject(raw)
                val citiesArr = root.optJSONArray("cities")
                if (citiesArr != null) {
                    for (i in 0 until citiesArr.length()) {
                        val c = citiesArr.optJSONObject(i) ?: continue
                        allCities.add(
                            CityItem(
                                name = c.getString("n"),
                                lat = c.getDouble("lat"),
                                lon = c.getDouble("lon"),
                                pop = c.optInt("p", 12_000)
                            )
                        )
                    }
                }
                val roadsArr = root.optJSONArray("roads")
                if (roadsArr != null) {
                    for (i in 0 until roadsArr.length()) {
                        val r = roadsArr.optJSONObject(i) ?: continue
                        val rcOrd = r.optInt("c", RoadClass.PRIMARY.ordinal)
                            .coerceIn(0, RoadClass.entries.lastIndex)
                        val ptsArr = r.optJSONArray("pts") ?: continue
                        val pts = ArrayList<Pair<Double, Double>>(ptsArr.length() / 2)
                        var idx = 0
                        while (idx + 1 < ptsArr.length()) {
                            pts.add(ptsArr.getDouble(idx) to ptsArr.getDouble(idx + 1))
                            idx += 2
                        }
                        if (pts.size >= 2) {
                            allRoads.add(RoadSegment(RoadClass.entries[rcOrd], pts))
                        }
                    }
                }
            }
        }

        OfflineCountryData(isoCode = "ALL", cities = allCities, roads = allRoads)
    }

    suspend fun downloadCountry(
        isoCode: String,
        onProgress: (String) -> Unit
    ): Result<OfflineCountryPack> = withContext(Dispatchers.IO) {
        val def = catalog.firstOrNull { it.isoCode == isoCode }
            ?: return@withContext Result.failure(IllegalArgumentException("Nieznany kod kraju: $isoCode"))

        runCatching {
            onProgress("Pobieranie miast (${def.namePl})…")
            val citiesQuery = "[out:json][timeout:35];" +
                "area[\"ISO3166-1\"=\"${def.isoCode}\"][\"admin_level\"=\"2\"]->.c;" +
                "(node[\"place\"=\"city\"](area.c);node[\"place\"=\"town\"](area.c););" +
                "out body;"
            val citiesJson = executeOverpass(citiesQuery)
            val citiesArr = parseCitiesJson(citiesJson)

            onProgress("Pobieranie dróg głównych (${def.namePl})…")
            val highwayRegex = if (def.includePrimaryRoads) {
                "motorway|trunk|primary"
            } else {
                "motorway|trunk"
            }
            val roadsQuery = "[out:json][timeout:45];" +
                "area[\"ISO3166-1\"=\"${def.isoCode}\"][\"admin_level\"=\"2\"]->.c;" +
                "way[\"highway\"~\"$highwayRegex\"](area.c);" +
                "out geom qt;"
            val roadsJson = executeOverpass(roadsQuery)
            val roadsArr = parseRoadsJson(roadsJson)

            if (citiesArr.length() == 0 && roadsArr.length() == 0) {
                error("Brak danych dla ${def.namePl} — spróbuj ponownie za chwilę")
            }

            onProgress("Zapisywanie mapy w pamięci telefonu…")
            val payload = JSONObject().apply {
                put("iso", def.isoCode)
                put("name", def.namePl)
                put("cities", citiesArr)
                put("roads", roadsArr)
            }.toString()

            val tmpFile = File(storageDir, "${def.isoCode.lowercase(Locale.ROOT)}.tmp")
            val targetFile = dataFile(def.isoCode)
            GZIPOutputStream(tmpFile.outputStream().buffered()).bufferedWriter().use { writer ->
                writer.write(payload)
            }
            if (targetFile.exists()) targetFile.delete()
            if (!tmpFile.renameTo(targetFile)) {
                tmpFile.copyTo(targetFile, overwrite = true)
                tmpFile.delete()
            }

            val now = System.currentTimeMillis()
            val meta = JSONObject().apply {
                put("iso", def.isoCode)
                put("cityCount", citiesArr.length())
                put("roadCount", roadsArr.length())
                put("downloadedAtMs", now)
            }
            metaFile(def.isoCode).writeText(meta.toString())

            OfflineCountryPack(
                isoCode = def.isoCode,
                namePl = def.namePl,
                region = def.region,
                includePrimaryRoads = def.includePrimaryRoads,
                isDownloaded = true,
                sizeBytes = targetFile.length(),
                cityCount = citiesArr.length(),
                roadCount = roadsArr.length(),
                downloadedAtMs = now
            )
        }
    }

    suspend fun deleteCountry(isoCode: String): Unit = withContext(Dispatchers.IO) {
        dataFile(isoCode).delete()
        metaFile(isoCode).delete()
    }

    private fun executeOverpass(query: String): JSONObject {
        val encoded = "data=" + URLEncoder.encode(query, Charsets.UTF_8.name())
        val body = encoded.toRequestBody("application/x-www-form-urlencoded".toMediaType())
        val request = Request.Builder()
            .url("https://overpass-api.de/api/interpreter")
            .header("User-Agent", "AuraGPS-CarNav-Android/1.0")
            .post(body)
            .build()

        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                error("Serwer map HTTP ${response.code} — spróbuj ponownie")
            }
            val raw = response.body?.string() ?: error("Pusta odpowiedź serwera map")
            return JSONObject(raw)
        }
    }

    private fun parseCitiesJson(root: JSONObject): JSONArray {
        val out = JSONArray()
        val elements = root.optJSONArray("elements") ?: return out
        val seen = HashSet<String>()
        for (i in 0 until elements.length()) {
            val el = elements.optJSONObject(i) ?: continue
            val tags = el.optJSONObject("tags") ?: continue
            val name = tags.optString("name:pl").ifBlank { tags.optString("name") }.trim()
            if (name.isEmpty()) continue
            val lat = el.optDouble("lat", Double.NaN)
            val lon = el.optDouble("lon", Double.NaN)
            if (!lat.isFinite() || !lon.isFinite()) continue
            val dedupeKey = "${name.lowercase(Locale.ROOT)}_${(lat * 10).toInt()}_${(lon * 10).toInt()}"
            if (!seen.add(dedupeKey)) continue

            val place = tags.optString("place")
            val popTag = tags.optString("population").filter { it.isDigit() }.toIntOrNull()
            val pop = popTag ?: if (place == "city") 120_000 else 18_000

            out.put(
                JSONObject().apply {
                    put("n", name)
                    put("lat", ((lat * 10_000.0).toInt()) / 10_000.0)
                    put("lon", ((lon * 10_000.0).toInt()) / 10_000.0)
                    put("p", pop)
                }
            )
        }
        return out
    }

    private fun parseRoadsJson(root: JSONObject): JSONArray {
        val out = JSONArray()
        val elements = root.optJSONArray("elements") ?: return out
        for (i in 0 until elements.length()) {
            val el = elements.optJSONObject(i) ?: continue
            if (el.optString("type") != "way") continue
            val geom = el.optJSONArray("geometry") ?: continue
            if (geom.length() < 2) continue
            val hw = el.optJSONObject("tags")?.optString("highway").orEmpty()
            val rc = when (hw) {
                "motorway", "trunk", "motorway_link", "trunk_link" -> RoadClass.MOTORWAY
                "primary", "primary_link" -> RoadClass.PRIMARY
                else -> RoadClass.SECONDARY
            }
            // Subsample very dense ways slightly to keep offline country maps compact & fast
            val step = if (geom.length() > 16) 2 else 1
            val ptsFlat = JSONArray()
            var j = 0
            while (j < geom.length()) {
                val pt = geom.optJSONObject(j)
                if (pt != null) {
                    ptsFlat.put(((pt.getDouble("lat") * 10_000.0).toInt()) / 10_000.0)
                    ptsFlat.put(((pt.getDouble("lon") * 10_000.0).toInt()) / 10_000.0)
                }
                j += step
            }
            // Always preserve final endpoint
            if ((geom.length() - 1) % step != 0) {
                val last = geom.optJSONObject(geom.length() - 1)
                if (last != null) {
                    ptsFlat.put(((last.getDouble("lat") * 10_000.0).toInt()) / 10_000.0)
                    ptsFlat.put(((last.getDouble("lon") * 10_000.0).toInt()) / 10_000.0)
                }
            }
            if (ptsFlat.length() >= 4) {
                out.put(
                    JSONObject().apply {
                        put("c", rc.ordinal)
                        put("pts", ptsFlat)
                    }
                )
            }
        }
        return out
    }
}
