package com.shaun.trailwatch.ui

import android.app.Activity
import android.graphics.Color as AndroidColor
import android.view.WindowManager
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.wear.compose.foundation.lazy.ScalingLazyColumn
import androidx.wear.compose.foundation.lazy.itemsIndexed
import androidx.wear.compose.material3.Button
import androidx.wear.compose.material3.CircularProgressIndicator
import androidx.wear.compose.material3.ListHeader
import androidx.wear.compose.material3.Text
import androidx.wear.compose.material3.TitleCard
import com.shaun.trailwatch.data.GeoPoint
import com.shaun.trailwatch.data.LocationHelper
import com.shaun.trailwatch.data.PlaceResult
import com.shaun.trailwatch.data.PlaceSearchClient
import com.shaun.trailwatch.data.RouteMath
import com.shaun.trailwatch.data.RouteMode
import com.shaun.trailwatch.data.RoutePlan
import com.shaun.trailwatch.data.RoutingClient
import kotlinx.coroutines.launch
import org.osmdroid.config.Configuration
import org.osmdroid.tileprovider.tilesource.TileSourceFactory
import org.osmdroid.util.BoundingBox
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.Marker
import org.osmdroid.views.overlay.Polyline
import org.osmdroid.views.overlay.mylocation.GpsMyLocationProvider
import org.osmdroid.views.overlay.mylocation.MyLocationNewOverlay
import java.util.Locale

/**
 * Navigation on the watch (v0.6):
 *  - Search a start place (or use "My location") and a destination
 *    (free OpenStreetMap Nominatim search).
 *  - Route prefers footpaths / shortcuts through parks (OSRM foot profile,
 *    Valhalla fallback; Bike paths mode for cycleways).
 *  - Preview: route on the OSM map, distance/time, turn-by-turn steps.
 *  - Start navigation: map follows GPS, next instruction + distance,
 *    remaining distance/time, off-route warning with re-route, arrival.
 */
