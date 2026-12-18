package com.fckcensor.yam3.data

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.concurrent.TimeUnit

object OfflineCacheManager {
    private const val PREFS = "yam3_offline_meta"
    private const val KEY_DOWNLOADED = "downloaded_tracks"
    private const val KEY_LOCAL = "local_tracks"
    private const val KEY_CUSTOM_PLAYLISTS = "custom_playlists_json"

    private val client = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .build()

    private var appCtx: Context? = null

    fun init(ctx: Context) {
        appCtx = ctx.applicationContext
    }

    private fun offlineDir(): File? = appCtx?.let { File(it.filesDir, "offline_tracks").apply { mkdirs() } }
    private fun localDir(): File? = appCtx?.let { File(it.filesDir, "local_tracks").apply { mkdirs() } }

    fun getOfflineFile(trackId: String): File? {
        if (trackId.startsWith("local_")) {
            val f = localDir()?.let { File(it, "$trackId.audio") }
            return if (f != null && f.exists() && f.length() > 0) f else null
        }
        val clean = if (trackId.startsWith("sc:")) trackId.replace(':', '_') else trackId.substringBefore(':')
        val f = offlineDir()?.let { File(it, "$clean.mp3") }
        return if (f != null && f.exists() && f.length() > 0) f else null
    }

    fun isDownloaded(trackId: String): Boolean = getOfflineFile(trackId) != null

    fun getDownloadedTracks(): List<TrackItem> = readList(KEY_DOWNLOADED).filter { isDownloaded(it.id) }

    fun getLocalTracks(): List<TrackItem> = readList(KEY_LOCAL).filter { isDownloaded(it.id) }

