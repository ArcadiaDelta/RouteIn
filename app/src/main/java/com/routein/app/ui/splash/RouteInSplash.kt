package com.routein.app.ui.splash

import android.provider.Settings
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.material3.Text
import com.routein.app.R
import com.routein.app.ui.theme.AccentPrimaryText
import com.routein.app.ui.theme.PlusJakartaSans
import com.routein.app.ui.theme.SurfaceSheet
import com.routein.app.ui.theme.TextPrimary
import com.routein.app.ui.theme.TextSecondary
import com.routein.app.ui.theme.ThemeState
import kotlin.math.floor
import kotlin.math.min

/*
 * Splash pembuka "adegan kota" (port dari web/brand-v2/splash.css + splash.js, versi malam):
 * bulan & gedung naik, KRL datang lalu mengerem, bus TJ berhenti di halte, orang jalan kaki,
 * garis rute tergambar, pin tujuan jatuh, lalu logo RouteIn. ±3,7 detik, ketuk untuk lewati.
 * Selama data transit belum selesai dimuat, splash tetap tampil sebagai layar memuat.
 */

private const val SCENE_W = 360f
private const val SCENE_H = 300f
private const val MIN_DURATION_S = 3.7f
private const val EXIT_MS = 450f

/** Warna adegan: siang untuk tema terang, malam untuk tema gelap (sama dengan splash web). */
private class SceneColors(
    val sky1: Color, val sky2: Color, val moon: Color, val moonGlow: Color, val cloud: Color, val bird: Color,
    val far: Color, val monas: Color, val flame: Color, val mid: Color, val window: Color, val deck: Color,
    val pillar: Color, val wire: Color, val road: Color, val lane: Color, val walkway: Color,
    val trainBody: Color, val trainGlass: Color, val trainLine: Color,
    val busBody: Color, val busGlass: Color, val busDoor: Color,
    val routeHalo: Color, val stars: Float, val legFront: Color, val legBack: Color,
)

private val NightScene = SceneColors(
    sky1 = Color(0xFF0F0A12), sky2 = Color(0xFF2A1A14), moon = Color(0xFFFFE6BF), moonGlow = Color(0x1FFFE6BF),
    cloud = Color(0xFF3A2A22), bird = Color(0xFF6B5244), far = Color(0xFF2A1E18), monas = Color(0xFF33251D),
    flame = Color(0xFFFFB347), mid = Color(0xFF3B2B21), window = Color(0xFFFFC46B), deck = Color(0xFF5D4C40),
    pillar = Color(0xFF4A3B31), wire = Color(0xFF5D4C40), road = Color(0xFF17110D), lane = Color(0xFF6B5244),
    walkway = Color(0xFF2A211A), trainBody = Color(0xFFEFE7E1), trainGlass = Color(0xFFFFD38A),
    trainLine = Color(0xFFCBBDB3), busBody = Color(0xFF2A7AD8), busGlass = Color(0xFFFFD38A), busDoor = Color(0xFF1C5FAE),
    routeHalo = Color(0xFF1C1612), stars = 1f, legFront = Color(0xFF6A7088), legBack = Color(0xFF50556A),
)

private val DayScene = SceneColors(
    sky1 = Color(0xFFFFD9C2), sky2 = Color(0xFFFFF6EF), moon = Color(0xFFFFB070), moonGlow = Color(0x47FFA864),
    cloud = Color(0xFFFFFFFF), bird = Color(0xFFB9755A), far = Color(0xFFF6CDB4), monas = Color(0xFFEFBFA2),
    flame = Color(0xFFF7A23B), mid = Color(0xFFEEB28E), window = Color(0xFFFDE6D6), deck = Color(0xFF7D6D63),
    pillar = Color(0xFFA08E82), wire = Color(0xFF9C8A7E), road = Color(0xFF4D4540), lane = Color(0xFFFFF6EF),
    walkway = Color(0xFFEDDCCF), trainBody = Color(0xFFFFFFFF), trainGlass = Color(0xFF2B2E3A),
    trainLine = Color(0xFFE8DDD6), busBody = Color(0xFF1565C0), busGlass = Color(0xFF1D2C40), busDoor = Color(0xFF0F4F99),
    routeHalo = Color(0xFFFFFFFF), stars = 0f, legFront = Color(0xFF2B2E3A), legBack = Color(0xFF44485A),
)

