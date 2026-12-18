package com.fckcensor.yam3.data

data class TrackItem(
    val id: String,
    val title: String,
    val artist: String,
    val coverUrl: String?,
    val durationMs: Long,
    val isSpoofed: Boolean = false,
    val isLocalSpoof: Boolean = false,
    val artistId: Long? = null,
    val genre: String = "",
    val isExplicit: Boolean = false
)

data class PlaylistItem(
    val uid: Long,
    val kind: Int,
    val title: String,
    val trackCount: Int,
    val coverUrl: String?
)

data class AlbumItem(
    val id: Long,
    val title: String,
    val artist: String,
    val trackCount: Int,
    val coverUrl: String?
)

data class ArtistItem(
    val id: Long,
    val name: String,
    val coverUrl: String?
)

data class ArtistBriefInfo(
    val artist: ArtistItem,
    val popularTracks: List<TrackItem>,
    val recentReleases: List<AlbumItem>,
    val albums: List<AlbumItem>,
    val playlists: List<PlaylistItem>
)

data class SearchHistoryEntry(
    val type: String, // "track", "album", "artist"
    val id: String,
    val title: String,
    val subtitle: String,
    val coverUrl: String?,
    val durationMs: Long = 0L
)

data class LocalSpoof(
    val audioUrl: String = "",
    val title: String = "",
    val coverUrl: String = ""
)

data class LyricLine(
    val timeMs: Long,
    val text: String
)

data class CustomPlaylist(
    val id: String,
    val title: String,
    val description: String,
    val tracks: List<TrackItem>
)
