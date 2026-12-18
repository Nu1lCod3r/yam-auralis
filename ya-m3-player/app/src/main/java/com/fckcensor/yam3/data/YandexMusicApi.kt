package com.fckcensor.yam3.data

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.FormBody
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder
import java.security.MessageDigest
import java.time.Instant
import java.util.concurrent.TimeUnit

object YandexMusicApi {
    private const val BASE = "https://api.music.yandex.net"
    private const val SIGN_SALT = "XGRlBW9FXlekgbPrRHuSiA"
    private const val PREFS = "yam3_auth"
    private const val KEY_TOKEN = "oauth_token"
    private const val KEY_QUALITY = "audio_quality"
    private const val KEY_SKIP_AI = "skip_ai_tracks"
    private const val KEY_SEARCH_HISTORY = "search_history_v2"
    private const val KEY_LOCAL_LIKES = "local_liked_tracks_v1"
    private const val KEY_CROSSFADE = "crossfade_seconds"
    private const val KEY_WAVE_HISTORY = "wave_played_history_v1"

    @Volatile private var appCtx: Context? = null

    // 0 = Off, 1..5 = fade duration in seconds
    @Volatile var crossfadeSeconds: Int = 0
        private set

    // 0 = Auto, 1 = Low (64-128), 2 = Medium (192), 3 = High (320)
    @Volatile var audioQuality: Int = 0
        private set

    @Volatile var skipAiTracks: Boolean = false
        private set

    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .build()

    @Volatile var token: String? = null
        private set
    @Volatile var uid: Long = 0L
        private set
    @Volatile var userLogin: String = ""
        private set

    fun init(ctx: Context) {
        appCtx = ctx.applicationContext
        val sp = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        token = sp.getString(KEY_TOKEN, null)
        audioQuality = sp.getInt(KEY_QUALITY, 0)
        skipAiTracks = sp.getBoolean(KEY_SKIP_AI, false)
        crossfadeSeconds = sp.getInt(KEY_CROSSFADE, 0).coerceIn(0, 5)
    }

    fun setCrossfadeSeconds(ctx: Context, seconds: Int) {
        crossfadeSeconds = seconds.coerceIn(0, 5)
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putInt(KEY_CROSSFADE, crossfadeSeconds).apply()
    }

    fun setAudioQuality(ctx: Context, quality: Int) {
        audioQuality = quality
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putInt(KEY_QUALITY, quality).apply()
    }

    fun setSkipAiTracks(ctx: Context, enabled: Boolean) {
        skipAiTracks = enabled
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putBoolean(KEY_SKIP_AI, enabled).apply()
    }

