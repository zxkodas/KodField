package app.kod.field.map

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import app.kod.field.resources.*
import org.jetbrains.compose.resources.stringResource
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import org.maplibre.android.MapLibre
import org.maplibre.android.camera.CameraPosition
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.geometry.LatLngBounds
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.MapView
import org.maplibre.android.maps.Style
import org.maplibre.android.style.expressions.Expression
import org.maplibre.android.style.layers.CircleLayer
import org.maplibre.android.style.layers.PropertyFactory
import org.maplibre.android.style.layers.SymbolLayer
import org.maplibre.android.style.sources.GeoJsonSource
import org.maplibre.geojson.Feature
import org.maplibre.geojson.FeatureCollection
import org.maplibre.geojson.Point
import org.maplibre.android.geometry.LatLng as MlLatLng

actual val mapsAvailable: Boolean = true

private const val STYLE_URL = "https://tiles.openfreemap.org/styles/liberty"
private const val SOURCE_ID = "jobs"
private const val CIRCLES_ID = "jobs-circles"
private const val LABELS_ID = "jobs-labels"
private const val ATTRIBUTION = "© OpenFreeMap © OpenMapTiles Data from OpenStreetMap"

/** One MapView tied to the screen's lifecycle. */
@Composable
private fun rememberMapView(): MapView {
    val context = LocalContext.current
    val mapView = remember {
        MapLibre.getInstance(context.applicationContext)
        MapView(context).also { it.onCreate(null) }
    }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle, mapView) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> mapView.onStart()
                Lifecycle.Event.ON_RESUME -> mapView.onResume()
                Lifecycle.Event.ON_PAUSE -> mapView.onPause()
                Lifecycle.Event.ON_STOP -> mapView.onStop()
                else -> Unit
            }
        }
        lifecycle.addObserver(observer)
        onDispose {
            lifecycle.removeObserver(observer)
            // The view may be disposed while the screen is still resumed.
            mapView.onPause()
            mapView.onStop()
            mapView.onDestroy()
        }
    }
    return mapView
}

/** The map with the base style loaded; [onReady] runs on the main thread once the style is there. */
@Composable
private fun StyledMap(
    modifier: Modifier,
    onFailed: (Boolean) -> Unit,
    onReady: (MapLibreMap, Style) -> Unit,
) {
    val mapView = rememberMapView()
    val ready by rememberUpdatedState(onReady)
    val failed by rememberUpdatedState(onFailed)
    DisposableEffect(mapView) {
        val failListener = MapView.OnDidFailLoadingMapListener { failed(true) }
        mapView.addOnDidFailLoadingMapListener(failListener)
        mapView.getMapAsync { map ->
            map.setStyle(Style.Builder().fromUri(STYLE_URL)) { style ->
                failed(false)
                ready(map, style)
            }
        }
        onDispose { mapView.removeOnDidFailLoadingMapListener(failListener) }
    }
    AndroidView(factory = { mapView }, modifier = modifier)
}

@Composable
private fun Attribution(modifier: Modifier) {
    Text(
        ATTRIBUTION,
        fontSize = 10.sp,
        color = MaterialTheme.colorScheme.onSurface,
        modifier = modifier
            .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.7f))
            .padding(horizontal = 4.dp, vertical = 1.dp),
    )
}

@Composable
private fun NeedsInternetNote(modifier: Modifier) {
    Text(
        stringResource(Res.string.map_needs_internet),
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSurface,
        modifier = modifier
            .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.85f), CircleShape)
            .padding(horizontal = 12.dp, vertical = 6.dp),
    )
}

private fun hex(color: Long): String = "#" + (color and 0xFFFFFF).toString(16).padStart(6, '0')

private fun List<MapPin>.toFeatures(selected: String?): FeatureCollection =
    FeatureCollection.fromFeatures(
        map { pin ->
            Feature.fromGeometry(Point.fromLngLat(pin.position.longitude, pin.position.latitude)).also {
                it.addStringProperty("id", pin.jobId)
                it.addStringProperty("color", hex(MapPins.color(pin.status)))
                it.addStringProperty("label", pin.window.substringBefore('–'))
                it.addNumberProperty("radius", if (pin.jobId == selected) 13 else 9)
            }
        },
    )

