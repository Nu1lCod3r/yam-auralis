package com.fckcensor.yam3.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.drawable.BitmapDrawable
import android.os.Build
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import coil.imageLoader
import coil.request.ImageRequest
import coil.request.SuccessResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Extracts a vibrant dominant seed color from a track's cover URL using Coil (64x64 downsample).
 */
suspend fun extractCoverSeedColor(context: Context, coverUrl: String?): Color? = withContext(Dispatchers.IO) {
    if (coverUrl.isNullOrBlank()) return@withContext null
    runCatching {
        val loader = context.imageLoader
        val req = ImageRequest.Builder(context)
            .data(coverUrl)
            .size(64, 64)
            .allowHardware(false)
            .build()
        val result = loader.execute(req) as? SuccessResult ?: return@withContext null
        val bmp = (result.drawable as? BitmapDrawable)?.bitmap ?: return@withContext null
        val w = bmp.width
        val h = bmp.height
        val hsv = FloatArray(3)
        var bestScore = -1f
        var bestColor = 0
        var sumR = 0L
        var sumG = 0L
        var sumB = 0L
        var count = 0L
        val step = 2
        for (y in 0 until h step step) {
            for (x in 0 until w step step) {
                val px = bmp.getPixel(x, y)
                val r = (px shr 16) and 0xFF
                val g = (px shr 8) and 0xFF
                val b = px and 0xFF
                sumR += r; sumG += g; sumB += b; count++
                android.graphics.Color.RGBToHSV(r, g, b, hsv)
                val sat = hsv[1]
                val valB = hsv[2]
                // Prefer vivid mid-brightness colors
                if (valB in 0.20f..0.92f && sat > 0.25f) {
                    val score = sat * 1.4f + (1f - kotlin.math.abs(valB - 0.62f))
                    if (score > bestScore) {
                        bestScore = score
                        bestColor = px
                    }
                }
            }
        }
        if (bestScore > 0f) {
            Color(bestColor)
        } else if (count > 0) {
            Color((sumR / count).toInt(), (sumG / count).toInt(), (sumB / count).toInt())
        } else null
    }.getOrNull()
}

private fun colorFromHsv(hue: Float, sat: Float, value: Float): Color {
    val c = android.graphics.Color.HSVToColor(floatArrayOf(((hue % 360f) + 360f) % 360f, sat.coerceIn(0f, 1f), value.coerceIn(0f, 1f)))
    return Color(c)
}

private fun seedColorScheme(seed: Color, darkTheme: Boolean): ColorScheme {
    val hsv = FloatArray(3)
    android.graphics.Color.RGBToHSV(
        (seed.red * 255).toInt(),
        (seed.green * 255).toInt(),
        (seed.blue * 255).toInt(),
        hsv
    )
    val h = hsv[0]
    val s = hsv[1].coerceIn(0.35f, 0.85f)
    return if (darkTheme) {
        darkColorScheme(
            primary = colorFromHsv(h, (s * 0.65f).coerceAtMost(0.65f), 0.92f),
            onPrimary = colorFromHsv(h, s, 0.16f),
            primaryContainer = colorFromHsv(h, (s * 0.85f).coerceAtMost(0.75f), 0.30f),
            onPrimaryContainer = colorFromHsv(h, 0.25f, 0.96f),
            secondary = colorFromHsv(h + 28f, (s * 0.50f).coerceAtMost(0.50f), 0.84f),
            onSecondary = colorFromHsv(h + 28f, s, 0.16f),
            secondaryContainer = colorFromHsv(h + 28f, (s * 0.55f).coerceAtMost(0.55f), 0.26f),
            onSecondaryContainer = colorFromHsv(h + 28f, 0.22f, 0.94f),
            tertiary = colorFromHsv(h - 36f, (s * 0.65f).coerceAtMost(0.65f), 0.88f),
            onTertiary = colorFromHsv(h - 36f, s, 0.16f),
            tertiaryContainer = colorFromHsv(h - 36f, (s * 0.75f).coerceAtMost(0.70f), 0.28f),
            onTertiaryContainer = colorFromHsv(h - 36f, 0.22f, 0.95f),
            background = colorFromHsv(h, 0.14f, 0.08f),
            surface = colorFromHsv(h, 0.14f, 0.09f),
            surfaceContainerLow = colorFromHsv(h, 0.16f, 0.12f),
            surfaceContainerHigh = colorFromHsv(h, 0.18f, 0.16f),
            surfaceContainerHighest = colorFromHsv(h, 0.20f, 0.20f)
        )
    } else {
        lightColorScheme(
            primary = colorFromHsv(h, s, 0.52f),
            onPrimary = Color.White,
            primaryContainer = colorFromHsv(h, 0.28f, 0.94f),
            onPrimaryContainer = colorFromHsv(h, s, 0.20f),
            secondary = colorFromHsv(h + 28f, (s * 0.6f), 0.48f),
            secondaryContainer = colorFromHsv(h + 28f, 0.24f, 0.92f),
            tertiary = colorFromHsv(h - 36f, (s * 0.7f), 0.50f),
            tertiaryContainer = colorFromHsv(h - 36f, 0.26f, 0.93f)
        )
    }
}