/** Palet adegan yang sedang dipakai (diatur sekali per frame di [drawScene]). */
private var Night: SceneColors = NightScene

private val Orange = Color(0xFFF26B1D)
private val PinOrange = Color(0xFFEA5B0C)
private val Speed = Color(0xFFF7A36B)

private val EaseOutSoft = CubicBezierEasing(0.2f, 0.8f, 0.2f, 1f)
private val TrainEase = CubicBezierEasing(0.15f, 0.7f, 0.25f, 1f)
private val BusEase = CubicBezierEasing(0.2f, 0.65f, 0.2f, 1f)
private val WalkEase = CubicBezierEasing(0.3f, 0.1f, 0.4f, 1f)
private val DrawEase = CubicBezierEasing(0.65f, 0f, 0.35f, 1f)
private val Bounce = CubicBezierEasing(0.34f, 1.56f, 0.64f, 1f)
private val PinEase = CubicBezierEasing(0.34f, 1.4f, 0.64f, 1f)
private val EaseInOut = CubicBezierEasing(0.42f, 0f, 0.58f, 1f)
private val EaseOut = CubicBezierEasing(0f, 0f, 0.58f, 1f)

/** Kemajuan 0..1 sebuah animasi yang mulai di `delay` detik selama `dur` detik. */
private fun progress(t: Float, delay: Float, dur: Float, easing: Easing = LinearEasing): Float =
    easing.transform(((t - delay) / dur).coerceIn(0f, 1f))

/** Nilai keyframe (offset 0..1 → nilai), tiap ruas memakai `easing` seperti CSS. */
private fun keyframes(raw: Float, stops: List<Pair<Float, Float>>, easing: Easing): Float {
    val r = raw.coerceIn(0f, 1f)
    for (i in 0 until stops.size - 1) {
        val (o0, v0) = stops[i]
        val (o1, v1) = stops[i + 1]
        if (r <= o1) {
            val local = if (o1 == o0) 1f else (r - o0) / (o1 - o0)
            return v0 + (v1 - v0) * easing.transform(local)
        }
    }
    return stops.last().second
}

/** Animasi bolak-balik tak berujung (CSS `infinite alternate`), 0..1. */
private fun alternate(t: Float, delay: Float, period: Float, easing: Easing): Float {
    if (t < delay) return 0f
    val phase = (t - delay) / period
    val k = floor(phase)
    val f = phase - k
    return easing.transform(if (k.toInt() % 2 == 0) f else 1f - f)
}

private fun path(d: String): Path = PathParser().parsePathString(d).toPath()

/** Semua path SVG adegan, diparse sekali. */
private class ScenePaths {
    val birds = path("M0 0q4-4 8 0q4-4 8 0M14 10q3-3 6 0q3-3 6 0")
    val monasBase = path("M162 214h36v10h-36zM168 204h24v10h-24zM176.5 204l1.5-78h4l1.5 78zM173 126h14l-2 5h-10z")
    val flame = path("M180 104c4 6 6 10 6 14a6 6 0 0 1-12 0c0-4 2-8 6-14z")
    val trainSpeed = path("M352 6h40M358 16h46M350 26h34")
    val trainNose = path("M14 0H112V30H0V15Q2 2 14 0Z")
    val trainCab = path("M4 13Q6 4 16 3h7v10z")
    val panto = path("M160 0l8-8 8 8M156-8h24")
    val busSpeed = path("M-14 8h-34M-10 18h-44M-16 28h-26")
    val busBody = path("M6 0H92Q104 0 104 12V34H0V6Q0 0 6 0Z")
    val busWindshield = path("M92 4h4q4 0 4 6v10H92z")
    val haltePole = path("M330 250v39")
    val halteGlyph = path("M325 240h10v6h-10zM327 248v1.5M333 248v1.5")
    val route = path("M150 252C168 230 200 236 238 236S230 190 214 172 270 128 302 120")
    val pin = path("M302 120s-14-13-14-24a14 14 0 0 1 28 0c0 11-14 24-14 24z")
    val routeLength = PathMeasure().apply { setPath(route, false) }.length
}

