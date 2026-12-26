package com.shaun.trailwatch.ui

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.wear.compose.foundation.lazy.ScalingLazyColumn
import androidx.wear.compose.foundation.lazy.items
import androidx.wear.compose.material3.Button
import androidx.wear.compose.material3.CircularProgressIndicator
import androidx.wear.compose.material3.ListHeader
import androidx.wear.compose.material3.Text
import androidx.wear.compose.material3.TitleCard
import com.shaun.trailwatch.data.MarkedTrail
import com.shaun.trailwatch.data.Trail
import com.shaun.trailwatch.data.TrailNicknames
import java.util.Locale

enum class TrailLoadState { NEED_PERMISSION, LOADING, LOADED, ERROR, EMPTY }

@Composable
fun TrailListScreen(
    trails: List<Trail>,
    marked: List<MarkedTrail>,
    state: TrailLoadState,
    statusText: String?,
    onTrailClick: (Trail) -> Unit,
    onRefresh: () -> Unit,
    onRequestPermission: () -> Unit,
    stravaStatus: String = "Connect Strava",
    onStravaClick: () -> Unit = {},
    onNavigate: () -> Unit = {}
) {
    val markedById = marked.associateBy { it.trail.id }
    var filter by remember { mutableStateOf("Bike") } // bike riding focus by default
    val shown = when (filter) {
        "Bike" -> trails.filter { it.category != "Walk" }
        "Walk" -> trails.filter { it.category == "Walk" }
        // User-marked trails: saved locally, shown even if no longer nearby.
        "Marked" -> marked.map { it.trail }
        else -> trails
    }
    ScalingLazyColumn(modifier = Modifier.fillMaxSize()) {
        item {
            ListHeader { Text("Nearby Trails", textAlign = TextAlign.Center) }
        }
        item {
            // Navigation: search start/destination, footpath route (v0.6).
            Button(onClick = onNavigate, modifier = Modifier.fillMaxWidth()) {
                Text("🧭 Navigate", textAlign = TextAlign.Center)
            }
        }
        item {
            // Strava connect / load segments + recent rides (stub, see README).
            Button(onClick = onStravaClick, modifier = Modifier.fillMaxWidth()) {
                Text(stravaStatus, textAlign = TextAlign.Center)
            }
        }
        item {
            Button(onClick = {
                filter = when (filter) { "Bike" -> "All"; "All" -> "Walk"; "Walk" -> "Marked"; else -> "Bike" }
            }, modifier = Modifier.fillMaxWidth()) { Text("Showing: $filter (tap to change)") }
        }
        when (state) {
            TrailLoadState.NEED_PERMISSION -> item {
                TitleCard(
                    onClick = onRequestPermission,
                    title = { Text("Allow location") },
                    modifier = Modifier.fillMaxWidth()
                ) { Text("TrailWatch needs GPS to find trails near you. Tap to allow.") }
            }
            TrailLoadState.LOADING -> item { CircularProgressIndicator() }
            TrailLoadState.ERROR, TrailLoadState.EMPTY -> item {
                TitleCard(
                    onClick = onRefresh,
                    title = { Text(if (state == TrailLoadState.EMPTY) "No trails found" else "Couldn't load trails") },
                    modifier = Modifier.fillMaxWidth()
                ) { Text(statusText ?: "Tap to try again.") }
            }
            TrailLoadState.LOADED -> Unit
        }
        if (statusText != null && state == TrailLoadState.LOADED) {
            item { Text(statusText, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth()) }
        }
        if (filter == "Marked" && shown.isEmpty()) {
            item { Text("No marked trails yet. Open a trail and tap Mark to save it here.", textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth()) }
        }
        items(shown, key = { it.id }) { trail ->
            val markedTrail = markedById[trail.id]
            val nickname = markedTrail?.displayNickname ?: TrailNicknames.forTrail(trail)
            TitleCard(
                onClick = { onTrailClick(trail) },
                // Fun nickname big, real trail name underneath.
                title = { Text(if (markedTrail != null) "★ $nickname" else nickname) },
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(trail.name)
                Text(
                    String.format(
                        Locale.ENGLISH,
                        "%s • %.1f km away • %.1f km • %s%s",
                        trail.category, trail.distanceKm, trail.lengthKm, trail.surface,
                        if (markedTrail != null) " • Marked" else ""
                    )
                )
            }
        }
        if (state != TrailLoadState.LOADING && state != TrailLoadState.NEED_PERMISSION) {
            item {
                Button(onClick = onRefresh, modifier = Modifier.fillMaxWidth()) {
                    Text("Refresh")
                }
            }
        }
    }
}
