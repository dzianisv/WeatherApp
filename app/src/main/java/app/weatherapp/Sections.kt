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
import androidx.compose.ui.text.style.TextAlign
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
// Main-screen blocks, timeline slider, Ski screen, search (split from MainActivity.kt, v0.5.45).
@Composable fun UnitsToggle(units: String, onChange: (String) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(bottom = 4.dp), horizontalArrangement = Arrangement.Center) {
        Row(Modifier.background(Color(0xFF26262B), RoundedCornerShape(50)).padding(4.dp)) {
            for ((u, label) in listOf("imperial" to "°F  " + Loc.s("imperial"), "metric" to "°C  " + Loc.s("metric"))) {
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
                down.consume()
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
            // One tick per day, at the CENTER of the day's segment —
            // directly under the day's label in the strip (Den,
            // 2027-01-01: boundary ticks sat half a segment away from
            // the labels and read as misaligned). Same math as the
            // strip: equal segments over the same 10dp-inset span.
            val pickedDay = dayIds.indexOf(slots[value].dayIdx)
            for (d in 0 until numDays) {
                val bx = xAt((d + 0.5f) / numDays)
                val picked = d == pickedDay
                drawLine(if (picked) Gold else Color(0xFF8A8A92), Offset(bx, cy - if (picked) 7.dp.toPx() else 5.dp.toPx()),
                    Offset(bx, cy + if (picked) 7.dp.toPx() else 5.dp.toPx()), strokeWidth = 2.dp.toPx())
            }
            drawCircle(Gold, radius = thumbR.dp.toPx(), center = Offset(tx, cy))
            drawCircle(Bg, radius = 3.2.dp.toPx(), center = Offset(tx, cy))
        }
        // While dragging, a bubble follows the thumb with the exact
        // date + time it points at (Den, 2027-01-01). Drawn as an
        // overlay above the track — no layout height, no budget cost.
        if (dragging) {
            val s = slots.getOrNull(value)
            if (s != null) {
                val thumbX = 10.dp + (maxWidth - 20.dp) * centerFrac(value)
                Text("${s.dayLabel} ${s.dateLabel} · %02d:00".format(s.hour),
                    color = Gold, fontSize = 13.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center,
                    modifier = Modifier.width(118.dp)
                        .offset(x = (thumbX - 59.dp).coerceIn(0.dp, maxWidth - 118.dp), y = (-38).dp)
                        .background(Color(0xFF2A2A31), RoundedCornerShape(8.dp))
                        .padding(vertical = 5.dp))
            }
        }
    }
}

