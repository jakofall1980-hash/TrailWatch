package com.shaun.trailwatch.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.wear.compose.material3.Button
import androidx.wear.compose.material3.Text
import com.google.android.gms.maps.CameraUpdateFactory
import com.google.android.gms.maps.model.CameraPosition
import com.google.android.gms.maps.model.LatLng
import com.google.android.gms.maps.model.LatLngBounds
import com.google.maps.android.compose.GoogleMap
import com.google.maps.android.compose.MapProperties
import com.google.maps.android.compose.MapUiSettings
import com.google.maps.android.compose.Marker
import com.google.maps.android.compose.MarkerState
import com.google.maps.android.compose.Polyline
import com.google.maps.android.compose.rememberCameraPositionState
import com.shaun.trailwatch.data.Trail

/**
 * Google Maps screen for Wear OS (Galaxy Watch7).
 * Requires a real MAPS_API_KEY (see README) or the map renders blank.
 * All trail segments are drawn; camera fits the whole trail.
 */
@Composable
fun MapScreen(
    trail: Trail,
    nickname: String,
    isMarked: Boolean,
    hasLocationPermission: Boolean,
    onToggleMark: () -> Unit,
    onCycleNickname: () -> Unit,
    onBack: () -> Unit
) {
    val start = trail.start ?: LatLng(-27.6167, 152.7667) // Ipswich, QLD
    val cameraPositionState = rememberCameraPositionState {
        position = CameraPosition.fromLatLngZoom(start, 14f)
    }

    LaunchedEffect(trail) {
        val points = trail.points
        try {
            if (points.size > 1) {
                val bounds = LatLngBounds.builder().apply { points.forEach { include(it) } }.build()
                cameraPositionState.animate(CameraUpdateFactory.newLatLngBounds(bounds, 40))
            } else {
                cameraPositionState.animate(CameraUpdateFactory.newLatLngZoom(start, 15f))
            }
        } catch (e: Exception) {
            // Map not laid out yet — initial camera position already covers it.
            cameraPositionState.position = CameraPosition.fromLatLngZoom(start, 14f)
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        GoogleMap(
            modifier = Modifier.fillMaxSize(),
            cameraPositionState = cameraPositionState,
            properties = MapProperties(isMyLocationEnabled = hasLocationPermission),
            uiSettings = MapUiSettings(
                zoomControlsEnabled = false, // too small on watch; pinch/crown instead
                myLocationButtonEnabled = false,
                compassEnabled = true
            )
        ) {
            trail.segments.forEach { segment ->
                if (segment.size > 1) {
                    Polyline(points = segment, width = 8f, color = when (trail.category) {
                        "MTB" -> Color(0xFFFF6D00)
                        "Rail Trail" -> Color(0xFFAA00FF)
                        "Bike" -> Color(0xFF2962FF)
                        else -> Color(0xFF00C853)
                    })
                }
            }
            Marker(state = MarkerState(position = start), title = "$nickname (${trail.name})")
        }
        Column(
            modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(nickname)
            Text(trail.name)
            Button(onClick = onToggleMark) {
                Text(if (isMarked) "★ Marked (tap to unmark)" else "☆ Mark this trail")
            }
            // Tap to cycle fun nicknames; choice is saved locally (auto-marks).
            Button(onClick = onCycleNickname) { Text("Nickname: tap to change") }
            Button(onClick = onBack) { Text("Back") }
        }
    }
}
