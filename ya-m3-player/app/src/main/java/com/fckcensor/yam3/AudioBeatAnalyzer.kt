package com.fckcensor.yam3

import android.content.Context
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.exoplayer.audio.TeeAudioProcessor
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.nio.ByteBuffer
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * 10-band Biquad Graphic Equalizer + Preamp ("уровень") running directly on ExoPlayer's 16-bit PCM stream.
 * Exact desktop / iOS Yandex Music bands: 60, 170, 310, 600, 1k, 3k, 6k, 12k, 14k, 16k (-12dB..+12dB).
 * Bypasses Android's system limiter so pushing bass/preamp produces authentic desktop/iOS overdrive.
 */
class ParametricEqAudioProcessor : BaseAudioProcessor() {
    private val bandFreqs = floatArrayOf(60f, 170f, 310f, 600f, 1000f, 3000f, 6000f, 12000f, 14000f, 16000f)
    private var sampleRate = 44100f

    private val b0 = FloatArray(10) { 1f }
    private val b1 = FloatArray(10)
    private val b2 = FloatArray(10)
    private val a1 = FloatArray(10)
    private val a2 = FloatArray(10)

    private val z1L = FloatArray(10)
    private val z2L = FloatArray(10)
    private val z1R = FloatArray(10)
    private val z2R = FloatArray(10)

    private var lastVersion = -1L

