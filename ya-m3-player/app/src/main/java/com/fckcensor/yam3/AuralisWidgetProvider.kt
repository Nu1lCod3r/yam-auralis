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

class AuralisWidgetProvider : AppWidgetProvider() {

    companion object {
        const val ACTION_PLAY_PAUSE = "com.fckcensor.yam3.WIDGET_PLAY_PAUSE"
        const val ACTION_NEXT = "com.fckcensor.yam3.WIDGET_NEXT"
        const val ACTION_PREV = "com.fckcensor.yam3.WIDGET_PREV"

        private enum class WidgetSize { W4X1, W4X2, W2X2 }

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

        private fun formatMs(ms: Long): String {
            val sec = (ms / 1000L).coerceAtLeast(0L)
            return "%d:%02d".format(sec / 60, sec % 60)
        }

        private fun roundBitmap(src: Bitmap, radiusPx: Float): Bitmap {
            val size = minOf(src.width, src.height)
            val out = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(out)
            val path = Path().apply {
                addRoundRect(RectF(0f, 0f, size.toFloat(), size.toFloat()), radiusPx, radiusPx, Path.Direction.CW)
            }
            canvas.clipPath(path)
            val dx = (src.width - size) / 2
            val dy = (src.height - size) / 2
            canvas.drawBitmap(src, Rect(dx, dy, dx + size, dy + size), Rect(0, 0, size, size), Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG))
            return out
        }

        private fun buildAuroraBackdrop(accent: Int): Bitmap {
            val w = 480
            val h = 180
            val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bmp)
            val path = Path().apply { addRoundRect(RectF(0f, 0f, w.toFloat(), h.toFloat()), 56f, 56f, Path.Direction.CW) }
            canvas.clipPath(path)

