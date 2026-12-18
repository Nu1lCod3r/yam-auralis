package com.fckcensor.yam3.data

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

object FckCensorEngine {
    private const val LIST_URL = "https://raw.githubusercontent.com/Hazzz895/FckCensorData/main/list_v2.json"
    private const val REPORT_URL = "https://pzomqvgckpgkshxhpite.supabase.co/rest/v1/reported_tracks"
    private const val SUPABASE_KEY =
        "eyJhbGciOiJIUzI1NiIsInR5cCI6IkpXVCJ9.eyJpc3MiOiJzdXBhYmFzZSIsInJlZiI6InB6b21xdmdja3Bna3NoeGhwaXRlIiwicm9sZSI6ImFub24iLCJpYXQiOjE3NzUwNTgzNDEsImV4cCI6MjA5MDYzNDM0MX0.ggCxM-ver3gDWUBWyhSBfy3n7rpdW8jtlxRQVCXkhNg"

    private const val PREFS_NAME = "yam3_fckcensor"
    private const val KEY_LOCAL = "local_spoofs_json"

    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .build()

    private val remoteAudio = ConcurrentHashMap<String, String>()
    private val remoteTitle = ConcurrentHashMap<String, String>()
    private val remoteArtist = ConcurrentHashMap<String, String>()
    private val remoteCover = ConcurrentHashMap<String, String>()
    private val remoteDuration = ConcurrentHashMap<String, Long>()
    private val remoteAlbumTrackIds = ConcurrentHashMap<Long, List<String>>()
    private val remoteAlbumCover = ConcurrentHashMap<Long, String>()
    private val localSpoofs = ConcurrentHashMap<String, LocalSpoof>()

    @Volatile var loadedCount: Int = 0
        private set

    private var appCtx: Context? = null

    fun init(ctx: Context) {
        appCtx = ctx.applicationContext
        loadLocal()
        // Immediately restore cached list_v2.json so FckCensor works offline / on DNS hiccups
        runCatching {
            val cacheFile = java.io.File(ctx.applicationContext.filesDir, "fckcensor_list_v2.json")
            if (cacheFile.exists() && cacheFile.length() > 100) {
                parseRemoteList(cacheFile.readText())
            }
        }
    }

