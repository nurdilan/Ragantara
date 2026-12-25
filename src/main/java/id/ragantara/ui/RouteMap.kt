package id.ragantara.ui

import android.content.Context
import android.view.MotionEvent
import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import id.ragantara.R
import id.ragantara.track.Point
import id.ragantara.ui.theme.LightPalette
import org.maplibre.android.MapLibre
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.geometry.LatLngBounds
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.MapLibreMapOptions
import org.maplibre.android.maps.MapView
import org.maplibre.android.maps.Style
import org.maplibre.android.style.layers.CircleLayer
import org.maplibre.android.style.layers.LineLayer
import org.maplibre.android.style.layers.PropertyFactory
import org.maplibre.android.style.sources.GeoJsonSource
import org.maplibre.geojson.Feature
import org.maplibre.geojson.FeatureCollection
import org.maplibre.geojson.MultiLineString
import org.maplibre.geojson.Point as GeoPoint

private const val STYLE = "https://tiles.openfreemap.org/styles/liberty"

/** Peta tidak menerima sentuhan supaya tidak berebut gulir dengan halaman. */
private class StillMapView(context: Context, options: MapLibreMapOptions) : MapView(context, options) {
    override fun dispatchTouchEvent(event: MotionEvent) = false
}

/**
 * Rute dan posisi di peta. follow = kamera mengikuti posisi; selain itu seluruh rute ditampilkan.
 * fallback dipakai bila gaya peta gagal dimuat (mis. offline).
 */
@Composable
fun RouteMap(points: List<Point>, current: Pair<Double, Double>?, follow: Boolean,
             modifier: Modifier = Modifier, fallback: @Composable () -> Unit) {
    val context = LocalContext.current
    var ready by remember { mutableStateOf<Pair<MapLibreMap, Style>?>(null) }
    var failed by remember { mutableStateOf(false) }
    val view = remember {
        MapLibre.getInstance(context)
        StillMapView(context, MapLibreMapOptions.createFromAttributes(context).textureMode(true)).apply {
            onCreate(null)
            addOnDidFailLoadingMapListener { failed = true }
            getMapAsync { map -> map.setStyle(STYLE) { style ->
                val color = LightPalette.accentText.toArgb() // peta selalu terang
                style.addSource(GeoJsonSource("route"))
                style.addSource(GeoJsonSource("here"))
                style.addLayer(LineLayer("route", "route").withProperties(
                    PropertyFactory.lineColor(color), PropertyFactory.lineWidth(4f)))
                style.addLayer(CircleLayer("here", "here").withProperties(
                    PropertyFactory.circleColor(color), PropertyFactory.circleRadius(7f)))
                ready = map to style
            } }
        }
    }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> view.onStart()
                Lifecycle.Event.ON_RESUME -> view.onResume()
                Lifecycle.Event.ON_PAUSE -> view.onPause()
                Lifecycle.Event.ON_STOP -> view.onStop()
                else -> {}
            }
        }
        lifecycle.addObserver(observer)
        onDispose {
            lifecycle.removeObserver(observer)
            view.onPause(); view.onStop(); view.onDestroy()
        }
    }
    LaunchedEffect(ready, points, current) {
        val (map, style) = ready ?: return@LaunchedEffect
        val lines = points.groupBy { it.seg }.values.filter { it.size > 1 }
            .map { segment -> segment.map { GeoPoint.fromLngLat(it.lng, it.lat) } }
        style.getSourceAs<GeoJsonSource>("route")?.setGeoJson(
            Feature.fromGeometry(MultiLineString.fromLngLats(lines)))
        val here = current?.let { Feature.fromGeometry(GeoPoint.fromLngLat(it.second, it.first)) }
        style.getSourceAs<GeoJsonSource>("here")?.setGeoJson(
            FeatureCollection.fromFeatures(listOfNotNull(here)))
        val spread = points.size > 1 &&
            (points.maxOf { it.lat } - points.minOf { it.lat } > 0.0005 ||
             points.maxOf { it.lng } - points.minOf { it.lng } > 0.0005)
        if (!follow && spread && view.width > 0) {
            val bounds = LatLngBounds.Builder()
            points.forEach { bounds.include(LatLng(it.lat, it.lng)) }
            map.moveCamera(CameraUpdateFactory.newLatLngBounds(bounds.build(), 64))
        } else {
            val target = current ?: points.lastOrNull()?.let { it.lat to it.lng }
            if (target != null) map.moveCamera(
                CameraUpdateFactory.newLatLngZoom(LatLng(target.first, target.second), 16.0))
        }
    }
    Column(modifier) {
        Box(Modifier.fillMaxWidth().weight(1f)) {
            if (failed) fallback() else AndroidView({ view }, Modifier.fillMaxSize())
        }
        Text(stringResource(if (failed) R.string.map_offline else R.string.map_credit),
            Modifier.padding(horizontal = 24.dp), style = MaterialTheme.typography.labelMedium)
    }
}
