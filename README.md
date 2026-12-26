# TrailWatch

A basic Samsung Galaxy Watch (Wear OS) app that shows paths and trails on Google Maps.

Built for Shaun's **Galaxy Watch7 44mm LTE** (Wear OS) — second project alongside Courtchkpro. **Focus: bike riding trails** (cycleways, MTB, rail trails), walking trails included. Keep it basic first.

## What it does (v1 goal)

- Map screen on the watch using **Google Maps SDK for Wear OS**
- Shows your GPS location (blue dot / follow-me)
- Lists nearby trails/paths around you
- Tap a trail to see it drawn on the map (polyline)
- **Live nearby trails** from OpenStreetMap via Overpass API (free, no key), bike trails first
- Filter: Bike (default) / All / Walk; map line colour by type (orange MTB, purple rail trail, blue bike, green walk)

## Status

v0.2 — live trails wired, not yet built/tested on watch (no Android SDK locally; GitHub Actions is the compile check).

- [x] Watch confirmed: Galaxy Watch7 44mm LTE, Google Maps chosen
- [x] Map screen (Compose for Wear OS + Maps Compose), fits whole trail, start marker
- [x] Runtime location permission request + GPS fix (Fused Location)
- [x] **Live Overpass nearby trails** (8 km): cycleways, MTB (`mtb:scale`), designated bike paths, bicycle/MTB/hiking routes, rail trails; segments merged by name, bike-first, distance + length shown
- [x] Bike/All/Walk filter, refresh, loading/error/empty states, Ipswich fallback if no GPS
- [x] GitHub Actions debug APK workflow
- [ ] Google Maps API key (Shaun to create — see below; he has Google Pro)
- [ ] Push to GitHub repo + first successful Actions build
- [ ] Install + test on watch outdoors

## Trail sources

**Live in app now**
- **OpenStreetMap via Overpass API** — free, no key. Covers cycleways/bikeways, MTB trails, rail trails (e.g. Brisbane Valley Rail Trail, Brassall Bikeway near Ipswich), walking tracks. Verified live query 2026-12-26: 136 named segments within 8 km of Ipswich.

**Found, not wired yet (no free public API or needs key/licence)**
- Queensland Government Open Data — cycling/walking network datasets (data.qld.gov.au); good future supplement
- Brisbane City Council / Ipswich City Council open data — bikeway & shared-path datasets
- Trailforks — best MTB trail database, but API is partner/paid only
- AllTrails, Komoot, Strava (heatmap/routes) — no free public trail API for this use
- Google Maps itself — map display only; Places API could add trailheads later (paid/key)

## ⚠️ Google Maps API key needed

Google Maps on Wear OS needs an API key. **Do not commit a real key to GitHub.**

1. Go to [Google Cloud Console](https://console.cloud.google.com/) → create/select a project
2. Enable **Maps SDK for Android**
3. Create an API key, restrict it to Android apps + package `com.shaun.trailwatch`
4. Put it in `local.properties` (gitignored) for local builds:
   ```
   MAPS_API_KEY=your_key_here
   ```
5. For GitHub Actions, add it as a repo secret named `MAPS_API_KEY`
   (Settings → Secrets and variables → Actions)

Until then the placeholder `YOUR_MAPS_API_KEY_HERE` is used and the map will be blank/grey.

> Note: Maps SDK for Android has a free monthly usage allowance, but Google Cloud still asks for a billing account. Check current pricing before enabling. Alternative if Shaun doesn't want billing: switch map tiles to OpenStreetMap (osmdroid / MapLibre) — noted in `docs/PLAN.md`.

## Build

Debug APK via GitHub Actions (same pattern as Courtchkpro):

1. Push this folder to a new GitHub repo (e.g. `jakofall1980-hash/TrailWatch`)
2. Add `MAPS_API_KEY` secret (optional for first build — map just won't load)
3. Actions → **Build TrailWatch debug APK** → download `trailwatch-debug-apk` artifact
4. Install on watch: `adb connect <watch-ip>:5555` then `adb install app-debug.apk`
   (enable Developer options + ADB debugging on the watch first)

Local build (if Android Studio available): open folder, sync, run on Wear OS emulator/device.

## Project layout

```
trailwatch/
├── app/src/main/java/com/shaun/trailwatch/
│   ├── MainActivity.kt          # Wear Compose entry, nav between screens
│   ├── ui/MapScreen.kt          # Google Map + trail polyline + my location
│   ├── ui/TrailListScreen.kt    # Nearby trails list (ScalingLazyColumn)
│   ├── ui/Theme.kt
│   └── data/
│       ├── Trail.kt             # Trail model + sample trails
│       ├── LocationHelper.kt    # GPS via Fused Location
│       └── OverpassClient.kt    # Live OpenStreetMap Overpass client
├── docs/PLAN.md                 # Full plan, data source, next steps
└── .github/workflows/android-debug-apk.yml
```

## Next steps for Shaun

1. **Google Maps API key** — create as above (Google Cloud project, Maps SDK for Android, billing)
2. Create GitHub repo `jakofall1980-hash/TrailWatch`, push this folder, add `MAPS_API_KEY` secret
3. First Actions build → download `trailwatch-debug-apk`
4. Install on Watch7 via ADB Wi-Fi, allow location, test GPS + bike trails outdoors
