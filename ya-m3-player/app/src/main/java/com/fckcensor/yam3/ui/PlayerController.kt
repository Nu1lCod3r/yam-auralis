package com.fckcensor.yam3.ui

import android.content.ComponentName
import android.content.Context
import android.net.Uri
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.fckcensor.yam3.PlaybackService
import com.fckcensor.yam3.data.OfflineCacheManager
import com.fckcensor.yam3.data.TrackItem
import com.fckcensor.yam3.data.YandexMusicApi
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

class PlayerController private constructor(context: Context) {
    companion object {
        @Volatile private var instance: PlayerController? = null

        fun getInstance(context: Context): PlayerController {
            return instance ?: synchronized(this) {
                instance ?: PlayerController(context.applicationContext).also { instance = it }
            }
        }
    }

    private val appCtx = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val deckA: ExoPlayer = PlaybackService.sharedPlayer
        ?: com.fckcensor.yam3.AudioBeatAnalyzer.buildExoPlayer(appCtx)
            .also { PlaybackService.sharedPlayer = it }
    private val deckB: ExoPlayer = com.fckcensor.yam3.AudioBeatAnalyzer.buildExoPlayer(appCtx)
    private var activeDeckIsA: Boolean = true
    val exoPlayer: ExoPlayer
        get() = if (activeDeckIsA) deckA else deckB
    private val inactivePlayer: ExoPlayer
        get() = if (activeDeckIsA) deckB else deckA
    private var controllerFuture: com.google.common.util.concurrent.ListenableFuture<MediaController>? = null

    private val _currentTrack = MutableStateFlow<TrackItem?>(null)
    val currentTrack = _currentTrack.asStateFlow()

    private val _isPlaying = MutableStateFlow(false)
    val isPlaying = _isPlaying.asStateFlow()

    private val _isLoading = MutableStateFlow(false)
    val isLoading = _isLoading.asStateFlow()

    private val _positionMs = MutableStateFlow(0L)
    val positionMs = _positionMs.asStateFlow()

    private val _durationMs = MutableStateFlow(0L)
    val durationMs = _durationMs.asStateFlow()

    private val _sourceLabel = MutableStateFlow("Моя волна")
    val sourceLabel = _sourceLabel.asStateFlow()

    private val _currentQueue = MutableStateFlow<List<TrackItem>>(emptyList())
    val currentQueue = _currentQueue.asStateFlow()

    private val _isWaveActive = MutableStateFlow(false)
    val isWaveActive = _isWaveActive.asStateFlow()

    // 0 = Off, 1 = Repeat All, 2 = Repeat One
    private val _repeatMode = MutableStateFlow(0)
    val repeatMode = _repeatMode.asStateFlow()

    private val _shuffleEnabled = MutableStateFlow(false)
    val shuffleEnabled = _shuffleEnabled.asStateFlow()

    // 0 = Off, -1 = End of current track, >0 = epoch millis when playback pauses
    private val _sleepTimerEndMs = MutableStateFlow(0L)
    val sleepTimerEndMs = _sleepTimerEndMs.asStateFlow()

    // Equalizer & Bass Boost
    private var equalizer: android.media.audiofx.Equalizer? = null
    private var bassBoost: android.media.audiofx.BassBoost? = null
    private val _eqPreset = MutableStateFlow(0) // 0=Off, 1=Bass, 2=Rock, 3=Pop, 4=Electronic, 5=Vocal
    val eqPreset = _eqPreset.asStateFlow()
    private val _bassStrength = MutableStateFlow(0) // 0..1000
    val bassStrength = _bassStrength.asStateFlow()

    private val _playbackSpeed = MutableStateFlow(1.0f)
    val playbackSpeed = _playbackSpeed.asStateFlow()
    private val _playbackPitch = MutableStateFlow(1.0f)
    val playbackPitch = _playbackPitch.asStateFlow()

