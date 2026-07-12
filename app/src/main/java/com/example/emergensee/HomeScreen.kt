package com.example.emergensee

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import io.github.jan.supabase.postgrest.postgrest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.encodeToJsonElement
import org.osmdroid.util.GeoPoint
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

// Free geocoding via OpenStreetMap's Nominatim service — no API key needed.
// Returns the first matching location for a place name search.
private suspend fun geocodeSearch(query: String): GeoPoint? = withContext(Dispatchers.IO) {
    try {
        val encoded = URLEncoder.encode(query, "UTF-8")
        val url = URL("https://nominatim.openstreetmap.org/search?q=$encoded&format=json&limit=1")
        val connection = url.openConnection() as HttpURLConnection
        connection.setRequestProperty("User-Agent", "ErmergenseeApp/1.0")
        connection.connectTimeout = 8000
        connection.readTimeout = 8000
        val response = connection.inputStream.bufferedReader().readText()
        val jsonArray = org.json.JSONArray(response)
        if (jsonArray.length() > 0) {
            val obj = jsonArray.getJSONObject(0)
            GeoPoint(obj.getDouble("lat"), obj.getDouble("lon"))
        } else null
    } catch (e: Exception) {
        null
    }
}

@Serializable
data class RiskHotspot(
    val category: String,
    val status_label: String,
    val hotspot_count: Long
)

@Serializable
private data class RiskHotspotParams(
    val p_lat: Double,
    val p_lng: Double,
    val p_radius_meters: Int = 5000
)

private fun timeAgo(isoTimestamp: String): String {
    return try {
        val instant = java.time.Instant.parse(isoTimestamp)
        val minutes = java.time.Duration.between(instant, java.time.Instant.now()).toMinutes()
        when {
            minutes < 1 -> "just now"
            minutes < 60 -> "${minutes}min ago"
            minutes < 1440 -> "${minutes / 60}h ago"
            else -> "${minutes / 1440}d ago"
        }
    } catch (e: Exception) {
        ""
    }
}

private fun verificationLabel(level: String): String = when (level) {
    "officially_verified" -> "OFFICIALLY VERIFIED"
    "community_verified" -> "COMMUNITY VERIFIED"
    "evidence_verified" -> "EVIDENCE VERIFIED"
    else -> "UNVERIFIED"
}

private fun verificationColor(level: String): Color = when (level) {
    "officially_verified" -> Color(0xFF1976D2)
    "community_verified" -> Color(0xFFF9A825)
    "evidence_verified" -> Color(0xFF7B1FA2)
    else -> Color(0xFF9E9E9E)
}

