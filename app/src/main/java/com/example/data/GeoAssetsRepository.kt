package com.example.data

import android.content.Context
import com.example.model.CityItem
import com.example.model.GeoAssets
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

class GeoAssetsRepository(private val context: Context) {
    suspend fun loadAssets(): GeoAssets = withContext(Dispatchers.IO) {
        val cities = loadCities()
        val countries = loadCountries()
        GeoAssets(
            countries = countries,
            cities = cities,
            isLoaded = true
        )
    }

    private fun loadCities(): List<CityItem> {
        return runCatching {
            val text = context.assets.open("cities_pl_10k.json").bufferedReader().use { it.readText() }
            val arr = JSONArray(text)
            val list = ArrayList<CityItem>(arr.length())
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                list.add(
                    CityItem(
                        name = obj.getString("name"),
                        lat = obj.getDouble("lat"),
                        lon = obj.getDouble("lon"),
                        pop = obj.optInt("pop", 10000)
                    )
                )
            }
            list
        }.getOrDefault(emptyList())
    }

    private fun loadCountries(): List<List<Pair<Float, Float>>> {
        return runCatching {
            val text = context.assets.open("world_countries.geojson").bufferedReader().use { it.readText() }
            val root = JSONObject(text)
            val features = root.optJSONArray("features") ?: return@runCatching emptyList()
            val lines = ArrayList<List<Pair<Float, Float>>>()

            fun addRing(coords: JSONArray?) {
                if (coords == null || coords.length() < 2) return
                val ring = ArrayList<Pair<Float, Float>>(coords.length())
                for (i in 0 until coords.length()) {
                    val pt = coords.optJSONArray(i) ?: continue
                    if (pt.length() < 2) continue
                    val lon = pt.getDouble(0).toFloat()
                    val lat = pt.getDouble(1).toFloat()
                    ring.add(lat to lon)
                }
                if (ring.size >= 2) lines.add(ring)
            }

            for (i in 0 until features.length()) {
                val f = features.optJSONObject(i) ?: continue
                val g = f.optJSONObject("geometry") ?: continue
                val coords = g.optJSONArray("coordinates") ?: continue
                when (g.optString("type")) {
                    "LineString" -> addRing(coords)
                    "Polygon" -> {
                        for (r in 0 until coords.length()) {
                            addRing(coords.optJSONArray(r))
                        }
                    }
                    "MultiPolygon" -> {
                        for (p in 0 until coords.length()) {
                            val poly = coords.optJSONArray(p) ?: continue
                            for (r in 0 until poly.length()) {
                                addRing(poly.optJSONArray(r))
                            }
                        }
                    }
                }
            }
            lines
        }.getOrDefault(emptyList())
    }
}