@Composable fun CompactPrecip(w: Wx, depthCm: Float, slot: HourSlot? = null) {
    val rate = slot?.let { it.precip * 8 } ?: w.precipInPerDay
    val pop = slot?.popPct ?: w.popPct
    val snow = slot?.isSnow ?: w.isSnow
    Column(Modifier.fillMaxWidth()) {
        Text(Loc.s("precipitation"), color = Gold, fontSize = 12.sp, fontWeight = FontWeight.Medium)
        Spacer(Modifier.height(4.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            MiniStat(Loc.s("rate"), if (w.imp()) String.format("%.2f IN/DAY", rate) else String.format("%.1f MM/DAY", rate), highlight = true)
            MiniStat(Loc.s("chance"), "$pop%")
            MiniStat(Loc.s("type"), if (snow) Loc.s("snow") else if (rate > 0) Loc.s("rain") else Loc.s("none"))
            if (depthCm >= 1f) MiniStat(Loc.s("snow_depth"),
                if (w.imp()) String.format("%.0f IN · %s", depthCm / 2.54f, snowLevel(depthCm))
                else String.format("%.0f CM · %s", depthCm, snowLevel(depthCm)), highlight = true)
        }
    }
}

// Compact wind & air block: wind speed/direction, gust, AQI, visibility.
@Composable fun CompactWindAir(w: Wx) {
    Column(Modifier.fillMaxWidth()) {
        Text(Loc.s("wind_air"), color = Gold, fontSize = 12.sp, fontWeight = FontWeight.Medium)
        Spacer(Modifier.height(4.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            MiniStat(Loc.s("wind"), "${w.windMph} ${w.wU()} ${w.windDir}", highlight = true)
            MiniStat(Loc.s("gust"), if (w.gustMph > 0) "${w.gustMph} ${w.wU()}" else "--")
            MiniStat("AQI", w.aqi)
            MiniStat(Loc.s("visibility"), if (w.visibilityMi >= 0) String.format("%.1f %s", w.visibilityMi, if (w.imp()) "MI" else "KM") else "--")
        }
    }
}

// Compact ski block: the 8 Tahoe resorts as a 4x2 grid — name,
// temperature, new snow. Tap a cell to open that resort as the place;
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
        data == null -> Loc.s("verdict_loading")
        bike -> Loc.s("verdict_bike")
        board && fresh > 0 -> Loc.fmt("verdict_fresh", fresh, data!!.size)
        board -> Loc.s("verdict_board")
        else -> Loc.s("verdict_cold")
    }
    Column(Modifier.fillMaxSize().background(Bg).then(if (embedded) Modifier else Modifier.statusBarsPadding()).padding(horizontal = 20.dp)) {
        Text(if (embedded) "← " + Loc.s("app_name") else Loc.s("back"), color = Blue, fontSize = 16.sp, modifier = Modifier.padding(top = 12.dp, bottom = 4.dp).clickable { onBack() })
        Text(Loc.s("ski_pack"), color = Gold, fontSize = 24.sp, fontWeight = FontWeight.Bold)
        Text(Loc.s("ski_subtitle"), color = Grey, fontSize = 12.sp)
        ChebuFigure(fallbackTempC, height = 190.dp, outfitRes = heroRes)
        Text(verdict, color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Bold,
            modifier = Modifier.align(Alignment.CenterHorizontally).padding(bottom = 8.dp))
        if (data == null) {
            Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = Gold) }
        } else if (data.isEmpty()) {
            Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(Loc.s("resorts_error"), color = Color.White)
                    Button(onClick = onRetry, modifier = Modifier.padding(top = 12.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = Gold, contentColor = Color.Black)) { Text(Loc.s("retry")) }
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
                            rw.precipInPerDay <= 0.0 -> Loc.s("no_new_snow")
                            rw.isSnow -> Loc.s("new_snow") + (if (rw.units == "imperial") String.format("%.1f IN", rw.precipInPerDay * 10) else String.format("%.0f CM", rw.precipInPerDay))
                            else -> Loc.s("rain_today") + (if (rw.units == "imperial") String.format("%.2f IN", rw.precipInPerDay) else String.format("%.1f MM", rw.precipInPerDay))
                        }
                        Text("${Loc.s("base")} ${if (rw.units == "imperial") "${r.baseFt} FT" else "${(r.baseFt * 0.3048).roundToInt()} M"} · ${rw.desc.lowercase()} · $snowTxt · ${Loc.s("wind_word")} ${rw.windMph} ${if (rw.units == "imperial") "MPH" else "KM/H"}",
                            color = Grey, fontSize = 13.sp)
                    }
                    Divider(color = Color(0xFF333333))
                }
                Spacer(Modifier.height(10.dp))
                Text(Loc.s("tap_resort_hint"), color = Grey, fontSize = 11.sp)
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
        Text(Loc.s("back"), color = Blue, fontSize = 16.sp, modifier = Modifier.padding(bottom = 12.dp).clickable { onBack() })
        OutlinedTextField(value = q, onValueChange = { q = it }, label = { Text(Loc.s("search_hint")) },
            singleLine = true, modifier = Modifier.fillMaxWidth(),
            colors = OutlinedTextFieldDefaults.colors(focusedTextColor = Color.White, unfocusedTextColor = Color.White))
        Text(Loc.s("use_location_row"), color = Color.White, fontSize = 17.sp,
            modifier = Modifier.padding(vertical = 16.dp).clickable { onGps() })
        if (searched && results.isEmpty()) Text(Loc.s("no_places"), color = Grey)
        LazyColumn { items(results) { c ->
            Column(Modifier.fillMaxWidth().clickable { onPick(c) }.padding(vertical = 12.dp)) {
                Text(c.name, color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                Text(c.sub, color = Grey, fontSize = 13.sp)
            }
            HorizontalDivider(color = Color(0xFF3A3A40))
        } }
    }
}