    private var queue: MutableList<TrackItem> = mutableListOf()
    private var currentIndex: Int = -1
    private var isWaveMode: Boolean = false
    private var waveStationId: String = "user:onyourwave"
    private var loadingMoreWave: Boolean = false
    private var playJob: Job? = null
    private var prefetchJob: Job? = null
    private var fadeJob: Job? = null
    private var fadeOutTriggeredForTrackId: String? = null
    private var isCrossfading: Boolean = false
    private var consecutiveErrors: Int = 0
    private var playRequestId: Long = 0L
    private val prefetchDir: java.io.File = java.io.File(appCtx.cacheDir, "prefetch_audio").apply { mkdirs() }
    private val smartCacheDir: java.io.File = java.io.File(appCtx.cacheDir, "smart_auto_cache").apply { mkdirs() }
    private val prefetchClient = okhttp3.OkHttpClient()
    private var statsTickCount: Int = 0
    private var sessionSaveTickCount: Int = 0
    private var pendingResumePositionMs: Long = 0L
    var onWaveAppended: ((List<TrackItem>) -> Unit)? = null

    init {
        _isPlaying.value = exoPlayer.isPlaying
        _positionMs.value = exoPlayer.currentPosition.coerceAtLeast(0L)
        if (exoPlayer.duration > 0) _durationMs.value = exoPlayer.duration
        if (_currentTrack.value == null) {
            restoreLastSession()
        }
        // Detect wired / USB-C / Bluetooth A2DP / BLE headset connection without needing BLUETOOTH_CONNECT permission
        runCatching {
            val am = appCtx.getSystemService(Context.AUDIO_SERVICE) as? android.media.AudioManager
            var firstCallback = true
            am?.registerAudioDeviceCallback(object : android.media.AudioDeviceCallback() {
                override fun onAudioDevicesAdded(addedDevices: Array<out android.media.AudioDeviceInfo>) {
                    if (firstCallback) {
                        firstCallback = false
                        return
                    }
                    val isHeadset = addedDevices.any { dev ->
                        dev.isSink && (
                            dev.type == android.media.AudioDeviceInfo.TYPE_BLUETOOTH_A2DP ||
                                dev.type == android.media.AudioDeviceInfo.TYPE_WIRED_HEADPHONES ||
                                dev.type == android.media.AudioDeviceInfo.TYPE_WIRED_HEADSET ||
                                dev.type == android.media.AudioDeviceInfo.TYPE_USB_HEADSET ||
                                (android.os.Build.VERSION.SDK_INT >= 31 && dev.type == android.media.AudioDeviceInfo.TYPE_BLE_HEADSET)
                            )
                    }
                    if (isHeadset) {
                        com.fckcensor.yam3.HeadsetConnectReceiver.onHeadsetConnected(appCtx)
                    }
                }
            }, android.os.Handler(android.os.Looper.getMainLooper()))
        }
        PlaybackService.onNextCallback = { next() }
        PlaybackService.onPrevCallback = { prev() }
        runCatching {
            val token = SessionToken(appCtx, ComponentName(appCtx, PlaybackService::class.java))
            controllerFuture = MediaController.Builder(appCtx, token).buildAsync()
        }
        fun attachDeckListener(deck: ExoPlayer) {
            deck.addListener(object : Player.Listener {
                override fun onIsPlayingChanged(isPlaying: Boolean) {
                    if (deck !== exoPlayer) return
                    _isPlaying.value = isPlaying
                    com.fckcensor.yam3.AuralisWidgetProvider.updateAll(appCtx)
                    if (!isPlaying && inactivePlayer.isPlaying) {
                        inactivePlayer.pause()
                    }
                }
                override fun onPlayerError(error: androidx.media3.common.PlaybackException) {
                    android.util.Log.e("AuralisSC", "onPlayerError: ${error.errorCodeName} msg=${error.message}", error)
                    if (deck !== exoPlayer) return
                    _isLoading.value = false
                    if (consecutiveErrors < 3 && queue.size > 1) {
                        consecutiveErrors++
                        scope.launch {
                            delay(350)
                            next()
                        }
                    }
                }
                override fun onPlaybackStateChanged(state: Int) {
                    if (deck !== exoPlayer) return
                    if (state == Player.STATE_ENDED) {
                        if (isCrossfading) return
                        val curId = _currentTrack.value?.id
                        if (curId != null && fadeOutTriggeredForTrackId == curId) return
                        if (_sleepTimerEndMs.value == -1L) {
                            _sleepTimerEndMs.value = 0L
                            exoPlayer.pause()
                            return
                        }
                        if (_repeatMode.value == 2) {
                            exoPlayer.seekTo(0L)
                            exoPlayer.play()
                        } else {
                            next()
                        }
                    }
                    if (state == Player.STATE_READY) {
                        consecutiveErrors = 0
                        _isLoading.value = false
                        if (exoPlayer.duration > 0) _durationMs.value = exoPlayer.duration
                        applyAudioFxIfNeeded()
                    }
                }
            })
        }
        attachDeckListener(deckA)
        attachDeckListener(deckB)
        scope.launch {
            while (true) {
                if (exoPlayer.isPlaying) {
                    statsTickCount++
                    if (statsTickCount >= 5) { // every ~1s
                        statsTickCount = 0
                        com.fckcensor.yam3.data.ListeningStatsManager.addListeningTime(1000L)
                        com.fckcensor.yam3.AuralisWidgetProvider.updateProgressOnly(appCtx)
                    }
                    sessionSaveTickCount++
                    if (sessionSaveTickCount >= 25) { // every ~5s
                        sessionSaveTickCount = 0
                        saveLastSession()
                    }
                    val sleepEnd = _sleepTimerEndMs.value
                    if (sleepEnd > 0L) {
                        val msLeft = sleepEnd - System.currentTimeMillis()
                        if (msLeft <= 0L) {
                            _sleepTimerEndMs.value = 0L
                            exoPlayer.pause()
                            exoPlayer.volume = 1f
                        } else if (msLeft <= 15_000L && !isCrossfading) {
                            // Smooth 15-second linear fade-out before sleep timer pauses
                            exoPlayer.volume = (msLeft / 15_000f).coerceIn(0f, 1f)
                        }
                    }
                    val pos = exoPlayer.currentPosition.coerceAtLeast(0L)
                    val dur = exoPlayer.duration
                    _positionMs.value = pos
                    if (dur > 0) {
                        _durationMs.value = dur
                        val cfSec = YandexMusicApi.crossfadeSeconds
                        val curId = _currentTrack.value?.id
                        val remaining = dur - pos
                        if (cfSec > 0 && curId != null && !isCrossfading && fadeOutTriggeredForTrackId != curId &&
                            _repeatMode.value != 2 && _sleepTimerEndMs.value != -1L &&
                            dur > (cfSec * 1000L + 2500L) && remaining in 150L..(cfSec * 1000L)
                        ) {
                            fadeOutTriggeredForTrackId = curId
                            startOverlappingCrossfade(cfSec * 1000L)
                        }
                    }
                }
                delay(200)
            }
        }
    }

