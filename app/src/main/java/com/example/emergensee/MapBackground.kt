package com.example.emergensee

import android.content.Context
import android.graphics.Color as AndroidColor
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView
import kotlinx.serialization.Serializable
import org.osmdroid.tileprovider.tilesource.TileSourceFactory
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.Marker
import org.osmdroid.views.overlay.Polygon
import org.osmdroid.views.overlay.mylocation.GpsMyLocationProvider
import org.osmdroid.views.overlay.mylocation.MyLocationNewOverlay

private val DEFAULT_CENTER = GeoPoint(5.6037, -0.1870) // Accra, Ghana

@Serializable
data class IncidentClusterUi(
    val id: String,
    val emergency_type: String,
    val severity: String,
    val verification_level: String,
    val confidence_score: Double,
    val report_count: Int,
    val status: String,
    val latitude: Double,
    val longitude: Double,
    val created_at: String
)

private fun severityRadiusMeters(severity: String): Double = when (severity) {
    "minor" -> 300.0
    "moderate" -> 500.0
    "severe" -> 800.0
    else -> 1200.0 // critical
}

private fun severityHeatColor(severity: String): Int = when (severity) {
    "minor" -> AndroidColor.argb(90, 76, 175, 80)     // green
    "moderate" -> AndroidColor.argb(90, 255, 193, 7)   // amber
    "severe" -> AndroidColor.argb(90, 255, 152, 0)     // orange
    else -> AndroidColor.argb(100, 244, 67, 54)        // red (critical)
}

@Composable
fun MapBackground(
    modifier: Modifier = Modifier,
    incidents: List<IncidentClusterUi> = emptyList(),
    showHeatmap: Boolean = false,
    searchTarget: GeoPoint? = null,
    onIncidentClick: (IncidentClusterUi) -> Unit = {}
) {
    var lastAppliedTarget by remember { mutableStateOf<GeoPoint?>(null) }

    AndroidView(
        modifier = modifier.fillMaxSize(),
        factory = { context: Context ->
            MapView(context).apply {
                setTileSource(TileSourceFactory.MAPNIK)
                setMultiTouchControls(true)
                controller.setZoom(14.0)
                controller.setCenter(DEFAULT_CENTER)

                val locationOverlay = MyLocationNewOverlay(GpsMyLocationProvider(context), this)
                locationOverlay.enableMyLocation()
                overlays.add(locationOverlay)

                locationOverlay.runOnFirstFix {
                    post {
                        locationOverlay.myLocation?.let { location ->
                            controller.animateTo(location)
                            controller.setZoom(16.0)
                        }
                    }
                }
            }
        },
        update = { mapView ->
            mapView.onResume()

            // Clear previously drawn markers/circles before redrawing —
            // avoids piling up duplicates on every recomposition.
            val toRemove = mapView.overlays.filter { it is Marker || it is Polygon }
            mapView.overlays.removeAll(toRemove)

            if (showHeatmap) {
                incidents.forEach { incident ->
                    val center = GeoPoint(incident.latitude, incident.longitude)
                    val circle = Polygon(mapView).apply {
                        points = Polygon.pointsAsCircle(center, severityRadiusMeters(incident.severity))
                        fillColor = severityHeatColor(incident.severity)
                        strokeColor = AndroidColor.TRANSPARENT
                        strokeWidth = 0f
                    }
                    mapView.overlays.add(circle)
                }
            } else {
                incidents.forEach { incident ->
                    val marker = Marker(mapView)
                    marker.position = GeoPoint(incident.latitude, incident.longitude)
                    marker.title = incident.emergency_type
                    marker.setOnMarkerClickListener { _, _ ->
                        onIncidentClick(incident)
                        true
                    }
                    mapView.overlays.add(marker)
                }
            }
            mapView.invalidate()

            // Animate to a searched location, only once per new search
            // (avoids re-animating on every unrelated recomposition).
            if (searchTarget != null && searchTarget != lastAppliedTarget) {
                mapView.controller.animateTo(searchTarget)
                mapView.controller.setZoom(15.0)
                lastAppliedTarget = searchTarget
            }
        }
    )
}