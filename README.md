# TrailWatch

A basic Samsung Galaxy Watch (Wear OS) app that shows paths and trails on free OpenStreetMap.

Built for Shaun's **Galaxy Watch7 44mm LTE** (Wear OS) — second project alongside Courtchkpro. **Focus: bike riding trails** (cycleways, MTB, rail trails), walking trails included. Keep it basic first.

## What it does (v1 goal)

- Map screen on the watch using **free OpenStreetMap tiles (osmdroid)** — no API key, no billing
- Shows your GPS location (blue dot / follow-me)
- Lists nearby trails/paths around you
- Tap a trail to see it drawn on the map (polyline)
- **Live nearby trails** from OpenStreetMap via Overpass API (free, no key), bike trails first
- Filter: Bike (default) / All / Walk / Marked; map line colour by type (orange MTB, purple rail trail, blue bike, green walk)
- **Fun nickname for every trail** — e.g. "The Dusty Kangaroo" (MTB), "The Cheeky Magpie" (bike), "The Old Steamer" (rail trail). Shown big in the list and on the map, real trail name underneath. Same trail always gets the same nickname.
- **Navigation (v0.6)** — tap **🧭 Navigate**: search a start place (or **My location**) and a destination, get a route that chooses **footpaths and shortcuts through parks**, preview it on the map with distance/time + turn steps, then **Start navigation** for a GPS-following map with next-turn banner, remaining distance/time, off-route re-route and arrival. **Bike paths** mode routes via cycleways instead. Any trail's map also has **🧭 Navigate to trail start**.
- **User-marked trails** — open a trail, tap **☆ Mark this trail** to save it on the watch (★). Marked trails show under the **Marked** filter even when no longer nearby. Tap **Nickname: tap to change** to cycle fun nicknames and pick your own (auto-marks the trail). All local storage only (SharedPreferences), no account/network; unmarking deletes the saved copy + nickname.

## Status

v0.6 — **navigation on the watch**: search start/destination, footpath routing through parks, turn-by-turn + live GPS following. Trails, nicknames, marked trails and Strava stub unchanged. Not yet built/tested on watch (no Android SDK locally; GitHub Actions is the compile check).

v0.5 — switched from Google Maps to **free OpenStreetMap (osmdroid 6.1.20)**: no Maps API key, no Google Cloud billing/prepayment needed.

- [x] Watch confirmed: Galaxy Watch7 44mm LTE; free OpenStreetMap chosen (2026-12-26, after Google wanted A$50 prepayment)
- [x] Map screen (Compose for Wear OS + osmdroid OSM tiles), fits whole trail, start marker, © OpenStreetMap attribution
- [x] Runtime location permission request + GPS fix (Fused Location)
- [x] **Live Overpass nearby trails** (8 km): cycleways, MTB (`mtb:scale`), designated bike paths, bicycle/MTB/hiking routes, rail trails; segments merged by name, bike-first, distance + length shown
- [x] Bike/All/Walk/Marked filter, refresh, loading/error/empty states, Ipswich fallback if no GPS
- [x] Fun nickname per trail (deterministic, category-flavoured) in list + map
- [x] User-marked trails: mark/unmark, own nickname (tap to cycle), saved locally, Marked filter
- [x] GitHub Actions debug APK workflow
- [x] **Navigation v0.6**: Nominatim place search (start + destination), OSRM foot/bike routing (footpaths/park shortcuts) with Valhalla fallback, route preview + steps, live GPS navigation view (follow map, next turn, off-route re-route, keep-screen-on)
- [x] Strava stub: connect button, OAuth redirect placeholder, nearby/starred segments + recent activities merged into trail list when connected
- [ ] Strava API app created by Shaun + keys added (see Strava section) + real sign-in tested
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

## Map: free OpenStreetMap (no key)

Map tiles come from OpenStreetMap via osmdroid (`TileSourceFactory.MAPNIK`), with in-app "© OpenStreetMap contributors" attribution and the app package as tile user-agent. No API key, no Google Cloud project, no billing. Note: osmdroid upstream is archived (last release 6.1.20, Aug 2024) but stable; MapLibre is the fallback if it ever breaks on newer Wear OS. OSM tile usage policy applies — fine for personal watch use; heavy/public use would need own tile hosting.

## Navigation (v0.6, free, no key)

- **Place search:** OpenStreetMap **Nominatim** (`nominatim.openstreetmap.org`) — free, no key. Biased to Australia + around your GPS so local parks/streets rank first. Policy: app identified in User-Agent, ~1 search/second max; data © OpenStreetMap contributors.
- **Routing:** primary **FOSSGIS OSRM** (`routing.openstreetmap.de`) `routed-foot` profile — routes over footways, paths through parks, steps and shortcuts, not just roads; `routed-bike` for Bike paths mode. Fallback **Valhalla** (`valhalla1.openstreetmap.de`) pedestrian/bicycle costing if OSRM fails. OpenRouteService/GraphHopper were ruled out (API key required). Verified live 2026-12-26 around Ipswich (Queens Park search + foot route + Valhalla route all returned OK).
- **Live view:** GPS updates every ~3 s, map follows you, banner shows current instruction, distance to next turn, remaining distance/time; >60 m off route offers **Re-route from here**; within 30 m of destination shows **Arrived**. Screen stays on while navigating (battery: stop navigation when done).
- Needs internet for search/route/tiles; GPS itself works offline once the route is loaded.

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
3. Actions → **Build TrailWatch debug APK** → download `trailwatch-debug-apk` artifact
4. Install on watch: `adb connect <watch-ip>:5555` then `adb install app-debug.apk`
   (enable Developer options + ADB debugging on the watch first)

Local build (if Android Studio available): open folder, sync, run on Wear OS emulator/device.

## Project layout

```
trailwatch/
├── app/src/main/java/com/shaun/trailwatch/
│   ├── MainActivity.kt          # Wear Compose entry, nav between screens
│   ├── ui/MapScreen.kt          # OpenStreetMap (osmdroid) + trail polyline + my location
│   ├── ui/NavigateScreen.kt     # Search start/destination, route preview, live navigation
│   ├── ui/TrailListScreen.kt    # Nearby trails list (ScalingLazyColumn)
│   ├── ui/Theme.kt
│   └── data/
│       ├── Trail.kt             # Trail model + sample trails
│       ├── TrailNicknames.kt    # Fun nickname for every trail
│       ├── MarkedTrailsStore.kt # User-marked trails + own nicknames (local only)
│       ├── LocationHelper.kt    # GPS via Fused Location
│       ├── OverpassClient.kt    # Live OpenStreetMap Overpass client
│       ├── PlaceSearchClient.kt # Nominatim place search (free, no key)
│       └── RoutingClient.kt     # OSRM foot/bike routing + Valhalla fallback, route progress math
├── docs/PLAN.md                 # Full plan, data source, next steps
└── .github/workflows/android-debug-apk.yml
```

## Next steps for Shaun

1. Push v0.6 to GitHub `jakofall1980-hash/TrailWatch` (no Maps secret needed; Strava secrets optional)
2. Actions build → download `trailwatch-debug-apk`
3. Install on Watch7 via ADB Wi-Fi, allow location, test GPS + bike trails + OSM map + Navigate (search a park, footpath route, start navigation) outdoors
4. Strava API app + keys when ready (see Strava section)