    fun playFromQueue(
        tracks: List<TrackItem>,
        index: Int,
        isWave: Boolean = false,
        stationId: String = "user:onyourwave",
        sourceName: String = if (isWave) "Моя волна" else "Плейлист",
        forceNewWaveSession: Boolean = false
    ) {
        if (index !in tracks.indices) return
        val stationChanged = isWave && (stationId != waveStationId || forceNewWaveSession)
        queue = tracks.toMutableList()
        _currentQueue.value = queue.toList()
        currentIndex = index
        isWaveMode = isWave
        _isWaveActive.value = isWave
        waveStationId = stationId
        _sourceLabel.value = sourceName
        playTrack(queue[index])
        maybeLoadMoreWave(forceNewSession = stationChanged)
    }

    private fun maybeLoadMoreWave(forceNewSession: Boolean = false) {
        if (!isWaveMode || loadingMoreWave) return
        if (!forceNewSession && queue.size - currentIndex > 4) return
        val recentIds = queue.map { it.id }
        if (recentIds.isEmpty()) return
        loadingMoreWave = true
        val targetStation = waveStationId
        scope.launch {
            try {
                val more = if (forceNewSession) {
                    YandexMusicApi.startWaveSession(targetStation)
                } else {
                    YandexMusicApi.getNextWaveTracks(recentIds, targetStation)
                }
                if (waveStationId != targetStation) return@launch
                val existingIds = queue.map { it.id }.toHashSet()
                val fresh = more.filter { it.id !in existingIds && !UiCustomization.isArtistBlocked(it.artist) }
                if (fresh.isNotEmpty()) {
                    queue.addAll(fresh)
                    _currentQueue.value = queue.toList()
                    onWaveAppended?.invoke(queue.toList())
                }
            } finally {
                loadingMoreWave = false
            }
        }
    }

