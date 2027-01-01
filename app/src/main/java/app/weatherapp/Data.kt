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
// Weather models + OpenWeather API (split from MainActivity.kt, v0.5.45).
data class DayF(val label: String, val high: Int, val low: Int, val cond: String,
                val popPct: Int, val precipInPerDay: Double, val isSnow: Boolean, val windMax: Int)
data class HourSlot(val hour: Int, val temp: Int, val precip: Double, val isSnow: Boolean, val popPct: Int,
                    val dayIdx: Int = 0, val dayLabel: String = "", val dateLabel: String = "")

// "2027-01-02" -> "JAN 2" (the slider readout shows the calendar date
// next to the weekday — Den, 2027-01-01: he must see WHICH date and
// time the slider points at).
val MONTHS_SHORT = arrayOf("JAN", "FEB", "MAR", "APR", "MAY", "JUN", "JUL", "AUG", "SEP", "OCT", "NOV", "DEC")
fun dateLabelOf(key: String): String {
    val p = key.split("-")
    if (p.size != 3) return ""
    val m = p[1].toIntOrNull() ?: return ""
    val d = p[2].toIntOrNull() ?: return ""
    return "${MONTHS_SHORT[(m - 1).coerceIn(0, 11)]} $d"
}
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
            mkSlot(i).copy(dayIdx = di, dayLabel = days.getOrNull(di)?.label ?: "",
                dateLabel = dateLabelOf(localDateKey(list.getJSONObject(i).getLong("dt"))))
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
