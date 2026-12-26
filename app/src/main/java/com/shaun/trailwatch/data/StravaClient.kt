package com.shaun.trailwatch.data

import android.content.Context
import com.google.android.gms.maps.model.LatLng
import com.shaun.trailwatch.BuildConfig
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
 * Strava connect — STUB / placeholder (v0.4).
 *
 * What works if a token is present:
 *  - Explore nearby riding segments  GET /api/v3/segments/explore
 *  - Starred segments                GET /api/v3/segments/starred
 *  - Recent activities               GET /api/v3/athlete/activities
 *  Results are converted to [Trail]s and merged into the trail list.
 *
 * What is placeholder:
 *  - OAuth: [authorizeUrl] opens Strava in a browser; the redirect comes back
 *    as trailwatch://strava-callback?code=... and MainActivity calls
 *    [exchangeCode]. On a watch this is clunky (tiny browser / phone handoff)
 *    and Strava requires the redirect host to match the "Authorization
 *    Callback Domain" set on the API app — see README "Strava" section.
 *    A phone companion app or small backend redirect is the proper fix later.
 *
 * Secrets: STRAVA_CLIENT_ID / STRAVA_CLIENT_SECRET come from local.properties
 * or GitHub Actions secrets via BuildConfig — never commit real values.
 * WARNING: anything in BuildConfig is extractable from the APK. This stub is
 * for Shaun's own personal use only; before sharing the app, move the token
 * exchange (which needs the client secret) to a backend.
 */
object StravaClient {

    private const val API = "https://www.strava.com/api/v3"
    const val REDIRECT_URI = "trailwatch://strava-callback"
    // read = profile/segments, activity:read_all = own activities incl. private
    private const val SCOPE = "read,activity:read_all"

    val isConfigured: Boolean
        get() = BuildConfig.STRAVA_CLIENT_ID.isNotBlank() &&
            !BuildConfig.STRAVA_CLIENT_ID.startsWith("YOUR_")

    fun authorizeUrl(): String =
        "https://www.strava.com/oauth/authorize" +
            "?client_id=${enc(BuildConfig.STRAVA_CLIENT_ID)}" +
            "&redirect_uri=${enc(REDIRECT_URI)}" +
            "&response_type=code&approval_prompt=auto&scope=${enc(SCOPE)}"

    /** Exchange the OAuth `code` from the redirect for tokens and save them. */
    suspend fun exchangeCode(context: Context, code: String): String =
        withContext(Dispatchers.IO) {
            val json = postForm(
                "https://www.strava.com/oauth/token",
                mapOf(
                    "client_id" to BuildConfig.STRAVA_CLIENT_ID,
                    "client_secret" to BuildConfig.STRAVA_CLIENT_SECRET,
                    "code" to code,
                    "grant_type" to "authorization_code"
                )
            )
            saveTokens(context, json)
            athleteName(json) ?: "Strava athlete"
        }

    /** Refresh the access token if expired. Returns a usable access token or null. */
    private suspend fun validAccessToken(context: Context): String? {
        val prefs = prefs(context)
        val access = prefs.getString(KEY_ACCESS, null) ?: return null
        val expiresAt = prefs.getLong(KEY_EXPIRES, 0L)
        if (System.currentTimeMillis() / 1000 < expiresAt - 60) return access
        val refresh = prefs.getString(KEY_REFRESH, null) ?: return null
        return runCatching {
            val json = postForm(
                "https://www.strava.com/oauth/token",
                mapOf(
                    "client_id" to BuildConfig.STRAVA_CLIENT_ID,
                    "client_secret" to BuildConfig.STRAVA_CLIENT_SECRET,
                    "refresh_token" to refresh,
                    "grant_type" to "refresh_token"
                )
            )
            saveTokens(context, json)
            json.optString("access_token").ifBlank { null }
        }.getOrNull()
    }

