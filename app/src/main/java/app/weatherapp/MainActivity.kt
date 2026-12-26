package app.weatherapp

import android.Manifest
import android.content.pm.PackageManager
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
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

val Bg = Color(0xFF1B1B1F)
val Gold = Color(0xFFF5B942)
val GoldDim = Color(0xFFC9A45C)
val Blue = Color(0xFF5AA9E6)
val Grey = Color(0xFFAAAAAA)

data class DayF(val label: String, val high: Int, val low: Int, val cond: String,
                val popPct: Int, val precipInPerDay: Double, val isSnow: Boolean)
data class Wx(val place: String, val temp: Int, val feels: Int, val high: Int, val low: Int,
              val humidity: Int, val dewPoint: Int, val pressure: Int, val visibilityMi: Double,
              val windMph: Int, val gustMph: Int, val windDir: String, val cond: String,
              val desc: String, val popPct: Int, val precipInPerDay: Double, val isSnow: Boolean,
              val aqi: String, val days: List<DayF>, val hourlyTemps: List<Int>, val units: String = "imperial")

fun getJson(url: String): JSONObject {
    val c = URL(url).openConnection() as HttpURLConnection
    c.connectTimeout = 10000; c.readTimeout = 10000
    return JSONObject(c.inputStream.bufferedReader().readText())
}
fun Wx.imp() = units == "imperial"
fun Wx.tU() = if (imp()) "°F" else "°C"
fun Wx.wU() = if (imp()) "MPH" else "KM/H"
fun dirName(deg: Double): String {
    val dirs = listOf("N","NE","E","SE","S","SW","W","NW")
    return dirs[((deg / 45).roundToInt() % 8 + 8) % 8]
}
fun dewPoint(temp: Double, rh: Int, imperial: Boolean): Int { // Magnus, computed on-device (not in OpenWeather 2.5)
    val tc = if (imperial) (temp - 32) * 5 / 9 else temp
    val a = 17.27; val b = 237.7
    val alpha = (a * tc) / (b + tc) + ln(rh / 100.0)
    val dpC = (b * alpha) / (a - alpha)
    return if (imperial) (dpC * 9 / 5 + 32).roundToInt() else dpC.roundToInt()
}

data class Resort(val name: String, val lat: Double, val lon: Double, val baseFt: Int)
val RESORTS = listOf(
    Resort("Northstar", 39.2746, -120.1211, 6330),
    Resort("Palisades Tahoe", 39.1967, -120.2358, 6200),
    Resort("Sugar Bowl", 39.3044, -120.3358, 6883),
    Resort("Boreal", 39.3319, -120.3508, 7200),
    Resort("Heavenly", 38.9353, -119.9400, 6540),
    Resort("Kirkwood", 38.6838, -120.0654, 7800),
    Resort("Sierra-at-Tahoe", 38.8004, -120.0808, 6640),
    Resort("Diamond Peak", 39.2536, -119.9233, 6700),
)
// Pro tier: Ski Pack is the hero paid feature. Billing (Google Play) plugs in
// at Play launch; until then the pack is open (beta). One flag flips the gate.
object Pro { const val BILLING_ENABLED = false }

object Api {
    private val key get() = BuildConfig.OPENWEATHER_API_KEY
    val hasKey get() = key.isNotBlank()
    private const val B = "https://api.openweathermap.org"

