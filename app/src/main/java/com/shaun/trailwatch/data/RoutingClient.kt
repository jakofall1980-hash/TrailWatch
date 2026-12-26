package com.shaun.trailwatch.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/** How the route should travel. Foot = footpaths/park shortcuts first. */
enum class RouteMode(val label: String) {
    FOOT("Footpaths"),
    BIKE("Bike paths")
}

/** One turn-by-turn instruction, starting [cumulativeMeters] into the route. */
data class RouteStep(
    val instruction: String,
    val distanceMeters: Double,
    val cumulativeMeters: Double,
    val point: GeoPoint
)

data class RoutePlan(
    val points: List<GeoPoint>,
    val distanceMeters: Double,
    val durationSeconds: Double,
    val steps: List<RouteStep>,
    val mode: RouteMode,
    val source: String // which free router answered, shown in the UI
) {
    val distanceKm: Double get() = distanceMeters / 1000.0
    val durationMinutes: Int get() = (durationSeconds / 60.0).toInt().coerceAtLeast(1)
}

/**
 * Free routing, no API key:
 *
 * Primary: FOSSGIS OSRM (routing.openstreetmap.de) — `routed-foot` profile
 * routes over OpenStreetMap footways, paths through parks, steps and
 * shortcuts, not just roads; `routed-bike` does the same for cycleways.
 * Fallback: Valhalla (valhalla1.openstreetmap.de) pedestrian/bicycle costing,
 * which also prefers walkways/paths and gives ready-made instructions.
 *
 * (OpenRouteService / GraphHopper were ruled out: both need an API key.)
 * Be polite: one request per route, app identified in User-Agent.
 * Route data © OpenStreetMap contributors.
 */
object RoutingClient {

    suspend fun route(start: GeoPoint, destination: GeoPoint, mode: RouteMode): RoutePlan =
        withContext(Dispatchers.IO) {
            val osrmError = runCatching { osrmRoute(start, destination, mode) }
            osrmError.getOrNull()?.let { return@withContext it }
            // OSRM down / no route: try Valhalla before giving up.
            runCatching { valhallaRoute(start, destination, mode) }
                .getOrElse { valhallaError ->
                    throw IllegalStateException(
                        "No route found. " +
                            (osrmError.exceptionOrNull()?.message ?: "") + " " +
                            (valhallaError.message ?: "")
                    )
                }
        }

    // --- OSRM (FOSSGIS foot/bike profiles) --------------------------------

    private fun osrmRoute(start: GeoPoint, destination: GeoPoint, mode: RouteMode): RoutePlan {
        val profile = if (mode == RouteMode.FOOT) "routed-foot" else "routed-bike"
        val url = String.format(
            Locale.US,
            "https://routing.openstreetmap.de/%s/route/v1/driving/%.6f,%.6f;%.6f,%.6f" +
                "?overview=full&geometries=geojson&steps=true",
            profile,
            start.longitude, start.latitude,
            destination.longitude, destination.latitude
        )
        val json = JSONObject(getText(url, "Routing"))
        if (json.optString("code") != "Ok") {
            throw IllegalStateException("OSRM: ${json.optString("code", "no route")}")
        }
        val route = json.optJSONArray("routes")?.optJSONObject(0)
            ?: throw IllegalStateException("OSRM: empty route")
        val coords = route.optJSONObject("geometry")?.optJSONArray("coordinates")
            ?: throw IllegalStateException("OSRM: no geometry")
        val points = (0 until coords.length()).mapNotNull { i ->
            val c = coords.optJSONArray(i) ?: return@mapNotNull null
            if (c.length() < 2) null else GeoPoint(c.optDouble(1), c.optDouble(0))
        }
        if (points.size < 2) throw IllegalStateException("OSRM: route too short")

        val steps = mutableListOf<RouteStep>()
        var cumulative = 0.0
        val legs = route.optJSONArray("legs") ?: JSONArray()
        for (l in 0 until legs.length()) {
            val legSteps = legs.optJSONObject(l)?.optJSONArray("steps") ?: continue
            for (s in 0 until legSteps.length()) {
                val step = legSteps.optJSONObject(s) ?: continue
                val maneuver = step.optJSONObject("maneuver") ?: continue
                val loc = maneuver.optJSONArray("location")
                val point = if (loc != null && loc.length() >= 2) {
                    GeoPoint(loc.optDouble(1), loc.optDouble(0))
                } else points.first()
                val distance = step.optDouble("distance", 0.0)
                steps += RouteStep(
                    instruction = osrmInstruction(
                        type = maneuver.optString("type"),
                        modifier = maneuver.optString("modifier"),
                        name = step.optString("name").trim(),
                        mode = mode
                    ),
                    distanceMeters = distance,
                    cumulativeMeters = cumulative,
                    point = point
                )
                cumulative += distance
            }
        }
        return RoutePlan(
            points = points,
            distanceMeters = route.optDouble("distance", cumulative),
            durationSeconds = route.optDouble("duration", 0.0),
            steps = steps.ifEmpty {
                listOf(RouteStep("Head to your destination", cumulative, 0.0, points.first()))
            },
            mode = mode,
            source = if (mode == RouteMode.FOOT) "OSRM footpaths" else "OSRM bike paths"
        )
    }