    private fun loadLocal() {
        val sp = appCtx?.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE) ?: return
        val raw = sp.getString(KEY_LOCAL, "{}") ?: "{}"
        runCatching {
            val root = JSONObject(raw)
            val keys = root.keys()
            while (keys.hasNext()) {
                val id = keys.next()
                val obj = root.optJSONObject(id) ?: continue
                localSpoofs[id] = LocalSpoof(
                    audioUrl = obj.optString("audioUrl", ""),
                    title = obj.optString("title", ""),
                    coverUrl = obj.optString("coverUrl", "")
                )
            }
        }
    }

    private fun saveLocal() {
        val sp = appCtx?.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE) ?: return
        val root = JSONObject()
        for ((k, v) in localSpoofs) {
            val o = JSONObject()
            o.put("audioUrl", v.audioUrl)
            o.put("title", v.title)
            o.put("coverUrl", v.coverUrl)
            root.put(k, o)
        }
        sp.edit().putString(KEY_LOCAL, root.toString()).apply()
    }

    fun getLocalSpoof(trackId: String): LocalSpoof? = localSpoofs[cleanId(trackId)]

    fun setLocalSpoof(trackId: String, spoof: LocalSpoof) {
        val id = cleanId(trackId)
        if (spoof.audioUrl.isBlank() && spoof.title.isBlank() && spoof.coverUrl.isBlank()) {
            localSpoofs.remove(id)
        } else {
            localSpoofs[id] = spoof.copy(
                audioUrl = spoof.audioUrl.trim().let { if (it.isNotEmpty() && !it.contains("://")) "https://$it" else it },
                title = spoof.title.trim(),
                coverUrl = spoof.coverUrl.trim()
            )
        }
        saveLocal()
    }

    fun removeLocalSpoof(trackId: String) {
        localSpoofs.remove(cleanId(trackId))
        saveLocal()
    }

    fun isTrackSpoofed(trackId: String): Boolean {
        val id = cleanId(trackId)
        return localSpoofs.containsKey(id) || remoteAudio.containsKey(id) || remoteTitle.containsKey(id) || remoteCover.containsKey(id)
    }

    fun getAudioUrl(trackId: String): String? {
        val id = cleanId(trackId)
        localSpoofs[id]?.audioUrl?.takeIf { it.isNotBlank() }?.let { return it }
        return remoteAudio[id]
    }

    fun applySpoof(track: TrackItem): TrackItem {
        val id = cleanId(track.id)
        val local = localSpoofs[id]
        val hasRemote = remoteAudio.containsKey(id) || remoteTitle.containsKey(id) || remoteCover.containsKey(id)
        if (local == null && !hasRemote) return track

        val newTitle = local?.title?.takeIf { it.isNotBlank() }
            ?: remoteTitle[id]
            ?: track.title
        val newCover = local?.coverUrl?.takeIf { it.isNotBlank() }
            ?: remoteCover[id]?.let { formatCover(it) }
            ?: track.coverUrl
        val newDur = remoteDuration[id] ?: track.durationMs

        return track.copy(
            title = newTitle,
            coverUrl = newCover,
            durationMs = newDur,
            isSpoofed = true,
            isLocalSpoof = local != null
        )
    }

    suspend fun loadRemoteList(): Int = withContext(Dispatchers.IO) {
        runCatching {
            val req = Request.Builder()
                .url(LIST_URL)
                .header("User-Agent", "Auralis-FckCensor/1.0")
                .build()
            val body = client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@withContext loadedCount
                resp.body?.string() ?: return@withContext loadedCount
            }
            runCatching {
                appCtx?.let { java.io.File(it.filesDir, "fckcensor_list_v2.json").writeText(body) }
            }
            parseRemoteList(body)
        }.getOrDefault(loadedCount)
    }

    private fun parseRemoteList(body: String): Int {
        val root = JSONObject(body)
        val sources = root.optJSONArray("sources") ?: return loadedCount
            for (i in 0 until sources.length()) {
                val src = sources.optJSONObject(i) ?: continue
                src.optJSONObject("tracks")?.let { tracks ->
                    val keys = tracks.keys()
                    while (keys.hasNext()) {
                        val id = keys.next()
                        val o = tracks.optJSONObject(id) ?: continue
                        o.optString("title", "").takeIf { it.isNotEmpty() }?.let { remoteTitle.putIfAbsent(id, it) }
                        o.optString("artist", "").takeIf { it.isNotEmpty() }?.let { remoteArtist.putIfAbsent(id, it) }
                        o.optJSONArray("artists")?.let { arr ->
                            val joined = (0 until arr.length()).mapNotNull { idx ->
                                val el = arr.opt(idx)
                                when (el) {
                                    is JSONObject -> el.optString("name", "").takeIf { it.isNotEmpty() }
                                    is String -> el.takeIf { it.isNotEmpty() }
                                    else -> null
                                }
                            }.joinToString(", ")
                            if (joined.isNotEmpty()) remoteArtist.putIfAbsent(id, joined)
                        }
                        o.optString("coverUri", "").takeIf { it.isNotEmpty() }?.let { remoteCover.putIfAbsent(id, it) }
                        val dur = o.optLong("durationMs", -1L)
                        if (dur > 0) remoteDuration.putIfAbsent(id, dur)
                    }
                }
                src.optJSONObject("albums")?.let { albums ->
                    val aKeys = albums.keys()
                    while (aKeys.hasNext()) {
                        val albIdStr = aKeys.next()
                        val albId = albIdStr.toLongOrNull() ?: continue
                        val albObj = albums.optJSONObject(albIdStr) ?: continue
                        albObj.optString("coverUri", "").takeIf { it.isNotEmpty() }?.let {
                            remoteAlbumCover.putIfAbsent(albId, it)
                        }
                        val vols = albObj.optJSONArray("volumes") ?: continue
                        val ids = ArrayList<String>()
                        for (v in 0 until vols.length()) {
                            val vol = vols.optJSONArray(v) ?: continue
                            for (t in 0 until vol.length()) {
                                val item = vol.opt(t)
                                val tid = when (item) {
                                    is JSONObject -> item.optString("id", "")
                                    null -> ""
                                    else -> item.toString()
                                }
                                if (tid.isNotEmpty()) ids.add(tid)
                            }
                        }
                        if (ids.isNotEmpty()) {
                            remoteAlbumTrackIds.putIfAbsent(albId, ids)
                        }
                    }
                }
                src.optJSONArray("tracksStorages")?.let { storages ->
                    for (j in 0 until storages.length()) {
                        val st = storages.optJSONObject(j) ?: continue
                        val tmpl = st.optString("urlTemplate", "")
                        st.optJSONArray("trackIds")?.let { arr ->
                            for (k in 0 until arr.length()) {
                                val item = arr.opt(k)
                                if (item is JSONObject) {
                                    val id = item.optString("id", "")
                                    if (id.isNotEmpty()) {
                                        applyTemplate(tmpl, id)?.let { remoteAudio.putIfAbsent(id, it) }
                                        val dur = item.optLong("durationMs", -1L)
                                        if (dur > 0) remoteDuration.putIfAbsent(id, dur)
                                    }
                                } else if (item != null) {
                                    val id = item.toString()
                                    applyTemplate(tmpl, id)?.let { remoteAudio.putIfAbsent(id, it) }
                                }
                            }
                        }
                        st.optJSONObject("tracks")?.let { tmap ->
                            val keys = tmap.keys()
                            while (keys.hasNext()) {
                                val id = keys.next()
                                val v = tmap.opt(id)
                                if (v is JSONObject) {
                                    applyTemplate(tmpl, v.optString("url", ""))?.let { remoteAudio.putIfAbsent(id, it) }
                                    val dur = v.optLong("durationMs", -1L)
                                    if (dur > 0) remoteDuration.putIfAbsent(id, dur)
                                } else if (v != null) {
                                    applyTemplate(tmpl, v.toString())?.let { remoteAudio.putIfAbsent(id, it) }
                                }
                            }
                        }
                    }
                }
            }
            loadedCount = remoteAudio.size
            return loadedCount
    }

    fun getAlbumTrackIds(albumId: Long): List<String> = remoteAlbumTrackIds[albumId] ?: emptyList()

    fun getAlbumCover(albumId: Long): String? = remoteAlbumCover[albumId]?.let { formatCover(it) }

    fun searchRemoteTracks(query: String, excludeIds: Set<String> = emptySet()): List<TrackItem> {
        val q = query.trim().lowercase()
        if (q.length < 2) return emptyList()
        val out = ArrayList<TrackItem>()
        for ((id, title) in remoteTitle) {
            if (id in excludeIds) continue
            if (!remoteAudio.containsKey(id)) continue
            val artist = remoteArtist[id] ?: "FckCensor"
            if (title.lowercase().contains(q) || artist.lowercase().contains(q)) {
                out.add(
                    TrackItem(
                        id = id,
                        title = title,
                        artist = artist,
                        coverUrl = remoteCover[id]?.let { formatCover(it) },
                        durationMs = remoteDuration[id] ?: 0L,
                        isSpoofed = true
                    )
                )
                if (out.size >= 20) break
            }
        }
        return out
    }

    suspend fun reportCensorship(trackId: String): Boolean = withContext(Dispatchers.IO) {
        runCatching {
            val numId = cleanId(trackId).toLongOrNull() ?: return@withContext false
            val payload = JSONObject()
                .put("track_id", numId)
                .put("type", "track")
                .put("replaced", false)
                .toString()
            val req = Request.Builder()
                .url(REPORT_URL)
                .post(payload.toRequestBody("application/json".toMediaType()))
                .header("apikey", SUPABASE_KEY)
                .header("Authorization", "Bearer $SUPABASE_KEY")
                .build()
            client.newCall(req).execute().use { it.isSuccessful }
        }.getOrDefault(false)
    }

    private fun cleanId(id: String): String = id.substringBefore(':')

    private fun applyTemplate(tmpl: String, value: String): String? {
        if (value.isBlank()) return null
        val url = if (!value.contains("://") && tmpl.isNotBlank()) tmpl.replace("%%", value) else value
        return if (url.contains("://")) url else "https://$url"
    }

    fun formatCover(uri: String?): String? {
        if (uri.isNullOrBlank()) return null
        val clean = uri.replace("%%", "400x400")
        return if (clean.contains("://")) clean else "https://$clean"
    }
}