@Composable
actual fun JobsMap(pins: List<MapPin>, selected: String?, onSelect: (String?) -> Unit, modifier: Modifier) {
    var map by remember { mutableStateOf<MapLibreMap?>(null) }
    var style by remember { mutableStateOf<Style?>(null) }
    var failed by remember { mutableStateOf(false) }
    var fitted by remember { mutableStateOf(false) }
    val select by rememberUpdatedState(onSelect)

    Box(modifier) {
        StyledMap(
            Modifier.fillMaxSize(),
            onFailed = { failed = it },
            onReady = { readyMap, readyStyle ->
                readyStyle.addSource(GeoJsonSource(SOURCE_ID))
                readyStyle.addLayer(
                    CircleLayer(CIRCLES_ID, SOURCE_ID).withProperties(
                        PropertyFactory.circleColor(Expression.toColor(Expression.get("color"))),
                        PropertyFactory.circleRadius(Expression.get("radius")),
                        PropertyFactory.circleStrokeColor("#FFFFFF"),
                        PropertyFactory.circleStrokeWidth(2f),
                    ),
                )
                readyStyle.addLayer(
                    SymbolLayer(LABELS_ID, SOURCE_ID).withProperties(
                        PropertyFactory.textField(Expression.get("label")),
                        PropertyFactory.textFont(arrayOf("Noto Sans Regular")),
                        PropertyFactory.textSize(12f),
                        PropertyFactory.textOffset(arrayOf(0f, -1.8f)),
                        PropertyFactory.textHaloColor("#FFFFFF"),
                        PropertyFactory.textHaloWidth(1.5f),
                        PropertyFactory.textAllowOverlap(true),
                    ),
                )
                readyMap.addOnMapClickListener { point ->
                    val screen = readyMap.projection.toScreenLocation(point)
                    val hit = readyMap.queryRenderedFeatures(screen, CIRCLES_ID).firstOrNull()
                    select(hit?.getStringProperty("id"))
                    true
                }
                map = readyMap
                style = readyStyle
            },
        )
        LaunchedEffect(map, style, pins, selected) {
            val readyMap = map ?: return@LaunchedEffect
            val readyStyle = style ?: return@LaunchedEffect
            readyStyle.getSourceAs<GeoJsonSource>(SOURCE_ID)?.setGeoJson(pins.toFeatures(selected))
            if (!fitted) {
                fitted = true
                val bounds = MapPins.bounds(pins)
                if (bounds != null) {
                    readyMap.moveCamera(
                        CameraUpdateFactory.newLatLngBounds(
                            LatLngBounds.from(bounds.north, bounds.east, bounds.south, bounds.west),
                            0,
                        ),
                    )
                } else {
                    val center = MapPins.DEFAULT_CENTER
                    readyMap.moveCamera(CameraUpdateFactory.newLatLngZoom(MlLatLng(center.latitude, center.longitude), 10.0))
                }
            }
        }
        Attribution(Modifier.align(Alignment.TopEnd))
        if (failed) NeedsInternetNote(Modifier.align(Alignment.Center))
    }
}

@Composable
actual fun PinPicker(start: LatLng?, onPick: (LatLng) -> Unit, modifier: Modifier) {
    var map by remember { mutableStateOf<MapLibreMap?>(null) }
    var failed by remember { mutableStateOf(false) }

    Box(modifier) {
        StyledMap(
            Modifier.fillMaxSize(),
            onFailed = { failed = it },
            onReady = { readyMap, _ ->
                val center = start ?: MapPins.DEFAULT_CENTER
                readyMap.moveCamera(
                    CameraUpdateFactory.newCameraPosition(
                        CameraPosition.Builder()
                            .target(MlLatLng(center.latitude, center.longitude))
                            .zoom(if (start != null) 16.0 else 10.0)
                            .build(),
                    ),
                )
                map = readyMap
            },
        )
        // The crosshair: the pin goes under the middle of the map.
        Box(Modifier.align(Alignment.Center).size(24.dp).background(MaterialTheme.colorScheme.primary.copy(alpha = 0.35f), CircleShape))
        Box(Modifier.align(Alignment.Center).size(6.dp).background(MaterialTheme.colorScheme.primary, CircleShape))
        Button(
            onClick = {
                map?.cameraPosition?.target?.let { onPick(LatLng(it.latitude, it.longitude)) }
            },
            enabled = map != null,
            modifier = Modifier.align(Alignment.BottomCenter).padding(16.dp),
        ) { Text(stringResource(Res.string.map_use_spot)) }
        Attribution(Modifier.align(Alignment.TopEnd))
        if (failed) NeedsInternetNote(Modifier.align(Alignment.TopCenter).padding(top = 8.dp))
    }
}