/**
 * Splash pembuka. Tampil minimal [MIN_DURATION_S] detik dan sampai [isAppReady] true,
 * lalu memudar. Ketuk di mana saja untuk melewati.
 */
@Composable
fun RouteInSplash(isAppReady: Boolean, onExitStarted: () -> Unit = {}, onFinished: () -> Unit) {
    val context = LocalContext.current
    val reduceMotion = remember {
        Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
    }
    val paths = remember { ScenePaths() }
    var time by remember { mutableFloatStateOf(if (reduceMotion) 4f else 0f) }
    var exitStart by remember { mutableStateOf<Float?>(null) }
    var skipped by remember { mutableStateOf(false) }
    val ready by rememberUpdatedState(isAppReady)
    val finished by rememberUpdatedState(onFinished)
    val exitStarted by rememberUpdatedState(onExitStarted)

    LaunchedEffect(Unit) {
        val startNanos = withFrameNanos { it }
        val offset = time
        while (true) {
            val now = withFrameNanos { it }
            time = offset + (now - startNanos) / 1_000_000_000f
            val exit = exitStart
            if (exit == null && (skipped || (time >= MIN_DURATION_S && ready))) {
                exitStart = time
                exitStarted()
            } else if (exit != null && (time - exit) * 1000f >= EXIT_MS) {
                finished()
                break
            }
        }
    }

    val t = time
    val isDark = ThemeState.isDark
    val scene = if (isDark) NightScene else DayScene
    val exitProgress = exitStart?.let { ((t - it) * 1000f / EXIT_MS).coerceIn(0f, 1f) } ?: 0f

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .alpha(1f - exitProgress)
            .background(Brush.verticalGradient(listOf(scene.sky2, SurfaceSheet)))
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { skipped = true },
    ) {
        val sceneMaxHeight = maxHeight * 0.58f
        Column(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    val s = 1f + 0.06f * exitProgress
                    scaleX = s
                    scaleY = s
                },
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = androidx.compose.foundation.layout.Arrangement.Center,
        ) {
            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = sceneMaxHeight)
                    .aspectRatio(SCENE_W / SCENE_H),
            ) {
                drawScene(t, paths, isDark)
            }

            // Logo + nama
            val wordProgress = progress(t, 2.75f, 0.55f, EaseOutSoft)
            Row(
                modifier = Modifier
                    .padding(top = 22.dp)
                    .alpha(wordProgress)
                    .graphicsLayer { translationY = (1f - wordProgress) * 12.dp.toPx() },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Image(
                    painter = painterResource(R.drawable.ic_routein_logo),
                    contentDescription = null,
                    modifier = Modifier.size(34.dp).clip(RoundedCornerShape(9.dp)),
                )
                Spacer(Modifier.width(10.dp))
                Text(
                    buildAnnotatedString {
                        append("Route")
                        withStyle(SpanStyle(color = AccentPrimaryText)) { append("In") }
                    },
                    color = TextPrimary,
                    fontFamily = PlusJakartaSans,
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = 32.sp,
                    letterSpacing = (-1.1).sp,
                )
            }
            val tagProgress = progress(t, 2.9f, 0.55f, EaseOutSoft)
            Text(
                "Jalan kaki, naik bus, lanjut KRL.\nSatu rute, tanpa kelewatan halte.",
                modifier = Modifier
                    .padding(top = 12.dp, start = 32.dp, end = 32.dp)
                    .alpha(tagProgress)
                    .graphicsLayer { translationY = (1f - tagProgress) * 12.dp.toPx() },
                color = TextSecondary,
                fontFamily = PlusJakartaSans,
                fontWeight = FontWeight.Medium,
                fontSize = 14.sp,
                textAlign = TextAlign.Center,
                lineHeight = 20.sp,
            )
            Spacer(Modifier.height(24.dp))
        }

        // Teks bawah: ketuk untuk lewati, atau status memuat bila data belum siap.
        val skipProgress = progress(t, 3f, 0.4f, EaseOutSoft)
        Text(
            if (t >= MIN_DURATION_S && !isAppReady) "Menyiapkan jaringan transit Jabodetabek…" else "Ketuk untuk melewati",
            modifier = Modifier
                .align(LayoutAlignmentBottom)
                .navigationBarsPadding()
                .padding(bottom = 28.dp)
                .alpha(skipProgress),
            color = TextSecondary,
            fontFamily = PlusJakartaSans,
            fontWeight = FontWeight.SemiBold,
            fontSize = 12.sp,
        )
    }
}