    suspend fun downloadTrack(track: TrackItem): Boolean = withContext(Dispatchers.IO) {
        val dir = offlineDir() ?: return@withContext false
        val isSc = track.id.startsWith("sc:")
        val url = if (isSc) SoundCloudApi.resolveStreamUrl(track.id) else YandexMusicApi.resolveAudioUrl(track.id)
        if (url.isNullOrBlank()) return@withContext false
        val clean = if (isSc) track.id.replace(':', '_') else track.id.substringBefore(':')
        val dst = File(dir, "$clean.mp3")
        val tmp = File(dir, "$clean.mp3.tmp")
        runCatching {
            if (isSc && url.contains(".m3u8", ignoreCase = true)) {
                // Download HLS fMP4 playlist (init.mp4 + data*.m4s) and concatenate into a single playable file
                val m3u8Text = client.newCall(Request.Builder().url(url).build()).execute().use { resp ->
                    if (!resp.isSuccessful) return@withContext false
                    resp.body?.string() ?: return@withContext false
                }
                val segUrls = ArrayList<String>()
                val mapRegex = Regex("#EXT-X-MAP:URI=\"([^\"]+)\"")
                mapRegex.find(m3u8Text)?.groupValues?.getOrNull(1)?.let { segUrls.add(it) }
                m3u8Text.lines().forEach { line ->
                    val trimmed = line.trim()
                    if (trimmed.isNotEmpty() && !trimmed.startsWith("#") && trimmed.startsWith("http")) {
                        segUrls.add(trimmed)
                    }
                }
                if (segUrls.isEmpty()) return@withContext false
                tmp.outputStream().use { out ->
                    for (segUrl in segUrls) {
                        client.newCall(Request.Builder().url(segUrl).build()).execute().use { sResp ->
                            if (!sResp.isSuccessful) return@withContext false
                            sResp.body?.byteStream()?.copyTo(out)
                        }
                    }
                }
            } else {
                val req = Request.Builder().url(url).build()
                client.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) return@withContext false
                    val body = resp.body ?: return@withContext false
                    tmp.outputStream().use { out -> body.byteStream().copyTo(out) }
                }
            }
            if (tmp.length() <= 0) {
                tmp.delete()
                return@withContext false
            }
            if (dst.exists()) dst.delete()
            tmp.renameTo(dst)
            val list = readList(KEY_DOWNLOADED).filter { it.id != track.id }.toMutableList()
            list.add(0, track)
            writeList(KEY_DOWNLOADED, list)
            true
        }.getOrElse {
            tmp.delete()
            false
        }
    }

    fun deleteDownloaded(trackId: String) {
        getOfflineFile(trackId)?.delete()
        val key = if (trackId.startsWith("local_")) KEY_LOCAL else KEY_DOWNLOADED
        writeList(key, readList(key).filter { it.id != trackId })
    }

    suspend fun importLocalAudio(ctx: Context, uri: Uri): TrackItem? = withContext(Dispatchers.IO) {
        val dir = localDir() ?: return@withContext null
        runCatching {
            var displayName = "Локальный трек"
            ctx.contentResolver.query(uri, null, null, null, null)?.use { c ->
                val idx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (idx >= 0 && c.moveToFirst()) {
                    displayName = c.getString(idx).substringBeforeLast('.')
                }
            }
            val id = "local_${System.currentTimeMillis()}"
            val dst = File(dir, "$id.audio")
            ctx.contentResolver.openInputStream(uri)?.use { inp ->
                dst.outputStream().use { out -> inp.copyTo(out) }
            } ?: return@withContext null

            val item = TrackItem(
                id = id,
                title = displayName,
                artist = "Локальный файл",
                coverUrl = null,
                durationMs = 0L
            )
            val list = readList(KEY_LOCAL).toMutableList()
            list.add(0, item)
            writeList(KEY_LOCAL, list)
            item
        }.getOrNull()
    }

    private fun readList(key: String): List<TrackItem> {
        val sp = appCtx?.getSharedPreferences(PREFS, Context.MODE_PRIVATE) ?: return emptyList()
        val raw = sp.getString(key, "[]") ?: "[]"
        return runCatching {
            val arr = JSONArray(raw)
            (0 until arr.length()).mapNotNull { i ->
                val o = arr.optJSONObject(i) ?: return@mapNotNull null
                TrackItem(
                    id = o.optString("id"),
                    title = o.optString("title"),
                    artist = o.optString("artist"),
                    coverUrl = o.optString("coverUrl", "").ifEmpty { null },
                    durationMs = o.optLong("durationMs", 0L),
                    isSpoofed = o.optBoolean("isSpoofed", false)
                )
            }
        }.getOrDefault(emptyList())
    }

    fun getCustomPlaylists(): List<CustomPlaylist> {
        val sp = appCtx?.getSharedPreferences(PREFS, Context.MODE_PRIVATE) ?: return emptyList()
        val raw = sp.getString(KEY_CUSTOM_PLAYLISTS, "[]") ?: "[]"
        return runCatching {
            val arr = JSONArray(raw)
            (0 until arr.length()).mapNotNull { i ->
                val o = arr.optJSONObject(i) ?: return@mapNotNull null
                val trArr = o.optJSONArray("tracks") ?: JSONArray()
                val tracks = (0 until trArr.length()).mapNotNull { j ->
                    val t = trArr.optJSONObject(j) ?: return@mapNotNull null
                    TrackItem(
                        id = t.optString("id"),
                        title = t.optString("title"),
                        artist = t.optString("artist"),
                        coverUrl = t.optString("coverUrl", "").ifEmpty { null },
                        durationMs = t.optLong("durationMs", 0L),
                        isSpoofed = t.optBoolean("isSpoofed", false),
                        isExplicit = t.optBoolean("isExplicit", false)
                    )
                }
                CustomPlaylist(
                    id = o.optString("id"),
                    title = o.optString("title"),
                    description = o.optString("description", ""),
                    tracks = tracks
                )
            }
        }.getOrDefault(emptyList())
    }

    private fun saveCustomPlaylists(list: List<CustomPlaylist>) {
        val sp = appCtx?.getSharedPreferences(PREFS, Context.MODE_PRIVATE) ?: return
        val arr = JSONArray()
        for (pl in list) {
            val trArr = JSONArray()
            for (t in pl.tracks) {
                trArr.put(
                    JSONObject()
                        .put("id", t.id)
                        .put("title", t.title)
                        .put("artist", t.artist)
                        .put("coverUrl", t.coverUrl ?: "")
                        .put("durationMs", t.durationMs)
                        .put("isSpoofed", t.isSpoofed)
                        .put("isExplicit", t.isExplicit)
                )
            }
            arr.put(
                JSONObject()
                    .put("id", pl.id)
                    .put("title", pl.title)
                    .put("description", pl.description)
                    .put("tracks", trArr)
            )
        }
        sp.edit().putString(KEY_CUSTOM_PLAYLISTS, arr.toString()).apply()
    }

    fun createCustomPlaylist(title: String, description: String, tracks: List<TrackItem>): List<CustomPlaylist> {
        val pl = CustomPlaylist(
            id = "cpl_${System.currentTimeMillis()}",
            title = title.trim().ifBlank { "Новый плейлист" },
            description = description.trim(),
            tracks = tracks
        )
        val updated = listOf(pl) + getCustomPlaylists()
        saveCustomPlaylists(updated)
        return updated
    }

    fun deleteCustomPlaylist(id: String): List<CustomPlaylist> {
        val updated = getCustomPlaylists().filterNot { it.id == id }
        saveCustomPlaylists(updated)
        return updated
    }

    fun getTotalCacheBytes(): Long {
        val ctx = appCtx ?: return 0L
        var total = 0L
        listOf(
            File(ctx.filesDir, "offline_tracks"),
            File(ctx.cacheDir, "prefetch_audio")
        ).forEach { dir ->
            dir.listFiles()?.forEach { f -> if (f.isFile) total += f.length() }
        }
        return total
    }

    fun clearAllCache() {
        val ctx = appCtx ?: return
        File(ctx.filesDir, "offline_tracks").listFiles()?.forEach { it.delete() }
        File(ctx.cacheDir, "prefetch_audio").listFiles()?.forEach { it.delete() }
        writeList(KEY_DOWNLOADED, emptyList())
    }

    private fun writeList(key: String, list: List<TrackItem>) {
        val sp = appCtx?.getSharedPreferences(PREFS, Context.MODE_PRIVATE) ?: return
        val arr = JSONArray()
        for (t in list) {
            arr.put(
                JSONObject()
                    .put("id", t.id)
                    .put("title", t.title)
                    .put("artist", t.artist)
                    .put("coverUrl", t.coverUrl ?: "")
                    .put("durationMs", t.durationMs)
                    .put("isSpoofed", t.isSpoofed)
            )
        }
        sp.edit().putString(key, arr.toString()).apply()
    }
}