    private fun osrmInstruction(type: String, modifier: String, name: String, mode: RouteMode): String {
        val on = if (name.isNotBlank()) " onto $name" else ""
        val along = if (name.isNotBlank()) " on $name" else ""
        val verb = if (mode == RouteMode.FOOT) "Walk" else "Ride"
        return when (type) {
            "depart" -> "$verb$along"
            "arrive" -> "Arrive at your destination"
            "turn", "end of road" -> when (modifier) {
                "left" -> "Turn left$on"
                "right" -> "Turn right$on"
                "sharp left" -> "Sharp left$on"
                "sharp right" -> "Sharp right$on"
                "slight left" -> "Bear left$on"
                "slight right" -> "Bear right$on"
                "uturn" -> "Turn around"
                "straight" -> "Continue straight$along"
                else -> "Continue$along"
            }
            "continue", "new name" -> "Continue$along"
            "merge" -> "Merge$on"
            "fork" -> if (modifier.contains("left")) "Keep left at the fork$on"
                      else "Keep right at the fork$on"
            "roundabout", "rotary" -> "Take the roundabout$on"
            else -> "Continue$along"
        }
    }

    // --- Valhalla fallback --------------------------------------------------

    private fun valhallaRoute(start: GeoPoint, destination: GeoPoint, mode: RouteMode): RoutePlan {
        val costing = if (mode == RouteMode.FOOT) "pedestrian" else "bicycle"
        val body = JSONObject()
            .put(
                "locations", JSONArray()
                    .put(JSONObject().put("lat", start.latitude).put("lon", start.longitude))
                    .put(JSONObject().put("lat", destination.latitude).put("lon", destination.longitude))
            )
            .put("costing", costing)
            .put("directions_options", JSONObject().put("units", "kilometers"))
            .toString()
        val json = JSONObject(postJson("https://valhalla1.openstreetmap.de/route", body, "Routing"))
        val trip = json.optJSONObject("trip") ?: throw IllegalStateException("Valhalla: no trip")
        val leg = trip.optJSONArray("legs")?.optJSONObject(0)
            ?: throw IllegalStateException("Valhalla: no leg")
        val points = decodePolyline(leg.optString("shape"), precision = 6)
        if (points.size < 2) throw IllegalStateException("Valhalla: route too short")

        val steps = mutableListOf<RouteStep>()
        var cumulative = 0.0
        val maneuvers = leg.optJSONArray("maneuvers") ?: JSONArray()
        for (i in 0 until maneuvers.length()) {
            val m = maneuvers.optJSONObject(i) ?: continue
            val distance = m.optDouble("length", 0.0) * 1000.0 // km -> m
            val shapeIndex = m.optInt("begin_shape_index", 0)
            steps += RouteStep(
                instruction = m.optString("instruction").trim().ifBlank { "Continue" },
                distanceMeters = distance,
                cumulativeMeters = cumulative,
                point = points.getOrElse(shapeIndex) { points.first() }
            )
            cumulative += distance
        }
        val summary = trip.optJSONObject("summary")
        return RoutePlan(
            points = points,
            distanceMeters = (summary?.optDouble("length", cumulative / 1000.0) ?: (cumulative / 1000.0)) * 1000.0,
            durationSeconds = summary?.optDouble("time", 0.0) ?: 0.0,
            steps = steps.ifEmpty {
                listOf(RouteStep("Head to your destination", cumulative, 0.0, points.first()))
            },
            mode = mode,
            source = "Valhalla (fallback)"
        )
    }

    /** Encoded-polyline decoder (Valhalla shape uses precision 6). */
    internal fun decodePolyline(encoded: String, precision: Int): List<GeoPoint> {
        if (encoded.isEmpty()) return emptyList()
        val factor = Math.pow(10.0, precision.toDouble())
        val points = mutableListOf<GeoPoint>()
        var index = 0
        var lat = 0
        var lng = 0
        fun nextDelta(): Int {
            var shift = 0
            var result = 0
            var b: Int
            do {
                if (index >= encoded.length) return 0
                b = encoded[index++].code - 63
                result = result or ((b and 0x1f) shl shift)
                shift += 5
            } while (b >= 0x20)
            return if (result and 1 != 0) (result shr 1).inv() else result shr 1
        }
        while (index < encoded.length) {
            lat += nextDelta()
            lng += nextDelta()
            points += GeoPoint(lat / factor, lng / factor)
        }
        return points
    }