    suspend fun load(lat: Double, lon: Double, fallbackName: String, units: String = "imperial"): Wx = withContext(Dispatchers.IO) {
        val imp = units == "imperial"
        val cur = getJson("$B/data/2.5/weather?lat=$lat&lon=$lon&units=$units&appid=$key")
        val fc = getJson("$B/data/2.5/forecast?lat=$lat&lon=$lon&units=$units&appid=$key")
        var aqi = "--"
        try {
            val aq = getJson("$B/data/2.5/air_pollution?lat=$lat&lon=$lon&appid=$key")
            val idx = aq.getJSONArray("list").getJSONObject(0).getJSONObject("main").getInt("aqi")
            aqi = listOf("--","Good","Fair","Moderate","Poor","Very Poor")[idx]
        } catch (e: Exception) { /* keep -- */ }

        val m = cur.getJSONObject("main"); val w0 = cur.getJSONArray("weather").getJSONObject(0)
        val temp = m.getDouble("temp")
        val cond = w0.getString("main")
        val isSnowNow = cond.equals("Snow", true)
        // daily aggregates from 3h forecast
        val byDay = linkedMapOf<String, MutableList<JSONObject>>()
        val list = fc.getJSONArray("list")
        for (i in 0 until list.length()) {
            val it = list.getJSONObject(i)
            byDay.getOrPut(it.getString("dt_txt").substring(0, 10)) { mutableListOf() }.add(it)
        }
        val dayNames = listOf("SUN","MON","TUE","WED","THU","FRI","SAT")
        val days = byDay.entries.take(7).mapIndexed { idx, (date, items) ->
            var hi = Double.MIN_VALUE; var lo = Double.MAX_VALUE; var pop = 0.0
            var rainMm = 0.0; var snowMm = 0.0; var snowW = 0.0; var rainW = 0.0; var c = "Clear"
            for (it in items) {
                val mm = it.getJSONObject("main")
                hi = max(hi, mm.getDouble("temp_max")); lo = min(lo, mm.getDouble("temp_min"))
                pop = max(pop, it.optDouble("pop", 0.0))
                rainMm += it.optJSONObject("rain")?.optDouble("3h", 0.0) ?: 0.0
                snowMm += it.optJSONObject("snow")?.optDouble("3h", 0.0) ?: 0.0
                // Type by TEMPERATURE-WEIGHTED volume, not raw volume: snow falls
                // at/below freezing, rain above it. Raw-volume majority mislabels
                // Tahoe days (warm wet evening outweighs a snowy cold day).
                val entryTempC = (mm.getDouble("temp") - 32) * 5 / 9
                val vol = (it.optJSONObject("rain")?.optDouble("3h", 0.0) ?: 0.0) +
                          (it.optJSONObject("snow")?.optDouble("3h", 0.0) ?: 0.0)
                if (vol > 0) { if (entryTempC <= 1.0) snowW += vol else rainW += vol }
                if (it.getString("dt_txt").substring(11, 13) == "12") c = it.getJSONArray("weather").getJSONObject(0).getString("main")
            }
            val cal = java.util.Calendar.getInstance()
            val parts = date.split("-").map { it.toInt() }
            cal.set(parts[0], parts[1] - 1, parts[2])
            DayF(if (idx == 0) "TODAY" else dayNames[cal.get(java.util.Calendar.DAY_OF_WEEK) - 1],
                hi.roundToInt(), lo.roundToInt(), c, (pop * 100).roundToInt(),
                if (imp) (rainMm + snowMm) / 25.4 else rainMm + snowMm, snowW >= rainW)
        }
        val today = days.firstOrNull()
        val hourly = (0 until min(8, list.length())).map { list.getJSONObject(it).getJSONObject("main").getDouble("temp").roundToInt() }
        Wx(
            place = cur.optString("name", fallbackName).ifBlank { fallbackName },
            temp = temp.roundToInt(), feels = m.getDouble("feels_like").roundToInt(),
            high = m.getDouble("temp_max").roundToInt(), low = m.getDouble("temp_min").roundToInt(),
            humidity = m.getInt("humidity"), dewPoint = dewPoint(temp, m.getInt("humidity"), imp),
            pressure = m.getInt("pressure"),
            visibilityMi = cur.optDouble("visibility", -1.0).let { if (it < 0) -1.0 else if (imp) it / 1609.34 else it / 1000.0 },
            windMph = cur.getJSONObject("wind").getDouble("speed").let { if (imp) it.roundToInt() else (it * 3.6).roundToInt() },
            gustMph = cur.getJSONObject("wind").optDouble("gust", Double.NaN).let { if (it.isNaN()) 0 else if (imp) it.roundToInt() else (it * 3.6).roundToInt() },
            windDir = dirName(cur.getJSONObject("wind").optDouble("deg", 0.0)),
            cond = cond, desc = w0.getString("description").replaceFirstChar { it.uppercase() },
            popPct = today?.popPct ?: 0, precipInPerDay = today?.precipInPerDay ?: 0.0,
            isSnow = today?.isSnow ?: isSnowNow, aqi = aqi, days = days, hourlyTemps = hourly, units = units)
    }

