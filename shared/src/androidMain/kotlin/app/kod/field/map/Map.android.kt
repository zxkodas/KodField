package app.kod.field.map

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import androidx.compose.foundation.background
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import app.kod.field.ui.KodTheme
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
private const val PINS_ID = "jobs-pins"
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

/** What a pin looks like: status container and content colours, and the ring colour when selected. */
private data class PinLook(val fill: Int, val text: Int, val ring: Int)

private fun pinKey(pin: MapPin, selected: Boolean, look: PinLook) = "pin:${pin.status.key}:${pin.window.substringBefore('–')}:$selected:${look.fill}"

/**
 * The pin is drawn into a bitmap (a rounded tag with the start time) instead of using a symbol
 * layer's text, which needs the style's glyph server and rendered garbled.
 */
private fun pinBitmap(density: Float, time: String, look: PinLook, selected: Boolean): Bitmap {
    val scale = if (selected) 1.2f else 1f
    val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = look.text
        textSize = 14f * density * scale
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        textAlign = Paint.Align.CENTER
    }
    val padX = 10f * density * scale
    val height = 30f * density * scale
    val ring = (if (selected) 3f else 2f) * density
    val width = textPaint.measureText(time) + 2 * padX
    val w = (width + 2 * ring).toInt()
    val h = (height + 2 * ring).toInt()
    val bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)
    val box = RectF(ring / 2, ring / 2, w - ring / 2, h - ring / 2)
    val radius = 8f * density
    canvas.drawRoundRect(box, radius, radius, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = look.fill })
    canvas.drawRoundRect(
        box, radius, radius,
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = look.ring
            style = Paint.Style.STROKE
            strokeWidth = ring
        },
    )
    val baseline = h / 2f - (textPaint.descent() + textPaint.ascent()) / 2
    canvas.drawText(time, w / 2f, baseline, textPaint)
    return bitmap
}

private fun List<MapPin>.toFeatures(selected: String?, keyOf: (MapPin, Boolean) -> String): FeatureCollection =
    FeatureCollection.fromFeatures(
        map { pin ->
            Feature.fromGeometry(Point.fromLngLat(pin.position.longitude, pin.position.latitude)).also {
                it.addStringProperty("id", pin.jobId)
                it.addStringProperty("icon", keyOf(pin, pin.jobId == selected))
                it.addNumberProperty("order", if (pin.jobId == selected) 1 else 0)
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
    val density = LocalContext.current.resources.displayMetrics.density
    val palette = KodTheme.status
    val ring = MaterialTheme.colorScheme.surface.toArgb()
    val dark = MaterialTheme.colorScheme.surface.luminance() < 0.5f
    fun lookFor(pin: MapPin) = palette.of(pin.status).let { PinLook(it.container.toArgb(), it.content.toArgb(), ring) }
    val keyFor = { pin: MapPin, sel: Boolean -> pinKey(pin, sel, lookFor(pin)) + dark }

    Box(modifier) {
        StyledMap(
            Modifier.fillMaxSize(),
            onFailed = { failed = it },
            onReady = { readyMap, readyStyle ->
                readyStyle.addSource(GeoJsonSource(SOURCE_ID))
                readyStyle.addLayer(
                    SymbolLayer(PINS_ID, SOURCE_ID).withProperties(
                        PropertyFactory.iconImage(Expression.get("icon")),
                        PropertyFactory.iconAllowOverlap(true),
                        PropertyFactory.iconIgnorePlacement(true),
                        PropertyFactory.symbolSortKey(Expression.get("order")),
                    ),
                )
                readyMap.addOnMapClickListener { point ->
                    val screen = readyMap.projection.toScreenLocation(point)
                    val hit = readyMap.queryRenderedFeatures(screen, PINS_ID).firstOrNull()
                    select(hit?.getStringProperty("id"))
                    true
                }
                map = readyMap
                style = readyStyle
            },
        )
        LaunchedEffect(map, style, pins, selected, dark) {
            val readyMap = map ?: return@LaunchedEffect
            val readyStyle = style ?: return@LaunchedEffect
            pins.forEach { pin ->
                for (isSel in listOf(false, true)) {
                    val key = keyFor(pin, isSel)
                    if (readyStyle.getImage(key) == null) {
                        readyStyle.addImage(key, pinBitmap(density, pin.window.substringBefore('–'), lookFor(pin), isSel))
                    }
                }
            }
            readyStyle.getSourceAs<GeoJsonSource>(SOURCE_ID)?.setGeoJson(pins.toFeatures(selected, keyFor))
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
