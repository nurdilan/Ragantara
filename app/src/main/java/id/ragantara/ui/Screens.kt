@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package id.ragantara.ui

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.annotation.SuppressLint
import android.location.LocationManager
import android.os.Looper
import androidx.core.location.LocationManagerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.google.android.gms.location.*
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import id.ragantara.Activity
import id.ragantara.R
import id.ragantara.track.*
import id.ragantara.ui.theme.*
import kotlinx.coroutines.delay
import java.text.DateFormat
import java.util.Date
import kotlin.math.cos

private val sports = listOf("run" to R.string.run, "ride" to R.string.ride, "walk" to R.string.walk, "hike" to R.string.hike)
private val visibilities = listOf("followers" to R.string.followers, "everyone" to R.string.everyone, "only_me" to R.string.only_me)

@Composable
internal fun Page(content: @Composable ColumnScope.() -> Unit) = Column(
    Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp),
    verticalArrangement = Arrangement.spacedBy(16.dp), content = content)

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Choices(options: List<Pair<String, Int>>, selected: String, onPick: (String) -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        options.forEach { (key, label) ->
            FilterChip(selected == key, { onPick(key) }, { Text(stringResource(label)) })
        }
    }
}

@Composable
fun Feed(activities: List<Activity>, onRecord: () -> Unit, onOpen: (String) -> Unit) {
    if (activities.isEmpty()) {
        EmptyState(stringResource(R.string.empty_title), stringResource(R.string.empty_body),
            stringResource(R.string.record), onRecord)
        return
    }
    LazyColumn(Modifier.fillMaxSize()) {
        items(activities, key = { it.id }) { a ->
            Column(Modifier.fillMaxWidth().clickable { onOpen(a.id) }.padding(24.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(a.title, style = MaterialTheme.typography.titleLarge)
                Text(DateFormat.getDateTimeInstance().format(Date(a.startedAt)))
                Text("${km(a.distanceM)} · ${clock(a.movingMs)}")
            }
            HorizontalDivider()
        }
    }
}

@Composable
fun Record(defaultVisibility: String, onSave: (Activity) -> Unit) {
    val context = LocalContext.current
    val session by Recorder.state.collectAsState()
    var sport by rememberSaveable { mutableStateOf("run") }
    var finishing by rememberSaveable { mutableStateOf(false) }
    var denied by rememberSaveable { mutableStateOf(false) }
    var tick by remember { mutableLongStateOf(0L) }
    LaunchedEffect(session.phase) {
        while (session.phase == Phase.RECORDING) { delay(1000); tick++ }
    }
    val service = Intent(context, RecordService::class.java)
    fun granted() = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) ==
        PackageManager.PERMISSION_GRANTED
    fun begin() {
        if (session.phase == Phase.PAUSED) Recorder.resume() else Recorder.start(sport)
        ContextCompat.startForegroundService(context, service)
    }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        denied = !granted()
        if (!denied) begin()
    }
    fun request() {
        if (granted()) { denied = false; begin(); return }
        val wanted = mutableListOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)
        if (Build.VERSION.SDK_INT >= 33) wanted += Manifest.permission.POST_NOTIFICATIONS
        ask.launch(wanted.toTypedArray())
    }

    if (finishing) {
        SaveForm(session, defaultVisibility, onBack = { finishing = false }, onDiscard = { Recorder.clear(); finishing = false }) {
            onSave(it); Recorder.clear(); finishing = false
        }
        return
    }

    // posisi sebelum mulai: untuk peta dan status "GPS siap"
    var fix by remember { mutableStateOf<android.location.Location?>(null) }
    var allowed by remember { mutableStateOf(granted()) }
    var locationOn by remember { mutableStateOf(true) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle, session.phase, allowed) {
        val client = LocationServices.getFusedLocationProviderClient(context)
        val callback = object : LocationCallback() {
            override fun onLocationResult(result: LocationResult) { fix = result.lastLocation }
        }
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                allowed = granted()
                locationOn = LocationManagerCompat.isLocationEnabled(
                    context.getSystemService(LocationManager::class.java))
                if (allowed && session.phase == Phase.IDLE) listen(client, callback)
            }
            if (event == Lifecycle.Event.ON_PAUSE) client.removeLocationUpdates(callback)
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer); client.removeLocationUpdates(callback) }
    }

    val moving = remember(tick, session) { session.movingMs() }
    val meters = distance(session.points)
    val last = session.points.lastOrNull()
    val here = if (session.phase == Phase.IDLE) fix?.let { it.latitude to it.longitude }
               else last?.let { it.lat to it.lng }
    Column(Modifier.fillMaxSize()) {
        RouteMap(session.points, here, follow = true, Modifier.fillMaxWidth().weight(1f)) {
            RouteShape(session.points)
        }
        Column(Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (session.phase == Phase.IDLE) {
                Choices(sports, sport) { sport = it }
                if (!locationOn) {
                    Text(stringResource(R.string.location_off))
                    TextButton({ context.startActivity(Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS)) }) {
                        Text(stringResource(R.string.open_settings))
                    }
                } else if (allowed) {
                    val good = fix?.let { it.hasAccuracy() && it.accuracy <= 30f } == true
                    Text(stringResource(if (good) R.string.gps_ready else R.string.finding_gps))
                }
            }
            StatBlock(stringResource(R.string.time), clock(moving), large = true)
            Row(horizontalArrangement = Arrangement.spacedBy(32.dp)) {
                StatBlock(stringResource(R.string.distance), km(meters))
                StatBlock(stringResource(R.string.pace), pace(moving, meters))
            }
            if (session.phase == Phase.RECORDING && session.points.isEmpty()) Text(stringResource(R.string.finding_gps))
            if (denied) {
                Text(stringResource(R.string.denied))
                TextButton({
                    context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                        Uri.parse("package:${context.packageName}")))
                }) { Text(stringResource(R.string.open_settings)) }
            }
            val big = Modifier.fillMaxWidth().height(72.dp)
            when (session.phase) {
                Phase.IDLE -> PrimaryButton(stringResource(R.string.start), ::request, big)
                Phase.RECORDING -> PrimaryButton(stringResource(R.string.pause),
                    { Recorder.pause(); context.stopService(service) }, big)
                Phase.PAUSED -> {
                    PrimaryButton(stringResource(R.string.resume), ::request, big)
                    OutlinedButton({ finishing = true }, big) { Text(stringResource(R.string.finish)) }
                }
            }
        }
    }
}

