package com.fckcensor.yam3.ui

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.GenericShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.*
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.fckcensor.yam3.data.*
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MainApp(
    player: PlayerController,
    themeMode: Int,
    colorSource: Int,
    onThemeModeChange: (Int) -> Unit,
    onColorSourceChange: (Int) -> Unit,
    onLogout: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }

    var selectedTab by remember { mutableIntStateOf(UiCustomization.startTab) }
    var fckCount by remember { mutableIntStateOf(FckCensorEngine.loadedCount) }
    var showSettings by remember { mutableStateOf(false) }

    var waveTracks by remember { mutableStateOf<List<TrackItem>>(emptyList()) }
    var waveStationId by remember {
        mutableStateOf(
            context.getSharedPreferences("yam3_ui", android.content.Context.MODE_PRIVATE)
                .getString("last_wave_station_id", "user:onyourwave")
                ?: "user:onyourwave"
        )
    }
    var likedTracks by remember { mutableStateOf<List<TrackItem>>(emptyList()) }
    var likedTrackIds by remember { mutableStateOf<Set<String>>(emptySet()) }
    var playlists by remember { mutableStateOf<List<PlaylistItem>>(emptyList()) }
    var likedAlbums by remember { mutableStateOf<List<AlbumItem>>(emptyList()) }
    var likedArtists by remember { mutableStateOf<List<ArtistItem>>(emptyList()) }
    var downloadedTracks by remember { mutableStateOf(OfflineCacheManager.getDownloadedTracks()) }
    var localTracks by remember { mutableStateOf(OfflineCacheManager.getLocalTracks()) }
    var customPlaylists by remember { mutableStateOf(OfflineCacheManager.getCustomPlaylists()) }
    var selectedCustomPlaylist by remember { mutableStateOf<CustomPlaylist?>(null) }
    val importBackupLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
        contract = androidx.activity.result.contract.ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            val ok = com.fckcensor.yam3.data.BackupManager.importBackupFromUri(context, uri)
            scope.launch {
                snackbarHostState.showSnackbar(
                    if (ok) "Бэкап Auralis успешно восстановлен!" else "Ошибка чтения файла бэкапа"
                )
            }
        }
    }

    var showCreatePlaylistDialog by remember { mutableStateOf(false) }
    var scLikedTracks by remember { mutableStateOf<List<TrackItem>>(com.fckcensor.yam3.data.SoundCloudApi.getLikedScTracks()) }
    var showWrappedSheet by remember { mutableStateOf(false) }
    var showSpeedPitchDialog by remember { mutableStateOf(false) }
    var availableUpdate by remember { mutableStateOf<com.fckcensor.yam3.data.AppUpdateInfo?>(null) }
    var isDownloadingUpdate by remember { mutableStateOf(false) }
    var updateDownloadProgress by remember { mutableFloatStateOf(0f) }
    var addToYandexPlaylistTrack by remember { mutableStateOf<TrackItem?>(null) }

    LaunchedEffect(Unit) {
        val upd = com.fckcensor.yam3.data.AppUpdater.checkForUpdate(context)
        if (upd != null) availableUpdate = upd
    }
    var openCollectionView by remember { mutableStateOf<String?>(null) } // null | "likes" | "playlist" | "album" | "downloaded" | "local"
    var selectedPlaylist by remember { mutableStateOf<PlaylistItem?>(null) }
    var playlistTracks by remember { mutableStateOf<List<TrackItem>>(emptyList()) }
    var selectedAlbum by remember { mutableStateOf<AlbumItem?>(null) }
    var albumTracks by remember { mutableStateOf<List<TrackItem>>(emptyList()) }

    val localAudioPicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) {
            scope.launch {
                val imported = OfflineCacheManager.importLocalAudio(context, uri)
                if (imported != null) {
                    localTracks = OfflineCacheManager.getLocalTracks()
                    snackbarHostState.showSnackbar("Добавлен локальный трек: ${imported.title}")
                } else {
                    snackbarHostState.showSnackbar("Не удалось импортировать файл")
                }
            }
        }
    }

    var searchQuery by remember { mutableStateOf("") }
    var searchResults by remember { mutableStateOf<List<TrackItem>>(emptyList()) }
    var selectedArtist by remember { mutableStateOf<ArtistItem?>(null) }
    var artistTracks by remember { mutableStateOf<List<TrackItem>>(emptyList()) }
    var artistBriefInfo by remember { mutableStateOf<ArtistBriefInfo?>(null) }
    var isBusy by remember { mutableStateOf(false) }

    var showFullPlayer by remember { mutableStateOf(false) }
    var menuTrack by remember { mutableStateOf<TrackItem?>(null) }
    var spoofDialogTrack by remember { mutableStateOf<TrackItem?>(null) }

    val currentTrack by player.currentTrack.collectAsState()
    val isPlaying by player.isPlaying.collectAsState()
    val isLoadingTrack by player.isLoading.collectAsState()
    val positionMs by player.positionMs.collectAsState()
    val durationMs by player.durationMs.collectAsState()
    val sourceLabel by player.sourceLabel.collectAsState()
    val currentQueue by player.currentQueue.collectAsState()
    val isWaveActive by player.isWaveActive.collectAsState()
    val repeatMode by player.repeatMode.collectAsState()
    val shuffleEnabled by player.shuffleEnabled.collectAsState()
    val sleepTimerEndMs by player.sleepTimerEndMs.collectAsState()
    val eqPreset by player.eqPreset.collectAsState()
    val bassStrength by player.bassStrength.collectAsState()
    var showSleepDialog by remember { mutableStateOf(false) }
    var showQueueSheet by remember { mutableStateOf(false) }
    val haptic = androidx.compose.ui.platform.LocalHapticFeedback.current

    var isDownloadingAll by remember { mutableStateOf(false) }
    var downloadProgressPercent by remember { mutableIntStateOf(0) }
    var returnTabAfterDetail by remember { mutableIntStateOf(2) }
    fun closeDetailView() {
        openCollectionView = null
        selectedTab = returnTabAfterDetail
    }

    var artistPickerNames by remember { mutableStateOf<List<String>>(emptyList()) }

    fun openArtistByName(artistName: String) {
        showFullPlayer = false
        returnTabAfterDetail = selectedTab
        scope.launch {
            isBusy = true
            val found = YandexMusicApi.searchAll(artistName).artists.firstOrNull()
            if (found != null) {
                selectedArtist = found
                openCollectionView = "artist"
                selectedTab = 2
                artistBriefInfo = YandexMusicApi.getArtistBriefInfo(found.id)
                artistTracks = artistBriefInfo?.popularTracks?.takeIf { it.isNotEmpty() }
                    ?: YandexMusicApi.getArtistTracks(found.id)
            }
            isBusy = false
        }
    }

    fun openArtistFromTrack(tr: TrackItem) {
        val allNames = tr.artist.split(",").map { it.trim() }.filter { it.isNotBlank() }.distinct()
        if (allNames.size > 1) {
            artistPickerNames = allNames
            return
        }
        showFullPlayer = false
        returnTabAfterDetail = selectedTab
        val primaryName = tr.artist.substringBefore(",").trim()
        val knownId = tr.artistId
        if (knownId != null && knownId > 0L) {
            selectedArtist = ArtistItem(knownId, primaryName, null)
            openCollectionView = "artist"
            selectedTab = 2
            scope.launch {
                isBusy = true
                artistBriefInfo = YandexMusicApi.getArtistBriefInfo(knownId)
                artistTracks = artistBriefInfo?.popularTracks?.takeIf { it.isNotEmpty() }
                    ?: YandexMusicApi.getArtistTracks(knownId)
                isBusy = false
            }
        } else if (primaryName.isNotBlank()) {
            scope.launch {
                isBusy = true
                val found = YandexMusicApi.searchAll(primaryName).artists.firstOrNull()
                if (found != null) {
                    selectedArtist = found
                    openCollectionView = "artist"
                    selectedTab = 2
                    artistBriefInfo = YandexMusicApi.getArtistBriefInfo(found.id)
                    artistTracks = artistBriefInfo?.popularTracks?.takeIf { it.isNotEmpty() }
                        ?: YandexMusicApi.getArtistTracks(found.id)
                } else {
                    snackbarHostState.showSnackbar("Исполнитель не найден")
                }
                isBusy = false
            }
        }
    }

    // System Back gesture / button handling
    BackHandler(enabled = openCollectionView != null || selectedTab != 0) {
        if (openCollectionView != null) {
            closeDetailView()
        } else if (selectedTab != 0) {
            selectedTab = 0
        }
    }

    // Sync Like & Dislike buttons in system media notification / lockscreen widget
    LaunchedEffect(currentTrack?.id, likedTrackIds) {
        val tr = currentTrack
        com.fckcensor.yam3.PlaybackService.updateLikeState(tr != null && tr.id in likedTrackIds)
        com.fckcensor.yam3.PlaybackService.onLikeCallback = {
            val cur = player.currentTrack.value
            if (cur != null) {
                val wantLike = cur.id !in likedTrackIds
                likedTrackIds = if (wantLike) likedTrackIds + cur.id else likedTrackIds - cur.id
                likedTracks = if (wantLike) listOf(cur) + likedTracks.filter { it.id != cur.id }
                    else likedTracks.filter { it.id != cur.id }
                if (cur.isSpoofed || !wantLike) YandexMusicApi.setLocalLike(cur, wantLike)
                com.fckcensor.yam3.PlaybackService.updateLikeState(wantLike)
                scope.launch {
                    val ok = YandexMusicApi.toggleLikeTrack(cur.id, wantLike)
                    if (!ok && wantLike) {
                        YandexMusicApi.setLocalLike(cur, true)
                    }
                }
            }
        }
        com.fckcensor.yam3.PlaybackService.onDislikeCallback = {
            val cur = player.currentTrack.value
            if (cur != null) {
                scope.launch { YandexMusicApi.dislikeTrack(cur.id) }
                player.next()
            }
        }
    }

    LaunchedEffect(Unit) {
        player.onWaveAppended = { updated -> waveTracks = updated }
        fckCount = FckCensorEngine.loadRemoteList()
        YandexMusicApi.fetchAccount()
        isBusy = true
        waveTracks = YandexMusicApi.getWaveTracks()
        isBusy = false
    }

    LaunchedEffect(selectedTab) {
        if (selectedTab == 2) {
            downloadedTracks = OfflineCacheManager.getDownloadedTracks()
            localTracks = OfflineCacheManager.getLocalTracks()
            scLikedTracks = com.fckcensor.yam3.data.SoundCloudApi.getLikedScTracks()
            if (likedTracks.isEmpty()) isBusy = true
            val freshLikes = YandexMusicApi.getLikedTracks()
            if (freshLikes.isNotEmpty() || likedTracks.isEmpty()) {
                likedTracks = freshLikes
                likedTrackIds = (freshLikes.map { it.id } + scLikedTracks.map { it.id }).toSet()
                likedTrackIds = freshLikes.map { it.id }.toSet()
            }
            if (playlists.isEmpty()) {
                playlists = YandexMusicApi.getPlaylists()
            }
            if (likedAlbums.isEmpty()) {
                likedAlbums = YandexMusicApi.getLikedAlbums()
            }
            if (likedArtists.isEmpty()) {
                likedArtists = YandexMusicApi.getLikedArtists()
            }
            isBusy = false
        }
    }

    val isLandscape = androidx.compose.ui.platform.LocalConfiguration.current.orientation ==
        android.content.res.Configuration.ORIENTATION_LANDSCAPE

    if (isLandscape) {
        val activeQueue = currentQueue.ifEmpty { waveTracks }
        val hero = currentTrack ?: activeQueue.firstOrNull()
        LandscapePlayerScreen(
            currentTrack = hero,
            queue = activeQueue,
            sourceLabel = sourceLabel,
            isWaveActive = isWaveActive,
            isPlaying = isPlaying,
            isLiked = hero != null && hero.id in likedTrackIds,
            positionMs = positionMs,
            durationMs = durationMs,
            onTogglePlayPause = {
                if (currentTrack != null) player.togglePlayPause()
                else if (activeQueue.isNotEmpty()) player.playFromQueue(activeQueue, 0, isWave = true, stationId = waveStationId)
            },
            onPrev = { player.prev() },
            onNext = { player.next() },
            onToggleLike = {
                val tr = hero ?: return@LandscapePlayerScreen
                val wantLike = tr.id !in likedTrackIds
                likedTrackIds = if (wantLike) likedTrackIds + tr.id else likedTrackIds - tr.id
                likedTracks = if (wantLike) listOf(tr) + likedTracks.filter { it.id != tr.id }
                    else likedTracks.filter { it.id != tr.id }
                if (tr.isSpoofed || !wantLike) YandexMusicApi.setLocalLike(tr, wantLike)
                scope.launch {
                    val ok = YandexMusicApi.toggleLikeTrack(tr.id, wantLike)
                    if (!ok && wantLike) YandexMusicApi.setLocalLike(tr, true)
                }
            },
            onDislike = {
                val tr = hero ?: return@LandscapePlayerScreen
                scope.launch { YandexMusicApi.dislikeTrack(tr.id) }
                player.next()
            },
            onSeekTo = { player.seekTo(it) },
            onSelectQueueIndex = { idx ->
                if (currentQueue.isNotEmpty()) player.playQueueIndex(idx)
                else if (activeQueue.isNotEmpty()) player.playFromQueue(activeQueue, idx, isWave = true, stationId = waveStationId)
            },
            onMore = { menuTrack = it }
        )
        return
    }

    Scaffold(
        snackbarHost = {
            SnackbarHost(snackbarHostState) { data ->
                Snackbar(
                    snackbarData = data,
                    containerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                    contentColor = MaterialTheme.colorScheme.onSurface,
                    shape = RoundedCornerShape(16.dp)
                )
            }
        },
        topBar = {
            if (selectedTab != 0 && openCollectionView == null) {
                CenterAlignedTopAppBar(
                    navigationIcon = {
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.secondaryContainer,
                            onClick = { showSettings = true },
                            modifier = Modifier.padding(start = 12.dp)
                        ) {
                            Text(
                                "v1.5.4 ❄",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                            )
                        }
                    },
                    title = {
                        Text(
                            when (selectedTab) {
                                1 -> "Поиск"
                                else -> "Коллекция"
                            },
                            fontWeight = FontWeight.Bold
                        )
                    },
                    actions = {
                        IconButton(onClick = { showSettings = true }) {
                            Icon(Icons.Default.Settings, contentDescription = "Настройки")
                        }
                    }
                )
            }
        },
        bottomBar = {
            Column {
                HorizontalDivider(
                    thickness = 0.5.dp,
                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)
                )
                NavigationBar(
                    containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                    tonalElevation = 0.dp
                ) {
                    val navColors = NavigationBarItemDefaults.colors(
                        selectedIconColor = MaterialTheme.colorScheme.primary,
                        selectedTextColor = MaterialTheme.colorScheme.primary,
                        indicatorColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.85f),
                        unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                        unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    NavigationBarItem(
                        selected = selectedTab == 0,
                        onClick = {
                            if (UiCustomization.hapticsEnabled) haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.TextHandleMove)
                            selectedTab = 0
                            openCollectionView = null
                        },
                        icon = { Icon(if (selectedTab == 0) Icons.Default.AutoAwesome else Icons.Default.Waves, null) },
                        label = { Text("Волна", fontWeight = if (selectedTab == 0) FontWeight.Bold else FontWeight.Medium) },
                        colors = navColors
                    )
                    NavigationBarItem(
                        selected = selectedTab == 1,
                        onClick = {
                            if (UiCustomization.hapticsEnabled) haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.TextHandleMove)
                            selectedTab = 1
                            openCollectionView = null
                        },
                        icon = { Icon(Icons.Default.Search, null) },
                        label = { Text("Поиск", fontWeight = if (selectedTab == 1) FontWeight.Bold else FontWeight.Medium) },
                        colors = navColors
                    )
                    NavigationBarItem(
                        selected = selectedTab == 2,
                        onClick = {
                            if (UiCustomization.hapticsEnabled) haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.TextHandleMove)
                            selectedTab = 2
                            openCollectionView = null
                        },
                        icon = { Icon(if (selectedTab == 2) Icons.Default.Favorite else Icons.Default.FavoriteBorder, null) },
                        label = { Text("Коллекция", fontWeight = if (selectedTab == 2) FontWeight.Bold else FontWeight.Medium) },
                        colors = navColors
                    )
                }
            }
        }
    ) { padding ->
        Box(
            modifier = Modifier
                .then(
                    if (selectedTab == 0) Modifier.padding(bottom = padding.calculateBottomPadding())
                    else Modifier.padding(padding)
                )
                .fillMaxSize()
        ) {
            when (selectedTab) {
                0 -> MyWaveFullScreen(
                    waveTracks = waveTracks,
                    currentTrack = currentTrack,
                    sourceLabel = sourceLabel,
                    likedTrackIds = likedTrackIds,
                    positionMs = positionMs,
                    durationMs = durationMs,
                    selectedStationId = waveStationId,
                    fckCount = fckCount,
                    isPlaying = isPlaying,
                    isLoading = isLoadingTrack || (isBusy && waveTracks.isEmpty()),
                    onSelectMood = { mood ->
                        waveStationId = mood.stationId
                        context.getSharedPreferences("yam3_ui", android.content.Context.MODE_PRIVATE)
                            .edit().putString("last_wave_station_id", mood.stationId).apply()
                        scope.launch {
                            isBusy = true
                            val fresh = YandexMusicApi.getWaveTracks(mood.stationId)
                            waveTracks = fresh
                            isBusy = false
                            if (fresh.isNotEmpty()) {
                                player.playFromQueue(fresh, 0, isWave = true, stationId = mood.stationId, sourceName = mood.label)
                            }
                        }
                    },
                    onPlayPauseWave = {
                        if (currentTrack != null) {
                            player.togglePlayPause()
                        } else if (waveTracks.isNotEmpty()) {
                            player.playFromQueue(waveTracks, 0, isWave = true, stationId = waveStationId, sourceName = "Моя волна")
                        } else {
                            scope.launch {
                                isBusy = true
                                val fresh = YandexMusicApi.getWaveTracks(waveStationId)
                                waveTracks = fresh
                                isBusy = false
                                if (fresh.isNotEmpty()) {
                                    player.playFromQueue(fresh, 0, isWave = true, stationId = waveStationId, sourceName = "Моя волна")
                                }
                            }
                        }
                    },
                    onToggleLike = { tr ->
                        if (tr.id.startsWith("sc:")) {
                            val (nowLiked, updated) = com.fckcensor.yam3.data.SoundCloudApi.toggleLikeScTrack(tr)
                            scLikedTracks = updated
                            likedTrackIds = if (nowLiked) likedTrackIds + tr.id else likedTrackIds - tr.id
                            scope.launch {
                                snackbarHostState.showSnackbar(
                                    if (nowLiked) "Добавлено в плейлист SoundCloud" else "Удалено из плейлиста SoundCloud"
                                )
                            }
                            return@MyWaveFullScreen
                        }
                        val wantLike = tr.id !in likedTrackIds
                        likedTrackIds = if (wantLike) likedTrackIds + tr.id else likedTrackIds - tr.id
                        likedTracks = if (wantLike) listOf(tr) + likedTracks.filter { it.id != tr.id }
                            else likedTracks.filter { it.id != tr.id }
                        scope.launch {
                            val ok = YandexMusicApi.toggleLikeTrack(tr.id, wantLike)
                            if (ok) {
                                snackbarHostState.showSnackbar(
                                    if (wantLike) "Добавлено в «Мне нравится»" else "Удалено из «Мне нравится»"
                                )
                            } else {
                                likedTrackIds = if (wantLike) likedTrackIds - tr.id else likedTrackIds + tr.id
                            }
                        }
                    },
                    onDislike = { tr ->
                        scope.launch {
                            YandexMusicApi.dislikeTrack(tr.id)
                            snackbarHostState.showSnackbar("Дизлайк отправлен")
                        }
                        player.next()
                    },
                    onSeekTo = { ms -> player.seekTo(ms) },
                    onNext = {
                        if (currentTrack == null && waveTracks.isNotEmpty()) {
                            player.playFromQueue(waveTracks, 0, isWave = true, stationId = waveStationId)
                        } else {
                            player.next()
                        }
                    },
                    onPrev = { player.prev() },
                    onOpenFullPlayer = { showFullPlayer = true },
                    onOpenTrackMenu = { menuTrack = it },
                    onOpenArtist = { openArtistFromTrack(it) },
                    onOpenWrapped = { showWrappedSheet = true },
                    onOpenSearch = { selectedTab = 1 },
                    onOpenSettings = { showSettings = true }
                )
                1 -> {
                    var searchAlbums by remember { mutableStateOf<List<AlbumItem>>(emptyList()) }
                    var searchArtists by remember { mutableStateOf<List<ArtistItem>>(emptyList()) }
                    var searchFckTracks by remember { mutableStateOf<List<TrackItem>>(emptyList()) }
                    var searchScTracks by remember { mutableStateOf<List<TrackItem>>(emptyList()) }
                    var searchFilter by remember { mutableIntStateOf(0) } // 0=Все, 1=Треки, 2=Альбомы, 3=Исполнители
                    var searchHistory by remember { mutableStateOf(YandexMusicApi.getSearchHistory(context)) }

                    LaunchedEffect(searchQuery) {
                        val q = searchQuery.trim()
                        if (q.isEmpty()) {
                            searchResults = emptyList()
                            searchAlbums = emptyList()
                            searchArtists = emptyList()
                            searchFckTracks = emptyList()
                            searchScTracks = emptyList()
                            return@LaunchedEffect
                        }
                        kotlinx.coroutines.delay(400)
                        isBusy = true
                        val bundle = YandexMusicApi.searchAll(q)
                        searchResults = bundle.tracks
                        searchAlbums = bundle.albums
                        searchArtists = bundle.artists
                        val yandexIds = bundle.tracks.map { it.id.substringBefore(':') }.toSet()
                        searchFckTracks = FckCensorEngine.searchRemoteTracks(q, excludeIds = yandexIds)
                        searchScTracks = com.fckcensor.yam3.data.SoundCloudApi.searchTracks(q, limit = 12)
                        isBusy = false
                    }

                    Column(Modifier.fillMaxSize()) {
                        OutlinedTextField(
                            value = searchQuery,
                            onValueChange = { searchQuery = it },
                            placeholder = { Text("Трек, исполнитель, альбом...") },
                            singleLine = true,
                            shape = RoundedCornerShape(28.dp),
                            leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                            trailingIcon = {
                                if (searchQuery.isNotEmpty()) {
                                    IconButton(onClick = { searchQuery = "" }) {
                                        Icon(Icons.Default.Close, contentDescription = "Очистить")
                                    }
                                }
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 8.dp)
                        )

                        if (searchQuery.isBlank()) {
                            if (searchHistory.isNotEmpty()) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 20.dp, vertical = 6.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        "История поиска",
                                        style = MaterialTheme.typography.titleSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    TextButton(onClick = {
                                        YandexMusicApi.clearSearchHistory(context)
                                        searchHistory = emptyList()
                                    }) {
                                        Text("Очистить")
                                    }
                                }
                                LazyColumn(
                                    contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 4.dp, bottom = 92.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    items(searchHistory) { item ->
                                        Surface(
                                            shape = RoundedCornerShape(16.dp),
                                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clickable {
                                                    when (item.type) {
                                                        "track" -> {
                                                            val tr = FckCensorEngine.applySpoof(
                                                                TrackItem(
                                                                    id = item.id,
                                                                    title = item.title,
                                                                    artist = item.subtitle,
                                                                    coverUrl = item.coverUrl,
                                                                    durationMs = item.durationMs
                                                                )
                                                            )
                                                            val station = "track:${tr.id}"
                                                            waveStationId = station
                                                            player.playFromQueue(
                                                                listOf(tr),
                                                                0,
                                                                isWave = true,
                                                                stationId = station,
                                                                sourceName = "Волна: ${tr.title}",
                                                                forceNewWaveSession = true
                                                            )
                                                        }
                                                        "album" -> {
                                                            val albId = item.id.toLongOrNull() ?: return@clickable
                                                            selectedAlbum = AlbumItem(albId, item.title, item.subtitle, 0, item.coverUrl)
                                                            returnTabAfterDetail = 1
                                                            openCollectionView = "album"
                                                            selectedTab = 2
                                                            scope.launch {
                                                                isBusy = true
                                                                albumTracks = YandexMusicApi.getAlbumTracks(albId)
                                                                isBusy = false
                                                            }
                                                        }
                                                        "artist" -> {
                                                            val artId = item.id.toLongOrNull() ?: return@clickable
                                                            selectedArtist = ArtistItem(artId, item.title, item.coverUrl)
                                                            returnTabAfterDetail = 1
                                                            openCollectionView = "artist"
                                                            selectedTab = 2
                                                            scope.launch {
                                                                isBusy = true
                                                                artistBriefInfo = YandexMusicApi.getArtistBriefInfo(artId)
                                                                artistTracks = artistBriefInfo?.popularTracks?.takeIf { it.isNotEmpty() }
                                                                    ?: YandexMusicApi.getArtistTracks(artId)
                                                                isBusy = false
                                                            }
                                                        }
                                                    }
                                                }
                                        ) {
                                            Row(
                                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                val imgShape = if (item.type == "artist") CircleShape else RoundedCornerShape(10.dp)
                                                Surface(
                                                    shape = imgShape,
                                                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                                    modifier = Modifier.size(46.dp)
                                                ) {
                                                    if (!item.coverUrl.isNullOrBlank()) {
                                                        AsyncImage(
                                                            model = item.coverUrl,
                                                            contentDescription = null,
                                                            contentScale = ContentScale.Crop,
                                                            modifier = Modifier.fillMaxSize()
                                                        )
                                                    } else {
                                                        Box(contentAlignment = Alignment.Center) {
                                                            Icon(
                                                                when (item.type) {
                                                                    "artist" -> Icons.Default.Person
                                                                    "album" -> Icons.Default.Album
                                                                    else -> Icons.Default.MusicNote
                                                                },
                                                                contentDescription = null,
                                                                modifier = Modifier.size(22.dp)
                                                            )
                                                        }
                                                    }
                                                }
                                                Spacer(Modifier.width(12.dp))
                                                Column(Modifier.weight(1f)) {
                                                    Text(
                                                        item.title,
                                                        style = MaterialTheme.typography.titleSmall,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
                                                    val typeLabel = when (item.type) {
                                                        "artist" -> "Исполнитель"
                                                        "album" -> if (item.subtitle.isNotBlank()) "Альбом · ${item.subtitle}" else "Альбом"
                                                        else -> if (item.subtitle.isNotBlank()) "Трек · ${item.subtitle}" else "Трек"
                                                    }
                                                    Text(
                                                        typeLabel,
                                                        style = MaterialTheme.typography.bodySmall,
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
                                                }
                                                IconButton(
                                                    onClick = { searchHistory = YandexMusicApi.removeSearchHistory(context, item.type, item.id) },
                                                    modifier = Modifier.size(32.dp)
                                                ) {
                                                    Icon(Icons.Default.Close, contentDescription = "Удалить", modifier = Modifier.size(16.dp))
                                                }
                                            }
                                        }
                                    }
                                }
                            } else {
                                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Icon(
                                            Icons.Default.Search,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
                                            modifier = Modifier.size(44.dp)
                                        )
                                        Text("Найди любимый трек или альбом", color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                }
                            }
                        } else {
                            LazyRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp)
                            ) {
                                items(
                                    listOf(
                                        Triple(0, "Всё", Icons.Default.Apps),
                                        Triple(3, "Исполнители (${searchArtists.size})", Icons.Default.Person),
                                        Triple(2, "Альбомы (${searchAlbums.size})", Icons.Default.Album),
                                        Triple(1, "Треки (${searchResults.size})", Icons.Default.MusicNote),
                                        Triple(4, "SoundCloud (${searchScTracks.size})", Icons.Default.Cloud)
                                    )
                                ) { (idx, label, icon) ->
                                    FilterChip(
                                        selected = searchFilter == idx,
                                        onClick = { searchFilter = idx },
                                        leadingIcon = { Icon(icon, null, modifier = Modifier.size(16.dp)) },
                                        label = { Text(label) },
                                        shape = RoundedCornerShape(20.dp)
                                    )
                                }
                            }

                            if (isBusy) {
                                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                    CircularProgressIndicator()
                                }
                            } else if (searchResults.isEmpty() && searchAlbums.isEmpty() && searchArtists.isEmpty() && searchFckTracks.isEmpty() && searchScTracks.isEmpty()) {
                                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                    Text("Ничего не найдено", color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            } else {
                                LazyColumn(
                                    modifier = Modifier.fillMaxSize(),
                                    contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 6.dp, bottom = 92.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    if ((searchFilter == 0 || searchFilter == 3) && searchArtists.isNotEmpty()) {
                                        item {
                                            Text(
                                                "Исполнители",
                                                style = MaterialTheme.typography.titleMedium,
                                                fontWeight = FontWeight.Bold,
                                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 4.dp)
                                            )
                                        }
                                        item {
                                            LazyRow(
                                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                                contentPadding = PaddingValues(horizontal = 4.dp)
                                            ) {
                                                items(searchArtists) { art ->
                                                    Column(
                                                        horizontalAlignment = Alignment.CenterHorizontally,
                                                        modifier = Modifier
                                                            .width(96.dp)
                                                            .clip(RoundedCornerShape(16.dp))
                                                            .clickable {
                                                                searchHistory = YandexMusicApi.addSearchHistory(
                                                                    context,
                                                                    SearchHistoryEntry("artist", art.id.toString(), art.name, "Исполнитель", art.coverUrl)
                                                                )
                                                                selectedArtist = art
                                                                returnTabAfterDetail = 1
                                                                openCollectionView = "artist"
                                                                selectedTab = 2
                                                                scope.launch {
                                                                    isBusy = true
                                                                    artistBriefInfo = YandexMusicApi.getArtistBriefInfo(art.id)
                                                                    artistTracks = artistBriefInfo?.popularTracks?.takeIf { it.isNotEmpty() }
                                                                        ?: YandexMusicApi.getArtistTracks(art.id)
                                                                    isBusy = false
                                                                }
                                                            }
                                                            .padding(vertical = 6.dp, horizontal = 4.dp)
                                                    ) {
                                                        Surface(
                                                            shape = CircleShape,
                                                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                                            modifier = Modifier.size(80.dp)
                                                        ) {
                                                            if (!art.coverUrl.isNullOrBlank()) {
                                                                AsyncImage(
                                                                    model = art.coverUrl,
                                                                    contentDescription = null,
                                                                    contentScale = ContentScale.Crop,
                                                                    modifier = Modifier.fillMaxSize()
                                                                )
                                                            } else {
                                                                Box(contentAlignment = Alignment.Center) {
                                                                    Icon(Icons.Default.Person, contentDescription = null, modifier = Modifier.size(34.dp))
                                                                }
                                                            }
                                                        }
                                                        Spacer(Modifier.height(6.dp))
                                                        Text(
                                                            art.name,
                                                            style = MaterialTheme.typography.labelMedium,
                                                            maxLines = 1,
                                                            overflow = TextOverflow.Ellipsis,
                                                            textAlign = TextAlign.Center
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                    }
                                    if ((searchFilter == 0 || searchFilter == 2) && searchAlbums.isNotEmpty()) {
                                        item {
                                            Text(
                                                "Альбомы",
                                                style = MaterialTheme.typography.titleMedium,
                                                fontWeight = FontWeight.Bold,
                                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 4.dp)
                                            )
                                        }
                                        item {
                                            LazyRow(
                                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                                contentPadding = PaddingValues(horizontal = 4.dp)
                                            ) {
                                                items(searchAlbums) { alb ->
                                                    Surface(
                                                        shape = RoundedCornerShape(18.dp),
                                                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                                                        modifier = Modifier
                                                            .width(132.dp)
                                                            .clickable {
                                                                searchHistory = YandexMusicApi.addSearchHistory(
                                                                    context,
                                                                    SearchHistoryEntry("album", alb.id.toString(), alb.title, alb.artist, alb.coverUrl)
                                                                )
                                                                selectedAlbum = alb
                                                                returnTabAfterDetail = 1
                                                                openCollectionView = "album"
                                                                selectedTab = 2
                                                                scope.launch {
                                                                    isBusy = true
                                                                    albumTracks = YandexMusicApi.getAlbumTracks(alb.id)
                                                                    isBusy = false
                                                                }
                                                            }
                                                    ) {
                                                        Column(Modifier.padding(8.dp)) {
                                                            AsyncImage(
                                                                model = alb.coverUrl,
                                                                contentDescription = null,
                                                                contentScale = ContentScale.Crop,
                                                                modifier = Modifier
                                                                    .size(116.dp)
                                                                    .clip(RoundedCornerShape(12.dp))
                                                            )
                                                            Spacer(Modifier.height(6.dp))
                                                            Text(
                                                                alb.title,
                                                                style = MaterialTheme.typography.labelLarge,
                                                                maxLines = 1,
                                                                overflow = TextOverflow.Ellipsis
                                                            )
                                                            Text(
                                                                alb.artist,
                                                                style = MaterialTheme.typography.labelSmall,
                                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                                maxLines = 1,
                                                                overflow = TextOverflow.Ellipsis
                                                            )
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                    }

                                    if ((searchFilter == 0 || searchFilter == 4) && searchScTracks.isNotEmpty()) {
                                        item {
                                            Text(
                                                "SoundCloud / Unreleased",
                                                style = MaterialTheme.typography.titleMedium,
                                                fontWeight = FontWeight.Bold,
                                                color = MaterialTheme.colorScheme.primary,
                                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 4.dp)
                                            )
                                        }
                                        itemsIndexed(searchScTracks) { idx, tr ->
                                            TrackRow(
                                                track = tr,
                                                isActive = tr.id == currentTrack?.id,
                                                onClick = {
                                                    player.playFromQueue(searchScTracks, idx, sourceName = "SoundCloud")
                                                },
                                                onMore = { menuTrack = tr }
                                            )
                                        }
                                    }

                                    if ((searchFilter == 0 || searchFilter == 1) && searchFckTracks.isNotEmpty()) {
                                        item {
                                            Text(
                                                "Удалённые / FckCensor ✎",
                                                style = MaterialTheme.typography.titleMedium,
                                                fontWeight = FontWeight.Bold,
                                                color = MaterialTheme.colorScheme.primary,
                                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 4.dp)
                                            )
                                        }
                                        itemsIndexed(searchFckTracks) { idx, tr ->
                                            TrackRow(
                                                track = tr,
                                                isActive = tr.id == currentTrack?.id,
                                                onClick = {
                                                    searchHistory = YandexMusicApi.addSearchHistory(
                                                        context,
                                                        SearchHistoryEntry("track", tr.id, tr.title, tr.artist, tr.coverUrl, tr.durationMs)
                                                    )
                                                    val station = "track:${tr.id}"
                                                    waveStationId = station
                                                    player.playFromQueue(
                                                        listOf(tr),
                                                        0,
                                                        isWave = true,
                                                        stationId = station,
                                                        sourceName = "Волна: ${tr.title}",
                                                        forceNewWaveSession = true
                                                    )
                                                },
                                                onMore = { menuTrack = tr }
                                            )
                                        }
                                    }

                                    if ((searchFilter == 0 || searchFilter == 1) && searchResults.isNotEmpty()) {
                                        item {
                                            Text(
                                                "Треки",
                                                style = MaterialTheme.typography.titleMedium,
                                                fontWeight = FontWeight.Bold,
                                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 4.dp)
                                            )
                                        }
                                        itemsIndexed(searchResults) { idx, tr ->
                                            TrackRow(
                                                track = tr,
                                                isActive = tr.id == currentTrack?.id,
                                                onClick = {
                                                    searchHistory = YandexMusicApi.addSearchHistory(
                                                        context,
                                                        SearchHistoryEntry("track", tr.id, tr.title, tr.artist, tr.coverUrl, tr.durationMs)
                                                    )
                                                    val station = "track:${tr.id}"
                                                    waveStationId = station
                                                    player.playFromQueue(
                                                        listOf(tr),
                                                        0,
                                                        isWave = true,
                                                        stationId = station,
                                                        sourceName = "Волна: ${tr.title}",
                                                        forceNewWaveSession = true
                                                    )
                                                },
                                                onMore = { menuTrack = tr }
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
                2 -> {
                    when (openCollectionView) {
                        "likes" -> CollectionDetailScreen(
                            title = "Мне нравится",
                            subtitle = "${likedTracks.size} треков",
                            coverUrl = null,
                            isLikes = true,
                            tracks = likedTracks,
                            currentTrackId = currentTrack?.id,
                            isPlaying = isPlaying && likedTracks.any { it.id == currentTrack?.id },
                            isBusy = isBusy,
                            isDownloadingAll = isDownloadingAll,
                            downloadProgressPercent = downloadProgressPercent,
                            onDownloadAll = {
                                if (!isDownloadingAll && likedTracks.isNotEmpty()) {
                                    isDownloadingAll = true
                                    scope.launch {
                                        val total = likedTracks.size
                                        val already = likedTracks.count { OfflineCacheManager.isDownloaded(it.id) }
                                        var doneCount = already
                                        downloadProgressPercent = (doneCount * 100) / total
                                        var okCount = 0
                                        val toDownload = likedTracks.filter { !OfflineCacheManager.isDownloaded(it.id) }
                                        snackbarHostState.showSnackbar("Скачивание ${toDownload.size} треков...")
                                        for (t in toDownload) {
                                            if (OfflineCacheManager.downloadTrack(t)) {
                                                okCount++
                                                doneCount++
                                                downloadedTracks = OfflineCacheManager.getDownloadedTracks()
                                                downloadProgressPercent = (doneCount * 100) / total
                                            }
                                        }
                                        downloadedTracks = OfflineCacheManager.getDownloadedTracks()
                                        isDownloadingAll = false
                                        snackbarHostState.showSnackbar("Скачано $okCount из ${toDownload.size} треков")
                                    }
                                }
                            },
                            onBack = { openCollectionView = null },
                            onPlayAll = {
                                if (likedTracks.any { it.id == currentTrack?.id }) player.togglePlayPause()
                                else if (likedTracks.isNotEmpty()) player.playFromQueue(likedTracks, 0, sourceName = "Мне нравится")
                            },
                            onPlayIndex = { idx -> player.playFromQueue(likedTracks, idx, sourceName = "Мне нравится") },
                            onMore = { menuTrack = it }
                        )
                        "artist" -> {
                            val art = selectedArtist
                            val brief = artistBriefInfo
                            val tracksList = brief?.popularTracks?.takeIf { it.isNotEmpty() } ?: artistTracks
                            ArtistDetailScreen(
                                artistName = brief?.artist?.name ?: art?.name ?: "Исполнитель",
                                coverUrl = brief?.artist?.coverUrl ?: art?.coverUrl,
                                isLiked = art != null && likedArtists.any { it.id == art.id },
                                onToggleLike = {
                                    val target = brief?.artist ?: art ?: return@ArtistDetailScreen
                                    val wantLike = likedArtists.none { it.id == target.id }
                                    likedArtists = if (wantLike) listOf(target) + likedArtists.filter { it.id != target.id }
                                        else likedArtists.filter { it.id != target.id }
                                    scope.launch {
                                        val ok = YandexMusicApi.toggleLikeArtist(target.id, wantLike)
                                        if (ok) {
                                            snackbarHostState.showSnackbar(
                                                if (wantLike) "Исполнитель добавлен в Коллекцию" else "Исполнитель удалён из Коллекции"
                                            )
                                        }
                                    }
                                },
                                popularTracks = tracksList,
                                recentReleases = brief?.recentReleases ?: emptyList(),
                                albums = brief?.albums ?: emptyList(),
                                playlists = brief?.playlists ?: emptyList(),
                                currentTrackId = currentTrack?.id,
                                isPlaying = isPlaying && tracksList.any { it.id == currentTrack?.id },
                                isBusy = isBusy,
                                onBack = { closeDetailView() },
                                onPlayAll = {
                                    if (tracksList.any { it.id == currentTrack?.id }) player.togglePlayPause()
                                    else if (tracksList.isNotEmpty()) player.playFromQueue(tracksList, 0, sourceName = art?.name ?: "Исполнитель")
                                },
                                onPlayArtistWave = {
                                    val artId = art?.id ?: return@ArtistDetailScreen
                                    val station = "artist:$artId"
                                    val name = "Волна: ${art.name}"
                                    selectedTab = 0
                                    openCollectionView = null
                                    scope.launch {
                                        isBusy = true
                                        val fresh = YandexMusicApi.startWaveSession(station)
                                        waveTracks = fresh
                                        isBusy = false
                                        if (fresh.isNotEmpty()) {
                                            player.playFromQueue(fresh, 0, isWave = true, stationId = station, sourceName = name)
                                        }
                                    }
                                },
                                onPlayTrackIndex = { idx -> player.playFromQueue(tracksList, idx, sourceName = art?.name ?: "Исполнитель") },
                                onPlayScTracks = { list, idx -> player.playFromQueue(list, idx, sourceName = "SoundCloud") },
                                onOpenAlbum = { alb ->
                                    selectedAlbum = alb
                                    openCollectionView = "album"
                                    scope.launch {
                                        isBusy = true
                                        albumTracks = YandexMusicApi.getAlbumTracks(alb.id)
                                        isBusy = false
                                    }
                                },
                                onOpenPlaylist = { pl ->
                                    selectedPlaylist = pl
                                    openCollectionView = "playlist"
                                    scope.launch {
                                        isBusy = true
                                        playlistTracks = YandexMusicApi.getPlaylistTracks(pl.uid, pl.kind)
                                        isBusy = false
                                    }
                                },
                                onMore = { menuTrack = it }
                            )
                        }
                        "playlist" -> {
                            val pl = selectedPlaylist
                            CollectionDetailScreen(
                                title = pl?.title ?: "Плейлист",
                                subtitle = "${playlistTracks.size} треков",
                                coverUrl = pl?.coverUrl,
                                isLikes = false,
                                tracks = playlistTracks,
                                currentTrackId = currentTrack?.id,
                                isPlaying = isPlaying && playlistTracks.any { it.id == currentTrack?.id },
                                isBusy = isBusy,
                                isDownloadingAll = isDownloadingAll,
                                downloadProgressPercent = downloadProgressPercent,
                                onDownloadAll = {
                                    if (!isDownloadingAll && playlistTracks.isNotEmpty()) {
                                        scope.launch {
                                            isDownloadingAll = true
                                            downloadProgressPercent = 0
                                            val toDownload = playlistTracks.filter { !OfflineCacheManager.isDownloaded(it.id) }
                                            if (toDownload.isEmpty()) {
                                                isDownloadingAll = false
                                                snackbarHostState.showSnackbar("Все треки плейлиста уже скачаны")
                                                return@launch
                                            }
                                            var done = 0
                                            for (item in toDownload) {
                                                OfflineCacheManager.downloadTrack(item)
                                                done++
                                                downloadProgressPercent = (done * 100) / toDownload.size
                                            }
                                            downloadedTracks = OfflineCacheManager.getDownloadedTracks()
                                            isDownloadingAll = false
                                            snackbarHostState.showSnackbar("Скачано треков: $done")
                                        }
                                    }
                                },
                                onBack = { closeDetailView() },
                                onPlayAll = {
                                    if (playlistTracks.any { it.id == currentTrack?.id }) player.togglePlayPause()
                                    else if (playlistTracks.isNotEmpty()) player.playFromQueue(playlistTracks, 0, sourceName = pl?.title ?: "Плейлист")
                                },
                                onPlayIndex = { idx -> player.playFromQueue(playlistTracks, idx, sourceName = pl?.title ?: "Плейлист") },
                                onMore = { menuTrack = it }
                            )
                        }
                        "album" -> {
                            val alb = selectedAlbum
                            CollectionDetailScreen(
                                title = alb?.title ?: "Альбом",
                                subtitle = alb?.artist?.ifBlank { "${albumTracks.size} треков" } ?: "${albumTracks.size} треков",
                                coverUrl = alb?.coverUrl,
                                isLikes = false,
                                isLikedItem = alb != null && likedAlbums.any { it.id == alb.id },
                                onToggleLikeItem = {
                                    val target = alb ?: return@CollectionDetailScreen
                                    val wantLike = likedAlbums.none { it.id == target.id }
                                    likedAlbums = if (wantLike) listOf(target) + likedAlbums.filter { it.id != target.id }
                                        else likedAlbums.filter { it.id != target.id }
                                    scope.launch {
                                        val ok = YandexMusicApi.toggleLikeAlbum(target.id, wantLike)
                                        if (ok) {
                                            snackbarHostState.showSnackbar(
                                                if (wantLike) "Альбом добавлен в Коллекцию" else "Альбом удалён из Коллекции"
                                            )
                                        }
                                    }
                                },
                                tracks = albumTracks,
                                currentTrackId = currentTrack?.id,
                                isPlaying = isPlaying && albumTracks.any { it.id == currentTrack?.id },
                                isBusy = isBusy,
                                isDownloadingAll = isDownloadingAll,
                                downloadProgressPercent = downloadProgressPercent,
                                onDownloadAll = {
                                    if (!isDownloadingAll && albumTracks.isNotEmpty()) {
                                        scope.launch {
                                            isDownloadingAll = true
                                            downloadProgressPercent = 0
                                            val toDownload = albumTracks.filter { !OfflineCacheManager.isDownloaded(it.id) }
                                            if (toDownload.isEmpty()) {
                                                isDownloadingAll = false
                                                snackbarHostState.showSnackbar("Весь альбом уже скачан")
                                                return@launch
                                            }
                                            var done = 0
                                            for (item in toDownload) {
                                                OfflineCacheManager.downloadTrack(item)
                                                done++
                                                downloadProgressPercent = (done * 100) / toDownload.size
                                            }
                                            downloadedTracks = OfflineCacheManager.getDownloadedTracks()
                                            isDownloadingAll = false
                                            snackbarHostState.showSnackbar("Альбом скачан: $done треков")
                                        }
                                    }
                                },
                                onBack = { closeDetailView() },
                                onPlayAll = {
                                    if (albumTracks.any { it.id == currentTrack?.id }) player.togglePlayPause()
                                    else if (albumTracks.isNotEmpty()) player.playFromQueue(albumTracks, 0, sourceName = alb?.title ?: "Альбом")
                                },
                                onPlayIndex = { idx -> player.playFromQueue(albumTracks, idx, sourceName = alb?.title ?: "Альбом") },
                                onMore = { menuTrack = it }
                            )
                        }
                        "downloaded" -> CollectionDetailScreen(
                            title = "Скачанное",
                            subtitle = "${downloadedTracks.size} офлайн-треков",
                            coverUrl = null,
                            isLikes = false,
                            tracks = downloadedTracks,
                            currentTrackId = currentTrack?.id,
                            isPlaying = isPlaying && downloadedTracks.any { it.id == currentTrack?.id },
                            isBusy = false,
                            onBack = { openCollectionView = null },
                            onPlayAll = {
                                if (downloadedTracks.any { it.id == currentTrack?.id }) player.togglePlayPause()
                                else if (downloadedTracks.isNotEmpty()) player.playFromQueue(downloadedTracks, 0, sourceName = "Скачанное")
                            },
                            onPlayIndex = { idx -> player.playFromQueue(downloadedTracks, idx, sourceName = "Скачанное") },
                            onMore = { menuTrack = it }
                        )
                        "custom_playlist" -> {
                            val cpl = selectedCustomPlaylist
                            val cplTracks = cpl?.tracks ?: emptyList()
                            CollectionDetailScreen(
                                title = cpl?.title ?: "Мой плейлист",
                                subtitle = cpl?.description?.ifBlank { "${cplTracks.size} треков" } ?: "${cplTracks.size} треков",
                                coverUrl = cplTracks.firstOrNull()?.coverUrl,
                                isLikes = false,
                                tracks = cplTracks,
                                currentTrackId = currentTrack?.id,
                                isPlaying = isPlaying && cplTracks.any { it.id == currentTrack?.id },
                                isBusy = false,
                                onBack = { closeDetailView() },
                                onPlayAll = {
                                    if (cplTracks.any { it.id == currentTrack?.id }) player.togglePlayPause()
                                    else if (cplTracks.isNotEmpty()) player.playFromQueue(cplTracks, 0, sourceName = cpl?.title ?: "Мой плейлист")
                                },
                                onPlayIndex = { idx -> player.playFromQueue(cplTracks, idx, sourceName = cpl?.title ?: "Мой плейлист") },
                                onMore = { menuTrack = it }
                            )
                        }
                        "sc_likes" -> CollectionDetailScreen(
                            title = "SoundCloud",
                            subtitle = "${scLikedTracks.size} треков",
                            coverUrl = scLikedTracks.firstOrNull()?.coverUrl,
                            isLikes = false,
                            tracks = scLikedTracks,
                            currentTrackId = currentTrack?.id,
                            isPlaying = isPlaying && scLikedTracks.any { it.id == currentTrack?.id },
                            isBusy = false,
                            onBack = { closeDetailView() },
                            onPlayAll = {
                                if (scLikedTracks.any { it.id == currentTrack?.id }) player.togglePlayPause()
                                else if (scLikedTracks.isNotEmpty()) player.playFromQueue(scLikedTracks, 0, sourceName = "SoundCloud")
                            },
                            onPlayIndex = { idx -> player.playFromQueue(scLikedTracks, idx, sourceName = "SoundCloud") },
                            onMore = { menuTrack = it }
                        )
                        "local" -> CollectionDetailScreen(
                            title = "Локальные треки",
                            subtitle = "${localTracks.size} файлов с устройства",
                            coverUrl = null,
                            isLikes = false,
                            tracks = localTracks,
                            currentTrackId = currentTrack?.id,
                            isPlaying = isPlaying && localTracks.any { it.id == currentTrack?.id },
                            isBusy = false,
                            onBack = { openCollectionView = null },
                            onPlayAll = {
                                if (localTracks.any { it.id == currentTrack?.id }) player.togglePlayPause()
                                else if (localTracks.isNotEmpty()) player.playFromQueue(localTracks, 0, sourceName = "Локальные")
                            },
                            onPlayIndex = { idx -> player.playFromQueue(localTracks, idx, sourceName = "Локальные") },
                            onMore = { menuTrack = it }
                        )
                        else -> CollectionHomeScreen(
                            likedTracks = likedTracks,
                            playlists = playlists,
                            likedAlbums = likedAlbums,
                            likedArtists = likedArtists,
                            customPlaylists = customPlaylists,
                            downloadedCount = downloadedTracks.size,
                            localCount = localTracks.size,
                            currentTrackId = currentTrack?.id,
                            isBusy = isBusy,
                            onPlayCollectionWave = {
                                val colStation = if (YandexMusicApi.uid > 0L) "playlist:${YandexMusicApi.uid}:3" else "user:onyourwave"
                                waveStationId = colStation
                                selectedTab = 0
                                scope.launch {
                                    isBusy = true
                                    val fresh = YandexMusicApi.startWaveSession(colStation)
                                    waveTracks = fresh
                                    isBusy = false
                                    if (fresh.isNotEmpty()) {
                                        player.playFromQueue(fresh, 0, isWave = true, stationId = colStation)
                                    }
                                }
                            },
                            onOpenLikes = { returnTabAfterDetail = 2; openCollectionView = "likes" },
                            onOpenDownloaded = {
                                returnTabAfterDetail = 2
                                downloadedTracks = OfflineCacheManager.getDownloadedTracks()
                                openCollectionView = "downloaded"
                            },
                            scLikedCount = scLikedTracks.size,
                            onOpenScLikes = {
                                scLikedTracks = com.fckcensor.yam3.data.SoundCloudApi.getLikedScTracks()
                                openCollectionView = "sc_likes"
                            },
                            onOpenLocal = {
                                returnTabAfterDetail = 2
                                localTracks = OfflineCacheManager.getLocalTracks()
                                openCollectionView = "local"
                            },
                            onImportLocal = { localAudioPicker.launch("audio/*") },
                            onPlayLikedIndex = { idx -> player.playFromQueue(likedTracks, idx, sourceName = "Мне нравится") },
                            onOpenPlaylist = { pl ->
                                returnTabAfterDetail = 2
                                selectedPlaylist = pl
                                openCollectionView = "playlist"
                                scope.launch {
                                    isBusy = true
                                    playlistTracks = YandexMusicApi.getPlaylistTracks(pl.uid, pl.kind)
                                    isBusy = false
                                }
                            },
                            onOpenAlbum = { alb ->
                                returnTabAfterDetail = 2
                                selectedAlbum = alb
                                openCollectionView = "album"
                                scope.launch {
                                    isBusy = true
                                    albumTracks = YandexMusicApi.getAlbumTracks(alb.id)
                                    isBusy = false
                                }
                            },
                            onOpenArtist = { art ->
                                returnTabAfterDetail = 2
                                selectedArtist = art
                                openCollectionView = "artist"
                                scope.launch {
                                    isBusy = true
                                    artistBriefInfo = YandexMusicApi.getArtistBriefInfo(art.id)
                                    artistTracks = artistBriefInfo?.popularTracks?.takeIf { it.isNotEmpty() }
                                        ?: YandexMusicApi.getArtistTracks(art.id)
                                    isBusy = false
                                }
                            },
                            onCreateCustomPlaylist = { showCreatePlaylistDialog = true },
                            onOpenWrapped = { showWrappedSheet = true },
                            onSyncPlaylists = {
                                scope.launch {
                                    isBusy = true
                                    playlists = YandexMusicApi.getPlaylists()
                                    isBusy = false
                                    snackbarHostState.showSnackbar("Синхронизировано плейлистов ЯМ: ${playlists.size}")
                                }
                            },
                            onOpenCustomPlaylist = { cpl ->
                                returnTabAfterDetail = 2
                                selectedCustomPlaylist = cpl
                                openCollectionView = "custom_playlist"
                            },
                            onDeleteCustomPlaylist = { cpl ->
                                customPlaylists = OfflineCacheManager.deleteCustomPlaylist(cpl.id)
                                scope.launch { snackbarHostState.showSnackbar("Плейлист «${cpl.title}» удалён") }
                            },
                            onMore = { menuTrack = it }
                        )
                    }
                }
            }

            // Floating overlay Mini-Player (never shifts layout or leaves a gap on Wave!)
            AnimatedVisibility(
                visible = selectedTab != 0 && currentTrack != null,
                enter = slideInVertically(initialOffsetY = { it }) + fadeIn(tween(220)),
                exit = slideOutVertically(targetOffsetY = { it }) + fadeOut(tween(180)),
                modifier = Modifier.align(Alignment.BottomCenter)
            ) {
                currentTrack?.let { tr ->
                    MiniPlayerBar(
                        track = tr,
                        isPlaying = isPlaying,
                        isLoading = isLoadingTrack,
                        onOpenFull = { showFullPlayer = true },
                        onToggle = { player.togglePlayPause() },
                        onNext = { player.next() },
                        onPrev = { player.prev() }
                    )
                }
            }
        }
    }

    // Fullscreen Material 3 Player Sheet
    if (showFullPlayer && currentTrack != null) {
        val tr = currentTrack!!
        val fullSheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        var showLyrics by remember { mutableStateOf(false) }
        var lyricsLines by remember(tr.id) { mutableStateOf<List<LyricLine>>(emptyList()) }
        var loadingLyrics by remember(tr.id) { mutableStateOf(false) }
        val lyricsListState = rememberLazyListState()

        LaunchedEffect(tr.id, showLyrics) {
            if (showLyrics && lyricsLines.isEmpty()) {
                loadingLyrics = true
                lyricsLines = YandexMusicApi.fetchSyncedLyrics(tr.artist, tr.title, tr.id)
                loadingLyrics = false
            }
        }

        val activeLyricIdx = remember(positionMs, lyricsLines) {
            if (lyricsLines.isEmpty() || lyricsLines.first().timeMs < 0L) -1
            else lyricsLines.indexOfLast { it.timeMs <= positionMs }
        }

        LaunchedEffect(tr.id) {
            lyricsListState.scrollToItem(0)
        }

        LaunchedEffect(activeLyricIdx, showLyrics) {
            if (showLyrics && activeLyricIdx >= 0) {
                lyricsListState.animateScrollToItem(activeLyricIdx, scrollOffset = 0)
            }
        }

        var showPlayerDropdown by remember { mutableStateOf(false) }
        ModalBottomSheet(
            onDismissRequest = { showFullPlayer = false },
            sheetState = fullSheetState,
            dragHandle = {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 4.dp, start = 4.dp, end = 4.dp)
                ) {
                    BottomSheetDefaults.DragHandle(modifier = Modifier.align(Alignment.Center))
                    Box(modifier = Modifier.align(Alignment.CenterEnd)) {
                        IconButton(onClick = { showPlayerDropdown = true }) {
                            Icon(Icons.Default.MoreVert, contentDescription = "Ещё")
                        }
                        DropdownMenu(
                            expanded = showPlayerDropdown,
                            onDismissRequest = { showPlayerDropdown = false },
                            offset = androidx.compose.ui.unit.DpOffset(x = (-8).dp, y = 4.dp),
                            shape = RoundedCornerShape(20.dp),
                            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                            border = androidx.compose.foundation.BorderStroke(
                                1.dp,
                                MaterialTheme.colorScheme.primary.copy(alpha = 0.22f)
                            )
                        ) {
                            DropdownMenuItem(
                                text = { Text("Моя волна по треку") },
                                leadingIcon = { Icon(Icons.Default.AutoAwesome, null) },
                                onClick = {
                                    showPlayerDropdown = false
                                    showFullPlayer = false
                                    val station = "track:${tr.id}"
                                    waveStationId = station
                                    selectedTab = 0
                                    scope.launch {
                                        isBusy = true
                                        val fresh = YandexMusicApi.startWaveSession(station)
                                        waveTracks = fresh
                                        isBusy = false
                                        if (fresh.isNotEmpty()) {
                                            player.playFromQueue(
                                                fresh,
                                                0,
                                                isWave = true,
                                                stationId = station,
                                                sourceName = "Волна: ${tr.title}"
                                            )
                                        } else {
                                            snackbarHostState.showSnackbar("Не удалось запустить волну по треку")
                                        }
                                    }
                                }
                            )
                            if ((tr.artistId ?: 0L) > 0L) {
                                DropdownMenuItem(
                                    text = { Text("Моя волна по исполнителю") },
                                    leadingIcon = { Icon(Icons.Default.PersonSearch, null) },
                                    onClick = {
                                        showPlayerDropdown = false
                                        showFullPlayer = false
                                        val station = "artist:${tr.artistId}"
                                        waveStationId = station
                                        selectedTab = 0
                                        scope.launch {
                                            isBusy = true
                                            val fresh = YandexMusicApi.startWaveSession(station)
                                            waveTracks = fresh
                                            isBusy = false
                                            if (fresh.isNotEmpty()) {
                                                player.playFromQueue(
                                                    fresh,
                                                    0,
                                                    isWave = true,
                                                    stationId = station,
                                                    sourceName = "Волна: ${tr.artist}"
                                                )
                                            } else {
                                                snackbarHostState.showSnackbar("Не удалось запустить волну по исполнителю")
                                            }
                                        }
                                    }
                                )
                            }
                            DropdownMenuItem(
                                text = { Text("Не предлагать артиста") },
                                leadingIcon = { Icon(Icons.Default.Block, null) },
                                onClick = {
                                    showPlayerDropdown = false
                                    UiCustomization.blockArtist(context, tr.artist)
                                    scope.launch { snackbarHostState.showSnackbar("Артист «${tr.artist}» добавлен в чёрный список") }
                                    player.next()
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("Скорость / Slowed / Nightcore") },
                                leadingIcon = { Icon(Icons.Default.Speed, null) },
                                onClick = {
                                    showPlayerDropdown = false
                                    showSpeedPitchDialog = true
                                }
                            )
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        when {
                                            sleepTimerEndMs == -1L -> "Таймер сна: До конца"
                                            sleepTimerEndMs > 0L -> "Таймер сна: Вкл"
                                            else -> "Таймер сна"
                                        }
                                    )
                                },
                                leadingIcon = { Icon(Icons.Default.Bedtime, null) },
                                onClick = {
                                    showPlayerDropdown = false
                                    showSleepDialog = true
                                }
                            )
                            val alreadyOff = OfflineCacheManager.isDownloaded(tr.id)
                            DropdownMenuItem(
                                text = { Text(if (alreadyOff) "Удалить из офлайна" else "Скачать трек") },
                                leadingIcon = { Icon(if (alreadyOff) Icons.Default.Delete else Icons.Default.Download, null) },
                                onClick = {
                                    showPlayerDropdown = false
                                    if (alreadyOff) {
                                        OfflineCacheManager.deleteDownloaded(tr.id)
                                        downloadedTracks = OfflineCacheManager.getDownloadedTracks()
                                        scope.launch { snackbarHostState.showSnackbar("Удалено из офлайна") }
                                    } else {
                                        scope.launch {
                                            snackbarHostState.showSnackbar("Скачивание ${tr.title}...")
                                            val ok = OfflineCacheManager.downloadTrack(tr)
                                            downloadedTracks = OfflineCacheManager.getDownloadedTracks()
                                            snackbarHostState.showSnackbar(if (ok) "Скачано для офлайна!" else "Ошибка скачивания")
                                        }
                                    }
                                }
                            )
                            if (!tr.isSpoofed) {
                                DropdownMenuItem(
                                    text = { Text("Сообщить о цензуре") },
                                    leadingIcon = { Icon(Icons.Default.Flag, null) },
                                    onClick = {
                                        showPlayerDropdown = false
                                        scope.launch {
                                            val ok = FckCensorEngine.reportCensorship(tr.id)
                                            snackbarHostState.showSnackbar(
                                                if (ok) "Спасибо! Заявка отправлена в FckCensor"
                                                else "Не удалось отправить заявку (проверь VPN)"
                                            )
                                        }
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text("Подмена трека (FckCensor)") },
                                    leadingIcon = { Icon(Icons.Default.Edit, null) },
                                    onClick = {
                                        showPlayerDropdown = false
                                        spoofDialogTrack = tr
                                    }
                                )
                            }
                        }
                    }
                }
            },
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(top = 68.dp)
        ) {
            Box(modifier = Modifier.fillMaxWidth()) {
                // Adaptive blurred cover art backdrop + Monet scrim
                if (UiCustomization.playerBlurBackdrop && !tr.coverUrl.isNullOrBlank()) {
                    AsyncImage(
                        model = tr.coverUrl,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .matchParentSize()
                            .graphicsLayer { alpha = 0.24f }
                            .blur(38.dp)
                    )
                }
                Box(
                    modifier = Modifier
                        .matchParentSize()
                        .background(
                            Brush.verticalGradient(
                                colors = listOf(
                                    MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = 0.65f),
                                    MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.16f),
                                    MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = 0.94f)
                                )
                            )
                        )
                )
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 24.dp, vertical = 4.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                var fullSwipeTotal by remember { mutableFloatStateOf(0f) }
                Crossfade(targetState = showLyrics, animationSpec = tween(250), label = "coverLyrics") { lyricsMode ->
                    if (lyricsMode) {
                        val beatEnergy by com.fckcensor.yam3.AudioBeatAnalyzer.beatEnergy.collectAsState()
                        val smoothBeat by animateFloatAsState(
                            targetValue = if (isPlaying) beatEnergy else 0f,
                            animationSpec = tween(90, easing = androidx.compose.animation.core.LinearEasing),
                            label = "lyricsBeat"
                        )
                        val primaryColor = MaterialTheme.colorScheme.primary
                        val tertiaryColor = MaterialTheme.colorScheme.tertiary
                        val scrimBase = MaterialTheme.colorScheme.surfaceContainerHighest

                        Surface(
                            shape = RoundedCornerShape(28.dp),
                            color = scrimBase,
                            border = androidx.compose.foundation.BorderStroke(
                                1.dp,
                                primaryColor.copy(alpha = (0.18f + smoothBeat * 0.28f).coerceAtMost(0.55f))
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(352.dp)
                        ) {
                            Box(Modifier.fillMaxSize()) {
                                // Ambient blurred cover art backdrop
                                if (!tr.coverUrl.isNullOrBlank()) {
                                    AsyncImage(
                                        model = tr.coverUrl,
                                        contentDescription = null,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .graphicsLayer {
                                                alpha = 0.34f + smoothBeat * 0.14f
                                                scaleX = 1.25f + smoothBeat * 0.08f
                                                scaleY = 1.25f + smoothBeat * 0.08f
                                            }
                                    )
                                }
                                // Beat-reactive Monet gradient overlay
                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .background(
                                            Brush.verticalGradient(
                                                colors = listOf(
                                                    scrimBase.copy(alpha = 0.86f),
                                                    primaryColor.copy(alpha = 0.14f + smoothBeat * 0.12f),
                                                    tertiaryColor.copy(alpha = 0.12f),
                                                    scrimBase.copy(alpha = 0.90f)
                                                )
                                            )
                                        )
                                )

                                when {
                                    loadingLyrics -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                        CircularProgressIndicator(strokeWidth = 3.dp)
                                    }
                                    lyricsLines.isEmpty() -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                            Icon(
                                                Icons.Default.Lyrics,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                                                modifier = Modifier.size(32.dp)
                                            )
                                            Text("Текст для этого трека не найден", color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        }
                                    }
                                    else -> {
                                        LazyColumn(
                                            state = lyricsListState,
                                            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 112.dp),
                                            verticalArrangement = Arrangement.spacedBy(16.dp),
                                            modifier = Modifier.fillMaxSize()
                                        ) {
                                            itemsIndexed(lyricsLines) { idx, line ->
                                                val isCurrent = idx == activeLyricIdx
                                                val dist = if (activeLyricIdx < 0) 0 else kotlin.math.abs(idx - activeLyricIdx)
                                                val targetAlpha = when {
                                                    activeLyricIdx < 0 -> 0.85f
                                                    isCurrent -> 1f
                                                    dist == 1 -> 0.50f
                                                    else -> 0.24f
                                                }
                                                val targetScale = when {
                                                    isCurrent -> 1.05f
                                                    dist == 1 -> 0.96f
                                                    else -> 0.92f
                                                }
                                                val lineScale by animateFloatAsState(
                                                    targetValue = targetScale,
                                                    animationSpec = tween(520),
                                                    label = "lyricScale"
                                                )
                                                val lineAlpha by animateFloatAsState(
                                                    targetValue = targetAlpha,
                                                    animationSpec = tween(520),
                                                    label = "lyricAlpha"
                                                )
                                                val lineColor by animateColorAsState(
                                                    targetValue = if (isCurrent) MaterialTheme.colorScheme.onSurface
                                                    else MaterialTheme.colorScheme.onSurfaceVariant,
                                                    animationSpec = tween(520),
                                                    label = "lyricColor"
                                                )
                                                val rowBgColor by animateColorAsState(
                                                    targetValue = if (isCurrent) primaryColor.copy(alpha = 0.16f)
                                                    else Color.Transparent,
                                                    animationSpec = tween(520),
                                                    label = "lyricRowBg"
                                                )
                                                val blurDp = when {
                                                    activeLyricIdx < 0 || isCurrent -> 0.dp
                                                    dist == 1 -> 1.5.dp
                                                    else -> 3.dp
                                                }
                                                Box(
                                                    contentAlignment = Alignment.Center,
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .clip(RoundedCornerShape(16.dp))
                                                        .background(rowBgColor)
                                                        .clickable(enabled = line.timeMs >= 0L) {
                                                            if (line.timeMs >= 0L) player.seekTo(line.timeMs)
                                                        }
                                                        .padding(horizontal = 14.dp, vertical = 10.dp)
                                                        .graphicsLayer {
                                                            scaleX = lineScale
                                                            scaleY = lineScale
                                                            alpha = lineAlpha
                                                        }
                                                        .then(
                                                            if (blurDp > 0.dp) Modifier.blur(blurDp)
                                                            else Modifier
                                                        )
                                                ) {
                                                    Text(
                                                        text = line.text,
                                                        style = if (isCurrent) MaterialTheme.typography.headlineSmall
                                                        else MaterialTheme.typography.titleLarge,
                                                        fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.SemiBold,
                                                        color = lineColor,
                                                        textAlign = TextAlign.Center,
                                                        modifier = Modifier.fillMaxWidth()
                                                    )
                                                }
                                            }
                                        }
                                        // Soft top & bottom fade masks
                                        Box(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .height(48.dp)
                                                .align(Alignment.TopCenter)
                                                .background(Brush.verticalGradient(listOf(scrimBase, Color.Transparent)))
                                        )
                                        // Share quote card pill
                                        val accentInt = primaryColor.toArgb()
                                        FilledTonalButton(
                                            onClick = {
                                                val startIdx = (activeLyricIdx.coerceAtLeast(0)).coerceIn(0, (lyricsLines.size - 1).coerceAtLeast(0))
                                                val chosenLines = lyricsLines
                                                    .drop(startIdx)
                                                    .map { it.text.trim() }
                                                    .filter { it.isNotBlank() }
                                                    .take(4)
                                                    .ifEmpty { listOf(tr.title) }
                                                scope.launch {
                                                    QuoteCardSharer.shareQuoteCard(context, tr, chosenLines, accentInt)
                                                }
                                            },
                                            shape = CircleShape,
                                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                                            modifier = Modifier
                                                .align(Alignment.TopEnd)
                                                .padding(10.dp)
                                                .height(34.dp)
                                        ) {
                                            Icon(Icons.Default.Share, null, modifier = Modifier.size(15.dp))
                                            Spacer(Modifier.width(4.dp))
                                            Text("Цитата", style = MaterialTheme.typography.labelMedium)
                                        }
                                        Box(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .height(48.dp)
                                                .align(Alignment.BottomCenter)
                                                .background(Brush.verticalGradient(listOf(Color.Transparent, scrimBase)))
                                        )
                                    }
                                }
                            }
                        }
                    } else {
                        val fullCoverShape = UiCustomization.resolveCoverShape()
                        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                            Surface(
                                shape = fullCoverShape,
                                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                shadowElevation = 18.dp,
                                border = androidx.compose.foundation.BorderStroke(
                                    1.dp,
                                    MaterialTheme.colorScheme.primary.copy(alpha = 0.22f)
                                ),
                                modifier = Modifier
                                    .size(276.dp)
                                    .clip(fullCoverShape)
                                    .pointerInput(tr.id) {
                                        detectHorizontalDragGestures(
                                            onDragStart = { fullSwipeTotal = 0f },
                                            onDragEnd = {
                                                if (fullSwipeTotal < -60f) player.next()
                                                else if (fullSwipeTotal > 60f) player.prev()
                                                fullSwipeTotal = 0f
                                            },
                                            onHorizontalDrag = { _, dragAmount -> fullSwipeTotal += dragAmount }
                                        )
                                    }
                            ) {
                                Crossfade(
                                    targetState = Pair(tr.id, tr.coverUrl),
                                    animationSpec = tween(260),
                                    label = "fullPlayerCover"
                                ) { (trackId, url) ->
                                    key(trackId, url) {
                                        if (!url.isNullOrBlank()) {
                                            AsyncImage(
                                                model = url,
                                                contentDescription = null,
                                                contentScale = ContentScale.Crop,
                                                modifier = Modifier.fillMaxSize()
                                            )
                                        } else {
                                            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                                Icon(
                                                    Icons.Default.MusicNote,
                                                    contentDescription = null,
                                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    modifier = Modifier.size(64.dp)
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        tr.title,
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    if (tr.isExplicit) {
                        Surface(
                            shape = RoundedCornerShape(4.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerHighest
                        ) {
                            Text(
                                "E",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                            )
                        }
                    }
                    if (tr.isSpoofed || FckCensorEngine.isTrackSpoofed(tr.id)) {
                        Icon(
                            Icons.Default.Edit,
                            contentDescription = "FckCensor",
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
                Text(
                    tr.artist,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.primary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .clickable { openArtistFromTrack(tr) }
                        .padding(horizontal = 8.dp, vertical = 2.dp)
                )
                val dur = durationMs.coerceAtLeast(1L)
                val progressFrac = (positionMs.toFloat() / dur.toFloat()).coerceIn(0f, 1f)
                when (UiCustomization.progressBarStyle) {
                    1 -> Slider(
                        value = progressFrac,
                        onValueChange = { frac -> player.seekTo((frac * dur).toLong()) },
                        modifier = Modifier.fillMaxWidth()
                    )
                    2 -> Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(24.dp)
                            .pointerInput(dur) {
                                detectTapGestures { offset ->
                                    if (size.width > 0) {
                                        val frac = (offset.x / size.width.toFloat()).coerceIn(0f, 1f)
                                        player.seekTo((frac * dur).toLong())
                                    }
                                }
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        LinearProgressIndicator(
                            progress = { progressFrac },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(4.dp)
                                .clip(CircleShape)
                        )
                    }
                    else -> SquigglyProgressBar(
                        progress = progressFrac,
                        isPlaying = isPlaying,
                        onSeek = { frac -> player.seekTo((frac * dur).toLong()) },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(formatTime(positionMs), style = MaterialTheme.typography.labelSmall)
                    Text(formatTime(durationMs), style = MaterialTheme.typography.labelSmall)
                }
                val isFullLiked = tr.id in likedTrackIds
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    IconButton(onClick = {
                        scope.launch {
                            YandexMusicApi.dislikeTrack(tr.id)
                            snackbarHostState.showSnackbar("Дизлайк отправлен")
                        }
                        player.next()
                    }) {
                        Icon(Icons.Default.ThumbDownOffAlt, contentDescription = "Дизлайк")
                    }
                    FilledTonalIconButton(
                        onClick = {
                            if (UiCustomization.hapticsEnabled) haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.TextHandleMove)
                            player.prev()
                        },
                        shape = SoftHexShape(),
                        modifier = Modifier.size(56.dp)
                    ) {
                        Icon(Icons.Default.SkipPrevious, null, modifier = Modifier.size(28.dp))
                    }
                    val fullPlayDepth by animateFloatAsState(
                        targetValue = if (isPlaying) 0.11f else 0.0f,
                        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessLow),
                        label = "fullPlayMorph"
                    )
                    FloatingActionButton(
                        onClick = {
                            if (UiCustomization.hapticsEnabled) haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.LongPress)
                            player.togglePlayPause()
                        },
                        shape = ScallopedShape(lobes = 4, depth = fullPlayDepth),
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.size(76.dp)
                    ) {
                        Icon(
                            if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                            null,
                            modifier = Modifier.size(36.dp)
                        )
                    }
                    FilledTonalIconButton(onClick = { player.next() }, shape = SoftHexShape(), modifier = Modifier.size(52.dp)) {
                        Icon(Icons.Default.SkipNext, null, modifier = Modifier.size(26.dp))
                    }
                    IconButton(onClick = {
                        if (tr.id.startsWith("sc:")) {
                            val (nowLiked, updated) = com.fckcensor.yam3.data.SoundCloudApi.toggleLikeScTrack(tr)
                            scLikedTracks = updated
                            likedTrackIds = if (nowLiked) likedTrackIds + tr.id else likedTrackIds - tr.id
                            scope.launch {
                                snackbarHostState.showSnackbar(
                                    if (nowLiked) "Добавлено в плейлист SoundCloud" else "Удалено из плейлиста SoundCloud"
                                )
                            }
                            return@IconButton
                        }
                        val wantLike = !isFullLiked
                        likedTrackIds = if (wantLike) likedTrackIds + tr.id else likedTrackIds - tr.id
                        likedTracks = if (wantLike) listOf(tr) + likedTracks.filter { it.id != tr.id }
                            else likedTracks.filter { it.id != tr.id }
                        if (tr.isSpoofed || !wantLike) YandexMusicApi.setLocalLike(tr, wantLike)
                        scope.launch {
                            val ok = YandexMusicApi.toggleLikeTrack(tr.id, wantLike)
                            if (!ok && wantLike) {
                                YandexMusicApi.setLocalLike(tr, true)
                            }
                        }
                    }) {
                        Icon(
                            if (isFullLiked) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                            contentDescription = "Лайк",
                            tint = if (isFullLiked) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(top = 4.dp, bottom = 8.dp)
                ) {
                    FilledTonalIconButton(
                        onClick = {
                            haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.TextHandleMove)
                            player.toggleShuffle()
                        },
                        shape = CircleShape,
                        colors = IconButtonDefaults.filledTonalIconButtonColors(
                            containerColor = if (shuffleEnabled) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh,
                            contentColor = if (shuffleEnabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                        ),
                        modifier = Modifier.size(40.dp)
                    ) {
                        Icon(Icons.Default.Shuffle, contentDescription = "Перемешивание", modifier = Modifier.size(20.dp))
                    }
                    FilledTonalButton(
                        onClick = { showLyrics = !showLyrics },
                        shape = CircleShape,
                        colors = ButtonDefaults.filledTonalButtonColors(
                            containerColor = if (showLyrics) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh,
                            contentColor = if (showLyrics) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                        ),
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 0.dp),
                        modifier = Modifier.height(40.dp)
                    ) {
                        Icon(Icons.Default.Lyrics, null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Текст", style = MaterialTheme.typography.labelLarge)
                    }
                    if (!isWaveActive) {
                        FilledTonalButton(
                            onClick = { showQueueSheet = true },
                            shape = CircleShape,
                            colors = ButtonDefaults.filledTonalButtonColors(
                                containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                                contentColor = MaterialTheme.colorScheme.onSurfaceVariant
                            ),
                            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 0.dp),
                            modifier = Modifier.height(40.dp)
                        ) {
                            Icon(Icons.AutoMirrored.Filled.QueueMusic, null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Очередь", style = MaterialTheme.typography.labelLarge)
                        }
                    }
                    FilledTonalIconButton(
                        onClick = {
                            haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.TextHandleMove)
                            player.cycleRepeatMode()
                        },
                        shape = CircleShape,
                        colors = IconButtonDefaults.filledTonalIconButtonColors(
                            containerColor = if (repeatMode > 0) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh,
                            contentColor = if (repeatMode > 0) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                        ),
                        modifier = Modifier.size(40.dp)
                    ) {
                        Icon(
                            if (repeatMode == 2) Icons.Default.RepeatOne else Icons.Default.Repeat,
                            contentDescription = "Повтор",
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }
            }
        }
    }

    // FckCensor Track Menu BottomSheet
    menuTrack?.let { tr ->
        ModalBottomSheet(onDismissRequest = { menuTrack = null }) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    AsyncImage(
                        model = tr.coverUrl,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .size(52.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(MaterialTheme.colorScheme.surfaceContainerHighest)
                    )
                    Column(Modifier.weight(1f)) {
                        Text(
                            tr.title,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            tr.artist,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                Spacer(Modifier.height(4.dp))
                FilledTonalButton(
                    onClick = {
                        val target = tr
                        menuTrack = null
                        val station = "track:${target.id}"
                        waveStationId = station
                        selectedTab = 0
                        scope.launch {
                            isBusy = true
                            val fresh = YandexMusicApi.startWaveSession(station)
                            waveTracks = fresh
                            isBusy = false
                            if (fresh.isNotEmpty()) {
                                player.playFromQueue(
                                    fresh,
                                    0,
                                    isWave = true,
                                    stationId = station,
                                    sourceName = "Волна: ${target.title}"
                                )
                            } else {
                                snackbarHostState.showSnackbar("Не удалось запустить волну по треку")
                            }
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Default.AutoAwesome, null)
                    Spacer(Modifier.width(8.dp))
                    Text("Моя волна по треку")
                }
                if ((tr.artistId ?: 0L) > 0L) {
                    FilledTonalButton(
                        onClick = {
                            val target = tr
                            menuTrack = null
                            val station = "artist:${target.artistId}"
                            waveStationId = station
                            selectedTab = 0
                            scope.launch {
                                isBusy = true
                                val fresh = YandexMusicApi.startWaveSession(station)
                                waveTracks = fresh
                                isBusy = false
                                if (fresh.isNotEmpty()) {
                                    player.playFromQueue(
                                        fresh,
                                        0,
                                        isWave = true,
                                        stationId = station,
                                        sourceName = "Волна: ${target.artist}"
                                    )
                                } else {
                                    snackbarHostState.showSnackbar("Не удалось запустить волну по исполнителю")
                                }
                            }
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Default.PersonSearch, null)
                        Spacer(Modifier.width(8.dp))
                        Text("Моя волна по исполнителю")
                    }
                }
                if (playlists.any { it.uid == YandexMusicApi.uid }) {
                    FilledTonalButton(
                        onClick = {
                            val target = tr
                            menuTrack = null
                            addToYandexPlaylistTrack = target
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.AutoMirrored.Filled.PlaylistAdd, null)
                        Spacer(Modifier.width(8.dp))
                        Text("В плейлист Яндекс Музыки")
                    }
                }
                FilledTonalButton(
                    onClick = {
                        val target = tr
                        menuTrack = null
                        UiCustomization.blockArtist(context, target.artist)
                        scope.launch { snackbarHostState.showSnackbar("Артист «${target.artist}» добавлен в чёрный список") }
                        if (target.id == currentTrack?.id) player.next()
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Default.Block, null)
                    Spacer(Modifier.width(8.dp))
                    Text("Не предлагать артиста")
                }
                FilledTonalButton(
                    onClick = {
                        menuTrack = null
                        showSleepDialog = true
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Default.Bedtime, null)
                    Spacer(Modifier.width(8.dp))
                    Text(
                        when {
                            sleepTimerEndMs == -1L -> "Таймер сна: До конца трека"
                            sleepTimerEndMs > 0L -> "Таймер сна: Активен"
                            else -> "Таймер сна"
                        }
                    )
                }
                if (tr.id != currentTrack?.id) {
                    FilledTonalButton(
                        onClick = {
                            val target = tr
                            menuTrack = null
                            player.playNext(target)
                            scope.launch { snackbarHostState.showSnackbar("Поставлено следующим: ${target.title}") }
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Default.QueuePlayNext, null)
                        Spacer(Modifier.width(8.dp))
                        Text("Играть следующим")
                    }
                }
                val alreadyOffline = OfflineCacheManager.isDownloaded(tr.id)
                FilledTonalButton(
                    onClick = {
                        val target = tr
                        menuTrack = null
                        if (alreadyOffline) {
                            OfflineCacheManager.deleteDownloaded(target.id)
                            downloadedTracks = OfflineCacheManager.getDownloadedTracks()
                            localTracks = OfflineCacheManager.getLocalTracks()
                            scope.launch { snackbarHostState.showSnackbar("Удалено из офлайна") }
                        } else {
                            scope.launch {
                                snackbarHostState.showSnackbar("Скачивание ${target.title}...")
                                val ok = OfflineCacheManager.downloadTrack(target)
                                downloadedTracks = OfflineCacheManager.getDownloadedTracks()
                                snackbarHostState.showSnackbar(
                                    if (ok) "Скачано для офлайна!" else "Ошибка скачивания"
                                )
                            }
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(if (alreadyOffline) Icons.Default.Delete else Icons.Default.Download, null)
                    Spacer(Modifier.width(8.dp))
                    Text(if (alreadyOffline) "Удалить из скачанных" else "Скачать для офлайна")
                }
                FilledTonalButton(
                    onClick = {
                        val target = tr
                        menuTrack = null
                        scope.launch {
                            val ok = FckCensorEngine.reportCensorship(target.id)
                            snackbarHostState.showSnackbar(
                                if (ok) "Спасибо! Заявка отправлена в FckCensor"
                                else "Не удалось отправить заявку (проверь VPN)"
                            )
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Default.Flag, null)
                    Spacer(Modifier.width(8.dp))
                    Text("Сообщить о цензуре")
                }
                Button(
                    onClick = {
                        spoofDialogTrack = tr
                        menuTrack = null
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Default.Edit, null)
                    Spacer(Modifier.width(8.dp))
                    Text("Подменить трек вручную")
                }
                Spacer(Modifier.height(20.dp))
            }
        }
    }

    // Sleep Timer Dialog
    if (showSleepDialog) {
        AlertDialog(
            onDismissRequest = { showSleepDialog = false },
            title = { Text("Таймер сна") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(
                        0 to "Выключить таймер",
                        -1 to "До конца текущего трека",
                        15 to "Через 15 минут",
                        30 to "Через 30 минут",
                        60 to "Через 60 минут"
                    ).forEach { (mins, label) ->
                        FilledTonalButton(
                            onClick = {
                                player.setSleepTimer(mins)
                                showSleepDialog = false
                                scope.launch {
                                    snackbarHostState.showSnackbar(
                                        if (mins == 0) "Таймер сна выключен" else "Таймер сна: $label"
                                    )
                                }
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(label)
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showSleepDialog = false }) { Text("Закрыть") }
            }
        )
    }

    // Portrait Queue BottomSheet
    if (showQueueSheet) {
        ModalBottomSheet(onDismissRequest = { showQueueSheet = false }) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 480.dp)
                    .padding(horizontal = 16.dp, vertical = 8.dp)
            ) {
                Text(
                    "Очередь · $sourceLabel (${currentQueue.size})",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(bottom = 10.dp)
                )
                LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    itemsIndexed(currentQueue) { idx, qtr ->
                        TrackRow(
                            track = qtr,
                            isActive = qtr.id == currentTrack?.id,
                            onClick = {
                                player.playQueueIndex(idx)
                                showQueueSheet = false
                            },
                            onMore = { menuTrack = qtr }
                        )
                    }
                }
                Spacer(Modifier.height(16.dp))
            }
        }
    }

    // Multi-artist picker BottomSheet when a track has featured artists
    if (artistPickerNames.isNotEmpty()) {
        val names = artistPickerNames
        var resolvedArtists by remember(names) { mutableStateOf<Map<String, ArtistItem?>>(emptyMap()) }
        LaunchedEffect(names) {
            val map = mutableMapOf<String, ArtistItem?>()
            names.forEach { n ->
                map[n] = YandexMusicApi.searchAll(n).artists.firstOrNull()
                resolvedArtists = map.toMap()
            }
        }
        ModalBottomSheet(onDismissRequest = { artistPickerNames = emptyList() }) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text("Исполнители", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(4.dp))
                names.forEach { name ->
                    val art = resolvedArtists[name]
                    Surface(
                        onClick = {
                            artistPickerNames = emptyList()
                            if (art != null) {
                                showFullPlayer = false
                                returnTabAfterDetail = selectedTab
                                selectedArtist = art
                                openCollectionView = "artist"
                                selectedTab = 2
                                scope.launch {
                                    isBusy = true
                                    artistBriefInfo = YandexMusicApi.getArtistBriefInfo(art.id)
                                    artistTracks = artistBriefInfo?.popularTracks?.takeIf { it.isNotEmpty() }
                                        ?: YandexMusicApi.getArtistTracks(art.id)
                                    isBusy = false
                                }
                            } else {
                                openArtistByName(name)
                            }
                        },
                        shape = RoundedCornerShape(18.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(14.dp),
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                        ) {
                            if (!art?.coverUrl.isNullOrBlank()) {
                                AsyncImage(
                                    model = art?.coverUrl,
                                    contentDescription = name,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.size(44.dp).clip(CircleShape)
                                )
                            } else {
                                Box(
                                    modifier = Modifier
                                        .size(44.dp)
                                        .clip(CircleShape)
                                        .background(MaterialTheme.colorScheme.primaryContainer),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        Icons.Default.Person,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onPrimaryContainer
                                    )
                                }
                            }
                            Text(
                                text = name,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            Icon(
                                Icons.Default.ChevronRight,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
                Spacer(Modifier.height(16.dp))
            }
        }
    }

    // Settings BottomSheet (Material 3)
    if (showSettings) {
        var settingsTab by remember { mutableIntStateOf(0) }
        var crossfadeSec by remember { mutableIntStateOf(YandexMusicApi.crossfadeSeconds) }
        val settingsSheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { showSettings = false },
            sheetState = settingsSheetState
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .fillMaxHeight(0.76f)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Text("Настройки", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    listOf(0 to "Вид", 1 to "Звук и EQ", 2 to "Система").forEach { (idx, label) ->
                        FilterChip(
                            selected = settingsTab == idx,
                            onClick = { settingsTab = idx },
                            label = { Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { Text(label, maxLines = 1) } },
                            shape = CircleShape,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }

                @Composable
                fun SettingsDropdownRow(
                    title: String,
                    options: List<Pair<Int, String>>,
                    selectedValue: Int,
                    onSelect: (Int) -> Unit
                ) {
                    var expanded by remember { mutableStateOf(false) }
                    val selectedLabel = options.firstOrNull { it.first == selectedValue }?.second ?: ""
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(title, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                        Box {
                            Surface(
                                onClick = { expanded = true },
                                shape = CircleShape,
                                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
                                ) {
                                    Text(selectedLabel, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                                    Spacer(Modifier.width(4.dp))
                                    Icon(Icons.Default.KeyboardArrowDown, null, modifier = Modifier.size(18.dp))
                                }
                            }
                            DropdownMenu(
                                expanded = expanded,
                                onDismissRequest = { expanded = false },
                                shape = RoundedCornerShape(18.dp),
                                containerColor = MaterialTheme.colorScheme.surfaceContainerHigh
                            ) {
                                options.forEach { (value, label) ->
                                    val isSel = value == selectedValue
                                    DropdownMenuItem(
                                        text = {
                                            Text(
                                                label,
                                                fontWeight = if (isSel) FontWeight.Bold else FontWeight.Normal,
                                                color = if (isSel) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                                            )
                                        },
                                        trailingIcon = if (isSel) {
                                            { Icon(Icons.Default.Check, null, tint = MaterialTheme.colorScheme.primary) }
                                        } else null,
                                        onClick = {
                                            expanded = false
                                            onSelect(value)
                                        }
                                    )
                                }
                            }
                        }
                    }
                }

                if (settingsTab == 0) {
                SettingsDropdownRow(
                    title = "Тема оформления",
                    options = listOf(0 to "Системная", 1 to "Светлая", 2 to "Тёмная"),
                    selectedValue = themeMode,
                    onSelect = onThemeModeChange
                )
                SettingsDropdownRow(
                    title = "Цветовая палитра",
                    options = listOf(0 to "Material You", 1 to "Обложка", 2 to "Auralis"),
                    selectedValue = colorSource,
                    onSelect = onColorSourceChange
                )
                SettingsDropdownRow(
                    title = "Форма обложек",
                    options = listOf(0 to "Squircle", 1 to "Квадрат", 2 to "Круг"),
                    selectedValue = UiCustomization.coverShapeStyle,
                    onSelect = { UiCustomization.setCoverShapeStyle(context, it) }
                )
                SettingsDropdownRow(
                    title = "Полоска прогресса",
                    options = listOf(0 to "Змейка", 1 to "Классика", 2 to "Тонкая"),
                    selectedValue = UiCustomization.progressBarStyle,
                    onSelect = { UiCustomization.setProgressBarStyle(context, it) }
                )
                SettingsDropdownRow(
                    title = "Визуализация волны",
                    options = listOf(0 to "Выкл", 1 to "Мягкая", 2 to "Максимум"),
                    selectedValue = UiCustomization.waveVisualIntensity,
                    onSelect = { UiCustomization.setWaveVisualIntensity(context, it) }
                )
                SettingsDropdownRow(
                    title = "Фон «Моей волны»",
                    options = listOf(
                        0 to "Волны",
                        1 to "Эквалайзер",
                        2 to "Частицы",
                        3 to "Кольца",
                        4 to "Неоновая сетка",
                        5 to "Северное сияние",
                        6 to "Звёздный варп",
                        7 to "Отключено"
                    ),
                    selectedValue = UiCustomization.waveVisualStyle,
                    onSelect = { UiCustomization.setWaveVisualStyle(context, it) }
                )
                SettingsDropdownRow(
                    title = "Настроения «Моей волны»",
                    options = listOf(0 to "Колесо", 1 to "Капсулы", 2 to "Скрыто"),
                    selectedValue = UiCustomization.waveMoodStyle,
                    onSelect = { UiCustomization.setWaveMoodStyle(context, it) }
                )
                SettingsDropdownRow(
                    title = "Стартовый экран",
                    options = listOf(0 to "Моя волна", 1 to "Поиск", 2 to "Коллекция"),
                    selectedValue = UiCustomization.startTab,
                    onSelect = { UiCustomization.setStartTab(context, it) }
                )

                // AMOLED pure black toggle
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(Modifier.weight(1f)) {
                        Text("AMOLED-чёрный фон", style = MaterialTheme.typography.titleSmall)
                        Text(
                            "Чистый #000000 в тёмной теме",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = UiCustomization.amoledDark,
                        onCheckedChange = { UiCustomization.setAmoledDark(context, it) }
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(Modifier.weight(1f)) {
                        Text("Компактные списки треков", style = MaterialTheme.typography.titleSmall)
                        Text("Больше треков на одном экране", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Switch(
                        checked = UiCustomization.compactTrackList,
                        onCheckedChange = { UiCustomization.setCompactTrackList(context, it) }
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(Modifier.weight(1f)) {
                        Text("Размытый фон в плеере", style = MaterialTheme.typography.titleSmall)
                        Text("Подложка из обложки текущего трека", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Switch(
                        checked = UiCustomization.playerBlurBackdrop,
                        onCheckedChange = { UiCustomization.setPlayerBlurBackdrop(context, it) }
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(Modifier.weight(1f)) {
                        Text("Новогодний снегопад ❄", style = MaterialTheme.typography.titleSmall)
                        Text("Мягкие снежинки на экране «Моей волны»", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Switch(
                        checked = UiCustomization.snowfallEnabled,
                        onCheckedChange = { UiCustomization.setSnowfallEnabled(context, it) }
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(Modifier.weight(1f)) {
                        Text("Умный автокеш (50 треков)", style = MaterialTheme.typography.titleSmall)
                        Text("Автосохранение прослушанных треков для работы без сети", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Switch(
                        checked = UiCustomization.autoCacheEnabled,
                        onCheckedChange = { UiCustomization.setAutoCacheEnabled(context, it) }
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(Modifier.weight(1f)) {
                        Text("Тактильная отдача (хаптики)", style = MaterialTheme.typography.titleSmall)
                        Text("Виброотклик при свайпах и нажатиях", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Switch(
                        checked = UiCustomization.hapticsEnabled,
                        onCheckedChange = { UiCustomization.setHapticsEnabled(context, it) }
                    )
                }
                } // end settingsTab == 0

                if (settingsTab == 1) {
                var audioQuality by remember { mutableIntStateOf(YandexMusicApi.audioQuality) }
                SettingsDropdownRow(
                    title = "Качество звука",
                    options = listOf(0 to "Авто", 1 to "Низкое", 2 to "Среднее", 3 to "Высокое"),
                    selectedValue = audioQuality,
                    onSelect = { q ->
                        audioQuality = q
                        YandexMusicApi.setAudioQuality(context, q)
                    }
                )

                HorizontalDivider()

                val eqEnabled by com.fckcensor.yam3.AudioBeatAnalyzer.eqEnabled.collectAsState()
                val eqPreamp by com.fckcensor.yam3.AudioBeatAnalyzer.eqPreampDb.collectAsState()
                val eqBands by com.fckcensor.yam3.AudioBeatAnalyzer.eqBandsDb.collectAsState()
                val eqPresetName by com.fckcensor.yam3.AudioBeatAnalyzer.eqPresetName.collectAsState()
                var showEqPresetMenu by remember { mutableStateOf(false) }

                Surface(
                    shape = RoundedCornerShape(24.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    border = androidx.compose.foundation.BorderStroke(
                        1.dp,
                        MaterialTheme.colorScheme.primary.copy(alpha = if (eqEnabled) 0.24f else 0.08f)
                    ),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier.padding(16.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                "Эквалайзер",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold
                            )
                            Switch(
                                checked = eqEnabled,
                                onCheckedChange = { com.fckcensor.yam3.AudioBeatAnalyzer.setEqEnabled(it) }
                            )
                        }

                        if (eqEnabled) {
                            val accent = MaterialTheme.colorScheme.primary
                            val trackColor = MaterialTheme.colorScheme.outlineVariant
                            val knobFill = MaterialTheme.colorScheme.surfaceContainerHighest
                            val labelColor = MaterialTheme.colorScheme.onSurfaceVariant

                            @Composable
                            fun VerticalEqSlider(
                                valueDb: Float,
                                label: String,
                                modifier: Modifier = Modifier,
                                onValueChange: (Float) -> Unit
                            ) {
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    modifier = modifier
                                ) {
                                    androidx.compose.foundation.Canvas(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(156.dp)
                                            .pointerInput(Unit) {
                                                detectTapGestures { offset ->
                                                    val frac = (1f - (offset.y / size.height.toFloat())).coerceIn(0f, 1f)
                                                    onValueChange((frac * 24f) - 12f)
                                                }
                                            }
                                            .pointerInput(Unit) {
                                                detectVerticalDragGestures { change, _ ->
                                                    change.consume()
                                                    val frac = (1f - (change.position.y / size.height.toFloat())).coerceIn(0f, 1f)
                                                    onValueChange((frac * 24f) - 12f)
                                                }
                                            }
                                    ) {
                                        val cx = size.width / 2f
                                        val padY = 10.dp.toPx()
                                        val usableH = (size.height - padY * 2f).coerceAtLeast(1f)
                                        val zeroY = padY + usableH * 0.5f
                                        val norm = ((valueDb + 12f) / 24f).coerceIn(0f, 1f)
                                        val thumbY = padY + usableH * (1f - norm)

                                        // Base vertical rail
                                        drawLine(
                                            color = trackColor,
                                            start = androidx.compose.ui.geometry.Offset(cx, padY),
                                            end = androidx.compose.ui.geometry.Offset(cx, size.height - padY),
                                            strokeWidth = 2.dp.toPx(),
                                            cap = androidx.compose.ui.graphics.StrokeCap.Round
                                        )
                                        // 0dB center tick
                                        drawLine(
                                            color = trackColor,
                                            start = androidx.compose.ui.geometry.Offset(cx - 4.dp.toPx(), zeroY),
                                            end = androidx.compose.ui.geometry.Offset(cx + 4.dp.toPx(), zeroY),
                                            strokeWidth = 1.5.dp.toPx()
                                        )
                                        // Active segment from 0dB to thumb
                                        drawLine(
                                            color = accent.copy(alpha = 0.7f),
                                            start = androidx.compose.ui.geometry.Offset(cx, zeroY),
                                            end = androidx.compose.ui.geometry.Offset(cx, thumbY),
                                            strokeWidth = 2.5.dp.toPx(),
                                            cap = androidx.compose.ui.graphics.StrokeCap.Round
                                        )
                                        // Circular knob with accent ring (matches desktop/iOS look in Monet colors)
                                        val r = 7.dp.toPx()
                                        drawCircle(color = knobFill, radius = r, center = androidx.compose.ui.geometry.Offset(cx, thumbY))
                                        drawCircle(
                                            color = accent,
                                            radius = r,
                                            center = androidx.compose.ui.geometry.Offset(cx, thumbY),
                                            style = androidx.compose.ui.graphics.drawscope.Stroke(width = 2.dp.toPx())
                                        )
                                    }
                                    Spacer(Modifier.height(4.dp))
                                    Text(
                                        label,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = labelColor,
                                        maxLines = 1
                                    )
                                }
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.Top
                            ) {
                                // Left: Preamp ("уровень")
                                VerticalEqSlider(
                                    valueDb = eqPreamp,
                                    label = "уров.",
                                    modifier = Modifier.width(34.dp),
                                    onValueChange = { com.fckcensor.yam3.AudioBeatAnalyzer.setEqPreampDb(it) }
                                )
                                // dB scale labels
                                Column(
                                    modifier = Modifier
                                        .height(156.dp)
                                        .padding(horizontal = 2.dp),
                                    verticalArrangement = Arrangement.SpaceBetween,
                                    horizontalAlignment = Alignment.End
                                ) {
                                    Text("12", style = MaterialTheme.typography.labelSmall, color = labelColor)
                                    Text("0", style = MaterialTheme.typography.labelSmall, color = labelColor)
                                    Text("-12", style = MaterialTheme.typography.labelSmall, color = labelColor)
                                }
                                // 10 frequency bands: 60..16k
                                com.fckcensor.yam3.AudioBeatAnalyzer.BAND_LABELS.forEachIndexed { idx, lbl ->
                                    VerticalEqSlider(
                                        valueDb = eqBands.getOrElse(idx) { 0f },
                                        label = lbl,
                                        modifier = Modifier.weight(1f),
                                        onValueChange = { com.fckcensor.yam3.AudioBeatAnalyzer.setEqBandDb(idx, it) }
                                    )
                                }
                            }

                            // Preset dropdown pill (exact Yandex Music style adapted to M3)
                            Box(modifier = Modifier.fillMaxWidth()) {
                                Surface(
                                    onClick = { showEqPresetMenu = true },
                                    shape = CircleShape,
                                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                    border = androidx.compose.foundation.BorderStroke(
                                        1.dp,
                                        MaterialTheme.colorScheme.outlineVariant
                                    ),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 18.dp, vertical = 12.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Text(
                                            eqPresetName,
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                        Icon(Icons.Default.KeyboardArrowDown, contentDescription = null)
                                    }
                                }
                                DropdownMenu(
                                    expanded = showEqPresetMenu,
                                    onDismissRequest = { showEqPresetMenu = false },
                                    shape = RoundedCornerShape(20.dp),
                                    containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                                    modifier = Modifier.heightIn(max = 320.dp)
                                ) {
                                    com.fckcensor.yam3.AudioBeatAnalyzer.EQ_PRESETS.forEach { (presetTitle, _) ->
                                        val isSelected = presetTitle == eqPresetName
                                        DropdownMenuItem(
                                            text = {
                                                Text(
                                                    presetTitle,
                                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                                                    color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                                                )
                                            },
                                            trailingIcon = if (isSelected) {
                                                { Icon(Icons.Default.Check, null, tint = MaterialTheme.colorScheme.primary) }
                                            } else null,
                                            onClick = {
                                                showEqPresetMenu = false
                                                com.fckcensor.yam3.AudioBeatAnalyzer.selectPreset(presetTitle)
                                            }
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
                } // end settingsTab == 1

                if (settingsTab == 2) {
                Text("Резервное копирование", style = MaterialTheme.typography.titleMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    FilledTonalButton(
                        onClick = {
                            val ok = com.fckcensor.yam3.data.BackupManager.exportBackupAndShare(context)
                            if (!ok) scope.launch { snackbarHostState.showSnackbar("Ошибка экспорта бэкапа") }
                        },
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Default.Upload, null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Экспорт")
                    }
                    FilledTonalButton(
                        onClick = { importBackupLauncher.launch(arrayOf("application/json", "*/*")) },
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Default.Download, null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Импорт")
                    }
                }

                if (UiCustomization.blockedArtists.isNotEmpty()) {
                    FilledTonalButton(
                        onClick = {
                            UiCustomization.clearBlockedArtists(context)
                            scope.launch { snackbarHostState.showSnackbar("Чёрный список артистов очищен") }
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Default.Block, null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Очистить чёрный список (${UiCustomization.blockedArtists.size})")
                    }
                }

                HorizontalDivider()

                FilledTonalButton(
                    onClick = {
                        scope.launch {
                            val upd = com.fckcensor.yam3.data.AppUpdater.checkForUpdate(context)
                            if (upd != null) {
                                showSettings = false
                                availableUpdate = upd
                            } else {
                                val ver = com.fckcensor.yam3.data.AppUpdater.getCurrentVersionName(context)
                                snackbarHostState.showSnackbar("Установлена актуальная версия Auralis v$ver")
                            }
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Default.SystemUpdate, null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Проверить обновления (v${com.fckcensor.yam3.data.AppUpdater.getCurrentVersionName(context)})")
                }

                HorizontalDivider()

                Column(verticalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text("Плавный переход треков", style = MaterialTheme.typography.titleSmall)
                            Text(
                                if (crossfadeSec == 0) "Выключен" else "Затухание и вход: $crossfadeSec сек",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = crossfadeSec > 0,
                            onCheckedChange = { enabled ->
                                crossfadeSec = if (enabled) 3 else 0
                                YandexMusicApi.setCrossfadeSeconds(context, crossfadeSec)
                            }
                        )
                    }
                    Slider(
                        value = (if (crossfadeSec > 0) crossfadeSec else 1).toFloat(),
                        onValueChange = { v ->
                            val sec = v.toInt().coerceIn(1, 5)
                            if (sec != crossfadeSec) {
                                crossfadeSec = sec
                                YandexMusicApi.setCrossfadeSeconds(context, sec)
                            }
                        },
                        enabled = crossfadeSec > 0,
                        valueRange = 1f..5f,
                        steps = 3,
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                HorizontalDivider()

                var skipAi by remember { mutableStateOf(YandexMusicApi.skipAiTracks) }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(Modifier.weight(1f)) {
                        Text("Меньше ИИ-треков в Волне", style = MaterialTheme.typography.titleSmall)
                        Text(
                            "Фильтровать треки, сгенерированные ИИ",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = skipAi,
                        onCheckedChange = {
                            skipAi = it
                            YandexMusicApi.setSkipAiTracks(context, it)
                        }
                    )
                }

                HorizontalDivider()

                var cacheBytes by remember(showSettings) { mutableLongStateOf(OfflineCacheManager.getTotalCacheBytes()) }
                val cacheMb = cacheBytes / (1024.0 * 1024.0)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(Modifier.weight(1f)) {
                        Text("Офлайн-кэш", style = MaterialTheme.typography.titleSmall)
                        Text(
                            "Занято: ${"%.1f".format(cacheMb)} МБ",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    OutlinedButton(
                        onClick = {
                            OfflineCacheManager.clearAllCache()
                            cacheBytes = 0L
                            downloadedTracks = emptyList()
                            scope.launch { snackbarHostState.showSnackbar("Офлайн-кэш очищен") }
                        }
                    ) {
                        Text("Очистить")
                    }
                }

                HorizontalDivider()

                var isUpdatingFckDb by remember { mutableStateOf(false) }
                FilledTonalButton(
                    onClick = {
                        if (isUpdatingFckDb) return@FilledTonalButton
                        isUpdatingFckDb = true
                        scope.launch {
                            try {
                                fckCount = FckCensorEngine.loadRemoteList()
                                snackbarHostState.showSnackbar("База FckCensor обновлена: $fckCount треков")
                            } finally {
                                isUpdatingFckDb = false
                            }
                        }
                    },
                    enabled = !isUpdatingFckDb,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    if (isUpdatingFckDb) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp
                        )
                        Spacer(Modifier.width(10.dp))
                        Text("Обновление базы FckCensor...")
                    } else {
                        Icon(Icons.Default.Refresh, null)
                        Spacer(Modifier.width(8.dp))
                        Text("Обновить базу FckCensor ($fckCount)")
                    }
                }

                OutlinedButton(
                    onClick = {
                        showSettings = false
                        onLogout()
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.AutoMirrored.Filled.Logout, null)
                    Spacer(Modifier.width(8.dp))
                    Text("Выйти из аккаунта (${YandexMusicApi.userLogin.ifBlank { "Яндекс ID" }})")
                }
                } // end settingsTab == 2
                Spacer(Modifier.height(20.dp))
            }
        }
    }

    // 2-Step Create Custom Playlist Flow: Step 1 = Title & Description, Step 2 = Full-screen Cover-Art Track Picker
    if (showCreatePlaylistDialog) {
        var step by remember { mutableIntStateOf(1) }
        var plTitle by remember { mutableStateOf("") }
        var plDesc by remember { mutableStateOf("") }
        var selectedIds by remember { mutableStateOf<Set<String>>(emptySet()) }
        var pickerFilter by remember { mutableStateOf("") }

        if (step == 1) {
            AlertDialog(
                onDismissRequest = { showCreatePlaylistDialog = false },
                title = { Text("Новый плейлист", fontWeight = FontWeight.Bold) },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        OutlinedTextField(
                            value = plTitle,
                            onValueChange = { plTitle = it },
                            label = { Text("Название (например, Под работу)") },
                            singleLine = true,
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = plDesc,
                            onValueChange = { plDesc = it },
                            label = { Text("Описание (необязательно)") },
                            singleLine = true,
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                },
                confirmButton = {
                    Button(
                        onClick = { step = 2 },
                        enabled = plTitle.isNotBlank(),
                        shape = CircleShape
                    ) {
                        Text("Далее")
                    }
                },
                dismissButton = {
                    TextButton(onClick = { showCreatePlaylistDialog = false }) { Text("Отмена") }
                }
            )
        } else {
            val pickerSheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
            ModalBottomSheet(
                onDismissRequest = { showCreatePlaylistDialog = false },
                sheetState = pickerSheetState,
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .navigationBarsPadding()
                        .padding(horizontal = 16.dp)
                ) {
                    // Header: Back + Title + Done button
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(onClick = { step = 1 }) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Назад")
                        }
                        Column(Modifier.weight(1f)) {
                            Text(
                                plTitle,
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                "Выбрано треков: ${selectedIds.size}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                        Button(
                            onClick = {
                                val chosen = likedTracks.filter { it.id in selectedIds }
                                customPlaylists = OfflineCacheManager.createCustomPlaylist(plTitle, plDesc, chosen)
                                showCreatePlaylistDialog = false
                                scope.launch {
                                    val remote = YandexMusicApi.createYandexPlaylist(plTitle)
                                    val synced = if (remote != null && chosen.isNotEmpty()) {
                                        YandexMusicApi.addTracksToYandexPlaylist(remote.kind, chosen)
                                    } else remote != null
                                    if (remote != null) {
                                        playlists = YandexMusicApi.getPlaylists()
                                    }
                                    snackbarHostState.showSnackbar(
                                        if (synced) "Плейлист «$plTitle» создан и синхронизирован с ЯМ (${chosen.size})"
                                        else "Плейлист «$plTitle» создан локально (${chosen.size})"
                                    )
                                }
                            },
                            shape = CircleShape
                        ) {
                            Text("Готово")
                        }
                    }

                    // Filter search field inside "Мне нравится"
                    OutlinedTextField(
                        value = pickerFilter,
                        onValueChange = { pickerFilter = it },
                        placeholder = { Text("Поиск по «Мне нравится»...") },
                        leadingIcon = { Icon(Icons.Default.Search, null) },
                        trailingIcon = {
                            if (pickerFilter.isNotEmpty()) {
                                IconButton(onClick = { pickerFilter = "" }) {
                                    Icon(Icons.Default.Close, null)
                                }
                            }
                        },
                        singleLine = true,
                        shape = RoundedCornerShape(24.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 12.dp)
                    )

                    val filtered = remember(likedTracks, pickerFilter) {
                        val q = pickerFilter.trim().lowercase()
                        if (q.isEmpty()) likedTracks
                        else likedTracks.filter {
                            it.title.lowercase().contains(q) || it.artist.lowercase().contains(q)
                        }
                    }

                    LazyColumn(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        contentPadding = PaddingValues(bottom = 24.dp)
                    ) {
                        items(filtered) { tr ->
                            val isSelected = tr.id in selectedIds
                            Surface(
                                shape = RoundedCornerShape(18.dp),
                                color = if (isSelected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f)
                                else MaterialTheme.colorScheme.surfaceContainerLow,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(18.dp))
                                    .clickable {
                                        haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.TextHandleMove)
                                        selectedIds = if (isSelected) selectedIds - tr.id else selectedIds + tr.id
                                    }
                            ) {
                                Row(
                                    modifier = Modifier.padding(10.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    AsyncImage(
                                        model = tr.coverUrl,
                                        contentDescription = null,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier
                                            .size(52.dp)
                                            .clip(RoundedCornerShape(12.dp))
                                    )
                                    Spacer(Modifier.width(12.dp))
                                    Column(Modifier.weight(1f)) {
                                        Text(
                                            tr.title,
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.SemiBold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            tr.artist,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    Spacer(Modifier.width(8.dp))
                                    Surface(
                                        shape = CircleShape,
                                        color = if (isSelected) MaterialTheme.colorScheme.primary
                                        else MaterialTheme.colorScheme.surfaceContainerHighest,
                                        modifier = Modifier.size(34.dp)
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            Icon(
                                                if (isSelected) Icons.Default.Check else Icons.Default.Add,
                                                contentDescription = null,
                                                tint = if (isSelected) MaterialTheme.colorScheme.onPrimary
                                                else MaterialTheme.colorScheme.onSurfaceVariant,
                                                modifier = Modifier.size(18.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    // In-App Update Dialog (GitHub Releases)
    availableUpdate?.let { upd ->
        AlertDialog(
            onDismissRequest = { if (!isDownloadingUpdate) availableUpdate = null },
            title = { Text("Доступно обновление ${upd.versionName}") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        upd.changelog,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (isDownloadingUpdate) {
                        LinearProgressIndicator(
                            progress = { updateDownloadProgress },
                            modifier = Modifier.fillMaxWidth().clip(CircleShape)
                        )
                        Text(
                            "Загрузка: ${(updateDownloadProgress * 100).toInt()}%",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            },
            confirmButton = {
                Button(
                    enabled = !isDownloadingUpdate,
                    onClick = {
                        isDownloadingUpdate = true
                        updateDownloadProgress = 0f
                        scope.launch {
                            val ok = com.fckcensor.yam3.data.AppUpdater.downloadAndInstallApk(context, upd) { p ->
                                updateDownloadProgress = p
                            }
                            isDownloadingUpdate = false
                            if (ok) {
                                availableUpdate = null
                            } else {
                                snackbarHostState.showSnackbar("Не удалось скачать обновление")
                            }
                        }
                    }
                ) {
                    Text("Обновить")
                }
            },
            dismissButton = {
                if (!isDownloadingUpdate) {
                    TextButton(onClick = { availableUpdate = null }) { Text("Позже") }
                }
            }
        )
    }

    // Speed & Pitch (Slowed / Nightcore) Dialog
    if (showSpeedPitchDialog) {
        val speed by player.playbackSpeed.collectAsState()
        val pitch by player.playbackPitch.collectAsState()
        AlertDialog(
            onDismissRequest = { showSpeedPitchDialog = false },
            title = { Text("Скорость и тональность") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                        FilterChip(
                            selected = kotlin.math.abs(speed - 1f) < 0.02f && kotlin.math.abs(pitch - 1f) < 0.02f,
                            onClick = { player.setSpeedAndPitch(1.0f, 1.0f) },
                            label = { Text("1.0x") },
                            modifier = Modifier.weight(1f)
                        )
                        FilterChip(
                            selected = kotlin.math.abs(speed - 0.85f) < 0.02f,
                            onClick = { player.setSpeedAndPitch(0.85f, 0.88f) },
                            label = { Text("Slowed") },
                            modifier = Modifier.weight(1f)
                        )
                        FilterChip(
                            selected = kotlin.math.abs(speed - 1.20f) < 0.02f,
                            onClick = { player.setSpeedAndPitch(1.20f, 1.18f) },
                            label = { Text("Nightcore") },
                            modifier = Modifier.weight(1f)
                        )
                    }
                    Text("Скорость: %.2fx".format(speed), style = MaterialTheme.typography.labelLarge)
                    Slider(
                        value = speed,
                        onValueChange = { player.setSpeedAndPitch(it, pitch) },
                        valueRange = 0.6f..1.6f
                    )
                    Text("Тональность (Pitch): %.2fx".format(pitch), style = MaterialTheme.typography.labelLarge)
                    Slider(
                        value = pitch,
                        onValueChange = { player.setSpeedAndPitch(speed, it) },
                        valueRange = 0.6f..1.6f
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = { showSpeedPitchDialog = false }) { Text("Готово") }
            }
        )
    }

    // Auralis Wrapped Statistics BottomSheet
    if (showWrappedSheet) {
        val totalMins = remember(showWrappedSheet) { com.fckcensor.yam3.data.ListeningStatsManager.getTotalMinutes() }
        val topArtists = remember(showWrappedSheet) { com.fckcensor.yam3.data.ListeningStatsManager.getTopArtists(5) }
        val topTracks = remember(showWrappedSheet) { com.fckcensor.yam3.data.ListeningStatsManager.getTopTracks(10) }
        ModalBottomSheet(onDismissRequest = { showWrappedSheet = false }) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 20.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text("✦ Итоги Auralis", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Black)
                Surface(
                    shape = RoundedCornerShape(22.dp),
                    color = MaterialTheme.colorScheme.primaryContainer,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(Modifier.padding(18.dp)) {
                        Text("Время прослушивания", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onPrimaryContainer)
                        Text(
                            "$totalMins мин",
                            style = MaterialTheme.typography.displaySmall,
                            fontWeight = FontWeight.Black,
                            color = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    }
                }
                if (topArtists.isNotEmpty()) {
                    Text("Топ артистов", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(topArtists) { art ->
                            AssistChip(
                                onClick = {},
                                label = { Text("${art.name} · ${art.plays}") },
                                shape = CircleShape
                            )
                        }
                    }
                }
                if (topTracks.isNotEmpty()) {
                    Text("Топ треков", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    LazyColumn(
                        modifier = Modifier.heightIn(max = 280.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        itemsIndexed(topTracks) { idx, st ->
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = MaterialTheme.colorScheme.surfaceContainerLow,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(14.dp))
                                    .clickable {
                                        showWrappedSheet = false
                                        val tr = TrackItem(id = st.id, title = st.title, artist = st.artist, coverUrl = st.coverUrl, durationMs = 0L)
                                        player.playFromQueue(listOf(tr), 0, sourceName = "Итоги Auralis")
                                    }
                            ) {
                                Row(Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Text("${idx + 1}", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary, modifier = Modifier.width(26.dp))
                                    Column(Modifier.weight(1f)) {
                                        Text(st.title, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        Text(st.artist, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    }
                                    Text("${st.plays}×", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                                }
                            }
                        }
                    }
                } else {
                    Text("Послушай несколько треков — здесь появится твоя статистика!", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Spacer(Modifier.height(10.dp))
            }
        }
    }

    // Add Track to Yandex Music Playlist Dialog
    addToYandexPlaylistTrack?.let { tr ->
        val ownPlaylists = playlists.filter { it.uid == YandexMusicApi.uid }
        AlertDialog(
            onDismissRequest = { addToYandexPlaylistTrack = null },
            title = { Text("Добавить в плейлист ЯМ") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "${tr.title} — ${tr.artist}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (ownPlaylists.isEmpty()) {
                        Text("Нет своих плейлистов в Яндекс Музыке")
                    } else {
                        LazyColumn(
                            modifier = Modifier.heightIn(max = 280.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            items(ownPlaylists) { pl ->
                                Surface(
                                    shape = RoundedCornerShape(14.dp),
                                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(14.dp))
                                        .clickable {
                                            addToYandexPlaylistTrack = null
                                            scope.launch {
                                                val ok = YandexMusicApi.addTracksToYandexPlaylist(pl.kind, listOf(tr))
                                                if (ok) playlists = YandexMusicApi.getPlaylists()
                                                snackbarHostState.showSnackbar(
                                                    if (ok) "Добавлено в «${pl.title}» (ЯМ)"
                                                    else "Не удалось добавить в «${pl.title}»"
                                                )
                                            }
                                        }
                                ) {
                                    Row(
                                        modifier = Modifier.padding(10.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Icon(Icons.AutoMirrored.Filled.PlaylistPlay, null, tint = MaterialTheme.colorScheme.primary)
                                        Spacer(Modifier.width(10.dp))
                                        Column(Modifier.weight(1f)) {
                                            Text(pl.title, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                            Text("${pl.trackCount} треков", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { addToYandexPlaylistTrack = null }) { Text("Закрыть") }
            }
        )
    }

    // Manual Spoof Dialog
    spoofDialogTrack?.let { tr ->
        val existing = remember(tr.id) { FckCensorEngine.getLocalSpoof(tr.id) ?: LocalSpoof() }
        var audioUrl by remember(tr.id) { mutableStateOf(existing.audioUrl) }
        var customTitle by remember(tr.id) { mutableStateOf(existing.title) }
        var customCover by remember(tr.id) { mutableStateOf(existing.coverUrl) }

        AlertDialog(
            onDismissRequest = { spoofDialogTrack = null },
            title = { Text("Подмена трека ${tr.id}") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = audioUrl,
                        onValueChange = { audioUrl = it },
                        label = { Text("URL аудио (MP3)") },
                        singleLine = true
                    )
                    OutlinedTextField(
                        value = customTitle,
                        onValueChange = { customTitle = it },
                        label = { Text("Название (необязательно)") },
                        singleLine = true
                    )
                    OutlinedTextField(
                        value = customCover,
                        onValueChange = { customCover = it },
                        label = { Text("URL обложки (необязательно)") },
                        singleLine = true
                    )
                }
            },
            confirmButton = {
                Button(onClick = {
                    FckCensorEngine.setLocalSpoof(tr.id, LocalSpoof(audioUrl, customTitle, customCover))
                    spoofDialogTrack = null
                    scope.launch { snackbarHostState.showSnackbar("Подмена сохранена!") }
                }) {
                    Text("Сохранить")
                }
            },
            dismissButton = {
                TextButton(onClick = {
                    FckCensorEngine.removeLocalSpoof(tr.id)
                    spoofDialogTrack = null
                    scope.launch { snackbarHostState.showSnackbar("Подмена сброшена") }
                }) {
                    Text("Сбросить")
                }
            }
        )
    }
}

@Composable
private fun WaveScreen(
    waveTracks: List<TrackItem>,
    currentTrack: TrackItem?,
    isPlaying: Boolean,
    isBusy: Boolean,
    onPlayWave: () -> Unit,
    onPlayIndex: (Int) -> Unit,
    onNext: () -> Unit,
    onPrev: () -> Unit,
    onMore: (TrackItem) -> Unit
) {
    val heroTrack = currentTrack ?: waveTracks.firstOrNull()
    val gradColors = listOf(
        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.85f),
        MaterialTheme.colorScheme.surface
    )
    var waveSwipeTotal by remember { mutableFloatStateOf(0f) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = 16.dp)
    ) {
        item {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Brush.verticalGradient(gradColors))
                    .padding(horizontal = 24.dp, vertical = 28.dp),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    if (heroTrack != null) {
                        Text(
                            heroTrack.artist,
                            style = MaterialTheme.typography.headlineMedium,
                            fontWeight = FontWeight.ExtraBold,
                            textAlign = TextAlign.Center,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Spacer(Modifier.height(16.dp))
                        AsyncImage(
                            model = heroTrack.coverUrl,
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .size(150.dp)
                                .clip(RoundedCornerShape(24.dp))
                                .pointerInput(heroTrack.id) {
                                    detectHorizontalDragGestures(
                                        onDragStart = { waveSwipeTotal = 0f },
                                        onDragEnd = {
                                            if (waveSwipeTotal > 60f) onNext()
                                            else if (waveSwipeTotal < -60f) onPrev()
                                            waveSwipeTotal = 0f
                                        },
                                        onHorizontalDrag = { _, dragAmount -> waveSwipeTotal += dragAmount }
                                    )
                                }
                        )
                        Spacer(Modifier.height(18.dp))
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        FloatingActionButton(
                            onClick = onPlayWave,
                            shape = CircleShape,
                            containerColor = MaterialTheme.colorScheme.primary,
                            contentColor = MaterialTheme.colorScheme.onPrimary
                        ) {
                            Icon(
                                if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                                contentDescription = "Моя волна",
                                modifier = Modifier.size(30.dp)
                            )
                        }
                        Surface(
                            shape = RoundedCornerShape(24.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                            modifier = Modifier.clickable(onClick = onPlayWave)
                        ) {
                            Text(
                                heroTrack?.title ?: "Запустить Мою волну",
                                style = MaterialTheme.typography.titleMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(horizontal = 20.dp, vertical = 14.dp)
                            )
                        }
                    }
                }
            }
        }
        item {
            Text(
                "Далее в потоке",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)
            )
        }
        if (isBusy && waveTracks.isEmpty()) {
            item {
                Box(Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
            }
        } else {
            itemsIndexed(waveTracks) { idx, tr ->
                Box(Modifier.padding(horizontal = 12.dp, vertical = 3.dp)) {
                    TrackRow(
                        track = tr,
                        isActive = tr.id == currentTrack?.id,
                        onClick = { onPlayIndex(idx) },
                        onMore = { onMore(tr) }
                    )
                }
            }
        }
    }
}

@Composable
private fun CollectionHomeScreen(
    likedTracks: List<TrackItem>,
    playlists: List<PlaylistItem>,
    likedAlbums: List<AlbumItem>,
    likedArtists: List<ArtistItem>,
    customPlaylists: List<CustomPlaylist>,
    downloadedCount: Int,
    localCount: Int,
    currentTrackId: String?,
    isBusy: Boolean,
    onPlayCollectionWave: () -> Unit,
    onOpenLikes: () -> Unit,
    onOpenDownloaded: () -> Unit,
    scLikedCount: Int = 0,
    onOpenScLikes: () -> Unit = {},
    onOpenLocal: () -> Unit,
    onImportLocal: () -> Unit,
    onPlayLikedIndex: (Int) -> Unit,
    onOpenPlaylist: (PlaylistItem) -> Unit,
    onOpenAlbum: (AlbumItem) -> Unit,
    onOpenArtist: (ArtistItem) -> Unit,
    onCreateCustomPlaylist: () -> Unit,
    onOpenWrapped: () -> Unit = {},
    onSyncPlaylists: () -> Unit = {},
    onOpenCustomPlaylist: (CustomPlaylist) -> Unit,
    onDeleteCustomPlaylist: (CustomPlaylist) -> Unit,
    onMore: (TrackItem) -> Unit
) {
    if (isBusy && likedTracks.isEmpty()) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            CircularProgressIndicator()
        }
        return
    }
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // Wide Material You + Genre-reactive gradient pill: Моя волна по коллекции
        item {
            val (genreColor, genreCaption) = remember(likedTracks) {
                val counts = mutableMapOf<String, Int>()
                for (t in likedTracks) {
                    val g = t.genre.lowercase()
                    if (g.isBlank()) continue
                    val bucket = when {
                        g.contains("rap") || g.contains("hiphop") || g.contains("phonk") -> "rap"
                        g.contains("rock") || g.contains("metal") || g.contains("punk") || g.contains("alt") -> "rock"
                        g.contains("electr") || g.contains("dance") || g.contains("house") || g.contains("techno") || g.contains("edm") -> "elec"
                        g.contains("indie") || g.contains("sad") || g.contains("lofi") || g.contains("ambient") || g.contains("class") || g.contains("jazz") -> "blue"
                        g.contains("pop") -> "pop"
                        else -> "other"
                    }
                    counts[bucket] = (counts[bucket] ?: 0) + 1
                }
                val top = counts.maxByOrNull { it.value }?.key
                when (top) {
                    "rap" -> Color(0xFFFF5722) to "Энергия рэпа и хип-хопа"
                    "rock" -> Color(0xFFE53935) to "Драйв рока и живого звука"
                    "elec" -> Color(0xFF00BCD4) to "Пульс электроники"
                    "blue" -> Color(0xFF3F51B5) to "Глубокий синий и атмосфера"
                    "pop" -> Color(0xFFE91E63) to "Яркий поп-вайб"
                    else -> Color(0xFF7C4DFF) to "У вашей музыки есть свой цвет"
                }
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(26.dp))
                        .background(
                            Brush.horizontalGradient(
                                listOf(
                                    MaterialTheme.colorScheme.primaryContainer,
                                    genreColor.copy(alpha = 0.72f)
                                )
                            )
                        )
                        .clickable(onClick = onPlayCollectionWave)
                        .padding(horizontal = 20.dp, vertical = 18.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            "Моя волна по коллекции",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.90f)
                        )
                        Spacer(Modifier.height(2.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                Icons.Default.PlayArrow,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                            Spacer(Modifier.width(4.dp))
                            Text(
                                "Коллекция",
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                        }
                    }
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    genreCaption,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        // Мне нравится header with Material 3 Expressive Scalloped badge
        item {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onOpenLikes)
            ) {
                Surface(
                    shape = ScallopedShape(lobes = 10, depth = 0.09f),
                    color = MaterialTheme.colorScheme.primaryContainer,
                    modifier = Modifier.size(58.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            Icons.Default.Favorite,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.size(28.dp)
                        )
                    }
                }
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text("Мне нравится ›", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    Text(
                        "${likedTracks.size} треков",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        itemsIndexed(likedTracks.take(3)) { idx, tr ->
            TrackRow(
                track = tr,
                isActive = tr.id == currentTrackId,
                onClick = { onPlayLikedIndex(idx) },
                onMore = { onMore(tr) }
            )
        }

        // Liked Artists horizontal carousel
        if (likedArtists.isNotEmpty()) {
            item {
                Text(
                    "Исполнители",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(top = 6.dp)
                )
            }
            item {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    items(likedArtists) { art ->
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier
                                .width(96.dp)
                                .clip(RoundedCornerShape(16.dp))
                                .clickable { onOpenArtist(art) }
                                .padding(vertical = 6.dp, horizontal = 4.dp)
                        ) {
                            Surface(
                                shape = CircleShape,
                                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                modifier = Modifier.size(80.dp)
                            ) {
                                if (!art.coverUrl.isNullOrBlank()) {
                                    AsyncImage(
                                        model = art.coverUrl,
                                        contentDescription = null,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.fillMaxSize()
                                    )
                                } else {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(Icons.Default.Person, contentDescription = null, modifier = Modifier.size(34.dp))
                                    }
                                }
                            }
                            Spacer(Modifier.height(6.dp))
                            Text(
                                art.name,
                                style = MaterialTheme.typography.labelMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                textAlign = TextAlign.Center
                            )
                        }
                    }
                }
            }
        }

        // Liked Albums horizontal carousel
        if (likedAlbums.isNotEmpty()) {
            item {
                Text(
                    "Альбомы",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(top = 6.dp)
                )
            }
            item {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    itemsIndexed(likedAlbums) { _, alb ->
                        ElevatedCard(
                            onClick = { onOpenAlbum(alb) },
                            shape = RoundedCornerShape(20.dp),
                            modifier = Modifier.width(148.dp)
                        ) {
                            Column(Modifier.padding(10.dp)) {
                                AsyncImage(
                                    model = alb.coverUrl,
                                    contentDescription = null,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier
                                        .size(128.dp)
                                        .clip(SquircleShape(3.4))
                                )
                                Spacer(Modifier.height(8.dp))
                                Text(
                                    alb.title,
                                    style = MaterialTheme.typography.titleSmall,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    alb.artist.ifBlank { "${alb.trackCount} треков" },
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }
        }

        // Yandex Music synced playlists section
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    "Плейлисты ЯМ",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold
                )
                FilledTonalButton(
                    onClick = onSyncPlaylists,
                    shape = CircleShape,
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp)
                ) {
                    Icon(Icons.Default.Sync, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Синхр.")
                }
            }
        }
        if (playlists.isEmpty()) {
            item {
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(18.dp))
                        .clickable(onClick = onSyncPlaylists)
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            Icons.Default.Sync,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(26.dp)
                        )
                        Spacer(Modifier.width(12.dp))
                        Column {
                            Text("Синхронизировать плейлисты", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                            Text(
                                "Подтянуть ваши и лайкнутые плейлисты из Яндекс Музыки",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        } else {
            item {
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    items(playlists) { pl ->
                        ElevatedCard(
                            onClick = { onOpenPlaylist(pl) },
                            shape = RoundedCornerShape(18.dp),
                            modifier = Modifier.width(142.dp)
                        ) {
                            Column {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(142.dp)
                                        .background(MaterialTheme.colorScheme.primaryContainer),
                                    contentAlignment = Alignment.Center
                                ) {
                                    if (!pl.coverUrl.isNullOrBlank()) {
                                        AsyncImage(
                                            model = pl.coverUrl,
                                            contentDescription = null,
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier.fillMaxSize()
                                        )
                                    } else {
                                        Icon(
                                            Icons.AutoMirrored.Filled.QueueMusic,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                            modifier = Modifier.size(44.dp)
                                        )
                                    }
                                }
                                Column(Modifier.padding(10.dp)) {
                                    Text(
                                        pl.title,
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        "${pl.trackCount} треков",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // Custom User Playlists (below Albums)
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    "Свои плейлисты",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold
                )
                FilledTonalButton(
                    onClick = onCreateCustomPlaylist,
                    shape = CircleShape,
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp)
                ) {
                    Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Создать")
                }
            }
        }
        if (customPlaylists.isEmpty()) {
            item {
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(18.dp))
                        .clickable(onClick = onCreateCustomPlaylist)
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            Icons.Default.LibraryAdd,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(28.dp)
                        )
                        Spacer(Modifier.width(12.dp))
                        Column {
                            Text("Собери свой плейлист", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                            Text(
                                "Например, под работу — из треков «Мне нравится»",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        } else {
            items(customPlaylists) { cpl ->
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(18.dp))
                        .clickable { onOpenCustomPlaylist(cpl) }
                ) {
                    Row(
                        modifier = Modifier.padding(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.primaryContainer,
                            modifier = Modifier.size(52.dp)
                        ) {
                            val cover = cpl.tracks.firstOrNull()?.coverUrl
                            if (!cover.isNullOrBlank()) {
                                AsyncImage(
                                    model = cover,
                                    contentDescription = null,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize()
                                )
                            } else {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(Icons.AutoMirrored.Filled.QueueMusic, null, tint = MaterialTheme.colorScheme.onPrimaryContainer)
                                }
                            }
                        }
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(cpl.title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(
                                if (cpl.description.isNotBlank()) "${cpl.description} · ${cpl.tracks.size} треков"
                                else "${cpl.tracks.size} треков",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        IconButton(onClick = { onDeleteCustomPlaylist(cpl) }) {
                            Icon(Icons.Default.DeleteOutline, contentDescription = "Удалить", tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        }

        // "Ещё у вас в Коллекции" 2-column grid (Downloaded + Local MP3s + SoundCloud)
        item {
            Text(
                "Ещё у вас в Коллекции",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(top = 6.dp)
            )
        }
        item {
            ElevatedCard(
                onClick = onOpenScLikes,
                shape = RoundedCornerShape(20.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    Modifier.padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(
                        shape = SoftHexShape(),
                        color = Color(0x33FF5500),
                        modifier = Modifier.size(44.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(Icons.Default.Cloud, null, tint = Color(0xFFFF5500))
                        }
                    }
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text("SoundCloud", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                        Text(
                            "$scLikedCount треков · Нерелизнутое и лайки SC",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Icon(Icons.Default.ChevronRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        item {
            Row(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                ElevatedCard(
                    onClick = onOpenDownloaded,
                    shape = RoundedCornerShape(20.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Row(
                        Modifier.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Surface(
                            shape = SoftHexShape(),
                            color = MaterialTheme.colorScheme.secondaryContainer,
                            modifier = Modifier.size(44.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(Icons.Default.DownloadDone, null, tint = MaterialTheme.colorScheme.onSecondaryContainer)
                            }
                        }
                        Spacer(Modifier.width(10.dp))
                        Column {
                            Text("Скачанное", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                            Text("$downloadedCount треков", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
                ElevatedCard(
                    onClick = onOpenLocal,
                    shape = RoundedCornerShape(20.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Row(
                        Modifier.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Surface(
                            shape = BurstShape(),
                            color = MaterialTheme.colorScheme.tertiaryContainer,
                            modifier = Modifier.size(44.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(Icons.Default.AudioFile, null, tint = MaterialTheme.colorScheme.onTertiaryContainer)
                            }
                        }
                        Spacer(Modifier.width(10.dp))
                        Column {
                            Text("Локальные", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                            Text("$localCount файлов", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        }
        item {
            FilledTonalButton(
                onClick = onImportLocal,
                shape = RoundedCornerShape(20.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 84.dp)
            ) {
                Icon(Icons.Default.UploadFile, null)
                Spacer(Modifier.width(8.dp))
                Text("Загрузить свой локальный трек (MP3 / FLAC)")
            }
        }
    }
}

@Composable
private fun CollectionDetailScreen(
    title: String,
    subtitle: String,
    coverUrl: String?,
    isLikes: Boolean,
    isLikedItem: Boolean = false,
    onToggleLikeItem: (() -> Unit)? = null,
    tracks: List<TrackItem>,
    currentTrackId: String?,
    isPlaying: Boolean,
    isBusy: Boolean,
    isDownloadingAll: Boolean = false,
    downloadProgressPercent: Int = 0,
    onDownloadAll: (() -> Unit)? = null,
    onBack: () -> Unit,
    onPlayAll: () -> Unit,
    onPlayIndex: (Int) -> Unit,
    onMore: (TrackItem) -> Unit
) {
    val gradColors = listOf(
        MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.7f),
        MaterialTheme.colorScheme.surface
    )
    var filterQuery by remember(title) { mutableStateOf("") }
    var sortMode by remember(title) { mutableIntStateOf(0) } // 0=Новые, 1=А-Я, 2=Артист, 3=Скачанные
    val displayedTracks = remember(tracks, filterQuery, sortMode, isLikes) {
        val indexed = tracks.mapIndexed { idx, tr -> idx to tr }
        if (!isLikes) {
            indexed
        } else {
            val q = filterQuery.trim().lowercase()
            val filtered = if (q.isEmpty()) indexed else indexed.filter { (_, tr) ->
                tr.title.lowercase().contains(q) || tr.artist.lowercase().contains(q)
            }
            when (sortMode) {
                1 -> filtered.sortedBy { it.second.title.lowercase() }
                2 -> filtered.sortedBy { it.second.artist.lowercase() }
                3 -> filtered.filter { OfflineCacheManager.isDownloaded(it.second.id) }
                else -> filtered
            }
        }
    }
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = 96.dp)
    ) {
        item {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Brush.verticalGradient(gradColors))
                    .padding(16.dp)
            ) {
                IconButton(onClick = onBack, modifier = Modifier.align(Alignment.TopStart)) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Назад")
                }
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 36.dp, bottom = 12.dp)
                ) {
                    if (isLikes) {
                        Surface(
                            shape = ScallopedShape(lobes = 12, depth = 0.08f),
                            color = MaterialTheme.colorScheme.primaryContainer,
                            modifier = Modifier.size(148.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    Icons.Default.Favorite,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                    modifier = Modifier.size(68.dp)
                                )
                            }
                        }
                    } else {
                        AsyncImage(
                            model = coverUrl,
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .size(136.dp)
                                .clip(RoundedCornerShape(24.dp))
                        )
                    }
                    Spacer(Modifier.height(14.dp))
                    Text(title, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
                    Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(Modifier.height(14.dp))
                    val colPlayDepth by animateFloatAsState(
                        targetValue = if (isPlaying) 0.10f else 0.0f,
                        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessLow),
                        label = "colPlayMorph"
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        if (onToggleLikeItem != null) {
                            FilledTonalIconButton(
                                onClick = onToggleLikeItem,
                                shape = CircleShape,
                                colors = IconButtonDefaults.filledTonalIconButtonColors(
                                    containerColor = if (isLikedItem) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh,
                                    contentColor = if (isLikedItem) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                                ),
                                modifier = Modifier.size(52.dp)
                            ) {
                                Icon(
                                    if (isLikedItem) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                                    contentDescription = "В коллекцию",
                                    modifier = Modifier.size(24.dp)
                                )
                            }
                        }
                        if (onDownloadAll != null) {
                            val dlWaveDepth by animateFloatAsState(
                                targetValue = if (isDownloadingAll) 0.10f else 0.0f,
                                animationSpec = tween(400),
                                label = "dlWaveDepth"
                            )
                            val dlSpin = if (isDownloadingAll) {
                                val inf = androidx.compose.animation.core.rememberInfiniteTransition(label = "dlSpin")
                                inf.animateFloat(
                                    initialValue = 0f,
                                    targetValue = 360f,
                                    animationSpec = androidx.compose.animation.core.infiniteRepeatable(
                                        animation = tween(3200, easing = androidx.compose.animation.core.LinearEasing),
                                        repeatMode = androidx.compose.animation.core.RepeatMode.Restart
                                    ),
                                    label = "dlSpinAngle"
                                ).value
                            } else 0f

                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                FilledTonalIconButton(
                                    onClick = onDownloadAll,
                                    shape = if (isDownloadingAll) ScallopedShape(lobes = 8, depth = dlWaveDepth) else SoftHexShape(),
                                    colors = IconButtonDefaults.filledTonalIconButtonColors(
                                        containerColor = if (isDownloadingAll) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.secondaryContainer,
                                        contentColor = if (isDownloadingAll) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSecondaryContainer
                                    ),
                                    modifier = Modifier
                                        .size(56.dp)
                                        .graphicsLayer { rotationZ = dlSpin }
                                ) {
                                    Icon(
                                        Icons.Default.Download,
                                        contentDescription = "Скачать всё",
                                        modifier = Modifier
                                            .size(26.dp)
                                            .graphicsLayer { rotationZ = -dlSpin }
                                    )
                                }
                                if (isDownloadingAll) {
                                    Spacer(Modifier.height(4.dp))
                                    Text(
                                        "$downloadProgressPercent%",
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }
                            }
                        }
                        FloatingActionButton(
                            onClick = onPlayAll,
                            shape = ScallopedShape(lobes = 10, depth = colPlayDepth),
                            containerColor = MaterialTheme.colorScheme.primary,
                            contentColor = MaterialTheme.colorScheme.onPrimary,
                            modifier = Modifier.size(64.dp)
                        ) {
                            Icon(
                                if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                                contentDescription = "Слушать",
                                modifier = Modifier.size(32.dp)
                            )
                        }
                    }
                }
            }
        }
        if (isBusy) {
            item {
                Box(Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
            }
        } else {
            if (isLikes && tracks.isNotEmpty()) {
                item {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 6.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedTextField(
                            value = filterQuery,
                            onValueChange = { filterQuery = it },
                            placeholder = { Text("Поиск по «Мне нравится»...") },
                            leadingIcon = { Icon(Icons.Default.Search, null) },
                            trailingIcon = {
                                if (filterQuery.isNotEmpty()) {
                                    IconButton(onClick = { filterQuery = "" }) {
                                        Icon(Icons.Default.Close, null)
                                    }
                                }
                            },
                            singleLine = true,
                            shape = RoundedCornerShape(24.dp),
                            modifier = Modifier.fillMaxWidth()
                        )
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(
                                listOf(
                                    0 to "Новые",
                                    1 to "А–Я",
                                    2 to "Артист",
                                    3 to "Скачанные"
                                )
                            ) { (mode, label) ->
                                FilterChip(
                                    selected = sortMode == mode,
                                    onClick = { sortMode = mode },
                                    label = { Text(label) },
                                    shape = CircleShape
                                )
                            }
                        }
                    }
                }
            }
            items(displayedTracks, key = { it.second.id + "_" + it.first }) { (origIdx, tr) ->
                Box(Modifier.padding(horizontal = 12.dp, vertical = 3.dp)) {
                    TrackRow(
                        track = tr,
                        isActive = tr.id == currentTrackId,
                        onClick = { onPlayIndex(origIdx) },
                        onMore = { onMore(tr) }
                    )
                }
            }
        }
    }
}

@Composable
private fun TrackListView(
    tracks: List<TrackItem>,
    currentTrackId: String?,
    isBusy: Boolean,
    emptyText: String,
    onPlay: (Int) -> Unit,
    onMore: (TrackItem) -> Unit
) {
    if (isBusy) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            CircularProgressIndicator()
        }
        return
    }
    if (tracks.isEmpty()) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text(emptyText, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        return
    }
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        itemsIndexed(tracks) { idx, tr ->
            TrackRow(
                track = tr,
                isActive = tr.id == currentTrackId,
                onClick = { onPlay(idx) },
                onMore = { onMore(tr) }
            )
        }
    }
}

@Composable
private fun TrackRow(
    track: TrackItem,
    isActive: Boolean,
    onClick: () -> Unit,
    onMore: () -> Unit
) {
    val compact = UiCustomization.compactTrackList
    Surface(
        shape = RoundedCornerShape(if (compact) 12.dp else 16.dp),
        tonalElevation = if (isActive) 6.dp else 1.dp,
        color = if (isActive) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surface,
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier.padding(if (compact) 6.dp else 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            val coverSz = if (compact) 40.dp else 50.dp
            Box(modifier = Modifier.size(coverSz)) {
                AsyncImage(
                    model = track.coverUrl,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxSize()
                        .clip(RoundedCornerShape(if (compact) 10.dp else 12.dp))
                )
                if (!track.id.startsWith("local_")) {
                    val isSc = track.id.startsWith("sc:")
                    Surface(
                        shape = CircleShape,
                        color = Color(0xCC121118),
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .padding(2.dp)
                            .size(16.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = if (isSc) Icons.Default.Cloud else Icons.Default.MusicNote,
                                contentDescription = if (isSc) "SoundCloud" else "Яндекс Музыка",
                                tint = if (isSc) Color(0xFFFF5500) else Color(0xFFFFCC00),
                                modifier = Modifier.size(10.dp)
                            )
                        }
                    }
                }
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        track.title,
                        style = MaterialTheme.typography.titleSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    if (track.isExplicit) {
                        Spacer(Modifier.width(6.dp))
                        Surface(
                            shape = RoundedCornerShape(4.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerHighest
                        ) {
                            Text(
                                "E",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp)
                            )
                        }
                    }
                    if (track.isSpoofed || FckCensorEngine.isTrackSpoofed(track.id)) {
                        Spacer(Modifier.width(5.dp))
                        Icon(
                            Icons.Default.Edit,
                            contentDescription = "FckCensor",
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(14.dp)
                        )
                    }
                }
                Text(
                    track.artist,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (OfflineCacheManager.isDownloaded(track.id)) {
                Icon(
                    Icons.Default.DownloadDone,
                    contentDescription = "Скачано",
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier
                        .padding(end = 2.dp)
                        .size(18.dp)
                )
            }
            IconButton(onClick = onMore) {
                Icon(Icons.Default.MoreVert, contentDescription = "FckCensor")
            }
        }
    }
}

@Composable
private fun MiniPlayerBar(
    track: TrackItem,
    isPlaying: Boolean,
    isLoading: Boolean,
    onOpenFull: () -> Unit,
    onToggle: () -> Unit,
    onNext: () -> Unit,
    onPrev: () -> Unit
) {
    var swipeTotal by remember { mutableFloatStateOf(0f) }
    Surface(
        tonalElevation = 8.dp,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        shape = RoundedCornerShape(18.dp),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 10.dp, vertical = 4.dp)
            .clip(RoundedCornerShape(18.dp))
            .pointerInput(track.id) {
                detectHorizontalDragGestures(
                    onDragStart = { swipeTotal = 0f },
                    onDragEnd = {
                        if (swipeTotal < -60f) onNext()
                        else if (swipeTotal > 60f) onPrev()
                        swipeTotal = 0f
                    },
                    onHorizontalDrag = { _, dragAmount -> swipeTotal += dragAmount }
                )
            }
            .clickable(onClick = onOpenFull)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            AsyncImage(
                model = track.coverUrl,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .size(42.dp)
                    .clip(RoundedCornerShape(10.dp))
            )
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    if (track.isSpoofed) "${track.title} ✎" else track.title,
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    track.artist,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (isLoading) {
                CircularProgressIndicator(modifier = Modifier.size(22.dp), strokeWidth = 2.dp)
            } else {
                IconButton(onClick = onToggle) {
                    Icon(if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow, null)
                }
            }
            IconButton(onClick = onNext) {
                Icon(Icons.Default.SkipNext, null)
            }
        }
    }
}

@Composable
private fun ArtistDetailScreen(
    artistName: String,
    coverUrl: String?,
    isLiked: Boolean = false,
    onToggleLike: () -> Unit = {},
    popularTracks: List<TrackItem>,
    recentReleases: List<AlbumItem>,
    albums: List<AlbumItem>,
    playlists: List<PlaylistItem>,
    currentTrackId: String?,
    isPlaying: Boolean,
    isBusy: Boolean,
    onBack: () -> Unit,
    onPlayAll: () -> Unit,
    onPlayArtistWave: () -> Unit,
    onPlayTrackIndex: (Int) -> Unit,
    onPlayScTracks: (List<TrackItem>, Int) -> Unit = { _, _ -> },
    onOpenAlbum: (AlbumItem) -> Unit,
    onOpenPlaylist: (PlaylistItem) -> Unit,
    onMore: (TrackItem) -> Unit
) {
    var expandTracks by remember(artistName) { mutableStateOf(false) }
    var scUnreleased by remember(artistName) { mutableStateOf<List<TrackItem>>(emptyList()) }
    LaunchedEffect(artistName) {
        if (artistName.isNotBlank()) {
            val res = com.fckcensor.yam3.data.SoundCloudApi.searchTracks("$artistName unreleased", limit = 6)
            scUnreleased = if (res.isNotEmpty()) res
            else com.fckcensor.yam3.data.SoundCloudApi.searchTracks(artistName, limit = 6)
        }
    }

    if (isBusy && popularTracks.isEmpty() && albums.isEmpty()) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            CircularProgressIndicator()
        }
        return
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 96.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Hero banner header
        item {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.fillMaxWidth()
            ) {
                Surface(
                    shape = RoundedCornerShape(28.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    shadowElevation = 12.dp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(268.dp)
                ) {
                    Box(Modifier.fillMaxSize()) {
                        if (!coverUrl.isNullOrBlank()) {
                            AsyncImage(
                                model = coverUrl,
                                contentDescription = null,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                        } else {
                            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                Icon(
                                    Icons.Default.Person,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(72.dp)
                                )
                            }
                        }
                        // Smooth vertical fade into surface
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(
                                    Brush.verticalGradient(
                                        colorStops = arrayOf(
                                            0.0f to Color.Black.copy(alpha = 0.25f),
                                            0.45f to Color.Transparent,
                                            0.82f to MaterialTheme.colorScheme.surface.copy(alpha = 0.85f),
                                            1.0f to MaterialTheme.colorScheme.surface
                                        )
                                    )
                                )
                        )
                        // Floating back pill
                        Surface(
                            onClick = onBack,
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.surface.copy(alpha = 0.72f),
                            modifier = Modifier
                                .align(Alignment.TopStart)
                                .padding(12.dp)
                                .size(40.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Назад")
                            }
                        }
                        // Artist title overlaid at bottom of hero banner
                        Column(
                            modifier = Modifier
                                .align(Alignment.BottomStart)
                                .padding(horizontal = 18.dp, vertical = 14.dp)
                        ) {
                            Text(
                                "Исполнитель",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                artistName,
                                style = MaterialTheme.typography.headlineLarge,
                                fontWeight = FontWeight.Black,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
                Spacer(Modifier.height(14.dp))
                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Button(
                        onClick = onPlayAll,
                        shape = RoundedCornerShape(24.dp),
                        contentPadding = PaddingValues(horizontal = 22.dp, vertical = 12.dp)
                    ) {
                        Icon(if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow, null)
                        Spacer(Modifier.width(6.dp))
                        Text(if (isPlaying) "Пауза" else "Слушать")
                    }
                    FilledTonalButton(
                        onClick = onPlayArtistWave,
                        shape = RoundedCornerShape(24.dp),
                        contentPadding = PaddingValues(horizontal = 18.dp, vertical = 12.dp)
                    ) {
                        Icon(Icons.Default.Waves, null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Моя волна")
                    }
                    FilledTonalIconButton(
                        onClick = onToggleLike,
                        shape = CircleShape,
                        colors = IconButtonDefaults.filledTonalIconButtonColors(
                            containerColor = if (isLiked) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh,
                            contentColor = if (isLiked) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                        ),
                        modifier = Modifier.size(48.dp)
                    ) {
                        Icon(
                            if (isLiked) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                            contentDescription = "Лайк исполнителя",
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }
            }
        }

        // 1. Популярные треки (5 штук + раскрывающийся список)
        if (popularTracks.isNotEmpty()) {
            item {
                Text(
                    "Популярные треки",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(top = 8.dp)
                )
            }
            val visibleTracks = if (expandTracks) popularTracks else popularTracks.take(5)
            itemsIndexed(visibleTracks) { idx, tr ->
                TrackRow(
                    track = tr,
                    isActive = tr.id == currentTrackId,
                    onClick = { onPlayTrackIndex(idx) },
                    onMore = { onMore(tr) }
                )
            }
            if (popularTracks.size > 5) {
                item {
                    FilledTonalButton(
                        onClick = { expandTracks = !expandTracks },
                        shape = RoundedCornerShape(20.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            if (expandTracks) "Свернуть"
                            else "Показать все треки (${popularTracks.size})"
                        )
                    }
                }
            }
        }

        // 2. Свежие релизы и синглы
        if (recentReleases.isNotEmpty()) {
            item {
                Text(
                    "Свежие релизы",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(top = 8.dp)
                )
            }
            item {
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    items(recentReleases) { alb ->
                        Surface(
                            shape = RoundedCornerShape(18.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            modifier = Modifier
                                .width(136.dp)
                                .clickable { onOpenAlbum(alb) }
                        ) {
                            Column(Modifier.padding(8.dp)) {
                                AsyncImage(
                                    model = alb.coverUrl,
                                    contentDescription = null,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier
                                        .size(120.dp)
                                        .clip(RoundedCornerShape(12.dp))
                                )
                                Spacer(Modifier.height(6.dp))
                                Text(
                                    alb.title,
                                    style = MaterialTheme.typography.labelLarge,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    alb.artist,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }
        }

        // 3. Альбомы
        if (albums.isNotEmpty()) {
            item {
                Text(
                    "Альбомы",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(top = 8.dp)
                )
            }
            item {
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    items(albums) { alb ->
                        Surface(
                            shape = RoundedCornerShape(18.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            modifier = Modifier
                                .width(136.dp)
                                .clickable { onOpenAlbum(alb) }
                        ) {
                            Column(Modifier.padding(8.dp)) {
                                AsyncImage(
                                    model = alb.coverUrl,
                                    contentDescription = null,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier
                                        .size(120.dp)
                                        .clip(RoundedCornerShape(12.dp))
                                )
                                Spacer(Modifier.height(6.dp))
                                Text(
                                    alb.title,
                                    style = MaterialTheme.typography.labelLarge,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    alb.artist,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }
        }

        // 4. Плейлисты ("В стиле...", "Лучшее...")
        if (playlists.isNotEmpty()) {
            item {
                Text(
                    "Плейлисты",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(top = 8.dp)
                )
            }
            item {
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    items(playlists) { pl ->
                        Surface(
                            shape = RoundedCornerShape(18.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            modifier = Modifier
                                .width(142.dp)
                                .clickable { onOpenPlaylist(pl) }
                        ) {
                            Column(Modifier.padding(8.dp)) {
                                AsyncImage(
                                    model = pl.coverUrl,
                                    contentDescription = null,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier
                                        .size(126.dp)
                                        .clip(RoundedCornerShape(12.dp))
                                )
                                Spacer(Modifier.height(6.dp))
                                Text(
                                    pl.title,
                                    style = MaterialTheme.typography.labelLarge,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }
        }

        // 5. Нерелизнутое / SoundCloud
        if (scUnreleased.isNotEmpty()) {
            item {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.padding(top = 6.dp)
                ) {
                    Icon(Icons.Default.Cloud, null, tint = Color(0xFFFF5500), modifier = Modifier.size(22.dp))
                    Text(
                        "Нерелизнутое · SoundCloud",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
            itemsIndexed(scUnreleased) { idx, tr ->
                TrackRow(
                    track = tr,
                    isActive = tr.id == currentTrackId,
                    onClick = { onPlayScTracks(scUnreleased, idx) },
                    onMore = { onMore(tr) }
                )
            }
        }
    }
}

private fun formatTime(ms: Long): String {
    val totalSec = (ms / 1000).coerceAtLeast(0L)
    val min = totalSec / 60
    val sec = totalSec % 60
    return "%d:%02d".format(min, sec)
}
