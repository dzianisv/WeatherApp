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
                val popPct: Int, val precipInPerDay: Double, val isSnow: Boolean, val windMax: Int)
data class HourSlot(val hour: Int, val temp: Int, val precip: Double, val isSnow: Boolean, val popPct: Int)
data class Wx(val place: String, val temp: Int, val feels: Int, val high: Int, val low: Int,
              val humidity: Int, val dewPoint: Int, val pressure: Int, val visibilityMi: Double,
              val windMph: Int, val gustMph: Int, val windDir: String, val cond: String,
              val desc: String, val popPct: Int, val precipInPerDay: Double, val isSnow: Boolean,
              val aqi: String, val days: List<DayF>, val hourlyTemps: List<Int>, val hours: List<HourSlot>, val units: String = "imperial")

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
        val hourSlots = (0 until min(8, list.length())).map { i ->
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
            HourSlot(localHour(it.getLong("dt")),
                tRaw.roundToInt(), pv,
                slotSnow, (it.optDouble("pop", 0.0) * 100).roundToInt())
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
            isSnow = today?.isSnow ?: isSnowNow, aqi = aqi, days = days, hourlyTemps = hourly, hours = hourSlots, units = units)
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

// The walker: 175 cm tall. In snow, the depth (accumulated snowfall, 10:1)
// buries him to depth/175 of his height; the deeper it is, the slower and
// harder he walks. In rain he walks the disc under the falling rain.
@Composable fun PrecipDisc(isSnow: Boolean, rateInPerDay: Double, modifier: Modifier = Modifier, depthCm: Float = 0f,
                           windMph: Float = 0f, windDirX: Float = 0f, manVisible: Boolean = false) {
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
    Canvas(modifier.fillMaxWidth().height(300.dp)) {
        val cx = size.width / 2; val discY = size.height * 0.72f
        if (density > 0) {
            for (i in 0 until density) {
                val seed = (i * 2654435761L)
                val bx = ((seed ushr 8) % 1000) / 1000f * size.width
                val fall = (((t / 16) * speed) + (seed % 500)) % 500 / 500f
                val y = fall * discY
                val x = bx + fall * push * size.width * 0.30f
                if (isSnow) drawCircle(Color(0xFFBFE3FF), radius = 5f + (seed % 5),
                    center = Offset(x + sin(t * 0.002f + seed % 7) * 4f, y))
                else drawLine(Color(0xFF6FC1FF), Offset(x, y), Offset(x + push * 34f, y + 30f),
                    strokeWidth = 6f, cap = androidx.compose.ui.graphics.StrokeCap.Round)
            }
        }
        // Snow geometry: the man's feet rest on the disc ground; the snow
        // surface rises toward his head as depth grows (capped at the neck).
        val manH = size.height * 0.50f
        val groundY = discY - 16f
        val frac = (depthCm / 175f).coerceIn(0f, 0.88f)
        val snowTopY = groundY - frac * manH
        val showMan = manVisible
        fun drawMan() {
            // He WALKS +x (east) — a walking gait, not a run: long period,
            // modest stride, small bob (2026-12-30: "not run but walk").
            // push < 0 = headwind: leans in, steps shorter and slower.
            // push > 0 = tailwind: blown along, longer strides, leans back.
            val head = max(0f, -push); val tail = max(0f, push)
            val period = (1250f + frac * 2400f) * (1f + head * 0.9f - tail * 0.3f)
            val phase = (t % period.toLong()) / period * 2f * Math.PI.toFloat()
            val bob = sin(phase * 2) * manH * 0.008f + tail * gust * manH * 0.006f
            val lean = frac * manH * 0.06f - push * manH * 0.11f
            val hip = Offset(cx + lean * 0.4f, groundY - manH * 0.50f + bob)
            val shoulder = Offset(cx + lean, groundY - manH * 0.78f + bob)
            val legW = manH * 0.046f; val bodyW = manH * 0.058f
            val stride = manH * (0.13f - frac * 0.05f) * (1f - head * 0.4f + tail * 0.3f)
            // Jointed legs: thigh + shin, the knee bends forward as the leg
            // lifts — reads as a step, not a scissor.
            for (s in listOf(0f, Math.PI.toFloat())) {
                val swing = sin(phase + s) * stride
                val lift = max(0f, sin(phase + s)) * manH * (0.02f + frac * 0.10f)
                val foot = Offset(cx + swing, groundY - lift)
                val knee = Offset((hip.x + foot.x) / 2f + manH * 0.028f + lift * 0.38f,
                                  (hip.y + foot.y) / 2f - lift * 0.42f)
                drawLine(Gold, hip, knee, strokeWidth = legW, cap = androidx.compose.ui.graphics.StrokeCap.Round)
                drawLine(Gold, knee, foot, strokeWidth = legW * 0.82f, cap = androidx.compose.ui.graphics.StrokeCap.Round)
                drawLine(Gold, foot, Offset(foot.x + manH * 0.05f, foot.y), strokeWidth = legW * 0.62f, cap = androidx.compose.ui.graphics.StrokeCap.Round)
            }
            drawLine(Gold, hip, shoulder, strokeWidth = bodyW, cap = androidx.compose.ui.graphics.StrokeCap.Round)
            // Jointed arms swinging against the legs, elbows soft.
            for (s in listOf(0f, Math.PI.toFloat())) {
                val swing = sin(phase + s + Math.PI.toFloat()) * manH * 0.085f * (1f + head * 0.5f)
                val elbow = Offset(shoulder.x + swing * 0.45f, shoulder.y + manH * 0.135f)
                val hand = Offset(shoulder.x + swing, shoulder.y + manH * 0.26f)
                drawLine(Gold, shoulder, elbow, strokeWidth = legW * 0.9f, cap = androidx.compose.ui.graphics.StrokeCap.Round)
                drawLine(Gold, elbow, hand, strokeWidth = legW * 0.75f, cap = androidx.compose.ui.graphics.StrokeCap.Round)
            }
            val headR = manH * 0.085f
            val headC = Offset(shoulder.x, shoulder.y - headR * 1.6f)
            drawCircle(Gold, radius = headR, center = headC)
            drawArc(Color(0xFFE23C3C), startAngle = 180f, sweepAngle = 180f, useCenter = false,
                topLeft = Offset(headC.x - headR, headC.y - headR), size = androidx.compose.ui.geometry.Size(headR * 2, headR * 2),
                style = Stroke(width = manH * 0.03f))
            // Scarf streams downwind from the neck, waving with the gusts.
            if (windF > 0.04f) {
                val neck = Offset(shoulder.x, shoulder.y + manH * 0.02f)
                val mid = Offset(neck.x + push * manH * 0.13f, neck.y + manH * 0.03f + sin(t * 0.006f) * manH * 0.012f)
                val tip = Offset(neck.x + push * manH * 0.26f, neck.y + manH * 0.015f + sin(t * 0.006f + 1.2f) * manH * 0.025f * gust)
                drawLine(Color(0xFFE23C3C), neck, mid, strokeWidth = manH * 0.028f, cap = androidx.compose.ui.graphics.StrokeCap.Round)
                drawLine(Color(0xFFE23C3C), mid, tip, strokeWidth = manH * 0.022f, cap = androidx.compose.ui.graphics.StrokeCap.Round)
            }
        }
        // Cheburashka — the New Year guest (Den, 2026-12-30): big ears, a
        // Santa hat, a mandarin in his paw and a pile of mandarins at his
        // feet. He is light, so he stands ON the drift instead of sinking.
        fun drawChebu() {
            val brown = Color(0xFF9C6642); val darkB = Color(0xFF7A4A28)
            val tan = Color(0xFFE8C39E); val orange = Color(0xFFF08A24); val leaf = Color(0xFF6FA96F)
            val h = manH * 0.52f
            val bx = cx - manH * 0.68f
            // Sit him on the drift's curved surface, not on its center line.
            val rx = size.width * 0.38f
            val dxn = ((bx - cx) / rx).coerceIn(-1f, 1f)
            val surfY = if (isSnow) snowTopY + (discY - snowTopY) * (1f - kotlin.math.sqrt(1f - dxn * dxn)) else groundY
            val baseY = surfY + h * 0.03f
            val bobC = sin(t * 0.0021f) * h * 0.022f
            val wig = sin(t * 0.0032f) * h * 0.012f
            val headY = baseY - h * 0.76f + bobC
            // feet
            drawOval(darkB, topLeft = Offset(bx - h * 0.17f, baseY - h * 0.055f), size = androidx.compose.ui.geometry.Size(h * 0.15f, h * 0.06f))
            drawOval(darkB, topLeft = Offset(bx + h * 0.03f, baseY - h * 0.055f), size = androidx.compose.ui.geometry.Size(h * 0.15f, h * 0.06f))
            // body + belly
            drawOval(brown, topLeft = Offset(bx - h * 0.155f, baseY - h * 0.60f + bobC), size = androidx.compose.ui.geometry.Size(h * 0.31f, h * 0.56f))
            drawOval(tan, topLeft = Offset(bx - h * 0.095f, baseY - h * 0.50f + bobC), size = androidx.compose.ui.geometry.Size(h * 0.19f, h * 0.36f))
            // the famous ears, wiggling in turn
            for (side in listOf(-1f, 1f)) {
                val ex = bx + side * h * 0.315f + (if (side < 0) wig else -wig)
                val ey = headY - h * 0.02f
                drawCircle(brown, radius = h * 0.165f, center = Offset(ex, ey))
                drawCircle(tan, radius = h * 0.095f, center = Offset(ex, ey))
            }
            // head + muzzle
            drawCircle(brown, radius = h * 0.195f, center = Offset(bx, headY))
            drawOval(tan, topLeft = Offset(bx - h * 0.105f, headY - h * 0.01f), size = androidx.compose.ui.geometry.Size(h * 0.21f, h * 0.15f))
            drawCircle(Color(0xFF2B2B2B), radius = h * 0.020f, center = Offset(bx - h * 0.065f, headY - h * 0.055f))
            drawCircle(Color(0xFF2B2B2B), radius = h * 0.020f, center = Offset(bx + h * 0.065f, headY - h * 0.055f))
            drawCircle(darkB, radius = h * 0.028f, center = Offset(bx, headY + h * 0.028f))
            // Santa hat: red cap flopped to one side + white brim and bobble
            val hat = Path().apply {
                moveTo(bx - h * 0.16f, headY - h * 0.13f)
                quadraticBezierTo(bx - h * 0.02f, headY - h * 0.34f, bx + h * 0.20f, headY - h * 0.26f)
                quadraticBezierTo(bx + h * 0.10f, headY - h * 0.15f, bx + h * 0.16f, headY - h * 0.12f)
                close()
            }
            drawPath(hat, Color(0xFFE23C3C))
            drawLine(Color.White, Offset(bx - h * 0.165f, headY - h * 0.125f), Offset(bx + h * 0.165f, headY - h * 0.125f), strokeWidth = h * 0.045f, cap = androidx.compose.ui.graphics.StrokeCap.Round)
            drawCircle(Color.White, radius = h * 0.045f, center = Offset(bx + h * 0.205f, headY - h * 0.255f))
            // paw holding a mandarin
            drawLine(brown, Offset(bx + h * 0.13f, baseY - h * 0.42f + bobC), Offset(bx + h * 0.235f, baseY - h * 0.33f + bobC), strokeWidth = h * 0.055f, cap = androidx.compose.ui.graphics.StrokeCap.Round)
            drawCircle(orange, radius = h * 0.068f, center = Offset(bx + h * 0.26f, baseY - h * 0.315f + bobC))
            drawLine(leaf, Offset(bx + h * 0.26f, baseY - h * 0.375f + bobC), Offset(bx + h * 0.295f, baseY - h * 0.40f + bobC), strokeWidth = h * 0.02f, cap = androidx.compose.ui.graphics.StrokeCap.Round)
            // the mandarin pile at his feet
            val pile = listOf(-0.36f to 0.0f, -0.245f to 0.0f, -0.30f to -0.105f)
            for ((dx, dy) in pile) {
                drawCircle(orange, radius = h * 0.062f, center = Offset(bx + dx * h, baseY + dy * h - h * 0.055f))
            }
            drawLine(leaf, Offset(bx - h * 0.30f, baseY - h * 0.225f), Offset(bx - h * 0.265f, baseY - h * 0.25f), strokeWidth = h * 0.018f, cap = androidx.compose.ui.graphics.StrokeCap.Round)
        }
        if (showMan) drawMan()
        // floating disc: cap + dark underside (no card box, as in the reference)
        val capColor = if (isSnow || rateInPerDay <= 0.0) Color.White else Blue
        val capH = if (isSnow) 2f * (discY - snowTopY) else 32f
        drawOval(capColor, topLeft = Offset(cx - size.width * 0.38f, discY - capH / 2), size = androidx.compose.ui.geometry.Size(size.width * 0.76f, capH))
        // Redraw the man clipped above the snow line, so no limb pokes through the drift.
        if (showMan) with(drawContext.canvas) {
            save(); clipRect(0f, 0f, size.width, snowTopY); drawMan(); restore()
        }
        if (showMan) drawChebu()
        val under = Path().apply {
            moveTo(cx - size.width * 0.38f, discY + 4); lineTo(cx + size.width * 0.38f, discY + 4)
            lineTo(cx + size.width * 0.16f, discY + 64); lineTo(cx, discY + 44); lineTo(cx - size.width * 0.12f, discY + 70); close()
        }
        drawPath(under, Color(0xFF0C0C0E))
    }
}