@SuppressLint("MissingPermission") // dipanggil hanya bila izin sudah ada
private fun listen(client: FusedLocationProviderClient, callback: LocationCallback) {
    val request = LocationRequest.Builder(Priority.PRIORITY_HIGH_ACCURACY, 2000).build()
    client.requestLocationUpdates(request, callback, Looper.getMainLooper())
}

@Composable
private fun SaveForm(s: Session, initial: String, onBack: () -> Unit, onDiscard: () -> Unit, onSave: (Activity) -> Unit) {
    val fallback = stringResource(R.string.default_title)
    var title by rememberSaveable { mutableStateOf("") }
    var description by rememberSaveable { mutableStateOf("") }
    var visibility by rememberSaveable { mutableStateOf(initial) }
    var confirm by rememberSaveable { mutableStateOf(false) }
    androidx.activity.compose.BackHandler(onBack = onBack)
    Page {
        if (s.points.size < 2) Text(stringResource(R.string.no_route_warning), color = MaterialTheme.colorScheme.error)
        OutlinedTextField(title, { title = it.take(120) }, Modifier.fillMaxWidth(), label = { Text(stringResource(R.string.title)) })
        OutlinedTextField(description, { description = it.take(2000) }, Modifier.fillMaxWidth(),
            label = { Text(stringResource(R.string.description)) }, minLines = 3)
        Choices(visibilities, visibility) { visibility = it }
        PrimaryButton(stringResource(R.string.save), {
            onSave(Activity(sport = s.sport, title = title.trim().ifEmpty { fallback }, description = description.trim(),
                visibility = visibility, startedAt = s.startedAt, movingMs = s.movingMs(), points = s.points,
                elapsedMs = System.currentTimeMillis() - s.startedAt))
        }, Modifier.fillMaxWidth())
        TextButton(onBack) { Text(stringResource(R.string.back)) }
        TextButton({ confirm = true }) { Text(stringResource(R.string.discard), color = MaterialTheme.colorScheme.error) }
    }
    if (confirm) Confirm(stringResource(R.string.discard_ask), stringResource(R.string.discard), { confirm = false }, onDiscard)
}

@Composable
private fun Confirm(text: String, action: String, onCancel: () -> Unit, onYes: () -> Unit) = AlertDialog(
    onDismissRequest = onCancel, text = { Text(text) },
    confirmButton = { TextButton(onYes) { Text(action) } },
    dismissButton = { TextButton(onCancel) { Text(stringResource(R.string.cancel)) } })