    fun isConnected(context: Context): Boolean =
        prefs(context).getString(KEY_ACCESS, null) != null

    fun athleteName(context: Context): String? = prefs(context).getString(KEY_ATHLETE, null)

    fun disconnect(context: Context) {
        prefs(context).edit().clear().apply()
    }

    data class StravaResult(val trails: List<Trail>, val summary: String)

    /**
     * If connected: nearby riding segments + starred segments + recent
     * activities (with GPS) as trails. Throws on network/HTTP error.
     * Returns null when not connected / token unusable.
     */
    suspend fun loadSegmentsAndActivities(
        context: Context,
        lat: Double,
        lon: Double
    ): StravaResult? = withContext(Dispatchers.IO) {
        val token = validAccessToken(context) ?: return@withContext null
        val trails = mutableListOf<Trail>()

        // Nearby riding segments: bounds = swLat,swLng,neLat,neLng (~8 km box)
        val d = 0.04
        val bounds = "${lat - d},${lon - d},${lat + d},${lon + d}"
        runCatching {
            getJson("$API/segments/explore?bounds=$bounds&activity_type=riding", token)
                .optJSONArray("segments")
        }.getOrNull()?.let { arr ->
            for (i in 0 until arr.length()) {
                arr.optJSONObject(i)?.let { segmentTrail(it, lat, lon)?.let(trails::add) }
            }
        }
        val segmentCount = trails.size

        // Starred segments (full detail incl. map polyline)
        runCatching { getJsonArray("$API/segments/starred?per_page=30", token) }
            .getOrNull()?.let { arr ->
                for (i in 0 until arr.length()) {
                    arr.optJSONObject(i)?.let { segmentTrail(it, lat, lon)?.let(trails::add) }
                }
            }

        // Recent activities with a GPS route
        var activityCount = 0
        runCatching { getJsonArray("$API/athlete/activities?per_page=20", token) }
            .getOrNull()?.let { arr ->
                for (i in 0 until arr.length()) {
                    val a = arr.optJSONObject(i) ?: continue
                    activityTrail(a, lat, lon)?.let { trails += it; activityCount++ }
                }
            }

        val deduped = trails.distinctBy { it.id }
        StravaResult(
            trails = deduped,
            summary = "Strava: $segmentCount nearby segments, $activityCount recent activities"
        )
    }

    // --- parsing helpers ---------------------------------------------------

    private fun segmentTrail(s: JSONObject, userLat: Double, userLon: Double): Trail? {
        val name = s.optString("name").trim().ifEmpty { return null }
        val polyline = s.optJSONObject("map")?.optString("polyline")
            ?: s.optString("points") // explore returns encoded "points"
        val points = decodePolyline(polyline.orEmpty())
        if (points.size < 2) return null
        return Trail(
            id = "strava-segment-${s.optLong("id")}",
            name = "Strava: $name",
            distanceKm = nearestKm(points, userLat, userLon),
            lengthKm = s.optDouble("distance", 0.0) / 1000.0,
            surface = "Strava segment",
            category = "Bike",
            segments = listOf(points)
        )
    }

    private fun activityTrail(a: JSONObject, userLat: Double, userLon: Double): Trail? {
        val name = a.optString("name").trim().ifEmpty { return null }
        val polyline = a.optJSONObject("map")?.optString("summary_polyline").orEmpty()
        val points = decodePolyline(polyline)
        if (points.size < 2) return null
        return Trail(
            id = "strava-activity-${a.optLong("id")}",
            name = "Strava ride: $name",
            distanceKm = nearestKm(points, userLat, userLon),
            lengthKm = a.optDouble("distance", 0.0) / 1000.0,
            surface = a.optString("sport_type", a.optString("type", "Ride")),
            category = "Bike",
            segments = listOf(points)
        )
    }