    data class City(val name: String, val sub: String, val lat: Double, val lon: Double)
    suspend fun searchCities(q: String): List<City> = withContext(Dispatchers.IO) {
        val c = URL("$B/geo/1.0/direct?q=${URLEncoder.encode(q, "UTF-8")}&limit=5&appid=$key").openConnection() as HttpURLConnection
        val txt = c.inputStream.bufferedReader().readText()
        val arr = org.json.JSONArray(txt)
        (0 until arr.length()).map { i ->
            val o = arr.getJSONObject(i)
            City(o.getString("name"),
                listOfNotNull(o.optString("state").takeIf { it.isNotBlank() }, o.getString("country")).joinToString(", "),
                o.getDouble("lat"), o.getDouble("lon"))
        }
    }
}

// ---------- UI ----------
@Composable fun PanelRow(k: String, v: String, highlight: Boolean = false) {
    if (highlight) {
        Row(Modifier.fillMaxWidth().background(Gold, RoundedCornerShape(50)).padding(horizontal = 16.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.SpaceBetween) {
            Text(k, color = Color.Black, fontWeight = FontWeight.Bold, fontSize = 15.sp)
            Text(v, color = Color.Black, fontWeight = FontWeight.Bold, fontSize = 15.sp)
        }
    } else {
        Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.SpaceBetween) {
            Text(k, color = GoldDim, fontSize = 14.sp); Text(v, color = Color.White, fontSize = 14.sp)
        }
        HorizontalDivider(color = Color(0xFF3A3527))
    }
}

@Composable fun WeekGraph(values: List<Double>, axisMax: String, filled: Boolean) {
    val labels = listOf("TODAY","SAT","SUN","MON","TUE","WED","THU")
    Row(Modifier.fillMaxWidth()) {
        Column(Modifier.weight(1f)) {
            Canvas(Modifier.fillMaxWidth().height(90.dp)) {
                if (values.size < 2) return@Canvas
                val maxV = (values.maxOrNull() ?: 1.0).coerceAtLeast(0.01)
                val pts = values.mapIndexed { i, v ->
                    Offset(size.width * i / (values.size - 1), size.height - (v / maxV).toFloat() * (size.height - 12) - 6)
                }
                // Smooth curve through the points (Catmull-Rom -> cubic Bezier):
                // no straight segments or sharp corners, as in the reference app.
                fun smoothPath(): Path {
                    val path = Path()
                    path.moveTo(pts[0].x, pts[0].y)
                    for (i in 0 until pts.size - 1) {
                        val p0 = pts[max(0, i - 1)]; val p1 = pts[i]; val p2 = pts[i + 1]; val p3 = pts[min(pts.size - 1, i + 2)]
                        path.cubicTo(
                            p1.x + (p2.x - p0.x) / 6f, p1.y + (p2.y - p0.y) / 6f,
                            p2.x - (p3.x - p1.x) / 6f, p2.y - (p3.y - p1.y) / 6f,
                            p2.x, p2.y)
                    }
                    return path
                }
                if (filled) {
                    val p = smoothPath().apply { lineTo(pts.last().x, size.height); lineTo(pts[0].x, size.height); close() }
                    drawPath(p, Blue)
                } else {
                    drawPath(smoothPath(), Gold, style = Stroke(3f))
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                labels.take(values.size).forEach { Text(it, color = GoldDim, fontSize = 10.sp) }
            }
        }
        Text(axisMax, color = GoldDim, fontSize = 10.sp, modifier = Modifier.padding(start = 6.dp))
    }
}

@Composable fun ScrubberToggle(week: Boolean, onToggle: (Boolean) -> Unit, dayIdx: Int, onDay: (Int) -> Unit, dayCount: Int) {
    if (week && dayCount > 1) {
        Slider(value = dayIdx.toFloat(), onValueChange = { onDay(it.roundToInt()) },
            valueRange = 0f..(dayCount - 1).toFloat(), steps = dayCount - 2,
            colors = SliderDefaults.colors(thumbColor = Gold, activeTrackColor = Gold))
    }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center, modifier = Modifier.fillMaxWidth()) {
        Text("DAY", color = if (!week) Gold else Grey, fontSize = 13.sp)
        Switch(checked = week, onCheckedChange = onToggle, modifier = Modifier.padding(horizontal = 8.dp),
            colors = SwitchDefaults.colors(checkedThumbColor = Gold))
        Text("WEEK", color = if (week) Gold else Grey, fontSize = 13.sp)
    }
}

