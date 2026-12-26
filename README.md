# TrailWatch

A basic Samsung Galaxy Watch (Wear OS) app that shows paths and trails on Google Maps.

Built for Shaun's **Galaxy Watch7 44mm LTE** (Wear OS) — second project alongside Courtchkpro. **Focus: bike riding trails** (cycleways, MTB, rail trails), walking trails included. Keep it basic first.

## What it does (v1 goal)

- Map screen on the watch using **Google Maps SDK for Wear OS**
- Shows your GPS location (blue dot / follow-me)
- Lists nearby trails/paths around you
- Tap a trail to see it drawn on the map (polyline)
- **Live nearby trails** from OpenStreetMap via Overpass API (free, no key), bike trails first
- Filter: Bike (default) / All / Walk / Marked; map line colour by type (orange MTB, purple rail trail, blue bike, green walk)
- **Fun nickname for every trail** — e.g. "The Dusty Kangaroo" (MTB), "The Cheeky Magpie" (bike), "The Old Steamer" (rail trail). Shown big in the list and on the map, real trail name underneath. Same trail always gets the same nickname.
- **User-marked trails** — open a trail, tap **☆ Mark this trail** to save it on the watch (★). Marked trails show under the **Marked** filter even when no longer nearby. Tap **Nickname: tap to change** to cycle fun nicknames and pick your own (auto-marks the trail). All local storage only (SharedPreferences), no account/network; unmarking deletes the saved copy + nickname.

## Status

v0.4 — Strava connect stub added (OAuth placeholder + segments/activities if token present); trail nicknames + user-marked trails in v0.3; live trails wired, not yet built/tested on watch (no Android SDK locally; GitHub Actions is the compile check).

- [x] Watch confirmed: Galaxy Watch7 44mm LTE, Google Maps chosen
- [x] Map screen (Compose for Wear OS + Maps Compose), fits whole trail, start marker
- [x] Runtime location permission request + GPS fix (Fused Location)
- [x] **Live Overpass nearby trails** (8 km): cycleways, MTB (`mtb:scale`), designated bike paths, bicycle/MTB/hiking routes, rail trails; segments merged by name, bike-first, distance + length shown
- [x] Bike/All/Walk/Marked filter, refresh, loading/error/empty states, Ipswich fallback if no GPS
- [x] Fun nickname per trail (deterministic, category-flavoured) in list + map
- [x] User-marked trails: mark/unmark, own nickname (tap to cycle), saved locally, Marked filter
- [x] GitHub Actions debug APK workflow
- [x] Strava stub: connect button, OAuth redirect placeholder, nearby/starred segments + recent activities merged into trail list when connected
- [ ] Strava API app created by Shaun + keys added (see Strava section) + real sign-in tested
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
- AllTrails, Komoot — no free public trail API for this use
- Strava — segments/activities via Strava API with Shaun's own account (stub wired, see below); heatmap/routes still not available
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

## Strava (connect stub, v0.4)

Shaun asked to connect Strava. What's wired now — **basic stub, not yet tested end-to-end**:

- **Connect Strava** button at the top of the trail list.
- Tapping it (once keys are set) opens Strava's OAuth authorize page
  (scope `read,activity:read_all`). The redirect
  `trailwatch://strava-callback?code=...` returns to the app, which swaps the
  code for access/refresh tokens and stores them on the watch only
  (SharedPreferences). Tokens auto-refresh when expired.
- Once connected, tapping the button loads into the trail list:
  - nearby **riding segments** (`segments/explore`, ~8 km box around GPS),
  - **starred segments** (`segments/starred`),
  - **recent activities** with GPS (`athlete/activities`),
  drawn on the map like any other trail, named `Strava: …` / `Strava ride: …`.
- If no keys/token: button just says not set up / Connect Strava — app works as before.

### Create the Strava API app (Shaun, one-off)

1. Log in at [strava.com](https://www.strava.com) → **Settings → API**
   (or go straight to <https://www.strava.com/settings/api>).
2. Create an application: name e.g. `TrailWatch`, category e.g. *Training*,
   website e.g. the GitHub repo URL.
3. **Authorization Callback Domain:** Strava checks the OAuth redirect host
   against this. The stub redirect is `trailwatch://strava-callback`, which
   Strava may reject — if sign-in fails at the redirect step, the fix is a
   small backend/phone redirect page (e.g. callback domain = your backend
   host, which then deep-links back to the watch). Not built yet; flagged
   honestly rather than promised working.
4. Strava shows a **Client ID** and **Client Secret**. Add them **only** to
   `local.properties` (gitignored) for local builds:

   ```properties
   STRAVA_CLIENT_ID=<redacted>
   STRAVA_CLIENT_SECRET=<redacted>
   ```

   For GitHub Actions, add repo secrets named `STRAVA_CLIENT_ID` and
   `STRAVA_CLIENT_SECRET` (Settings → Secrets and variables → Actions) and
   pass them as env in the workflow. **Never commit the real ID/secret** —
   placeholders `YOUR_STRAVA_CLIENT_ID_HERE` / `YOUR_STRAVA_CLIENT_SECRET_HERE`
   are used until then.
5. Rebuild, install, tap **Connect Strava**, sign in, approve. Then tap again
   to load segments + rides.

> ⚠️ **Secret-in-APK warning:** BuildConfig values can be extracted from the
> APK, so anyone with the APK could pull the client secret out. Fine for
> Shaun's own watch/personal testing; **before sharing TrailWatch with anyone
> else**, move the code→token exchange to a small backend that holds the
> secret server-side. Also note Strava API terms/rate limits (default
> 100 requests / 15 min, 1,000 / day) and that new API apps may be limited
> to the owner's own account until Strava approves wider use — check current
> terms at <https://developers.strava.com>.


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
│       ├── TrailNicknames.kt    # Fun nickname for every trail
│       ├── MarkedTrailsStore.kt # User-marked trails + own nicknames (local only)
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