private val LayoutAlignmentBottom = Alignment.BottomCenter

/** Gambar adegan pada koordinat viewBox 360×300, diskalakan ke kanvas. */
private fun DrawScope.drawScene(t: Float, p: ScenePaths, isDark: Boolean) {
    Night = if (isDark) NightScene else DayScene
    val s = min(size.width / SCENE_W, size.height / SCENE_H)
    val ox = (size.width - SCENE_W * s) / 2f
    val oy = size.height - SCENE_H * s
    withTransform({
        translate(ox, oy)
        scale(s, s, pivot = Offset.Zero)
    }) {
        clipRect(0f, 0f, SCENE_W, SCENE_H) {
            drawSky(t, p)
            drawBuildings(t, p)
            drawTrack(t)
            drawTrain(t, p)
            drawStreet(t, p)
            drawBus(t, p)
            drawWalker(t)
            drawRoute(t, p)
            // Tepi atas & bawah memudar ke latar (seperti mask-image di web).
            drawRect(
                Brush.verticalGradient(0f to Night.sky2, 1f to Color.Transparent, startY = 0f, endY = SCENE_H * 0.26f),
                size = Size(SCENE_W, SCENE_H * 0.26f),
            )
            drawRect(
                Brush.verticalGradient(0f to Color.Transparent, 1f to SurfaceSheet, startY = SCENE_H * 0.92f, endY = SCENE_H),
                topLeft = Offset(0f, SCENE_H * 0.92f),
                size = Size(SCENE_W, SCENE_H * 0.08f),
            )
        }
    }
}

private fun DrawScope.rect(color: Color, x: Float, y: Float, w: Float, h: Float, r: Float = 0f, alpha: Float = 1f) {
    if (r > 0f) {
        drawRoundRect(color, Offset(x, y), Size(w, h), CornerRadius(r, r), alpha = alpha)
    } else {
        drawRect(color, Offset(x, y), Size(w, h), alpha = alpha)
    }
}

private fun DrawScope.drawSky(t: Float, p: ScenePaths) {
    drawRect(Brush.verticalGradient(listOf(Night.sky1, Night.sky2), startY = 0f, endY = SCENE_H), size = Size(SCENE_W, SCENE_H))

    // Bintang berkelip.
    val stars = listOf(Triple(40f, 30f, 1.2f), Triple(118f, 18f, 1f), Triple(210f, 40f, 1.3f), Triple(300f, 22f, 1f), Triple(338f, 60f, 1.2f), Triple(160f, 62f, 0.9f))
    stars.forEachIndexed { i, (x, y, r) ->
        val n = i + 1
        val delay = when {
            n % 3 == 0 -> 0.9f
            n % 2 == 0 -> 0.5f
            else -> 0f
        }
        val a = 0.25f + 0.75f * alternate(t, delay, 1.6f, EaseInOut)
        if (Night.stars > 0f) drawCircle(Color.White, r, Offset(x, y), alpha = a * Night.stars)
    }

    // Bulan naik + cahaya berdenyut.
    val sun = progress(t, 0f, 1.1f, EaseOutSoft)
    translate(0f, 60f * (1f - sun)) {
        val glow = 1f + 0.12f * alternate(t, 0.8f, 2.4f, EaseInOut)
        drawCircle(Night.moonGlow, 44f * glow, Offset(78f, 96f), alpha = sun)
        drawCircle(Night.moon, 27f, Offset(78f, 96f), alpha = sun)
    }

    // Awan bergeser.
    val c1 = 40f - 70f * progress(t, 0f, 7f)
    translate(c1, 0f) {
        drawOval(Night.cloud, Offset(224f, 49f), Size(52f, 18f), alpha = 0.9f)
        drawOval(Night.cloud, Offset(223f, 42f), Size(26f, 20f), alpha = 0.9f)
        drawOval(Night.cloud, Offset(246f, 40f), Size(24f, 18f), alpha = 0.9f)
    }
    val c2 = -30f + 60f * progress(t, 0f, 8f)
    translate(c2, 0f) {
        drawOval(Night.cloud, Offset(132f, 28f), Size(36f, 12f), alpha = 0.7f)
        drawOval(Night.cloud, Offset(133f, 23f), Size(18f, 14f), alpha = 0.7f)
    }

    // Burung melintas.
    val birdRaw = ((t - 0.3f) / 3.4f).coerceIn(0f, 1f)
    val birdAlpha = keyframes(birdRaw, listOf(0f to 0f, 0.15f to 1f, 0.85f to 1f, 1f to 0f), LinearEasing)
    if (birdAlpha > 0f) {
        translate(-30f + 410f * birdRaw, 70f - 40f * birdRaw) {
            drawPath(p.birds, Night.bird, alpha = birdAlpha, style = Stroke(1.6f, cap = StrokeCap.Round))
        }
    }
}

