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

val Bg = Color(0xFF1B1B1F)
val Gold = Color(0xFFF5B942)
val GoldDim = Color(0xFFC9A45C)
val Blue = Color(0xFF5AA9E6)
val Grey = Color(0xFFAAAAAA)

data class DayF(val label: String, val high: Int, val low: Int, val cond: String,
                val popPct: Int, val precipInPerDay: Double, val isSnow: Boolean, val windMax: Int)
data class HourSlot(val hour: Int, val temp: Int, val precip: Double, val isSnow: Boolean, val popPct: Int,
                    val dayIdx: Int = 0, val dayLabel: String = "")
data class Wx(val place: String, val temp: Int, val feels: Int, val high: Int, val low: Int,
              val humidity: Int, val dewPoint: Int, val pressure: Int, val visibilityMi: Double,
              val windMph: Int, val gustMph: Int, val windDir: String, val cond: String,
              val desc: String, val popPct: Int, val precipInPerDay: Double, val isSnow: Boolean,
              val aqi: String, val days: List<DayF>, val hourlyTemps: List<Int>, val hours: List<HourSlot>,
              val slots: List<HourSlot> = emptyList(), val units: String = "imperial")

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
        // daily aggregates from 3h forecast, grouped by the LOCATION's local
        // date (dt_txt is UTC — grouping by it shifts every day and mislabels
        // weekdays: local Sunday wore Monday's label).
        val tzOff = fc.getJSONObject("city").optInt("timezone", 0)
        fun localDateKey(dtSec: Long): String {
            val f = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US)
            f.timeZone = java.util.TimeZone.getTimeZone("UTC")
            return f.format(java.util.Date((dtSec + tzOff) * 1000))
        }
        fun localHour(dtSec: Long): Int = (((dtSec + tzOff) / 3600) % 24).toInt()
        val byDay = linkedMapOf<String, MutableList<JSONObject>>()
        val list = fc.getJSONArray("list")
        for (i in 0 until list.length()) {
            val it = list.getJSONObject(i)
            byDay.getOrPut(localDateKey(it.getLong("dt"))) { mutableListOf() }.add(it)
        }
        val dayNames = listOf("SUN","MON","TUE","WED","THU","FRI","SAT")
        val fcDays = byDay.entries.take(7).mapIndexed { idx, (date, items) ->
            var hi = Double.MIN_VALUE; var lo = Double.MAX_VALUE; var pop = 0.0; var wMax = 0.0
            var rainMm = 0.0; var snowMm = 0.0; var snowW = 0.0; var rainW = 0.0; var c = "Clear"
            var wTempSum = 0.0; var wVolSum = 0.0
            for (it in items) {
                val mm = it.getJSONObject("main")
                hi = max(hi, mm.getDouble("temp_max")); lo = min(lo, mm.getDouble("temp_min"))
                pop = max(pop, it.optDouble("pop", 0.0))
                wMax = max(wMax, it.getJSONObject("wind").getDouble("speed"))
                val r = it.optJSONObject("rain")?.optDouble("3h", 0.0) ?: 0.0
                val sn = it.optJSONObject("snow")?.optDouble("3h", 0.0) ?: 0.0
                rainMm += r; snowMm += sn
                // Type per slot from the provider's condition ID (6xx = snow,
                // 2xx-5xx = rain/thunderstorm), NOT from which volume bucket
                // the model filed the water under: on 2026-12-29 OpenWeather
                // bucketed a Sierra blizzard's whole day as rain{} while its
                // own conditions (and NWS: Heavy Snow, Blizzard Warning) said
                // snow. Volume split stays as the fallback for slots whose
                // condition carries no precipitation class.
                val wid = it.getJSONArray("weather").getJSONObject(0).optInt("id", 800)
                val v = r + sn
                when {
                    wid in 600..699 -> snowW += v
                    wid in 200..599 -> rainW += v
                    else -> { snowW += sn; rainW += r }
                }
                if (v > 0.0) {
                    val tC = if (imp) (mm.getDouble("temp") - 32.0) * 5.0 / 9.0 else mm.getDouble("temp")
                    wTempSum += tC * v; wVolSum += v
                }
                if (localHour(it.getLong("dt")) == 12) c = it.getJSONArray("weather").getJSONObject(0).getString("main")
            }
            // Cold override, rain->snow ONLY: a wet day whose precipitation
            // falls at a volume-weighted mean of <= 2.5 C is snow on the
            // ground whatever the model bucketed it as. Never flips snow to
            // rain, so the 2026-12-30 case (provider snow at +2..+3 C) is
            // untouched.
            var isSnowDay = snowW >= rainW
            if (!isSnowDay && wVolSum >= 2.0 && wTempSum / wVolSum <= 2.5) isSnowDay = true
            val cal = java.util.Calendar.getInstance()
            val parts = date.split("-").map { it.toInt() }
            cal.set(parts[0], parts[1] - 1, parts[2])
            date to DayF(dayNames[cal.get(java.util.Calendar.DAY_OF_WEEK) - 1],
                hi.roundToInt(), lo.roundToInt(), c, (pop * 100).roundToInt(),
                if (imp) (rainMm + snowMm) / 25.4 else rainMm + snowMm, isSnowDay,
                if (imp) wMax.roundToInt() else (wMax * 3.6).roundToInt())
        }
        // TODAY must be the location's actual today. Late in the evening the
        // forecast list no longer contains any of today's slots (the last one
        // starts 21:00 local), so the first forecast group is TOMORROW —
        // labeling it TODAY showed tomorrow's storm as today's rain
        // (2026-12-29, Zephyr Cove). When that happens, synthesize today
        // from the current-weather response and label forecast days by their
        // real weekday.
        val todayKey = localDateKey(System.currentTimeMillis() / 1000)
        val days = mutableListOf<DayF>()
        if (fcDays.firstOrNull()?.first != todayKey) {
            val r1 = cur.optJSONObject("rain")?.optDouble("1h", 0.0) ?: 0.0
            val s1 = cur.optJSONObject("snow")?.optDouble("1h", 0.0) ?: 0.0
            val wSpd = cur.getJSONObject("wind").getDouble("speed")
            days.add(DayF("TODAY", m.getDouble("temp_max").roundToInt(), m.getDouble("temp_min").roundToInt(),
                cond, if (r1 + s1 > 0.0) 100 else 0,
                if (imp) (r1 + s1) * 24.0 / 25.4 else (r1 + s1) * 24.0,
                isSnowNow || s1 > r1,
                if (imp) wSpd.roundToInt() else (wSpd * 3.6).roundToInt()))
        }
        days.addAll(fcDays.take(7 - days.size).mapIndexed { i, (_, d) ->
            if (i == 0 && fcDays.firstOrNull()?.first == todayKey) d.copy(label = "TODAY") else d })
        // Observed-now guard for TODAY: the live condition is ground truth
        // the model cannot overrule. If it is snowing NOW and today has
        // precipitation, today is a snow day even when the forecast model
        // filed it as rain (2026-12-30, Zephyr Cove: model said rain at
        // +8 C while NWS had a Blizzard Warning and it was snowing).
        if (days.isNotEmpty() && isSnowNow && !days[0].isSnow && days[0].precipInPerDay > 0.0) {
            days[0] = days[0].copy(isSnow = true)
        }
        val today = days.firstOrNull()
        val hourly = (0 until min(8, list.length())).map { list.getJSONObject(it).getJSONObject("main").getDouble("temp").roundToInt() }
        fun mkSlot(i: Int): HourSlot {
            val it = list.getJSONObject(i)
            val r = it.optJSONObject("rain")?.optDouble("3h", 0.0) ?: 0.0
            val sn = it.optJSONObject("snow")?.optDouble("3h", 0.0) ?: 0.0
            val pv = if (imp) (r + sn) / 25.4 else r + sn
            // Same rule as the day type: condition ID first (6xx snow,
            // 2xx-5xx rain), volume split as fallback, freezing slot with
            // precipitation counts as snow.
            val wid = it.getJSONArray("weather").getJSONObject(0).optInt("id", 800)
            val tRaw = it.getJSONObject("main").getDouble("temp")
            val tC = if (imp) (tRaw - 32.0) * 5.0 / 9.0 else tRaw
            val slotSnow = (r + sn) > 0.0 && (when {
                wid in 600..699 -> true
                wid in 200..599 -> tC <= 0.5
                else -> sn >= r
            } || (i == 0 && isSnowNow))
            return HourSlot(localHour(it.getLong("dt")),
                tRaw.roundToInt(), pv,
                slotSnow, (it.optDouble("pop", 0.0) * 100).roundToInt())
        }
        val hourSlots = (0 until min(8, list.length())).map { mkSlot(it) }
        // The unified timeline: EVERY forecast slot (5 days, 3-hourly),
        // each tagged with its day, so ONE slider scrubs hours and days.
        val dateToIdx = mutableMapOf<String, Int>()
        if (fcDays.firstOrNull()?.first != todayKey) {
            dateToIdx[todayKey] = 0
            fcDays.forEachIndexed { i, (k, _) -> dateToIdx[k] = i + 1 }
        } else {
            fcDays.forEachIndexed { i, (k, _) -> dateToIdx[k] = i }
        }
        val allSlots = (0 until list.length()).map { i ->
            val di = (dateToIdx[localDateKey(list.getJSONObject(i).getLong("dt"))] ?: 0)
                .coerceIn(0, max(0, days.size - 1))
            mkSlot(i).copy(dayIdx = di, dayLabel = days.getOrNull(di)?.label ?: "")
        }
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
            isSnow = today?.isSnow ?: isSnowNow, aqi = aqi, days = days, hourlyTemps = hourly, hours = hourSlots,
            slots = allSlots, units = units)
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

