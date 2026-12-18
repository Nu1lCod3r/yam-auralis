package com.fckcensor.yam3.data

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.net.URLEncoder
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

object SoundCloudApi {
    private const val PREFS = "yam3_sc"
    private const val KEY_CLIENT_ID = "sc_client_id"
    private const val KEY_CLIENT_ID_TS = "sc_client_id_ts"
    private const val KEY_SC_LIKES = "sc_liked_tracks_v1"
    private const val UA = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/130.0.0.0 Safari/537.36"

    @Volatile private var appCtx: Context? = null
    @Volatile private var cachedClientId: String? = null
    private val transcodingUrls = ConcurrentHashMap<String, String>()
    private val trackAuthorizations = ConcurrentHashMap<String, String>()

    private val client = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(18, TimeUnit.SECONDS)
        .build()

    fun init(ctx: Context) {
        appCtx = ctx.applicationContext
        val sp = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val ts = sp.getLong(KEY_CLIENT_ID_TS, 0L)
        if (System.currentTimeMillis() - ts < 24L * 3600L * 1000L) {
            cachedClientId = sp.getString(KEY_CLIENT_ID, null)
        }
    }

    private const val FALLBACK_CLIENT_ID = "wWpjnJprPZHR7iMxKjkXiVEcOEGPrC6t"

    private suspend fun fetchFreshClientId(): String? = withContext(Dispatchers.IO) {
        runCatching {
            val homeReq = Request.Builder().url("https://soundcloud.com/").header("User-Agent", UA).build()
            val html = client.newCall(homeReq).execute().use { if (!it.isSuccessful) return@withContext FALLBACK_CLIENT_ID; it.body?.string() ?: "" }
            val scriptRegex = Regex("https://a-v2\\.sndcdn\\.com/assets/[^\"']+\\.js")
            val scripts = scriptRegex.findAll(html).map { it.value }.toList().reversed()
            val cidRegex = Regex("client_id\\s*[:=]\\s*\"([a-zA-Z0-9]{20,40})\"")

            for (scriptUrl in scripts.take(6)) {
                val jsReq = Request.Builder().url(scriptUrl).header("User-Agent", UA).build()
                val js = client.newCall(jsReq).execute().use { if (!it.isSuccessful) "" else it.body?.string() ?: "" }
                val match = cidRegex.find(js)
                if (match != null) {
                    val cid = match.groupValues[1]
                    cachedClientId = cid
                    appCtx?.getSharedPreferences(PREFS, Context.MODE_PRIVATE)?.edit()
                        ?.putString(KEY_CLIENT_ID, cid)
                        ?.putLong(KEY_CLIENT_ID_TS, System.currentTimeMillis())
                        ?.apply()
                    return@withContext cid
                }
            }
            FALLBACK_CLIENT_ID
        }.getOrDefault(FALLBACK_CLIENT_ID)
    }

    private suspend fun getClientId(forceRefresh: Boolean = false): String? {
        if (!forceRefresh && !cachedClientId.isNullOrBlank()) return cachedClientId
        return fetchFreshClientId()
    }

    suspend fun searchTracks(query: String, limit: Int = 15): List<TrackItem> = withContext(Dispatchers.IO) {
        if (query.isBlank()) return@withContext emptyList()
        var cid = getClientId() ?: return@withContext emptyList()
        val encoded = URLEncoder.encode(query.trim(), "UTF-8")

        suspend fun runSearch(clientId: String): Pair<Int, String> {
            val url = "https://api-v2.soundcloud.com/search/tracks?q=$encoded&client_id=$clientId&limit=$limit&offset=0"
            val req = Request.Builder().url(url).header("User-Agent", UA).build()
            return client.newCall(req).execute().use { it.code to (it.body?.string() ?: "") }
        }

        runCatching {
            var (code, body) = runSearch(cid)
            if (code == 401 || code == 403) {
                cid = getClientId(forceRefresh = true) ?: return@withContext emptyList()
                val retry = runSearch(cid)
                code = retry.first
                body = retry.second
            }
            if (code !in 200..299) return@withContext emptyList()

            val col = JSONObject(body).optJSONArray("collection") ?: return@withContext emptyList()
            val out = ArrayList<TrackItem>(col.length())
            for (i in 0 until col.length()) {
                val o = col.optJSONObject(i) ?: continue
                val rawId = o.optLong("id", 0L)
                if (rawId <= 0L) continue
                val scId = "sc:$rawId"

                // Find best playable transcoding: prefer progressive mp3, then audio/mp4 (AAC 160k HLS), then other HLS
                val transcodings = o.optJSONObject("media")?.optJSONArray("transcodings")
                var chosenUrl = ""
                var hlsMp4Url = ""
                var anyHlsUrl = ""
                if (transcodings != null) {
                    for (t in 0 until transcodings.length()) {
                        val trObj = transcodings.optJSONObject(t) ?: continue
                        val fmt = trObj.optJSONObject("format")
                        val proto = fmt?.optString("protocol", "") ?: ""
                        val mime = fmt?.optString("mime_type", "") ?: ""
                        val tUrl = trObj.optString("url", "")
                        if (tUrl.isBlank()) continue
                        if (proto == "progressive") {
                            chosenUrl = tUrl
                            break
                        } else if (proto == "hls") {
                            if (mime.contains("mp4", ignoreCase = true) && hlsMp4Url.isBlank()) hlsMp4Url = tUrl
                            if (!mime.contains("mpegurl", ignoreCase = true) && anyHlsUrl.isBlank()) anyHlsUrl = tUrl
                        }
                    }
                }
                if (chosenUrl.isBlank()) chosenUrl = hlsMp4Url.ifBlank { anyHlsUrl }
                if (chosenUrl.isBlank()) continue
                transcodingUrls[scId] = chosenUrl
                val trackAuth = o.optString("track_authorization", "")
                if (trackAuth.isNotBlank()) trackAuthorizations[scId] = trackAuth

                val title = o.optString("title", "SoundCloud Track")
                val artist = o.optJSONObject("user")?.optString("username", "SoundCloud") ?: "SoundCloud"
                val rawArt = o.optString("artwork_url", "")
                    .ifBlank { o.optJSONObject("user")?.optString("avatar_url", "") ?: "" }
                val coverUrl = rawArt.replace("-large", "-t500x500").ifBlank { null }
                val durationMs = o.optLong("duration", 0L)

                out.add(
                    TrackItem(
                        id = scId,
                        title = title,
                        artist = "$artist · SC",
                        coverUrl = coverUrl,
                        durationMs = durationMs,
                        genre = "soundcloud"
                    )
                )
            }
            out
        }.getOrDefault(emptyList())
    }