private fun DrawScope.drawBuildings(t: Float, p: ScenePaths) {
    // Gedung jauh + Monas.
    val far = progress(t, 0.1f, 0.8f, EaseOutSoft)
    translate(0f, 46f * (1f - far)) {
        listOf(
            floatArrayOf(0f, 150f, 34f, 112f), floatArrayOf(30f, 128f, 26f, 134f),
            floatArrayOf(210f, 138f, 30f, 124f), floatArrayOf(236f, 160f, 24f, 102f),
            floatArrayOf(316f, 132f, 28f, 130f), floatArrayOf(340f, 156f, 24f, 106f),
        ).forEach { (x, y, w, h) -> rect(Night.far, x, y, w, h, alpha = far) }
        drawPath(p.monasBase, Night.monas, alpha = far)
        val flicker = alternate(t, 0.9f, 0.5f, EaseInOut)
        withTransform({ scale(1f - 0.1f * flicker, 1f + 0.18f * flicker, pivot = Offset(180f, 124f)) }) {
            drawPath(p.flame, Night.flame, alpha = far)
        }
    }

    // Gedung dekat + jendela menyala.
    val mid = progress(t, 0.25f, 0.8f, EaseOutSoft)
    translate(0f, 46f * (1f - mid)) {
        listOf(
            floatArrayOf(44f, 176f, 40f, 86f), floatArrayOf(92f, 160f, 34f, 102f),
            floatArrayOf(250f, 170f, 38f, 92f), floatArrayOf(296f, 186f, 30f, 76f),
        ).forEach { (x, y, w, h) -> rect(Night.mid, x, y, w, h, r = 2f, alpha = mid) }
        val windows = listOf(
            floatArrayOf(51f, 184f, 7f), floatArrayOf(63f, 184f, 7f), floatArrayOf(51f, 214f, 7f), floatArrayOf(72f, 214f, 7f),
            floatArrayOf(99f, 168f, 6f), floatArrayOf(113f, 168f, 6f), floatArrayOf(99f, 180f, 6f), floatArrayOf(113f, 216f, 6f),
            floatArrayOf(257f, 178f, 7f), floatArrayOf(273f, 178f, 7f), floatArrayOf(257f, 216f, 7f),
            floatArrayOf(303f, 194f, 6f), floatArrayOf(314f, 216f, 6f),
        )
        windows.forEachIndexed { i, (x, y, w) ->
            val n = i + 1
            val delay = when (n % 3) {
                0 -> 1.1f
                1 -> 1.3f
                else -> 1.5f
            }
            val on = progress(t, delay, 0.3f, EaseOut) * mid
            rect(Night.window, x, y, w, 6f, alpha = on)
        }
    }
}