            val r = Color.red(accent)
            val g = Color.green(accent)
            val b = Color.blue(accent)
            val darkStart = Color.argb(245, (r * 0.34f).toInt(), (g * 0.34f).toInt(), (b * 0.34f).toInt())
            val darkEnd = Color.argb(245, 16, 15, 23)
            val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = LinearGradient(0f, 0f, w.toFloat(), h.toFloat(), darkStart, darkEnd, Shader.TileMode.CLAMP)
            }
            canvas.drawRect(0f, 0f, w.toFloat(), h.toFloat(), bgPaint)

            val orbPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = RadialGradient(
                    w * 0.22f, h * 0.5f, 200f,
                    intArrayOf(Color.argb(115, r, g, b), Color.TRANSPARENT),
                    null,
                    Shader.TileMode.CLAMP
                )
            }
            canvas.drawCircle(w * 0.22f, h * 0.5f, 200f, orbPaint)
            return bmp
        }

        private fun build2x2Scrim(): Bitmap {
            val w = 260
            val h = 260
            val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bmp)
            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = LinearGradient(
                    0f, 0f, 0f, h.toFloat(),
                    intArrayOf(Color.TRANSPARENT, Color.argb(60, 0, 0, 0), Color.argb(225, 12, 11, 18)),
                    floatArrayOf(0f, 0.45f, 1f),
                    Shader.TileMode.CLAMP
                )
            }
            canvas.drawRect(0f, 0f, w.toFloat(), h.toFloat(), paint)
            return bmp
        }

        private fun buildViewsForSize(context: Context, size: WidgetSize): RemoteViews {
            val player = PlayerController.getInstance(context)
            val track = player.currentTrack.value
            val isPlaying = player.isPlaying.value
            val posMs = player.positionMs.value
            val durMs = player.durationMs.value

            val layoutId = when (size) {
                WidgetSize.W2X2 -> R.layout.widget_auralis_2x2
                WidgetSize.W4X2 -> R.layout.widget_auralis_4x2
                WidgetSize.W4X1 -> R.layout.widget_auralis
            }

            return RemoteViews(context.packageName, layoutId).apply {
                setTextViewText(R.id.widget_title, track?.title ?: "Моя волна")
                setTextViewText(R.id.widget_artist, track?.artist ?: "Нажми, чтобы слушать")
                setImageViewResource(
                    R.id.widget_play_pause,
                    if (isPlaying) R.drawable.ic_widget_pause else R.drawable.ic_widget_play
                )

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
                if (size != WidgetSize.W2X2) {
                    setOnClickPendingIntent(R.id.widget_prev, actionPi(ACTION_PREV, 1))
                    setOnClickPendingIntent(R.id.widget_next, actionPi(ACTION_NEXT, 3))
                }
                if (size == WidgetSize.W4X2) {
                    val prog = if (durMs > 0L) ((posMs * 1000L) / durMs).toInt().coerceIn(0, 1000) else 0
                    setProgressBar(R.id.widget_progress, 1000, prog, false)
                    setTextViewText(R.id.widget_pos, formatMs(posMs))
                    setTextViewText(R.id.widget_dur, formatMs(durMs))
                }
                if (size == WidgetSize.W2X2) {
                    setImageViewBitmap(R.id.widget_backdrop, build2x2Scrim())
                }
            }
        }

        fun updateProgressOnly(context: Context) {
            val mgr = AppWidgetManager.getInstance(context)
            val ids = mgr.getAppWidgetIds(ComponentName(context, AuralisWidgetProvider::class.java))
            if (ids.isEmpty()) return
            val player = PlayerController.getInstance(context)
            val posMs = player.positionMs.value
            val durMs = player.durationMs.value
            val prog = if (durMs > 0L) ((posMs * 1000L) / durMs).toInt().coerceIn(0, 1000) else 0
            ids.forEach { id ->
                if (resolveSize(mgr, id) == WidgetSize.W4X2) {
                    val partial = RemoteViews(context.packageName, R.layout.widget_auralis_4x2).apply {
                        setProgressBar(R.id.widget_progress, 1000, prog, false)
                        setTextViewText(R.id.widget_pos, formatMs(posMs))
                        setTextViewText(R.id.widget_dur, formatMs(durMs))
                    }
                    mgr.partiallyUpdateAppWidget(id, partial)
                }
            }
        }

        fun updateAll(context: Context) {
            val mgr = AppWidgetManager.getInstance(context)
            val ids = mgr.getAppWidgetIds(ComponentName(context, AuralisWidgetProvider::class.java))
            if (ids.isEmpty()) return
            val player = PlayerController.getInstance(context)
            val coverUrl = player.currentTrack.value?.coverUrl

            val sizeById = ids.associateWith { resolveSize(mgr, it) }
            sizeById.forEach { (id, sz) ->
                mgr.updateAppWidget(id, buildViewsForSize(context, sz))
            }

            if (!coverUrl.isNullOrBlank()) {
                CoroutineScope(Dispatchers.IO).launch {
                    runCatching {
                        val loader = context.imageLoader
                        val req = ImageRequest.Builder(context).data(coverUrl).size(320).allowHardware(false).build()
                        val bmp = ((loader.execute(req) as? SuccessResult)?.drawable as? BitmapDrawable)?.bitmap ?: return@runCatching
                        val roundedSmall = roundBitmap(bmp, 52f)
                        val roundedLarge = roundBitmap(bmp, 56f)
                        val seedColor = extractCoverSeedColor(context, coverUrl)
                        val auroraBmp = seedColor?.let {
                            val accentInt = Color.rgb((it.red * 255).toInt(), (it.green * 255).toInt(), (it.blue * 255).toInt())
                            buildAuroraBackdrop(accentInt)
                        }

                        sizeById.forEach { (id, sz) ->
                            val views = buildViewsForSize(context, sz)
                            if (sz == WidgetSize.W2X2) {
                                views.setImageViewBitmap(R.id.widget_cover, roundedLarge)
                            } else {
                                views.setImageViewBitmap(R.id.widget_cover, roundedSmall)
                                if (auroraBmp != null) views.setImageViewBitmap(R.id.widget_backdrop, auroraBmp)
                            }
                            mgr.updateAppWidget(id, views)
                        }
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
        }
    }
}
