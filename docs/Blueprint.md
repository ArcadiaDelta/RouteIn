# RouteIn — Master Android Architecture, Data Pipeline & UI/UX Blueprint

> **INSTRUCTIONS FOR AGENTIC AI:**  
> This document (`Blueprint.md`) is the **Single Source of Truth** for building **RouteIn**, a native Android all-in-one Indonesian commuter application. Follow every architectural rule, data pipeline specification, MapLibre Native configuration, UI layout contract, and Jetpack Compose state model strictly.
>
> * **Reference Prototype:** If `UI Demo.html` is placed in `docs/`, use it **strictly** as a visual and micro-interaction reference. **Completely ignore** all browser/Leaflet/Esri fallback code inside `UI Demo.html`—the production Android app MUST use **MapLibre Native OpenGL** with **OpenFreeMap** (online) and **Protomaps `.pmtiles`** (offline).
> * **100% Data-Driven Rule (CRITICAL):** **NEVER** hardcode the small sample set of ~13 demo lines from `UI Demo.html` into Kotlin code. RouteIn MUST dynamically ingest, render, search, and route across **all** Jabodetabek transit lines, corridors, stations, bus stops, and Mikrotrans feeders compiled into local GeoJSON + Room SQLite assets.
> * **Production Cleanliness:** Do **not** include developer debug cards (such as "Active Map Renderer"), version tags, hex codes, or opacity debug readouts anywhere in user-facing UI screens.

---

## 1. Project Configuration, Production Endpoints & Tech Stack

### 1.1 Android Studio Project Configuration
* **App Name:** `RouteIn`
* **Package Name:** `com.routein.app`
* **Language:** **Kotlin** (100% Kotlin, Coroutines + `StateFlow`)
* **UI Framework:** **Jetpack Compose** + **Material 3** (Zero XML view layouts; XML only for `AndroidManifest.xml` and resource themes)
* **Build System:** Gradle Kotlin DSL (`build.gradle.kts`) + Version Catalog (`gradle/libs.versions.toml`)
* **SDK Targets:**
  * `minSdk = 26` (Android 8.0 Oreo — covers ~99% of active Indonesian Android devices while providing native `java.time`, `VibrationEffect`, and Notification Channels)
  * `compileSdk = 36` (Android 16)
  * `targetSdk = 36` (Google Play compliant)
* **Architecture Pattern:** Clean MVVM with Unidirectional Data Flow (UDF):  
  `Compose UI` $\rightarrow$ `ViewModel (StateFlow)` $\rightarrow$ `Domain UseCases (Pathfinder / Fare / Geofence / Traffic)` $\rightarrow$ `Data Repositories (Room DB + Local GeoJSON + Ktor/OkHttp + DataStore)`

### 1.2 Live Production Infrastructure Endpoints (Already Provisioned)
Wire these exact production endpoints into `BuildConfig` / `RouteInConfig.kt`:

| Service | Production URL | Purpose |
|---|---|---|
| **Online Vector Basemap** | `https://tiles.openfreemap.org/planet` | Zero-cost, unlimited OpenStreetMap vector tiles (OpenMapTiles schema) |
| **Online Map Fonts (Glyphs)** | `https://tiles.openfreemap.org/fonts/{fontstack}/{range}.pbf` | Vector label fonts for OpenFreeMap style |
| **Offline Map Pack (Jabodetabek)** | `https://github.com/ArcadiaDelta/routein-maps/releases/download/v1.0/routein_jabodetabek.pmtiles` | Protomaps v4 `.pmtiles` offline archive downloaded via Settings into `filesDir/maps/` |
| **Traffic Proxy Base URL** | `https://routein-traffic-proxy.arcadiadelta.workers.dev` | Cloudflare Worker hiding TomTom API key + 3-minute edge & memory cache |
| **Traffic Vector Tiles (50k/day)** | `https://routein-traffic-proxy.arcadiadelta.workers.dev/tile/{z}/{x}/{y}.pbf` | TomTom v4 relative traffic flow vector tiles for Traffic Density Route Mode |
| **Traffic Point Flow (2.5k/day)** | `https://routein-traffic-proxy.arcadiadelta.workers.dev/flow?point={lat},{lon}` | TomTom v4 road speed check (110m grid-snapped) for access-road jam bypass |
| **Street Access Routing** | `https://router.project-osrm.org/route/v1/{profile}/{lon1},{lat1};{lon2},{lat2}?overview=full&geometries=geojson` | Real street-aligned first-mile & last-mile access polylines |
| **Place Search (Tier 2)** | `https://photon.komoot.io/api/?q={query}&lat=-6.2088&lon=106.8456&limit=8` | Free client-side geocoding for random malls, warungs, offices, and addresses |
| **Place Search Fallback (Tier 3)** | `https://nominatim.openstreetmap.org/search?format=json&countrycodes=id&q={query}` | Submit-only fallback when Photon returns HTTP 429 |
| **Rain Auto-Detection** | `https://api.open-meteo.com/v1/forecast?latitude={lat}&longitude={lon}&current=precipitation,rain` | Cardless weather check for automatic Mode Hujan activation |

### 1.3 Mandatory Core Dependencies
* **Map Engine (CRITICAL):** `org.maplibre.gl:android-sdk-opengl` (**version `11.7.0+`** — required for native `pmtiles://` protocol support!).
  * *Why `-opengl` instead of default Vulkan?* Budget MediaTek and Unisoc Android devices common among Indonesian commuters suffer black canvases or driver crashes on Vulkan. **Strictly use the OpenGL artifact.**
* **Persistence:** `androidx.room:room-runtime`, `androidx.room:room-ktx`, `androidx.room:room-compiler` (via KSP), and `androidx.datastore:datastore-preferences`.
* **Networking & Serialization:** `com.squareup.okhttp3:okhttp` (also used for streaming `.pmtiles` downloads with automatic GitHub HTTP 302 redirect handling), `io.ktor:ktor-client-okhttp` (or `Retrofit 2`), `org.jetbrains.kotlinx:kotlinx-serialization-json`.
* **Location & Background Work:** `com.google.android.gms:play-services-location` (`FusedLocationProviderClient`), `androidx.work:work-runtime-ktx` (optional background map download persistence).
* **DI & Navigation:** `com.google.dagger:hilt-android`, `androidx.hilt:hilt-navigation-compose`, `androidx.navigation:navigation-compose`, `androidx.compose.material:material-icons-extended`.

### 1.4 Recommended Kotlin Package Structure
Do **not** dump logic into `MainActivity.kt`. Organize the app cleanly:

```text
com.routein.app/
├── RouteInApplication.kt
├── MainActivity.kt
├── config/
│   └── RouteInConfig.kt                 // Production URLs, bounding boxes, opacity constants
├── data/
│   ├── local/
│   │   ├── RouteInDatabase.kt           // Pre-populated Room DB (createFromAsset)
│   │   ├── dao/                         // RouteDao, StopDao, ScheduleDao, GraphDao
│   │   ├── entity/                      // Room @Entity classes
│   │   └── PreferencesRepository.kt     // DataStore for Settings, Alarm, Offline Map metadata
│   ├── remote/
│   │   ├── TrafficProxyApi.kt           // Cloudflare Worker /flow & /health client + 2-min RAM cache
│   │   ├── GeocodingApi.kt              // 3-Tier Local -> Photon -> Nominatim failover
│   │   ├── OsrmRoutingApi.kt            // First/last-mile street snapping
│   │   └── WeatherApi.kt                // Open-Meteo rain precipitation check
│   └── offline/
│       └── OfflineMapManager.kt         // Streaming OkHttp .pmtiles downloader, progress, atomic rename, delete
├── domain/
│   ├── model/                           // Clean immutable domain models
│   ├── pathfinder/
│   │   ├── MultiModalDijkstraEngine.kt  // 4-category Dijkstra + deduplication + Rain/Night/Jam weights
│   │   ├── FareCalculator.kt            // KRL distance, TJ peak/off-peak, Mikrotrans Rp0, JakLingko Rp10k cap
│   │   ├── AccessJamBypassUseCase.kt    // K=3 nearest stops + OSRM + TomTom /flow bypass
│   │   └── PeakHourTrafficEstimator.kt  // Graceful HTTP 429 & offline traffic speed estimator
│   └── geometry/
│       └── PolylineSlicer.kt            // Exact vertex-index partial-line slicing (forward & swapped)
├── map/
│   ├── MapStyleManager.kt               // Switches Online (OpenFreeMap) <-> Offline (Protomaps PMTiles) styles
│   ├── MapLayerBinder.kt                // Binds GeoJSON sources, parallel lineOffset, below-label sandwiching
│   └── VehicleTelemetryInterpolator.kt  // Schedule-based real-time vehicle pin animation
├── service/
│   ├── SleepAlarmForegroundService.kt   // 5s high-accuracy GPS + DND/Silent override wake alarm
│   ├── SmartModeMonitor.kt              // Auto-detects Rain, Night/AMARI, and Offline Dead-Zone
│   └── NfcCardReader.kt                 // NfcAdapter IsoDep (e-Money/Flazz/TapCash/Brizzi) & NfcF (KMT)
└── ui/
    ├── theme/                           // Color.kt, Type.kt, Theme.kt
    ├── state/                           // RouteInUiState.kt & MainViewModel.kt
    ├── navigation/                      // RouteInNavHost.kt & BottomNavBar.kt
    ├── explore/                         // ExploreMapScreen, SmartModesDock, CommuterNetworkPanel, Sheets
    ├── routeview/                       // ActiveRouteOverlay, TopOriginDestCard, TrafficSwitchDock, SlideableRouteCard
    ├── pathfinder/                      // PathfinderScreen, RouteRecommendationCard, WagonPositionGrid
    ├── alarm/                           // SleepAlarmScreen, WakeAlarmOverlayActivity
    ├── settings/                        // SettingsScreen (Layers, Ribbon Spacing, Offline Map Downloader)
    └── dedicated/                       // SearchScreen, TrainScheduleScreen, NfcBalanceScreen
```

### 1.5 Strict Scope Guardrails (DO NOT BUILD)
* **NO Paid / Card-Required APIs:** Never add Google Maps SDK, Google Places, or Google Routes.
* **NO User Accounts, Login Walls, or Mandatory TomTom Login:** Commuters must open RouteIn and use every feature instantly with zero sign-up.
* **NO In-App Top-Ups or Payments:** NFC is strictly **read-only** card balance checking.
* **Primary Geographic Focus:** All bundled transit data, offline `.pmtiles` map downloads, and routing graphs focus on **Jabodetabek (DKI Jakarta, Jawa Barat, Banten)** right now, while keeping the region architecture cleanly extensible for **Yogya–Solo** later.

---

## 2. Complete Transit Network Data Pipeline & Road/Rail Alignment

> **WHY THIS PIPELINE EXISTS:**  
> Straight station-to-station coordinates cut across buildings and rivers, and parsing raw 40+ MB GTFS CSVs on a budget Android phone causes severe lag. Before shipping or compiling the APK, generate the complete Jabodetabek transit dataset **once** using an offline Python build script (`scripts/build_transit_assets.py`) that extracts real curved road/rail geometry and compiles tiny, ultra-fast local assets into `app/src/main/assets/transit/`.

### 2.1 Complete Jabodetabek Network Coverage (Target Scope)
The pipeline MUST ingest and classify every route dynamically into RouteIn's 3 `TransportGroup` buckets:

1. **`TRAIN` (Rail — Exact Timetables):**
   * **KRL Commuter Line Jabodetabek:** Lin Bogor (`B`), Lin Cikarang (`C`), Lin Rangkasbitung (`R`), Lin Tangerang (`T`), Lin Tanjung Priok (`TP`).
   * **MRT Jakarta:** North–South Line (`M`, Lebak Bulus Grab $\leftrightarrow$ Bundaran HI Bank DKI).
   * **LRT Jabodebek:** Cibubur Line (`LRT-CB`) & Bekasi Line (`LRT-BK`).
   * **LRT Jakarta:** Pegangsaan Dua $\leftrightarrow$ Velodrome (and Velodrome $\rightarrow$ Manggarai extension when active in OSM/GTFS).
   * *(Extensible: KA Bandara Soekarno-Hatta & KRL Yogya–Solo).*
2. **`BUS` (BRT & Non-BRT — Headway / Frequency Intervals):**
   * **Transjakarta BRT:** All 14 main corridors (`1` through `14`), cross-corridors (`1A`, `2A`, `3F`, `4D`, `5C`, `6A`, `6B`, `7F`, `9A`, `9C`, `13B`, `13C`, `13D`, `13E`, etc.), and 24-hour **AMARI** night corridors (`M1` – `M14`).
   * **Metrotrans, Minitrans & Non-BRT Feeders:** All active feeder routes (e.g., `1N`, `1P`, `4C`, `6H`, `D11`, `D21`, `S11`, `S21`, `S22`, `B11`, `T11`, etc.).
3. **`VAN` (JakLingko Microbus Feeders — Headway / Frequency Intervals):**
   * **Mikrotrans:** All active `JAK` routes (`JAK.01` through `JAK.120+`).

### 2.2 Authoritative Zero-Cost Data Sources (100% Aligned with OpenFreeMap/Protomaps)
Because both **OpenFreeMap** and **Protomaps `.pmtiles`** render streets and railway tracks directly from **OpenStreetMap (OSM)** WGS84 `[longitude, latitude]` coordinates, sourcing transit geometries from official GTFS + OSM guarantees razor-sharp visual alignment on the base map:

1. **Transjakarta Complete Network (BRT, Metrotrans, Minitrans, AMARI, Mikrotrans):**
   * Pull the official static **Transjakarta GTFS zip** (`https://gtfs.transjakarta.co.id/` or Mobility Database / verified community GTFS mirror).
   * Extract:
     * `routes.txt` $\rightarrow$ `route_id`, `route_short_name`, `route_long_name`, `route_color`, `route_desc` (classify `JAK*` as `VAN`; all other TJ corridors/feeders as `BUS`).
     * `shapes.txt` $\rightarrow$ exact road-hugging GPS curve points (`shape_pt_lon`, `shape_pt_lat`, ordered by `shape_pt_sequence`).
     * `stops.txt` $\rightarrow$ every halte coordinate, name, and parent hub station.
     * `trips.txt`, `stop_times.txt`, `frequencies.txt` $\rightarrow$ ordered stop sequence per route and operating hours / headway intervals.
2. **All Rail Lines (KRL, MRT, LRT Jabodebek, LRT Jakarta) + Missing Feeders:**
   * Query **OpenStreetMap Overpass API** (`https://overpass-api.de/api/interpreter`) inside Jabodetabek bounding box `(-6.68, 106.10, -6.04, 107.25)`:
     ```overpassql
     [out:json][timeout:120];
     (
       relation["type"="route"]["route"~"^(train|subway|light_rail)$"](-6.68,106.10,-6.04,107.25);
     );
     out body;
     >;
     out skel qt;
     ```
   * Rail schedules (`GAPEKA` KRL departures, MRT 5m/10m exact station tables, LRT Jabodebek exact station tables) are compiled from published operator timetables / static GTFS into the `train_schedules` SQLite table.

### 2.3 One-Time Python Pre-Processing Pipeline (`scripts/build_transit_assets.py`)
The Agentic AI MUST generate `scripts/build_transit_assets.py` (using `shapely`, `requests`, `sqlite3`, `json`, `csv`) performing these exact 6 steps:

1. **Topological Way Stitching (for OSM Relations):** Sort unordered OSM member ways end-to-end into a single continuous `LineString` from `startTerminus` to `endTerminus` (preventing jagged cross-map jump lines!).
2. **Curve-Preserving Simplification:** Apply Douglas-Peucker simplification with tolerance $\epsilon = 0.00003^\circ$ ($\approx 3.3\text{ meters}$). This preserves every highway ramp, roundabout, and rail bend while compressing 40+ MB of raw shapes down to **~2–4 MB total**.
3. **Shared-Road Sub-Segment Splitting & Automatic Parallel Offset Assignment:**
   * Discretize or snap overlapping corridor polylines onto shared road edge hashes (e.g., `round(lat, 4), round(lon, 4)` edge pairs).
   * Whenever $N \ge 2$ routes share a consecutive road stretch longer than $250\text{ m}$:
     * Split each route into **solo sub-segments** (`offset_index = 0.0`, dead-center on the road) and **shared sub-segments** with centered symmetric offsets:
       $$\text{offset\_index}(k, N) = k - \frac{N - 1}{2}, \quad k \in \{0, 1, \dots, N-1\}$$
       *(e.g., for $N = 4$ routes on Jl. Sudirman, offsets are `-1.5, -0.5, +0.5, +1.5`).*
     * Emit a **Shared Corridor Shield** point feature at the midpoint of every shared corridor cluster containing `title` (road/corridor name) and `route_ids[]`.
4. **Stop-to-Polyline Vertex Snapping:** Snap every station and halte coordinate to its closest point on each serving route's full `LineString`, storing `vertex_index` so Kotlin can perform exact $O(1)$ partial-line slicing in Route View Mode.
5. **Multi-Modal Routing Graph & Transfer Generation:**
   * Generate directed transit edges $(u \rightarrow v)$ between consecutive stops on every route with realistic segment duration $t_e$ and distance $d_e$.
   * Generate bidirectional **Walking Transfer Edges** between any two stops (especially Train $\leftrightarrow$ Bus $\leftrightarrow$ Van) whose Haversine distance is $\le 400\text{ m}$, flagging known covered skybridges (`is_covered_skybridge = 1` for Dukuh Atas, CSW/ASEAN, Bundaran HI, Lebak Bulus, Cawang/Cikoko, Manggarai, etc.).
   * Attach static **Wagon Position Guide** metadata (`best_cars`, `women_cars`, `tip_text`) to major KRL/MRT/LRT interchange stations.
6. **Compiled Asset Outputs (`app/src/main/assets/transit/`):**
   * `transit_routes.geojson` — Complete simplified curved geometries (both split display features with `offset_index` and full route metadata).
   * `transit_stops.geojson` — Complete snapped stations & bus stops.
   * `shared_corridors.geojson` — Auto-generated Shared Road Corridor Shield anchor points.
   * `routein_transit.db` — Pre-populated Room SQLite database loaded via `Room.databaseBuilder(...).createFromAsset("transit/routein_transit.db")`.

---

## 3. MapLibre Native Dual-Style Engine (Online OpenFreeMap + Offline PMTiles)

### 3.1 Critical Schema Compatibility Rule (Two Synchronized Style JSONs)
**CRITICAL PITFALL TO PREVENT:**  
**OpenFreeMap** uses the **OpenMapTiles** vector layer schema (`transportation`, `building`, `poi`, `transportation_name`, `place`), whereas **Protomaps `.pmtiles`** uses the **Protomaps v4** vector layer schema (`roads`, `buildings`, `pois`, `places`, `earth`, `water`, `landuse`). Simply swapping the source URL inside one style JSON will cause **Offline Mode to render a blank screen!**

Therefore, bundle **TWO identically colored Google-Maps-Dark style files** in `app/src/main/assets/styles/`:

1. **`style_online_openfreemap.json` (Default Online Map):**
   * Vector Source: `"openmaptiles": { "type": "vector", "url": "https://tiles.openfreemap.org/planet" }`
   * Glyphs: `"https://tiles.openfreemap.org/fonts/{fontstack}/{range}.pbf"`
   * Label anchor layer for sandwiching: `"road-labels"`
2. **`style_offline_protomaps.json` (Offline Mode Map):**
   * Loaded dynamically as a string template where `__PMTILES_URI__` is replaced at runtime with `"pmtiles://file://${offlineFile.absolutePath}"` (MapLibre Native 11.7.0+ reads `pmtiles://file://` directly with zero local HTTP proxy!).
   * Vector Source: `"protomaps": { "type": "vector", "url": "__PMTILES_URI__" }`
   * Maps Protomaps v4 source-layers (`earth`, `water`, `landuse`, `buildings`, `roads`, `pois`, `places`) to the **exact same Google-Maps-Dark hex tokens** as the online style:
     * Canvas/Earth: `#1D2633` | Water: `#132238` | Parks/Landuse: `#1F3632` | Buildings (`minzoom: 13`): `#243144`
     * Roads: Minor `#2A374B`, Secondary `#32425A`, Primary `#3B4E6A`, Highway/Motorway `#496182`
     * Labels: Road `#94A3B8`, POI (`minzoom: 14.5`) `#93C5FD`, Cities `#E2E8F0` with `#0F172A` halo.
   * Label anchor layer for sandwiching: `"roads-labels"`