@Composable fun WeekGraph(values: List<Double>, axisMax: String, filled: Boolean, labels: List<String>) {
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

@Composable fun ScrubberToggle(week: Boolean, onToggle: (Boolean) -> Unit, dayIdx: Int, onDay: (Int) -> Unit, dayCount: Int,
                               hourIdx: Int = 0, onHour: (Int) -> Unit = {}, hourCount: Int = 0, hourLabel: String = "") {
    if (week && dayCount > 1) {
        Slider(value = dayIdx.toFloat(), onValueChange = { onDay(it.roundToInt()) },
            valueRange = 0f..(dayCount - 1).toFloat(), steps = max(0, dayCount - 2),
            colors = SliderDefaults.colors(thumbColor = Gold, activeTrackColor = Gold))
    }
    if (!week && hourCount > 1) {
        Slider(value = hourIdx.toFloat(), onValueChange = { onHour(it.roundToInt()) },
            valueRange = 0f..(hourCount - 1).toFloat(), steps = max(0, hourCount - 2),
            colors = SliderDefaults.colors(thumbColor = Gold, activeTrackColor = Gold))
        if (hourLabel.isNotEmpty()) Text(hourLabel, color = GoldDim, fontSize = 12.sp, modifier = Modifier.fillMaxWidth().wrapContentWidth(Alignment.CenterHorizontally))
    }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center, modifier = Modifier.fillMaxWidth()) {
        Text("DAY", color = if (!week) Gold else Grey, fontSize = 13.sp)
        Switch(checked = week, onCheckedChange = onToggle, modifier = Modifier.padding(horizontal = 8.dp),
            colors = SwitchDefaults.colors(checkedThumbColor = Gold))
        Text("WEEK", color = if (week) Gold else Grey, fontSize = 13.sp)
    }
}

// Cheburashka's outfit follows the temperature (Den, 2026-12-30): at or
// below freezing the winter hat and coat, in warm weather sunglasses and
// a cap, plain in between. Seasonal everywhere he appears.
fun chebuOutfit(tempC: Double): Int = when {
    tempC <= 0.0 -> R.drawable.chebu_winter
    tempC >= 18.0 -> R.drawable.chebu_summer
    else -> R.drawable.chebu_plain
}

fun tempCOf(w: Wx): Double = if (w.imp()) (w.temp - 32) * 5.0 / 9.0 else w.temp.toDouble()

// Precipitation beats temperature: when it rains he wears the yellow
// raincoat, whatever the thermometer says (Den, 2026-12-30).
fun chebuFor(tempC: Double, raining: Boolean): Int =
    if (raining) R.drawable.chebu_rain else chebuOutfit(tempC)

// Cheburashka standing on a page in his weather outfit, bobbing gently
// (Den, 2026-12-30: he belongs on the other screens too, at a real
// size — the Temperature screenshot had none of him).
@Composable fun ChebuFigure(tempC: Double, raining: Boolean = false,
                          height: androidx.compose.ui.unit.Dp = 112.dp,
                          width: androidx.compose.ui.unit.Dp? = null, outfitRes: Int? = null) {
    var t by remember { mutableStateOf(0L) }
    LaunchedEffect(Unit) { while (true) { withFrameMillis { t = it } } }
    val ctx = LocalContext.current
    val res = outfitRes ?: chebuFor(tempC, raining)
    val img = remember(res) {
        android.graphics.BitmapFactory.decodeResource(ctx.resources, res).asImageBitmap()
    }
    val bob = sin(t * 0.0022f) * 3f
    Canvas(if (width != null) Modifier.size(width, height) else Modifier.fillMaxWidth().height(height)) {
        val h = size.height * 0.96f
        val wdt = h * img.width.toFloat() / img.height.toFloat()
        drawImage(img,
            dstOffset = androidx.compose.ui.unit.IntOffset(((size.width - wdt) / 2f).roundToInt(), ((size.height - h) / 2f + bob).roundToInt()),
            dstSize = androidx.compose.ui.unit.IntSize(wdt.roundToInt(), h.roundToInt()))
    }
}

