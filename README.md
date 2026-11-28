# Bus Arrivals

![Bus Arrivals: stops around you on a map, live arrivals at a stop, and where your bus is](docs/intro.png)

When's the next bus? Hong Kong's bus stops on a map, and live arrival times for KMB, Long Win and Citybus, in English or 繁體中文. No accounts, ads or tracking ([privacy](PRIVACY.md)). Android 8 or later.

## Install

1. On your phone, open **[busArrivals.apk](https://github.com/hkrob/busArrivals/releases/latest/download/busArrivals.apk)** (always the latest release, about 3.5 MB).
2. Open the downloaded file. Android asks you to allow installs from your browser or Files app the first time: allow it, then go back and tap **Install**.
3. After that the app keeps itself up to date (About → Updates). Android asks once more, the first time, to let Bus Arrivals install its updates.

Each [release](https://github.com/hkrob/busArrivals/releases) lists the APK's SHA-256 if you want to check the download. The app is signed with the same key every release, so updates install over the top and keep your favourites.

Built with Compose and Material 3 (compile and target SDK 37), in the same style as [robFX](https://github.com/hkrob/robFX).

<p align="center">
  <img src="docs/screenshots/map-emulator.png" width="14%" alt="Home: map of nearby stops (emulator, live data)">
  <img src="docs/screenshots/stop.png" width="14%" alt="Bus stop: next arrivals">
  <img src="docs/screenshots/routes.png" width="14%" alt="Routes: search by route number and company">
  <img src="docs/screenshots/bus.png" width="14%" alt="Bus page: next arrivals, then the route with the bus on it">
  <img src="docs/screenshots/favourites.png" width="14%" alt="Favourites">
  <img src="docs/screenshots/about.png" width="14%" alt="About, updates and settings">
</p>

<sub>The first screenshot is from an emulator with live data; the others are headless renders from the test suite with sample data.</sub>

## Tabs

A bar along the bottom (a rail down the side in landscape) switches between them. Pull down on Bus stop, a bus page or Favourites to refresh. The app's own text follows the phone's language (English or Traditional Chinese) or the App language setting on About.

- **Home**: a greeting, and whether live arrival times are up to date (every 30 s it asks each company for a nearby stop's arrivals, and says if one isn't answering or you're offline), then the Lands Department map with nearby stops (red KMB/LWB, yellow Citybus) and the nearest stops listed underneath. Tap a stop for its arrivals; touch and hold to add it to favourites. Starts in Central; a card offers to use your location for the nearest stops (it stays on the phone). In landscape the list sits beside the map.
- **Bus stop**: the stop's name and a small map of where it is (tap it for the full map with the stop pinned), then each route's next bus in minutes, soonest first (or by route). Refreshes every 30 s while on screen. Tap a route for its bus page; touch and hold to save it as a favourite bus.
- **Bus page** (opens over the Bus stop or Favourites tab): the next three arrivals at your stop, a small map of the stop (tap for the full map), then the whole route. Stops the bus has passed are greyed out (older ones fold away), the bus sits on the line where it is now, and the stops still to come show when it gets there. KMB comes from one route-wide call; Citybus has no route-wide feed, so the app asks each stop up to yours and three after. Tap a stop on the route to open its small map under it; touch and hold to add it to favourites. The bell sets an **arrival alert** (2, 5, 10 or 15 min): a foreground service asks the operator every 30 s, notifies when the bus is that close and stops (or after 90 min, or if the bus disappears). Back returns to the tab.
- **Widget**: favourite buses with their next clock times, soonest first. Refreshes every 15 minutes while on the home screen, on its refresh button, and whenever the app has just fetched favourites; tap a bus to open its page.
- **Routes**: every KMB/LWB and Citybus route, searched by route number and filtered by company. The same search finds stops by name, in English or Chinese ("Rd", "St" and similar short forms work), nearest first; tap one to open it on the Bus stop tab. Pick one to see its stops in order ("Other direction" flips it); tap a stop for that bus's page there, touch and hold to add the stop to favourites. The route list comes from the operators' route feeds and is kept for a day.
- **Favourites**: saved buses and stops with their next times. Tap a bus for its bus page, a stop for its arrivals; touch and hold to remove (with Undo).
- **About**: send feedback (opens your email app with the app version and phone model filled in), the stop list's size and when it was built, updates (including automatic updates), app language, stop-name language (English, 繁體中文, or both with the Chinese under the English), theme, data credits, privacy, what's new.

## Data

Everything comes from Hong Kong Government open data, straight from the phone, with no API keys:

- KMB/LWB ETA: `https://data.etabus.gov.hk/v1/transport/kmb/` (all stops in one call, arrivals per stop in one call).
- Citybus ETA: `https://rt.data.gov.hk/v2/transport/citybus/`. Citybus has no "all stops" list; it has to be built from route → route-stop → stop (about 3,300 small requests).
- Stop list snapshot: so phones don't have to do that, [`tools/build_stops.py`](tools/build_stops.py) builds the whole stop list (KMB + Citybus) twice a day in GitHub Actions ([`stops.yml`](.github/workflows/stops.yml)) and uploads it to Cloudflare R2, served at `https://hkbus.robcloud.org/stops-v1.json.gz` (~320 KB). The app downloads it once a day. If it can't, or the file is more than 3 days old, the app falls back to the feeds above and builds the Citybus list itself (30–60 s in the background, kept for a week).
- Map tiles: Lands Department `https://mapapi.geodata.gov.hk/` base map plus an English or Chinese label layer.

## Duplicate stops

KMB lists many stands more than once (same name, same spot, each id serving different routes). The app merges stops with the same English and Chinese name within 5 m into one stop under the lowest id, and fetches arrivals for all of its ids. Stops across the road (15 to 30 m apart) stay separate.

## Updates

The app updates itself from this repo's GitHub releases, the same way robFX does. It reads the latest release's details from a copy on R2 (`https://hkbus.robcloud.org/latest.json`, written by the release workflow) so it doesn't run into GitHub's API limit for unsigned-in requests, and falls back to the GitHub API. It checks on launch (at most every 3 hours) and every 6 hours in the background, downloads automatically if "Update automatically" is on, checks the APK's SHA-256, package and version, and hands it to Android's installer. Android asks once to allow installs from the app.

## Build and test

`ANDROID_HOME=... ./gradlew :app:assembleDebug`. Tests (parsers against captured feed responses, arrival grouping, the Citybus index against a fake network, screenshot renders into `app/build/screens/`): `./gradlew :app:testDebugUnitTest`.

## Releasing

`.github/workflows/release.yml` builds the signed APK and publishes a release when a new version lands on `main`: bump `versionCode` and `versionName` in `app/build.gradle.kts`, add a `## <version>` section to `changelog/CHANGELOG.md` (a test fails the build without it), and push. It needs the repository secrets `KEYSTORE_BASE64`, `KEYSTORE_PASSWORD`, `KEY_ALIAS`, `KEY_PASSWORD`, and refuses to publish an APK not signed by the certificate pinned in the workflow. It also attaches a copy named `busArrivals.apk` (for the stable install link) and mirrors the release details to R2 (needs the R2 secrets `stops.yml` uses).

Release builds are shrunk with R8 (`app/proguard-rules.pro`). R8 problems only show at runtime, so install the signed release build on an emulator and go through every tab, a bus page, an arrival alert and the widget before pushing a version bump.
