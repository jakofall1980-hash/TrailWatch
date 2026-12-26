package com.shaun.trailwatch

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
import com.shaun.trailwatch.data.OverpassClient
import com.shaun.trailwatch.data.SampleTrails
import com.shaun.trailwatch.data.Trail
import com.shaun.trailwatch.ui.MapScreen
import com.shaun.trailwatch.ui.TrailListScreen
import com.shaun.trailwatch.ui.TrailLoadState
import com.shaun.trailwatch.ui.TrailWatchTheme
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            TrailWatchTheme {
                val context = LocalContext.current
                val scope = rememberCoroutineScope()

                var selectedTrail by remember { mutableStateOf<Trail?>(null) }
                var trails by remember { mutableStateOf<List<Trail>>(emptyList()) }
                var state by remember { mutableStateOf(TrailLoadState.LOADING) }
                var statusText by remember { mutableStateOf<String?>(null) }
                var hasPermission by remember { mutableStateOf(LocationHelper.hasPermission(context)) }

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
                if (trail == null) {
                    TrailListScreen(
                        trails = trails,
                        state = state,
                        statusText = statusText,
                        onTrailClick = { selectedTrail = it },
                        onRefresh = { loadTrails() },
                        onRequestPermission = { permissionLauncher.launch(LocationHelper.PERMISSIONS) }
                    )
                } else {
                    MapScreen(
                        trail = trail,
                        hasLocationPermission = hasPermission,
                        onBack = { selectedTrail = null }
                    )
                }
            }
        }
    }
}
