package com.fckcensor.yam3.ui

import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.*
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.fckcensor.yam3.data.LyricLine
import com.fckcensor.yam3.data.TrackItem
import com.fckcensor.yam3.data.YandexMusicApi
import kotlin.math.sin

/**
 * Material 3 Expressive Squiggly / Wavy Progress Bar ("змейка").
 * Smoothly animates a flowing sine wave while playing and flattens when paused.
 */
@Composable
fun SquigglyProgressBar(
    progress: Float,
    isPlaying: Boolean,
    onSeek: (Float) -> Unit,
    modifier: Modifier = Modifier,
    activeColor: Color = MaterialTheme.colorScheme.primary,
    inactiveColor: Color = MaterialTheme.colorScheme.surfaceContainerHighest
) {
    val clamped = progress.coerceIn(0f, 1f)
    val ampFraction by animateFloatAsState(
        targetValue = if (isPlaying) 1f else 0f,
        animationSpec = tween(420),
        label = "squigglyAmp"
    )
    val infinite = rememberInfiniteTransition(label = "squigglyWave")
    val phaseState = infinite.animateFloat(
        initialValue = 0f,
        targetValue = (2.0 * Math.PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(1400, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "squigglyPhase"
    )
    val wavePath = remember { Path() }

    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(28.dp)
            .pointerInput(Unit) {
                detectTapGestures { offset ->
                    val frac = (offset.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f)
                    onSeek(frac)
                }
            }
            .pointerInput(Unit) {
                detectHorizontalDragGestures { change, _ ->
                    change.consume()
                    val frac = (change.position.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f)
                    onSeek(frac)
                }
            }
    ) {
        val w = size.width
        val cy = size.height / 2f
        val activeX = w * clamped
        val strokePx = 3.5.dp.toPx()
        val maxAmp = 4.dp.toPx() * ampFraction
        val waveLen = 22.dp.toPx()
        val phase = phaseState.value

        // 1. Inactive straight track ahead of thumb
        if (activeX < w) {
            drawLine(
                color = inactiveColor,
                start = Offset(activeX, cy),
                end = Offset(w, cy),
                strokeWidth = strokePx,
                cap = StrokeCap.Round
            )
        }

        // 2. Active squiggly sine wave ("змейка")
        if (activeX > 1f) {
            wavePath.reset()
            val step = 3.dp.toPx().coerceAtLeast(2f)
            var x = 0f
            wavePath.moveTo(0f, cy + sin((-phase).toDouble()).toFloat() * maxAmp)
            while (x < activeX) {
                x = (x + step).coerceAtMost(activeX)
                val angle = (x / waveLen) * (2.0 * Math.PI) - phase
                val y = cy + sin(angle).toFloat() * maxAmp
                wavePath.lineTo(x, y)
            }
            drawPath(
                path = wavePath,
                color = activeColor,
                style = Stroke(width = strokePx, cap = StrokeCap.Round)
            )
        }

        // 3. Expressive vertical pill thumb
        val thumbH = 16.dp.toPx()
        val thumbW = 4.dp.toPx()
        drawLine(
            color = activeColor,
            start = Offset(activeX.coerceIn(thumbW, w - thumbW), cy - thumbH / 2f),
            end = Offset(activeX.coerceIn(thumbW, w - thumbW), cy + thumbH / 2f),
            strokeWidth = thumbW,
            cap = StrokeCap.Round
        )
    }
}

@Composable
fun LandscapePlayerScreen(
    currentTrack: TrackItem?,
    queue: List<TrackItem>,
    sourceLabel: String,
    isWaveActive: Boolean = false,
    isPlaying: Boolean,
    isLiked: Boolean,
    positionMs: Long,
    durationMs: Long,
    onTogglePlayPause: () -> Unit,
    onPrev: () -> Unit,
    onNext: () -> Unit,
    onToggleLike: () -> Unit,
    onDislike: () -> Unit,
    onSeekTo: (Long) -> Unit,
    onSelectQueueIndex: (Int) -> Unit,
    onMore: (TrackItem) -> Unit
) {
    val primary = MaterialTheme.colorScheme.primary
    val secondary = MaterialTheme.colorScheme.secondary
    val tertiary = MaterialTheme.colorScheme.tertiary
    val primaryContainer = MaterialTheme.colorScheme.primaryContainer
    val surface = MaterialTheme.colorScheme.surface
    val onSurface = MaterialTheme.colorScheme.onSurface
    val haptic = androidx.compose.ui.platform.LocalHapticFeedback.current
    val dur = durationMs.coerceAtLeast(1L)
    val progress = (positionMs.toFloat() / dur.toFloat()).coerceIn(0f, 1f)

    val beatEnergy by com.fckcensor.yam3.AudioBeatAnalyzer.beatEnergy.collectAsState()
    val beatState = animateFloatAsState(
        targetValue = if (isPlaying) beatEnergy else 0f,
        animationSpec = tween(90, easing = LinearEasing),
        label = "landBeat"
    )
    val infinite = rememberInfiniteTransition(label = "landAurora")
    val phaseSlowState = infinite.animateFloat(
        initialValue = 0f,
        targetValue = (2.0 * Math.PI).toFloat(),
        animationSpec = infiniteRepeatable(tween(14000, easing = LinearEasing), RepeatMode.Restart),
        label = "landPhaseSlow"
    )
    val snowProgressState = infinite.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(16000, easing = LinearEasing), RepeatMode.Restart),
        label = "landSnow"
    )

    var showLyricsPane by remember(isWaveActive) { mutableStateOf(isWaveActive) }
    var lyricsLines by remember(currentTrack?.id) { mutableStateOf<List<LyricLine>>(emptyList()) }
    var loadingLyrics by remember(currentTrack?.id) { mutableStateOf(false) }
    val lyricsListState = rememberLazyListState()

    LaunchedEffect(showLyricsPane, currentTrack?.id) {
        val tr = currentTrack
        if (showLyricsPane && tr != null && lyricsLines.isEmpty()) {
            loadingLyrics = true
            lyricsLines = YandexMusicApi.fetchSyncedLyrics(tr.artist, tr.title, tr.id)
            loadingLyrics = false
        }
    }

    val activeLyricIdx = remember(positionMs, lyricsLines) {
        if (lyricsLines.isEmpty() || lyricsLines.first().timeMs < 0L) -1
        else lyricsLines.indexOfLast { it.timeMs <= positionMs }
    }

    LaunchedEffect(currentTrack?.id) {
        lyricsListState.scrollToItem(0)
    }

    LaunchedEffect(activeLyricIdx, showLyricsPane) {
        if (showLyricsPane && activeLyricIdx >= 0) {
            lyricsListState.animateScrollToItem(activeLyricIdx, scrollOffset = 0)
        }
    }

    Surface(
        color = surface,
        contentColor = onSurface,
        modifier = Modifier.fillMaxSize()
    ) {
        Box(Modifier.fillMaxSize()) {
            // 1. Ambient stretched cover art backdrop
            if (!currentTrack?.coverUrl.isNullOrBlank()) {
                AsyncImage(
                    model = currentTrack?.coverUrl,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            alpha = 0.18f
                            scaleX = 1.25f
                            scaleY = 1.25f
                        }
                )
            }
            // Gentle New Year snowfall overlay in Landscape mode
            if (UiCustomization.snowfallEnabled) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val snowProgress = snowProgressState.value
                    val w = size.width
                    val h = size.height
                    for (i in 0 until 28) {
                        val seedX = ((i * 73 + 19) % 100) / 100f
                        val seedY = ((i * 41 + 7) % 100) / 100f
                        val speed = 0.7f + (i % 4) * 0.22f
                        val y = ((seedY + snowProgress * speed) % 1f) * h
                        val drift = sin((snowProgress * Math.PI * 2.0 + i).toDouble()).toFloat() * 14.dp.toPx()
                        val x = (seedX * w + drift).coerceIn(0f, w)
                        val r = (1.6f + (i % 3) * 1.1f).dp.toPx()
                        drawCircle(
                            color = Color.White.copy(alpha = 0.24f + (i % 3) * 0.14f),
                            radius = r,
                            center = Offset(x, y)
                        )
                    }
                }
            }
            // 2. Beat-reactive Monet Aurora Orbs backdrop
            Canvas(modifier = Modifier.fillMaxSize()) {
                val w = size.width
                val h = size.height
                val p = phaseSlowState.value.toDouble()
                val beat = beatState.value
                val boost = 1f + beat * 0.35f
                val aBoost = (beat * 0.25f).coerceIn(0f, 0.35f)

                val o1 = Offset(w * (0.24f + 0.08f * kotlin.math.cos(p).toFloat()), h * (0.38f + 0.10f * kotlin.math.sin(p).toFloat()))
                drawCircle(
                    brush = Brush.radialGradient(
                        listOf(primary.copy(alpha = (0.34f + aBoost).coerceAtMost(0.75f)), Color.Transparent),
                        center = o1,
                        radius = h * 0.85f * boost
                    ),
                    center = o1,
                    radius = h * 0.85f * boost
                )
                val o2 = Offset(w * (0.76f - 0.08f * kotlin.math.sin(p).toFloat()), h * (0.62f - 0.10f * kotlin.math.cos(p).toFloat()))
                drawCircle(
                    brush = Brush.radialGradient(
                        listOf(tertiary.copy(alpha = (0.26f + aBoost * 0.8f).coerceAtMost(0.65f)), Color.Transparent),
                        center = o2,
                        radius = h * 0.80f * boost
                    ),
                    center = o2,
                    radius = h * 0.80f * boost
                )
                val o3 = Offset(w * (0.48f + 0.06f * kotlin.math.sin(p * 2.0).toFloat()), h * 0.22f)
                drawCircle(
                    brush = Brush.radialGradient(
                        listOf(secondary.copy(alpha = (0.20f + aBoost * 0.7f).coerceAtMost(0.55f)), Color.Transparent),
                        center = o3,
                        radius = h * 0.65f * boost
                    ),
                    center = o3,
                    radius = h * 0.65f * boost
                )
            }

            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .systemBarsPadding()
                    .padding(horizontal = 20.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(20.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Left pane: Cover + Info + Controls + Compact Squiggly Progress Bar
                Column(
                    modifier = Modifier
                        .weight(0.44f)
                        .fillMaxHeight(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Surface(
                        shape = SquircleShape(3.4),
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        tonalElevation = 8.dp,
                        shadowElevation = 14.dp,
                        border = androidx.compose.foundation.BorderStroke(1.dp, primary.copy(alpha = 0.28f)),
                        modifier = Modifier.size(138.dp)
                    ) {
                        if (!currentTrack?.coverUrl.isNullOrBlank()) {
                            AsyncImage(
                                model = currentTrack?.coverUrl,
                                contentDescription = null,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                        } else {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(Icons.Default.MusicNote, null, modifier = Modifier.size(44.dp))
                            }
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    Text(
                        text = currentTrack?.let { if (it.isSpoofed) "${it.title} ✎" else it.title } ?: "Ничего не играет",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = currentTrack?.artist ?: sourceLabel,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(Modifier.height(10.dp))
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        IconButton(onClick = {
                            haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.LongPress)
                            onDislike()
                        }, modifier = Modifier.size(46.dp)) {
                            Icon(Icons.Default.ThumbDownOffAlt, contentDescription = "Дизлайк", tint = onSurface, modifier = Modifier.size(24.dp))
                        }
                        FilledTonalIconButton(
                            onClick = {
                                haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.TextHandleMove)
                                onPrev()
                            },
                            shape = SoftHexShape(),
                            modifier = Modifier.size(52.dp)
                        ) {
                            Icon(Icons.Default.SkipPrevious, contentDescription = "Назад", modifier = Modifier.size(28.dp))
                        }
                        val playMorph by animateFloatAsState(
                            targetValue = if (isPlaying) 0.11f else 0f,
                            animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessLow),
                            label = "landPlayMorph"
                        )
                        FloatingActionButton(
                            onClick = {
                                haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.TextHandleMove)
                                onTogglePlayPause()
                            },
                            shape = ScallopedShape(lobes = 4, depth = playMorph),
                            containerColor = primary,
                            contentColor = MaterialTheme.colorScheme.onPrimary,
                            modifier = Modifier.size(66.dp)
                        ) {
                            Icon(
                                if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                                contentDescription = "Пауза / Плей",
                                modifier = Modifier.size(34.dp)
                            )
                        }
                        FilledTonalIconButton(
                            onClick = {
                                haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.TextHandleMove)
                                onNext()
                            },
                            shape = SoftHexShape(),
                            modifier = Modifier.size(52.dp)
                        ) {
                            Icon(Icons.Default.SkipNext, contentDescription = "Вперёд", modifier = Modifier.size(28.dp))
                        }
                        IconButton(onClick = {
                            haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.LongPress)
                            onToggleLike()
                        }, modifier = Modifier.size(46.dp)) {
                            Icon(
                                if (isLiked) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                                contentDescription = "Лайк",
                                tint = if (isLiked) primary else onSurface,
                                modifier = Modifier.size(24.dp)
                            )
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    // Compact Squiggly Progress Bar strictly under the cover & controls
                    SquigglyProgressBar(
                        progress = progress,
                        isPlaying = isPlaying,
                        onSeek = { frac -> onSeekTo((frac * dur).toLong()) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 8.dp)
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            formatLandTime(positionMs),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            formatLandTime(durationMs),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                // Right pane: Frosted Monet card with Queue <-> Synced Lyrics
                val panelBg = MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = 0.78f)
                Surface(
                    shape = RoundedCornerShape(26.dp),
                    color = panelBg,
                    border = androidx.compose.foundation.BorderStroke(1.dp, primary.copy(alpha = 0.18f)),
                    modifier = Modifier
                        .weight(0.56f)
                        .fillMaxHeight()
                ) {
                    Column(Modifier.fillMaxSize().padding(12.dp)) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 4.dp, vertical = 2.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (!isWaveActive) {
                                FilterChip(
                                    selected = !showLyricsPane,
                                    onClick = { showLyricsPane = false },
                                    leadingIcon = { Icon(Icons.AutoMirrored.Filled.QueueMusic, null, modifier = Modifier.size(16.dp)) },
                                    label = { Text("$sourceLabel (${queue.size})", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                    shape = RoundedCornerShape(20.dp)
                                )
                            }
                            FilterChip(
                                selected = showLyricsPane || isWaveActive,
                                onClick = { showLyricsPane = true },
                                leadingIcon = { Icon(Icons.Default.Lyrics, null, modifier = Modifier.size(16.dp)) },
                                label = { Text("Текст") },
                                shape = RoundedCornerShape(20.dp)
                            )
                        }

                        Spacer(Modifier.height(6.dp))

                        Crossfade(
                            targetState = showLyricsPane,
                            animationSpec = tween(250),
                            label = "landRightPane",
                            modifier = Modifier.weight(1f).fillMaxWidth()
                        ) { isLyrics ->
                            if (!isLyrics) {
                                LazyColumn(
                                    modifier = Modifier.fillMaxSize(),
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    itemsIndexed(queue) { idx, tr ->
                                        val isActive = tr.id == currentTrack?.id
                                        Surface(
                                            shape = RoundedCornerShape(14.dp),
                                            color = if (isActive) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent,
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clickable { onSelectQueueIndex(idx) }
                                        ) {
                                            Row(
                                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                AsyncImage(
                                                    model = tr.coverUrl,
                                                    contentDescription = null,
                                                    contentScale = ContentScale.Crop,
                                                    modifier = Modifier
                                                        .size(40.dp)
                                                        .clip(RoundedCornerShape(10.dp))
                                                )
                                                Spacer(Modifier.width(10.dp))
                                                Column(Modifier.weight(1f)) {
                                                    Text(
                                                        if (tr.isSpoofed) "${tr.title} ✎" else tr.title,
                                                        style = MaterialTheme.typography.titleSmall,
                                                        fontWeight = if (isActive) FontWeight.Bold else FontWeight.Medium,
                                                        color = onSurface,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
                                                    Text(
                                                        tr.artist,
                                                        style = MaterialTheme.typography.bodySmall,
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
                                                }
                                                IconButton(onClick = { onMore(tr) }, modifier = Modifier.size(32.dp)) {
                                                    Icon(Icons.Default.MoreVert, contentDescription = null, tint = onSurface, modifier = Modifier.size(18.dp))
                                                }
                                            }
                                        }
                                    }
                                }
                            } else {
                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .clip(RoundedCornerShape(18.dp))
                                ) {
                                    when {
                                        loadingLyrics -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                            CircularProgressIndicator(strokeWidth = 3.dp)
                                        }
                                        lyricsLines.isEmpty() -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                            Text("Текст для этого трека не найден", color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        }
                                        else -> {
                                            LazyColumn(
                                                state = lyricsListState,
                                                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 105.dp),
                                                verticalArrangement = Arrangement.spacedBy(14.dp),
                                                modifier = Modifier.fillMaxSize()
                                            ) {
                                                itemsIndexed(lyricsLines) { idx, line ->
                                                    val isCurrent = idx == activeLyricIdx
                                                    val dist = if (activeLyricIdx < 0) 0 else kotlin.math.abs(idx - activeLyricIdx)
                                                    val targetAlpha = when {
                                                        activeLyricIdx < 0 -> 0.85f
                                                        isCurrent -> 1f
                                                        dist == 1 -> 0.50f
                                                        else -> 0.22f
                                                    }
                                                    val targetScale = when {
                                                        isCurrent -> 1.06f
                                                        dist == 1 -> 0.96f
                                                        else -> 0.92f
                                                    }
                                                    val lineScale by animateFloatAsState(targetValue = targetScale, animationSpec = tween(520), label = "landLyrScale")
                                                    val lineAlpha by animateFloatAsState(targetValue = targetAlpha, animationSpec = tween(520), label = "landLyrAlpha")
                                                    val lineColor by animateColorAsState(
                                                        targetValue = if (isCurrent) onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                                                        animationSpec = tween(520),
                                                        label = "landLyrColor"
                                                    )
                                                    val rowBg by animateColorAsState(
                                                        targetValue = if (isCurrent) primary.copy(alpha = 0.18f) else Color.Transparent,
                                                        animationSpec = tween(520),
                                                        label = "landLyrBg"
                                                    )
                                                    Box(
                                                        contentAlignment = Alignment.Center,
                                                        modifier = Modifier
                                                            .fillMaxWidth()
                                                            .clip(RoundedCornerShape(16.dp))
                                                            .background(rowBg)
                                                            .clickable(enabled = line.timeMs >= 0L) {
                                                                if (line.timeMs >= 0L) onSeekTo(line.timeMs)
                                                            }
                                                            .padding(horizontal = 14.dp, vertical = 10.dp)
                                                            .graphicsLayer {
                                                                scaleX = lineScale
                                                                scaleY = lineScale
                                                                alpha = lineAlpha
                                                            }
                                                    ) {
                                                        Text(
                                                            text = line.text,
                                                            style = MaterialTheme.typography.titleLarge,
                                                            fontWeight = FontWeight.SemiBold,
                                                            color = lineColor,
                                                            textAlign = TextAlign.Center,
                                                            modifier = Modifier.fillMaxWidth()
                                                        )
                                                    }
                                                }
                                            }
                                            // Soft rounded top & bottom fade masks
                                            Box(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .height(34.dp)
                                                    .align(Alignment.TopCenter)
                                                    .background(Brush.verticalGradient(listOf(panelBg.copy(alpha = 0.85f), Color.Transparent)))
                                            )
                                            Box(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .height(34.dp)
                                                    .align(Alignment.BottomCenter)
                                                    .background(Brush.verticalGradient(listOf(Color.Transparent, panelBg.copy(alpha = 0.85f))))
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
    }
}

private fun formatLandTime(ms: Long): String {
    val totalSec = (ms / 1000).coerceAtLeast(0L)
    return "%d:%02d".format(totalSec / 60, totalSec % 60)
}