    override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
        if (inputAudioFormat.encoding != C.ENCODING_PCM_16BIT) {
            return AudioProcessor.AudioFormat.NOT_SET
        }
        sampleRate = inputAudioFormat.sampleRate.coerceAtLeast(8000).toFloat()
        lastVersion = -1L
        resetStates()
        return inputAudioFormat
    }

    private fun resetStates() {
        z1L.fill(0f); z2L.fill(0f)
        z1R.fill(0f); z2R.fill(0f)
    }

    private fun updateCoefficientsIfNeeded() {
        val ver = AudioBeatAnalyzer.eqVersion
        if (ver == lastVersion) return
        lastVersion = ver

        val gains = AudioBeatAnalyzer.eqBandsDb.value
        for (i in 0 until 10) {
            val db = gains.getOrElse(i) { 0f }.coerceIn(-12f, 12f)
            if (abs(db) < 0.05f) {
                b0[i] = 1f; b1[i] = 0f; b2[i] = 0f; a1[i] = 0f; a2[i] = 0f
                continue
            }
            val a = 10.0.pow(db / 40.0)
            val w0 = 2.0 * PI * (bandFreqs[i].toDouble().coerceAtMost(sampleRate * 0.45)) / sampleRate.toDouble()
            val cosW0 = cos(w0)
            val sinW0 = sin(w0)

            val rb0: Double
            val rb1: Double
            val rb2: Double
            val ra0: Double
            val ra1: Double
            val ra2: Double

            when (i) {
                0 -> { // Low-shelf 60Hz
                    val alpha = sinW0 / 2.0 * sqrt((a + 1.0 / a) * (1.0 / 0.8 - 1.0) + 2.0)
                    val twoSqrtAAlpha = 2.0 * sqrt(a) * alpha
                    rb0 = a * ((a + 1.0) - (a - 1.0) * cosW0 + twoSqrtAAlpha)
                    rb1 = 2.0 * a * ((a - 1.0) - (a + 1.0) * cosW0)
                    rb2 = a * ((a + 1.0) - (a - 1.0) * cosW0 - twoSqrtAAlpha)
                    ra0 = (a + 1.0) + (a - 1.0) * cosW0 + twoSqrtAAlpha
                    ra1 = -2.0 * ((a - 1.0) + (a + 1.0) * cosW0)
                    ra2 = (a + 1.0) + (a - 1.0) * cosW0 - twoSqrtAAlpha
                }
                9 -> { // High-shelf 16kHz
                    val alpha = sinW0 / 2.0 * sqrt((a + 1.0 / a) * (1.0 / 0.8 - 1.0) + 2.0)
                    val twoSqrtAAlpha = 2.0 * sqrt(a) * alpha
                    rb0 = a * ((a + 1.0) + (a - 1.0) * cosW0 + twoSqrtAAlpha)
                    rb1 = -2.0 * a * ((a - 1.0) + (a + 1.0) * cosW0)
                    rb2 = a * ((a + 1.0) + (a - 1.0) * cosW0 - twoSqrtAAlpha)
                    ra0 = (a + 1.0) - (a - 1.0) * cosW0 + twoSqrtAAlpha
                    ra1 = 2.0 * ((a - 1.0) - (a + 1.0) * cosW0)
                    ra2 = (a + 1.0) - (a - 1.0) * cosW0 - twoSqrtAAlpha
                }
                else -> { // Peaking EQ (Q = 1.4)
                    val alpha = sinW0 / (2.0 * 1.4)
                    rb0 = 1.0 + alpha * a
                    rb1 = -2.0 * cosW0
                    rb2 = 1.0 - alpha * a
                    ra0 = 1.0 + alpha / a
                    ra1 = -2.0 * cosW0
                    ra2 = 1.0 - alpha / a
                }
            }
            b0[i] = (rb0 / ra0).toFloat()
            b1[i] = (rb1 / ra0).toFloat()
            b2[i] = (rb2 / ra0).toFloat()
            a1[i] = (ra1 / ra0).toFloat()
            a2[i] = (ra2 / ra0).toFloat()
        }
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val remaining = inputBuffer.remaining()
        if (remaining <= 0) return

        val out = replaceOutputBuffer(remaining)
        if (!AudioBeatAnalyzer.eqEnabled.value) {
            out.put(inputBuffer)
            out.flip()
            return
        }

        updateCoefficientsIfNeeded()
        val preampLin = 10.0.pow(AudioBeatAnalyzer.eqPreampDb.value / 20.0).toFloat()
        val channels = inputAudioFormat.channelCount.coerceAtLeast(1)

        while (inputBuffer.remaining() >= 2) {
            if (channels >= 2 && inputBuffer.remaining() >= 4) {
                var xL = inputBuffer.short.toFloat() * preampLin
                var xR = inputBuffer.short.toFloat() * preampLin
                for (i in 0 until 10) {
                    val yL = b0[i] * xL + z1L[i]
                    z1L[i] = b1[i] * xL - a1[i] * yL + z2L[i]
                    z2L[i] = b2[i] * xL - a2[i] * yL
                    xL = yL

                    val yR = b0[i] * xR + z1R[i]
                    z1R[i] = b1[i] * xR - a1[i] * yR + z2R[i]
                    z2R[i] = b2[i] * xR - a2[i] * yR
                    xR = yR
                }
                out.putShort(xL.toInt().coerceIn(-32768, 32767).toShort())
                out.putShort(xR.toInt().coerceIn(-32768, 32767).toShort())
            } else {
                var x = inputBuffer.short.toFloat() * preampLin
                for (i in 0 until 10) {
                    val y = b0[i] * x + z1L[i]
                    z1L[i] = b1[i] * x - a1[i] * y + z2L[i]
                    z2L[i] = b2[i] * x - a2[i] * y
                    x = y
                }
                out.putShort(x.toInt().coerceIn(-32768, 32767).toShort())
            }
        }
        out.flip()
    }

    override fun onFlush() {
        resetStates()
    }
}

object AudioBeatAnalyzer {
    private const val PREFS = "yam3_eq_v2"

    val BAND_LABELS = listOf("60", "170", "310", "600", "1k", "3k", "6k", "12k", "14k", "16k")