@Composable
fun NavigateScreen(
    hasLocationPermission: Boolean,
    initialDestination: PlaceResult? = null,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var mode by remember { mutableStateOf(RouteMode.FOOT) }
    var startQuery by remember { mutableStateOf("") }
    var destQuery by remember { mutableStateOf(initialDestination?.name ?: "") }
    var startPlace by remember { mutableStateOf<PlaceResult?>(null) } // null = My location
    var destPlace by remember { mutableStateOf(initialDestination) }
    var searchTarget by remember { mutableStateOf<String?>(null) } // "start" / "dest"
    var results by remember { mutableStateOf<List<PlaceResult>>(emptyList()) }
    var busy by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf<String?>(null) }
    var route by remember { mutableStateOf<RoutePlan?>(null) }
    var navigating by remember { mutableStateOf(false) }
    var here by remember { mutableStateOf<GeoPoint?>(null) }

    // One GPS fix up front: biases search to nearby places, centres things.
    LaunchedEffect(Unit) {
        if (hasLocationPermission) {
            LocationHelper.currentLocation(context)?.let {
                here = GeoPoint(it.latitude, it.longitude)
            }
        }
    }

    // Live GPS while navigating.
    LaunchedEffect(navigating) {
        if (navigating && hasLocationPermission) {
            LocationHelper.locationUpdates(context).collect {
                here = GeoPoint(it.latitude, it.longitude)
            }
        }
    }

    // Keep the watch face awake while navigating.
    DisposableEffect(navigating) {
        val window = (context as? Activity)?.window
        if (navigating) window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        onDispose { window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) }
    }

    fun search(target: String) {
        val query = if (target == "start") startQuery else destQuery
        if (query.isBlank()) {
            status = "Type a place first"
            return
        }
        busy = true
        status = "Searching…"
        searchTarget = target
        results = emptyList()
        scope.launch {
            runCatching { PlaceSearchClient.search(query, near = here) }
                .onSuccess {
                    results = it
                    status = if (it.isEmpty()) "No places found — try adding suburb" else null
                }
                .onFailure { status = "Search failed. Check connection, tap Search again." }
            busy = false
        }
    }

    fun getRoute(fromHere: Boolean = false) {
        val destination = destPlace
        if (destination == null) {
            status = "Search and pick a destination first"
            return
        }
        busy = true
        status = "Finding ${mode.label.lowercase()} route…"
        scope.launch {
            val startPoint = when {
                fromHere -> here
                startPlace != null -> startPlace!!.point
                hasLocationPermission -> LocationHelper.currentLocation(context)
                    ?.let { GeoPoint(it.latitude, it.longitude) } ?: here
                else -> null
            }
            if (startPoint == null) {
                status = "No GPS fix — search a start place instead"
                busy = false
                return@launch
            }
            here = here ?: startPoint
            runCatching { RoutingClient.route(startPoint, destination.point, mode) }
                .onSuccess {
                    route = it
                    status = null
                }
                .onFailure { status = it.message ?: "No route found" }
            busy = false
        }
    }

    val currentRoute = route
    if (navigating && currentRoute != null) {
        NavigationView(
            route = currentRoute,
            destination = destPlace,
            here = here,
            hasLocationPermission = hasLocationPermission,
            busy = busy,
            onReroute = { getRoute(fromHere = true) },
            onStop = { navigating = false }
        )
        return
    }

    ScalingLazyColumn(modifier = Modifier.fillMaxSize()) {
        item { ListHeader { Text("Navigate", textAlign = TextAlign.Center) } }

        // Footpaths (through parks) vs bike paths.
        item {
            Button(
                onClick = {
                    mode = if (mode == RouteMode.FOOT) RouteMode.BIKE else RouteMode.FOOT
                    route = null
                },
                modifier = Modifier.fillMaxWidth()
            ) { Text("Route: ${mode.label} (tap to change)", textAlign = TextAlign.Center) }
        }

        // Start: My location by default, or search a place.
        item {
            Button(
                onClick = { startPlace = null; route = null },
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    "Start: ${startPlace?.name ?: "My location"}",
                    textAlign = TextAlign.Center
                )
            }
        }
        item {
            PlaceSearchField(
                value = startQuery,
                placeholder = "Or search start place",
                onValueChange = { startQuery = it }
            )
        }
        item {
            Button(onClick = { search("start") }, modifier = Modifier.fillMaxWidth()) {
                Text("Search start")
            }
        }

        // Destination search.
        item {
            Text(
                "Destination: ${destPlace?.name ?: "not set"}",
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth()
            )
        }
        item {
            PlaceSearchField(
                value = destQuery,
                placeholder = "Search destination",
                onValueChange = { destQuery = it }
            )
        }
        item {
            Button(onClick = { search("dest") }, modifier = Modifier.fillMaxWidth()) {
                Text("Search destination")
            }
        }

        if (busy) item { CircularProgressIndicator() }
        if (status != null) {
            item { Text(status!!, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth()) }
        }

        // Search results: tap to pick as start or destination.
        itemsIndexed(results, key = { index, place -> "$index-${place.displayName}" }) { _, place ->
            TitleCard(
                onClick = {
                    if (searchTarget == "start") {
                        startPlace = place
                        startQuery = place.name
                    } else {
                        destPlace = place
                        destQuery = place.name
                    }
                    results = emptyList()
                    route = null
                    status = null
                },
                title = { Text(place.name) },
                modifier = Modifier.fillMaxWidth()
            ) { Text(place.displayName) }
        }

        item {
            Button(onClick = { getRoute() }, modifier = Modifier.fillMaxWidth()) {
                Text("Get route", textAlign = TextAlign.Center)
            }
        }

        if (currentRoute != null) {
            item {
                Box(
                    modifier = Modifier.fillMaxWidth().height(200.dp)
                        .background(Color.Black, RoundedCornerShape(16.dp))
                ) {
                    RouteMap(
                        route = currentRoute,
                        destination = destPlace,
                        follow = false,
                        hasLocationPermission = hasLocationPermission,
                        modifier = Modifier.fillMaxSize()
                    )
                    Text(
                        "© OpenStreetMap contributors",
                        modifier = Modifier.align(Alignment.TopCenter).padding(top = 2.dp)
                    )
                }
            }
            item {
                Text(
                    String.format(
                        Locale.ENGLISH, "%s • %s • %s",
                        RouteMath.formatDistance(currentRoute.distanceMeters),
                        RouteMath.formatDuration(currentRoute.durationSeconds),
                        currentRoute.source
                    ),
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth()
                )
            }
            item {
                Button(
                    onClick = { navigating = true },
                    modifier = Modifier.fillMaxWidth()
                ) { Text("▶ Start navigation", textAlign = TextAlign.Center) }
            }
            itemsIndexed(currentRoute.steps) { _, step ->
                TitleCard(
                    onClick = {},
                    title = { Text(step.instruction) },
                    modifier = Modifier.fillMaxWidth()
                ) { Text("for ${RouteMath.formatDistance(step.distanceMeters)}") }
            }
        }

        item {
            Button(onClick = onBack, modifier = Modifier.fillMaxWidth()) { Text("Back") }
        }
    }
}