// The walker: 175 cm tall. In snow, the depth (accumulated snowfall, 10:1)
// buries him to depth/175 of his height; the deeper it is, the slower and
// harder he walks. In rain he walks the disc under the falling rain.
@Composable fun PrecipDisc(isSnow: Boolean, rateInPerDay: Double, modifier: Modifier = Modifier, depthCm: Float = 0f,
                           windMph: Float = 0f, windDirX: Float = 0f, manVisible: Boolean = false, imperial: Boolean = false,
                           tempC: Double = 10.0) {
    var t by remember { mutableStateOf(0L) }
    LaunchedEffect(Unit) { while (true) { withFrameMillis { t = it } } }
    val density = when { rateInPerDay <= 0.0 -> 0; rateInPerDay < 0.1 -> 12; rateInPerDay < 1.0 -> 30; else -> 60 }
    val speed = when { rateInPerDay < 0.1 -> 0.05f; rateInPerDay < 1.0 -> 0.12f; else -> 0.25f }
    // Wind, physically: strength 0..1 (40 mph = storm) x direction along the
    // screen axis. Gusts pulse slowly; precipitation slants with it and the
    // man is pushed by it.
    val windF = (windMph / 40f).coerceIn(0f, 1f)
    val gust = 0.6f + 0.4f * (0.5f + 0.5f * sin(t * 0.0011f) * sin(t * 0.00037f + 1.7f))
    val push = windDirX * windF * gust
    val chebuCtx = LocalContext.current
    val chebuFrames = remember {
        listOf(R.drawable.chebu_w0, R.drawable.chebu_w1, R.drawable.chebu_w2,
               R.drawable.chebu_w3, R.drawable.chebu_w4, R.drawable.chebu_w5,
               R.drawable.chebu_w6, R.drawable.chebu_w7, R.drawable.chebu_w8).map {
            android.graphics.BitmapFactory.decodeResource(chebuCtx.resources, it).asImageBitmap()
        }
    }
    val outfitRes = chebuFor(tempC, raining = !isSnow && rateInPerDay > 0.0)
    val chebuOutfitImg = remember(outfitRes) {
        android.graphics.BitmapFactory.decodeResource(chebuCtx.resources, outfitRes).asImageBitmap()
    }
    // The canvas takes the caller's size as-is (v0.5.35: the old chain
    // appended a hard height(300.dp) after the caller's modifier, which
    // fought the one-screen layout's flexible sizing and left the
    // scene at ~47dp on short screens).
    Canvas(modifier) {
        val cx = size.width / 2; val discY = size.height * 0.72f
        if (density > 0) {
            // Snow and rain MOVE with the wind (Den, 2026-12-30: "more
            // wind, more snow moves right or left"): the slant grows as
            // a flake falls, and a steady sideways flow (mean wind,
            // wrapped at the edges) carries the whole field with it.
            // At storm strength the flakes stretch into streaks, and
            // the gentle sway fades out as the wind takes over.
            val flow = (t / 16f) * windDirX * windF * 2.6f
            for (i in 0 until density) {
                val seed = (i * 2654435761L)
                val bx = ((seed ushr 8) % 1000) / 1000f * size.width
                val fall = (((t / 16) * speed) + (seed % 500)) % 500 / 500f
                val y = fall * discY
                var x = (bx + fall * push * size.width * 0.55f + flow) % size.width
                if (x < 0) x += size.width
                if (isSnow) {
                    val sway = sin(t * 0.002f + seed % 7) * 4f * (1f - windF)
                    if (windF > 0.45f) drawLine(Color(0xFFBFE3FF), Offset(x, y),
                        Offset(x + push * 30f, y + 9f), strokeWidth = 4.5f,
                        cap = androidx.compose.ui.graphics.StrokeCap.Round)
                    else drawCircle(Color(0xFFBFE3FF), radius = 5f + (seed % 5),
                        center = Offset(x + sway, y))
                }
                else drawLine(Color(0xFF6FC1FF), Offset(x, y), Offset(x + push * 34f, y + 30f),
                    strokeWidth = 6f, cap = androidx.compose.ui.graphics.StrokeCap.Round)
            }
        }
        // Snow geometry: the man's feet rest on the disc ground; the snow
        // surface rises toward his head as depth grows (capped at the neck).
        val manH = size.height * 0.50f
        val groundY = discY - 16f
        // He is drawn at the scene's 175 cm figure scale (like the man
        // before him): the ruler then reads the true snow depth against a
        // human-height figure — 60 cm of snow is thigh-deep, instantly
        // readable — and at 35% burial his torso stays in the picture
        // instead of a floating head. Visual burial caps at 62%.
        val frac = (depthCm / 175f).coerceIn(0f, 0.62f)
        val snowTopY = groundY - frac * manH
        val showMan = manVisible
        // Cheburashka IS the walker now (Den, 2026-12-30 — the human is
        // gone): a proper illustrated sprite, waddling through the drift.
        // He rocks side to side, bobs on each step, leans into the depth
        // and the wind, and sinks to the true snow depth like the man did.
        fun drawChebuSprite() {
            // In snow or cold he WALKS the drift in the 9-frame cycle cut
            // from the generated animation (Santa hat). In warm weather he
            // stands in the scene in his seasonal outfit — sunglasses and
            // cap, or plain — bobbing gently: a Santa hat in warm rain was
            // the wrong season (Den, 2026-12-30).
            val useWalk = isSnow || tempC <= 5.0
            val img = if (useWalk) {
                val head = max(0f, -push); val tail = max(0f, push)
                val period = (900f + frac * 1900f) * (1f + head * 0.8f - tail * 0.25f)
                val frameIdx = ((t / (period / 9f).toLong().coerceAtLeast(16L)) % 9L).toInt()
                chebuFrames[frameIdx]
            } else chebuOutfitImg
            val spriteH = manH
            val spriteW = spriteH * img.width.toFloat() / img.height.toFloat()
            val lean = if (useWalk) frac * 5f - push * 9f else 0f
            val bob = if (useWalk) 0f else sin(t * 0.0022f) * 4f
            val left = cx - spriteW / 2f
            val top = groundY - spriteH + bob
            with(drawContext.canvas) {
                save()
                translate(cx, groundY)
                rotate(lean)
                translate(-cx, -groundY)
                drawImage(img,
                    dstOffset = androidx.compose.ui.unit.IntOffset(left.roundToInt(), top.roundToInt()),
                    dstSize = androidx.compose.ui.unit.IntSize(spriteW.roundToInt(), spriteH.roundToInt()))
                restore()
            }
        }
        if (showMan) drawChebuSprite()
        // floating disc: cap + dark underside (no card box, as in the reference)
        val capColor = if (isSnow || rateInPerDay <= 0.0) Color.White else Blue
        val capH = if (isSnow) 2f * (discY - snowTopY) else 32f
        // Only the dome ABOVE the disc line is snow — the ellipse's lower
        // half used to show under/inside the drift with the black underside
        // wedge cutting across it ("what is that black crap inside?").
        with(drawContext.canvas) {
            save(); clipRect(0f, 0f, size.width, discY + 2f)
            drawOval(capColor, topLeft = Offset(cx - size.width * 0.38f, discY - capH / 2), size = androidx.compose.ui.geometry.Size(size.width * 0.76f, capH))
            restore()
        }
        // Redraw the man clipped above the snow line, so no limb pokes through the drift.
        if (showMan) with(drawContext.canvas) {
            save(); clipRect(0f, 0f, size.width, snowTopY); drawChebuSprite(); restore()
        }
        val under = Path().apply {
            moveTo(cx - size.width * 0.38f, discY + 4); lineTo(cx + size.width * 0.38f, discY + 4)
            lineTo(cx + size.width * 0.16f, discY + 64); lineTo(cx, discY + 44); lineTo(cx - size.width * 0.12f, discY + 70); close()
        }
        drawPath(under, Color(0xFF0C0C0E))
        // The ruler (Den, 2026-12-30): the drift's height on a human
        // scale — the gold marker sits at the snow surface and reads
        // against the ticks, so the depth is clear at a glance.
        if (isSnow && depthCm >= 1f) {
            val rulerX = size.width - 44f
            val topY = groundY - manH
            val grey = Color(0xFF777777)
            drawLine(grey, Offset(rulerX, groundY), Offset(rulerX, topY), strokeWidth = 3f)
            drawLine(grey, Offset(cx + size.width * 0.38f, groundY), Offset(rulerX, groundY), strokeWidth = 2f)
            // Short scenes get fewer, smaller ruler labels — at a
            // ~180px manH the 12-inch labels overlapped into a smear
            // (v0.5.34 emulator capture).
            val smallRuler = manH < 240f
            val paint = android.graphics.Paint().apply {
                isAntiAlias = true; textSize = if (smallRuler) 20f else 25f; color = 0xFFC9A45C.toInt()
                textAlign = android.graphics.Paint.Align.RIGHT; typeface = android.graphics.Typeface.DEFAULT_BOLD
            }
            if (imperial) {
                // 72 IN of ruler over the scene's 175 cm of figure height
                val labelStep = if (smallRuler) 24 else 12
                for (inch in 0..72 step 6) {
                    val y = groundY - manH * (inch * 2.54f / 175f)
                    val len = if (inch % 12 == 0) 20f else 11f
                    drawLine(grey, Offset(rulerX - len, y), Offset(rulerX, y), strokeWidth = 3f)
                    if (inch % labelStep == 0 && inch < 72) drawContext.canvas.nativeCanvas.drawText("$inch", rulerX - 28f, y + 8f, paint)
                }
                drawContext.canvas.nativeCanvas.drawText("IN", rulerX - 28f, topY - 12f, paint)
            } else {
                for (cm in 0..175 step 25) {
                    val y = groundY - manH * (cm / 175f)
                    val len = if (cm % 50 == 0) 20f else 11f
                    drawLine(grey, Offset(rulerX - len, y), Offset(rulerX, y), strokeWidth = 3f)
                    if (cm % 50 == 0 && cm < 175) drawContext.canvas.nativeCanvas.drawText("$cm", rulerX - 28f, y + 8f, paint)
                }
                drawContext.canvas.nativeCanvas.drawText("CM", rulerX - 28f, topY - 12f, paint)
            }
            // snow-surface marker: from the disc edge to the ruler, in gold
            drawLine(Gold, Offset(cx + size.width * 0.38f, snowTopY), Offset(rulerX, snowTopY), strokeWidth = 3f)
            drawCircle(Gold, radius = 6f, center = Offset(rulerX, snowTopY))
        }
    }
}

