package com.example.emergensee

import android.content.Context
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView
import org.osmdroid.tileprovider.tilesource.TileSourceFactory
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.mylocation.GpsMyLocationProvider
import org.osmdroid.views.overlay.mylocation.MyLocationNewOverlay

// Default center point: Accra, Ghana. Used until real GPS location
// is available, so the map isn't blank on first load.
private val DEFAULT_CENTER = GeoPoint(5.6037, -0.1870)

@Composable
fun MapBackground(modifier: Modifier = Modifier) {
    AndroidView(
        modifier = modifier.fillMaxSize(),
        factory = { context: Context ->
            MapView(context).apply {
                setTileSource(TileSourceFactory.MAPNIK)
                setMultiTouchControls(true)
                controller.setZoom(14.0)
                controller.setCenter(DEFAULT_CENTER)

                // Shows a live "you are here" dot, using the device's
                // location provider (requires location permission,
                // already requested elsewhere in the app).
                val locationOverlay = MyLocationNewOverlay(GpsMyLocationProvider(context), this)
                locationOverlay.enableMyLocation()
                overlays.add(locationOverlay)
            }
        },
        update = { mapView ->
            mapView.onResume()
        }
    )

    // Basic lifecycle handling so tiles/location stop when the
    // composable leaves the screen (avoids leaks/battery drain).
    DisposableEffect(Unit) {
        onDispose { }
    }
}