fun snowLevel(cm: Float): String = when {
    cm < 15f -> "ANKLE"; cm < 55f -> "KNEE"; cm < 80f -> "THIGH"
    cm < 100f -> "HIPS"; cm < 120f -> "WAIST"; cm < 145f -> "CHEST"; else -> "NECK"
}

@Composable fun WindVane(windMph: Int, dirDeg: Float) {
    Canvas(Modifier.fillMaxWidth().height(280.dp)) {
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
    Column(Modifier.fillMaxSize().background(Bg).statusBarsPadding().padding(20.dp)) { content() }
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
    var lastTarget by remember { mutableStateOf<Triple<Double, Double, String>?>(null) }
    var skiData by remember { mutableStateOf<List<Pair<Resort, Wx>>?>(null) }
    var isGps by remember { mutableStateOf(true) }
    var hourIdx by remember { mutableStateOf(0) }
    var skiNonce by remember { mutableStateOf(0) }
    fun loadLatLon(lat: Double, lon: Double, name: String) {
        lastTarget = Triple(lat, lon, name); hourIdx = 0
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

    var week by remember { mutableStateOf(true) }
    var dayIdx by remember { mutableStateOf(0) }
    val pager = rememberPagerState(pageCount = { 5 })
    Column(Modifier.fillMaxSize().background(Bg).statusBarsPadding()) {
        Row(Modifier.fillMaxWidth().padding(16.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text(if (isGps) "GPS · ${w.place}" else w.place, color = Color.White, fontSize = 15.sp, modifier = Modifier.clickable { saveGps(); loadFromGps() })
            Text("Search city", color = Gold, fontSize = 15.sp, modifier = Modifier.clickable { showSearch = true })
        }
        UnitsToggle(units) { onUnitsChange(it) }
        HorizontalPager(state = pager, modifier = Modifier.weight(1f)) { page ->
            when (page) {
                0 -> OverviewPage(w)
                1 -> TempPage(w, week, dayIdx, { week = it }, { dayIdx = it }, hourIdx, { hourIdx = it })
                2 -> PrecipPage(w, week, dayIdx, { week = it }, { dayIdx = it }, hourIdx, { hourIdx = it })
                3 -> AirPage(w, week, dayIdx, { week = it }, { dayIdx = it })
                else -> SkiPage(skiData, units, onRetry = { skiData = null; skiNonce++ }) { r -> isGps = false; saveCity(r.lat, r.lon, r.name); loadLatLon(r.lat, r.lon, r.name) }
            }
        }
        Row(Modifier.fillMaxWidth().padding(10.dp), horizontalArrangement = Arrangement.Center) {
            repeat(5) { i -> Text(if (i == pager.currentPage) "●" else "○", color = Gold, modifier = Modifier.padding(horizontal = 4.dp)) }
        }
        Text("Live data · OpenWeatherMap", color = Grey, fontSize = 11.sp, modifier = Modifier.align(Alignment.CenterHorizontally).padding(bottom = 8.dp))
        LaunchedEffect(pager.currentPage, skiNonce) {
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
        Spacer(Modifier.height(12.dp))
        CondVisual(w.cond)
        Text("${w.temp}${w.tU()}", fontSize = 108.sp, color = Gold, fontWeight = FontWeight.ExtraBold, modifier = Modifier.align(Alignment.CenterHorizontally))
        Text(w.desc, color = Gold, fontSize = 26.sp, fontWeight = FontWeight.Bold, modifier = Modifier.align(Alignment.CenterHorizontally))
        Spacer(Modifier.height(16.dp))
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
        PrecipDisc(isSnow = snow, rateInPerDay = rate, depthCm = depthCm, windMph = windMphEq, windDirX = windDirX, manVisible = manVisible)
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
    Column(Modifier.fillMaxSize().background(Bg).statusBarsPadding().padding(20.dp)) {
        Text("Ski Pack", color = Gold, fontSize = 24.sp, fontWeight = FontWeight.Bold)
        Text("Tahoe resorts · new snow is a 10:1 estimate from live precipitation", color = Grey, fontSize = 12.sp)
        Spacer(Modifier.height(14.dp))
        if (data == null) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = Gold) }
        } else if (data.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("Couldn't load resorts.", color = Color.White)
                    Button(onClick = onRetry, modifier = Modifier.padding(top = 12.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = Gold, contentColor = Color.Black)) { Text("Retry") }
                }
            }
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
