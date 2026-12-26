package com.shaun.trailwatch.ui

import android.graphics.Color as AndroidColor
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.wear.compose.material3.Button
import androidx.wear.compose.material3.Text
import com.shaun.trailwatch.data.GeoPoint
import com.shaun.trailwatch.data.Trail
import org.osmdroid.config.Configuration
import org.osmdroid.tileprovider.tilesource.TileSourceFactory
import org.osmdroid.util.BoundingBox
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.Marker
import org.osmdroid.views.overlay.Polyline
import org.osmdroid.views.overlay.mylocation.GpsMyLocationProvider
import org.osmdroid.views.overlay.mylocation.MyLocationNewOverlay

/**
 * Free OpenStreetMap screen for Wear OS (Galaxy Watch7) via osmdroid.
 * No API key and no billing account needed (v0.5 — replaced Google Maps
 * after Google required a A$50 prepayment). Tiles: © OpenStreetMap
 * contributors. All trail segments drawn; camera fits the whole trail.
 */
@Composable
fun MapScreen(
    trail: Trail,
    nickname: String,
    isMarked: Boolean,
    hasLocationPermission: Boolean,
    onToggleMark: () -> Unit,
    onCycleNickname: () -> Unit,
    onBack: () -> Unit,
    onNavigateToStart: () -> Unit = {}
) {
    val context = LocalContext.current
    val start = trail.start ?: GeoPoint(-27.6167, 152.7667) // Ipswich, QLD
    val lineColor = when (trail.category) {
        "MTB" -> AndroidColor.rgb(0xFF, 0x6D, 0x00)
        "Rail Trail" -> AndroidColor.rgb(0xAA, 0x00, 0xFF)
        "Bike" -> AndroidColor.rgb(0x29, 0x62, 0xFF)
        else -> AndroidColor.rgb(0x00, 0xC8, 0x53)
    }

    val mapView = remember(trail.id) {
        // OSM tile policy: identify the app, don't abuse tile servers.
        Configuration.getInstance().userAgentValue = context.packageName
        MapView(context).apply {
            setTileSource(TileSourceFactory.MAPNIK) // standard OSM tiles, free
            setMultiTouchControls(true)
            setBuiltInZoomControls(false) // too small on watch; pinch instead
            controller.setZoom(14.0)
            controller.setCenter(start.toOsm())

            trail.segments.forEach { segment ->
                if (segment.size > 1) {
                    overlays.add(Polyline(this).apply {
                        setPoints(segment.map { it.toOsm() })
                        outlinePaint.color = lineColor
                        outlinePaint.strokeWidth = 8f
                    })
                }
            }
            overlays.add(Marker(this).apply {
                position = start.toOsm()
                title = "$nickname (${trail.name})"
                setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_BOTTOM)
            })
            if (hasLocationPermission) {
                overlays.add(
                    MyLocationNewOverlay(GpsMyLocationProvider(context), this).apply {
                        enableMyLocation()
                    }
                )
            }
            // Fit whole trail once the view has a size.
            val points = trail.points.map { it.toOsm() }
            if (points.size > 1) {
                post { zoomToBoundingBox(BoundingBox.fromGeoPoints(points), false, 40) }
            }
        }
    }

    DisposableEffect(mapView) {
        mapView.onResume()
        onDispose {
            mapView.onPause()
            mapView.onDetach()
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        AndroidView(factory = { mapView }, modifier = Modifier.fillMaxSize())
        Text(
            "© OpenStreetMap contributors",
            modifier = Modifier.align(Alignment.TopCenter).padding(top = 4.dp)
        )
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
            Button(onClick = onNavigateToStart) { Text("🧭 Navigate to trail start") }
            Button(onClick = onBack) { Text("Back") }
        }
    }
}

private fun GeoPoint.toOsm() = org.osmdroid.util.GeoPoint(latitude, longitude)