    // Exact presets from Yandex Music Desktop / iOS (10 bands: 60..16k)
    val EQ_PRESETS: List<Pair<String, List<Float>>> = listOf(
        "Своя настройка" to List(10) { 0f },
        "По умолчанию" to listOf(0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f),
        "Классическая музыка" to listOf(0f, 0f, 0f, 0f, 0f, 0f, -4f, -4f, -4f, -6f),
        "Клубная музыка" to listOf(0f, 0f, 5f, 3.5f, 3.5f, 3.5f, 2f, 0f, 0f, 0f),
        "Танцевальная музыка" to listOf(6f, 4.5f, 1.5f, 0f, 0f, -3.5f, -4.5f, -4.5f, 0f, 0f),
        "Усиление НЧ" to listOf(8f, 6f, 4f, 1.5f, 0f, 0f, 0f, 0f, 0f, 0f),
        "Усиление НЧ и ВЧ" to listOf(7f, 5f, 2f, -1f, -2f, 0f, 3f, 5.5f, 7f, 7.5f),
        "Усиление ВЧ" to listOf(-5f, -5f, -5f, -2f, 1.5f, 5f, 8f, 9f, 9f, 9.5f),
        "Колонки ноутбука" to listOf(3f, 6f, 3f, -2f, -1.5f, 1f, 3f, 5.5f, 7.5f, 8.5f),
        "Большой зал" to listOf(6.5f, 6.5f, 3.5f, 3.5f, 0f, -3f, -3f, -3f, 0f, 0f),
        "Концерт" to listOf(-3f, 0f, 2.5f, 3.5f, 3.5f, 3.5f, 2.5f, 1.5f, 1.5f, 1.5f),
        "Вечеринка" to listOf(4.5f, 4.5f, 0f, 0f, 0f, 0f, 0f, 0f, 4.5f, 4.5f),
        "Поп" to listOf(-1f, 3f, 4.5f, 5f, 3.5f, -1f, -1.5f, -1.5f, -1f, -1f),
        "Регги" to listOf(0f, 0f, 0f, -3.5f, 0f, 4f, 4f, 0f, 0f, 0f),
        "Рок" to listOf(5f, 3f, -3.5f, -5f, -2f, 2.5f, 5.5f, 7f, 7f, 7f),
        "Ска" to listOf(-1.5f, -3f, -2.5f, 0f, 2.5f, 3.5f, 5.5f, 6f, 7f, 6f),
        "Мягкое звучание" to listOf(3f, 1f, 0f, -1.5f, 0f, 2.5f, 5f, 6f, 7f, 7.5f),
        "Софт-рок" to listOf(2.5f, 2.5f, 1.5f, 0f, -2.5f, -3.5f, -2f, 0f, 1.5f, 5.5f),
        "Техно" to listOf(5f, 3.5f, 0f, -3.5f, -3f, 0f, 5f, 6f, 6f, 5.5f)
    )

    private val _beatEnergy = MutableStateFlow(0f)
    val beatEnergy = _beatEnergy.asStateFlow()

    private val _eqEnabled = MutableStateFlow(false)
    val eqEnabled = _eqEnabled.asStateFlow()

    private val _eqPreampDb = MutableStateFlow(0f)
    val eqPreampDb = _eqPreampDb.asStateFlow()

    private val _eqBandsDb = MutableStateFlow(List(10) { 0f })
    val eqBandsDb = _eqBandsDb.asStateFlow()

    private val _eqPresetName = MutableStateFlow("По умолчанию")
    val eqPresetName = _eqPresetName.asStateFlow()

    @Volatile var eqVersion: Long = 0L
        private set

    @Volatile private var appCtx: Context? = null

    fun init(ctx: Context) {
        appCtx = ctx.applicationContext
        val sp = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        _eqEnabled.value = sp.getBoolean("eq_enabled", false)
        _eqPreampDb.value = sp.getFloat("eq_preamp", 0f).coerceIn(-12f, 12f)
        _eqBandsDb.value = List(10) { i -> sp.getFloat("eq_band_$i", 0f).coerceIn(-12f, 12f) }
        _eqPresetName.value = sp.getString("eq_preset", "По умолчанию") ?: "По умолчанию"
        eqVersion++
    }

