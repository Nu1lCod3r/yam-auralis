package com.fckcensor.yam3.ui

import android.content.Context
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.dp

object UiCustomization {
    private const val PREFS = "yam3_ui"

    var amoledDark by mutableStateOf(false)
        private set

    // 0 = Squircle, 1 = Rounded Square, 2 = Circle
    var coverShapeStyle by mutableIntStateOf(0)
        private set

    // 0 = Squiggly (Змейка), 1 = Classic, 2 = Thin
    var progressBarStyle by mutableIntStateOf(0)
        private set

    var compactTrackList by mutableStateOf(false)
        private set

    // 0 = Off, 1 = Soft, 2 = Max
    var waveVisualIntensity by mutableIntStateOf(2)
        private set

    // 0 = Waves, 1 = Equalizer, 2 = Particles, 3 = Pulse Rings, 4 = Synthwave Grid, 5 = Aurora Curtains, 6 = Starfield Warp, 7 = Off
    var waveVisualStyle by mutableIntStateOf(0)
        private set

    // 0 = Pizza Wheel (Колесо), 1 = Pills (Капсулы), 2 = Hidden (Скрыто)
    var waveMoodStyle by mutableIntStateOf(0)
        private set

    var playerBlurBackdrop by mutableStateOf(true)
        private set

    var hapticsEnabled by mutableStateOf(true)
        private set

    // 0 = Wave, 1 = Search, 2 = Collection
    var startTab by mutableIntStateOf(0)
        private set

    var autoCacheEnabled by mutableStateOf(true)
        private set

    var snowfallEnabled by mutableStateOf(true)
        private set

    var blockedArtists by mutableStateOf<Set<String>>(emptySet())
        private set

    fun init(ctx: Context) {
        val sp = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        amoledDark = sp.getBoolean("amoled_dark", false)
        coverShapeStyle = sp.getInt("cover_shape_style", 0).coerceIn(0, 2)
        progressBarStyle = sp.getInt("progress_bar_style", 0).coerceIn(0, 2)
        compactTrackList = sp.getBoolean("compact_track_list", false)
        waveVisualIntensity = sp.getInt("wave_visual_intensity", 2).coerceIn(0, 2)
        waveVisualStyle = sp.getInt("wave_visual_style", 0).coerceIn(0, 7)
        waveMoodStyle = sp.getInt("wave_mood_style", 0).coerceIn(0, 2)
        playerBlurBackdrop = sp.getBoolean("player_blur_backdrop", true)
        hapticsEnabled = sp.getBoolean("haptics_enabled", true)
        startTab = sp.getInt("start_tab", 0).coerceIn(0, 2)
        autoCacheEnabled = sp.getBoolean("auto_cache_enabled", true)
        snowfallEnabled = sp.getBoolean("snowfall_enabled", true)
        blockedArtists = sp.getStringSet("blocked_artists", emptySet())?.toSet() ?: emptySet()
    }

    fun setAmoledDark(ctx: Context, v: Boolean) {
        amoledDark = v
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean("amoled_dark", v).apply()
    }

    fun setCoverShapeStyle(ctx: Context, v: Int) {
        coverShapeStyle = v.coerceIn(0, 2)
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putInt("cover_shape_style", coverShapeStyle).apply()
    }

    fun setProgressBarStyle(ctx: Context, v: Int) {
        progressBarStyle = v.coerceIn(0, 2)
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putInt("progress_bar_style", progressBarStyle).apply()
    }

    fun setCompactTrackList(ctx: Context, v: Boolean) {
        compactTrackList = v
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean("compact_track_list", v).apply()
    }

    fun setWaveVisualIntensity(ctx: Context, v: Int) {
        waveVisualIntensity = v.coerceIn(0, 2)
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putInt("wave_visual_intensity", waveVisualIntensity).apply()
    }

    fun setWaveVisualStyle(ctx: Context, v: Int) {
        waveVisualStyle = v.coerceIn(0, 7)
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putInt("wave_visual_style", waveVisualStyle).apply()
    }

    fun setWaveMoodStyle(ctx: Context, v: Int) {
        waveMoodStyle = v.coerceIn(0, 2)
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putInt("wave_mood_style", waveMoodStyle).apply()
    }

    fun setPlayerBlurBackdrop(ctx: Context, v: Boolean) {
        playerBlurBackdrop = v
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean("player_blur_backdrop", v).apply()
    }

    fun setHapticsEnabled(ctx: Context, v: Boolean) {
        hapticsEnabled = v
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean("haptics_enabled", v).apply()
    }

    fun setStartTab(ctx: Context, v: Int) {
        startTab = v.coerceIn(0, 2)
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putInt("start_tab", startTab).apply()
    }

    fun setAutoCacheEnabled(ctx: Context, v: Boolean) {
        autoCacheEnabled = v
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean("auto_cache_enabled", v).apply()
    }

    fun setSnowfallEnabled(ctx: Context, v: Boolean) {
        snowfallEnabled = v
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean("snowfall_enabled", v).apply()
    }

    fun blockArtist(ctx: Context, artistName: String) {
        val norm = artistName.substringBefore(",").trim().lowercase()
        if (norm.isBlank()) return
        blockedArtists = blockedArtists + norm
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putStringSet("blocked_artists", blockedArtists).apply()
    }

    fun clearBlockedArtists(ctx: Context) {
        blockedArtists = emptySet()
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().remove("blocked_artists").apply()
    }

    fun isArtistBlocked(artistName: String): Boolean {
        if (blockedArtists.isEmpty()) return false
        val primary = artistName.substringBefore(",").trim().lowercase()
        return primary in blockedArtists || artistName.trim().lowercase() in blockedArtists
    }

    fun resolveCoverShape(): Shape = when (coverShapeStyle) {
        1 -> RoundedCornerShape(24.dp)
        2 -> CircleShape
        else -> SquircleShape(3.4)
    }
}