@Composable
fun Detail(a: Activity, zones: List<Zone>, onBack: () -> Unit, onVisibility: (String) -> Unit,
           social: @Composable () -> Unit, onEdit: (String, String) -> Unit, onDelete: () -> Unit) {
    var confirm by rememberSaveable { mutableStateOf(false) }
    var asOthers by rememberSaveable { mutableStateOf(false) }
    var editing by rememberSaveable { mutableStateOf(false) }
    var title by rememberSaveable(a.id) { mutableStateOf(a.title) }
    var description by rememberSaveable(a.id) { mutableStateOf(a.description) }
    val shown = remember(a.points, zones, asOthers) { if (asOthers) publicRoute(a.points, zones) else a.points }
    Page {
        TextButton(onBack) { Text(stringResource(R.string.back)) }
        if (editing) {
            OutlinedTextField(title, { title = it.take(120) }, Modifier.fillMaxWidth(),
                label = { Text(stringResource(R.string.title)) })
            OutlinedTextField(description, { description = it.take(2000) }, Modifier.fillMaxWidth(),
                label = { Text(stringResource(R.string.description)) }, minLines = 3)
            PrimaryButton(stringResource(R.string.save), { editing = false; onEdit(title.trim(), description.trim()) },
                Modifier.fillMaxWidth(), enabled = title.isNotBlank())
            TextButton({ editing = false; title = a.title; description = a.description }) {
                Text(stringResource(R.string.cancel))
            }
        } else {
            Text(a.title, style = MaterialTheme.typography.headlineMedium)
            if (a.description.isNotEmpty()) Text(a.description)
            TextButton({ title = a.title; description = a.description; editing = true }) {
                Text(stringResource(R.string.edit))
            }
        }
        if (shown.size < 2) Text(stringResource(if (asOthers) R.string.route_hidden else R.string.no_route))
        else key(asOthers) {
            RouteMap(shown, null, follow = false, Modifier.fillMaxWidth().height(280.dp)) { RouteShape(shown) }
        }
        if (a.points.size > 1) FilterChip(asOthers, { asOthers = !asOthers }, { Text(stringResource(R.string.view_as_others)) })
        Text(stringResource(R.string.who_can_see), style = MaterialTheme.typography.labelMedium)
        Choices(visibilities, a.visibility, onVisibility)
        StatBlock(stringResource(R.string.distance), km(a.distanceM), large = true)
        StatBlock(stringResource(R.string.time), clock(a.movingMs))
        StatBlock(stringResource(R.string.pace), pace(a.movingMs, a.distanceM))
        StatBlock(stringResource(R.string.elevation),
            if (a.points.any { it.alt.isFinite() }) "${elevationGain(a.points).toInt()} m" else "--")
        social()
        TextButton({ confirm = true }) { Text(stringResource(R.string.delete), color = MaterialTheme.colorScheme.error) }
    }
    if (confirm) Confirm(stringResource(R.string.delete_ask), stringResource(R.string.delete), { confirm = false }, onDelete)
}

/** Bentuk rute tanpa peta dasar, dipakai saat peta tidak bisa dimuat. */
@Composable
internal fun RouteShape(points: List<Point>) {
    if (points.size < 2) return
    val color = MaterialTheme.colorScheme.primary
    Canvas(Modifier.fillMaxSize()) {
        val k = cos(Math.toRadians(points[0].lat))
        val xs = points.map { it.lng * k }
        val ys = points.map { it.lat }
        val span = maxOf(xs.max() - xs.min(), ys.max() - ys.min(), 1e-6)
        val scale = minOf(size.width, size.height) * 0.9 / span
        fun at(i: Int) = Offset(
            (size.width / 2 + (xs[i] - (xs.max() + xs.min()) / 2) * scale).toFloat(),
            (size.height / 2 - (ys[i] - (ys.max() + ys.min()) / 2) * scale).toFloat())
        for (i in 1 until points.size)
            if (points[i].seg == points[i - 1].seg) drawLine(color, at(i - 1), at(i), 4.dp.toPx())
    }
}

