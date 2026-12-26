package com.shaun.trailwatch.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.Locale

/** A place found by search, usable as a navigation start or destination. */
data class PlaceResult(
    val name: String,
    val displayName: String,
    val point: GeoPoint
)

/**
 * Free place search via OpenStreetMap Nominatim — no API key, no billing.
 * Usage policy: identify the app in User-Agent, max ~1 request/second,
 * results are © OpenStreetMap contributors (ODbL). Search is biased to
 * Australia and, when a GPS fix is known, to the area around the watch.
 */
object PlaceSearchClient {

    private const val ENDPOINT = "https://nominatim.openstreetmap.org/search"

    suspend fun search(query: String, near: GeoPoint? = null): List<PlaceResult> =
        withContext(Dispatchers.IO) {
            val q = query.trim()
            require(q.isNotEmpty()) { "Type a place to search" }
            val params = StringBuilder()
                .append("q=").append(URLEncoder.encode(q, "UTF-8"))
                .append("&format=jsonv2&limit=6&countrycodes=au&addressdetails=0")
            if (near != null) {
                // Soft bias (~50 km box), not a hard bound: local parks,
                // streets and suburbs rank first, far places still found.
                val d = 0.5
                params.append(
                    String.format(
                        Locale.US, "&viewbox=%.5f,%.5f,%.5f,%.5f&bounded=0",
                        near.longitude - d, near.latitude + d,
                        near.longitude + d, near.latitude - d
                    )
                )
            }
            val conn = (URL("$ENDPOINT?$params").openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 15_000
                readTimeout = 20_000
                setRequestProperty("User-Agent", "TrailWatch/0.6 (Wear OS; Shaun)")
                setRequestProperty("Accept", "application/json")
            }
            try {
                val stream = if (conn.responseCode in 200..299) conn.inputStream else conn.errorStream
                val text = stream?.let {
                    BufferedReader(InputStreamReader(it)).use { r -> r.readText() }
                }.orEmpty()
                if (conn.responseCode !in 200..299) {
                    throw IllegalStateException("Place search HTTP ${conn.responseCode}")
                }
                parse(text)
            } finally {
                conn.disconnect()
            }
        }

    private fun parse(json: String): List<PlaceResult> {
        val arr = JSONArray(json)
        val results = mutableListOf<PlaceResult>()
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val lat = o.optString("lat").toDoubleOrNull() ?: continue
            val lon = o.optString("lon").toDoubleOrNull() ?: continue
            val display = o.optString("display_name").trim()
            val name = o.optString("name").trim()
                .ifBlank { display.substringBefore(",").trim() }
                .ifBlank { "Place" }
            results += PlaceResult(name, display.ifBlank { name }, GeoPoint(lat, lon))
        }
        return results.distinctBy { it.displayName.lowercase() }
    }
}