    fun setEqEnabled(enabled: Boolean) {
        _eqEnabled.value = enabled
        eqVersion++
        appCtx?.getSharedPreferences(PREFS, Context.MODE_PRIVATE)?.edit()?.putBoolean("eq_enabled", enabled)?.apply()
    }

    fun setEqPreampDb(db: Float) {
        val clamped = db.coerceIn(-12f, 12f)
        _eqPreampDb.value = clamped
        _eqPresetName.value = "Своя настройка"
        eqVersion++
        appCtx?.getSharedPreferences(PREFS, Context.MODE_PRIVATE)?.edit()
            ?.putFloat("eq_preamp", clamped)
            ?.putString("eq_preset", "Своя настройка")
            ?.apply()
    }

    fun setEqBandDb(index: Int, db: Float) {
        if (index !in 0 until 10) return
        val clamped = db.coerceIn(-12f, 12f)
        val updated = _eqBandsDb.value.toMutableList()
        updated[index] = clamped
        _eqBandsDb.value = updated
        _eqPresetName.value = "Своя настройка"
        eqVersion++
        appCtx?.getSharedPreferences(PREFS, Context.MODE_PRIVATE)?.edit()
            ?.putFloat("eq_band_$index", clamped)
            ?.putString("eq_preset", "Своя настройка")
            ?.apply()
    }

    fun selectPreset(name: String) {
        val found = EQ_PRESETS.firstOrNull { it.first == name } ?: return
        _eqPresetName.value = found.first
        if (found.first == "Своя настройка") {
            appCtx?.getSharedPreferences(PREFS, Context.MODE_PRIVATE)?.edit()?.putString("eq_preset", found.first)?.apply()
            return
        }
        _eqEnabled.value = true
        _eqPreampDb.value = 0f
        _eqBandsDb.value = found.second
        eqVersion++
        val ed = appCtx?.getSharedPreferences(PREFS, Context.MODE_PRIVATE)?.edit() ?: return
        ed.putBoolean("eq_enabled", true)
        ed.putFloat("eq_preamp", 0f)
        ed.putString("eq_preset", found.first)
        found.second.forEachIndexed { i, v -> ed.putFloat("eq_band_$i", v) }
        ed.apply()
    }

    @Volatile private var smoothed = 0f

    // Real-time 24-band FFT spectrum (0f..1f) read directly by WaveScreen Canvas at 60/120fps
    val spectrumBands = FloatArray(24)

    private val fftN = 512
    private val fftReal = FloatArray(fftN)
    private val fftImag = FloatArray(fftN)
    private val hannWindow = FloatArray(fftN) { n ->
        (0.5 * (1.0 - cos(2.0 * PI * n / (fftN - 1)))).toFloat()
    }
    // Logarithmic bin ranges across 1..255 for 24 visual equalizer bars (sub-bass -> treble)
    private val bandEdges = intArrayOf(
        1, 2, 3, 4, 5, 6, 8, 10, 12, 15, 19, 24, 30, 38, 48, 60, 74, 92, 114, 140, 170, 200, 228, 245, 255
    )

    private fun runFftInPlace(re: FloatArray, im: FloatArray) {
        val n = re.size
        var j = 0
        for (i in 1 until n) {
            var bit = n shr 1
            while ((j and bit) != 0) {
                j = j xor bit
                bit = bit shr 1
            }
            j = j xor bit
            if (i < j) {
                val tr = re[i]; re[i] = re[j]; re[j] = tr
                val ti = im[i]; im[i] = im[j]; im[j] = ti
            }
        }
        var len = 2
        while (len <= n) {
            val ang = -2.0 * PI / len
            val wLenRe = cos(ang).toFloat()
            val wLenIm = sin(ang).toFloat()
            var i = 0
            while (i < n) {
                var wRe = 1f
                var wIm = 0f
                val half = len shr 1
                for (k in 0 until half) {
                    val uRe = re[i + k]
                    val uIm = im[i + k]
                    val vRe = re[i + k + half] * wRe - im[i + k + half] * wIm
                    val vIm = re[i + k + half] * wIm + im[i + k + half] * wRe
                    re[i + k] = uRe + vRe
                    im[i + k] = uIm + vIm
                    re[i + k + half] = uRe - vRe
                    im[i + k + half] = uIm - vIm
                    val nextWRe = wRe * wLenRe - wIm * wLenIm
                    wIm = wRe * wLenIm + wIm * wLenRe
                    wRe = nextWRe
                }
                i += len
            }
            len = len shl 1
        }
    }