/** Full-screen live navigation: map follows GPS, next turn on top. */
@Composable
private fun NavigationView(
    route: RoutePlan,
    destination: PlaceResult?,
    here: GeoPoint?,
    hasLocationPermission: Boolean,
    busy: Boolean,
    onReroute: () -> Unit,
    onStop: () -> Unit
) {
    val progress = here?.let { RouteMath.progress(route, it) }
    val arrived = destination != null && here != null &&
        RouteMath.distanceMeters(here, destination.point) < 30.0
    val offRoute = progress != null && progress.offRouteMeters > 60.0 && !arrived
    val remainingSeconds = if (progress != null && route.distanceMeters > 0) {
        route.durationSeconds * (progress.remainingMeters / route.distanceMeters)
    } else route.durationSeconds

    Box(modifier = Modifier.fillMaxSize()) {
        RouteMap(
            route = route,
            destination = destination,
            follow = true,
            hasLocationPermission = hasLocationPermission,
            modifier = Modifier.fillMaxSize()
        )
        Column(
            modifier = Modifier.align(Alignment.TopCenter).fillMaxWidth()
                .background(Color.Black.copy(alpha = 0.75f))
                .padding(horizontal = 24.dp, vertical = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            when {
                arrived -> Text("🎉 Arrived!", textAlign = TextAlign.Center)
                progress?.currentStep != null -> {
                    Text(progress!!.currentStep!!.instruction, textAlign = TextAlign.Center)
                    Text(
                        "in ${RouteMath.formatDistance(progress.metersToNextStep)} • " +
                            "${RouteMath.formatDistance(progress.remainingMeters)} left • " +
                            RouteMath.formatDuration(remainingSeconds),
                        textAlign = TextAlign.Center
                    )
                }
                else -> Text("Waiting for GPS…", textAlign = TextAlign.Center)
            }
            if (offRoute) {
                Text(
                    "Off route by ${RouteMath.formatDistance(progress!!.offRouteMeters)}",
                    textAlign = TextAlign.Center
                )
                Button(onClick = onReroute) {
                    Text(if (busy) "Re-routing…" else "Re-route from here")
                }
            }
        }
        Column(
            modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text("© OpenStreetMap contributors")
            Button(onClick = onStop) { Text("Stop navigation") }
        }
    }
}

/** OSM map with the route line, start/destination markers, GPS dot. */
@Composable
private fun RouteMap(
    route: RoutePlan,
    destination: PlaceResult?,
    follow: Boolean,
    hasLocationPermission: Boolean,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val mapView = remember(route, follow) {
        Configuration.getInstance().userAgentValue = context.packageName
        MapView(context).apply {
            setTileSource(TileSourceFactory.MAPNIK)
            setMultiTouchControls(true)
            setBuiltInZoomControls(false)
            controller.setZoom(if (follow) 17.0 else 14.0)
            controller.setCenter(route.points.first().toOsm())

            overlays.add(Polyline(this).apply {
                setPoints(route.points.map { it.toOsm() })
                outlinePaint.color = AndroidColor.rgb(0x29, 0x62, 0xFF)
                outlinePaint.strokeWidth = 10f
            })
            overlays.add(Marker(this).apply {
                position = route.points.first().toOsm()
                title = "Start"
                setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_BOTTOM)
            })
            overlays.add(Marker(this).apply {
                position = (destination?.point ?: route.points.last()).toOsm()
                title = destination?.name ?: "Destination"
                setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_BOTTOM)
            })
            if (hasLocationPermission) {
                overlays.add(
                    MyLocationNewOverlay(GpsMyLocationProvider(context), this).apply {
                        enableMyLocation()
                        if (follow) enableFollowLocation()
                    }
                )
            }
            if (!follow && route.points.size > 1) {
                val points = route.points.map { it.toOsm() }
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
    AndroidView(factory = { mapView }, modifier = modifier)
}

/** Watch-friendly text entry (tap opens keyboard / handwriting / voice). */
@Composable
private fun PlaceSearchField(
    value: String,
    placeholder: String,
    onValueChange: (String) -> Unit
) {
    BasicTextField(
        value = value,
        onValueChange = onValueChange,
        singleLine = true,
        textStyle = TextStyle(color = Color.White, fontSize = 15.sp),
        cursorBrush = SolidColor(Color.White),
        modifier = Modifier.fillMaxWidth()
            .background(Color.DarkGray, RoundedCornerShape(20.dp))
            .padding(horizontal = 14.dp, vertical = 10.dp),
        decorationBox = { inner ->
            Box {
                if (value.isEmpty()) {
                    Text(placeholder, color = Color.LightGray)
                }
                inner()
            }
        }
    )
}

private fun GeoPoint.toOsm() = org.osmdroid.util.GeoPoint(latitude, longitude)
