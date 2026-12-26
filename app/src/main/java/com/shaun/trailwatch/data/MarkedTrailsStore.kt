package com.shaun.trailwatch.data

import android.content.Context
import com.google.android.gms.maps.model.LatLng
import org.json.JSONArray
import org.json.JSONObject

/** A trail the user marked/saved on the watch, with their own nickname. */
data class MarkedTrail(
    val trail: Trail,
    val nickname: String // user's own nickname; blank = use TrailNicknames.forTrail
) {
    val displayNickname: String get() = nickname.ifBlank { TrailNicknames.forTrail(trail) }
}

/**
 * Local-only storage for user-marked trails (SharedPreferences + JSON,
 * no account, no network, no extra dependencies).
 * Marking a trail saves its route so it still shows under "Marked"
 * even when it is no longer nearby. Unmarking deletes the saved copy
 * (and its custom nickname).
 */
class MarkedTrailsStore(context: Context) {
    private val prefs = context.getSharedPreferences("marked_trails", Context.MODE_PRIVATE)

    fun load(): List<MarkedTrail> {
        val raw = prefs.getString(KEY, null) ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            (0 until arr.length()).mapNotNull { i -> parse(arr.optJSONObject(i)) }
        }.getOrDefault(emptyList())
    }

    fun isMarked(trailId: String): Boolean = load().any { it.trail.id == trailId }

    /** Mark if unmarked, unmark if marked. Returns the new marked list. */
    fun toggle(trail: Trail): List<MarkedTrail> {
        val current = load()
        val next = if (current.any { it.trail.id == trail.id }) {
            current.filterNot { it.trail.id == trail.id }
        } else {
            current + MarkedTrail(trail, "")
        }
        save(next)
        return next
    }

    /**
     * Set the user's nickname for a trail (auto-marks it if needed, so the
     * nickname is kept). Returns the new marked list.
     */
    fun setNickname(trail: Trail, nickname: String): List<MarkedTrail> {
        val current = load()
        val next = if (current.any { it.trail.id == trail.id }) {
            current.map { if (it.trail.id == trail.id) it.copy(nickname = nickname) else it }
        } else {
            current + MarkedTrail(trail, nickname)
        }
        save(next)
        return next
    }

    private fun save(list: List<MarkedTrail>) {
        val arr = JSONArray()
        list.forEach { arr.put(toJson(it)) }
        prefs.edit().putString(KEY, arr.toString()).apply()
    }

    private fun toJson(m: MarkedTrail): JSONObject {
        val t = m.trail
        val segments = JSONArray()
        // Cap saved points so SharedPreferences stays small on the watch.
        var budget = MAX_POINTS
        for (segment in t.segments) {
            if (budget <= 0) break
            val seg = JSONArray()
            for (p in segment) {
                if (budget-- <= 0) break
                seg.put(JSONArray().put(p.latitude).put(p.longitude))
            }
            if (seg.length() > 1) segments.put(seg)
        }
        return JSONObject()
            .put("id", t.id).put("name", t.name).put("category", t.category)
            .put("surface", t.surface).put("lengthKm", t.lengthKm)
            .put("nickname", m.nickname).put("segments", segments)
    }

    private fun parse(o: JSONObject?): MarkedTrail? {
        if (o == null) return null
        val segArr = o.optJSONArray("segments") ?: JSONArray()
        val segments = (0 until segArr.length()).mapNotNull { i ->
            val seg = segArr.optJSONArray(i) ?: return@mapNotNull null
            (0 until seg.length()).mapNotNull { j ->
                val p = seg.optJSONArray(j) ?: return@mapNotNull null
                if (p.length() < 2) null else LatLng(p.optDouble(0), p.optDouble(1))
            }.takeIf { it.size > 1 }
        }
        if (segments.isEmpty()) return null
        return MarkedTrail(
            Trail(
                id = o.optString("id"), name = o.optString("name"),
                distanceKm = 0.0, lengthKm = o.optDouble("lengthKm", 0.0),
                surface = o.optString("surface"), category = o.optString("category", "Walk"),
                segments = segments
            ),
            nickname = o.optString("nickname")
        )
    }

    private companion object {
        const val KEY = "marked_json"
        const val MAX_POINTS = 2000
    }
}