    fun getLikedScTracks(): List<TrackItem> {
        val ctx = appCtx ?: return emptyList()
        val raw = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY_SC_LIKES, "") ?: ""
        if (raw.isBlank()) return emptyList()
        return runCatching {
            val arr = org.json.JSONArray(raw)
            val out = ArrayList<TrackItem>(arr.length())
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                out.add(
                    TrackItem(
                        id = o.optString("id", ""),
                        title = o.optString("title", ""),
                        artist = o.optString("artist", ""),
                        coverUrl = o.optString("coverUrl", "").ifBlank { null },
                        durationMs = o.optLong("durationMs", 0L),
                        genre = "soundcloud"
                    )
                )
            }
            out
        }.getOrDefault(emptyList())
    }

    fun toggleLikeScTrack(track: TrackItem): Pair<Boolean, List<TrackItem>> {
        val current = getLikedScTracks()
        val exists = current.any { it.id == track.id }
        val updated = if (exists) current.filterNot { it.id == track.id } else listOf(track) + current
        val arr = org.json.JSONArray()
        updated.forEach { tr ->
            arr.put(
                JSONObject()
                    .put("id", tr.id)
                    .put("title", tr.title)
                    .put("artist", tr.artist)
                    .put("coverUrl", tr.coverUrl ?: "")
                    .put("durationMs", tr.durationMs)
            )
        }
        appCtx?.getSharedPreferences(PREFS, Context.MODE_PRIVATE)?.edit()
            ?.putString(KEY_SC_LIKES, arr.toString())?.apply()
        return (!exists) to updated
    }

    suspend fun resolveStreamUrl(scTrackId: String): String? = withContext(Dispatchers.IO) {
        var cid = getClientId() ?: return@withContext null
        var tUrl = transcodingUrls[scTrackId]
        var auth = trackAuthorizations[scTrackId] ?: ""

        // If missing from in-memory map (e.g. after app restart / session restore), fetch track metadata by ID
        if (tUrl.isNullOrBlank()) {
            val rawId = scTrackId.removePrefix("sc:")
            runCatching {
                val metaReq = Request.Builder()
                    .url("https://api-v2.soundcloud.com/tracks/$rawId?client_id=$cid")
                    .header("User-Agent", UA)
                    .build()
                val metaBody = client.newCall(metaReq).execute().use { if (!it.isSuccessful) "" else it.body?.string() ?: "" }
                if (metaBody.isNotBlank()) {
                    val o = JSONObject(metaBody)
                    auth = o.optString("track_authorization", "")
                    if (auth.isNotBlank()) trackAuthorizations[scTrackId] = auth
                    val transcodings = o.optJSONObject("media")?.optJSONArray("transcodings")
                    var prog = ""
                    var hlsMp4 = ""
                    var anyHls = ""
                    if (transcodings != null) {
                        for (t in 0 until transcodings.length()) {
                            val trObj = transcodings.optJSONObject(t) ?: continue
                            val fmt = trObj.optJSONObject("format")
                            val proto = fmt?.optString("protocol", "") ?: ""
                            val mime = fmt?.optString("mime_type", "") ?: ""
                            val u = trObj.optString("url", "")
                            if (u.isBlank()) continue
                            if (proto == "progressive") { prog = u; break }
                            else if (proto == "hls") {
                                if (mime.contains("mp4", ignoreCase = true) && hlsMp4.isBlank()) hlsMp4 = u
                                if (!mime.contains("mpegurl", ignoreCase = true) && anyHls.isBlank()) anyHls = u
                            }
                        }
                    }
                    tUrl = prog.ifBlank { hlsMp4.ifBlank { anyHls } }
                    if (!tUrl.isNullOrBlank()) transcodingUrls[scTrackId] = tUrl!!
                }
            }
        }
        val finalTUrl = tUrl ?: return@withContext null

        suspend fun fetchUrl(clientId: String): Pair<Int, String> {
            val sep = if (finalTUrl.contains("?")) "&" else "?"
            val authPart = if (auth.isNotBlank()) "&track_authorization=${URLEncoder.encode(auth, "UTF-8")}" else ""
            val req = Request.Builder()
                .url("$finalTUrl${sep}client_id=$clientId$authPart")
                .header("User-Agent", UA)
                .build()
            return client.newCall(req).execute().use { it.code to (it.body?.string() ?: "") }
        }

        runCatching {
            var (code, body) = fetchUrl(cid)
            if (code == 401 || code == 403) {
                cid = getClientId(forceRefresh = true) ?: return@withContext null
                val retry = fetchUrl(cid)
                code = retry.first
                body = retry.second
            }
            if (code !in 200..299) return@withContext null
            JSONObject(body).optString("url", "").ifBlank { null }
        }.getOrNull()
    }
}
