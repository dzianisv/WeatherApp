package app.weatherapp

import android.Manifest
import android.content.pm.PackageManager
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.google.android.gms.tasks.CancellationTokenSource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import kotlin.math.*
// Activity + App shell (the screen composition).
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { MaterialTheme { App() } }
    }
}

@Composable fun App() {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var wx by remember { mutableStateOf<Wx?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var showSearch by remember { mutableStateOf(false) }
    val prefs = remember { ctx.getSharedPreferences("weatherapp", android.content.Context.MODE_PRIVATE) }
    var askedPerm by remember { mutableStateOf(prefs.getBoolean("onboarded", false)) }
    fun saveGps() { prefs.edit().putBoolean("onboarded", true).putString("mode", "gps").apply() }
    fun saveCity(lat: Double, lon: Double, name: String) {
        prefs.edit().putBoolean("onboarded", true).putString("mode", "city")
            .putFloat("lat", lat.toFloat()).putFloat("lon", lon.toFloat()).putString("name", name).apply()
    }

    var units by remember { mutableStateOf(prefs.getString("units", "imperial") ?: "imperial") }
    // Two slides (v0.5.39, Den): the one-screen weather, and the Ski
    // Pack back on its own slider screen as it was before.
    val pagerState = rememberPagerState(pageCount = { 2 })
    // Hour scrubber (v0.5.39, Den missed it): null = LIVE conditions;
    // a value = the hour slot the scene and precip block are showing.
    var scrubIdx by remember { mutableStateOf<Int?>(null) }
    var lastTarget by remember { mutableStateOf<Triple<Double, Double, String>?>(null) }
    var skiData by remember { mutableStateOf<List<Pair<Resort, Wx>>?>(null) }
    var isGps by remember { mutableStateOf(true) }
    var hourIdx by remember { mutableStateOf(0) }
    var skiNonce by remember { mutableStateOf(0) }
    fun loadLatLon(lat: Double, lon: Double, name: String) {
        lastTarget = Triple(lat, lon, name); hourIdx = 0; scrubIdx = null
        val u = units
        scope.launch {
            error = null
            try { wx = Api.load(lat, lon, name, u) } catch (e: Exception) { error = "Couldn't load weather: ${e.message}" }
        }
    }
    fun loadFromGps() {
        isGps = true
        try {
            val fused = LocationServices.getFusedLocationProviderClient(ctx)
            if (ContextCompat.checkSelfPermission(ctx, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED) {
                fused.getCurrentLocation(Priority.PRIORITY_BALANCED_POWER_ACCURACY, CancellationTokenSource().token)
                    .addOnSuccessListener { loc -> if (loc != null) loadLatLon(loc.latitude, loc.longitude, "Current location") else error = "Location unavailable" }
            }
        } catch (e: Exception) { error = "Location unavailable" }
    }
    fun onUnitsChange(u: String) {
        units = u
        skiData = null
        prefs.edit().putString("units", u).apply()
        val t = lastTarget
        if (t != null) loadLatLon(t.first, t.second, t.third)
        else if (prefs.getString("mode", "gps") == "city" && prefs.contains("lat")) {
            loadLatLon(prefs.getFloat("lat", 0f).toDouble(), prefs.getFloat("lon", 0f).toDouble(), prefs.getString("name", "") ?: "")
        } else loadFromGps()
    }
    val permLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { res ->
        if (res.values.any { it }) loadFromGps() else { /* denied: search fallback stays available */ }
    }

    if (!Api.hasKey) {
        Column(Modifier.fillMaxSize().background(Bg).padding(24.dp), verticalArrangement = Arrangement.Center) {
            Text("API key missing", color = Gold, fontSize = 24.sp, fontWeight = FontWeight.Bold)
            Text("This build has no OpenWeather key compiled in (CI secret OPENWEATHER_API_KEY is empty). Add the key and rebuild.",
                color = Color.White, modifier = Modifier.padding(top = 12.dp))
        }
        return
    }
    if (showSearch) {
        SearchScreen(onPick = { c -> showSearch = false; isGps = false; saveCity(c.lat, c.lon, c.name); loadLatLon(c.lat, c.lon, c.name) },
            onGps = { showSearch = false; saveGps(); loadFromGps() }, onBack = { showSearch = false })
        return
    }
    if (wx == null && error == null && !askedPerm) {
        // Permission primer (wireframe A)
        Column(Modifier.fillMaxSize().background(Bg).padding(24.dp), verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally) {
            Text("Weather where you are", color = Color.White, fontSize = 30.sp, fontWeight = FontWeight.Bold)
            Text("Your location is used only to show local weather. Nothing is stored or shared.",
                color = Grey, modifier = Modifier.padding(top = 12.dp))
            Button(onClick = { askedPerm = true; saveGps(); permLauncher.launch(arrayOf(Manifest.permission.ACCESS_COARSE_LOCATION, Manifest.permission.ACCESS_FINE_LOCATION)) },
                colors = ButtonDefaults.buttonColors(containerColor = Gold, contentColor = Color.Black),
                modifier = Modifier.padding(top = 24.dp).fillMaxWidth()) { Text("Use my location") }
            TextButton(onClick = { askedPerm = true; prefs.edit().putBoolean("onboarded", true).apply(); showSearch = true }) { Text("Choose a city instead", color = Blue) }
        }
        return
    }
    if (error != null && wx == null) {
        Column(Modifier.fillMaxSize().background(Bg).padding(24.dp), verticalArrangement = Arrangement.Center) {
            Text(error!!, color = Color.White)
            Button(onClick = { error = null; loadFromGps() }, modifier = Modifier.padding(top = 16.dp)) { Text("Retry") }
            TextButton(onClick = { showSearch = true }) { Text("Search a city", color = Blue) }
        }
        return
    }
    val w = wx ?: run {
        Column(Modifier.fillMaxSize().background(Bg), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
            CircularProgressIndicator(color = Gold)
        }
        LaunchedEffect(Unit) {
            if (askedPerm) {
                if (prefs.getString("mode", "gps") == "city" && prefs.contains("lat")) {
                    loadLatLon(prefs.getFloat("lat", 0f).toDouble(), prefs.getFloat("lon", 0f).toDouble(), prefs.getString("name", "") ?: "")
                } else if (ContextCompat.checkSelfPermission(ctx, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED) {
                    loadFromGps()
                } else {
                    permLauncher.launch(arrayOf(Manifest.permission.ACCESS_COARSE_LOCATION, Manifest.permission.ACCESS_FINE_LOCATION))
                }
            }
        }
        return
    }

    Column(Modifier.fillMaxSize().background(Bg).statusBarsPadding()) {
        // The top band: the current temperature always visible — the
        // sections below scroll, it stays. (Cheburashka himself lives
        // in the animated scene in the center of the Overview section,
        // Den, 2026-12-30 — not as a small corner sprite.)
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("${w.temp}${w.tU()}", color = Gold, fontSize = 32.sp, fontWeight = FontWeight.Bold)
                Text(w.desc, color = Color.White, fontSize = 12.sp)
                Text((if (isGps) "GPS · ${w.place}" else w.place) + "  ·  H ${w.high}° · L ${w.low}°", color = Grey, fontSize = 11.sp, modifier = Modifier.clickable { saveGps(); loadFromGps() })
            }
            Text("Search city", color = Gold, fontSize = 14.sp, modifier = Modifier.clickable { showSearch = true })
        }
        UnitsToggle(units) { onUnitsChange(it) }
        // Two slides (v0.5.39, Den): slide 1 is the ONE screen, NO
        // scroll — scene, hour slider, week strip, precipitation,
        // wind & air, all visible at once. Slide 2 is the Ski Pack on
        // its own slider screen again, as it was before. The header
        // (temperature always visible) and the toggle stay pinned.
        HorizontalPager(state = pagerState, modifier = Modifier.weight(1f)) { page ->
        if (page == 1) {
            SkiScreen(skiData, units, tempCOf(w), w.isSnow, embedded = true,
                onBack = { scope.launch { pagerState.animateScrollToPage(0) } },
                onRetry = { skiData = null; skiNonce++ },
                onOpen = { r -> isGps = false; saveCity(r.lat, r.lon, r.name); loadLatLon(r.lat, r.lon, r.name)
                    scope.launch { pagerState.animateScrollToPage(0) } })
        } else {
        BoxWithConstraints(Modifier.fillMaxSize().padding(horizontal = 20.dp)) {
            // Scene budget (v0.5.39): the ski grid left for its own
            // slide and the hour slider came back — fixed blocks now
            // measure ~325dp; budget 336 with an 88dp floor fits the
            // short emulator, tall phones hit the 400dp cap.
            val sceneH = (maxHeight - 336.dp).coerceIn(88.dp, 400.dp)
            Column(Modifier.fillMaxSize()) {
            val windMphEq = if (w.imp()) w.windMph.toFloat() else w.windMph / 1.609f
            val dirDeg = when (w.windDir) { "N" -> 270f; "NE" -> 315f; "E" -> 0f; "SE" -> 45f; "S" -> 90f; "SW" -> 135f; "W" -> 180f; else -> 225f }
            val windDirX = -cos(Math.toRadians(dirDeg.toDouble())).toFloat()
            // The hour slider (back, Den missed it): scrubbing picks
            // an hour slot and the scene, Cheburashka's outfit and
            // the precipitation block all follow that hour — the
            // drift depth accumulates up to it. LIVE = current
            // conditions, exactly as before. Formulas are the old
            // PrecipPage ones (rate = slot precip x8, depth = the
            // accumulated sum), so it behaves as Den remembers.
            val slots = if (w.slots.isNotEmpty()) w.slots else w.hours
            val nowIdx = if (slots.isEmpty()) 0 else {
                val h = java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY)
                slots.indexOfLast { it.dayIdx == 0 && it.hour <= h }.coerceAtLeast(0)
            }
            val slot = scrubIdx?.let { slots.getOrNull(it) }
            val daySnowCm = (if (w.imp()) slots.filter { it.dayIdx == 0 && it.isSnow }.sumOf { it.precip } * 25.4
                             else slots.filter { it.dayIdx == 0 && it.isSnow }.sumOf { it.precip }).toFloat()
            val liveDepthCm = if (w.isSnow) daySnowCm else 0f
            val effDepthCm = if (slot != null) {
                val upto = slots.take((scrubIdx ?: 0) + 1).filter { it.isSnow }.sumOf { it.precip }
                (if (w.imp()) upto * 25.4 else upto).toFloat()
            } else liveDepthCm
            val sceneSnow = slot?.isSnow ?: w.isSnow
            val sceneRate = slot?.let { it.precip * 8 } ?: w.precipInPerDay
            val sceneTempC = slot?.let { if (w.imp()) (it.temp - 32) * 5.0 / 9.0 else it.temp.toDouble() } ?: tempCOf(w)
            // Scrubbing glides: rate and temperature tween to the picked
            // moment instead of jumping.
            val animRate by animateFloatAsState(sceneRate.toFloat(), animationSpec = tween(450), label = "rate")
            val animTempC by animateFloatAsState(sceneTempC.toFloat(), animationSpec = tween(450), label = "tempC")
            val dayRain = slots.any { it.dayIdx == 0 && !it.isSnow && it.precip > 0.0 }
            val sceneMan = if (slot != null) daySnowCm >= 1f || effDepthCm >= 1f || dayRain else true
            PrecipDisc(isSnow = sceneSnow, rateInPerDay = animRate.toDouble(), depthCm = effDepthCm,
                windMph = windMphEq, windDirX = windDirX, manVisible = sceneMan,
                imperial = w.imp(), tempC = animTempC.toDouble(), modifier = Modifier.fillMaxWidth().height(sceneH))
            if (slots.isNotEmpty()) {
                Column(Modifier.fillMaxWidth().padding(top = 2.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        val lbl = slot?.let { "${it.dayLabel} ${it.dateLabel} · %02d:00".format(it.hour) } ?: "NOW"
                        val tmp = slot?.temp ?: w.temp
                        Text("$lbl · $tmp${w.tU()}", color = if (slot != null) Gold else Grey, fontSize = 15.sp,
                            fontWeight = FontWeight.Bold, modifier = Modifier.width(236.dp))
                        Spacer(Modifier.weight(1f))
                        if (slot != null) Text("LIVE", color = Gold, fontSize = 13.sp, fontWeight = FontWeight.Bold,
                            modifier = Modifier.clickable { scrubIdx = null })
                    }
                    TimelineSlider(slots = slots, value = scrubIdx ?: nowIdx,
                        onValue = { i -> scrubIdx = if (i == nowIdx) null else i },
                        modifier = Modifier.fillMaxWidth())
                }
            }
            Spacer(Modifier.height(6.dp))
            // The strip is the slider's day scale: equal segments,
            // inset to the track span, so each day tick lands exactly
            // on a segment edge. Explicit widths — NOT Modifier.weight
            // (see the TimelineSlider note).
            BoxWithConstraints(Modifier.fillMaxWidth()) {
            val segW = (maxWidth - 20.dp) / w.days.size.coerceAtLeast(1)
            Row(Modifier.fillMaxWidth().padding(horizontal = 10.dp)) {
                w.days.forEachIndexed { di, d ->
                    val sel = slot != null && slot.dayIdx == di
                    val colBg by animateColorAsState(if (sel) Gold.copy(alpha = 0.16f) else Color.Transparent, label = "dayhl")
                    Column(horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.width(segW).clip(RoundedCornerShape(8.dp)).background(colBg)
                            .clickable {
                                val noon = slots.indexOfFirst { it.dayIdx == di && it.hour >= 12 }
                                val target = if (noon >= 0) noon else slots.indexOfFirst { s -> s.dayIdx == di }
                                if (target >= 0) scrubIdx = if (target == nowIdx) null else target
                            }.padding(horizontal = 6.dp, vertical = 2.dp)) {
                        Text(d.label, color = GoldDim, fontSize = 10.sp)
                        Text(when { d.isSnow -> "❄"; d.cond == "Rain" -> "🌧"; d.cond == "Clouds" -> "☁"; else -> "☀" }, fontSize = 15.sp)
                        Text("${d.high}°", color = Gold, fontWeight = FontWeight.Medium, fontSize = 14.sp)
                        Text("${d.low}°", color = GoldDim, fontSize = 14.sp)
                    }
                }
            }
            }
            Spacer(Modifier.height(8.dp))
            CompactPrecip(w, effDepthCm, slot = slot)
            Spacer(Modifier.height(8.dp))
            CompactWindAir(w)
            }
        }
        }
        }
        Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), horizontalArrangement = Arrangement.Center) {
            for (i in 0..1) {
                Box(Modifier.padding(horizontal = 4.dp).size(8.dp)
                    .background(if (pagerState.currentPage == i) Gold else Grey, RoundedCornerShape(50))
                    .clickable { scope.launch { pagerState.animateScrollToPage(i) } })
            }
        }
        Text("Live data · OpenWeatherMap", color = Grey, fontSize = 11.sp, modifier = Modifier.align(Alignment.CenterHorizontally).padding(bottom = 8.dp))
        LaunchedEffect(skiNonce) {
            if (skiData == null) {
                val u = units
                skiData = try {
                    RESORTS.map { r -> async { r to Api.load(r.lat, r.lon, r.name, u) } }.awaitAll()
                } catch (e: Exception) { emptyList() }
            }
        }
    }
}
