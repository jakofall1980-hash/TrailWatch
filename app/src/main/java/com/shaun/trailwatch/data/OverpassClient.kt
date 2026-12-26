package com.shaun.trailwatch.data

import com.google.android.gms.maps.model.LatLng
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Nearby trails from OpenStreetMap via the Overpass API. Free, no key.
 * One query per refresh, radius capped — be polite to the shared service.
 */
object OverpassClient {

    private const val ENDPOINT = "https://overpass-api.de/api/interpreter"
    private const val MAX_TRAILS = 40

    fun buildQuery(lat: Double, lon: Double, radiusMeters: Int = 8000): String = """
        [out:json][timeout:25];
        (
          way["highway"~"cycleway|path|track|footway"]["name"](around:$radiusMeters,$lat,$lon);
          way["mtb:scale"]["name"](around:$radiusMeters,$lat,$lon);
          way["bicycle"="designated"]["name"](around:$radiusMeters,$lat,$lon);
          relation["route"~"bicycle|mtb|hiking|foot"]["name"](around:$radiusMeters,$lat,$lon);
        );
        out geom;
    """.trimIndent()

    /** Fetch named trails near [lat]/[lon], nearest first. Throws on network/HTTP error. */
    suspend fun nearbyTrails(lat: Double, lon: Double, radiusMeters: Int = 8000): List<Trail> =
        withContext(Dispatchers.IO) {
            val body = "data=" + URLEncoder.encode(buildQuery(lat, lon, radiusMeters), "UTF-8")
            val conn = (URL(ENDPOINT).openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                doOutput = true
                connectTimeout = 15_000
                readTimeout = 35_000
                setRequestProperty("Content-Type", "application/x-www-form-urlencoded")
                setRequestProperty("User-Agent", "TrailWatch/0.2 (Wear OS; Shaun)")
            }
            try {
                conn.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
                if (conn.responseCode !in 200..299) {
                    throw IllegalStateException("Overpass HTTP ${conn.responseCode}")
                }
                val text = BufferedReader(InputStreamReader(conn.inputStream)).use { it.readText() }
                parse(text, lat, lon)
            } finally {
                conn.disconnect()
            }
        }

    private data class RawSegment(val name: String, val surface: String, val category: String, val points: List<LatLng>)

    private fun parse(json: String, userLat: Double, userLon: Double): List<Trail> {
        val elements = JSONObject(json).optJSONArray("elements") ?: return emptyList()
        val segments = mutableListOf<RawSegment>()
        for (i in 0 until elements.length()) {
            val el = elements.optJSONObject(i) ?: continue
            val tags = el.optJSONObject("tags") ?: continue
            val name = tags.optString("name").trim()
            if (name.isEmpty()) continue
            val surface = surfaceLabel(tags)
            val category = categoryOf(tags, name)
            when (el.optString("type")) {
                "way" -> geometryOf(el)?.let { segments += RawSegment(name, surface, category, it) }
                "relation" -> {
                    val members = el.optJSONArray("members") ?: continue
                    for (m in 0 until members.length()) {
                        val member = members.optJSONObject(m) ?: continue
                        if (member.optString("type") != "way") continue
                        geometryOf(member)?.let { segments += RawSegment(name, surface, category, it) }
                    }
                }
            }
        }
        // Merge segments sharing a name into one trail, nearest first.
        return segments.groupBy { it.name.lowercase() }.values.map { group ->
            val segs = group.map { it.points }
            val nearest = segs.flatten().minOfOrNull {
                haversineKm(userLat, userLon, it.latitude, it.longitude)
            } ?: Double.MAX_VALUE
            Trail(
                id = "osm-" + group.first().name.lowercase().replace(' ', '-'),
                name = group.first().name,
                distanceKm = nearest,
                lengthKm = segs.sumOf { polylineKm(it) },
                surface = group.first().surface,
                category = group.map { it.category }.minByOrNull { categoryRank(it) } ?: "Walk",
                segments = segs
            )
        }.sortedWith(compareBy({ categoryRank(it.category) }, { it.distanceKm })).take(MAX_TRAILS)
    }

    private fun geometryOf(obj: JSONObject): List<LatLng>? {
        val geom = obj.optJSONArray("geometry") ?: return null
        if (geom.length() < 2) return null
        val points = ArrayList<LatLng>(geom.length())
        for (i in 0 until geom.length()) {
            val p = geom.optJSONObject(i) ?: continue
            points += LatLng(p.optDouble("lat"), p.optDouble("lon"))
        }
        return points.takeIf { it.size >= 2 }
    }

    private fun categoryRank(category: String): Int = when (category) {
        "MTB" -> 0; "Rail Trail" -> 1; "Bike" -> 2; else -> 3
    }

    private fun categoryOf(tags: JSONObject, name: String): String = when {
        name.contains("Rail Trail", ignoreCase = true) -> "Rail Trail"
        tags.has("mtb:scale") || tags.optString("route") == "mtb" ||
            tags.optString("mtb") == "yes" -> "MTB"
        tags.optString("highway") == "cycleway" || tags.optString("route") == "bicycle" ||
            tags.optString("bicycle") == "designated" ||
            name.contains("Bikeway", ignoreCase = true) ||
            name.contains("Bike", ignoreCase = true) -> "Bike"
        else -> "Walk"
    }

    private fun surfaceLabel(tags: JSONObject): String {
        val surface = tags.optString("surface")
        if (surface.isNotEmpty()) {
            return surface.replace('_', ' ').replaceFirstChar { it.uppercase() }
        }
        return when (tags.optString("highway")) {
            "cycleway" -> "Cycleway"
            "track" -> "Track"
            "footway" -> "Footpath"
            "path" -> "Path"
            else -> when (tags.optString("route")) {
                "hiking", "foot" -> "Walking route"
                "bicycle" -> "Bike route"
                else -> "Trail"
            }
        }
    }

    private fun polylineKm(points: List<LatLng>): Double =
        points.zipWithNext().sumOf { (a, b) -> haversineKm(a.latitude, a.longitude, b.latitude, b.longitude) }

    private fun haversineKm(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
        val dLat = Math.toRadians(lat2 - lat1)
        val dLon = Math.toRadians(lon2 - lon1)
        val a = sin(dLat / 2) * sin(dLat / 2) +
            cos(Math.toRadians(lat1)) * cos(Math.toRadians(lat2)) * sin(dLon / 2) * sin(dLon / 2)
        return 2 * 6371.0 * atan2(sqrt(a), sqrt(1 - a))
    }
}