private val AuralisBrandSeed = Color(0xFF7C4DFF)

/**
 * colorSource:
 *   0 = Material You (wallpaper dynamic colors)
 *   1 = Cover Art (dynamic colors extracted from current track cover)
 *   2 = Auralis (signature violet-aurora palette)
 */
@Composable
fun YaM3Theme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    colorSource: Int = 0,
    coverSeed: Color? = null,
    content: @Composable () -> Unit
) {
    val context = LocalContext.current
    val rawScheme = when (colorSource) {
        0 -> {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
            } else {
                seedColorScheme(AuralisBrandSeed, darkTheme)
            }
        }
        1 -> seedColorScheme(coverSeed ?: AuralisBrandSeed, darkTheme)
        else -> seedColorScheme(AuralisBrandSeed, darkTheme)
    }
    val targetScheme = if (darkTheme && UiCustomization.amoledDark) {
        rawScheme.copy(
            background = Color.Black,
            surface = Color.Black,
            surfaceContainerLowest = Color.Black,
            surfaceContainerLow = Color(0xFF0A0A0C),
            surfaceContainer = Color(0xFF101014),
            surfaceContainerHigh = Color(0xFF16161C),
            surfaceContainerHighest = Color(0xFF1E1E26)
        )
    } else {
        rawScheme
    }

    val animSpec = tween<Color>(durationMillis = 650)
    val animatedScheme = targetScheme.copy(
        primary = animateColorAsState(targetScheme.primary, animSpec, label = "cPrimary").value,
        onPrimary = animateColorAsState(targetScheme.onPrimary, animSpec, label = "cOnPrimary").value,
        primaryContainer = animateColorAsState(targetScheme.primaryContainer, animSpec, label = "cPrimaryCont").value,
        onPrimaryContainer = animateColorAsState(targetScheme.onPrimaryContainer, animSpec, label = "cOnPrimaryCont").value,
        secondary = animateColorAsState(targetScheme.secondary, animSpec, label = "cSecondary").value,
        secondaryContainer = animateColorAsState(targetScheme.secondaryContainer, animSpec, label = "cSecondaryCont").value,
        tertiary = animateColorAsState(targetScheme.tertiary, animSpec, label = "cTertiary").value,
        tertiaryContainer = animateColorAsState(targetScheme.tertiaryContainer, animSpec, label = "cTertiaryCont").value,
        background = animateColorAsState(targetScheme.background, animSpec, label = "cBg").value,
        surface = animateColorAsState(targetScheme.surface, animSpec, label = "cSurface").value,
        surfaceContainerLow = animateColorAsState(targetScheme.surfaceContainerLow, animSpec, label = "cSurfLow").value,
        surfaceContainerHigh = animateColorAsState(targetScheme.surfaceContainerHigh, animSpec, label = "cSurfHigh").value,
        surfaceContainerHighest = animateColorAsState(targetScheme.surfaceContainerHighest, animSpec, label = "cSurfHighest").value
    )

    MaterialTheme(
        colorScheme = animatedScheme,
        content = content
    )
}
