import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

// Google Maps API key: local.properties (MAPS_API_KEY=...) or env var (GitHub Actions secret).
// Never commit a real key. Placeholder keeps builds working; map stays blank until key set.
val localProps = Properties().apply {
    val f = rootProject.file("local.properties")
    if (f.exists()) f.inputStream().use { load(it) }
}
val mapsApiKey: String =
    localProps.getProperty("MAPS_API_KEY")
        ?: System.getenv("MAPS_API_KEY")
        ?: "YOUR_MAPS_API_KEY_HERE"

// Strava API app credentials: local.properties or env / GitHub secrets only.
// NEVER commit real values. NOTE: BuildConfig values are extractable from the
// APK, so this is a personal-use stub — move token exchange to a backend
// before sharing the app. See README "Strava" section.
val stravaClientId: String =
    localProps.getProperty("STRAVA_CLIENT_ID")
        ?: System.getenv("STRAVA_CLIENT_ID")
        ?: "YOUR_STRAVA_CLIENT_ID_HERE"
val stravaClientSecret: String =
    localProps.getProperty("STRAVA_CLIENT_SECRET")
        ?: System.getenv("STRAVA_CLIENT_SECRET")
        ?: "YOUR_STRAVA_CLIENT_SECRET_HERE"

android {
    namespace = "com.shaun.trailwatch"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.shaun.trailwatch"
        minSdk = 30 // Wear OS 3+ (Galaxy Watch 4 and newer)
        targetSdk = 35
        versionCode = 4
        versionName = "0.4.0"

        manifestPlaceholders["MAPS_API_KEY"] = mapsApiKey
        buildConfigField("String", "STRAVA_CLIENT_ID", "\"$stravaClientId\"")
        buildConfigField("String", "STRAVA_CLIENT_SECRET", "\"$stravaClientSecret\"")
    }

    buildTypes {
        release {
            isMinifyEnabled = false
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2024.12.01")
    implementation(composeBom)

    // Wear OS Compose
    implementation("androidx.wear.compose:compose-material3:1.5.0")
    implementation("androidx.wear.compose:compose-foundation:1.5.0")
    implementation("androidx.activity:activity-compose:1.9.3")

    // Google Maps (Wear OS supported) + Maps Compose
    implementation("com.google.android.gms:play-services-maps:19.0.0")
    implementation("com.google.maps.android:maps-compose:6.4.1")

    // GPS location
    implementation("com.google.android.gms:play-services-location:21.3.0")

    // Coroutines for Overpass fetch (later)
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")
}