// Level words are on the human figure scale (175 cm), same as the ruler.
fun snowLevel(cm: Float): String = when {
    cm < 15f -> "ANKLE"; cm < 55f -> "KNEE"; cm < 80f -> "THIGH"
    cm < 100f -> "HIPS"; cm < 120f -> "WAIST"; cm < 145f -> "CHEST"; else -> "NECK"
}

@Composable fun WindVane(windMph: Int, dirDeg: Float) {
    Canvas(Modifier.fillMaxWidth().height(196.dp)) {
        val cx = size.width / 2; val cy = size.height / 2
        drawOval(Color.Black, topLeft = Offset(cx - 220, cy - 60), size = androidx.compose.ui.geometry.Size(440f, 120f), style = Stroke(5f))
        val ang = Math.toRadians(dirDeg.toDouble())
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
    // A section of the single scrolling screen (Den, 2026-12-30: all
    // screens consolidated into one). The outer column in AppRoot owns
    // the padding and the scroll; a section is just its content.
    Column(Modifier.fillMaxWidth()) { content() }
}

// Simple condition visual for the Overview (drawn, not an emoji glyph).
@Composable fun CondVisual(cond: String) {
    Canvas(Modifier.fillMaxWidth().height(148.dp)) {
        val cx = size.width / 2; val cy = size.height / 2
        when (cond) {
            "Clear" -> { drawCircle(Gold, radius = 95f, center = Offset(cx, cy)) }
            "Snow" -> {
                drawCircle(Color(0xFFDFE9F5), radius = 80f, center = Offset(cx - 60, cy + 10))
                drawCircle(Color(0xFFEEF4FB), radius = 100f, center = Offset(cx + 40, cy - 16))
                drawCircle(Color(0xFFF4F8FD), radius = 76f, center = Offset(cx + 10, cy + 34))
                for (i in 0 until 14) { val px = cx - 190 + (i * 137 % 380); drawCircle(Color(0xFFBFE3FF), radius = 7f, center = Offset(px.toFloat(), cy + 105)) }
            }
            "Rain", "Drizzle", "Thunderstorm" -> {
                drawCircle(Color(0xFFB9C6D4), radius = 80f, center = Offset(cx - 60, cy - 6))
                drawCircle(Color(0xFFCBD6E2), radius = 100f, center = Offset(cx + 40, cy - 30))
                for (i in 0 until 7) { val px = cx - 150 + i * 50f; drawRoundRect(Color(0xFF6FC1FF), topLeft = Offset(px, cy + 62), size = androidx.compose.ui.geometry.Size(9f, 40f), cornerRadius = androidx.compose.ui.geometry.CornerRadius(4f)) }
            }
            else -> {
                drawCircle(Color(0xFFDFE9F5), radius = 80f, center = Offset(cx - 60, cy + 10))
                drawCircle(Color(0xFFEEF4FB), radius = 100f, center = Offset(cx + 40, cy - 16))
                drawCircle(Color(0xFFF4F8FD), radius = 76f, center = Offset(cx + 10, cy + 34))
            }
        }
    }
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
                        val lbl = slot?.let { "${it.dayLabel} · %02d:00".format(it.hour) } ?: "NOW"
                        val tmp = slot?.temp ?: w.temp
                        Text("$lbl · $tmp${w.tU()}", color = if (slot != null) Gold else Grey, fontSize = 15.sp,
                            fontWeight = FontWeight.Bold, modifier = Modifier.width(196.dp))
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

@Composable fun MiniStat(label: String, value: String, highlight: Boolean = false) {
    Column {
        Text(label, color = GoldDim, fontSize = 9.sp)
        Text(value, color = if (highlight) Gold else Color.White, fontSize = 13.sp, fontWeight = FontWeight.Medium, maxLines = 1)
    }
}

// Compact precipitation block for the one-screen layout: today's
// rate / chance / type, plus the snow depth when there is one. When
// the hour slider is scrubbed (slot != null) the block shows that
// hour instead, with the old PrecipPage rate formula.
// One thin timeline for the whole forecast: hours flow into days on a
// single track. Day boundaries are ticked and labeled, the picked
// day + hour reads out above the track, and the week strip highlights
// the picked day — Den, 2026-12-30: one slider for hours AND days,
// thinner, and you must SEE which day you picked.
@Composable fun TimelineSlider(slots: List<HourSlot>, value: Int, onValue: (Int) -> Unit, modifier: Modifier = Modifier) {
    if (slots.size < 2) return
    var dragging by remember { mutableStateOf(false) }
    val thumbR by animateFloatAsState(if (dragging) 11f else 8.5f, animationSpec = tween(160), label = "thumbR")
    // Piecewise day scale (v0.5.44): every day owns an EQUAL segment
    // of the track, its slots spread evenly inside the segment — so
    // the day ticks land exactly on the week strip's column edges.
    // The strip below is the slider's day scale; labels live only
    // there (Den, 2026-12-30: the labels were listed twice — merge).
    // NOTE: no Modifier.weight anywhere in this screen — v0.5.42's
    // weighted strip columns silently dropped the sections below
    // them on the emulator; the bisect (v0.5.43) proved it.
    val dayIds = remember(slots) { slots.map { it.dayIdx }.distinct() }
    val numDays = max(1, dayIds.size)
    val starts = remember(slots) { dayIds.map { id -> slots.indexOfFirst { it.dayIdx == id } } }
    val counts = remember(slots) { dayIds.map { id -> slots.count { it.dayIdx == id } } }
    fun centerFrac(idx: Int): Float {
        val d = dayIds.indexOf(slots[idx].dayIdx).coerceAtLeast(0)
        val p = idx - starts[d]
        return (d + (p + 0.5f) / counts[d]) / numDays
    }
    BoxWithConstraints(modifier.height(26.dp).semantics { contentDescription = "Time slider" }) {
        Canvas(Modifier.fillMaxSize().pointerInput(slots.size) {
            val padPx = 10.dp.toPx()
            fun idxAt(x: Float): Int {
                val frac = ((x - padPx) / (size.width - 2 * padPx)).coerceIn(0f, 1f)
                val df = (frac * numDays).coerceIn(0f, numDays - 0.001f)
                val d = df.toInt()
                val p = ((df - d) * counts[d] - 0.5f).roundToInt().coerceIn(0, counts[d] - 1)
                return (starts[d] + p).coerceIn(0, slots.size - 1)
            }
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false)
                dragging = true
                onValue(idxAt(down.position.x))
                do {
                    val ev = awaitPointerEvent()
                    val ch = ev.changes.firstOrNull()
                    if (ch != null && ch.pressed) { onValue(idxAt(ch.position.x)); ch.consume() }
                } while (ch != null && ch.pressed)
                dragging = false
            }
        }) {
            val pad = 10.dp.toPx()
            val cy = 12.dp.toPx()
            fun xAt(frac: Float) = pad + frac * (size.width - 2 * pad)
            val tx = xAt(centerFrac(value))
            drawLine(Color(0xFF3A3A42), Offset(pad, cy), Offset(size.width - pad, cy), strokeWidth = 3.dp.toPx(), cap = StrokeCap.Round)
            drawLine(Gold, Offset(pad, cy), Offset(tx, cy), strokeWidth = 3.dp.toPx(), cap = StrokeCap.Round)
            for (d in 1 until numDays) {
                val bx = xAt(d.toFloat() / numDays)
                drawLine(Color(0xFF8A8A92), Offset(bx, cy - 5.dp.toPx()), Offset(bx, cy + 5.dp.toPx()), strokeWidth = 2.dp.toPx())
            }
            drawCircle(Gold, radius = thumbR.dp.toPx(), center = Offset(tx, cy))
            drawCircle(Bg, radius = 3.2.dp.toPx(), center = Offset(tx, cy))
        }
    }
}