@Composable
fun You(name: String, activities: List<Activity>, onOpen: (String) -> Unit, onPassword: ((String) -> Unit)?,
        onPrivacy: () -> Unit, onSignOut: (() -> Unit)?, onDeleteAccount: () -> Unit) {
    var confirm by rememberSaveable { mutableStateOf(false) }
    var password by remember { mutableStateOf<String?>(null) }
    val weekAgo = System.currentTimeMillis() - 7 * 24 * 3_600_000L
    val week = activities.filter { it.startedAt >= weekAgo }
    Page {
        Text(name, style = MaterialTheme.typography.headlineMedium)
        StatBlock(stringResource(R.string.count), activities.size.toString())
        StatBlock(stringResource(R.string.distance), km(activities.sumOf { it.distanceM }), large = true)
        StatBlock(stringResource(R.string.last_7_days),
            "${km(week.sumOf { it.distanceM })} · ${clock(week.sumOf { it.movingMs })}")
        Text(stringResource(R.string.history), style = MaterialTheme.typography.titleLarge)
        if (activities.isEmpty()) Text(stringResource(R.string.empty_title))
        activities.take(50).forEach { a ->
            Column(Modifier.fillMaxWidth().clickable { onOpen(a.id) }.padding(vertical = 8.dp)) {
                Text(a.title)
                Text("${DateFormat.getDateInstance().format(Date(a.startedAt))} · ${km(a.distanceM)}",
                    style = MaterialTheme.typography.labelMedium)
            }
            HorizontalDivider()
        }
        OutlinedButton(onPrivacy) { Text(stringResource(R.string.privacy)) }
        if (onSignOut != null) {
            if (onPassword != null) {
                if (password == null) TextButton({ password = "" }) { Text(stringResource(R.string.change_password)) }
                password?.let { value ->
                    OutlinedTextField(value, { password = it }, Modifier.fillMaxWidth(), singleLine = true,
                        label = { Text(stringResource(R.string.new_password)) },
                        visualTransformation = PasswordVisualTransformation())
                    PrimaryButton(stringResource(R.string.save), { onPassword(value); password = null },
                        enabled = value.length >= 8)
                }
            }
            TextButton(onSignOut) { Text(stringResource(R.string.sign_out)) }
            TextButton({ confirm = true }) {
                Text(stringResource(R.string.delete_account), color = MaterialTheme.colorScheme.error)
            }
        }
    }
    if (confirm) Confirm(stringResource(R.string.delete_account_ask), stringResource(R.string.delete_account),
        { confirm = false }) { confirm = false; onDeleteAccount() }
}

private val radii = listOf("200" to R.string.radius_200, "500" to R.string.radius_500, "1000" to R.string.radius_1000)

@SuppressLint("MissingPermission") // lokasi diambil hanya setelah izin dicek
@Composable
fun Privacy(zones: List<Zone>, initialDefault: String, onBack: () -> Unit, onDefault: (String) -> Unit,
            onAdd: (Zone) -> Unit, onRemove: (Zone) -> Unit) {
    val context = LocalContext.current
    var visibility by rememberSaveable { mutableStateOf(initialDefault) }
    var radius by rememberSaveable { mutableStateOf("200") }
    var message by remember { mutableStateOf<Int?>(null) }

    fun locate() {
        message = R.string.finding_gps
        LocationServices.getFusedLocationProviderClient(context)
            .getCurrentLocation(Priority.PRIORITY_HIGH_ACCURACY, null)
            .addOnSuccessListener { here ->
                if (here == null || here.accuracy > 100f) message = R.string.location_weak
                else {
                    message = null
                    onAdd(Zone(java.util.UUID.randomUUID().toString(), here.latitude, here.longitude, radius.toInt()))
                }
            }
            .addOnFailureListener { message = R.string.location_weak }
    }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        if (it) locate() else message = R.string.denied
    }

    Page {
        TextButton(onBack) { Text(stringResource(R.string.back)) }
        Text(stringResource(R.string.privacy), style = MaterialTheme.typography.headlineMedium)
        Text(stringResource(R.string.default_visibility), style = MaterialTheme.typography.titleLarge)
        Choices(visibilities, visibility) { visibility = it; onDefault(it) }
        Text(stringResource(R.string.zones), style = MaterialTheme.typography.titleLarge)
        Text(stringResource(R.string.zones_help, END_RADIUS_M))
        zones.forEach { zone ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(stringResource(R.string.zone_row, zone.radiusM, zone.lat, zone.lng), Modifier.weight(1f))
                TextButton({ onRemove(zone) }) { Text(stringResource(R.string.delete)) }
            }
        }
        Choices(radii, radius) { radius = it }
        message?.let { Text(stringResource(it)) }
        PrimaryButton(stringResource(R.string.add_zone), {
            val permission = Manifest.permission.ACCESS_FINE_LOCATION
            if (ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED) locate()
            else ask.launch(permission)
        }, Modifier.fillMaxWidth())
    }
}