    fun getSearchHistory(ctx: Context): List<SearchHistoryEntry> {
        val raw = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY_SEARCH_HISTORY, "") ?: ""
        if (raw.isBlank()) return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            val out = ArrayList<SearchHistoryEntry>(arr.length())
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                out.add(
                    SearchHistoryEntry(
                        type = o.optString("type", "track"),
                        id = o.optString("id", ""),
                        title = o.optString("title", ""),
                        subtitle = o.optString("subtitle", ""),
                        coverUrl = o.optString("coverUrl", "").ifBlank { null },
                        durationMs = o.optLong("durationMs", 0L)
                    )
                )
            }
            out
        }.getOrDefault(emptyList())
    }

    private fun saveSearchHistory(ctx: Context, list: List<SearchHistoryEntry>) {
        val arr = JSONArray()
        list.forEach { e ->
            arr.put(
                JSONObject()
                    .put("type", e.type)
                    .put("id", e.id)
                    .put("title", e.title)
                    .put("subtitle", e.subtitle)
                    .put("coverUrl", e.coverUrl ?: "")
                    .put("durationMs", e.durationMs)
            )
        }
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putString(KEY_SEARCH_HISTORY, arr.toString()).apply()
    }

    fun addSearchHistory(ctx: Context, entry: SearchHistoryEntry): List<SearchHistoryEntry> {
        val updated = (listOf(entry) + getSearchHistory(ctx).filterNot { it.type == entry.type && it.id == entry.id }).take(15)
        saveSearchHistory(ctx, updated)
        return updated
    }

    fun removeSearchHistory(ctx: Context, type: String, id: String): List<SearchHistoryEntry> {
        val updated = getSearchHistory(ctx).filterNot { it.type == type && it.id == id }
        saveSearchHistory(ctx, updated)
        return updated
    }

    fun clearSearchHistory(ctx: Context) {
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().remove(KEY_SEARCH_HISTORY).apply()
    }

    private fun isAiGeneratedTrack(tr: JSONObject): Boolean {
        if (tr.optBoolean("generatedByAi", false) || tr.optBoolean("isAi", false) || tr.optBoolean("aiGenerated", false)) {
            return true
        }
        val disclaimers = tr.optJSONArray("disclaimers")
        if (disclaimers != null) {
            for (i in 0 until disclaimers.length()) {
                val d = disclaimers.optString(i, "").lowercase()
                if (d.contains("ai") || d.contains("neuro") || d.contains("generated")) return true
            }
        }
        val source = tr.optString("trackSource", "").lowercase()
        if (source.contains("ai") || source.contains("neuro")) return true
        return false
    }

    fun saveToken(ctx: Context, newToken: String) {
        token = newToken.trim()
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putString(KEY_TOKEN, token).apply()
    }

    fun logout(ctx: Context) {
        token = null
        uid = 0L
        userLogin = ""
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().remove(KEY_TOKEN).apply()
    }

    private fun reqBuilder(path: String): Request.Builder {
        val url = if (path.startsWith("http")) path else "$BASE$path"
        val b = Request.Builder()
            .url(url)
            .header("User-Agent", "Yandex-Music-API")
            .header("X-Yandex-Music-Client", "YandexMusicAndroid/24023621")
        token?.let { b.header("Authorization", "OAuth $it") }
        return b
    }

    suspend fun fetchAccount(): Boolean = withContext(Dispatchers.IO) {
        runCatching {
            val resp = client.newCall(reqBuilder("/account/status").build()).execute()
            val body = resp.use { if (!it.isSuccessful) return@withContext false; it.body?.string() ?: "" }
            val acc = JSONObject(body).optJSONObject("result")?.optJSONObject("account") ?: return@withContext false
            uid = acc.optLong("uid", 0L)
            userLogin = acc.optString("login", "")
            uid > 0L
        }.getOrDefault(false)
    }

    @Volatile var waveSessionId: String? = null
        private set
    @Volatile var waveBatchId: String? = null
        private set

    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()

    private fun getWaveHistory(): List<String> {
        val ctx = appCtx ?: return emptyList()
        val raw = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY_WAVE_HISTORY, "") ?: ""
        if (raw.isBlank()) return emptyList()
        return raw.split(",").filter { it.isNotBlank() }
    }

    fun recordWavePlayed(trackId: String) {
        val ctx = appCtx ?: return
        val clean = trackId.trim()
        if (clean.isBlank()) return
        val updated = (listOf(clean) + getWaveHistory().filterNot { it == clean }).take(60)
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putString(KEY_WAVE_HISTORY, updated.joinToString(",")).apply()
    }

    suspend fun startWaveSession(stationId: String = "user:onyourwave"): List<TrackItem> = withContext(Dispatchers.IO) {
        val seedsArr = JSONArray()
        stationId.split(",").map { it.trim() }.filter { it.isNotBlank() }.forEach { seedsArr.put(it) }
        if (seedsArr.length() == 0) seedsArr.put("user:onyourwave")
        val primarySeed = seedsArr.optString(0, "user:onyourwave")

        runCatching {
            val payload = JSONObject()
                .put("seeds", seedsArr)
                .put("includeTracksInResponse", true)
                .put("includeWaveModel", true)
                .put("interactiveCrystal", true)
                .toString()
            val resp = client.newCall(
                reqBuilder("/rotor/session/new")
                    .post(payload.toRequestBody(jsonMediaType))
                    .build()
            ).execute()
            val body = resp.use { if (!it.isSuccessful) return@withContext getWaveTracksLegacy(primarySeed); it.body?.string() ?: "" }
            val res = JSONObject(body).optJSONObject("result") ?: return@withContext getWaveTracksLegacy(primarySeed)
            waveSessionId = res.optString("radioSessionId", "").ifEmpty { null }
            waveBatchId = res.optString("batchId", "").ifEmpty { null }

            // Notify Rotor that radio session started so server advances recommendations
            sendWaveFeedback("radioStarted", "", 0.0, from = "mobile-radio-$primarySeed")

            val seq = res.optJSONArray("sequence") ?: return@withContext emptyList()
            val out = ArrayList<TrackItem>(seq.length())
            val fallback = ArrayList<TrackItem>(seq.length())
            for (i in 0 until seq.length()) {
                val tr = seq.optJSONObject(i)?.optJSONObject("track") ?: continue
                val parsed = parseTrack(tr)?.let { FckCensorEngine.applySpoof(it) } ?: continue
                fallback.add(parsed)
                if (!skipAiTracks || !isAiGeneratedTrack(tr)) {
                    out.add(parsed)
                }
            }
            val baseList = if (out.isNotEmpty()) out else fallback
            val recentHistory = getWaveHistory().toHashSet()
            val fresh = baseList.filter { it.id !in recentHistory }
            if (fresh.size >= 3) {
                fresh
            } else if (waveSessionId != null && baseList.isNotEmpty()) {
                // Advance session past already-heard tracks so every launch feels fresh
                val nextBatch = getNextWaveTracks(baseList.map { it.id }, stationId)
                val combined = (fresh + nextBatch.filter { it.id !in recentHistory }).distinctBy { it.id }
                if (combined.isNotEmpty()) combined else (fresh + nextBatch + baseList).distinctBy { it.id }
            } else {
                baseList.shuffled()
            }
        }.getOrElse { getWaveTracksLegacy(primarySeed) }
    }

    suspend fun getNextWaveTracks(recentTrackIds: List<String>, stationId: String = "user:onyourwave"): List<TrackItem> = withContext(Dispatchers.IO) {
        val sid = waveSessionId ?: return@withContext startWaveSession(stationId)
        runCatching {
            val qArr = JSONArray()
            recentTrackIds.takeLast(10).forEach { qArr.put(it) }
            val payload = JSONObject().put("queue", qArr).toString()
            val resp = client.newCall(
                reqBuilder("/rotor/session/$sid/tracks")
                    .post(payload.toRequestBody(jsonMediaType))
                    .build()
            ).execute()
            val body = resp.use { if (!it.isSuccessful) return@withContext startWaveSession(stationId); it.body?.string() ?: "" }
            val res = JSONObject(body).optJSONObject("result") ?: return@withContext emptyList()
            res.optString("batchId", "").takeIf { it.isNotEmpty() }?.let { waveBatchId = it }
            val seq = res.optJSONArray("sequence") ?: return@withContext emptyList()
            val out = ArrayList<TrackItem>(seq.length())
            val fallback = ArrayList<TrackItem>(seq.length())
            for (i in 0 until seq.length()) {
                val tr = seq.optJSONObject(i)?.optJSONObject("track") ?: continue
                val parsed = parseTrack(tr)?.let { FckCensorEngine.applySpoof(it) } ?: continue
                fallback.add(parsed)
                if (!skipAiTracks || !isAiGeneratedTrack(tr)) {
                    out.add(parsed)
                }
            }
            if (out.isNotEmpty()) out else fallback
        }.getOrDefault(emptyList())
    }

    suspend fun sendWaveFeedback(
        type: String,
        trackId: String,
        totalPlayedSeconds: Double = 0.0,
        from: String? = null
    ) = withContext(Dispatchers.IO) {
        val sid = waveSessionId ?: return@withContext
        runCatching {
            val event = JSONObject()
                .put("type", type)
                .put("timestamp", Instant.now().toString())
            if (trackId.isNotBlank()) {
                event.put("trackId", trackId)
            }
            if (!from.isNullOrBlank()) {
                event.put("from", from)
            }
            if (totalPlayedSeconds > 0.0) {
                event.put("totalPlayedSeconds", totalPlayedSeconds)
            }
            val payload = JSONObject().put("event", event)
            waveBatchId?.let { payload.put("batchId", it) }
            client.newCall(
                reqBuilder("/rotor/session/$sid/feedback")
                    .post(payload.toString().toRequestBody(jsonMediaType))
                    .build()
            ).execute().close()
        }
    }

    suspend fun getWaveTracks(
        stationId: String = "user:onyourwave",
        lastTrackId: String? = null
    ): List<TrackItem> {
        return if (lastTrackId.isNullOrBlank()) startWaveSession(stationId)
        else getNextWaveTracks(listOf(lastTrackId), stationId)
    }

    private suspend fun getWaveTracksLegacy(stationId: String): List<TrackItem> = withContext(Dispatchers.IO) {
        runCatching {
            val lastPlayed = getWaveHistory().firstOrNull()
            val query = if (!lastPlayed.isNullOrBlank()) "?queue=$lastPlayed" else ""
            val resp = client.newCall(reqBuilder("/rotor/station/$stationId/tracks$query").build()).execute()
            val body = resp.use { if (!it.isSuccessful) return@withContext emptyList(); it.body?.string() ?: "" }
            val seq = JSONObject(body).optJSONObject("result")?.optJSONArray("sequence") ?: return@withContext emptyList()
            val out = ArrayList<TrackItem>(seq.length())
            for (i in 0 until seq.length()) {
                val tr = seq.optJSONObject(i)?.optJSONObject("track") ?: continue
                parseTrack(tr)?.let { out.add(FckCensorEngine.applySpoof(it)) }
            }
            val history = getWaveHistory().toHashSet()
            val fresh = out.filter { it.id !in history }
            if (fresh.isNotEmpty()) fresh else out.shuffled()
        }.getOrDefault(emptyList())
    }

    data class SearchBundle(
        val tracks: List<TrackItem>,
        val albums: List<AlbumItem>,
        val artists: List<ArtistItem>
    )

    suspend fun searchAll(query: String): SearchBundle = withContext(Dispatchers.IO) {
        if (query.isBlank()) return@withContext SearchBundle(emptyList(), emptyList(), emptyList())
        runCatching {
            val q = URLEncoder.encode(query.trim(), "UTF-8")
            val resp = client.newCall(reqBuilder("/search?type=all&text=$q&page=0").build()).execute()
            val body = resp.use { if (!it.isSuccessful) return@withContext SearchBundle(emptyList(), emptyList(), emptyList()); it.body?.string() ?: "" }
            val result = JSONObject(body).optJSONObject("result") ?: return@withContext SearchBundle(emptyList(), emptyList(), emptyList())

            val tracksArr = result.optJSONObject("tracks")?.optJSONArray("results")
            val tracks = ArrayList<TrackItem>()
            if (tracksArr != null) {
                for (i in 0 until tracksArr.length()) {
                    val tr = tracksArr.optJSONObject(i) ?: continue
                    parseTrack(tr)?.let { tracks.add(FckCensorEngine.applySpoof(it)) }
                }
            }

            val albumsArr = result.optJSONObject("albums")?.optJSONArray("results")
            val albums = ArrayList<AlbumItem>()
            if (albumsArr != null) {
                for (i in 0 until albumsArr.length()) {
                    val alb = albumsArr.optJSONObject(i) ?: continue
                    val id = alb.optLong("id", 0L)
                    if (id <= 0L) continue
                    val title = alb.optString("title", "Альбом")
                    val artistsArr = alb.optJSONArray("artists")
                    val artist = if (artistsArr != null && artistsArr.length() > 0) {
                        (0 until artistsArr.length()).mapNotNull { idx ->
                            artistsArr.optJSONObject(idx)?.optString("name")?.takeIf { it.isNotBlank() }
                        }.joinToString(", ")
                    } else ""
                    val coverUri = alb.optString("coverUri", "")
                    val coverUrl = if (coverUri.isNotBlank()) "https://${coverUri.replace("%%", "400x400")}" else null
                    val trackCount = alb.optInt("trackCount", 0)
                    albums.add(AlbumItem(id = id, title = title, artist = artist, coverUrl = coverUrl, trackCount = trackCount))
                }
            }

            val artistsArr = result.optJSONObject("artists")?.optJSONArray("results")
            val artists = ArrayList<ArtistItem>()
            if (artistsArr != null) {
                for (i in 0 until artistsArr.length()) {
                    val art = artistsArr.optJSONObject(i) ?: continue
                    val id = art.optLong("id", 0L)
                    if (id <= 0L) continue
                    val name = art.optString("name", "Исполнитель")
                    val coverUri = art.optJSONObject("cover")?.optString("uri", "") ?: ""
                    val coverUrl = if (coverUri.isNotBlank()) "https://${coverUri.replace("%%", "400x400")}" else null
                    artists.add(ArtistItem(id = id, name = name, coverUrl = coverUrl))
                }
            }
            SearchBundle(tracks, albums, artists)
        }.getOrDefault(SearchBundle(emptyList(), emptyList(), emptyList()))
    }

    suspend fun getArtistBriefInfo(artistId: Long): ArtistBriefInfo? = withContext(Dispatchers.IO) {
        runCatching {
            val resp = client.newCall(reqBuilder("/artists/$artistId/brief-info").build()).execute()
            val body = resp.use { if (!it.isSuccessful) return@withContext null; it.body?.string() ?: "" }
            val res = JSONObject(body).optJSONObject("result") ?: return@withContext null

            val artObj = res.optJSONObject("artist")
            val artName = artObj?.optString("name", "Исполнитель") ?: "Исполнитель"
            val artCoverUri = artObj?.optJSONObject("cover")?.optString("uri", "") ?: ""
            val artCover = if (artCoverUri.isNotBlank()) "https://${artCoverUri.replace("%%", "400x400")}" else null
            val artist = ArtistItem(artistId, artName, artCover)

            val popTracks = ArrayList<TrackItem>()
            val popArr = res.optJSONArray("popularTracks")
            if (popArr != null) {
                for (i in 0 until popArr.length()) {
                    val tr = popArr.optJSONObject(i) ?: continue
                    parseTrack(tr)?.let { popTracks.add(FckCensorEngine.applySpoof(it)) }
                }
            }

            fun parseAlbumObj(alb: JSONObject): AlbumItem? {
                val id = alb.optLong("id", 0L)
                if (id <= 0L) return null
                val title = alb.optString("title", "Релиз")
                val year = alb.optInt("year", 0)
                val type = alb.optString("type", "")
                val sub = buildString {
                    if (year > 0) append(year)
                    if (type.equals("single", ignoreCase = true)) {
                        if (isNotEmpty()) append(" · ")
                        append("Сингл")
                    }
                }.ifBlank { artName }
                val coverUri = alb.optString("coverUri", "")
                val coverUrl = if (coverUri.isNotBlank()) "https://${coverUri.replace("%%", "400x400")}" else null
                val trackCount = alb.optInt("trackCount", 0)
                return AlbumItem(id = id, title = title, artist = sub, trackCount = trackCount, coverUrl = coverUrl)
            }

            val allReleases = ArrayList<Pair<Int, AlbumItem>>()
            val fullAlbums = ArrayList<AlbumItem>()
            val albumsArr = res.optJSONArray("albums")
            if (albumsArr != null) {
                for (i in 0 until albumsArr.length()) {
                    val alb = albumsArr.optJSONObject(i) ?: continue
                    val parsed = parseAlbumObj(alb) ?: continue
                    val year = alb.optInt("year", 0)
                    val type = alb.optString("type", "")
                    allReleases.add(year to parsed)
                    if (!type.equals("single", ignoreCase = true)) {
                        fullAlbums.add(parsed)
                    }
                }
            }
            val recentReleases = allReleases
                .sortedByDescending { it.first }
                .map { it.second }
                .take(10)

            val playlists = ArrayList<PlaylistItem>()
            val plArr = res.optJSONArray("playlists")
            if (plArr != null) {
                for (i in 0 until plArr.length()) {
                    val pl = plArr.optJSONObject(i) ?: continue
                    val uid = pl.optLong("uid", 0L)
                    val kind = pl.optInt("kind", 0)
                    if (uid <= 0L || kind <= 0) continue
                    val title = pl.optString("title", "Плейлист")
                    val trackCount = pl.optInt("trackCount", 0)
                    val coverUri = pl.optJSONObject("cover")?.optString("uri", "")
                        ?: pl.optString("ogImage", "")
                    val coverUrl = if (coverUri.isNotBlank()) "https://${coverUri.replace("%%", "400x400")}" else null
                    playlists.add(PlaylistItem(uid = uid, kind = kind, title = title, trackCount = trackCount, coverUrl = coverUrl))
                }
            }

            ArtistBriefInfo(
                artist = artist,
                popularTracks = popTracks,
                recentReleases = recentReleases,
                albums = if (fullAlbums.isNotEmpty()) fullAlbums else recentReleases,
                playlists = playlists
            )
        }.getOrNull()
    }

    suspend fun getArtistTracks(artistId: Long): List<TrackItem> = withContext(Dispatchers.IO) {
        runCatching {
            val resp = client.newCall(reqBuilder("/artists/$artistId/tracks?page=0&page-size=50").build()).execute()
            val body = resp.use { if (!it.isSuccessful) return@withContext emptyList(); it.body?.string() ?: "" }
            val arr = JSONObject(body).optJSONObject("result")?.optJSONArray("tracks") ?: return@withContext emptyList()
            val out = ArrayList<TrackItem>(arr.length())
            for (i in 0 until arr.length()) {
                val tr = arr.optJSONObject(i) ?: continue
                parseTrack(tr)?.let { out.add(FckCensorEngine.applySpoof(it)) }
            }
            out
        }.getOrDefault(emptyList())
    }

    suspend fun searchTracks(query: String): List<TrackItem> = withContext(Dispatchers.IO) {
        if (query.isBlank()) return@withContext emptyList()
        runCatching {
            val q = URLEncoder.encode(query.trim(), "UTF-8")
            val resp = client.newCall(reqBuilder("/search?type=track&text=$q&page=0").build()).execute()
            val body = resp.use { if (!it.isSuccessful) return@withContext emptyList(); it.body?.string() ?: "" }
            val results = JSONObject(body)
                .optJSONObject("result")
                ?.optJSONObject("tracks")
                ?.optJSONArray("results") ?: return@withContext emptyList()
            val out = ArrayList<TrackItem>(results.length())
            for (i in 0 until results.length()) {
                val tr = results.optJSONObject(i) ?: continue
                parseTrack(tr)?.let { out.add(FckCensorEngine.applySpoof(it)) }
            }
            out
        }.getOrDefault(emptyList())
    }

    suspend fun toggleLikeTrack(trackId: String, like: Boolean): Boolean = withContext(Dispatchers.IO) {
        if (uid <= 0L) fetchAccount()
        if (uid <= 0L) return@withContext false
        runCatching {
            val action = if (like) "add-multiple" else "remove"
            val form = FormBody.Builder()
                .add("track-ids", trackId.substringBefore(':'))
                .build()
            val resp = client.newCall(
                reqBuilder("/users/$uid/likes/tracks/$action")
                    .post(form)
                    .build()
            ).execute()
            val ok = resp.use { it.isSuccessful }
            if (ok && like) {
                sendWaveFeedback("like", trackId)
            }
            ok
        }.getOrDefault(false)
    }

    suspend fun dislikeTrack(trackId: String): Boolean = withContext(Dispatchers.IO) {
        if (uid <= 0L) fetchAccount()
        if (uid <= 0L) return@withContext false
        runCatching {
            val form = FormBody.Builder()
                .add("track-ids", trackId.substringBefore(':'))
                .build()
            val resp = client.newCall(
                reqBuilder("/users/$uid/dislikes/tracks/add-multiple")
                    .post(form)
                    .build()
            ).execute()
            val ok = resp.use { it.isSuccessful }
            if (ok) {
                sendWaveFeedback("dislike", trackId)
            }
            ok
        }.getOrDefault(false)
    }

    suspend fun getLikedArtists(): List<ArtistItem> = withContext(Dispatchers.IO) {
        if (uid <= 0L) fetchAccount()
        if (uid <= 0L) return@withContext emptyList()
        runCatching {
            val resp = client.newCall(reqBuilder("/users/$uid/likes/artists").build()).execute()
            val body = resp.use { if (!it.isSuccessful) return@withContext emptyList(); it.body?.string() ?: "" }
            val arr = JSONObject(body).optJSONArray("result") ?: return@withContext emptyList()
            val out = ArrayList<ArtistItem>(arr.length())
            for (i in 0 until arr.length()) {
                val art = arr.optJSONObject(i) ?: continue
                val id = art.optLong("id", 0L)
                if (id <= 0L) continue
                val name = art.optString("name", "Исполнитель")
                val coverUri = art.optJSONObject("cover")?.optString("uri", "") ?: ""
                val coverUrl = if (coverUri.isNotBlank()) "https://${coverUri.replace("%%", "400x400")}" else null
                out.add(ArtistItem(id = id, name = name, coverUrl = coverUrl))
            }
            out
        }.getOrDefault(emptyList())
    }

    suspend fun toggleLikeArtist(artistId: Long, like: Boolean): Boolean = withContext(Dispatchers.IO) {
        if (uid <= 0L) fetchAccount()
        if (uid <= 0L) return@withContext false
        runCatching {
            val action = if (like) "add-multiple" else "remove"
            val form = FormBody.Builder()
                .add("artist-ids", artistId.toString())
                .build()
            client.newCall(
                reqBuilder("/users/$uid/likes/artists/$action")
                    .post(form)
                    .build()
            ).execute().use { it.isSuccessful }
        }.getOrDefault(false)
    }

    suspend fun toggleLikeAlbum(albumId: Long, like: Boolean): Boolean = withContext(Dispatchers.IO) {
        if (uid <= 0L) fetchAccount()
        if (uid <= 0L) return@withContext false
        runCatching {
            val action = if (like) "add-multiple" else "remove"
            val form = FormBody.Builder()
                .add("album-ids", albumId.toString())
                .build()
            client.newCall(
                reqBuilder("/users/$uid/likes/albums/$action")
                    .post(form)
                    .build()
            ).execute().use { it.isSuccessful }
        }.getOrDefault(false)
    }

    fun getLocalLikedTracks(): List<TrackItem> {
        val ctx = appCtx ?: return emptyList()
        val raw = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY_LOCAL_LIKES, "") ?: ""
        if (raw.isBlank()) return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            val out = ArrayList<TrackItem>(arr.length())
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                out.add(
                    FckCensorEngine.applySpoof(
                        TrackItem(
                            id = o.optString("id", ""),
                            title = o.optString("title", ""),
                            artist = o.optString("artist", ""),
                            coverUrl = o.optString("coverUrl", "").ifBlank { null },
                            durationMs = o.optLong("durationMs", 0L),
                            artistId = o.optLong("artistId", 0L).takeIf { it > 0L }
                        )
                    )
                )
            }
            out
        }.getOrDefault(emptyList())
    }

    fun setLocalLike(track: TrackItem, like: Boolean) {
        val ctx = appCtx ?: return
        val current = getLocalLikedTracks().filterNot { it.id.substringBefore(':') == track.id.substringBefore(':') }
        val updated = if (like) listOf(track) + current else current
        val arr = JSONArray()
        updated.forEach { t ->
            arr.put(
                JSONObject()
                    .put("id", t.id)
                    .put("title", t.title)
                    .put("artist", t.artist)
                    .put("coverUrl", t.coverUrl ?: "")
                    .put("durationMs", t.durationMs)
                    .put("artistId", t.artistId ?: 0L)
            )
        }
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putString(KEY_LOCAL_LIKES, arr.toString()).apply()
    }

    suspend fun getLikedTracks(): List<TrackItem> = withContext(Dispatchers.IO) {
        if (uid <= 0L) fetchAccount()
        val local = getLocalLikedTracks()
        if (uid <= 0L) return@withContext local
        runCatching {
            val resp = client.newCall(reqBuilder("/users/$uid/likes/tracks").build()).execute()
            val body = resp.use { if (!it.isSuccessful) return@withContext local; it.body?.string() ?: "" }
            val arr = JSONObject(body)
                .optJSONObject("result")
                ?.optJSONObject("library")
                ?.optJSONArray("tracks") ?: return@withContext local
            val ids = ArrayList<String>(arr.length())
            for (i in 0 until arr.length()) {
                val id = arr.optJSONObject(i)?.optString("id", "") ?: ""
                if (id.isNotEmpty()) ids.add(id)
            }
            val remote = ArrayList<TrackItem>(ids.size)
            for (chunk in ids.chunked(150)) {
                remote.addAll(fetchTracksByIds(chunk))
            }
            val remoteIds = remote.map { it.id.substringBefore(':') }.toSet()
            val extraLocal = local.filter { it.id.substringBefore(':') !in remoteIds }
            extraLocal + remote
        }.getOrDefault(local)
    }

    suspend fun fetchTracksByIds(ids: List<String>): List<TrackItem> = withContext(Dispatchers.IO) {
        runCatching {
            val form = FormBody.Builder()
                .add("track-ids", ids.joinToString(","))
                .add("with-positions", "false")
                .build()
            val resp = client.newCall(reqBuilder("/tracks").post(form).build()).execute()
            val body = resp.use { if (!it.isSuccessful) return@withContext emptyList(); it.body?.string() ?: "" }
            val arr = JSONObject(body).optJSONArray("result") ?: return@withContext emptyList()
            val out = ArrayList<TrackItem>(arr.length())
            for (i in 0 until arr.length()) {
                val tr = arr.optJSONObject(i) ?: continue
                parseTrack(tr)?.let { out.add(FckCensorEngine.applySpoof(it)) }
            }
            out
        }.getOrDefault(emptyList())
    }

    suspend fun getPlaylists(): List<PlaylistItem> = withContext(Dispatchers.IO) {
        if (uid <= 0L) fetchAccount()
        if (uid <= 0L) return@withContext emptyList()
        val out = ArrayList<PlaylistItem>()
        val seen = HashSet<String>()

        fun addPlaylistObj(o: JSONObject, defaultUid: Long) {
            val pUid = o.optLong("uid", defaultUid)
            val kind = o.optInt("kind", 0)
            if (kind <= 0) return
            val key = "$pUid:$kind"
            if (!seen.add(key)) return
            val coverUri = o.optJSONObject("cover")?.optString("uri", "")
                ?.ifBlank { o.optString("ogImage", "") }
                ?: o.optString("ogImage", "")
            out.add(
                PlaylistItem(
                    uid = pUid,
                    kind = kind,
                    title = o.optString("title", "Плейлист"),
                    trackCount = o.optInt("trackCount", 0),
                    coverUrl = FckCensorEngine.formatCover(coverUri)
                )
            )
        }

        // 1. User's own Yandex Music playlists
        runCatching {
            val resp = client.newCall(reqBuilder("/users/$uid/playlists/list").build()).execute()
            val body = resp.use { if (!it.isSuccessful) "" else it.body?.string() ?: "" }
            val arr = JSONObject(body).optJSONArray("result")
            if (arr != null) {
                for (i in 0 until arr.length()) {
                    arr.optJSONObject(i)?.let { addPlaylistObj(it, uid) }
                }
            }
        }

        // 2. Liked Yandex Music playlists
        runCatching {
            val resp = client.newCall(reqBuilder("/users/$uid/likes/playlists").build()).execute()
            val body = resp.use { if (!it.isSuccessful) "" else it.body?.string() ?: "" }
            val arr = JSONObject(body).optJSONArray("result")
            if (arr != null) {
                for (i in 0 until arr.length()) {
                    val pl = arr.optJSONObject(i)?.optJSONObject("playlist") ?: continue
                    addPlaylistObj(pl, pl.optLong("uid", uid))
                }
            }
        }

        out
    }

    suspend fun createYandexPlaylist(title: String, visibility: String = "public"): PlaylistItem? = withContext(Dispatchers.IO) {
        if (uid <= 0L) fetchAccount()
        if (uid <= 0L) return@withContext null
        runCatching {
            val form = FormBody.Builder()
                .add("title", title.trim())
                .add("visibility", visibility)
                .build()
            val resp = client.newCall(reqBuilder("/users/$uid/playlists/create").post(form).build()).execute()
            val body = resp.use { if (!it.isSuccessful) return@withContext null; it.body?.string() ?: "" }
            val res = JSONObject(body).optJSONObject("result") ?: return@withContext null
            PlaylistItem(
                uid = res.optLong("uid", uid),
                kind = res.optInt("kind", 0),
                title = res.optString("title", title),
                trackCount = res.optInt("trackCount", 0),
                coverUrl = null
            )
        }.getOrNull()
    }

    suspend fun addTracksToYandexPlaylist(kind: Int, tracks: List<TrackItem>): Boolean = withContext(Dispatchers.IO) {
        if (uid <= 0L) fetchAccount()
        if (uid <= 0L || kind <= 0 || tracks.isEmpty()) return@withContext false
        runCatching {
            // Fetch latest playlist revision required by Yandex Music API
            val infoResp = client.newCall(reqBuilder("/users/$uid/playlists/$kind").build()).execute()
            val infoBody = infoResp.use { if (!it.isSuccessful) return@withContext false; it.body?.string() ?: "" }
            val revision = JSONObject(infoBody).optJSONObject("result")?.optInt("revision", 1) ?: 1

            val tracksJson = JSONArray()
            tracks.forEach { tr ->
                val cleanId = tr.id.substringBefore(':')
                val albId = tr.id.substringAfter(':', "")
                val obj = JSONObject().put("id", cleanId)
                if (albId.isNotBlank()) obj.put("albumId", albId)
                tracksJson.put(obj)
            }
            val diff = JSONArray().put(
                JSONObject()
                    .put("op", "insert")
                    .put("at", 0)
                    .put("tracks", tracksJson)
            ).toString()

            val form = FormBody.Builder()
                .add("diff", diff)
                .add("revision", revision.toString())
                .build()
            val resp = client.newCall(reqBuilder("/users/$uid/playlists/$kind/change").post(form).build()).execute()
            resp.use { it.isSuccessful }
        }.getOrDefault(false)
    }

    suspend fun getLikedAlbums(): List<AlbumItem> = withContext(Dispatchers.IO) {
        if (uid <= 0L) fetchAccount()
        if (uid <= 0L) return@withContext emptyList()
        runCatching {
            val resp = client.newCall(reqBuilder("/users/$uid/likes/albums").build()).execute()
            val body = resp.use { if (!it.isSuccessful) return@withContext emptyList(); it.body?.string() ?: "" }
            val arr = JSONObject(body).optJSONArray("result") ?: return@withContext emptyList()
            val ids = (0 until minOf(arr.length(), 40)).mapNotNull { arr.optJSONObject(it)?.optString("id")?.takeIf { s -> s.isNotEmpty() } }
            if (ids.isEmpty()) return@withContext emptyList()
            val form = FormBody.Builder().add("album-ids", ids.joinToString(",")).build()
            val r2 = client.newCall(reqBuilder("/albums").post(form).build()).execute()
            val b2 = r2.use { if (!it.isSuccessful) return@withContext emptyList(); it.body?.string() ?: "" }
            val a2 = JSONObject(b2).optJSONArray("result") ?: return@withContext emptyList()
            val out = ArrayList<AlbumItem>(a2.length())
            for (i in 0 until a2.length()) {
                val o = a2.optJSONObject(i) ?: continue
                val artists = o.optJSONArray("artists")
                val artistName = if (artists != null && artists.length() > 0) {
                    (0 until artists.length()).mapNotNull { artists.optJSONObject(it)?.optString("name") }.joinToString(", ")
                } else ""
                val cover = o.optString("coverUri", "").ifEmpty { o.optString("ogImage", "") }
                out.add(
                    AlbumItem(
                        id = o.optLong("id", 0L),
                        title = o.optString("title", "Альбом"),
                        artist = artistName,
                        trackCount = o.optInt("trackCount", 0),
                        coverUrl = FckCensorEngine.formatCover(cover)
                    )
                )
            }
            out
        }.getOrDefault(emptyList())
    }

    suspend fun getAlbumTracks(albumId: Long): List<TrackItem> = withContext(Dispatchers.IO) {
        runCatching {
            val resp = client.newCall(reqBuilder("/albums/$albumId/with-tracks").build()).execute()
            val body = resp.use { if (!it.isSuccessful) return@withContext emptyList(); it.body?.string() ?: "" }
            val resObj = JSONObject(body).optJSONObject("result")
            val albumCoverFallback = FckCensorEngine.getAlbumCover(albumId)
                ?: resObj?.optString("coverUri", "")?.takeIf { it.isNotEmpty() }?.let { FckCensorEngine.formatCover(it) }
            val vols = resObj?.optJSONArray("volumes")
            val byId = LinkedHashMap<String, TrackItem>()
            if (vols != null) {
                for (v in 0 until vols.length()) {
                    val vol = vols.optJSONArray(v) ?: continue
                    for (t in 0 until vol.length()) {
                        val tr = vol.optJSONObject(t) ?: continue
                        parseTrack(tr)?.let {
                            val spoofed = FckCensorEngine.applySpoof(it)
                            val withCover = if (spoofed.coverUrl.isNullOrBlank() && albumCoverFallback != null) {
                                spoofed.copy(coverUrl = albumCoverFallback)
                            } else spoofed
                            byId[withCover.id.substringBefore(':')] = withCover
                        }
                    }
                }
            }
            // Restore deleted tracks in this album from FckCensor list_v2.json `albums[albumId].volumes`
            val fckIds = FckCensorEngine.getAlbumTrackIds(albumId)
            if (fckIds.isNotEmpty()) {
                val missingIds = fckIds.filter { it.substringBefore(':') !in byId }
                if (missingIds.isNotEmpty()) {
                    val fetched = fetchTracksByIds(missingIds)
                    for (tr in fetched) {
                        val withCover = if (tr.coverUrl.isNullOrBlank() && albumCoverFallback != null) {
                            tr.copy(coverUrl = albumCoverFallback)
                        } else tr
                        byId[withCover.id.substringBefore(':')] = withCover
                    }
                }
                val ordered = ArrayList<TrackItem>(fckIds.size)
                val seen = HashSet<String>()
                for (fid in fckIds) {
                    val clean = fid.substringBefore(':')
                    byId[clean]?.let {
                        ordered.add(it)
                        seen.add(clean)
                    }
                }
                for ((k, v) in byId) {
                    if (k !in seen) ordered.add(v)
                }
                return@withContext ordered
            }
            byId.values.toList()
        }.getOrDefault(emptyList())
    }

    suspend fun getPlaylistTracks(pUid: Long, kind: Int): List<TrackItem> = withContext(Dispatchers.IO) {
        runCatching {
            val resp = client.newCall(reqBuilder("/users/$pUid/playlists/$kind").build()).execute()
            val body = resp.use { if (!it.isSuccessful) return@withContext emptyList(); it.body?.string() ?: "" }
            val arr = JSONObject(body).optJSONObject("result")?.optJSONArray("tracks") ?: return@withContext emptyList()
            val out = ArrayList<TrackItem>(arr.length())
            for (i in 0 until arr.length()) {
                val tr = arr.optJSONObject(i)?.optJSONObject("track") ?: continue
                parseTrack(tr)?.let { out.add(FckCensorEngine.applySpoof(it)) }
            }
            out
        }.getOrDefault(emptyList())
    }

    suspend fun resolveAudioUrl(trackId: String): String? = withContext(Dispatchers.IO) {
        // 1. FckCensor priority (local user spoof -> remote list_v2.json)
        FckCensorEngine.getAudioUrl(trackId)?.let { return@withContext it }

        // 2. Official Yandex Music download-info -> XML -> MD5 signed MP3 URL
        runCatching {
            val resp = client.newCall(reqBuilder("/tracks/$trackId/download-info").build()).execute()
            val body = resp.use { if (!it.isSuccessful) return@withContext null; it.body?.string() ?: "" }
            val arr = JSONObject(body).optJSONArray("result") ?: return@withContext null
            val candidates = ArrayList<Pair<Int, String>>()
            for (i in 0 until arr.length()) {
                val item = arr.optJSONObject(i) ?: continue
                val codec = item.optString("codec", "")
                val br = item.optInt("bitrateInKbps", 0)
                val url = item.optString("downloadInfoUrl", "")
                if (url.isNotEmpty() && codec == "mp3") {
                    candidates.add(br to url)
                }
            }
            val bestUrl = when {
                candidates.isEmpty() -> (0 until arr.length()).firstNotNullOfOrNull {
                    arr.optJSONObject(it)?.optString("downloadInfoUrl")?.takeIf { u -> u.isNotEmpty() }
                }
                audioQuality == 1 -> candidates.minByOrNull { it.first }?.second
                audioQuality == 2 -> candidates.minByOrNull { kotlin.math.abs(it.first - 192) }?.second
                else -> candidates.maxByOrNull { it.first }?.second
            }
            val infoUrl = bestUrl ?: return@withContext null
            val xml = client.newCall(Request.Builder().url(infoUrl).build()).execute().use {
                if (!it.isSuccessful) return@withContext null
                it.body?.string() ?: return@withContext null
            }
            val host = extractXmlTag(xml, "host") ?: return@withContext null
            val path = extractXmlTag(xml, "path") ?: return@withContext null
            val ts = extractXmlTag(xml, "ts") ?: return@withContext null
            val s = extractXmlTag(xml, "s") ?: return@withContext null
            val sign = md5(SIGN_SALT + path.drop(1) + s)
            "https://$host/get-mp3/$sign/$ts$path"
        }.getOrNull()
    }

    suspend fun fetchSyncedLyrics(artist: String, title: String, trackId: String): List<LyricLine> = withContext(Dispatchers.IO) {
        val rawTitle = title
            .replace(Regex("""\s*[\(\[][^\)\]]*[\)\]]"""), "")
            .replace(Regex("""(?i)\b(unreleased|snippet|slowed|reverb|sped up|official audio|prod\.?.*)\b"""), "")
            .trim()
        val parsedArtistFromTitle = if (rawTitle.contains(" - ")) rawTitle.substringBefore(" - ").trim() else ""
        val parsedTitleOnly = if (rawTitle.contains(" - ")) rawTitle.substringAfter(" - ").trim() else rawTitle

        val cleanArtist = parsedArtistFromTitle.ifBlank {
            artist.replace("· SC", "")
                .substringBefore(",")
                .substringBefore("feat.")
                .substringBefore("ft.")
                .trim()
        }
        val cleanTitle = parsedTitleOnly.ifBlank { title.trim() }
        var plainFallback: List<LyricLine>? = null

        // 1a. Try LRCLIB exact match (/api/get)
        runCatching {
            val a = URLEncoder.encode(cleanArtist, "UTF-8")
            val t = URLEncoder.encode(title.trim(), "UTF-8")
            val url = "https://lrclib.net/api/get?artist_name=$a&track_name=$t"
            val req = Request.Builder().url(url).header("User-Agent", "Auralis/1.0").build()
            val body = client.newCall(req).execute().use { if (!it.isSuccessful) null else it.body?.string() }
            if (!body.isNullOrBlank()) {
                val obj = JSONObject(body)
                val synced = obj.optString("syncedLyrics", "")
                if (synced.isNotBlank()) {
                    val parsed = parseLrc(synced)
                    if (parsed.isNotEmpty()) return@withContext parsed
                }
                val plain = obj.optString("plainLyrics", "")
                if (plain.isNotBlank()) {
                    plainFallback = plain.lines().filter { it.isNotBlank() }.map { LyricLine(-1L, it.trim()) }
                }
            }
        }

        // 1b. Try LRCLIB fuzzy search (/api/search) — finds synced LRC even with "(feat. ...)" or slight title diffs
        runCatching {
            val q = URLEncoder.encode("$cleanArtist $cleanTitle", "UTF-8")
            val url = "https://lrclib.net/api/search?q=$q"
            val req = Request.Builder().url(url).header("User-Agent", "Auralis/1.0").build()
            val body = client.newCall(req).execute().use { if (!it.isSuccessful) null else it.body?.string() }
            if (!body.isNullOrBlank()) {
                val arr = JSONArray(body)
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val synced = obj.optString("syncedLyrics", "")
                    if (synced.isNotBlank()) {
                        val parsed = parseLrc(synced)
                        if (parsed.isNotEmpty()) return@withContext parsed
                    }
                    if (plainFallback == null) {
                        val plain = obj.optString("plainLyrics", "")
                        if (plain.isNotBlank()) {
                            plainFallback = plain.lines().filter { it.isNotBlank() }.map { LyricLine(-1L, it.trim()) }
                        }
                    }
                }
            }
        }

        if (!plainFallback.isNullOrEmpty()) return@withContext plainFallback!!

        // 1c. Try LRCLIB title-only search if artist name differed (e.g. SoundCloud uploader username)
        if (cleanTitle.length >= 3) {
            runCatching {
                val q = URLEncoder.encode(cleanTitle, "UTF-8")
                val url = "https://lrclib.net/api/search?q=$q"
                val req = Request.Builder().url(url).header("User-Agent", "Auralis/1.2").build()
                val body = client.newCall(req).execute().use { if (!it.isSuccessful) null else it.body?.string() }
                if (!body.isNullOrBlank()) {
                    val arr = JSONArray(body)
                    for (i in 0 until minOf(arr.length(), 5)) {
                        val obj = arr.optJSONObject(i) ?: continue
                        val synced = obj.optString("syncedLyrics", "")
                        if (synced.isNotBlank()) {
                            val parsed = parseLrc(synced)
                            if (parsed.isNotEmpty()) return@withContext parsed
                        }
                        if (plainFallback == null) {
                            val plain = obj.optString("plainLyrics", "")
                            if (plain.isNotBlank()) {
                                plainFallback = plain.lines().filter { it.isNotBlank() }.map { LyricLine(-1L, it.trim()) }
                            }
                        }
                    }
                }
            }
        }
        if (!plainFallback.isNullOrEmpty()) return@withContext plainFallback!!

        // 2. Fallback: Yandex Music supplement plain lyrics (only for Yandex track IDs)
        if (!trackId.startsWith("sc:") && !trackId.startsWith("local_")) {
            runCatching {
                val cleanId = trackId.substringBefore(':')
                val resp = client.newCall(reqBuilder("/tracks/$cleanId/supplement").build()).execute()
                val body = resp.use { if (!it.isSuccessful) "" else it.body?.string() ?: "" }
                val full = JSONObject(body).optJSONObject("result")?.optJSONObject("lyrics")?.optString("fullLyrics", "") ?: ""
                if (full.isNotBlank()) {
                    return@withContext full.lines().filter { it.isNotBlank() }.map { LyricLine(-1L, it.trim()) }
                }
            }
        }

        // 3. Fallback: lyrics.ovh public API
        if (cleanArtist.isNotBlank() && cleanTitle.isNotBlank()) {
            runCatching {
                val a = URLEncoder.encode(cleanArtist, "UTF-8").replace("+", "%20")
                val t = URLEncoder.encode(cleanTitle, "UTF-8").replace("+", "%20")
                val req = Request.Builder().url("https://api.lyrics.ovh/v1/$a/$t").header("User-Agent", "Auralis/1.2").build()
                val body = client.newCall(req).execute().use { if (!it.isSuccessful) "" else it.body?.string() ?: "" }
                val lyr = JSONObject(body).optString("lyrics", "")
                if (lyr.isNotBlank()) {
                    return@withContext lyr.lines().filter { it.isNotBlank() }.map { LyricLine(-1L, it.trim()) }
                }
            }
        }
        emptyList()
    }

    private fun parseLrc(lrc: String): List<LyricLine> {
        val regex = Regex("""\[(\d{1,2}):(\d{2})(?:\.(\d{1,3}))?](.*)""")
        val out = ArrayList<LyricLine>()
        for (raw in lrc.lines()) {
            val m = regex.find(raw) ?: continue
            val min = m.groupValues[1].toLongOrNull() ?: continue
            val sec = m.groupValues[2].toLongOrNull() ?: continue
            val fracStr = m.groupValues[3]
            val ms = when (fracStr.length) {
                1 -> fracStr.toLong() * 100
                2 -> fracStr.toLong() * 10
                3 -> fracStr.toLong()
                else -> 0L
            }
            val text = m.groupValues[4].trim()
            if (text.isNotEmpty()) {
                out.add(LyricLine(min * 60_000L + sec * 1_000L + ms, text))
            }
        }
        return out.sortedBy { it.timeMs }
    }

    private fun parseTrack(obj: JSONObject): TrackItem? {
        val id = obj.optString("id", "")
        if (id.isEmpty()) return null
        val title = obj.optString("title", "Без названия")
        val artists = obj.optJSONArray("artists")
        val artistNames = if (artists != null && artists.length() > 0) {
            (0 until artists.length()).mapNotNull { artists.optJSONObject(it)?.optString("name") }.joinToString(", ")
        } else "Неизвестный исполнитель"
        val firstArtistId = artists?.optJSONObject(0)?.optLong("id", 0L)?.takeIf { it > 0L }
        val genre = obj.optJSONArray("albums")?.optJSONObject(0)?.optString("genre", "") ?: ""
        val isExplicit = obj.optString("contentWarning", "").equals("explicit", ignoreCase = true) ||
            (obj.optJSONArray("disclaimers")?.let { arr ->
                (0 until arr.length()).any { arr.optString(it, "").equals("explicit", ignoreCase = true) }
            } == true)
        val cover = obj.optString("coverUri", "").ifEmpty { obj.optString("ogImage", "") }
        return TrackItem(
            id = id,
            title = title,
            artist = artistNames,
            coverUrl = FckCensorEngine.formatCover(cover),
            durationMs = obj.optLong("durationMs", 0L),
            artistId = firstArtistId,
            genre = genre,
            isExplicit = isExplicit
        )
    }

    private fun extractXmlTag(xml: String, tag: String): String? {
        val start = xml.indexOf("<$tag>")
        if (start < 0) return null
        val end = xml.indexOf("</$tag>", start)
        if (end < 0) return null
        return xml.substring(start + tag.length + 2, end)
    }

    private fun md5(input: String): String {
        val digest = MessageDigest.getInstance("MD5").digest(input.toByteArray())
        return digest.joinToString("") { "%02x".format(it) }
    }
}
