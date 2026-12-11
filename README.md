<p align="center">
  <img src="docs/icon.png" width="112" alt="Derech icon">
</p>

<h1 align="center">Derech</h1>

<p align="center">
  <b>A free, private, Google Maps–style map app for Android.</b><br>
  Walking, driving, buses and trains, hiking and offline maps, with no Google account and no tracking.<br>
  By <b>RFKosher</b>.
</p>

<p align="center">
  <a href="https://github.com/mbrose138-rgb/Derech-Maps/releases/tag/app"><img src="https://img.shields.io/badge/Download-latest%20APK-1A73E8?style=for-the-badge&logo=android&logoColor=white" alt="Download the latest APK"></a>
  &nbsp;
  <img src="https://img.shields.io/badge/version-0.5-34A853?style=for-the-badge" alt="Version 0.5">
  &nbsp;
  <img src="https://img.shields.io/badge/Android-8.0%2B-3DDC84?style=for-the-badge" alt="Android 8.0 and up">
</p>

<p align="center">
  <img src="docs/screen-location.png" width="200" alt="Blue dot and GPS details">
  <img src="docs/screen-directions.png" width="200" alt="Directions with route times">
  <img src="docs/screen-navigation.png" width="200" alt="Turn-by-turn navigation">
  <img src="docs/screen-download.png" width="200" alt="Download any area">
</p>
<p align="center"><sub>Design previews of version 0.5.</sub></p>

---

## Why Derech

- **Looks and works like Google Maps:** the same clean Material design, light and dark.
- **Free and open data only:** OpenStreetMap maps, places and routes. No Google services, so it also runs on de-Googled phones.
- **Private:** your saved places and history stay on your phone.
- **Works without signal:** download a whole country or just your town, and keep searching and planning routes offline.

## Features

**Map and search**
- Google-coloured map with 3D buildings, live traffic (TomTom) and hiking trails
- Search as you type, with a backup search server if the main one is down
- Category chips: restaurants, coffee, petrol, parking, EV charging, toilets and more
- Place cards with opening hours, phone, website and live bus and train departures

**Your location**
- Blue dot with a compass beam; it **turns grey** when there's no GPS signal
- **Press and hold the dot** for GPS details: accuracy, satellites, coordinates and plus code
- Wi-Fi helps find you indoors (the phone's own location service, or BeaconDB on phones without one)
- Re-centre puts you in the middle of the part of the map you can see, even with a card open

**Directions and navigation**
- Drive, walk, hike, cycle and public transport with live times
- Google-style blue route lines with time bubbles on each route
- Turn-by-turn voice guidance; the arrow glides smoothly along the road and the line behind you disappears
- Van mode, emission-zone warnings (ULEZ and others), water and toilets along walks

**Offline**
- Packs for the whole UK, England, Scotland, Wales, Greater London and Israel
- **Download any area:** search for a town, drag the corners of the box, name it, done

**Everywhere**
- Every card drags up to show more and down to close
- **Updates inside the app:** Settings → Check for updates

## Install

1. On your phone, open the **[latest release](https://github.com/mbrose138-rgb/Derech-Maps/releases/tag/app)** and download `derech.apk`.
2. Open it and allow your browser to install apps if Android asks.
3. After that, Derech tells you when a new version is out and updates itself (Settings → Check for updates).

## Live traffic key

1. Get a free key at https://developer.tomtom.com.
2. Either add it on GitHub under **Settings → Secrets and variables → Actions** as `TOMTOM_API_KEY`, or paste it in the app under **Settings → Live traffic**.

## Building

Every push builds the APKs on GitHub Actions. Builds from `main` that are signed with the project key are published to the [`app` release](https://github.com/mbrose138-rgb/Derech-Maps/releases/tag/app), which is where the in-app updater looks.

Signing: the workflow reads the repository secret `DERECH_KEYSTORE_B64` (the release keystore, base64). With it, every build has the same signature, so new versions install over old ones.

Written in Kotlin with Jetpack Compose and Material 3, using MapLibre for the map and Valhalla for offline routes.

## Data sources

Map data © OpenStreetMap contributors · Map tiles: OpenFreeMap · Search: Photon (Komoot) and Nominatim · Places: Overpass API · Routes: Valhalla (FOSSGIS) · Public transport: [Transitous](https://transitous.org/sources) · Traffic: TomTom · Hiking trails: Waymarked Trails · Wi-Fi location: BeaconDB · Wind: Open-Meteo · Map engine: MapLibre