    private fun stopCrossfadePlayer() {
        isCrossfading = false
        runCatching {
            inactivePlayer.pause()
            inactivePlayer.clearMediaItems()
            inactivePlayer.volume = 1f
        }
    }

    private fun startOverlappingCrossfade(durationMs: Long) {
        fadeJob?.cancel()
        isCrossfading = true
        // Keep MediaSession on the still-playing outgoing deck while the new deck prepares,
        // then switch MediaSession once the new deck actually starts playing so Samsung Now Bar never drops focus.
        activeDeckIsA = !activeDeckIsA
        next(fromCrossfade = true, crossfadeDurationMs = durationMs)
    }

    private fun startDualRamp(durationMs: Long) {
        fadeJob?.cancel()
        if (durationMs <= 0L) {
            exoPlayer.volume = 1f
            stopCrossfadePlayer()
            return
        }
        val incoming = exoPlayer
        val outgoing = inactivePlayer
        incoming.volume = 0f
        fadeJob = scope.launch {
            val steps = 32
            val stepDelay = (durationMs / steps).coerceAtLeast(30L)
            for (i in 1..steps) {
                val t = (i.toFloat() / steps.toFloat()).coerceIn(0f, 1f)
                val inVol = kotlin.math.sin(t * Math.PI / 2.0).toFloat().coerceIn(0f, 1f)
                val outVol = kotlin.math.cos(t * Math.PI / 2.0).toFloat().coerceIn(0f, 1f)
                incoming.volume = inVol
                outgoing.volume = outVol
                delay(stepDelay)
            }
            incoming.volume = 1f
            stopCrossfadePlayer()
        }
    }