@Composable fun PrecipDisc(isSnow: Boolean, rateInPerDay: Double, modifier: Modifier = Modifier) {
    var t by remember { mutableStateOf(0L) }
    LaunchedEffect(Unit) { while (true) { withFrameMillis { t = it } } }
    val density = when { rateInPerDay <= 0.0 -> 0; rateInPerDay < 0.1 -> 12; rateInPerDay < 1.0 -> 30; else -> 60 }
    val speed = when { rateInPerDay < 0.1 -> 0.05f; rateInPerDay < 1.0 -> 0.12f; else -> 0.25f }
    Canvas(modifier.fillMaxWidth().height(300.dp)) {
        val cx = size.width / 2; val discY = size.height * 0.72f
        if (density > 0) {
            for (i in 0 until density) {
                val seed = (i * 2654435761L)
                val x = ((seed ushr 8) % 1000) / 1000f * size.width
                val fall = (((t / 16) * speed) + (seed % 500)) % 500 / 500f
                val y = fall * discY
                if (isSnow) drawCircle(Color(0xFFBFE3FF), radius = 5f + (seed % 5), center = Offset(x, y))
                else drawRoundRect(Color(0xFF6FC1FF), topLeft = Offset(x, y), size = androidx.compose.ui.geometry.Size(6f, 26f), cornerRadius = androidx.compose.ui.geometry.CornerRadius(3f))
            }
        }
        // floating disc: cap + dark underside (no card box, as in the reference)
        val capColor = if (isSnow || rateInPerDay <= 0.0) Color.White else Blue
        drawOval(capColor, topLeft = Offset(cx - size.width * 0.38f, discY - 16), size = androidx.compose.ui.geometry.Size(size.width * 0.76f, 32f))
        val under = Path().apply {
            moveTo(cx - size.width * 0.38f, discY + 4); lineTo(cx + size.width * 0.38f, discY + 4)
            lineTo(cx + size.width * 0.16f, discY + 64); lineTo(cx, discY + 44); lineTo(cx - size.width * 0.12f, discY + 70); close()
        }
        drawPath(under, Color(0xFF0C0C0E))
    }
}

@Composable fun WindVane(windMph: Int, dirDeg: Float) {
    var t by remember { mutableStateOf(0L) }
    LaunchedEffect(Unit) { while (true) { withFrameMillis { t = it } } }
    Canvas(Modifier.fillMaxWidth().height(280.dp)) {
        val cx = size.width / 2; val cy = size.height / 2
        drawOval(Color.Black, topLeft = Offset(cx - 220, cy - 60), size = androidx.compose.ui.geometry.Size(440f, 120f), style = Stroke(5f))
        val ang = Math.toRadians((dirDeg + (t / 1000.0) * windMph * 2 % 360).toDouble())
        val dx = cos(ang).toFloat(); val dy = sin(ang).toFloat() * 0.4f
        drawLine(Gold, Offset(cx - dx * 150, cy - dy * 150), Offset(cx + dx * 150, cy + dy * 150), strokeWidth = 16f)
        val tip = Offset(cx + dx * 190, cy + dy * 190)
        drawCircle(Gold, radius = 26f, center = tip)
        drawCircle(Color.Black, radius = 22f, center = Offset(cx - 60, cy - 130))
        drawCircle(Color.Black, radius = 26f, center = Offset(cx + 90, cy - 118))
    }
}

