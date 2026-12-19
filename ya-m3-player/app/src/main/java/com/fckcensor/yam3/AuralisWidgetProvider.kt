package com.fckcensor.yam3

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.*
import android.graphics.drawable.BitmapDrawable
import android.os.Bundle
import android.widget.RemoteViews
import coil.imageLoader
import coil.request.ImageRequest
import coil.request.SuccessResult
import com.fckcensor.yam3.ui.PlayerController
import com.fckcensor.yam3.ui.extractCoverSeedColor
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

open class AuralisWidgetProvider : AppWidgetProvider() {

    companion object {
        const val ACTION_PLAY_PAUSE = "com.fckcensor.yam3.WIDGET_PLAY_PAUSE"
        const val ACTION_NEXT = "com.fckcensor.yam3.WIDGET_NEXT"
        const val ACTION_PREV = "com.fckcensor.yam3.WIDGET_PREV"
        const val ACTION_TOGGLE_LIKE = "com.fckcensor.yam3.WIDGET_TOGGLE_LIKE"

        private enum class WidgetSize { W4X1, W4X2, W2X2 }

        private data class ExpressivePalette(
            val cardBg: Int,
            val mainBtn: Int,
            val onMainBtn: Int,
            val sideBtn: Int,
            val textMain: Int,
            val textSoft: Int
        )

        @Volatile
        private var lastPalette: ExpressivePalette = deriveExpressivePalette(Color.rgb(122, 92, 224))

        @Volatile
        private var lastCoverUrl: String? = null

        @Volatile
        private var lastCoverBmp: Bitmap? = null

        private fun deriveExpressivePalette(seedColor: Int): ExpressivePalette {
            val hsv = FloatArray(3)
            Color.colorToHSV(seedColor, hsv)
            val h = hsv[0]
            val s = hsv[1].coerceIn(0.28f, 0.82f)
            val cardBg = Color.HSVToColor(floatArrayOf(h, (s * 0.24f).coerceIn(0.10f, 0.26f), 0.96f))
            val sideBtn = Color.HSVToColor(floatArrayOf(h, (s * 0.42f).coerceIn(0.18f, 0.42f), 0.87f))
            val mainBtn = Color.HSVToColor(floatArrayOf(h, (s * 0.85f).coerceIn(0.48f, 0.88f), 0.46f))
            val textMain = Color.HSVToColor(floatArrayOf(h, (s * 0.65f).coerceIn(0.25f, 0.60f), 0.16f))
            val textSoft = Color.argb(175, Color.red(textMain), Color.green(textMain), Color.blue(textMain))
            return ExpressivePalette(cardBg, mainBtn, Color.WHITE, sideBtn, textMain, textSoft)
        }

        private fun resolveSize(mgr: AppWidgetManager, widgetId: Int): WidgetSize {
            val opts = mgr.getAppWidgetOptions(widgetId)
            val minW = opts.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 250)
            val minH = opts.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 70)
            return when {
                minW < 210 && minH >= 110 -> WidgetSize.W2X2
                minH >= 110 -> WidgetSize.W4X2
                else -> WidgetSize.W4X1
            }
        }

        private fun buildExpressiveBackdrop(cover: Bitmap?, cardBg: Int): Bitmap {
            val w = 720
            val h = 340
            val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(out)
            val cardPath = Path().apply { addRoundRect(RectF(0f, 0f, w.toFloat(), h.toFloat()), 56f, 56f, Path.Direction.CW) }
            canvas.clipPath(cardPath)
            canvas.drawColor(cardBg)

            if (cover != null) {
                val artLeft = (w * 0.28f).toInt()
                val artBottom = (h * 0.66f).toInt()
                val artW = w - artLeft
                val artH = artBottom
                val artLayer = Bitmap.createBitmap(artW, artH, Bitmap.Config.ARGB_8888)
                val artCanvas = Canvas(artLayer)
                val srcRatio = cover.width.toFloat() / cover.height.toFloat()
                val dstRatio = artW.toFloat() / artH.toFloat()
                val srcRect = if (srcRatio > dstRatio) {
                    val cropW = (cover.height * dstRatio).toInt()
                    val left = (cover.width - cropW) / 2
                    Rect(left, 0, left + cropW, cover.height)
                } else {
                    val cropH = (cover.width / dstRatio).toInt()
                    val top = (cover.height - cropH) / 2
                    Rect(0, top, cover.width, top + cropH)
                }
                artCanvas.drawBitmap(cover, srcRect, Rect(0, 0, artW, artH), Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG))

                val hFade = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN)
                    shader = LinearGradient(
                        0f, 0f, artW.toFloat(), 0f,
                        intArrayOf(Color.TRANSPARENT, Color.argb(140, 0, 0, 0), Color.BLACK),
                        floatArrayOf(0.0f, 0.36f, 0.78f),
                        Shader.TileMode.CLAMP
                    )
                }
                artCanvas.drawRect(0f, 0f, artW.toFloat(), artH.toFloat(), hFade)

                val vFade = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN)
                    shader = LinearGradient(
                        0f, 0f, 0f, artH.toFloat(),
                        intArrayOf(Color.BLACK, Color.argb(180, 0, 0, 0), Color.TRANSPARENT),
                        floatArrayOf(0.0f, 0.62f, 1.0f),
                        Shader.TileMode.CLAMP
                    )
                }
                artCanvas.drawRect(0f, 0f, artW.toFloat(), artH.toFloat(), vFade)
                canvas.drawBitmap(artLayer, artLeft.toFloat(), 0f, null)
                artLayer.recycle()
            }
            return out
        }

        private fun buildExpressiveBackdrop4x1(cover: Bitmap?, cardBg: Int): Bitmap {
            val w = 720
            val h = 176
            val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(out)
            val cardPath = Path().apply { addRoundRect(RectF(0f, 0f, w.toFloat(), h.toFloat()), 52f, 52f, Path.Direction.CW) }
            canvas.clipPath(cardPath)
            canvas.drawColor(cardBg)

            if (cover != null) {
                val artLeft = (w * 0.25f).toInt()
                val artW = w - artLeft
                val artLayer = Bitmap.createBitmap(artW, h, Bitmap.Config.ARGB_8888)
                val artCanvas = Canvas(artLayer)
                val srcRatio = cover.width.toFloat() / cover.height.toFloat()
                val dstRatio = artW.toFloat() / h.toFloat()
                val srcRect = if (srcRatio > dstRatio) {
                    val cropW = (cover.height * dstRatio).toInt()
                    val left = (cover.width - cropW) / 2
                    Rect(left, 0, left + cropW, cover.height)
                } else {
                    val cropH = (cover.width / dstRatio).toInt()
                    val top = (cover.height - cropH) / 2
                    Rect(0, top, cover.width, top + cropH)
                }
                artCanvas.drawBitmap(cover, srcRect, Rect(0, 0, artW, h), Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG))

                val hFade = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN)
                    shader = LinearGradient(
                        0f, 0f, artW.toFloat(), 0f,
                        intArrayOf(Color.TRANSPARENT, Color.argb(120, 0, 0, 0), Color.argb(215, 0, 0, 0)),
                        floatArrayOf(0.0f, 0.45f, 0.90f),
                        Shader.TileMode.CLAMP
                    )
                }
                artCanvas.drawRect(0f, 0f, artW.toFloat(), h.toFloat(), hFade)
                canvas.drawBitmap(artLayer, artLeft.toFloat(), 0f, null)
                artLayer.recycle()
            }
            return out
        }

        private fun buildExpressiveBackdrop2x2(cover: Bitmap?, cardBg: Int): Bitmap {
            val w = 360
            val h = 360
            val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(out)
            val cardPath = Path().apply { addRoundRect(RectF(0f, 0f, w.toFloat(), h.toFloat()), 56f, 56f, Path.Direction.CW) }
            canvas.clipPath(cardPath)
            canvas.drawColor(cardBg)

            if (cover != null) {
                val artH = (h * 0.68f).toInt()
                val artLayer = Bitmap.createBitmap(w, artH, Bitmap.Config.ARGB_8888)
                val artCanvas = Canvas(artLayer)
                val srcRatio = cover.width.toFloat() / cover.height.toFloat()
                val dstRatio = w.toFloat() / artH.toFloat()
                val srcRect = if (srcRatio > dstRatio) {
                    val cropW = (cover.height * dstRatio).toInt()
                    val left = (cover.width - cropW) / 2
                    Rect(left, 0, left + cropW, cover.height)
                } else {
                    val cropH = (cover.width / dstRatio).toInt()
                    val top = (cover.height - cropH) / 2
                    Rect(0, top, cover.width, top + cropH)
                }
                artCanvas.drawBitmap(cover, srcRect, Rect(0, 0, w, artH), Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG))

                val vFade = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN)
                    shader = LinearGradient(
                        0f, 0f, 0f, artH.toFloat(),
                        intArrayOf(Color.BLACK, Color.argb(190, 0, 0, 0), Color.TRANSPARENT),
                        floatArrayOf(0.0f, 0.56f, 1.0f),
                        Shader.TileMode.CLAMP
                    )
                }
                artCanvas.drawRect(0f, 0f, w.toFloat(), artH.toFloat(), vFade)
                canvas.drawBitmap(artLayer, 0f, 0f, null)
                artLayer.recycle()
            }
            return out
        }

        private fun buildSquigglyBitmap(
            progress: Float,
            isPlaying: Boolean,
            activeColor: Int,
            inactiveColor: Int
        ): Bitmap {
            val w = 640
            val h = 36
            val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bmp)
            val cy = h / 2f
            val pad = 8f
            val usableW = w - pad * 2f
            val thumbX = pad + usableW * progress.coerceIn(0f, 1f)

            val inactivePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = inactiveColor
                strokeWidth = 6f
                strokeCap = Paint.Cap.ROUND
                style = Paint.Style.STROKE
            }
            if (thumbX + 10f < w - pad) {
                canvas.drawLine(thumbX + 10f, cy, w - pad, cy, inactivePaint)
            }

            val activePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = activeColor
                strokeWidth = 6.5f
                strokeCap = Paint.Cap.ROUND
                strokeJoin = Paint.Join.ROUND
                style = Paint.Style.STROKE
            }
            val activeEnd = (thumbX - 8f).coerceAtLeast(pad)
            if (isPlaying && activeEnd > pad + 4f) {
                // Static-phase squiggly wave: smooth progression with zero IPC jitter
                val path = Path()
                val amp = 7.5f
                val wavelength = 46f
                var x = pad
                var first = true
                while (x <= activeEnd) {
                    val y = cy + (kotlin.math.sin((x / wavelength) * 2.0 * Math.PI) * amp).toFloat()
                    if (first) {
                        path.moveTo(x, y)
                        first = false
                    } else {
                        path.lineTo(x, y)
                    }
                    x += 3f
                }
                canvas.drawPath(path, activePaint)
            } else if (activeEnd > pad) {
                canvas.drawLine(pad, cy, activeEnd, cy, activePaint)
            }

            val thumbPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = activeColor
                style = Paint.Style.FILL
            }
            canvas.drawRoundRect(RectF(thumbX - 4f, 4f, thumbX + 4f, h - 4f), 4f, 4f, thumbPaint)
            return bmp
        }

        private fun buildViewsForSize(
            context: Context,
            size: WidgetSize,
            palette: ExpressivePalette = lastPalette,
            coverBmp: Bitmap? = null
        ): RemoteViews {
            val player = PlayerController.getInstance(context)
            val track = player.currentTrack.value
            val isPlaying = player.isPlaying.value
            val posMs = player.positionMs.value
            val durMs = player.durationMs.value
            val progress = if (durMs > 0L) (posMs.toFloat() / durMs.toFloat()).coerceIn(0f, 1f) else 0f
            val lineInactive = Color.argb(85, Color.red(palette.mainBtn), Color.green(palette.mainBtn), Color.blue(palette.mainBtn))

            val layoutId = when (size) {
                WidgetSize.W2X2 -> R.layout.widget_auralis_2x2
                WidgetSize.W4X2 -> R.layout.widget_auralis_4x2
                WidgetSize.W4X1 -> R.layout.widget_auralis
            }

            return RemoteViews(context.packageName, layoutId).apply {
                setTextViewText(R.id.widget_title, track?.title ?: "Моя волна")
                setTextViewText(R.id.widget_artist, track?.artist ?: "Нажми, чтобы слушать")
                setTextColor(R.id.widget_title, palette.textMain)
                setTextColor(R.id.widget_artist, palette.textSoft)

                val openIntent = Intent(context, MainActivity::class.java).apply {
                    flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
                }
                setOnClickPendingIntent(
                    R.id.widget_root,
                    PendingIntent.getActivity(context, 0, openIntent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
                )

                fun actionPi(action: String, reqCode: Int): PendingIntent {
                    val i = Intent(context, AuralisWidgetProvider::class.java).apply { this.action = action }
                    return PendingIntent.getBroadcast(context, reqCode, i, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
                }
                setOnClickPendingIntent(R.id.widget_play_pause, actionPi(ACTION_PLAY_PAUSE, 2))
                setImageViewResource(
                    R.id.widget_play_pause,
                    if (isPlaying) R.drawable.ic_widget_pause else R.drawable.ic_widget_play
                )
                setInt(
                    R.id.widget_play_pause,
                    "setBackgroundResource",
                    if (isPlaying) R.drawable.widget_pill_playing else R.drawable.widget_pill_round
                )
                setInt(R.id.widget_play_pause, "setColorFilter", palette.onMainBtn)
                if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S) {
                    setColorStateList(
                        R.id.widget_play_pause,
                        "setBackgroundTintList",
                        android.content.res.ColorStateList.valueOf(palette.mainBtn)
                    )
                }

                val progInt = (progress * 1000f).toInt().coerceIn(0, 1000)
                when (size) {
                    WidgetSize.W4X2 -> {
                        setOnClickPendingIntent(R.id.widget_prev, actionPi(ACTION_PREV, 1))
                        setOnClickPendingIntent(R.id.widget_next, actionPi(ACTION_NEXT, 3))
                        setOnClickPendingIntent(R.id.widget_like, actionPi(ACTION_TOGGLE_LIKE, 4))
                        setImageViewBitmap(R.id.widget_backdrop, buildExpressiveBackdrop(coverBmp, palette.cardBg))
                        val isLiked = track != null && com.fckcensor.yam3.data.YandexMusicApi.getLocalLikedTracks()
                            .any { it.id.substringBefore(':') == track.id.substringBefore(':') }
                        setImageViewResource(
                            R.id.widget_like,
                            if (isLiked) R.drawable.ic_media_like_filled else R.drawable.ic_media_like_outline
                        )
                        setInt(R.id.widget_prev, "setColorFilter", palette.textMain)
                        setInt(R.id.widget_next, "setColorFilter", palette.textMain)
                        setInt(R.id.widget_like, "setColorFilter", if (isLiked) palette.mainBtn else palette.textMain)
                        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S) {
                            val sideTint = android.content.res.ColorStateList.valueOf(palette.sideBtn)
                            setColorStateList(R.id.widget_prev, "setBackgroundTintList", sideTint)
                            setColorStateList(R.id.widget_next, "setBackgroundTintList", sideTint)
                            setColorStateList(R.id.widget_like, "setBackgroundTintList", sideTint)
                        }
                    }
                    WidgetSize.W4X1 -> {
                        setOnClickPendingIntent(R.id.widget_prev, actionPi(ACTION_PREV, 1))
                        setOnClickPendingIntent(R.id.widget_next, actionPi(ACTION_NEXT, 3))
                        setImageViewBitmap(R.id.widget_backdrop, buildExpressiveBackdrop4x1(coverBmp, palette.cardBg))
                        setInt(R.id.widget_prev, "setColorFilter", palette.textMain)
                        setInt(R.id.widget_next, "setColorFilter", palette.textMain)
                        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S) {
                            val sideTint = android.content.res.ColorStateList.valueOf(palette.sideBtn)
                            setColorStateList(R.id.widget_prev, "setBackgroundTintList", sideTint)
                            setColorStateList(R.id.widget_next, "setBackgroundTintList", sideTint)
                        }
                    }
                    WidgetSize.W2X2 -> {
                        setOnClickPendingIntent(R.id.widget_prev, actionPi(ACTION_PREV, 1))
                        setOnClickPendingIntent(R.id.widget_next, actionPi(ACTION_NEXT, 3))
                        setImageViewBitmap(R.id.widget_backdrop, buildExpressiveBackdrop2x2(coverBmp, palette.cardBg))
                        setInt(R.id.widget_prev, "setColorFilter", palette.textMain)
                        setInt(R.id.widget_next, "setColorFilter", palette.textMain)
                        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S) {
                            val sideTint = android.content.res.ColorStateList.valueOf(palette.sideBtn)
                            setColorStateList(R.id.widget_prev, "setBackgroundTintList", sideTint)
                            setColorStateList(R.id.widget_next, "setBackgroundTintList", sideTint)
                        }
                    }
                }
            }
        }

        fun updateProgressOnly(context: Context) {
            // No-op: widgets are clean, static and flicker-free (no per-second progress bar IPC)
        }

        fun updateAll(context: Context) {
            val mgr = AppWidgetManager.getInstance(context)
            val ids4x2 = mgr.getAppWidgetIds(ComponentName(context, AuralisWidgetProvider::class.java))
            val ids4x1 = mgr.getAppWidgetIds(ComponentName(context, AuralisWidget4x1Provider::class.java))
            val ids2x2 = mgr.getAppWidgetIds(ComponentName(context, AuralisWidget2x2Provider::class.java))
            if (ids4x2.isEmpty() && ids4x1.isEmpty() && ids2x2.isEmpty()) return

            val player = PlayerController.getInstance(context)
            val coverUrl = player.currentTrack.value?.coverUrl

            val sizeById = buildMap {
                ids4x2.forEach { put(it, WidgetSize.W4X2) }
                ids4x1.forEach { put(it, WidgetSize.W4X1) }
                ids2x2.forEach { put(it, WidgetSize.W2X2) }
            }
            val cachedCover = if (!coverUrl.isNullOrBlank() && coverUrl == lastCoverUrl) lastCoverBmp else null
            if (cachedCover != null || coverUrl.isNullOrBlank()) {
                sizeById.forEach { (id, sz) ->
                    mgr.updateAppWidget(id, buildViewsForSize(context, sz, lastPalette, cachedCover))
                }
                return
            }

            sizeById.forEach { (id, sz) ->
                mgr.updateAppWidget(id, buildViewsForSize(context, sz, lastPalette, lastCoverBmp))
            }

            CoroutineScope(Dispatchers.IO).launch {
                runCatching {
                    val loader = context.imageLoader
                    val req = ImageRequest.Builder(context).data(coverUrl).size(360).allowHardware(false).build()
                    val bmp = ((loader.execute(req) as? SuccessResult)?.drawable as? BitmapDrawable)?.bitmap ?: return@runCatching
                    val seedColor = extractCoverSeedColor(context, coverUrl)
                    val accentInt = seedColor?.let {
                        Color.rgb((it.red * 255).toInt(), (it.green * 255).toInt(), (it.blue * 255).toInt())
                    } ?: Color.rgb(122, 92, 224)
                    val palette = deriveExpressivePalette(accentInt)
                    lastPalette = palette
                    lastCoverUrl = coverUrl
                    lastCoverBmp = bmp

                    sizeById.forEach { (id, sz) ->
                        mgr.updateAppWidget(id, buildViewsForSize(context, sz, palette, bmp))
                    }
                }
            }
        }
    }

    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        updateAll(context)
    }

    override fun onAppWidgetOptionsChanged(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetId: Int,
        newOptions: Bundle
    ) {
        super.onAppWidgetOptionsChanged(context, appWidgetManager, appWidgetId, newOptions)
        updateAll(context)
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        when (intent.action) {
            ACTION_PLAY_PAUSE -> {
                PlayerController.getInstance(context).togglePlayPause()
                updateAll(context)
            }
            ACTION_NEXT -> {
                PlayerController.getInstance(context).next()
                updateAll(context)
            }
            ACTION_PREV -> {
                PlayerController.getInstance(context).prev()
                updateAll(context)
            }
            ACTION_TOGGLE_LIKE -> {
                val track = PlayerController.getInstance(context).currentTrack.value
                if (track != null) {
                    val wasLiked = com.fckcensor.yam3.data.YandexMusicApi.getLocalLikedTracks()
                        .any { it.id.substringBefore(':') == track.id.substringBefore(':') }
                    com.fckcensor.yam3.data.YandexMusicApi.setLocalLike(track, !wasLiked)
                    updateAll(context)
                    CoroutineScope(Dispatchers.IO).launch {
                        runCatching {
                            com.fckcensor.yam3.data.YandexMusicApi.toggleLikeTrack(track.id, !wasLiked)
                        }
                    }
                }
            }
        }
    }
}

class AuralisWidget4x1Provider : AuralisWidgetProvider()
class AuralisWidget2x2Provider : AuralisWidgetProvider()