    // --- HTTP ---------------------------------------------------------------

    private fun getText(url: String, what: String): String {
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 15_000
            readTimeout = 30_000
            setRequestProperty("User-Agent", "TrailWatch/0.6 (Wear OS; Shaun)")
            setRequestProperty("Accept", "application/json")
        }
        try {
            return readBody(conn, what)
        } finally {
            conn.disconnect()
        }
    }

    private fun postJson(url: String, body: String, what: String): String {
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            doOutput = true
            connectTimeout = 15_000
            readTimeout = 30_000
            setRequestProperty("Content-Type", "application/json")
            setRequestProperty("User-Agent", "TrailWatch/0.6 (Wear OS; Shaun)")
        }
        try {
            conn.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
            return readBody(conn, what)
        } finally {
            conn.disconnect()
        }
    }

    private fun readBody(conn: HttpURLConnection, what: String): String {
        val stream = if (conn.responseCode in 200..299) conn.inputStream else conn.errorStream
        val text = stream?.let {
            BufferedReader(InputStreamReader(it)).use { r -> r.readText() }
        }.orEmpty()
        if (conn.responseCode !in 200..299) {
            throw IllegalStateException("$what HTTP ${conn.responseCode}")
        }
        return text
    }
}

/** Where the watch is along a route: progress, remaining, off-route distance. */
data class RouteProgress(
    val progressMeters: Double,
    val remainingMeters: Double,
    val offRouteMeters: Double,
    val currentStep: RouteStep?,
    val metersToNextStep: Double
)

object RouteMath {

    fun distanceMeters(a: GeoPoint, b: GeoPoint): Double {
        val dLat = Math.toRadians(b.latitude - a.latitude)
        val dLon = Math.toRadians(b.longitude - a.longitude)
        val h = sin(dLat / 2) * sin(dLat / 2) +
            cos(Math.toRadians(a.latitude)) * cos(Math.toRadians(b.latitude)) *
            sin(dLon / 2) * sin(dLon / 2)
        return 2 * 6_371_000.0 * atan2(sqrt(h), sqrt(1 - h))
    }

    /**
     * Project [here] onto the route polyline (local flat-earth approximation,
     * plenty accurate at watch scale) to get progress along the route and
     * how far off it the watch is.
     */
    fun progress(route: RoutePlan, here: GeoPoint): RouteProgress {
        val points = route.points
        var bestOff = Double.MAX_VALUE
        var bestProgress = 0.0
        var travelled = 0.0
        for (i in 0 until points.size - 1) {
            val a = points[i]
            val b = points[i + 1]
            val segmentMeters = distanceMeters(a, b)
            // Convert to local metres relative to a.
            val metersPerDegLat = 111_320.0
            val metersPerDegLon = 111_320.0 * cos(Math.toRadians(a.latitude))
            val bx = (b.longitude - a.longitude) * metersPerDegLon
            val by = (b.latitude - a.latitude) * metersPerDegLat
            val hx = (here.longitude - a.longitude) * metersPerDegLon
            val hy = (here.latitude - a.latitude) * metersPerDegLat
            val lengthSq = bx * bx + by * by
            val t = if (lengthSq == 0.0) 0.0
                    else ((hx * bx + hy * by) / lengthSq).coerceIn(0.0, 1.0)
            val dx = hx - t * bx
            val dy = hy - t * by
            val off = sqrt(dx * dx + dy * dy)
            if (off < bestOff) {
                bestOff = off
                bestProgress = travelled + t * segmentMeters
            }
            travelled += segmentMeters
        }
        val total = route.distanceMeters.coerceAtLeast(travelled)
        val currentStep = route.steps.lastOrNull { it.cumulativeMeters <= bestProgress + 5.0 }
            ?: route.steps.firstOrNull()
        val nextStep = route.steps.firstOrNull { it.cumulativeMeters > bestProgress + 5.0 }
        return RouteProgress(
            progressMeters = bestProgress,
            remainingMeters = (total - bestProgress).coerceAtLeast(0.0),
            offRouteMeters = if (bestOff == Double.MAX_VALUE) 0.0 else bestOff,
            currentStep = currentStep,
            metersToNextStep = nextStep?.let { (it.cumulativeMeters - bestProgress).coerceAtLeast(0.0) }
                ?: (total - bestProgress).coerceAtLeast(0.0)
        )
    }

    fun formatDistance(meters: Double): String = when {
        meters < 950 -> "${(meters / 10).toInt() * 10} m"
        else -> String.format(Locale.ENGLISH, "%.1f km", meters / 1000.0)
    }

    fun formatDuration(seconds: Double): String {
        val minutes = (seconds / 60.0).toInt()
        return if (minutes < 60) "$minutes min"
               else "${minutes / 60} h ${minutes % 60} min"
    }
}