private fun DrawScope.drawTrack(t: Float) {
    val a = progress(t, 0.35f, 0.5f, EaseOut)
    listOf(26f, 112f, 198f, 284f).forEach { x -> rect(Night.pillar, x, 200f, 10f, 62f, alpha = a) }
    rect(Night.deck, -4f, 194f, 368f, 8f, r = 1f, alpha = a)
    drawLine(Night.trainLine, Offset(0f, 194f), Offset(360f, 194f), strokeWidth = 1.4f, alpha = a)
    // Kabel listrik tergambar dari kiri.
    val wire = progress(t, 0.4f, 0.9f, EaseOut)
    if (wire > 0f) drawLine(Night.wire, Offset(0f, 150f), Offset(360f * wire, 150f), strokeWidth = 1f, alpha = a)
    drawLine(Night.wire, Offset(70f, 150f), Offset(70f, 194f), strokeWidth = 1f, alpha = a)
    drawLine(Night.wire, Offset(250f, 150f), Offset(250f, 194f), strokeWidth = 1f, alpha = a)
}

private fun DrawScope.drawTrain(t: Float, p: ScenePaths) {
    // KRL melaju dari kanan, mengerem, sedikit maju-mundur saat berhenti.
    val raw = ((t - 0.4f) / 1.55f).coerceIn(0f, 1f)
    val x = keyframes(raw, listOf(0f to 400f, 0.78f to -6f, 0.9f to 2f, 1f to 0f), TrainEase)
    translate(18f + x, 160f) {
        val speedRaw = ((t - 0.4f) / 1.3f).coerceIn(0f, 1f)
        val speedAlpha = keyframes(speedRaw, listOf(0f to 1f, 0.6f to 0.8f, 1f to 0f), EaseOut)
        if (speedAlpha > 0f) drawPath(p.trainSpeed, Speed, alpha = speedAlpha, style = Stroke(2.4f, cap = StrokeCap.Round))

        val glass = Night.trainGlass
        // Gerbong depan (moncong ke kiri).
        drawPath(p.trainNose, Night.trainBody)
        drawPath(p.trainNose, Night.trainLine, style = Stroke(0.8f))
        drawPath(p.trainCab, glass)
        listOf(30f, 50f, 70f, 90f).forEach { wx -> rect(glass, wx, 5f, 14f, 11f, r = 2f) }
        rect(Color(0xFFD7192A), 0f, 19f, 112f, 4f)
        rect(Orange, 0f, 24f, 112f, 1.6f)
        drawCircle(Color(0xFFFFD27A), 2f, Offset(5f, 26f))
        // Gerbong 2 & 3.
        listOf(115f, 230f).forEach { cx ->
            rect(Night.trainBody, cx, 0f, 112f, 30f, r = 3f)
            drawRoundRect(Night.trainLine, Offset(cx, 0f), Size(112f, 30f), CornerRadius(3f, 3f), style = Stroke(0.8f))
            for (k in 0 until 5) rect(glass, cx + 8f + k * 20f, 5f, 14f, 11f, r = 2f)
            rect(Color(0xFFD7192A), cx, 19f, 112f, 4f)
            rect(Orange, cx, 24f, 112f, 1.6f)
        }
        drawPath(p.panto, Color(0xFF5B524C), style = Stroke(1.4f, join = StrokeJoin.Round))
        rect(Color(0xFF3B3633), 112f, 12f, 3f, 10f)
        rect(Color(0xFF3B3633), 227f, 12f, 3f, 10f)
        listOf(10f, 82f, 125f, 197f, 240f, 312f).forEach { bx -> rect(Color(0xFF3B3633), bx, 30f, 20f, 4f, r = 2f) }
    }
}