    private fun playTrack(track: TrackItem, crossfadeDurationMs: Long = 0L, seekToMs: Long = 0L) {
        if (isWaveMode && UiCustomization.isArtistBlocked(track.artist) && queue.size > 1) {
            next()
            return
        }
        playJob?.cancel()
        if (crossfadeDurationMs <= 0L) {
            fadeJob?.cancel()
            stopCrossfadePlayer()
        }
        fadeOutTriggeredForTrackId = null
        val reqId = ++playRequestId
        // Pause instead of stop() so ExoPlayer stays out of STATE_IDLE and keeps the media notification & Samsung Now Bar alive
        exoPlayer.pause()
        _currentTrack.value = track
        _isLoading.value = true
        _positionMs.value = 0L
        _durationMs.value = track.durationMs
        com.fckcensor.yam3.data.ListeningStatsManager.recordTrackPlay(track)
        com.fckcensor.yam3.AuralisWidgetProvider.updateAll(appCtx)
        playJob = scope.launch {
            if (isWaveMode && !track.id.startsWith("sc:")) {
                YandexMusicApi.recordWavePlayed(track.id)
                YandexMusicApi.sendWaveFeedback("trackStarted", track.id)
            }
            val cleanId = track.id.substringBefore(':')
            val offlineFile = OfflineCacheManager.getOfflineFile(track.id)
            val smartFile = java.io.File(smartCacheDir, "$cleanId.mp3")
            val prefetchedFile = java.io.File(prefetchDir, "$cleanId.mp3")
            val resolvedUri = when {
                offlineFile != null -> Uri.fromFile(offlineFile).toString()
                track.id.startsWith("sc:") -> com.fckcensor.yam3.data.SoundCloudApi.resolveStreamUrl(track.id)
                smartFile.exists() && smartFile.length() > 16384 -> {
                    smartFile.setLastModified(System.currentTimeMillis())
                    Uri.fromFile(smartFile).toString()
                }
                prefetchedFile.exists() && prefetchedFile.length() > 16384 -> Uri.fromFile(prefetchedFile).toString()
                else -> YandexMusicApi.resolveAudioUrl(track.id)
            }
            if (UiCustomization.autoCacheEnabled && offlineFile == null && !(smartFile.exists() && smartFile.length() > 16384) && resolvedUri != null && resolvedUri.startsWith("http")) {
                autoCacheTrack(cleanId, resolvedUri)
            }
            if (reqId != playRequestId) return@launch
            if (resolvedUri != null) {
                val meta = MediaMetadata.Builder()
                    .setTitle(if (track.isSpoofed) "${track.title} ✎" else track.title)
                    .setArtist(track.artist)
                    .apply {
                        track.coverUrl?.let { setArtworkUri(Uri.parse(it)) }
                    }
                    .build()
                val item = MediaItem.Builder()
                    .setMediaId(track.id)
                    .setUri(resolvedUri)
                    .apply {
                        if (resolvedUri.contains(".m3u8", ignoreCase = true)) {
                            setMimeType(androidx.media3.common.MimeTypes.APPLICATION_M3U8)
                        }
                    }
                    .setMediaMetadata(meta)
                    .build()
                if (seekToMs > 0L) {
                    exoPlayer.setMediaItem(item, seekToMs)
                } else {
                    exoPlayer.setMediaItem(item, true)
                }
                exoPlayer.prepare()
                saveLastSession()
                if (crossfadeDurationMs > 0L && isCrossfading) {
                    exoPlayer.volume = 0f
                    exoPlayer.play()
                    PlaybackService.switchPlayer(exoPlayer)
                    startDualRamp(crossfadeDurationMs)
                } else {
                    exoPlayer.volume = 1f
                    exoPlayer.play()
                    if (PlaybackService.sharedPlayer !== exoPlayer) {
                        PlaybackService.switchPlayer(exoPlayer)
                    }
                }
                prefetchNextTrack()
            } else {
                _isLoading.value = false
                stopCrossfadePlayer()
                if (consecutiveErrors < 3 && queue.size > 1) {
                    consecutiveErrors++
                    next()
                }
            }
        }
    }

