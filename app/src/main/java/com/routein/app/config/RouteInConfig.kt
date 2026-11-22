package com.routein.app.config

object RouteInConfig {
    const val ONLINE_BASEMAP_URL = "https://tiles.openfreemap.org/planet"
    const val ONLINE_GLYPHS_URL = "https://tiles.openfreemap.org/fonts/{fontstack}/{range}.pbf"
    const val OFFLINE_MAP_DOWNLOAD_URL = "https://github.com/ArcadiaDelta/routein-maps/releases/download/v1.0/routein_jabodetabek.pmtiles"
    const val OFFLINE_FILENAME = "routein_jabodetabek.pmtiles"

    const val TRAFFIC_PROXY_BASE_URL = "https://routein-traffic-proxy.arcadiadelta.workers.dev"
    const val OSRM_ROUTING_URL = "https://router.project-osrm.org/route/v1"
    const val PHOTON_GEOCODING_URL = "https://photon.komoot.io/api/"
    const val NOMINATIM_GEOCODING_URL = "https://nominatim.openstreetmap.org/search"
    const val OPEN_METEO_WEATHER_URL = "https://api.open-meteo.com/v1/forecast"

    // Jabodetabek Bounds
    const val JABODETABEK_MIN_LAT = -6.68
    const val JABODETABEK_MIN_LON = 106.10
    const val JABODETABEK_MAX_LAT = -6.04
    const val JABODETABEK_MAX_LON = 107.25
    const val JABODETABEK_CENTER_LAT = -6.2088
    const val JABODETABEK_CENTER_LON = 106.8456

    // Yogya-Solo Bounds
    const val YOGYA_SOLO_MIN_LAT = -7.95
    const val YOGYA_SOLO_MIN_LON = 110.15
    const val YOGYA_SOLO_MAX_LAT = -7.50
    const val YOGYA_SOLO_MAX_LON = 110.95
    const val YOGYA_SOLO_CENTER_LAT = -7.7971
    const val YOGYA_SOLO_CENTER_LON = 110.3688

    // Map Defaults
    const val DEFAULT_ZOOM = 12.5
    const val MIN_ZOOM = 9.5
    const val MAX_ZOOM = 17.5

    // Opacity Standards
    const val OPACITY_FOCUSED = 1.0f
    const val OPACITY_DIMMED_EXPLORE_ISOLATE = 0.36f
    const val OPACITY_DIMMED_ROUTE_NORMAL = 0.34f
    const val OPACITY_DIMMED_ROUTE_TRAFFIC = 0.26f
    const val OPACITY_DIMMED_MARKER = 0.42f
}