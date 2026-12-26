package com.shaun.trailwatch.data

import com.google.android.gms.maps.model.LatLng

/**
 * A named trail/path. OSM often splits one trail into many way segments,
 * so a Trail holds one or more polylines ([segments]).
 * distanceKm = distance from user to nearest point; lengthKm = total length.
 */
data class Trail(
    val id: String,
    val name: String,
    val distanceKm: Double,
    val lengthKm: Double,
    val surface: String,
    val category: String = "Walk", // Bike, MTB, Rail Trail, Walk
    val segments: List<List<LatLng>>
) {
    val points: List<LatLng> get() = segments.flatten()
    val start: LatLng? get() = segments.firstOrNull()?.firstOrNull()
}

/** Fallback trails near Ipswich, shown only if live Overpass fetch fails. */
object SampleTrails {
    val all = listOf(
        Trail("sample-1", "Sample River Path", 0.0, 2.4, "Paved path", "Bike",
            listOf(listOf(LatLng(-27.6167, 152.7667), LatLng(-27.6140, 152.7700), LatLng(-27.6110, 152.7740)))),
        Trail("sample-2", "Sample Bush Trail", 0.0, 4.1, "Dirt track", "MTB",
            listOf(listOf(LatLng(-27.6300, 152.7500), LatLng(-27.6270, 152.7540), LatLng(-27.6230, 152.7580))))
    )
}