    private fun autoCacheTrack(cleanId: String, url: String) {
        scope.launch(Dispatchers.IO) {
            runCatching {
                val existing = smartCacheDir.listFiles()?.sortedByDescending { it.lastModified() } ?: emptyList()
                existing.drop(49).forEach { it.delete() }
                val dst = java.io.File(smartCacheDir, "$cleanId.mp3")
                if (dst.exists() && dst.length() > 16384) return@runCatching
                val tmp = java.io.File(smartCacheDir, "$cleanId.tmp")
                val req = okhttp3.Request.Builder().url(url).build()
                prefetchClient.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) return@runCatching
                    val body = resp.body ?: return@runCatching
                    tmp.outputStream().use { out -> body.byteStream().copyTo(out) }
                }
                if (tmp.length() > 16384) {
                    if (dst.exists()) dst.delete()
                    tmp.renameTo(dst)
                } else {
                    tmp.delete()
                }
            }
        }
    }

    private fun prefetchNextTrack() {
        val nextTrack = queue.getOrNull(currentIndex + 1) ?: return
        if (nextTrack.id.startsWith("sc:")) return
        if (OfflineCacheManager.isDownloaded(nextTrack.id)) return
        val cleanId = nextTrack.id.substringBefore(':')
        val dst = java.io.File(prefetchDir, "$cleanId.mp3")
        if (dst.exists() && dst.length() > 16384) return

        prefetchJob?.cancel()
        prefetchJob = scope.launch(Dispatchers.IO) {
            runCatching {
                // Keep cache lean: max 4 prefetched tracks
                val existing = prefetchDir.listFiles()?.sortedByDescending { it.lastModified() } ?: emptyList()
                existing.drop(4).forEach { it.delete() }

                val url = YandexMusicApi.resolveAudioUrl(nextTrack.id) ?: return@runCatching
                val tmp = java.io.File(prefetchDir, "$cleanId.tmp")
                val req = okhttp3.Request.Builder().url(url).build()
                prefetchClient.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) return@runCatching
                    val body = resp.body ?: return@runCatching
                    tmp.outputStream().use { out -> body.byteStream().copyTo(out) }
                }
                if (tmp.length() > 16384) {
                    if (dst.exists()) dst.delete()
                    tmp.renameTo(dst)
                } else {
                    tmp.delete()
                }
            }
        }
    }

    private fun saveLastSession() {
        val cur = _currentTrack.value ?: return
        runCatching {
            val sp = appCtx.getSharedPreferences("yam3_last_session", Context.MODE_PRIVATE)
            val arr = org.json.JSONArray()
            queue.take(40).forEach { tr ->
                arr.put(
                    org.json.JSONObject()
                        .put("id", tr.id)
                        .put("title", tr.title)
                        .put("artist", tr.artist)
                        .put("coverUrl", tr.coverUrl ?: "")
                        .put("durationMs", tr.durationMs)
                        .put("artistId", tr.artistId ?: 0L)
                        .put("genre", tr.genre ?: "")
                )
            }
            sp.edit()
                .putString("queue_json", arr.toString())
                .putInt("index", currentIndex.coerceIn(0, (queue.size - 1).coerceAtLeast(0)))
                .putLong("position_ms", exoPlayer.currentPosition.coerceAtLeast(0L))
                .putString("source_label", _sourceLabel.value)
                .putBoolean("is_wave", isWaveMode)
                .putString("station_id", waveStationId)
                .apply()
        }
    }

    private fun restoreLastSession() {
        runCatching {
            val sp = appCtx.getSharedPreferences("yam3_last_session", Context.MODE_PRIVATE)
            val raw = sp.getString("queue_json", null) ?: return
            val arr = org.json.JSONArray(raw)
            if (arr.length() == 0) return
            val restored = ArrayList<TrackItem>(arr.length())
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val aid = o.optLong("artistId", 0L)
                restored.add(
                    TrackItem(
                        id = o.optString("id", ""),
                        title = o.optString("title", ""),
                        artist = o.optString("artist", ""),
                        coverUrl = o.optString("coverUrl", "").ifBlank { null },
                        durationMs = o.optLong("durationMs", 0L),
                        artistId = if (aid > 0L) aid else null,
                        genre = o.optString("genre", "")
                    )
                )
            }
            if (restored.isEmpty()) return
            val idx = sp.getInt("index", 0).coerceIn(0, restored.lastIndex)
            queue = restored
            _currentQueue.value = queue.toList()
            currentIndex = idx
            isWaveMode = sp.getBoolean("is_wave", false)
            _isWaveActive.value = isWaveMode
            waveStationId = sp.getString("station_id", "user:onyourwave") ?: "user:onyourwave"
            _sourceLabel.value = sp.getString("source_label", "Моя волна") ?: "Моя волна"
            val tr = restored[idx]
            _currentTrack.value = tr
            _durationMs.value = tr.durationMs
            val savedPos = sp.getLong("position_ms", 0L).coerceAtLeast(0L)
            _positionMs.value = savedPos
            pendingResumePositionMs = savedPos
        }
    }

    fun togglePlayPause() {
        if (exoPlayer.isPlaying) {
            exoPlayer.pause()
            saveLastSession()
        } else {
            if (exoPlayer.mediaItemCount == 0 && currentIndex in queue.indices) {
                val seekPos = pendingResumePositionMs
                pendingResumePositionMs = 0L
                playTrack(queue[currentIndex], seekToMs = seekPos)
            } else {
                exoPlayer.play()
            }
        }
    }

    fun cycleRepeatMode() {
        _repeatMode.value = (_repeatMode.value + 1) % 3
    }

    fun toggleShuffle() {
        _shuffleEnabled.value = !_shuffleEnabled.value
    }

    fun playNext(track: TrackItem) {
        if (queue.isEmpty()) {
            playFromQueue(listOf(track), 0, sourceName = "Очередь")
            return
        }
        val insertAt = (currentIndex + 1).coerceIn(0, queue.size)
        queue.add(insertAt, track)
        _currentQueue.value = queue.toList()
    }

    fun setSleepTimer(minutes: Int) {
        _sleepTimerEndMs.value = when {
            minutes == 0 -> 0L
            minutes < 0 -> -1L // end of current track
            else -> System.currentTimeMillis() + minutes * 60_000L
        }
    }

    fun setSpeedAndPitch(speed: Float, pitch: Float) {
        val s = speed.coerceIn(0.5f, 1.8f)
        val p = pitch.coerceIn(0.5f, 1.8f)
        _playbackSpeed.value = s
        _playbackPitch.value = p
        val params = androidx.media3.common.PlaybackParameters(s, p)
        deckA.playbackParameters = params
        deckB.playbackParameters = params
    }

    private fun fadeOutAndPause() {
        fadeJob?.cancel()
        fadeJob = scope.launch {
            for (i in 1..12) {
                exoPlayer.volume = (1f - i / 12f).coerceIn(0f, 1f)
                delay(120)
            }
            exoPlayer.pause()
            exoPlayer.volume = 1f
        }
    }

    fun setEqPreset(preset: Int) {
        _eqPreset.value = preset
        applyAudioFxIfNeeded()
    }

    fun setBassStrength(strength: Int) {
        _bassStrength.value = strength.coerceIn(0, 1000)
        applyAudioFxIfNeeded()
    }

    private fun applyAudioFxIfNeeded() {
        val sid = exoPlayer.audioSessionId
        if (sid == C.AUDIO_SESSION_ID_UNSET || sid == 0) return
        runCatching {
            val eq = equalizer ?: android.media.audiofx.Equalizer(0, sid).also { equalizer = it }
            val preset = _eqPreset.value
            eq.enabled = preset > 0
            if (preset > 0) {
                val bands = eq.numberOfBands.toInt()
                val range = eq.bandLevelRange
                val maxLvl = (range.getOrNull(1)?.toInt() ?: 1500)
                val minLvl = (range.getOrNull(0)?.toInt() ?: -1500)
                // Normalized 5-band curves (-1f..1f)
                val curve = when (preset) {
                    1 -> floatArrayOf(0.85f, 0.55f, 0.0f, 0.15f, 0.20f)   // Бас
                    2 -> floatArrayOf(0.55f, 0.25f, -0.15f, 0.35f, 0.60f) // Рок
                    3 -> floatArrayOf(-0.15f, 0.30f, 0.50f, 0.25f, -0.10f) // Поп
                    4 -> floatArrayOf(0.75f, 0.35f, -0.10f, 0.45f, 0.70f) // Электроника
                    5 -> floatArrayOf(-0.30f, 0.10f, 0.65f, 0.50f, 0.15f) // Вокал
                    else -> floatArrayOf(0f, 0f, 0f, 0f, 0f)
                }
                for (b in 0 until bands) {
                    val idx = ((b.toFloat() / bands.coerceAtLeast(1)) * curve.size).toInt().coerceIn(0, curve.lastIndex)
                    val target = (curve[idx] * (if (curve[idx] >= 0) maxLvl else -minLvl) * 0.65f).toInt()
                        .coerceIn(minLvl, maxLvl).toShort()
                    eq.setBandLevel(b.toShort(), target)
                }
            }
            val bb = bassBoost ?: android.media.audiofx.BassBoost(0, sid).also { bassBoost = it }
            val bs = _bassStrength.value
            bb.enabled = bs > 0
            if (bs > 0) {
                bb.setStrength(bs.toShort())
            }
        }
    }

    fun playQueueIndex(index: Int) {
        if (index in queue.indices) {
            currentIndex = index
            playTrack(queue[index])
            maybeLoadMoreWave()
        }
    }

    fun next(fromCrossfade: Boolean = false, crossfadeDurationMs: Long = 0L) {
        if (queue.isEmpty()) return
        val cur = queue.getOrNull(currentIndex)
        if (isWaveMode && cur != null) {
            val playedSec = exoPlayer.currentPosition / 1000.0
            scope.launch {
                YandexMusicApi.sendWaveFeedback(
                    if (playedSec > 20.0 || fromCrossfade) "trackFinished" else "skip",
                    cur.id,
                    playedSec
                )
            }
        }
        val cfMs = if (fromCrossfade) crossfadeDurationMs else 0L
        if (!isWaveMode && _shuffleEnabled.value && queue.size > 1) {
            var rnd = currentIndex
            while (rnd == currentIndex) {
                rnd = (0 until queue.size).random()
            }
            currentIndex = rnd
            playTrack(queue[currentIndex], cfMs)
            maybeLoadMoreWave()
            return
        }
        if (currentIndex + 1 < queue.size) {
            currentIndex += 1
            playTrack(queue[currentIndex], cfMs)
            maybeLoadMoreWave()
        } else if (_repeatMode.value == 1 && queue.isNotEmpty()) {
            currentIndex = 0
            playTrack(queue[0], cfMs)
        } else if (isWaveMode) {
            val recentIds = queue.map { it.id }
            _isLoading.value = true
            scope.launch {
                val more = YandexMusicApi.getNextWaveTracks(recentIds, waveStationId)
                val existingIds = queue.map { it.id }.toHashSet()
                val fresh = more.filter { it.id !in existingIds && !UiCustomization.isArtistBlocked(it.artist) }
                if (fresh.isNotEmpty()) {
                    queue.addAll(fresh)
                    _currentQueue.value = queue.toList()
                    onWaveAppended?.invoke(queue.toList())
                    currentIndex += 1
                    playTrack(queue[currentIndex], cfMs)
                } else {
                    val restarted = YandexMusicApi.startWaveSession(waveStationId)
                    if (restarted.isNotEmpty()) {
                        queue = restarted.toMutableList()
                        _currentQueue.value = queue.toList()
                        onWaveAppended?.invoke(queue.toList())
                        currentIndex = 0
                        playTrack(queue[0], cfMs)
                    } else {
                        _isLoading.value = false
                        stopCrossfadePlayer()
                    }
                }
            }
        } else {
            currentIndex = 0
            playTrack(queue[0], cfMs)
        }
    }

    fun prev() {
        if (queue.isEmpty()) return
        if (exoPlayer.currentPosition > 3000) {
            exoPlayer.seekTo(0)
            return
        }
        if (isWaveMode && currentIndex <= 0) {
            exoPlayer.seekTo(0)
            return
        }
        val prevIdx = if (currentIndex > 0) currentIndex - 1 else queue.lastIndex
        currentIndex = prevIdx
        playTrack(queue[prevIdx])
    }

    fun seekTo(ms: Long) {
        exoPlayer.seekTo(ms)
        _positionMs.value = ms
    }

    fun release() {
        fadeJob?.cancel()
        playJob?.cancel()
        prefetchJob?.cancel()
        runCatching { equalizer?.release() }
        runCatching { bassBoost?.release() }
        equalizer = null
        bassBoost = null
        controllerFuture?.let { MediaController.releaseFuture(it) }
        controllerFuture = null
    }
}
