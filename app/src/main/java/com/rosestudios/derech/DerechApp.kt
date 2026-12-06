package com.rosestudios.derech

import android.app.Application
import org.maplibre.android.MapLibre

class DerechApp : Application() {
    override fun onCreate() {
        super.onCreate()
        // MapLibre must be set up before any map view is created. No API key: the map tiles are free.
        MapLibre.getInstance(this)
    }
}