private fun DrawScope.drawStreet(t: Float, p: ScenePaths) {
    rect(Night.road, 0f, 262f, 360f, 27f)
    // Marka putus-putus (14 garis, 12 jeda).
    var x = 0f
    while (x < 360f) {
        drawLine(Night.lane, Offset(x, 276f), Offset(min(x + 14f, 360f), 276f), strokeWidth = 2f, alpha = 0.7f)
        x += 26f
    }
    rect(Night.walkway, 0f, 289f, 360f, 11f)

    // Halte muncul memantul dari bawah.
    val pop = progress(t, 0.5f, 0.4f, Bounce)
    if (pop > 0f) {
        withTransform({ scale(1f, pop, pivot = Offset(330f, 289f)) }) {
            val a = pop.coerceIn(0f, 1f)
            drawPath(p.haltePole, Color(0xFF8C7D73), alpha = a, style = Stroke(2.4f))
            rect(Orange, 319f, 236f, 22f, 15f, r = 4f, alpha = a)
            drawPath(p.halteGlyph, Color.White, alpha = a, style = Stroke(1.6f, cap = StrokeCap.Round))
        }
    }
}

private fun DrawScope.drawBus(t: Float, p: ScenePaths) {
    // Bus TJ datang dari kiri lalu berhenti di halte (roda berputar, badan condong saat mengerem).
    val inProgress = progress(t, 0.6f, 1.7f, BusEase)
    translate(208f - 340f * (1f - inProgress), 240f) {
        val speedRaw = ((t - 0.6f) / 1.4f).coerceIn(0f, 1f)
        val speedAlpha = keyframes(speedRaw, listOf(0f to 1f, 0.6f to 0.8f, 1f to 0f), EaseOut)
        if (speedAlpha > 0f) drawPath(p.busSpeed, Speed, alpha = speedAlpha, style = Stroke(2.4f, cap = StrokeCap.Round))

        val brakeRaw = ((t - 2.25f) / 0.45f).coerceIn(0f, 1f)
        val brake = keyframes(brakeRaw, listOf(0f to 0f, 0.4f to 1f, 1f to 0f), EaseOut)
        withTransform({
            translate(0f, -1f * brake)
            rotate(2.2f * brake, pivot = Offset(52f, 34f))
        }) {
            drawPath(p.busBody, Night.busBody)
            drawPath(p.busWindshield, Night.busGlass)
            listOf(8f, 28f, 48f).forEach { wx -> rect(Night.busGlass, wx, 5f, 16f, 13f, r = 2f) }
            rect(Night.busDoor, 68f, 5f, 16f, 25f, r = 2f)
            rect(Color.White, 0f, 22f, 68f, 3f, alpha = 0.9f)
            rect(Color.White, 84f, 22f, 20f, 3f, alpha = 0.9f)
            rect(Color(0xFFF7A23B), 90f, -4f, 12f, 5f, r = 1.5f)
            drawCircle(Color(0xFFFFD27A), 2f, Offset(101f, 29f))
        }
        val spin = -1440f * (1f - inProgress)
        listOf(22f, 82f).forEach { wx ->
            translate(wx, 35f) {
                rotate(spin, pivot = Offset.Zero) {
                    drawCircle(Color(0xFF26211E), 7.5f, Offset.Zero)
                    drawCircle(Color(0xFFC9CCD6), 3.2f, Offset.Zero)
                    drawLine(Color(0xFF26211E), Offset(0f, -5f), Offset(0f, 5f), strokeWidth = 1.4f)
                    drawLine(Color(0xFF26211E), Offset(-5f, 0f), Offset(5f, 0f), strokeWidth = 1.4f)
                }
            }
        }
    }
}