@Composable fun UnitsToggle(units: String, onChange: (String) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(bottom = 4.dp), horizontalArrangement = Arrangement.Center) {
        Row(Modifier.background(Color(0xFF26262B), RoundedCornerShape(50)).padding(4.dp)) {
            for ((u, label) in listOf("imperial" to "°F  Imperial", "metric" to "°C  Metric")) {
                val sel = units == u
                Box(Modifier.background(if (sel) Gold else Color.Transparent, RoundedCornerShape(50))
                    .clickable { if (!sel) onChange(u) }.padding(horizontal = 18.dp, vertical = 7.dp)) {
                    Text(label, color = if (sel) Color.Black else Grey, fontSize = 13.sp,
                        fontWeight = if (sel) FontWeight.Bold else FontWeight.Normal)
                }
            }
        }
    }
}

@Composable fun MetricScaffold(onSearch: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxSize().background(Bg).padding(20.dp)) { content() }
}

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
    var lastTarget by remember { mutableStateOf<Triple<Double, Double, String>?>(null) }
    var skiData by remember { mutableStateOf<List<Pair<Resort, Wx>>?>(null) }
    fun loadLatLon(lat: Double, lon: Double, name: String) {
        lastTarget = Triple(lat, lon, name)
        val u = units
        scope.launch {
            error = null
            try { wx = Api.load(lat, lon, name, u) } catch (e: Exception) { error = "Couldn't load weather: ${e.message}" }
        }
    }
    fun loadFromGps() {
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
        SearchScreen(onPick = { c -> showSearch = false; saveCity(c.lat, c.lon, c.name); loadLatLon(c.lat, c.lon, c.name) },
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

    var week by remember { mutableStateOf(true) }
    var dayIdx by remember { mutableStateOf(0) }
    val pager = rememberPagerState(pageCount = { 5 })
    Column(Modifier.fillMaxSize().background(Bg)) {
        Row(Modifier.fillMaxWidth().padding(16.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text("GPS · ${w.place}", color = Color.White, fontSize = 15.sp, modifier = Modifier.clickable { saveGps(); loadFromGps() })
            Text("Search city", color = Gold, fontSize = 15.sp, modifier = Modifier.clickable { showSearch = true })
        }
        UnitsToggle(units) { onUnitsChange(it) }
        HorizontalPager(state = pager, modifier = Modifier.weight(1f)) { page ->
            when (page) {
                0 -> OverviewPage(w)
                1 -> TempPage(w, week, dayIdx, { week = it }, { dayIdx = it })
                2 -> PrecipPage(w, week, dayIdx, { week = it }, { dayIdx = it })
                3 -> AirPage(w, week, dayIdx, { week = it }, { dayIdx = it })
                else -> SkiPage(skiData, units) { r -> saveCity(r.lat, r.lon, r.name); loadLatLon(r.lat, r.lon, r.name) }
            }
        }
        Row(Modifier.fillMaxWidth().padding(10.dp), horizontalArrangement = Arrangement.Center) {
            repeat(5) { i -> Text(if (i == pager.currentPage) "●" else "○", color = Gold, modifier = Modifier.padding(horizontal = 4.dp)) }
        }
        Text("Live data · OpenWeatherMap", color = Grey, fontSize = 11.sp, modifier = Modifier.align(Alignment.CenterHorizontally).padding(bottom = 8.dp))
        LaunchedEffect(pager.currentPage) {
            if (pager.currentPage == 4 && skiData == null) {
                val u = units
                skiData = try {
                    RESORTS.map { r -> async { r to Api.load(r.lat, r.lon, r.name, u) } }.awaitAll()
                } catch (e: Exception) { emptyList() }
            }
        }
    }
}

@Composable fun OverviewPage(w: Wx) {
    MetricScaffold({}) {
        Spacer(Modifier.height(30.dp))
        Text("☁", fontSize = 90.sp, color = Color.White, modifier = Modifier.align(Alignment.CenterHorizontally))
        Text("${w.temp}", fontSize = 170.sp, color = Gold, fontWeight = FontWeight.ExtraBold, modifier = Modifier.align(Alignment.CenterHorizontally))
        Text(w.desc, color = Gold, fontSize = 26.sp, fontWeight = FontWeight.Bold, modifier = Modifier.align(Alignment.CenterHorizontally))
        Spacer(Modifier.height(24.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            w.days.forEach { d ->
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(d.label, color = GoldDim, fontSize = 10.sp)
                    Text(when (d.cond) { "Snow" -> "❄"; "Rain" -> "🌧"; "Clouds" -> "☁"; else -> "☀" }, fontSize = 16.sp)
                    Text("${d.high}", color = Gold, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                    Text("${d.low}", color = GoldDim, fontSize = 15.sp)
                }
            }
        }
    }
}

@Composable fun TempPage(w: Wx, week: Boolean, dayIdx: Int, onWeek: (Boolean) -> Unit, onDay: (Int) -> Unit) {
    val d = w.days.getOrNull(dayIdx)
    MetricScaffold({}) {
        Text(if (week && d != null) "${d.high}" else "${w.temp}", fontSize = 150.sp, color = Gold, fontWeight = FontWeight.ExtraBold,
            modifier = Modifier.align(Alignment.CenterHorizontally))
        Text("Temperature", color = Gold, fontSize = 24.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(8.dp))
        PanelRow("TEMPERATURE", "${w.temp}${w.tU()}", highlight = true)
        PanelRow("HIGH", "${if (week && d != null) d.high else w.high}${w.tU()}")
        PanelRow("LOW", "${if (week && d != null) d.low else w.low}${w.tU()}")
        PanelRow("FEELS LIKE", "${w.feels}${w.tU()}")
        PanelRow("HUMIDITY", "${w.humidity}%")
        PanelRow("DEW POINT", "${w.dewPoint}${w.tU()}")
        Spacer(Modifier.height(12.dp))
        if (week) WeekGraph(w.days.map { it.high.toDouble() }, w.tU(), filled = false)
        else WeekGraph(w.hourlyTemps.map { it.toDouble() }, w.tU(), filled = false)
        ScrubberToggle(week, onWeek, dayIdx, onDay, w.days.size)
    }
}

@Composable fun PrecipPage(w: Wx, week: Boolean, dayIdx: Int, onWeek: (Boolean) -> Unit, onDay: (Int) -> Unit) {
    val d = w.days.getOrNull(dayIdx)
    val rate = if (week && d != null) d.precipInPerDay else w.precipInPerDay
    val snow = if (week && d != null) d.isSnow else w.isSnow
    MetricScaffold({}) {
        PrecipDisc(isSnow = snow, rateInPerDay = rate)
        Text("Precipitation", color = Gold, fontSize = 24.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(8.dp))
        PanelRow("RATE", if (w.imp()) String.format("%.2f IN/DAY", rate) else String.format("%.1f MM/DAY", rate), highlight = true)
        PanelRow("CHANCE", "${if (week && d != null) d.popPct else w.popPct}%")
        PanelRow("TYPE", if (snow) "SNOW" else if (rate > 0) "RAIN" else "NONE")
        Spacer(Modifier.height(12.dp))
        WeekGraph(w.days.map { it.precipInPerDay }, if (w.imp()) "IN" else "MM", filled = true)
        ScrubberToggle(week, onWeek, dayIdx, onDay, w.days.size)
    }
}

@Composable fun AirPage(w: Wx, week: Boolean, dayIdx: Int, onWeek: (Boolean) -> Unit, onDay: (Int) -> Unit) {
    MetricScaffold({}) {
        WindVane(w.windMph, when (w.windDir) { "N" -> 270f; "NE" -> 315f; "E" -> 0f; "SE" -> 45f; "S" -> 90f; "SW" -> 135f; "W" -> 180f; else -> 225f })
        Text("Air", color = Gold, fontSize = 24.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(8.dp))
        PanelRow("WIND SPEED", "${w.windMph} ${w.wU()}", highlight = true)
        PanelRow("WIND GUST", if (w.gustMph > 0) "${w.gustMph} ${w.wU()}" else "--")
        PanelRow("WIND DIRECTION", w.windDir)
        PanelRow("VISIBILITY", if (w.visibilityMi >= 0) String.format("%.1f %s", w.visibilityMi, if (w.imp()) "MI" else "KM") else "--")
        PanelRow("PRESSURE", "${w.pressure} HPA")
        PanelRow("AQI", w.aqi)
        PanelRow("POLLEN", "--")
        Spacer(Modifier.height(12.dp))
        WeekGraph(w.days.map { it.high.toDouble() }, w.wU(), filled = false)
        ScrubberToggle(week, onWeek, dayIdx, onDay, w.days.size)
    }
}

@Composable fun SkiPage(data: List<Pair<Resort, Wx>>?, units: String, onOpen: (Resort) -> Unit) {
    Column(Modifier.fillMaxSize().background(Bg).padding(20.dp)) {
        Text("Ski Pack", color = Gold, fontSize = 24.sp, fontWeight = FontWeight.Bold)
        Text("Tahoe resorts · new snow is a 10:1 estimate from live precipitation", color = Grey, fontSize = 12.sp)
        Spacer(Modifier.height(14.dp))
        if (data == null) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = Gold) }
        } else {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                for ((r, w) in data) {
                    Column(Modifier.fillMaxWidth().clickable { onOpen(r) }.padding(vertical = 10.dp)) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(r.name, color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                            Text("${w.temp}${if (w.units == "imperial") "°F" else "°C"}", color = Gold, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                        }
                        val snowTxt = when {
                            w.precipInPerDay <= 0.0 -> "no new snow today"
                            w.isSnow -> "≈ new snow " + (if (w.units == "imperial") String.format("%.1f IN", w.precipInPerDay * 10) else String.format("%.0f CM", w.precipInPerDay * 10))
                            else -> "rain today — " + (if (w.units == "imperial") String.format("%.2f IN", w.precipInPerDay) else String.format("%.1f MM", w.precipInPerDay))
                        }
                        Text("base ${r.baseFt} FT · ${w.desc.lowercase()} · $snowTxt · wind ${w.windMph} ${if (w.units == "imperial") "MPH" else "KM/H"}",
                            color = Grey, fontSize = 13.sp)
                    }
                    Divider(color = Color(0xFF333333))
                }
                Spacer(Modifier.height(10.dp))
                Text("Tap a resort to open it as your place. Live data · OpenWeatherMap", color = Grey, fontSize = 11.sp)
            }
        }
    }
}

