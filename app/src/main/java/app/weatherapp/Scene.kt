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
// The precipitation scene: disc, Cheburashka, outfits, ruler (split from MainActivity.kt, v0.5.45).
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
