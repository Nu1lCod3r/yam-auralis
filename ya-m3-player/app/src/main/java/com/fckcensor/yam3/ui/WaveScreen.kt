package com.fckcensor.yam3.ui

import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.fckcensor.yam3.data.TrackItem

data class WaveMood(val stationId: String, val label: String)

val WAVE_MOODS = listOf(
    WaveMood("user:onyourwave", "Моя волна"),
    WaveMood("mood:newyear", "Новогоднее ❄"),
    WaveMood("user:onyourwave,diversity:discover", "Незнакомое"),
    WaveMood("mood:energetic", "Бодрое"),
    WaveMood("mood:calm", "Спокойное"),
    WaveMood("mood:sad", "Грустное"),
    WaveMood("mood:happy", "Весёлое")
)

@Composable
fun MyWaveFullScreen(
    waveTracks: List<TrackItem>,
    currentTrack: TrackItem?,
    sourceLabel: String,
    likedTrackIds: Set<String>,
    positionMs: Long,
    durationMs: Long,
    selectedStationId: String,
    fckCount: Int,
    isPlaying: Boolean,
    isLoading: Boolean,
    onSelectMood: (WaveMood) -> Unit,
    onPlayPauseWave: () -> Unit,
    onToggleLike: (TrackItem) -> Unit,
    onDislike: (TrackItem) -> Unit,
    onSeekTo: (Long) -> Unit,
    onNext: () -> Unit,
    onPrev: () -> Unit,
    onOpenFullPlayer: () -> Unit,
    onOpenTrackMenu: (TrackItem) -> Unit,
    onOpenArtist: (TrackItem) -> Unit = {},
    onOpenWrapped: () -> Unit = {},
    onOpenSearch: () -> Unit,
    onOpenSettings: () -> Unit
) {
    val heroTrack = currentTrack ?: waveTracks.firstOrNull()
    val haptic = androidx.compose.ui.platform.LocalHapticFeedback.current
    val isLiked = heroTrack != null && heroTrack.id in likedTrackIds
    val rawProgress = if (durationMs > 0L) (positionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f) else 0f
    val animProgress by animateFloatAsState(
        targetValue = rawProgress,
        animationSpec = tween(durationMillis = 320, easing = LinearEasing),
        label = "waveProgress"
    )

    // Physical swipe state for album cover
    var dragOffsetX by remember { mutableFloatStateOf(0f) }
    val animOffsetX by animateFloatAsState(
        targetValue = dragOffsetX,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMedium),
        label = "coverDrag"
    )

    val primary = MaterialTheme.colorScheme.primary
    val secondary = MaterialTheme.colorScheme.secondary
    val tertiary = MaterialTheme.colorScheme.tertiary
    val primaryContainer = MaterialTheme.colorScheme.primaryContainer
    val tertiaryContainer = MaterialTheme.colorScheme.tertiaryContainer
    val surface = MaterialTheme.colorScheme.surface

    val beatEnergy by com.fckcensor.yam3.AudioBeatAnalyzer.beatEnergy.collectAsState()
    val beatState = animateFloatAsState(
        targetValue = if (isPlaying) beatEnergy else 0f,
        animationSpec = tween(durationMillis = 80, easing = LinearEasing),
        label = "beatSmooth"
    )
    val likeFlash = remember { Animatable(0f) }
    var prevTrackId by remember { mutableStateOf(heroTrack?.id) }
    var prevLiked by remember { mutableStateOf(isLiked) }
    LaunchedEffect(isLiked, heroTrack?.id) {
        val currentId = heroTrack?.id
        if (currentId == prevTrackId && isLiked && !prevLiked) {
            likeFlash.stop()
            likeFlash.animateTo(1f, animationSpec = tween(durationMillis = 55, easing = LinearEasing))
            likeFlash.animateTo(
                0f,
                animationSpec = tween(
                    durationMillis = 1200,
                    easing = CubicBezierEasing(0.16f, 0.88f, 0.32f, 1.0f)
                )
            )
        }
        prevTrackId = currentId
        prevLiked = isLiked
    }

    // Continuous monotonic frame clock (no 2π wrap jumps, buttery 60/120fps on all backgrounds)
    val animTimeSecState = remember { mutableFloatStateOf(0f) }
    val smoothBars = remember { FloatArray(24) }
    val isPlayingRef = rememberUpdatedState(isPlaying)
    LaunchedEffect(Unit) {
        var lastNanos = 0L
        while (true) {
            withFrameNanos { frameNanos ->
                if (lastNanos != 0L) {
                    val dt = ((frameNanos - lastNanos) / 1_000_000_000f).coerceIn(0f, 0.05f)
                    val speed = if (isPlayingRef.value) 1.0f else 0.25f
                    animTimeSecState.floatValue += dt * speed

                    // Smooth live 24-band FFT spectrum at display refresh rate
                    val src = com.fckcensor.yam3.AudioBeatAnalyzer.spectrumBands
                    val playingNow = isPlayingRef.value
                    val attack = (dt * 26f).coerceIn(0.15f, 0.75f)
                    val decay = (dt * 10f).coerceIn(0.06f, 0.35f)
                    for (b in 0 until 24) {
                        val target = if (playingNow) src[b] else 0.04f
                        val cur = smoothBars[b]
                        smoothBars[b] = if (target > cur) cur + (target - cur) * attack
                        else cur + (target - cur) * decay
                    }
                }
                lastNanos = frameNanos
            }
        }
    }
    val ampScaleState = animateFloatAsState(
        targetValue = if (isPlaying) 1.0f else 0.35f,
        animationSpec = tween(700),
        label = "waveAmp"
    )
    val wavePath = remember { Path() }
    val crestPath = remember { Path() }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colorStops = arrayOf(
                        0.0f to primaryContainer.copy(alpha = 0.85f),
                        0.38f to tertiaryContainer.copy(alpha = 0.38f),
                        0.72f to surface,
                        1.0f to surface
                    )
                )
            )
    ) {
        // Material 3 Expressive Living Aurora Orbs + 3-Layer Flowing Organic Waves (zero-recomposition draw phase)
        val context = androidx.compose.ui.platform.LocalContext.current
        var lowPowerDisableVisuals by remember { mutableStateOf(false) }
        DisposableEffect(context) {
            fun evaluatePowerState(batteryIntent: android.content.Intent? = null): Boolean {
                val pm = context.getSystemService(android.content.Context.POWER_SERVICE) as? android.os.PowerManager
                val powerSave = pm?.isPowerSaveMode == true
                val bIntent = batteryIntent ?: context.registerReceiver(
                    null,
                    android.content.IntentFilter(android.content.Intent.ACTION_BATTERY_CHANGED)
                )
                val level = bIntent?.getIntExtra(android.os.BatteryManager.EXTRA_LEVEL, -1) ?: -1
                val scale = bIntent?.getIntExtra(android.os.BatteryManager.EXTRA_SCALE, 100) ?: 100
                val pct = if (level >= 0 && scale > 0) (level * 100) / scale else 100
                return powerSave || pct < 20
            }
            lowPowerDisableVisuals = evaluatePowerState()
            val receiver = object : android.content.BroadcastReceiver() {
                override fun onReceive(ctx: android.content.Context?, intent: android.content.Intent?) {
                    lowPowerDisableVisuals = evaluatePowerState(
                        if (intent?.action == android.content.Intent.ACTION_BATTERY_CHANGED) intent else null
                    )
                }
            }
            val filter = android.content.IntentFilter().apply {
                addAction(android.os.PowerManager.ACTION_POWER_SAVE_MODE_CHANGED)
                addAction(android.content.Intent.ACTION_BATTERY_CHANGED)
            }
            context.registerReceiver(receiver, filter)
            onDispose { runCatching { context.unregisterReceiver(receiver) } }
        }

        val visualScale = if (lowPowerDisableVisuals) {
            0f
        } else {
            when (UiCustomization.waveVisualIntensity) {
                0 -> 0f
                1 -> 0.45f
                else -> 1f
            }
        }
        if (visualScale > 0f) {
        Canvas(modifier = Modifier.fillMaxSize().graphicsLayer { alpha = visualScale }) {
            val w = size.width
            val h = size.height
            val tSec = animTimeSecState.floatValue
            val phase = tSec * 0.72f
            val phaseSlow = tSec * 0.45f
            val ampScale = ampScaleState.value
            val beat = beatState.value
            val flash = likeFlash.value
            val orbBoost = 1f + beat * 0.42f + flash * 0.58f
            val alphaBoost = (beat * 0.32f + flash * 0.68f).coerceIn(0f, 0.78f)

            // 1. Beat-reactive + Like-flash Monet aurora orbs behind the cover
            val orb1X = w * (0.5f + 0.16f * kotlin.math.cos(phaseSlow.toDouble()).toFloat() * ampScale)
            val orb1Y = h * (0.34f + 0.05f * kotlin.math.sin(phaseSlow.toDouble()).toFloat() * ampScale)
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        Color.White.copy(alpha = (flash * 0.62f).coerceIn(0f, 0.62f)),
                        primary.copy(alpha = (0.32f + alphaBoost).coerceAtMost(0.98f)),
                        primaryContainer.copy(alpha = (0.12f + alphaBoost * 0.45f).coerceAtMost(0.65f)),
                        Color.Transparent
                    ),
                    center = Offset(orb1X, orb1Y),
                    radius = w * 0.62f * orbBoost
                ),
                center = Offset(orb1X, orb1Y),
                radius = w * 0.62f * orbBoost
            )

            val orb2X = w * (0.5f - 0.18f * kotlin.math.sin(phaseSlow.toDouble()).toFloat() * ampScale)
            val orb2Y = h * (0.44f + 0.06f * kotlin.math.cos(phaseSlow.toDouble()).toFloat() * ampScale)
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        tertiary.copy(alpha = (0.24f + alphaBoost * 0.9f).coerceAtMost(0.95f)),
                        Color.Transparent
                    ),
                    center = Offset(orb2X, orb2Y),
                    radius = w * 0.52f * orbBoost
                ),
                center = Offset(orb2X, orb2Y),
                radius = w * 0.52f * orbBoost
            )

            val orb3X = w * (0.5f + 0.12f * kotlin.math.sin(phase.toDouble()).toFloat() * ampScale)
            val orb3Y = h * (0.28f - 0.04f * kotlin.math.cos(phase.toDouble()).toFloat() * ampScale)
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        secondary.copy(alpha = (0.20f + alphaBoost * 0.85f).coerceAtMost(0.92f)),
                        Color.Transparent
                    ),
                    center = Offset(orb3X, orb3Y),
                    radius = w * 0.46f * orbBoost
                ),
                center = Offset(orb3X, orb3Y),
                radius = w * 0.46f * orbBoost
            )

            // 2. Helper to draw a flowing organic Material You wave ribbon (reusing Path to avoid GC pauses)
            fun drawWaveLayer(
                baseY: Float,
                amplitude: Float,
                freq: Float,
                layerPhase: Float,
                topColor: Color,
                bottomColor: Color,
                crestStrokeColor: Color? = null
            ) {
                wavePath.reset()
                if (crestStrokeColor != null) crestPath.reset()
                val steps = 28
                for (i in 0..steps) {
                    val x = w * i / steps
                    val norm = i.toFloat() / steps
                    val y = baseY +
                        kotlin.math.sin((norm * freq * Math.PI * 2.0 + layerPhase)).toFloat() * amplitude * ampScale +
                        kotlin.math.cos((norm * (freq * 0.5f) * Math.PI * 2.0 - layerPhase)).toFloat() * (amplitude * 0.45f) * ampScale
                    if (i == 0) {
                        wavePath.moveTo(x, y)
                        if (crestStrokeColor != null) crestPath.moveTo(x, y)
                    } else {
                        wavePath.lineTo(x, y)
                        if (crestStrokeColor != null) crestPath.lineTo(x, y)
                    }
                }
                wavePath.lineTo(w, h)
                wavePath.lineTo(0f, h)
                wavePath.close()

                drawPath(
                    path = wavePath,
                    brush = Brush.verticalGradient(
                        colors = listOf(topColor, bottomColor),
                        startY = baseY - amplitude,
                        endY = h
                    )
                )
                if (crestStrokeColor != null) {
                    drawPath(
                        path = crestPath,
                        color = crestStrokeColor,
                        style = Stroke(width = 2.dp.toPx())
                    )
                }
            }

            when (UiCustomization.waveVisualStyle) {
                0 -> {
                    // Back wave (tertiary aura)
                    drawWaveLayer(
                        baseY = h * 0.80f,
                        amplitude = 26.dp.toPx(),
                        freq = 1.15f,
                        layerPhase = phaseSlow,
                        topColor = tertiary.copy(alpha = 0.18f),
                        bottomColor = surface.copy(alpha = 0.0f)
                    )
                    // Mid wave (secondary aura)
                    drawWaveLayer(
                        baseY = h * 0.855f,
                        amplitude = 22.dp.toPx(),
                        freq = 1.45f,
                        layerPhase = -phase + 1.4f,
                        topColor = secondary.copy(alpha = 0.24f),
                        bottomColor = surface.copy(alpha = 0.4f)
                    )
                    // Front wave (primary Material You ribbon with luminous crest)
                    drawWaveLayer(
                        baseY = h * 0.905f,
                        amplitude = 18.dp.toPx(),
                        freq = 1.25f,
                        layerPhase = phase + 0.6f,
                        topColor = primary.copy(alpha = 0.30f),
                        bottomColor = primaryContainer.copy(alpha = 0.14f),
                        crestStrokeColor = primary.copy(alpha = 0.45f)
                    )
                }
                1 -> {
                    // Real 24-band FFT audio spectrum visualizer (sub-bass -> treble)
                    val bars = 24
                    val gap = 4.dp.toPx()
                    val barW = (w - gap * (bars + 1)) / bars
                    val maxBarH = h * 0.25f
                    val corner = androidx.compose.ui.geometry.CornerRadius(barW / 2f, barW / 2f)
                    for (i in 0 until bars) {
                        val energy = smoothBars[i].coerceIn(0.04f, 1f)
                        val barH = maxBarH * energy
                        val x = gap + i * (barW + gap)
                        drawRoundRect(
                            brush = Brush.verticalGradient(
                                colors = listOf(primary.copy(alpha = 0.56f), primaryContainer.copy(alpha = 0.14f)),
                                startY = h - barH,
                                endY = h
                            ),
                            topLeft = Offset(x, h - barH),
                            size = androidx.compose.ui.geometry.Size(barW, barH),
                            cornerRadius = corner
                        )
                    }
                }
                2 -> {
                    // Floating beat-reactive particles in the lower half
                    val count = 18
                    for (i in 0 until count) {
                        val seed = i * 1.618f
                        val x = w * (((i + 0.5f) / count) + 0.04f * kotlin.math.sin((phaseSlow + seed).toDouble()).toFloat())
                        val yNorm = 0.72f + 0.24f * (0.5f + 0.5f * kotlin.math.cos((phase * 0.7f + seed * 2.1f).toDouble()).toFloat())
                        val r = (5.dp.toPx() + (i % 4) * 3.dp.toPx()) * (1f + beat * 0.55f)
                        val col = when (i % 3) {
                            0 -> primary
                            1 -> secondary
                            else -> tertiary
                        }
                        drawCircle(
                            color = col.copy(alpha = (0.20f + beat * 0.28f).coerceAtMost(0.55f)),
                            radius = r,
                            center = Offset(x, h * yNorm)
                        )
                    }
                }
                3 -> {
                    // Concentric beat-reactive pulse rings expanding from cover center
                    val ringCx = w * 0.5f
                    val ringCy = h * 0.36f
                    val maxR = kotlin.math.hypot(w.toDouble(), h.toDouble()).toFloat() * 0.65f
                    val ringCount = 6
                    for (i in 0 until ringCount) {
                        val t = ((phaseSlow / (Math.PI * 2.0)).toFloat() + i.toFloat() / ringCount) % 1f
                        val r = maxR * t * (1f + beat * 0.14f)
                        val alpha = ((1f - t) * (0.28f + beat * 0.35f) * ampScale).coerceIn(0f, 0.65f)
                        drawCircle(
                            color = if (i % 2 == 0) primary.copy(alpha = alpha) else tertiary.copy(alpha = alpha),
                            radius = r,
                            center = Offset(ringCx, ringCy),
                            style = Stroke(width = (1.5f + (1f - t) * 2.5f).dp.toPx())
                        )
                    }
                }
                4 -> {
                    // Synthwave perspective neon grid in the lower third
                    val horizonY = h * 0.66f
                    val gridH = h - horizonY
                    val gridColor = primary.copy(alpha = (0.26f + beat * 0.24f).coerceAtMost(0.55f))
                    // Horizon glow
                    drawLine(
                        color = primary.copy(alpha = 0.48f),
                        start = Offset(0f, horizonY),
                        end = Offset(w, horizonY),
                        strokeWidth = 2.dp.toPx()
                    )
                    // Perspective vertical rays
                    val vLines = 12
                    for (i in -vLines / 2..vLines / 2) {
                        val topX = w * 0.5f + i * (w * 0.06f)
                        val bottomX = w * 0.5f + i * (w * 0.24f)
                        drawLine(
                            color = gridColor,
                            start = Offset(topX, horizonY),
                            end = Offset(bottomX, h),
                            strokeWidth = 1.2.dp.toPx()
                        )
                    }
                    // Scrolling horizontal perspective lines
                    val hLines = 8
                    val scroll = (phase / (Math.PI * 2.0)).toFloat() % 1f
                    for (i in 0 until hLines) {
                        val t = ((i.toFloat() / hLines) + scroll) % 1f
                        val y = horizonY + gridH * (t * t)
                        drawLine(
                            color = secondary.copy(alpha = (t * (0.35f + beat * 0.3f)).coerceAtMost(0.65f)),
                            start = Offset(0f, y),
                            end = Offset(w, y),
                            strokeWidth = (0.8f + t * 1.4f).dp.toPx()
                        )
                    }
                }
                5 -> {
                    // Vertical shimmering Aurora curtains
                    val ribbons = 7
                    for (i in 0 until ribbons) {
                        val norm = (i + 0.5f) / ribbons
                        val sway = kotlin.math.sin((phaseSlow * 1.2f + i * 0.9f).toDouble()).toFloat() * w * 0.08f
                        val rx = w * norm + sway
                        val rw = w * (0.18f + 0.05f * kotlin.math.cos((phase + i).toDouble()).toFloat())
                        val topY = h * (0.08f + 0.08f * kotlin.math.sin((phaseSlow + i * 1.3f).toDouble()).toFloat())
                        val col = when (i % 3) {
                            0 -> primary
                            1 -> tertiary
                            else -> secondary
                        }
                        drawRect(
                            brush = Brush.verticalGradient(
                                colors = listOf(
                                    Color.Transparent,
                                    col.copy(alpha = (0.14f + beat * 0.18f).coerceAtMost(0.36f)),
                                    Color.Transparent
                                ),
                                startY = topY,
                                endY = h * 0.92f
                            ),
                            topLeft = Offset(rx - rw / 2f, topY),
                            size = androidx.compose.ui.geometry.Size(rw, h * 0.85f)
                        )
                    }
                }
                6 -> {
                    // Starfield warp rays flying outward from cover center
                    val cx = w * 0.5f
                    val cy = h * 0.36f
                    val maxDist = kotlin.math.hypot(w.toDouble(), h.toDouble()).toFloat() * 0.72f
                    val starCount = 28
                    for (i in 0 until starCount) {
                        val angle = (i * 2.39996f) // golden angle distribution
                        val speed = 0.7f + (i % 4) * 0.22f
                        val t = ((phaseSlow * speed / (Math.PI * 2.0)).toFloat() + (i * 0.137f)) % 1f
                        val r1 = maxDist * (t * t)
                        val streak = (14.dp.toPx() + beat * 26.dp.toPx()) * t
                        val r2 = (r1 + streak).coerceAtMost(maxDist)
                        val cosA = kotlin.math.cos(angle.toDouble()).toFloat()
                        val sinA = kotlin.math.sin(angle.toDouble()).toFloat()
                        val alpha = (t * (0.45f + beat * 0.4f)).coerceIn(0f, 0.85f)
                        drawLine(
                            color = if (i % 3 == 0) primary.copy(alpha = alpha) else Color.White.copy(alpha = alpha * 0.7f),
                            start = Offset(cx + cosA * r1, cy + sinA * r1),
                            end = Offset(cx + cosA * r2, cy + sinA * r2),
                            strokeWidth = (1f + t * 1.8f).dp.toPx()
                        )
                    }
                }
                else -> { /* 7 = Off: no bottom waves */ }
            }
        }
        }

        // Gentle New Year snowfall overlay (auto-disabled on Power Save Mode / battery < 20%)
        if (UiCustomization.snowfallEnabled && !lowPowerDisableVisuals) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val snowProgress = (animTimeSecState.floatValue / 16f) % 1f
                val w = size.width
                val h = size.height
                for (i in 0 until 28) {
                    val seedX = ((i * 73 + 19) % 100) / 100f
                    val seedY = ((i * 41 + 7) % 100) / 100f
                    val speed = 0.7f + (i % 4) * 0.25f
                    val radius = (1.6f + (i % 3) * 1.1f).dp.toPx()
                    val y = ((seedY + snowProgress * speed) % 1f) * h
                    val drift = kotlin.math.sin((snowProgress * Math.PI * 2.0 * (1 + (i % 2)) + i).toDouble()).toFloat() * 14.dp.toPx()
                    val x = (seedX * w + drift + w) % w
                    val alpha = (0.18f + (i % 4) * 0.11f).coerceAtMost(0.55f)
                    drawCircle(
                        color = Color.White.copy(alpha = alpha),
                        radius = radius,
                        center = Offset(x, y)
                    )
                }
            }
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .padding(horizontal = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // Transparent top bar with geometrically centered title + Holiday Wrapped pill
            val isHolidayWrapped = remember {
                val cal = java.util.Calendar.getInstance()
                val m = cal.get(java.util.Calendar.MONTH)
                val d = cal.get(java.util.Calendar.DAY_OF_MONTH)
                (m == java.util.Calendar.DECEMBER && d >= 18) || (m == java.util.Calendar.JANUARY && d <= 10)
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 8.dp, bottom = 8.dp)
            ) {
                Surface(
                    shape = CircleShape,
                    color = if (isHolidayWrapped) MaterialTheme.colorScheme.primaryContainer
                    else MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.75f),
                    onClick = if (isHolidayWrapped) onOpenWrapped else onOpenSettings,
                    modifier = Modifier.align(Alignment.CenterStart)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        modifier = Modifier.padding(horizontal = 11.dp, vertical = 6.dp)
                    ) {
                        if (isHolidayWrapped) {
                            Icon(
                                Icons.Default.AutoAwesome,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(14.dp)
                            )
                            Text(
                                "Итоги ❄",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                        } else {
                            Text(
                                "v1.5",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.align(Alignment.Center)
                ) {
                    Icon(
                        Icons.Default.AutoAwesome,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        sourceLabel,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary
                    )
                }

                Row(
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                    modifier = Modifier.align(Alignment.CenterEnd)
                ) {
                    IconButton(onClick = onOpenSearch) {
                        Icon(Icons.Default.Search, contentDescription = "Поиск")
                    }
                    IconButton(onClick = onOpenSettings) {
                        Icon(Icons.Default.Settings, contentDescription = "Настройки")
                    }
                }
            }

            Spacer(Modifier.weight(0.32f))

            // Smooth crossfading artist headline
            Crossfade(
                targetState = heroTrack?.artist ?: "Моя волна",
                animationSpec = tween(260),
                label = "artistFade"
            ) { artist ->
                Text(
                    text = artist,
                    style = MaterialTheme.typography.displaySmall.copy(
                        fontWeight = FontWeight.Black,
                        letterSpacing = (-0.6).sp
                    ),
                    color = MaterialTheme.colorScheme.onSurface,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .clickable(enabled = heroTrack != null) { heroTrack?.let(onOpenArtist) }
                        .padding(horizontal = 8.dp, vertical = 2.dp)
                )
            }

            Spacer(Modifier.height(22.dp))

            // Interactive 3D cover stack with beat-reactive halo, spring physics & clipped ripple
            val coverShape = UiCustomization.resolveCoverShape()
            val curWaveIdx = remember(waveTracks, heroTrack?.id) {
                waveTracks.indexOfFirst { it.id == heroTrack?.id }
            }
            val nextWaveTrack = remember(waveTracks, curWaveIdx) {
                if (curWaveIdx >= 0) waveTracks.getOrNull(curWaveIdx + 1) else waveTracks.getOrNull(1)
            }
            val swipeProgress = ((-animOffsetX) / 220f).coerceIn(0f, 1f)

            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier.size(264.dp)
            ) {
                // Pulsing beat-reactive halo directly behind the cover
                if (visualScale > 0f) {
                    Canvas(modifier = Modifier.fillMaxSize().graphicsLayer { alpha = visualScale }) {
                        val beat = beatState.value
                        val haloRadius = (size.minDimension * 0.48f) * (1.0f + beat * 0.22f)
                        drawCircle(
                            brush = Brush.radialGradient(
                                colors = listOf(
                                    primary.copy(alpha = (0.34f + beat * 0.36f).coerceAtMost(0.75f)),
                                    tertiary.copy(alpha = (0.16f + beat * 0.18f).coerceAtMost(0.42f)),
                                    Color.Transparent
                                ),
                                center = center,
                                radius = haloRadius
                            ),
                            center = center,
                            radius = haloRadius
                        )
                    }
                }

                // Next track card peeking from the right in 3D stack (glides forward on left swipe)
                if (nextWaveTrack != null) {
                    Surface(
                        shape = coverShape,
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        border = androidx.compose.foundation.BorderStroke(
                            1.dp,
                            primary.copy(alpha = 0.18f + swipeProgress * 0.2f)
                        ),
                        shadowElevation = 10.dp,
                        modifier = Modifier
                            .size(214.dp)
                            .graphicsLayer {
                                val scale = 0.86f + swipeProgress * 0.12f
                                scaleX = scale
                                scaleY = scale
                                translationX = (26.dp.toPx()) * (1f - swipeProgress)
                                translationY = (6.dp.toPx()) * (1f - swipeProgress)
                                rotationZ = 4.5f * (1f - swipeProgress)
                                alpha = 0.55f + swipeProgress * 0.42f
                            }
                            .clip(coverShape)
                    ) {
                        if (!nextWaveTrack.coverUrl.isNullOrBlank()) {
                            AsyncImage(
                                model = nextWaveTrack.coverUrl,
                                contentDescription = null,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                        } else {
                            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                Icon(
                                    Icons.Default.MusicNote,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(54.dp)
                                )
                            }
                        }
                    }
                }

                // Active track Squircle cover
                Surface(
                    onClick = {
                        if (currentTrack != null) onOpenFullPlayer() else onPlayPauseWave()
                    },
                    shape = coverShape,
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    border = androidx.compose.foundation.BorderStroke(1.5.dp, primary.copy(alpha = 0.36f)),
                    shadowElevation = 22.dp,
                    modifier = Modifier
                        .graphicsLayer {
                            translationX = animOffsetX * 0.58f
                            rotationZ = (animOffsetX / 35f).coerceIn(-10f, 10f)
                            alpha = (1f - (kotlin.math.abs(animOffsetX) / 650f)).coerceIn(0.65f, 1f)
                        }
                        .size(218.dp)
                        .clip(coverShape)
                        .pointerInput(heroTrack?.id) {
                            detectHorizontalDragGestures(
                                onDragStart = { dragOffsetX = 0f },
                                onDragCancel = { dragOffsetX = 0f },
                                onDragEnd = {
                                    if (dragOffsetX < -90f) {
                                        if (UiCustomization.hapticsEnabled) haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.LongPress)
                                        onNext()
                                    } else if (dragOffsetX > 90f) {
                                        if (UiCustomization.hapticsEnabled) haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.LongPress)
                                        onPrev()
                                    }
                                    dragOffsetX = 0f
                                },
                                onHorizontalDrag = { _, dragAmount ->
                                    dragOffsetX = (dragOffsetX + dragAmount).coerceIn(-260f, 260f)
                                }
                            )
                        }
                ) {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Crossfade(
                            targetState = Pair(heroTrack?.id, heroTrack?.coverUrl),
                            animationSpec = tween(280),
                            label = "coverFade"
                        ) { (trackId, url) ->
                            key(trackId, url) {
                                if (url != null) {
                                    AsyncImage(
                                        model = url,
                                        contentDescription = null,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.fillMaxSize()
                                    )
                                } else {
                                    Icon(
                                        Icons.Default.MusicNote,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(68.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }

            Spacer(Modifier.height(28.dp))

            // Smooth spring shape morphing for Play/Pause (Circle <-> Clover) and Like (SoftHex <-> Burst)
            val playMorphDepth by animateFloatAsState(
                targetValue = if (isPlaying) 0.11f else 0.0f,
                animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessLow),
                label = "playMorph"
            )
            val likeMorphDepth by animateFloatAsState(
                targetValue = if (isLiked) 0.105f else 0.035f,
                animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMediumLow),
                label = "likeMorph"
            )
            val likeBgColor by animateColorAsState(
                targetValue = if (isLiked) MaterialTheme.colorScheme.primaryContainer
                else MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.90f),
                animationSpec = tween(260),
                label = "likeBg"
            )
            val likeIconColor by animateColorAsState(
                targetValue = if (isLiked) MaterialTheme.colorScheme.primary
                else MaterialTheme.colorScheme.onSurface,
                animationSpec = tween(260),
                label = "likeIcon"
            )

            // 3-piece M3 control row: [Play/Pause] [Track Title + Interactive Seek Bar] [Like]
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                FilledIconButton(
                    onClick = onPlayPauseWave,
                    shape = ScallopedShape(lobes = 4, depth = playMorphDepth),
                    colors = IconButtonDefaults.filledIconButtonColors(
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary
                    ),
                    modifier = Modifier.size(60.dp)
                ) {
                    if (isLoading) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(22.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.onPrimary
                        )
                    } else {
                        Icon(
                            if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                            contentDescription = "Play/Pause",
                            modifier = Modifier.size(30.dp)
                        )
                    }
                }

                // Track title pill acting as interactive tap & drag-to-seek progress bar
                var isScrubbing by remember(heroTrack?.id) { mutableStateOf(false) }
                var scrubFrac by remember(heroTrack?.id) { mutableFloatStateOf(0f) }
                val shownProgress = if (isScrubbing) scrubFrac else animProgress
                val shownPosMs = if (isScrubbing && durationMs > 0L) (scrubFrac * durationMs).toLong() else positionMs

                Surface(
                    shape = RoundedCornerShape(29.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.90f),
                    border = androidx.compose.foundation.BorderStroke(
                        if (isScrubbing) 1.5.dp else 1.dp,
                        primary.copy(alpha = if (isScrubbing) 0.55f else 0.16f)
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .height(58.dp)
                        .pointerInput(heroTrack?.id, durationMs) {
                            detectTapGestures { offset ->
                                if (durationMs > 0L && size.width > 0) {
                                    val frac = (offset.x / size.width.toFloat()).coerceIn(0f, 1f)
                                    if (UiCustomization.hapticsEnabled) haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.TextHandleMove)
                                    onSeekTo((frac * durationMs).toLong())
                                }
                            }
                        }
                        .pointerInput(heroTrack?.id, durationMs) {
                            detectHorizontalDragGestures(
                                onDragStart = { offset ->
                                    if (durationMs > 0L && size.width > 0) {
                                        isScrubbing = true
                                        scrubFrac = (offset.x / size.width.toFloat()).coerceIn(0f, 1f)
                                    }
                                },
                                onDragCancel = { isScrubbing = false },
                                onDragEnd = {
                                    if (isScrubbing && durationMs > 0L) {
                                        if (UiCustomization.hapticsEnabled) haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.TextHandleMove)
                                        onSeekTo((scrubFrac * durationMs).toLong())
                                    }
                                    isScrubbing = false
                                },
                                onHorizontalDrag = { change, _ ->
                                    change.consume()
                                    if (durationMs > 0L && size.width > 0) {
                                        scrubFrac = (change.position.x / size.width.toFloat()).coerceIn(0f, 1f)
                                    }
                                }
                            )
                        }
                ) {
                    Box(modifier = Modifier.fillMaxSize()) {
                        if (shownProgress > 0f) {
                            Box(
                                modifier = Modifier
                                    .fillMaxHeight()
                                    .fillMaxWidth(shownProgress)
                                    .clip(RoundedCornerShape(29.dp))
                                    .background(primary.copy(alpha = if (isScrubbing) 0.40f else 0.28f))
                            )
                        }
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center,
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(horizontal = 16.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                Text(
                                    text = heroTrack?.title ?: "Запустить Мою волну",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    textAlign = TextAlign.Center,
                                    modifier = Modifier.weight(1f, fill = false)
                                )
                                if (heroTrack?.isExplicit == true) {
                                    Surface(
                                        shape = RoundedCornerShape(4.dp),
                                        color = MaterialTheme.colorScheme.surfaceContainerHighest
                                    ) {
                                        Text(
                                            "E",
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp)
                                        )
                                    }
                                }
                                if (heroTrack != null && (heroTrack.isSpoofed || com.fckcensor.yam3.data.FckCensorEngine.isTrackSpoofed(heroTrack.id))) {
                                    Icon(
                                        Icons.Default.Edit,
                                        contentDescription = "FckCensor",
                                        tint = primary,
                                        modifier = Modifier.size(15.dp)
                                    )
                                }
                            }
                            if (durationMs > 0L) {
                                Text(
                                    text = "${formatWaveTime(shownPosMs)} / ${formatWaveTime(durationMs)}",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = if (isScrubbing) FontWeight.Bold else FontWeight.Normal,
                                    color = if (isScrubbing) primary else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }

                FilledTonalIconButton(
                    onClick = {
                        if (UiCustomization.hapticsEnabled) haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.LongPress)
                        heroTrack?.let(onToggleLike)
                    },
                    shape = ScallopedShape(lobes = 8, depth = likeMorphDepth),
                    colors = IconButtonDefaults.filledTonalIconButtonColors(
                        containerColor = likeBgColor,
                        contentColor = likeIconColor
                    ),
                    modifier = Modifier.size(60.dp)
                ) {
                    Icon(
                        if (isLiked) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                        contentDescription = "Мне нравится",
                        modifier = Modifier.size(24.dp)
                    )
                }
            }

            Spacer(Modifier.height(16.dp))

            // Quick action chips: Dislike + FckCensor
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.padding(bottom = 10.dp)
            ) {
                AssistChip(
                    onClick = { heroTrack?.let(onDislike) },
                    leadingIcon = { Icon(Icons.Default.ThumbDownOffAlt, null, modifier = Modifier.size(16.dp)) },
                    label = { Text("Не моё") },
                    shape = RoundedCornerShape(20.dp)
                )
                AssistChip(
                    onClick = { heroTrack?.let(onOpenTrackMenu) },
                    leadingIcon = { Icon(Icons.Default.Edit, null, modifier = Modifier.size(16.dp)) },
                    label = { Text("Цензура / Подмена") },
                    shape = RoundedCornerShape(20.dp)
                )
            }

            // Mood selector style from Settings: 0 = Pizza Wheel, 1 = Pills, 2 = Hidden
            when (UiCustomization.waveMoodStyle) {
                2 -> Spacer(Modifier.weight(1f))
                1 -> {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                        contentAlignment = Alignment.Center
                    ) {
                        LazyRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            contentPadding = PaddingValues(horizontal = 16.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            items(WAVE_MOODS) { mood ->
                                val isSelected = mood.stationId == selectedStationId
                                FilterChip(
                                    selected = isSelected,
                                    onClick = {
                                        if (UiCustomization.hapticsEnabled) {
                                            haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.TextHandleMove)
                                        }
                                        onSelectMood(mood)
                                    },
                                    label = { Text(mood.label) },
                                    shape = RoundedCornerShape(20.dp)
                                )
                            }
                        }
                    }
                }
                else -> {
                    // Interactive pizza-slice radial mood wheel with shortest-path wrap animation
                    val moodCount = WAVE_MOODS.size
                    val sliceSweepDeg = 360f / moodCount
                    val selectedMoodIdx = remember(selectedStationId) {
                        WAVE_MOODS.indexOfFirst { it.stationId == selectedStationId }.coerceAtLeast(0)
                    }
                    var unwrappedTargetIdx by remember { mutableFloatStateOf(selectedMoodIdx.toFloat()) }
                    LaunchedEffect(selectedMoodIdx) {
                        val currentMod = ((kotlin.math.round(unwrappedTargetIdx).toInt() % moodCount) + moodCount) % moodCount
                        var shortestDelta = selectedMoodIdx - currentMod
                        if (shortestDelta > moodCount / 2) shortestDelta -= moodCount
                        if (shortestDelta < -moodCount / 2) shortestDelta += moodCount
                        unwrappedTargetIdx += shortestDelta
                    }
                    var wheelDragPx by remember { mutableFloatStateOf(0f) }
                    val animWheelIdx by animateFloatAsState(
                        targetValue = unwrappedTargetIdx - (wheelDragPx / 120f),
                        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMediumLow),
                        label = "pizzaWheelIdx"
                    )

                    BoxWithConstraints(
                        modifier = Modifier
                            .layout { measurable, constraints ->
                                val extraPx = 40.dp.roundToPx()
                                val placeable = measurable.measure(
                                    constraints.copy(
                                        minWidth = constraints.minWidth + extraPx,
                                        maxWidth = constraints.maxWidth + extraPx
                                    )
                                )
                                layout(placeable.width, placeable.height) {
                                    placeable.place(0, 0)
                                }
                            }
                            .weight(1f)
                            .padding(top = 8.dp)
                            .pointerInput(selectedMoodIdx) {
                                detectHorizontalDragGestures(
                                    onDragStart = { wheelDragPx = 0f },
                                    onDragCancel = { wheelDragPx = 0f },
                                    onDragEnd = {
                                        val deltaSteps = kotlin.math.round(-wheelDragPx / 95f).toInt()
                                        if (deltaSteps != 0) {
                                            val targetIdx = ((selectedMoodIdx + deltaSteps) % moodCount + moodCount) % moodCount
                                            if (UiCustomization.hapticsEnabled) {
                                                haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.LongPress)
                                            }
                                            onSelectMood(WAVE_MOODS[targetIdx])
                                        }
                                        wheelDragPx = 0f
                                    },
                                    onHorizontalDrag = { change, dragAmount ->
                                        change.consume()
                                        wheelDragPx = (wheelDragPx + dragAmount).coerceIn(-360f, 360f)
                                    }
                                )
                            }
                            .pointerInput(selectedMoodIdx) {
                                detectTapGestures { tapOffset ->
                                    val cx = size.width / 2f
                                    val radius = size.width * 0.68f
                                    val cy = radius + 12.dp.toPx()
                                    val dx = tapOffset.x - cx
                                    val dy = tapOffset.y - cy
                                    val dist = kotlin.math.hypot(dx.toDouble(), dy.toDouble()).toFloat()
                                    if (dist <= radius) {
                                        val tapAngleFromTop = Math.toDegrees(kotlin.math.atan2(dy.toDouble(), dx.toDouble())).toFloat() + 90f
                                        val stepDelta = kotlin.math.round(tapAngleFromTop / sliceSweepDeg).toInt()
                                        val targetIdx = ((selectedMoodIdx + stepDelta) % moodCount + moodCount) % moodCount
                                        if (targetIdx != selectedMoodIdx) {
                                            if (UiCustomization.hapticsEnabled) {
                                                haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.TextHandleMove)
                                            }
                                            onSelectMood(WAVE_MOODS[targetIdx])
                                        }
                                    }
                                }
                            },
                        contentAlignment = Alignment.TopCenter
                    ) {
                        val density = androidx.compose.ui.platform.LocalDensity.current
                        val widthPx = constraints.maxWidth.toFloat()
                        val radiusPx = widthPx * 0.68f
                        val topInsetPx = with(density) { 12.dp.toPx() }
                        val onSurfaceColor = MaterialTheme.colorScheme.onSurface
                        val surfaceHighColor = MaterialTheme.colorScheme.surfaceContainerHigh

                        Canvas(modifier = Modifier.fillMaxSize()) {
                            val cx = size.width / 2f
                            val cy = radiusPx + topInsetPx
                            val arcTopLeft = Offset(cx - radiusPx, cy - radiusPx)
                            val arcSize = androidx.compose.ui.geometry.Size(radiusPx * 2f, radiusPx * 2f)

                            val normAnim = ((animWheelIdx % moodCount) + moodCount) % moodCount
                            var activeStartDeg = 0f
                            var hasActive = false

                            for (i in 0 until moodCount) {
                                var diff = i - normAnim
                                while (diff > moodCount / 2f) diff -= moodCount
                                while (diff < -moodCount / 2f) diff += moodCount

                                val centerAngleDeg = -90f + diff * sliceSweepDeg
                                val startAngleDeg = centerAngleDeg - sliceSweepDeg / 2f
                                val isActive = kotlin.math.abs(diff) < 0.45f
                                if (isActive) {
                                    activeStartDeg = startAngleDeg
                                    hasActive = true
                                }

                                // Fill wedge
                                drawArc(
                                    color = if (isActive) primary.copy(alpha = 0.28f)
                                    else surfaceHighColor.copy(alpha = 0.72f),
                                    startAngle = startAngleDeg,
                                    sweepAngle = sliceSweepDeg,
                                    useCenter = true,
                                    topLeft = arcTopLeft,
                                    size = arcSize
                                )

                                // Radial pizza-slice divider line from center to rim
                                val rad = Math.toRadians(startAngleDeg.toDouble())
                                val edgeX = cx + (kotlin.math.cos(rad) * radiusPx).toFloat()
                                val edgeY = cy + (kotlin.math.sin(rad) * radiusPx).toFloat()
                                drawLine(
                                    color = primary.copy(alpha = 0.32f),
                                    start = Offset(cx, cy),
                                    end = Offset(edgeX, edgeY),
                                    strokeWidth = 1.5.dp.toPx()
                                )
                            }

                            // Outer wheel rim
                            drawCircle(
                                color = primary.copy(alpha = 0.38f),
                                radius = radiusPx,
                                center = Offset(cx, cy),
                                style = Stroke(width = 1.6.dp.toPx())
                            )

                            // Full-width accent arc covering 100% of the active slice cleanly
                            if (hasActive) {
                                drawArc(
                                    color = primary,
                                    startAngle = activeStartDeg,
                                    sweepAngle = sliceSweepDeg,
                                    useCenter = false,
                                    topLeft = arcTopLeft,
                                    size = arcSize,
                                    style = Stroke(width = 3.2.dp.toPx(), cap = androidx.compose.ui.graphics.StrokeCap.Butt)
                                )
                            }

                            // Top pointer dot at 12 o'clock
                            drawCircle(
                                color = primary,
                                radius = 4.dp.toPx(),
                                center = Offset(cx, topInsetPx)
                            )
                        }

                        // Mood label + icon centered inside each visible pizza slice
                        val labelRadiusPx = radiusPx * 0.74f
                        val normAnim = ((animWheelIdx % moodCount) + moodCount) % moodCount
                        WAVE_MOODS.forEachIndexed { idx, mood ->
                            var diff = idx - normAnim
                            while (diff > moodCount / 2f) diff -= moodCount
                            while (diff < -moodCount / 2f) diff += moodCount

                            if (kotlin.math.abs(diff) <= 1.6f) {
                                val angleDeg = diff * sliceSweepDeg
                                val angleRad = Math.toRadians(angleDeg.toDouble())
                                val xPx = (kotlin.math.sin(angleRad) * labelRadiusPx).toFloat()
                                val yPx = topInsetPx + (radiusPx - (kotlin.math.cos(angleRad) * labelRadiusPx).toFloat())
                                val isCenter = kotlin.math.abs(diff) < 0.45f
                                val sliceAlpha = (1f - kotlin.math.abs(diff) * 0.30f).coerceIn(0.42f, 1f)
                                val moodIcon = when (mood.stationId) {
                                    "user:onyourwave" -> Icons.Default.AutoAwesome
                                    "mood:newyear" -> Icons.Default.AcUnit
                                    "user:onyourwave,diversity:discover" -> Icons.Default.Explore
                                    "mood:energetic" -> Icons.Default.Bolt
                                    "mood:calm" -> Icons.Default.Spa
                                    "mood:sad" -> Icons.Default.WaterDrop
                                    else -> Icons.Default.WbSunny
                                }

                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(7.dp),
                                    modifier = Modifier
                                        .graphicsLayer {
                                            translationX = xPx
                                            translationY = yPx - 38.dp.toPx()
                                            rotationZ = angleDeg
                                            alpha = sliceAlpha
                                        }
                                        .widthIn(max = 152.dp)
                                ) {
                                    Text(
                                        text = mood.label.replace(" ❄", ""),
                                        fontSize = if (isCenter) 18.sp else 15.sp,
                                        fontWeight = if (isCenter) FontWeight.Bold else FontWeight.SemiBold,
                                        color = if (isCenter) onSurfaceColor else onSurfaceColor.copy(alpha = 0.82f),
                                        textAlign = TextAlign.Center,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Icon(
                                        imageVector = moodIcon,
                                        contentDescription = null,
                                        tint = if (isCenter) primary else primary.copy(alpha = 0.80f),
                                        modifier = Modifier.size(if (isCenter) 36.dp else 28.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun formatWaveTime(ms: Long): String {
    val sec = (ms / 1000).coerceAtLeast(0L)
    return "%d:%02d".format(sec / 60, sec % 60)
}