    private val bufferSink = object : TeeAudioProcessor.AudioBufferSink {
        private var currentChannels = 2

        override fun flush(sampleRateHz: Int, channelCount: Int, encoding: Int) {
            currentChannels = channelCount.coerceAtLeast(1)
            smoothed = 0f
            _beatEnergy.value = 0f
            spectrumBands.fill(0f)
        }

        override fun handleBuffer(buffer: ByteBuffer) {
            val rem = buffer.remaining()
            if (rem < 4) return
            val dup = buffer.duplicate()
            val basePos = dup.position()
            val frameBytes = currentChannels * 2

            // 1. Overall beat energy
            var sum = 0L
            var count = 0
            var i = 0
            while (i + 1 < rem) {
                val lo = dup.get(basePos + i).toInt() and 0xFF
                val hi = dup.get(basePos + i + 1).toInt()
                val sample = (hi shl 8) or lo
                sum += abs(sample)
                count++
                i += 16
            }
            if (count > 0) {
                val norm = ((sum.toFloat() / count) / 14000f).coerceIn(0f, 1f)
                smoothed = if (norm > smoothed) smoothed * 0.35f + norm * 0.65f
                else smoothed * 0.82f + norm * 0.18f
                _beatEnergy.value = smoothed
            }

            // 2. Real 512-point FFT -> 24-band live frequency spectrum
            val availFrames = rem / frameBytes
            if (availFrames >= fftN) {
                val step = (availFrames / fftN).coerceAtLeast(1)
                for (n in 0 until fftN) {
                    val off = basePos + (n * step) * frameBytes
                    val lo = dup.get(off).toInt() and 0xFF
                    val hi = dup.get(off + 1).toInt()
                    val s = ((hi shl 8) or lo).toShort().toFloat() / 32768f
                    fftReal[n] = s * hannWindow[n]
                    fftImag[n] = 0f
                }
                runFftInPlace(fftReal, fftImag)
                for (b in 0 until 24) {
                    val startBin = bandEdges[b]
                    val endBin = bandEdges[b + 1].coerceAtLeast(startBin + 1)
                    var peak = 0f
                    for (k in startBin until endBin) {
                        val mag = sqrt(fftReal[k] * fftReal[k] + fftImag[k] * fftImag[k])
                        if (mag > peak) peak = mag
                    }
                    // Frequency tilt compensation so highs are visible alongside bass
                    val tilt = 1f + (b / 23f) * 2.2f
                    val dbNorm = (kotlin.math.ln(1f + peak * tilt * 1.4f) / 3.2f).coerceIn(0f, 1f)
                    val prev = spectrumBands[b]
                    spectrumBands[b] = if (dbNorm > prev) prev * 0.32f + dbNorm * 0.68f
                    else prev * 0.78f + dbNorm * 0.22f
                }
            }
        }
    }

    fun buildExoPlayer(context: Context): ExoPlayer {
        val renderersFactory = object : DefaultRenderersFactory(context) {
            override fun buildAudioSink(
                context: Context,
                enableFloatOutput: Boolean,
                enableAudioTrackPlaybackParams: Boolean
            ): AudioSink {
                return DefaultAudioSink.Builder(context)
                    .setAudioProcessors(arrayOf(ParametricEqAudioProcessor(), TeeAudioProcessor(bufferSink)))
                    .build()
            }
        }
        return ExoPlayer.Builder(context, renderersFactory)
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(C.USAGE_MEDIA)
                    .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
                    .build(),
                true
            )
            .setHandleAudioBecomingNoisy(true)
            .build()
    }
}