@Composable fun SearchScreen(onPick: (Api.City) -> Unit, onGps: () -> Unit, onBack: () -> Unit) {
    val scope = rememberCoroutineScope()
    var q by remember { mutableStateOf("") }
    var results by remember { mutableStateOf<List<Api.City>>(listOf()) }
    var searched by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxSize().background(Bg).padding(20.dp)) {
        OutlinedTextField(value = q, onValueChange = { q = it }, label = { Text("Search city or place") },
            singleLine = true, modifier = Modifier.fillMaxWidth(),
            colors = OutlinedTextFieldDefaults.colors(focusedTextColor = Color.White, unfocusedTextColor = Color.White))
        Button(onClick = { scope.launch { searched = true; results = try { Api.searchCities(q) } catch (e: Exception) { listOf() } } },
            colors = ButtonDefaults.buttonColors(containerColor = Gold, contentColor = Color.Black),
            modifier = Modifier.padding(top = 10.dp).fillMaxWidth()) { Text("Search") }
        Text("⌖ Use my location", color = Color.White, fontSize = 17.sp,
            modifier = Modifier.padding(vertical = 16.dp).clickable { onGps() })
        if (searched && results.isEmpty()) Text("No places found. Check the spelling.", color = Grey)
        LazyColumn { items(results) { c ->
            Column(Modifier.fillMaxWidth().clickable { onPick(c) }.padding(vertical = 12.dp)) {
                Text(c.name, color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                Text(c.sub, color = Grey, fontSize = 13.sp)
            }
            HorizontalDivider(color = Color(0xFF3A3A40))
        } }
        TextButton(onClick = onBack) { Text("Back", color = Blue) }
    }
}
