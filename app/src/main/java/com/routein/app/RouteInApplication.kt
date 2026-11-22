package com.routein.app

import android.app.Application
import org.maplibre.android.MapLibre

class RouteInApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        // Initialize MapLibre Native engine
        MapLibre.getInstance(this)
    }
}