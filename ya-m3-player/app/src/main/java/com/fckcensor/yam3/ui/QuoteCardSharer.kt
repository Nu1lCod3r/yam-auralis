package com.fckcensor.yam3.ui

import android.content.Context
import android.content.Intent
import android.graphics.*
import android.graphics.drawable.BitmapDrawable
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import androidx.core.content.FileProvider
import coil.imageLoader
import coil.request.ImageRequest
import coil.request.SuccessResult
import com.fckcensor.yam3.data.TrackItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

object QuoteCardSharer {
    suspend fun shareQuoteCard(
        context: Context,
        track: TrackItem,
        quoteLines: List<String>,
        accentColorInt: Int
    ) = withContext(Dispatchers.IO) {
        val w = 1080
        val h = 1350
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)

        // Background vertical Monet gradient
        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG)
        val darkAccent = Color.argb(
            255,
            (Color.red(accentColorInt) * 0.32f).toInt(),
            (Color.green(accentColorInt) * 0.32f).toInt(),
            (Color.blue(accentColorInt) * 0.32f).toInt()
        )
        bgPaint.shader = LinearGradient(
            0f, 0f, w.toFloat(), h.toFloat(),
            intArrayOf(darkAccent, Color.parseColor("#111018"), Color.parseColor("#0A090F")),
            floatArrayOf(0f, 0.58f, 1f),
            Shader.TileMode.CLAMP
        )
        canvas.drawRect(0f, 0f, w.toFloat(), h.toFloat(), bgPaint)

        // Soft glowing aura orb
        val orbPaint = Paint(Paint.ANTI_ALIAS_FLAG)
        orbPaint.shader = RadialGradient(
            w * 0.8f, h * 0.2f, 520f,
            intArrayOf(Color.argb(120, Color.red(accentColorInt), Color.green(accentColorInt), Color.blue(accentColorInt)), Color.TRANSPARENT),
            null,
            Shader.TileMode.CLAMP
        )
        canvas.drawCircle(w * 0.8f, h * 0.2f, 520f, orbPaint)

        // Cover art thumbnail
        val coverBmp: Bitmap? = track.coverUrl?.let { url ->
            runCatching {
                val loader = context.imageLoader
                val req = ImageRequest.Builder(context).data(url).size(240).allowHardware(false).build()
                ((loader.execute(req) as? SuccessResult)?.drawable as? BitmapDrawable)?.bitmap
            }.getOrNull()
        }

        val pad = 96f
        val coverSize = 156f
        val topY = 120f
        if (coverBmp != null) {
            val rect = RectF(pad, topY, pad + coverSize, topY + coverSize)
            val path = Path().apply { addRoundRect(rect, 34f, 34f, Path.Direction.CW) }
            canvas.save()
            canvas.clipPath(path)
            canvas.drawBitmap(coverBmp, null, rect, Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG))
            canvas.restore()
        }

        // Title & Artist
        val titlePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 46f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val artistPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(200, 255, 255, 255)
            textSize = 34f
        }
        val textX = pad + coverSize + 36f
        val maxHeaderW = (w - textX - pad).toInt().coerceAtLeast(200)
        val titleLayout = StaticLayout.Builder.obtain(track.title, 0, track.title.length, titlePaint, maxHeaderW)
            .setMaxLines(2).build()
        canvas.save()
        canvas.translate(textX, topY + 22f)
        titleLayout.draw(canvas)
        canvas.restore()

        val artistLayout = StaticLayout.Builder.obtain(track.artist, 0, track.artist.length, artistPaint, maxHeaderW)
            .setMaxLines(1).build()
        canvas.save()
        canvas.translate(textX, topY + 22f + titleLayout.height + 12f)
        artistLayout.draw(canvas)
        canvas.restore()

        // Quote text
        val quoteText = quoteLines.joinToString("\n")
        val quotePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 64f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val quoteW = (w - pad * 2).toInt()
        val quoteLayout = StaticLayout.Builder.obtain(quoteText, 0, quoteText.length, quotePaint, quoteW)
            .setLineSpacing(18f, 1.0f)
            .build()
        val quoteY = (topY + coverSize + 130f).coerceAtMost((h - quoteLayout.height - 200f).coerceAtLeast(320f))
        canvas.save()
        canvas.translate(pad, quoteY)
        quoteLayout.draw(canvas)
        canvas.restore()

        // Footer branding
        val brandPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(180, Color.red(accentColorInt), Color.green(accentColorInt), Color.blue(accentColorInt))
            textSize = 34f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        canvas.drawText("✦ Auralis", pad, h - 96f, brandPaint)

        // Save PNG & launch Android Share sheet
        val dir = File(context.cacheDir, "shared_cards").apply { mkdirs() }
        val file = File(dir, "auralis_quote_${System.currentTimeMillis()}.png")
        file.outputStream().use { out -> bmp.compress(Bitmap.CompressFormat.PNG, 95, out) }
        bmp.recycle()

        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        val shareIntent = Intent(Intent.ACTION_SEND).apply {
            type = "image/png"
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        withContext(Dispatchers.Main) {
            context.startActivity(Intent.createChooser(shareIntent, "Поделиться цитатой"))
        }
    }
}