private fun DrawScope.drawWalker(t: Float) {
    // Orang jalan kaki: 4 langkah penuh lalu berhenti dengan pose netral.
    val walk = progress(t, 0.3f, 2.8f, WalkEase)
    val bobActive = t >= 0.3f && t <= 0.3f + 0.35f * 8
    val bob = if (bobActive) alternate(t, 0.3f, 0.35f, EaseInOut) else 0f
    val swingActive = t >= 0.3f && t <= 0.3f + 0.7f * 4
    val swingRaw = if (swingActive) ((t - 0.3f) / 0.7f).let { it - floor(it) } else 0f
    val swing = if (swingActive) {
        keyframes(swingRaw, listOf(0f to 0f, 0.25f to 26f, 0.75f to -26f, 1f to 0f), EaseInOut)
    } else {
        0f
    }

    withTransform({
        translate(150f, 298f)
        scale(1.3f, 1.3f, pivot = Offset.Zero)
        translate(-175f * (1f - walk), -1.6f * bob)
    }) {
        fun limb(color: Color, top: Float, length: Float, width: Float, angle: Float) {
            rotate(angle, pivot = Offset(0f, top)) {
                drawLine(color, Offset(0f, top), Offset(0f, top + length), strokeWidth = width, cap = StrokeCap.Round)
            }
        }
        limb(Night.legBack, -17f, 17f, 4.5f, -swing) // kaki belakang
        limb(Color(0xFFC98D6A), -31f, 12f, 3.4f, swing) // lengan belakang
        rect(Color(0xFF2F6FB8), -8.5f, -33f, 6f, 11f, r = 2f) // tas
        drawLine(Orange, Offset(0f, -31f), Offset(0f, -17f), strokeWidth = 8f, cap = StrokeCap.Round) // badan
        limb(Night.legFront, -17f, 17f, 4.5f, swing) // kaki depan
        limb(Color(0xFFE6A57F), -31f, 12f, 3.4f, -swing) // lengan depan
        drawCircle(Color(0xFFE6A57F), 5f, Offset(0.5f, -38f)) // kepala
        drawArc(Color(0xFF2B2420), 180f, 180f, true, Offset(-4.5f, -44f), Size(10f, 10f)) // rambut
    }
}

private fun DrawScope.drawRoute(t: Float, p: ScenePaths) {
    // Garis rute: orang → bus → kereta → tujuan.
    val draw = progress(t, 2.05f, 0.7f, DrawEase)
    if (draw > 0f) {
        val segment = Path()
        PathMeasure().apply { setPath(p.route, false) }.getSegment(0f, p.routeLength * draw, segment, true)
        drawPath(segment, Night.routeHalo, alpha = 0.9f, style = Stroke(7.5f, cap = StrokeCap.Round, join = StrokeJoin.Round))
        drawPath(segment, Orange, style = Stroke(3.2f, cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
    listOf(Triple(238f, 236f, 2.25f), Triple(214f, 172f, 2.45f)).forEach { (x, y, delay) ->
        val pop = progress(t, delay, 0.35f, Bounce)
        if (pop > 0f) {
            scale(pop, pop, pivot = Offset(x, y)) {
                val a = pop.coerceIn(0f, 1f)
                drawCircle(Color.White, 4.5f, Offset(x, y), alpha = a)
                drawCircle(Orange, 4.5f, Offset(x, y), alpha = a, style = Stroke(2.4f))
            }
        }
    }

    // Riak di bawah pin.
    listOf(3f, 3.25f).forEach { delay ->
        val raw = (t - delay) / 1.1f
        if (raw in 0f..1f) {
            val r = EaseOut.transform(raw)
            val sc = 0.6f + 2.4f * r
            drawOval(
                Orange,
                topLeft = Offset(302f - 10f * sc, 120f - 4f * sc),
                size = Size(20f * sc, 8f * sc),
                alpha = 0.9f * (1f - r),
                style = Stroke(1.6f / sc.coerceAtLeast(1f)),
            )
        }
    }

    // Pin tujuan jatuh lalu memantul.
    val pinRaw = (t - 2.65f) / 0.55f
    if (pinRaw > 0f) {
        val a = keyframes(pinRaw, listOf(0f to 0f, 0.6f to 1f, 1f to 1f), PinEase).coerceIn(0f, 1f)
        val dy = keyframes(pinRaw, listOf(0f to -70f, 0.6f to 0f, 1f to 0f), PinEase)
        val sx = keyframes(pinRaw, listOf(0f to 0.7f, 0.6f to 1.05f, 1f to 1f), PinEase)
        val sy = keyframes(pinRaw, listOf(0f to 0.7f, 0.6f to 0.9f, 1f to 1f), PinEase)
        withTransform({
            translate(0f, dy)
            scale(sx, sy, pivot = Offset(302f, 120f))
        }) {
            drawPath(p.pin, PinOrange, alpha = a)
            drawCircle(Color.White, 5.5f, Offset(302f, 96f), alpha = a)
        }
    }
}