### 3.2 Style Switching & Layer Re-Attachment (`MapStyleManager.kt`)
Whenever the user toggles **Offline Mode** ON (and `routein_jabodetabek.pmtiles` exists on disk) or switches back to Online:
1. Call `mapLibreMap.setStyle(Style.Builder().fromJson(styleJson)) { style -> ... }`.
2. Inside the `onStyleLoaded` callback, immediately invoke `mapLayerBinder.attachAllTransitLayers(style, anchorLabelLayerId)` so transit corridors, active route slices, dimmed alternatives, geofence rings, and markers reappear seamlessly without losing camera position or UI state.
3. If the user toggles **Offline Mode** ON *before* downloading `routein_jabodetabek.pmtiles`:
   * Keep the map gracefully functional (using MapLibre's ambient tile cache + local GeoJSON transit lines on dark `#1D2633` canvas), switch Search, Pathfinder, and Train Schedules 100% to local Room DB, and display a 1-tap **"Download Offline Map"** action inside the amber Offline Banner that jumps directly to **Settings**.

### 3.3 Google-Maps-Style Layer Sandwiching & Road/Rail Alignment (`MapLayerBinder.kt`)
* **Sandwich Transit Lines Below Map Labels:** Insert all transit `LineLayer`s using `style.addLayerBelow(layer, anchorLabelLayerId)` (below street names, suburb names, and POI labels) so routes hug the actual road asphalt and railway tracks underneath while every street name remains crisp and readable on top.
* **100% Solid Lines with Dark Casings (NO Dashed/Dotted Lines):**
  * `transit-casing`: `#0B1120`, `lineWidth = width + 2.4f`, `lineOffset = product(get("offset_index"), literal(parallelRibbonSpacingDp))`, `lineCap = round`, `lineJoin = round`.
  * `transit-fill`: `lineColor = get("color")`, `lineWidth = width`, `lineOffset = product(get("offset_index"), literal(parallelRibbonSpacingDp))`.
* **Province Camera Bounds Lock:**
  * Default **Jabodetabek:** `LatLngBounds.from(-6.04, 107.25, -6.68, 106.10)`, `minZoom = 9.5`, `maxZoom = 17.5`.
  * **Yogya–Solo (Online Extensible):** `LatLngBounds.from(-7.50, 110.95, -7.95, 110.15)`.

### 3.4 Exact Partial-Line Slicing for Active Route View (`PolylineSlicer.kt`)
When displaying a selected route on the map:
1. Look up each transit leg's full curved GeoJSON coordinate array `routeCoords: List<GeoPoint>`.
2. Find vertex index $i_{\text{start}}$ closest to `leg.boardStop.coords` and vertex index $i_{\text{end}}$ closest to `leg.alightStop.coords`.
3. Slice cleanly in either direction:
   * If $i_{\text{start}} \le i_{\text{end}}$: take `routeCoords.subList(iStart, iEnd + 1)`.
   * If $i_{\text{start}} > i_{\text{end}}$ (e.g., reverse direction or after tapping `⇅` Swap): take `routeCoords.subList(iEnd, iStart + 1).reversed()`.
4. Feed the sliced curved polylines into `active-route-src` (`lineWidth = 6.0f`, dark casing `10.0f`, `opacity = 1.0f`) while dimming the entire base `transit-network` layer to `0.34f` (Normal Mode) or `0.26f` (Traffic Mode).

### 3.5 Zoom-Level Decluttering Matrix

| Map Zoom Level ($z$) | Base Transit Lines | Shared Corridor Shields | Stations & Bus Stops | Non-Commuter POIs | Live Vehicle Pins |
|---|---|---|---|---|---|
| $z \le 11.2$ | Visible (Solid Parallel) | Hidden | Hidden (unless isolated) | Hidden | Hidden (unless isolated) |
| $11.2 < z < 13.0$ | Visible | Visible | Compact Dots (`16.dp`) | Hidden | Hidden (unless isolated) |
| $13.0 \le z < 14.0$ | Visible | Visible | Compact Dots (`16.dp`) | Hidden | Visible |
| $z \ge 14.0$ | Visible | Visible | Auto-Fit Full Pills | Visible (Vector + Pins) | Visible |

*All text pills MUST wrap their content width (`wrapContentWidth()`, `maxLines = 1`) with clean padding so place or vehicle names **never** overflow outside their pill bar.*

---

## 4. Design System & Official Visual Tokens

### 4.1 Material 3 Dark Surface Palette (`Color.kt`)

| Token | Hex | Usage |
|---|---|---|
| `BgCanvas` | `#0D1321` | Full-screen backgrounds (Pathfinder, Search, Schedule, NFC, Alarm, Settings) |
| `BgBar` | `#0B1120` | Bottom Navigation Bar, input wells, inner tip containers |
| `SurfaceSheet` | `#0F172A` | **Solid opaque** bottom sheets (`Commuter Network`, `Slideable Route Card`, `Detail Sheets`) |
| `SurfaceCard` | `#162032` | Floating search pill, region pills, cards, GPS FAB, route cards |
| `SurfaceCardSelected` | `#1A263B` | Selected route card in Pathfinder |
| `SurfaceChip` | `#1E293B` | Solid `Train` / `Bus` / `Van` toggle cards, `Train Schedule` pill |
| `BorderSubtle` | `#1E293B` | Default card border (`1.dp`) |
| `BorderStrong` | `#334155` | Elevated floating widgets & dividers |
| `AccentPrimary` | `#38BDF8` | Active tab, links, Skybridge badges, Smooth Traffic |
| `AccentSuccess` | `#10B981` | Active Sleep Alarm, Safe NFC balance, Best boarding wagons, Van group |
| `AccentWarning` | `#F59E0B` | Offline banner, Fare highlight, DND notice |
| `AccentDanger` | `#EF4444` | Severe traffic jam, Low NFC balance alert, Reset button, Active Alarm modal |
| `TextPrimary` | `#F8FAFC` | Headings, station & corridor titles |
| `TextSecondary` | `#94A3B8` | Subtitles, frequencies, secondary metadata |

### 4.2 Official Indonesian Transit Line Hex Standards (Fallback / Reference Table)
Every route's primary color comes dynamically from `transit_routes.geojson` / `routes.txt`, normalized to official Indonesian operator hex codes:
* **KRL:** Bogor `#EC2329`, Cikarang `#26BAED`, Rangkasbitung `#99CA3E`, Tangerang `#C25F28`, Tanjung Priok `#EF509A`
* **MRT Jakarta:** North–South `#0072BC`
* **LRT Jabodebek:** Cibubur `#E11D48`, Bekasi `#10B981` | **LRT Jakarta:** `#F59E0B`
* **Transjakarta BRT Corridors 1–14:** K1 `#D02127`, K2 `#294A99`, K3 `#F9B916`, K4 `#5E2D89`, K5 `#B75A26`, K6 `#2CA74A`, K7 `#DF1F5C`, K8 `#C82A82`, K9 `#43A09A`, K10 `#632523`, K11 `#244C8C`, K12 `#74B959`, K13 `#783378`, K14 `#EE7623`
* **Metrotrans:** `#E77721` | **Minitrans / Non-BRT:** `#38BDF8` | **Mikrotrans (Van):** `#10B981`

### 4.3 Traffic Density Colors & Dimming Opacity Standards
* **Traffic Density Mode Colors:**
  * Smooth Flow ($\text{speed} \ge 30\text{ km/h}$ or dedicated rail): `#38BDF8` (Sky Blue)
  * Minor Traffic Jam ($15 \le \text{speed} < 30\text{ km/h}$): `#F97316` (Orange)
  * Severe Traffic Jam ($\text{speed} < 15\text{ km/h}$): `#EF4444` (Red)
* **Readability-Preserving Dimmed Opacities (Never Invisible!):**
  * Active/Focused Line: `1.0f`
  * Dimmed Background Lines (Explore Isolate Mode): `0.36f`
  * Dimmed Background Lines (Route View Normal Mode): `0.34f`
  * Dimmed Background Lines (Route View Traffic Mode): `0.26f`
  * Dimmed Unselected Markers: `0.42f`
  * Dimmed Unselected Live Vehicles: `0.34f` (Normal) / `0.30f` (Traffic)

---

## 5. Master UI State Contract (`RouteInUiState.kt`)

```kotlin
enum class MainTab { EXPLORE, PATHFINDER, SLEEP_ALARM, SETTINGS }
enum class DedicatedScreen { SEARCH, NFC, SCHEDULE }
enum class ProvinceRegion { JABODETABEK, YOGYA_SOLO }
enum class TransportGroup { TRAIN, BUS, VAN }
enum class PlaceType { TRAIN_STATION, BUS_STOP, RANDOM_POI }
enum class SearchCategory { ALL, TRAIN_LINE, BUS_CORRIDOR, TRAIN_STATION, BUS_STOP, POI }
enum class TrainOperator { ALL, KRL, MRT, LRT }
enum class AlarmMode { SOUND_ONLY, VIBRATE_ONLY, BOTH }

sealed class OfflineMapStatus {
    data object NotDownloaded : OfflineMapStatus()
    data class Downloading(val progress: Float, val downloadedMb: Float, val totalMb: Float) : OfflineMapStatus()
    data class Downloaded(val sizeMb: Float, val updatedAtLabel: String) : OfflineMapStatus()
    data class Error(val message: String) : OfflineMapStatus()
}

data class SmartModesState(
    val rainEnabled: Boolean = false,
    val rainAutoDetected: Boolean = false,
    val nightAmariEnabled: Boolean = false,
    val nightAutoDetected: Boolean = false,
    val offlineModeEnabled: Boolean = false,
    val offlineAutoDetected: Boolean = false
)

data class RouteViewState(
    val isActive: Boolean = false,
    val isTrafficDensityMode: Boolean = false, // false = Normal TJ Mode, true = Traffic Density Mode
    val isUsingPeakHourFallback: Boolean = false, // true if TomTom proxy returns HTTP 429 or offline
    val origin: RouteEndpoint,
    val destination: RouteEndpoint,
    val recommendedRoutes: List<RecommendedRoute> = emptyList(),
    val selectedRouteId: String? = null,
    val accessJamWarning: String? = null
)

data class SleepAlarmState(
    val isEnabled: Boolean = false,
    val targetPlaceId: String = "st_manggarai",
    val targetName: String = "Stasiun Manggarai",
    val targetLatLng: GeoPoint = GeoPoint(-6.2099, 106.8502),
    val radiusMeters: Int = 750, // 250..2000 step 50
    val mode: AlarmMode = AlarmMode.BOTH,
    val customVolumePercent: Int = 90, // 10..100
    val customRingtoneUri: String? = null,
    val dndPermissionGranted: Boolean = false,
    val isRinging: Boolean = false
)

data class RouteInUiState(
    val activeTab: MainTab = MainTab.EXPLORE,
    val activeDedicatedScreen: DedicatedScreen? = null,
    val provinceRegion: ProvinceRegion = ProvinceRegion.JABODETABEK,
    val visibleGroups: Set<TransportGroup> = setOf(TransportGroup.TRAIN, TransportGroup.BUS, TransportGroup.VAN),
    val showPois: Boolean = true,
    val parallelRibbonSpacingDp: Float = 4.5f, // 0f..8f
    val offlineMapStatus: OfflineMapStatus = OfflineMapStatus.NotDownloaded,
    val focusedRoute: TransitRouteSummary? = null,
    val activePlaceDetail: MapPlace? = null,
    val activeCorridorBundle: CorridorBundle? = null,
    val smartModes: SmartModesState = SmartModesState(),
    val routeView: RouteViewState = RouteViewState(...),
    val nfcCardBalanceIdr: Int? = null,
    val nfcCardName: String? = null,
    val sleepAlarm: SleepAlarmState = SleepAlarmState()
)
```

---

## 6. Detailed Screen-by-Screen UI Specifications

### 6.1 Bottom Navigation Bar (Always Persistent on Main Tabs)
* Solid `#0B1120`, height `64.dp`, `1.dp` top divider `#1E293B`.
* 4 items: **`Explore`**, **`Pathfinder`**, **`Sleep Alarm`** (with small emerald active indicator dot when `sleepAlarm.isEnabled`), **`Settings`**.

### 6.2 Screen 1A: Explore Map Mode (`EXPLORE`, `routeView.isActive == false`)
* **Offline Top Banner (Conditional):** When `smartModes.offlineModeEnabled == true`, render a slim amber banner below the status bar:
  * If `offlineMapStatus is Downloaded`: `"Offline Mode: Local Jabodetabek map & Room DB active"` + `"Schedule"` chip.
  * If `offlineMapStatus !is Downloaded`: `"Offline Cache: Room DB active • Map pack not downloaded"` + `"Download"` chip (navigates to `SETTINGS`).
* **Top Floating Controls (`padding = 10.dp`):**
  1. **Search Pill Bar (`#162032`, pill shape):** Left sky-blue search icon + `"Search lines, stations, bus stops, places..."` (tapping opens `SCREEN_SEARCH`); conditional red `"Reset"` button when `focusedRoute != null`; right indigo-bordered **NFC Card Pill** (`[💳 14.5k]` or `[💳 NFC]`, opens `SCREEN_NFC`).
  2. **Province Region Row:** **`Jabodetabek`** (active default) and **`Yogya–Solo`**. **NO global Traffic toggle button here.**
  3. **Conditional Isolate Highlight Bar (Shown ONLY when `focusedRoute != null`):**
     * Solid `#121C2E` rounded card (`16.dp`), `#38BDF8` border.
     * Displays strictly commuter-relevant data (**NO hex color strings, NO opacity debug text**):
       * Official line color dot (`14.dp`)
       * Line/Corridor Name (e.g., `Transjakarta Koridor 13`)
       * `{SubType} • {StartTerminus} ↔ {EndTerminus}` (e.g., `Transjakarta BRT • CBD Ciledug ↔ Tegal Mampang`)
       * `{OperatingHours} • {FareLabel}` in `#34D399` (e.g., `24 Hours (AMARI M13) • Rp 3.500`)
       * Right `"Show All"` pill button.
* **Right-Side Floating `Smart Modes` Switch Dock:**
  * Compact `100.dp`-wide `#111927` card tucked tightly to right edge (`end = 6.dp`).
  * **Dynamic Anti-Overlap Positioning:** Animates smoothly via `animateDpAsState` from `top = 92.dp` (default) down to `top = 174.dp` whenever the Isolate Highlight Bar is visible so they **never overlap**.
  * Header `"SMART MODES"` + 3 interactive sliding switches: `🌧️ Rain`, `🌙 Night`, `📵 Offline`.
* **Bottom-Right GPS Locator FAB:**
  * `44.dp` circular `#162032` button (`end = 12.dp`, `bottom = 148.dp`) that centers the camera on the user's live GPS location. **NO zoom-level text pill.**
* **Bottom Solid `Commuter Network` Panel:**
  * **Solid opaque `#0F172A`** rounded top (`24.dp`), **NO top drag-handle strip**.
  * Header row: `"Commuter Network"` + subtitle `"Toggle active transit layers on the map"`, paired with **`📅 Train Schedule`** pill button (opens `SCREEN_SCHEDULE`).
  * 3 equal-width solid toggle cards (`#1E293B`, `2.dp` active colored border, `0.40f` alpha when OFF):
    1. **`🚆 Train`** (Rose `#F43F5E`) — `KRL • MRT • LRT`
    2. **`🚌 Bus`** (Sky `#0EA5E9`) — `TJ • Metro • Mini`
    3. **`🚐 Van`** (Emerald `#10B981`) — `Mikrotrans`

### 6.3 Screen 1B: Active Route Map View (`EXPLORE`, `routeView.isActive == true`)
Opened automatically when tapping any recommended route in **Pathfinder**.
* **Top Re-Searchable Origin/Destination Card (Replaces Search & Region Bar):**
  * Left: Back button (`←`) exits Active Route View to Explore Mode.
  * Center: Origin row (Blue dot) & Destination row (Red dot) — tapping either row opens `PATHFINDER` to edit/re-search.
  * Right: **`⇅` Swap Button** — swaps `origin` and `destination` **in-place without leaving the map**, recalculates/reverses the route, flips `START` $\leftrightarrow$ `END` pills, updates pins, and syncs Pathfinder.
* **Right-Side `Route Display` Traffic Switch (Replaces `Smart Modes` Dock):**
  * Positioned at `top = 102.dp`, `end = 6.dp` (`112.dp` wide).
  * Single tactile switch: **`Traffic Density`** (`#F59E0B` when ON). Expands 3-color legend (`Smooth #38BDF8`, `Minor Jam #F97316`, `Severe Jam #EF4444`) when ON.
  * If `isUsingPeakHourFallback == true`, show a subtle tiny note `"Peak-hour estimate"` under the legend.
* **Hybrid Map Rendering Rules:**
  * **Both Modes:**
    * Draw **OSRM street-aligned First-Mile & Last-Mile Access Paths** connecting random Start/End pins to the optimal boarding/alighting stop.
    * Draw **Dimmed Alternative Recommended Routes** (`#64748B`, `0.65f` alpha) with floating duration/fare bubbles. **CRITICAL:** Query taps against a wide `26.dp` touch hit-box along the **entire length** of every alternative route polyline (`mapLibreMap.queryRenderedFeatures(touchRect, "alt-routes-hit")`) so touching *any part* of an alternative route switches `selectedRouteId` immediately and keeps Pathfinder synced.
    * Highlight **ALL Intermediate Stations/Bus Stops** along the active route as white/blue dots (`12.dp` visual, `26.dp` touch hit-box) — **every stop dot is clickable** and opens `SheetPlaceDetail`.
    * **ALWAYS Lock High-Contrast White Full Labels** (TJ-style `#FFFFFF` pills with `#0F172A` text, line badge dot, and `START`/`TRANSIT`/`END` tag) on boarding, transfer, and alighting stops — **every pill is clickable** and opens `SheetPlaceDetail`.
    * Draw Start Pin (`📍 {OriginName}`) and End Pin (`🏁 {DestName}`).
  * **Normal Mode (`isTrafficDensityMode == false` — TJ:Transjakarta Style):**
    * Dim all unused lines, unused portions of used lines, and vehicles on unused lines to `0.34f`.
    * Highlight **only the exact sliced curved sub-segments** used by the active route in each line's official GTFS hex color, with white `#FFFFFF` first/last-mile access paths and `1.0f` live vehicles on used lines.
  * **Traffic Density Mode (`isTrafficDensityMode == true` — Google Maps Style):**
    * Dim base network to `0.26f`.
    * Render every granular segment of the selected route in **Blue (`#38BDF8`)**, **Orange (`#F97316`)**, or **Red (`#EF4444`)** using live traffic from the Cloudflare Worker proxy (dedicated rail legs always render Smooth Blue `#38BDF8`).
* **Bottom Slideable Route Card (Google Maps Style):**
  * Solid `#0F172A` sheet with a **functional swipe-up drag handle** (`> 35.dp` upward swipe or tap handle/`^ Steps & Wagons` opens `PATHFINDER`).
  * Displays category badges, duration, fare, crowd level, horizontal step badge chain, and traffic-bypass note.

### 6.4 Context-Sensitive Map Bottom Sheets
1. **Shared Road Corridor Sheet (`SheetSharedCorridor`):** Opens when tapping a multi-line corridor shield; lists every line sharing that road segment with official color badge, name, sub-type, and `"Isolate →"`.
2. **Place Detail Sheet (`SheetPlaceDetail`) — Strict 3-Variant Logic:**
   * **`TRAIN_STATION`:** Serving Lines chips + **`🕒 Train Schedule`** (opens `SCREEN_SCHEDULE` pre-filtered to this station) + **`🔔 Sleep Alarm`** + **Embedded Wagon Position Guide** (`G-1`..`G-12` grid + boarding tip).
   * **`BUS_STOP`:** Serving Lines chips + **`🧭 Route Here`** + **`🔔 Sleep Alarm`** + **Bus Frequency & Access Card** (covered skybridge status + headway intervals like `"Every ~4 min"`). **NEVER show a Train Schedule / Live Departures button on Bus Stops.**
   * **`RANDOM_POI`:** **`🧭 Route Here`** + **`🔔 Sleep Alarm`** ONLY. **NEVER show Serving Lines, Train Schedule, or Wagon Position Guide on random places.**

### 6.5 Screen 2: Smart Route Pathfinder (`PATHFINDER`)
* Origin & Destination pickers with in-place **`⇅` Swap Button**.
* **NO** manual `"Fare Calculation"` card switcher and **NO** `"Show Traffic Density"` checkbox.
* Dynamic Context Alerts Stack (Access Road Jam Bypass, Last Train/AMARI, Mode Hujan, Low NFC Balance `< Rp 5.000`).
* Deduplicated route recommendation cards (merged badges when categories share identical routes).
* **Active Route Sync:** Currently selected route card displays `#38BDF8` border and **`✓ Selected`** pill; tapping any card updates `selectedRouteId` and redirects to **Active Route Map View**.
* **Clean Embedded Wagon Guide:** Rail-leg cards include the visual wagon grid under full-width header **`🚃 Wagon Position — {StationName}`** (**NO** `"Embedded Guide"` label).

### 6.6 Screen 3: Standalone Commuter Sleep Alarm (`SLEEP_ALARM`)
* Master ON/OFF switch + Active Geofence summary card with **`View Ring`** map button.
* 5 dedicated controls: **Place of Trigger**, **Trigger Radius Slider (`250m–2000m`)**, **Alarm Mode (`Sound Only` | `Vibrate Only` | `Both`)**, **Custom Alarm Volume (`10%–100%`)**, and **Custom Ringtone Picker** (`RingtoneManager`).
* DND & Silent Override status card with 1-tap `ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS` prompt if permission is not yet granted.

### 6.7 Screen 4: General Settings (`SETTINGS`)
Production-clean layout ONLY (**NO** developer "Active Map Renderer" card):
* **Card 1 — Default Visible Categories:** 4 checkboxes (`🚆 Train Lines`, `🚌 Bus Corridors`, `🚐 Van Feeders`, `📍 Non-Commuter POIs`).
* **Card 2 — Shared Road Parallel Ribbon Spacing:** Slider `0.0 dp` to `8.0 dp` (default `4.5 dp`).
* **Card 3 — Offline Map Packs (`Download Offline Map` Feature):**
  * Header: **`🗺️ Offline Vector Maps`** + subtitle `"Browse Jabodetabek streets & buildings with zero internet (works with Offline Smart Mode)"`.
  * **Jabodetabek Offline Pack Card:**
    * Title: **`Jabodetabek (DKI, Jabar, Banten)`**
    * Source URL: `https://github.com/ArcadiaDelta/routein-maps/releases/download/v1.0/routein_jabodetabek.pmtiles`
    * **State 1 (`NotDownloaded`):** Shows `"Not downloaded • Uses OpenFreeMap online"` + primary **`⬇ Download Offline Map`** button.
    * **State 2 (`Downloading`):** Shows `LinearProgressIndicator(progress)`, live readout (`"Downloading... 42.3 / 86.5 MB (49%)"`), and **`Cancel`** button.
    * **State 3 (`Downloaded`):** Shows green emerald status badge **`✓ Ready Offline ({sizeMb} MB)`** + **`Re-download`** and **`Delete`** icon buttons (with confirmation dialog before deleting to free storage).
    * **State 4 (`Error`):** Shows concise error reason (e.g., `"Connection interrupted"` or `"Insufficient storage"`) + **`Retry`** button.
  * *(Optional muted note below: "Yogya–Solo region currently streams online via OpenFreeMap; offline pack extensible in future updates.")*

### 6.8 Dedicated Full Screens (`SEARCH`, `SCHEDULE`, `NFC`)
* **`SCREEN_SEARCH`:** Auto-focused search bar + Category filter chips (`All`, `🚆 Train Lines`, `🚌 Bus & Van Corridors`, `🚉 Train Stations`, `🚏 Bus Stops`, `📍 Places`). Results show clean `{SubType} • {Start} ↔ {End}` subtitles (**no hex codes**).
* **`SCREEN_SCHEDULE`:** Clean two-line header (`OFFLINE TIMETABLES` / `Train Schedule`) aligned with single-line non-wrapping `HH:mm WIB` clock pill; **Station Dropdown**; **Progressive 2-Level Operator/Line Filter**:
  * Level 1: `All Trains`, `🚆 KRL`, `🚇 MRT`, `🚝 LRT`.
  * Level 2 (on operator tap): replaces other operators with back chip (`‹ 🚆 KRL`), `All KRL`, and all lines belonging to that operator (loaded dynamically from Room DB). Use internal `2.dp` borders + `padding(vertical = 4.dp)` on the `LazyRow` to prevent top/bottom clipping.
  * Highlights **`LAST TRAIN`** departures in rose styling.
* **`SCREEN_NFC`:** Full opaque screen with visual commuter card (`JakLingko`, `e-Money`, `KMT`, `Flazz`, `TapCash`, `Brizzi`), large monospace balance, real-time gate validation banner against active route fare & **Rp 5.000 minimum balance**, and Jakarta transit gate rules reference.

---

## 7. Core Algorithms, Traffic Proxy Strategy & Smart Modes

### 7.1 Multi-Modal 4-Category Dijkstra Engine (`MultiModalDijkstraEngine.kt`)
Run 4 passes of Dijkstra on `Dispatchers.Default` ($< 15\text{ ms}$) over the Room-loaded Jabodetabek graph where every edge $e = (u, v)$ has base duration $t_e$ (min), traffic multiplier $\tau_e$, fare delta $\Delta\text{Fare}_{\text{IDR}}(e)$, transfer flag $\delta_{\text{transfer}} \in \{0, 1\}$, outdoor walking distance $d_{\text{walk}}$ (m), skybridge flag $c_e \in \{0, 1\}$, and peak crowd multiplier $\kappa_e(T_{\text{now}}) \in [1.0, 3.0]$:

1. **Fastest (Traffic-Aware):**
   $$W_{\text{fast}}(e) = t_e \cdot \tau_e + t_{\text{wait}}(e) + P_{\text{rain}}(e)$$
   where rail & dedicated BRT edges use $\tau_e = 1.0$, road/non-BRT edges scale $\tau_e \in [1.0, 3.0]$ from traffic flow speed, and wait time is $t_{\text{wait}} = T_{\text{nextTrain}} - T_{\text{now}}$ for Trains or $\frac{\text{headway}}{2}$ for Buses/Vans.
2. **Cheapest (JakLingko Integrated Fare):**
   $$W_{\text{cheap}}(e) = \Delta\text{Fare}_{\text{IDR}}(e) + 0.05 \cdot t_e$$
   * **Mikrotrans (Van):** $\text{Rp } 0$ (requires $\ge \text{Rp } 5.000$ card balance at tap-in).
   * **Transjakarta BRT / Metrotrans / Minitrans:** $\text{Rp } 3.500$ flat ($\text{Rp } 2.000$ during `05:00–07:00 WIB`).
   * **KRL Commuter Line:** $\text{Rp } 3.000$ for the first $25\text{ km}$, plus $\text{Rp } 1.000$ per additional $10\text{ km}$:
     $$\text{Fare}_{\text{KRL}}(D) = 3000 + 1000 \cdot \max\!\left(0, \left\lceil \frac{D - 25}{10} \right\rceil\right)$$
   * **JakLingko Tarif Integrasi Cap:** Cap combined multi-modal Transjakarta + MRT/LRT trips within 3 hours at $\text{Rp } 10.000$.
3. **Least-Transit:**
   $$W_{\text{transfer}}(e) = 10000 \cdot \delta_{\text{transfer}}(e) + t_e \cdot \tau_e$$
4. **Less-Crowded:**
   $$W_{\text{crowd}}(e) = t_e \cdot \kappa_e(T_{\text{now}}) + 5 \cdot \delta_{\text{transfer}}(e)$$

* **Mode Hujan Penalty:** When `smartModes.rainEnabled == true`:
  $$P_{\text{rain}}(e) = \begin{cases} 3.5 \cdot t_e & \text{if outdoor walk, } d_{\text{walk}} > 150\text{ m, and } c_e = 0 \\ 0 & \text{otherwise} \end{cases}$$
* **Last Train (`Kereta Terakhir`) & AMARI Rule:** Any Train edge where $T_{\text{arr}} > T_{\text{lastTrain}}(e)$ receives $W(e) = \infty$, automatically routing via 24/7 Transjakarta AMARI (`M1–M14`) corridors.
* **Route Deduplication:** Hash each route by its ordered sequence of `(routeId, boardStopId, alightStopId)` and merge identical routes into a single card carrying all winning category pills.

### 7.2 First-Mile & Last-Mile Access-Road Jam Bypass (`AccessJamBypassUseCase.kt`)
When `origin` or `destination` is a random non-station pin:
1. Locally select the $K = 3$ nearest transit stops within $2.5\text{ km}$ via Haversine distance ($R = 6371000\text{ m}$):
   $$d = 2R \arcsin\!\left(\sqrt{\sin^2\!\left(\frac{\Delta\phi}{2}\right) + \cos\phi_1 \cos\phi_2 \sin^2\!\left(\frac{\Delta\lambda}{2}\right)}\right)$$
2. Fetch real street curves from **OSRM** (`geometries=geojson&overview=full`).
3. Query live road speed via `https://routein-traffic-proxy.arcadiadelta.workers.dev/flow?point={midLat},{midLon}` (cached 2 minutes locally on-device + 3 minutes on Cloudflare Worker).
4. **Bypass Rule:** If the nearest stop $S_1$ has severe congestion ($\text{speed} < 10\text{ km/h}$) making $t_{\text{access}}(S_1) > t_{\text{access}}(S_2) + 3\text{ min}$, promote $S_2$ and emit `accessJamWarning`.

### 7.3 Traffic Quota Protection & Graceful `HTTP 429` Fallback
1. **Use the 50,000/day Vector Tile Bucket** (`/tile/{z}/{x}/{y}.pbf`) for map Traffic Density rendering; reserve `/flow` (2,500/day bucket) strictly for access-road checks and active non-BRT route midpoint sampling.
2. **Zero Calls on Rail & Explore Mode:** Never query TomTom for KRL/MRT/LRT segments or during Explore Mode.
3. **2-Minute Local Phone Cache:** Cache `/flow` results in an in-memory `LruCache` keyed by `round(lat, 3), round(lon, 3)` with a 120-second TTL so switching screens never repeats calls.
4. **Peak-Hour Estimator Fallback (`PeakHourTrafficEstimator.kt`):** If Cloudflare Worker returns `HTTP 429` (`QUOTA_EXCEEDED`) or the phone is offline, seamlessly compute road multipliers using Jakarta arterial rush-hour profiles (`07:00–09:30` and `17:00–20:00 WIB` $\rightarrow$ Minor/Severe on major arterials; off-peak $\rightarrow$ Smooth) and set `isUsingPeakHourFallback = true`.

### 7.4 Smart Modes Auto-Detection + Manual Override (`SmartModeMonitor.kt`)
* **Rain Mode:** Polls Open-Meteo every 15 minutes; auto-enables if $\text{precipitation} > 0.5\text{ mm}$. User toggle overrides until reset or next session.
* **Night / AMARI Mode:** Auto-enables when `LocalTime.now()` is between `22:30` and `04:30 WIB` or past the origin station's last KRL departure.
* **Offline Dead-Zone Mode:** Combines `ConnectivityManager.NetworkCallback` with a `2.5s` lightweight HTTP HEAD ping timeout to catch "fake 4G bars" on packed Manggarai platforms.

---

## 8. Offline Map Downloader, Room DB & Android System Services

### 8.1 Offline `.pmtiles` Downloader (`OfflineMapManager.kt`)
* **Target File Path:** `File(context.filesDir, "maps/routein_jabodetabek.pmtiles")`
* **Atomic Download Flow:**
  1. Check free disk space via `StatFs` (require $\ge 250\text{ MB}$ free before starting).
  2. Stream `https://github.com/ArcadiaDelta/routein-maps/releases/download/v1.0/routein_jabodetabek.pmtiles` using `OkHttpClient` (`followRedirects(true)` — mandatory for GitHub Releases' HTTP 302 redirect to Azure/GitHub CDN!).
  3. Write chunks to `routein_jabodetabek.pmtiles.tmp`, emitting throttled `OfflineMapStatus.Downloading(progress, downloadedMb, totalMb)` updates every `200 ms` to `StateFlow`.
  4. Support clean coroutine cancellation (`CancellationException` deletes `.tmp`).
  5. Upon `100%` completion and verifying `file.length() > 1_000_000L`, atomically rename `.tmp` $\rightarrow$ `routein_jabodetabek.pmtiles`, persist metadata in DataStore, and emit `OfflineMapStatus.Downloaded`.
  6. Provide `deleteOfflineMap()` to safely switch back to Online style if currently offline, delete the file, and emit `OfflineMapStatus.NotDownloaded`.

### 8.2 Room Database Schema (`RouteInDatabase.kt`)
Pre-populated from `assets/transit/routein_transit.db`:
* **`transit_routes`:** `id`, `shortCode`, `name`, `group (TRAIN|BUS|VAN)`, `subType`, `colorHex`, `startTerminus`, `endTerminus`, `operatingHours`, `baseFareIdr`, `headwayMinutes`, `isAmari24h`, `geojsonCoords`
* **`stations_haltes`:** `id`, `name`, `type (TRAIN_STATION|BUS_STOP)`, `lat`, `lng`, `servingRouteIdsJson`, `isCoveredSkybridge`, `wagonBestCarsJson`, `wagonWomenCarsJson`, `wagonTipText`
* **`train_schedules`:** `id`, `trainNo`, `operator (KRL|MRT|LRT)`, `lineId`, `lineName`, `colorHex`, `stationId`, `stationName`, `destination`, `departureTime (HH:mm)`, `platform`, `isLastTrain`
* **`graph_edges`:** `id`, `fromStopId`, `toStopId`, `routeId (nullable for walk)`, `durationMin`, `distanceMeters`, `isCovered`, `isRailOrBrt`, `peakCrowdFactor`
* **`cached_active_trip`:** Persists the latest selected `RecommendedRoute` JSON so active trips survive process death or cellular dead zones.

### 8.3 Android Manifest Permissions & Hardware Services
Declare in `AndroidManifest.xml`:
* `<uses-permission android:name="android.permission.INTERNET" />`
* `<uses-permission android:name="android.permission.ACCESS_NETWORK_STATE" />`
* `<uses-permission android:name="android.permission.ACCESS_FINE_LOCATION" />`
* `<uses-permission android:name="android.permission.ACCESS_COARSE_LOCATION" />`
* `<uses-permission android:name="android.permission.FOREGROUND_SERVICE" />`
* `<uses-permission android:name="android.permission.FOREGROUND_SERVICE_LOCATION" />`
* `<uses-permission android:name="android.permission.POST_NOTIFICATIONS" />` (request at runtime on API 33+)
* `<uses-permission android:name="android.permission.VIBRATE" />`
* `<uses-permission android:name="android.permission.WAKE_LOCK" />`
* `<uses-permission android:name="android.permission.ACCESS_NOTIFICATION_POLICY" />`
* `<uses-permission android:name="android.permission.NFC" />`
* `<uses-feature android:name="android.hardware.nfc" android:required="false" />` *(Allows non-NFC phones to install RouteIn!)*
* Register `<service android:name=".service.SleepAlarmForegroundService" android:foregroundServiceType="location" android:exported="false" />` (mandatory on Android 14+/API 34+ to prevent `MissingForegroundServiceTypeException`).

#### A. Sleep Wake-Up Geofence Alarm (`SleepAlarmForegroundService.kt`)
* Do **not** rely solely on `GeofencingClient` (too slow for $70\text{ km/h}$ trains). Run a `ForegroundService` polling `FusedLocationProviderClient` every `5,000 ms` (`Priority.PRIORITY_HIGH_ACCURACY`).
* When Haversine distance $d \le \text{radiusMeters}$:
  1. If `mode != VIBRATE_ONLY`: check `NotificationManager.isNotificationPolicyAccessGranted` $\rightarrow$ call `setInterruptionFilter(INTERRUPTION_FILTER_ALL)`, set `AudioManager.ringerMode = RINGER_MODE_NORMAL`, set `STREAM_ALARM` to `(maxVol * customVolumePercent / 100f).toInt().coerceAtLeast(1)`, and loop audio using `AudioAttributes.USAGE_ALARM`.
  2. If `mode != SOUND_ONLY`: vibrate continuously using `VibrationEffect.createWaveform(longArrayOf(0, 500, 250, 500), 0)`.
  3. Launch high-priority full-screen dismiss UI (`WakeAlarmOverlayActivity` with `setShowWhenLocked(true)` and `setTurnScreenOn(true)`).

#### B. One-Tap NFC Card Balance Reader (`NfcCardReader.kt`)
* When `SCREEN_NFC` is open and `NfcAdapter.getDefaultAdapter(context)` is non-null & enabled, call `enableReaderMode()` with `FLAG_READER_NFC_A | FLAG_READER_NFC_B | FLAG_READER_NFC_F`.
* Dispatch standard read-only ISO 7816-4 APDU commands via `IsoDep` (Mandiri e-Money, BNI TapCash, BCA Flazz, BRI Brizzi) and FeliCa polling via `NfcF` (KAI KMT).
* If the device lacks NFC hardware or NFC is disabled, display a graceful status state with a shortcut to `Settings.ACTION_NFC_SETTINGS`.

#### C. Live Vehicle Pin Animation (`VehicleTelemetryInterpolator.kt`)
* Interpolate live Train positions along each route's curved GeoJSON polyline from `train_schedules` + `LocalTime.now()`, and Bus positions using route headway intervals.
* Abstract behind `VehicleTelemetryRepository` so external community MQTT/JSON feeds can be attached later behind a clean interface without touching UI code.

---

## 9. Phased 4-Week Execution Roadmap for Agentic AI

Build and verify each phase sequentially before moving to the next:

1. **Phase 1 (Week 1 — Data Pipeline, MapLibre Dual-Style Engine & Explore Map):**
   * Scaffold Kotlin + Compose + Material 3 project (`minSdk = 26`, `targetSdk = 36`, `org.maplibre.gl:android-sdk-opengl:11.7.0+`).
   * Write and run `scripts/build_transit_assets.py` to compile the **complete** Jabodetabek network (all KRL, MRT, LRT, TJ BRT 1–14, Metrotrans, Minitrans, AMARI, and Mikrotrans `JAK` routes) into `assets/transit/` (`transit_routes.geojson`, `transit_stops.geojson`, `shared_corridors.geojson`, `routein_transit.db`).
   * Bundle `style_online_openfreemap.json` and `style_offline_protomaps.json` with identical Google-Maps-Dark styling, Jabodetabek camera bounds, below-label layer sandwiching, solid parallel corridors (`lineOffset` + dark casing), Shared Corridor Shields, and zoom-level decluttering.
   * Build `ExploreMapScreen`: Search Pill + NFC badge, Region pills (NO Traffic button), clean Isolate Highlight Bar, right-side `Smart Modes` dock (with `92.dp` $\rightarrow$ `174.dp` anti-overlap animation), bottom-right GPS FAB, solid `Commuter Network` panel (`Train`/`Bus`/`Van`, no drag strip), and `SettingsScreen` (including working **`OfflineMapManager`** downloading `routein_jabodetabek.pmtiles` from GitHub Releases).
2. **Phase 2 (Week 2 — Dedicated Screens, Context Sheets & Sleep Alarm):**
   * Build `SearchScreen` (3-tier Local Room $\rightarrow$ Photon $\rightarrow$ Nominatim with 400ms debounce & category chips), `TrainScheduleScreen` (clean header + Station dropdown + 2-level progressive `KRL`/`MRT`/`LRT` $\rightarrow$ Line filter), and `NfcBalanceScreen` (`NfcCardReader` + Rp 5.000 gate guard).
   * Build 3-variant `SheetPlaceDetail` (`TRAIN_STATION` with embedded Wagon Guide, `BUS_STOP` with headway & NO train schedule button, `RANDOM_POI` with NO serving lines/schedule) and `SheetSharedCorridor`.
   * Implement `SleepAlarmForegroundService` (`foregroundServiceType="location"`, DND/Silent override) and `SleepAlarmScreen`.
3. **Phase 3 (Week 3 — Multi-Modal Pathfinder, Cloudflare Traffic Proxy & Active Route Map View):**
   * Wire `TrafficProxyApi` to `https://routein-traffic-proxy.arcadiadelta.workers.dev/` (`/tile/` & `/flow`) with 2-min local RAM cache + `PeakHourTrafficEstimator` fallback on HTTP 429.
   * Implement `MultiModalDijkstraEngine` (4 categories, JakLingko fare cap, deduplication, Mode Hujan, Kereta Terakhir/AMARI), `AccessJamBypassUseCase` (OSRM + `/flow`), and `PolylineSlicer`.
   * Build `PathfinderScreen` (clean Wagon Position headers, synced `✓ Selected` cards, `⇅` Swap) and **Active Route Map View** (re-searchable top card + in-place `⇅` Swap, Traffic Density switch replacing Smart Modes, TJ partial-line slicing, clickable `26.dp` dimmed alternatives, clickable route stop dots & locked white Start/Transit/End pills, and swipe-up bottom route card).
4. **Phase 4 (Week 4 — Auto-Detection, Telemetry & Physical Device Verification):**
   * Wire `SmartModeMonitor` (Open-Meteo rain auto-trigger, `LocalTime` Night/AMARI auto-trigger, `ConnectivityManager` + 2.5s ping Offline auto-trigger).
   * Add `VehicleTelemetryInterpolator` (zoom-aware in Explore Mode; dims unused vehicles in Route View Mode).
   * Verify on a physical Android device: Offline `.pmtiles` download & Airplane Mode map rendering, real NFC KMT/e-Money card tap, and real DND-overriding Sleep Geofence Alarm.