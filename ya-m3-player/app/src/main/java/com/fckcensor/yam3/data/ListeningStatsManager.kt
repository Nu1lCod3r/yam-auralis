package com.fckcensor.yam3.data

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

data class StatTrackEntry(
    val id: String,
    val title: String,
    val artist: String,
    val coverUrl: String?,
    val plays: Int
)

data class StatArtistEntry(
    val name: String,
    val plays: Int
)

object ListeningStatsManager {
    private const val PREFS = "yam3_listening_stats"
    private const val KEY_TOTAL_MS = "total_ms"
    private const val KEY_TRACKS = "tracks_json"
    private const val KEY_ARTISTS = "artists_json"

    @Volatile private var appCtx: Context? = null

    fun init(ctx: Context) {
        appCtx = ctx.applicationContext
    }

    fun recordTrackPlay(track: TrackItem, listenedMs: Long = 0L) {
        val ctx = appCtx ?: return
        val sp = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val total = sp.getLong(KEY_TOTAL_MS, 0L) + listenedMs.coerceAtLeast(0L)

        // Update tracks map
        val tracksObj = runCatching { JSONObject(sp.getString(KEY_TRACKS, "{}") ?: "{}") }.getOrElse { JSONObject() }
        val existingTr = tracksObj.optJSONObject(track.id)
        val newPlays = (existingTr?.optInt("plays", 0) ?: 0) + 1
        tracksObj.put(
            track.id,
            JSONObject()
                .put("title", track.title)
                .put("artist", track.artist)
                .put("coverUrl", track.coverUrl ?: "")
                .put("plays", newPlays)
        )

        // Update artists map
        val artistsObj = runCatching { JSONObject(sp.getString(KEY_ARTISTS, "{}") ?: "{}") }.getOrElse { JSONObject() }
        val primaryArtist = track.artist.substringBefore(",").trim().ifBlank { track.artist }
        if (primaryArtist.isNotBlank()) {
            artistsObj.put(primaryArtist, artistsObj.optInt(primaryArtist, 0) + 1)
        }

        sp.edit()
            .putLong(KEY_TOTAL_MS, total)
            .putString(KEY_TRACKS, tracksObj.toString())
            .putString(KEY_ARTISTS, artistsObj.toString())
            .apply()
    }

    fun addListeningTime(deltaMs: Long) {
        if (deltaMs <= 0L) return
        val ctx = appCtx ?: return
        val sp = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        sp.edit().putLong(KEY_TOTAL_MS, sp.getLong(KEY_TOTAL_MS, 0L) + deltaMs).apply()
    }

    fun getTotalMinutes(): Long {
        val ctx = appCtx ?: return 0L
        return ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getLong(KEY_TOTAL_MS, 0L) / 60_000L
    }

    fun getTopTracks(limit: Int = 10): List<StatTrackEntry> {
        val ctx = appCtx ?: return emptyList()
        val raw = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY_TRACKS, "{}") ?: "{}"
        return runCatching {
            val obj = JSONObject(raw)
            val list = ArrayList<StatTrackEntry>()
            val keys = obj.keys()
            while (keys.hasNext()) {
                val id = keys.next()
                val o = obj.optJSONObject(id) ?: continue
                list.add(
                    StatTrackEntry(
                        id = id,
                        title = o.optString("title", ""),
                        artist = o.optString("artist", ""),
                        coverUrl = o.optString("coverUrl", "").ifBlank { null },
                        plays = o.optInt("plays", 0)
                    )
                )
            }
            list.sortedByDescending { it.plays }.take(limit)
        }.getOrDefault(emptyList())
    }

    fun getTopArtists(limit: Int = 5): List<StatArtistEntry> {
        val ctx = appCtx ?: return emptyList()
        val raw = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY_ARTISTS, "{}") ?: "{}"
        return runCatching {
            val obj = JSONObject(raw)
            val list = ArrayList<StatArtistEntry>()
            val keys = obj.keys()
            while (keys.hasNext()) {
                val name = keys.next()
                list.add(StatArtistEntry(name = name, plays = obj.optInt(name, 0)))
            }
            list.sortedByDescending { it.plays }.take(limit)
        }.getOrDefault(emptyList())
    }
}
