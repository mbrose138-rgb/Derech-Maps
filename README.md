# Derech

A Google Maps-style map app for Android, by **RoseStudios**. Written in Kotlin with Jetpack Compose and Material 3, in the same look as Shir Player. Built on GitHub Actions.

## What's in version 0.1

- Google-coloured map (light and dark) from free OpenStreetMap data, no Google Play Services needed
- **Walking mode** and **Driving mode**, switched at the top of the map. Each mode has its own map detail, category chips, routing and navigation screen
- Search as you type, recent searches, recently viewed places
- Category chips (Restaurants, Coffee, Petrol, Parking, EV charging…) with results on the map and in a list
- Place card: open now / closes at, address, phone, website, wheelchair access, Save, Share, Directions, Start
- Long-press to drop a pin
- Directions for Drive / Walk / Cycle with alternative routes, step list, avoid motorways / tolls / ferries
- Turn-by-turn navigation with voice, re-routing, re-centre, arrival time
- **Live traffic from TomTom** (green / orange / red roads)
- Saved places, Home and Work
- Opens `geo:` links shared from other apps
- No photos or videos of places anywhere in the app

## Live traffic key

1. Get a free key at https://developer.tomtom.com (sign up, then copy the key from your dashboard).
2. Either: on GitHub, open the repo **Settings > Secrets and variables > Actions > New repository secret**, name it `TOMTOM_API_KEY`, paste the key, and run the build again.
3. Or: paste the key in the app under **Settings > Live traffic > TomTom API key**.

## Building

Every push builds the APK on GitHub Actions. Open the **Actions** tab, click the latest run, and download `derech-debug-apk` (or `derech-release-apk`, which is faster) under Artifacts.

## Data sources

Map data © OpenStreetMap contributors · Map tiles: OpenFreeMap · Search: Photon (Komoot) · Places: Overpass API · Routes: Valhalla (FOSSGIS) · Traffic: TomTom · Map engine: MapLibre
