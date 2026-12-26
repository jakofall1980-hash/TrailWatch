package com.shaun.trailwatch

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import com.shaun.trailwatch.data.LocationHelper
import com.shaun.trailwatch.data.MarkedTrail
import com.shaun.trailwatch.data.MarkedTrailsStore
import com.shaun.trailwatch.data.TrailNicknames
import com.shaun.trailwatch.data.GeoPoint
import com.shaun.trailwatch.data.OverpassClient
import com.shaun.trailwatch.data.PlaceResult
import com.shaun.trailwatch.data.StravaClient
import com.shaun.trailwatch.data.SampleTrails
import com.shaun.trailwatch.data.Trail
import com.shaun.trailwatch.ui.MapScreen
import com.shaun.trailwatch.ui.NavigateScreen
import com.shaun.trailwatch.ui.TrailListScreen
import com.shaun.trailwatch.ui.TrailLoadState
import com.shaun.trailwatch.ui.TrailWatchTheme
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {

    // Strava OAuth redirect code (trailwatch://strava-callback?code=...), if any.
    private val stravaCodeState = mutableStateOf<String?>(null)

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        stravaCodeState.value = intent.data?.getQueryParameter("code")
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        stravaCodeState.value = intent?.data?.getQueryParameter("code")
        super.onCreate(savedInstanceState)
        setContent {
            TrailWatchTheme {
                val context = LocalContext.current
                val scope = rememberCoroutineScope()

                var selectedTrail by remember { mutableStateOf<Trail?>(null) }
                var showNavigate by remember { mutableStateOf(false) }
                var navigateDestination by remember { mutableStateOf<PlaceResult?>(null) }
                var trails by remember { mutableStateOf<List<Trail>>(emptyList()) }
                var state by remember { mutableStateOf(TrailLoadState.LOADING) }
                var statusText by remember { mutableStateOf<String?>(null) }
                var hasPermission by remember { mutableStateOf(LocationHelper.hasPermission(context)) }
                val markedStore = remember { MarkedTrailsStore(context) }
                var marked by remember { mutableStateOf<List<MarkedTrail>>(markedStore.load()) }
                var stravaConnected by remember { mutableStateOf(StravaClient.isConnected(context)) }
                var stravaStatus by remember {
                    mutableStateOf(
                        when {
                            !StravaClient.isConfigured -> "Strava: not set up (see README)"
                            stravaConnected -> "Strava: connected" +
                                (StravaClient.athleteName(context)?.let { " as $it" } ?: "") +
                                " — tap to load segments + rides"
                            else -> "Connect Strava"
                        }
                    )
                }
                val stravaCode by stravaCodeState

                // OAuth redirect returned a code: swap it for tokens.
                LaunchedEffect(stravaCode) {
                    val code = stravaCode ?: return@LaunchedEffect
                    stravaStatus = "Strava: connecting…"
                    runCatching { StravaClient.exchangeCode(context, code) }
                        .onSuccess { name ->
                            stravaConnected = true
                            stravaStatus = "Strava: connected as $name — tap to load segments + rides"
                        }
                        .onFailure { stravaStatus = "Strava connect failed. Tap to retry." }
                    stravaCodeState.value = null
                }

                fun onStravaClick() {
                    when {
                        !StravaClient.isConfigured ->
                            stravaStatus = "Strava: add API app keys first (see README)"
                        !stravaConnected -> {
                            // Placeholder OAuth: opens Strava authorize page.
                            // Watch browser is tiny — phone companion/backend
                            // redirect is the proper flow later (see README).
                            runCatching {
                                context.startActivity(
                                    Intent(Intent.ACTION_VIEW, Uri.parse(StravaClient.authorizeUrl()))
                                )
                            }.onFailure { stravaStatus = "Strava: no browser on watch to sign in" }
                        }
                        else -> {
                            stravaStatus = "Strava: loading segments + rides…"
                            scope.launch {
                                val location = LocationHelper.currentLocation(context)
                                val lat = location?.latitude ?: -27.6167 // Ipswich fallback
                                val lon = location?.longitude ?: 152.7667
                                runCatching {
                                    StravaClient.loadSegmentsAndActivities(context, lat, lon)
                                }.onSuccess { result ->
                                    if (result == null) {
                                        stravaConnected = false
                                        stravaStatus = "Connect Strava"
                                    } else {
                                        // Merge Strava trails in, keep existing list.
                                        trails = (result.trails + trails).distinctBy { it.id }
                                        if (state != TrailLoadState.LOADING) state = TrailLoadState.LOADED
                                        stravaStatus = result.summary + " (in list below)"
                                    }
                                }.onFailure {
                                    stravaStatus = "Strava load failed. Tap to retry."
                                }
                            }
                        }
                    }
                }

                fun loadTrails() {
                    if (!LocationHelper.hasPermission(context)) {
                        hasPermission = false
                        state = TrailLoadState.NEED_PERMISSION
                        return
                    }
                    hasPermission = true
                    state = TrailLoadState.LOADING
                    scope.launch {
                        val location = LocationHelper.currentLocation(context)
                        if (location == null) {
                            // No GPS fix yet: show Ipswich-area trails so the app still works.
                            runCatching {
                                OverpassClient.nearbyTrails(-27.6167, 152.7667)
                            }.onSuccess {
                                trails = it
                                state = if (it.isEmpty()) TrailLoadState.EMPTY else TrailLoadState.LOADED
                                statusText = "No GPS fix — showing Ipswich area"
                            }.onFailure {
                                trails = SampleTrails.all
                                state = TrailLoadState.ERROR
                                statusText = "No GPS / no network. Tap to retry."
                            }
                            return@launch
                        }
                        runCatching {
                            OverpassClient.nearbyTrails(location.latitude, location.longitude)
                        }.onSuccess {
                            trails = it
                            state = if (it.isEmpty()) TrailLoadState.EMPTY else TrailLoadState.LOADED
                            statusText = if (it.isEmpty()) "No named trails within 5 km. Tap to retry." else null
                        }.onFailure {
                            if (trails.isEmpty()) trails = SampleTrails.all
                            state = TrailLoadState.ERROR
                            statusText = "Network error. Tap to retry."
                        }
                    }
                }

                val permissionLauncher = rememberLauncherForActivityResult(
                    ActivityResultContracts.RequestMultiplePermissions()
                ) { grants ->
                    hasPermission = grants.values.any { it }
                    if (hasPermission) loadTrails() else state = TrailLoadState.NEED_PERMISSION
                }

                LaunchedEffect(Unit) {
                    if (hasPermission) loadTrails()
                    else permissionLauncher.launch(LocationHelper.PERMISSIONS)
                }

                val trail = selectedTrail
                if (showNavigate) {
                    NavigateScreen(
                        hasLocationPermission = hasPermission,
                        initialDestination = navigateDestination,
                        onBack = { showNavigate = false }
                    )
                } else if (trail == null) {
                    TrailListScreen(
                        trails = trails,
                        marked = marked,
                        state = state,
                        statusText = statusText,
                        onTrailClick = { selectedTrail = it },
                        onRefresh = { loadTrails() },
                        onRequestPermission = { permissionLauncher.launch(LocationHelper.PERMISSIONS) },
                        stravaStatus = stravaStatus,
                        onStravaClick = { onStravaClick() },
                        onNavigate = {
                            navigateDestination = null
                            showNavigate = true
                        }
                    )
                } else {
                    val markedTrail = marked.firstOrNull { it.trail.id == trail.id }
                    MapScreen(
                        trail = trail,
                        nickname = markedTrail?.displayNickname ?: TrailNicknames.forTrail(trail),
                        isMarked = markedTrail != null,
                        hasLocationPermission = hasPermission,
                        onToggleMark = { marked = markedStore.toggle(trail) },
                        onCycleNickname = {
                            val options = TrailNicknames.alternatives(trail)
                            val current = markedTrail?.displayNickname ?: TrailNicknames.forTrail(trail)
                            val next = options[(options.indexOf(current) + 1).mod(options.size)]
                            marked = markedStore.setNickname(trail, next)
                        },
                        onBack = { selectedTrail = null },
                        onNavigateToStart = {
                            val startPoint = trail.start ?: GeoPoint(-27.6167, 152.7667)
                            navigateDestination = PlaceResult(
                                name = trail.name,
                                displayName = trail.name,
                                point = startPoint
                            )
                            showNavigate = true
                        }
                    )
                }
            }
        }
    }
}