    /** Google encoded-polyline decoder (Strava uses the same format). */
    internal fun decodePolyline(encoded: String): List<LatLng> {
        if (encoded.isEmpty()) return emptyList()
        val points = mutableListOf<LatLng>()
        var index = 0
        var lat = 0
        var lng = 0
        while (index < encoded.length) {
            var shift = 0
            var result = 0
            var b: Int
            do {
                if (index >= encoded.length) return points
                b = encoded[index++].code - 63
                result = result or ((b and 0x1f) shl shift)
                shift += 5
            } while (b >= 0x20)
            lat += if (result and 1 != 0) (result shr 1).inv() else result shr 1
            shift = 0
            result = 0
            do {
                if (index >= encoded.length) return points
                b = encoded[index++].code - 63
                result = result or ((b and 0x1f) shl shift)
                shift += 5
            } while (b >= 0x20)
            lng += if (result and 1 != 0) (result shr 1).inv() else result shr 1
            points += LatLng(lat / 1e5, lng / 1e5)
        }
        return points
    }

    private fun nearestKm(points: List<LatLng>, userLat: Double, userLon: Double): Double =
        points.minOfOrNull { haversineKm(userLat, userLon, it.latitude, it.longitude) } ?: 0.0

    private fun haversineKm(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
        val r = 6371.0
        val dLat = Math.toRadians(lat2 - lat1)
        val dLon = Math.toRadians(lon2 - lon1)
        val a = sin(dLat / 2) * sin(dLat / 2) +
            cos(Math.toRadians(lat1)) * cos(Math.toRadians(lat2)) *
            sin(dLon / 2) * sin(dLon / 2)
        return 2 * r * atan2(sqrt(a), sqrt(1 - a))
    }

    // --- token storage -----------------------------------------------------

    private const val PREFS = "strava"
    private const val KEY_ACCESS = "access_token"
    private const val KEY_REFRESH = "refresh_token"
    private const val KEY_EXPIRES = "expires_at"
    private const val KEY_ATHLETE = "athlete_name"

    private fun prefs(context: Context) =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    private fun saveTokens(context: Context, json: JSONObject) {
        prefs(context).edit()
            .putString(KEY_ACCESS, json.optString("access_token"))
            .putString(KEY_REFRESH, json.optString("refresh_token"))
            .putLong(KEY_EXPIRES, json.optLong("expires_at", 0L))
            .apply {
                athleteName(json)?.let { putString(KEY_ATHLETE, it) }
            }
            .apply()
    }

    private fun athleteName(json: JSONObject): String? {
        val athlete = json.optJSONObject("athlete") ?: return null
        val name = listOf(athlete.optString("firstname"), athlete.optString("lastname"))
            .filter { it.isNotBlank() }.joinToString(" ")
        return name.ifBlank { null }
    }

    // --- HTTP --------------------------------------------------------------

    private fun enc(v: String): String = URLEncoder.encode(v, "UTF-8")

    private fun postForm(url: String, fields: Map<String, String>): JSONObject {
        val body = fields.entries.joinToString("&") { "${enc(it.key)}=${enc(it.value)}" }
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            doOutput = true
            connectTimeout = 15_000
            readTimeout = 30_000
            setRequestProperty("Content-Type", "application/x-www-form-urlencoded")
            setRequestProperty("User-Agent", "TrailWatch/0.4 (Wear OS; Shaun)")
        }
        try {
            conn.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
            return JSONObject(readBody(conn, "Strava token"))
        } finally {
            conn.disconnect()
        }
    }

    private fun getJson(url: String, token: String): JSONObject =
        JSONObject(getText(url, token))

    private fun getJsonArray(url: String, token: String) =
        org.json.JSONArray(getText(url, token))

    private fun getText(url: String, token: String): String {
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 15_000
            readTimeout = 30_000
            setRequestProperty("Authorization", "Bearer $token")
            setRequestProperty("User-Agent", "TrailWatch/0.4 (Wear OS; Shaun)")
        }
        try {
            return readBody(conn, "Strava API")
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