@Composable
fun HomeScreen(onReportClick: () -> Unit) {
    var incidents by remember { mutableStateOf<List<IncidentClusterUi>>(emptyList()) }
    var selectedIncident by remember { mutableStateOf<IncidentClusterUi?>(null) }
    var isHeatmapMode by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }
    var riskHotspots by remember { mutableStateOf<List<RiskHotspot>>(emptyList()) }
    var reportsToday by remember { mutableStateOf(0L) }
    var searchTarget by remember { mutableStateOf<GeoPoint?>(null) }
    var searchError by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()

    // Fetch aggregated risk stats whenever Heatmap mode is switched on,
    // centered on the average of currently loaded incidents (a reasonable
    // stand-in for "current map area" until real viewport tracking exists).
    LaunchedEffect(isHeatmapMode) {
        if (isHeatmapMode) {
            val centerLat = incidents.map { it.latitude }.average().takeIf { !it.isNaN() } ?: 5.6037
            val centerLng = incidents.map { it.longitude }.average().takeIf { !it.isNaN() } ?: -0.1870
            try {
                val params = Json.encodeToJsonElement(
                    RiskHotspotParams(p_lat = centerLat, p_lng = centerLng)
                ) as JsonObject

                riskHotspots = SupabaseClientProvider.client.postgrest.rpc(
                    "get_risk_hotspots",
                    params
                ).decodeList<RiskHotspot>()

                reportsToday = SupabaseClientProvider.client.postgrest.rpc(
                    "get_reports_today_count",
                    params
                ).decodeAs<Long>()
            } catch (e: Exception) {
                riskHotspots = emptyList()
                reportsToday = 0
            }
        }
    }

    // Load active incidents once on first composition.
    // TODO: replace with a Realtime subscription so this updates live
    // as new incidents are created/verified elsewhere.
    LaunchedEffect(Unit) {
        try {
            val result = SupabaseClientProvider.client.postgrest["incident_clusters_view"]
                .select {
                    filter { eq("status", "active") }
                }
                .decodeList<IncidentClusterUi>()
            incidents = result
        } catch (e: Exception) {
            // Silently keep an empty list on failure for now; a real
            // implementation would surface this to the user.
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        MapBackground(
            modifier = Modifier.fillMaxSize(),
            incidents = incidents,
            showHeatmap = isHeatmapMode,
            searchTarget = searchTarget,
            onIncidentClick = { incident -> selectedIncident = incident }
        )

        // --- Search bar ---
        Row(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .padding(top = 48.dp, start = 16.dp, end = 16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(24.dp))
                    .background(Color.White)
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(imageVector = Icons.Filled.Search, contentDescription = "Search", tint = Color.Gray)
                Spacer(modifier = Modifier.width(8.dp))
                androidx.compose.foundation.text.BasicTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    modifier = Modifier.weight(1f),
                    keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(
                        imeAction = androidx.compose.ui.text.input.ImeAction.Search
                    ),
                    keyboardActions = androidx.compose.foundation.text.KeyboardActions(
                        onSearch = {
                            if (searchQuery.isNotBlank()) {
                                scope.launch {
                                    searchError = null
                                    val result = geocodeSearch(searchQuery)
                                    if (result != null) {
                                        searchTarget = result
                                    } else {
                                        searchError = "Location not found."
                                    }
                                }
                            }
                        }
                    )
                )
            }
            Spacer(modifier = Modifier.width(8.dp))
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .background(Color.White),
                contentAlignment = Alignment.Center
            ) {
                Icon(imageVector = Icons.Filled.Tune, contentDescription = "Filter")
            }
        }

        searchError?.let {
            Text(
                text = it,
                color = Color(0xFFD32F2F),
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = 100.dp)
                    .background(Color.White, RoundedCornerShape(8.dp))
                    .padding(horizontal = 12.dp, vertical = 4.dp)
            )
        }

        // --- Live Incidents / Risk Heatmap toggle ---
        Row(
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(top = 108.dp, start = 16.dp)
                .clip(RoundedCornerShape(20.dp))
                .background(Color.White)
                .padding(4.dp)
        ) {
            listOf("Live Incidents" to false, "Risk Heatmap" to true).forEach { (label, isHeatmap) ->
                val selected = isHeatmapMode == isHeatmap
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(16.dp))
                        .background(if (selected) Color(0xFF212121) else Color.Transparent)
                        .clickable { isHeatmapMode = isHeatmap }
                        .padding(horizontal = 16.dp, vertical = 8.dp)
                ) {
                    Text(
                        text = label,
                        color = if (selected) Color.White else Color.Black,
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.Medium
                    )
                }
            }
        }

        // --- Risk Assessment panel (shown only in Heatmap mode) ---
        if (isHeatmapMode) {
            Card(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(top = 156.dp, start = 16.dp, end = 16.dp)
                    .fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = Color.White)
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text(
                        text = "Risk Assessment",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    if (riskHotspots.isEmpty()) {
                        Text(
                            text = "No risk data available for this area yet.",
                            color = Color.Gray,
                            style = MaterialTheme.typography.bodySmall
                        )
                    } else {
                        riskHotspots.forEach { hotspot ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(text = hotspot.category, style = MaterialTheme.typography.bodyMedium)
                                Text(
                                    text = "${hotspot.hotspot_count} ${hotspot.status_label}",
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = when (hotspot.status_label) {
                                        "Active" -> Color(0xFFD32F2F)
                                        "Moderate" -> Color(0xFFF9A825)
                                        else -> Color(0xFF757575)
                                    }
                                )
                            }
                            Spacer(modifier = Modifier.height(4.dp))
                        }
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = "Data based on $reportsToday community reports today",
                        color = Color.Gray,
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }
        }

        // --- Floating "report" button ---
        FloatingActionButton(
            onClick = onReportClick,
            containerColor = Color(0xFF2E7D32),
            contentColor = Color.White,
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(bottom = 100.dp, end = 20.dp)
        ) {
            Icon(imageVector = Icons.Filled.Add, contentDescription = "Report Incident")
        }

        // --- Incident detail popup card ---
        selectedIncident?.let { incident ->
            Card(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .padding(16.dp)
                    .padding(bottom = 72.dp),
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = Color.White)
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .background(verificationColor(incident.verification_level))
                                .padding(horizontal = 8.dp, vertical = 4.dp)
                        ) {
                            Text(
                                text = verificationLabel(incident.verification_level),
                                color = Color.White,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = timeAgo(incident.created_at),
                            color = Color.Gray,
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = "${incident.severity.replaceFirstChar { it.uppercase() }} ${incident.emergency_type.replaceFirstChar { it.uppercase() }}",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "${incident.report_count} ${if (incident.report_count == 1) "user has" else "users have"} reported this.",
                        color = Color.Gray,
                        style = MaterialTheme.typography.bodySmall
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    Button(
                        onClick = { /* TODO: navigate to full incident detail screen */ },
                        modifier = Modifier.fillMaxWidth(),
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF2E7D32))
                    ) {
                        Text("View Details", color = Color.White)
                    }
                }
            }
        }
    }
}