@Composable fun CompactPrecip(w: Wx, depthCm: Float, slot: HourSlot? = null) {
    val rate = slot?.let { it.precip * 8 } ?: w.precipInPerDay
    val pop = slot?.popPct ?: w.popPct
    val snow = slot?.isSnow ?: w.isSnow
    Column(Modifier.fillMaxWidth()) {
        Text("PRECIPITATION", color = Gold, fontSize = 12.sp, fontWeight = FontWeight.Medium)
        Spacer(Modifier.height(4.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            MiniStat("RATE", if (w.imp()) String.format("%.2f IN/DAY", rate) else String.format("%.1f MM/DAY", rate), highlight = true)
            MiniStat("CHANCE", "$pop%")
            MiniStat("TYPE", if (snow) "SNOW" else if (rate > 0) "RAIN" else "NONE")
            if (depthCm >= 1f) MiniStat("SNOW DEPTH",
                if (w.imp()) String.format("%.0f IN · %s", depthCm / 2.54f, snowLevel(depthCm))
                else String.format("%.0f CM · %s", depthCm, snowLevel(depthCm)), highlight = true)
        }
    }
}

// Compact wind & air block: wind speed/direction, gust, AQI, visibility.
@Composable fun CompactWindAir(w: Wx) {
    Column(Modifier.fillMaxWidth()) {
        Text("WIND & AIR", color = Gold, fontSize = 12.sp, fontWeight = FontWeight.Medium)
        Spacer(Modifier.height(4.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            MiniStat("WIND", "${w.windMph} ${w.wU()} ${w.windDir}", highlight = true)
            MiniStat("GUST", if (w.gustMph > 0) "${w.gustMph} ${w.wU()}" else "--")
            MiniStat("AQI", w.aqi)
            MiniStat("VISIBILITY", if (w.visibilityMi >= 0) String.format("%.1f %s", w.visibilityMi, if (w.imp()) "MI" else "KM") else "--")
        }
    }
}

// Compact ski block: the 8 Tahoe resorts as a 4x2 grid — name,
// temperature, new snow. Tap a cell to open that resort as the place;
// "Open ›" opens the full Ski screen.
@Composable fun CompactSki(data: List<Pair<Resort, Wx>>?, units: String, compact: Boolean = false, onRetry: () -> Unit = {}, onOpenScreen: () -> Unit = {}, onOpen: (Resort) -> Unit) {
    Column(Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("SKI PACK · TAHOE", color = Gold, fontSize = 12.sp, fontWeight = FontWeight.Medium)
            if (data == null) Text("  loading…", color = Grey, fontSize = 12.sp)
            Spacer(Modifier.weight(1f))
            Text("Open ›", color = Gold, fontSize = 12.sp, modifier = Modifier.clickable { onOpenScreen() })
        }
        if (data != null && data.isEmpty()) {
            Text("Couldn't load resorts — tap to retry", color = Color.White, fontSize = 13.sp,
                modifier = Modifier.clickable { onRetry() }.padding(top = 4.dp))
        }
        if (!data.isNullOrEmpty()) {
            Spacer(Modifier.height(4.dp))
            data.chunked(4).let { if (compact) it.take(1) else it }.forEach { rowResorts ->
                Row(Modifier.fillMaxWidth()) {
                    rowResorts.forEach { (r, rw) ->
                        val shortName = when (r.name) { "Palisades Tahoe" -> "Palisades"; "Sierra-at-Tahoe" -> "Sierra"; else -> r.name }
                        val snowTxt = when {
                            rw.precipInPerDay <= 0.0 -> "—"
                            rw.isSnow -> "≈" + (if (rw.units == "imperial") String.format("%.1f IN", rw.precipInPerDay * 10) else String.format("%.0f CM", rw.precipInPerDay))
                            else -> "rain"
                        }
                        Column(Modifier.weight(1f).clickable { onOpen(r) }.padding(vertical = 2.dp)) {
                            Text(shortName, color = Color.White, fontSize = 10.sp, maxLines = 1)
                            Text("${rw.temp}° · $snowTxt", color = Gold, fontSize = 11.sp, fontWeight = FontWeight.Medium, maxLines = 1)
                        }
                    }
                }
            }
        }
    }
}

@Composable fun OverviewPage(w: Wx) {
    // The main screen carries the full animated scene in the CENTER
    // (Den, 2026-12-30): the disc with today's puddle or snowdrift and
    // Cheburashka in it — not a small sprite in a corner.
    val windMphEq = if (w.imp()) w.windMph.toFloat() else w.windMph / 1.609f
    val dirDeg = when (w.windDir) { "N" -> 270f; "NE" -> 315f; "E" -> 0f; "SE" -> 45f; "S" -> 90f; "SW" -> 135f; "W" -> 180f; else -> 225f }
    val windDirX = -cos(Math.toRadians(dirDeg.toDouble())).toFloat()
    val daySnowCm = (if (w.imp()) w.hours.filter { it.isSnow }.sumOf { it.precip } * 25.4
                     else w.hours.filter { it.isSnow }.sumOf { it.precip }).toFloat()
    val depthCm = if (w.isSnow) daySnowCm else 0f
    MetricScaffold({}) {
        Spacer(Modifier.height(12.dp))
        PrecipDisc(isSnow = w.isSnow, rateInPerDay = w.precipInPerDay, depthCm = depthCm,
            windMph = windMphEq, windDirX = windDirX, manVisible = true,
            imperial = w.imp(), tempC = tempCOf(w), modifier = Modifier.fillMaxWidth().height(196.dp))
        Text("${w.temp}${w.tU()}", fontSize = 80.sp, color = Gold, fontWeight = FontWeight.ExtraBold, modifier = Modifier.align(Alignment.CenterHorizontally))
        Text(w.desc, color = Gold, fontSize = 22.sp, fontWeight = FontWeight.Bold, modifier = Modifier.align(Alignment.CenterHorizontally))
        Spacer(Modifier.height(10.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            w.days.forEach { d ->
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(d.label, color = GoldDim, fontSize = 10.sp)
                    Text(when (d.cond) { "Snow" -> "❄"; "Rain" -> "🌧"; "Clouds" -> "☁"; else -> "☀" }, fontSize = 16.sp)
                    Text("${d.high}°", color = Gold, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                    Text("${d.low}°", color = GoldDim, fontSize = 15.sp)
                }
            }
        }
    }
}

@Composable fun TempPage(w: Wx, week: Boolean, dayIdx: Int, onWeek: (Boolean) -> Unit, onDay: (Int) -> Unit,
                         hourIdx: Int, onHour: (Int) -> Unit) {
    val d = w.days.getOrNull(dayIdx)
    val slot = w.hours.getOrNull(hourIdx)
    val big = when { week && d != null -> d.high; !week && slot != null -> slot.temp; else -> w.temp }
    MetricScaffold({}) {
        ChebuFigure(tempCOf(w), raining = !w.isSnow && w.precipInPerDay > 0.0, height = 112.dp)
        Text("$big${w.tU()}", fontSize = 120.sp, color = Gold, fontWeight = FontWeight.ExtraBold,
            modifier = Modifier.align(Alignment.CenterHorizontally))
        Text("Temperature", color = Gold, fontSize = 24.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(8.dp))
        PanelRow("TEMPERATURE", "${if (!week && slot != null) slot.temp else w.temp}${w.tU()}", highlight = true)
        PanelRow("HIGH", "${if (week && d != null) d.high else w.high}${w.tU()}")
        PanelRow("LOW", "${if (week && d != null) d.low else w.low}${w.tU()}")
        if (week && d != null) PanelRow("CONDITION", d.cond.uppercase())
        else {
            PanelRow("FEELS LIKE", "${w.feels}${w.tU()}")
            PanelRow("HUMIDITY", "${w.humidity}%")
            PanelRow("DEW POINT", "${w.dewPoint}${w.tU()}")
        }
        Spacer(Modifier.height(12.dp))
        if (week) WeekGraph(w.days.map { it.high.toDouble() }, w.tU(), filled = false, labels = w.days.map { it.label })
        else WeekGraph(w.hours.map { it.temp.toDouble() }, w.tU(), filled = false, labels = w.hours.map { "%02d:00".format(it.hour) })
        ScrubberToggle(week, onWeek, dayIdx, onDay, w.days.size, hourIdx, onHour, w.hours.size,
            if (slot != null) "%02d:00".format(slot.hour) else "")
    }
}

@Composable fun PrecipPage(w: Wx, week: Boolean, dayIdx: Int, onWeek: (Boolean) -> Unit, onDay: (Int) -> Unit,
                           hourIdx: Int, onHour: (Int) -> Unit) {
    val d = w.days.getOrNull(dayIdx)
    val slot = w.hours.getOrNull(hourIdx)
    val rate: Double; val snow: Boolean; val pop: Int
    // Absolute snow depth on the ground (10:1 from accumulated snow precip):
    // imperial precip is inches of water -> depth in inches x10; metric precip
    // is mm of water -> depth in cm equals the mm figure.
    val depthCm: Float
    if (week && d != null) {
        rate = d.precipInPerDay; snow = d.isSnow; pop = d.popPct
        depthCm = if (d.isSnow) (if (w.imp()) d.precipInPerDay * 25.4 else d.precipInPerDay).toFloat() else 0f
    } else if (slot != null) {
        rate = slot.precip * 8; snow = slot.isSnow; pop = slot.popPct
        val upto = w.hours.take(hourIdx + 1).filter { it.isSnow }.sumOf { it.precip }
        depthCm = (if (w.imp()) upto * 25.4 else upto).toFloat()
    } else {
        rate = w.precipInPerDay; snow = w.isSnow; pop = w.popPct
        depthCm = if (w.isSnow) (if (w.imp()) w.precipInPerDay * 25.4 else w.precipInPerDay).toFloat() else 0f
    }
    // Wind for the scene: speed normalized to mph, and the x-component of the
    // direction the wind blows TOWARD (he walks east, +x). FROM-direction
    // table matches the Air page vane.
    val windMphEq = if (w.imp()) w.windMph.toFloat() else w.windMph / 1.609f
    val dirDeg = when (w.windDir) { "N" -> 270f; "NE" -> 315f; "E" -> 0f; "SE" -> 45f; "S" -> 90f; "SW" -> 135f; "W" -> 180f; else -> 225f }
    val windDirX = -cos(Math.toRadians(dirDeg.toDouble())).toFloat()
    // The man is in the scene whenever there is weather to walk through:
    // snow (he stands in it from the first slot and sinks as the scrubber
    // advances) AND rain — a rain scene with nobody in it read as a bug
    // (2026-12-29: "No human animation on a first screen").
    val daySnowCm = (if (w.imp()) w.hours.filter { it.isSnow }.sumOf { it.precip } * 25.4
                     else w.hours.filter { it.isSnow }.sumOf { it.precip }).toFloat()
    val dayRain = w.hours.any { !it.isSnow && it.precip > 0.0 }
    val manVisible = if (week) depthCm >= 1f || (!snow && rate > 0.0)
                     else daySnowCm >= 1f || depthCm >= 1f || dayRain
    MetricScaffold({}) {
        PrecipDisc(isSnow = snow, rateInPerDay = rate, depthCm = depthCm, windMph = windMphEq, windDirX = windDirX, manVisible = manVisible, imperial = w.imp(), tempC = tempCOf(w), modifier = Modifier.fillMaxWidth().height(300.dp))
        Text("Precipitation", color = Gold, fontSize = 24.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(8.dp))
        PanelRow("RATE", if (w.imp()) String.format("%.2f IN/DAY", rate) else String.format("%.1f MM/DAY", rate), highlight = true)
        PanelRow("CHANCE", "$pop%")
        PanelRow("TYPE", if (snow) "SNOW" else if (rate > 0) "RAIN" else "NONE")
        if (depthCm >= 1f) PanelRow("SNOW DEPTH",
            if (w.imp()) String.format("%.0f IN · %s", depthCm / 2.54f, snowLevel(depthCm))
            else String.format("%.0f CM · %s", depthCm, snowLevel(depthCm)))
        Spacer(Modifier.height(12.dp))
        if (week) WeekGraph(w.days.map { it.precipInPerDay }, if (w.imp()) "IN" else "MM", filled = true, labels = w.days.map { it.label })
        else WeekGraph(w.hours.map { it.precip }, if (w.imp()) "IN" else "MM", filled = true, labels = w.hours.map { "%02d:00".format(it.hour) })
        ScrubberToggle(week, onWeek, dayIdx, onDay, w.days.size, hourIdx, onHour, w.hours.size,
            if (slot != null) "%02d:00".format(slot.hour) else "")
    }
}

@Composable fun AirPage(w: Wx, week: Boolean, dayIdx: Int, onWeek: (Boolean) -> Unit, onDay: (Int) -> Unit) {
    MetricScaffold({}) {
        ChebuFigure(tempCOf(w), raining = !w.isSnow && w.precipInPerDay > 0.0, height = 92.dp)
        WindVane(w.windMph, when (w.windDir) { "N" -> 270f; "NE" -> 315f; "E" -> 0f; "SE" -> 45f; "S" -> 90f; "SW" -> 135f; "W" -> 180f; else -> 225f })
        Text("Air", color = Gold, fontSize = 24.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(8.dp))
        PanelRow("WIND SPEED", "${w.windMph} ${w.wU()}", highlight = true)
        PanelRow("WIND GUST", if (w.gustMph > 0) "${w.gustMph} ${w.wU()}" else "--")
        PanelRow("WIND DIRECTION", w.windDir)
        PanelRow("VISIBILITY", if (w.visibilityMi >= 0) String.format("%.1f %s", w.visibilityMi, if (w.imp()) "MI" else "KM") else "--")
        PanelRow("PRESSURE", "${w.pressure} HPA")
        PanelRow("AQI", w.aqi)
        val d = w.days.getOrNull(dayIdx)
        if (week && d != null) PanelRow("PEAK WIND ${d.label}", "${d.windMax} ${w.wU()}")
        Spacer(Modifier.height(12.dp))
        WeekGraph(w.days.map { it.windMax.toDouble() }, w.wU(), filled = false, labels = w.days.map { it.label })
        ScrubberToggle(week, onWeek, dayIdx, onDay, w.days.size)
    }
}

@Composable fun SkiPage(data: List<Pair<Resort, Wx>>?, units: String, onRetry: () -> Unit = {}, onOpen: (Resort) -> Unit) {
    Column(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Ski Pack", color = Gold, fontSize = 24.sp, fontWeight = FontWeight.Bold)
                Text("Tahoe resorts · new snow is a 10:1 estimate from live precipitation", color = Grey, fontSize = 12.sp)
            }
            ChebuFigure(0.0, height = 58.dp, width = 76.dp, outfitRes = R.drawable.chebu_winter)
        }
        Spacer(Modifier.height(14.dp))
        if (data == null) {
            Box(Modifier.fillMaxWidth().height(220.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = Gold) }
        } else if (data.isEmpty()) {
            Box(Modifier.fillMaxWidth().height(220.dp), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("Couldn't load resorts.", color = Color.White)
                    Button(onClick = onRetry, modifier = Modifier.padding(top = 12.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = Gold, contentColor = Color.Black)) { Text("Retry") }
                }
            }
        } else {
            Column {
                for ((r, w) in data) {
                    Column(Modifier.fillMaxWidth().clickable { onOpen(r) }.padding(vertical = 10.dp)) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(r.name, color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                            Text("${w.temp}${if (w.units == "imperial") "°F" else "°C"}", color = Gold, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                        }
                        val snowTxt = when {
                            w.precipInPerDay <= 0.0 -> "no new snow today"
                            w.isSnow -> "≈ new snow " + (if (w.units == "imperial") String.format("%.1f IN", w.precipInPerDay * 10) else String.format("%.0f CM", w.precipInPerDay))
                            else -> "rain today — " + (if (w.units == "imperial") String.format("%.2f IN", w.precipInPerDay) else String.format("%.1f MM", w.precipInPerDay))
                        }
                        Text("base ${if (w.units == "imperial") "${r.baseFt} FT" else "${(r.baseFt * 0.3048).roundToInt()} M"} · ${w.desc.lowercase()} · $snowTxt · wind ${w.windMph} ${if (w.units == "imperial") "MPH" else "KM/H"}",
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

// The Ski screen (Den, 2026-12-30: skiing keeps its own screen).
// Cheburashka shows the day: on a SNOWBOARD when the snow is good
// (fresh snow at a resort, or snow at the current place), on a
// MOUNTAIN BIKE when the mountains average +10 °C or warmer, in his
// winter coat otherwise.
@Composable fun SkiScreen(data: List<Pair<Resort, Wx>>?, units: String, fallbackTempC: Double, currentSnow: Boolean,
                          onBack: () -> Unit, onRetry: () -> Unit = {}, onOpen: (Resort) -> Unit, embedded: Boolean = false) {
    val avgTempC = data?.takeIf { it.isNotEmpty() }
        ?.map { (_, rw) -> if (rw.units == "imperial") (rw.temp - 32) * 5.0 / 9.0 else rw.temp.toDouble() }
        ?.average()
    val fresh = data?.count { (_, rw) -> rw.isSnow && rw.precipInPerDay > 0.0 } ?: 0
    val bike = avgTempC != null && avgTempC >= 10.0
    val board = !bike && (fresh > 0 || currentSnow)
    val heroRes = when { bike -> R.drawable.chebu_bike; board -> R.drawable.chebu_board; else -> R.drawable.chebu_winter }
    val verdict = when {
        data == null -> "Loading resorts…"
        bike -> "Warm on the mountain — mountain-bike weather."
        board && fresh > 0 -> "Good snow — fresh snow at $fresh of ${data!!.size} resorts."
        board -> "Snow on the ground — a snowboard day."
        else -> "Cold and dry — no fresh snow today."
    }
    Column(Modifier.fillMaxSize().background(Bg).then(if (embedded) Modifier else Modifier.statusBarsPadding()).padding(horizontal = 20.dp)) {
        Text(if (embedded) "← Weather" else "← Back", color = Blue, fontSize = 16.sp, modifier = Modifier.padding(top = 12.dp, bottom = 4.dp).clickable { onBack() })
        Text("Ski Pack", color = Gold, fontSize = 24.sp, fontWeight = FontWeight.Bold)
        Text("Tahoe resorts · new snow is a 10:1 estimate from live precipitation", color = Grey, fontSize = 12.sp)
        ChebuFigure(fallbackTempC, height = 190.dp, outfitRes = heroRes)
        Text(verdict, color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Bold,
            modifier = Modifier.align(Alignment.CenterHorizontally).padding(bottom = 8.dp))
        if (data == null) {
            Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = Gold) }
        } else if (data.isEmpty()) {
            Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("Couldn't load resorts.", color = Color.White)
                    Button(onClick = onRetry, modifier = Modifier.padding(top = 12.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = Gold, contentColor = Color.Black)) { Text("Retry") }
                }
            }
        } else {
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
                for ((r, rw) in data) {
                    Column(Modifier.fillMaxWidth().clickable { onOpen(r) }.padding(vertical = 10.dp)) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(r.name, color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                            Text("${rw.temp}${if (rw.units == "imperial") "°F" else "°C"}", color = Gold, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                        }
                        val snowTxt = when {
                            rw.precipInPerDay <= 0.0 -> "no new snow today"
                            rw.isSnow -> "≈ new snow " + (if (rw.units == "imperial") String.format("%.1f IN", rw.precipInPerDay * 10) else String.format("%.0f CM", rw.precipInPerDay))
                            else -> "rain today — " + (if (rw.units == "imperial") String.format("%.2f IN", rw.precipInPerDay) else String.format("%.1f MM", rw.precipInPerDay))
                        }
                        Text("base ${if (rw.units == "imperial") "${r.baseFt} FT" else "${(r.baseFt * 0.3048).roundToInt()} M"} · ${rw.desc.lowercase()} · $snowTxt · wind ${rw.windMph} ${if (rw.units == "imperial") "MPH" else "KM/H"}",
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
    var q by remember { mutableStateOf("") }
    var results by remember { mutableStateOf<List<Api.City>>(listOf()) }
    var searched by remember { mutableStateOf(false) }
    androidx.activity.compose.BackHandler { onBack() }
    LaunchedEffect(q) {
        if (q.trim().length < 2) { results = listOf(); searched = false; return@LaunchedEffect }
        kotlinx.coroutines.delay(400)
        searched = true
        results = try { Api.searchCities(q.trim()) } catch (e: Exception) { listOf() }
    }
    Column(Modifier.fillMaxSize().background(Bg).statusBarsPadding().padding(20.dp)) {
        Text("← Back", color = Blue, fontSize = 16.sp, modifier = Modifier.padding(bottom = 12.dp).clickable { onBack() })
        OutlinedTextField(value = q, onValueChange = { q = it }, label = { Text("Search city or place") },
            singleLine = true, modifier = Modifier.fillMaxWidth(),
            colors = OutlinedTextFieldDefaults.colors(focusedTextColor = Color.White, unfocusedTextColor = Color.White))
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
    }
}
