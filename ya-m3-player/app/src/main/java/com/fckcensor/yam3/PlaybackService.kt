package com.fckcensor.yam3

import android.app.PendingIntent
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.media3.common.ForwardingPlayer
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.CommandButton
import androidx.media3.session.LibraryResult
import androidx.media3.session.MediaLibraryService
import androidx.media3.session.MediaSession
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionResult
import com.fckcensor.yam3.data.OfflineCacheManager
import com.fckcensor.yam3.data.TrackItem
import com.fckcensor.yam3.ui.PlayerController
import com.google.common.collect.ImmutableList
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import kotlinx.coroutines.launch

class PlaybackService : MediaLibraryService() {
    private var mediaSession: MediaLibrarySession? = null

    companion object {
        const val ACTION_LIKE = "com.fckcensor.yam3.ACTION_LIKE"
        const val ACTION_DISLIKE = "com.fckcensor.yam3.ACTION_DISLIKE"

        private const val NODE_ROOT = "auralis_root"
        private const val NODE_WAVE = "auralis_wave"
        private const val NODE_OFFLINE = "auralis_offline"

        @Volatile var sharedPlayer: ExoPlayer? = null
        @Volatile var onNextCallback: (() -> Unit)? = null
        @Volatile var onPrevCallback: (() -> Unit)? = null
        @Volatile var onLikeCallback: (() -> Unit)? = null
        @Volatile var onDislikeCallback: (() -> Unit)? = null
        @Volatile private var activeSession: MediaLibrarySession? = null
        @Volatile private var currentLiked: Boolean = false

        fun updateLikeState(liked: Boolean) {
            currentLiked = liked
            activeSession?.setCustomLayout(buildCustomButtons(liked))
        }

        fun switchPlayer(newPlayer: ExoPlayer) {
            sharedPlayer = newPlayer
            activeSession?.setPlayer(wrapPlayer(newPlayer))
        }

        private fun wrapPlayer(player: ExoPlayer): ForwardingPlayer {
            return object : ForwardingPlayer(player) {
                override fun getAvailableCommands(): Player.Commands {
                    return super.getAvailableCommands().buildUpon()
                        .add(Player.COMMAND_SEEK_TO_NEXT)
                        .add(Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM)
                        .add(Player.COMMAND_SEEK_TO_PREVIOUS)
                        .add(Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM)
                        .build()
                }

                override fun isCommandAvailable(command: Int): Boolean {
                    if (command == Player.COMMAND_SEEK_TO_NEXT ||
                        command == Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM ||
                        command == Player.COMMAND_SEEK_TO_PREVIOUS ||
                        command == Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM
                    ) return true
                    return super.isCommandAvailable(command)
                }

                override fun seekToNext() {
                    onNextCallback?.invoke()
                }

                override fun seekToNextMediaItem() {
                    onNextCallback?.invoke()
                }

                override fun seekToPrevious() {
                    onPrevCallback?.invoke()
                }

                override fun seekToPreviousMediaItem() {
                    onPrevCallback?.invoke()
                }
            }
        }

        private fun buildCustomButtons(liked: Boolean): List<CommandButton> {
            val likeBtn = CommandButton.Builder()
                .setDisplayName(if (liked) "Убрать лайк" else "Мне нравится")
                .setIconResId(if (liked) R.drawable.ic_media_like_filled else R.drawable.ic_media_like_outline)
                .setSessionCommand(SessionCommand(ACTION_LIKE, Bundle.EMPTY))
                .build()
            val dislikeBtn = CommandButton.Builder()
                .setDisplayName("Не моё")
                .setIconResId(R.drawable.ic_media_dislike)
                .setSessionCommand(SessionCommand(ACTION_DISLIKE, Bundle.EMPTY))
                .build()
            return listOf(dislikeBtn, likeBtn)
        }
    }

    private fun browsableItem(id: String, title: String, subtitle: String): MediaItem {
        val meta = MediaMetadata.Builder()
            .setTitle(title)
            .setSubtitle(subtitle)
            .setIsBrowsable(true)
            .setIsPlayable(false)
            .setMediaType(MediaMetadata.MEDIA_TYPE_FOLDER_PLAYLISTS)
            .build()
        return MediaItem.Builder().setMediaId(id).setMediaMetadata(meta).build()
    }

    private fun playableItem(prefix: String, track: TrackItem): MediaItem {
        val meta = MediaMetadata.Builder()
            .setTitle(track.title)
            .setArtist(track.artist)
            .setIsBrowsable(false)
            .setIsPlayable(true)
            .setMediaType(MediaMetadata.MEDIA_TYPE_MUSIC)
            .apply { track.coverUrl?.let { setArtworkUri(Uri.parse(it)) } }
            .build()
        return MediaItem.Builder().setMediaId("$prefix:${track.id}").setMediaMetadata(meta).build()
    }

    override fun onCreate() {
        super.onCreate()
        val player = sharedPlayer ?: AudioBeatAnalyzer.buildExoPlayer(this)
            .also { sharedPlayer = it }

        val forwardingPlayer = wrapPlayer(player)

        val sessionIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val sessionActivityPendingIntent = PendingIntent.getActivity(
            this,
            0,
            sessionIntent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        val callback = object : MediaLibrarySession.Callback {
            override fun onConnect(
                session: MediaSession,
                controller: MediaSession.ControllerInfo
            ): MediaSession.ConnectionResult {
                val base = super.onConnect(session, controller)
                val sessionCommands = base.availableSessionCommands.buildUpon()
                    .add(SessionCommand(ACTION_LIKE, Bundle.EMPTY))
                    .add(SessionCommand(ACTION_DISLIKE, Bundle.EMPTY))
                    .build()
                return MediaSession.ConnectionResult.AcceptedResultBuilder(session)
                    .setAvailableSessionCommands(sessionCommands)
                    .setAvailablePlayerCommands(base.availablePlayerCommands)
                    .build()
            }

            override fun onCustomCommand(
                session: MediaSession,
                controller: MediaSession.ControllerInfo,
                customCommand: SessionCommand,
                args: Bundle
            ): ListenableFuture<SessionResult> {
                when (customCommand.customAction) {
                    ACTION_LIKE -> onLikeCallback?.invoke()
                    ACTION_DISLIKE -> onDislikeCallback?.invoke()
                }
                return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
            }

            override fun onGetLibraryRoot(
                session: MediaLibrarySession,
                browser: MediaSession.ControllerInfo,
                params: LibraryParams?
            ): ListenableFuture<LibraryResult<MediaItem>> {
                val root = browsableItem(NODE_ROOT, "Auralis", "Яндекс Музыка")
                return Futures.immediateFuture(LibraryResult.ofItem(root, params))
            }

            override fun onGetChildren(
                session: MediaLibrarySession,
                browser: MediaSession.ControllerInfo,
                parentId: String,
                page: Int,
                pageSize: Int,
                params: LibraryParams?
            ): ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> {
                val items: List<MediaItem> = when (parentId) {
                    NODE_ROOT -> listOf(
                        MediaItem.Builder()
                            .setMediaId("action:start_wave")
                            .setMediaMetadata(
                                MediaMetadata.Builder()
                                    .setTitle("✦ Запустить Мою волну")
                                    .setSubtitle("Бесконечный поток рекомендаций")
                                    .setIsBrowsable(false)
                                    .setIsPlayable(true)
                                    .setMediaType(MediaMetadata.MEDIA_TYPE_RADIO_STATION)
                                    .build()
                            )
                            .build(),
                        browsableItem(NODE_WAVE, "Текущая очередь", "Продолжить прослушивание"),
                        browsableItem(NODE_OFFLINE, "Скачанные треки", "Доступно без сети")
                    )
                    NODE_WAVE -> {
                        val q = PlayerController.getInstance(this@PlaybackService).currentQueue.value
                        q.map { playableItem("queue", it) }
                    }
                    NODE_OFFLINE -> {
                        OfflineCacheManager.init(this@PlaybackService)
                        OfflineCacheManager.getDownloadedTracks().map { playableItem("offline", it) }
                    }
                    else -> emptyList()
                }
                return Futures.immediateFuture(LibraryResult.ofItemList(ImmutableList.copyOf(items), params))
            }

            override fun onSetMediaItems(
                mediaSession: MediaSession,
                controller: MediaSession.ControllerInfo,
                mediaItems: MutableList<MediaItem>,
                startIndex: Int,
                startPositionMs: Long
            ): ListenableFuture<MediaSession.MediaItemsWithStartPosition> {
                val targetId = mediaItems.getOrNull(startIndex)?.mediaId ?: ""
                val pc = PlayerController.getInstance(this@PlaybackService)
                when {
                    targetId == "action:start_wave" -> {
                        kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.Main).launch {
                            val fresh = com.fckcensor.yam3.data.YandexMusicApi.startWaveSession("user:onyourwave")
                            if (fresh.isNotEmpty()) {
                                pc.playFromQueue(fresh, 0, isWave = true, stationId = "user:onyourwave", sourceName = "Моя волна")
                            }
                        }
                    }
                    targetId.startsWith("queue:") -> {
                        val trackId = targetId.removePrefix("queue:")
                        val idx = pc.currentQueue.value.indexOfFirst { it.id == trackId }
                        if (idx >= 0) pc.playQueueIndex(idx)
                    }
                    targetId.startsWith("offline:") -> {
                        val trackId = targetId.removePrefix("offline:")
                        val list = OfflineCacheManager.getDownloadedTracks()
                        val idx = list.indexOfFirst { it.id == trackId }
                        if (idx >= 0) pc.playFromQueue(list, idx, sourceName = "Офлайн")
                    }
                }
                return super.onSetMediaItems(mediaSession, controller, mediaItems, startIndex, startPositionMs)
            }
        }

        mediaSession = MediaLibrarySession.Builder(this, forwardingPlayer, callback)
            .setSessionActivity(sessionActivityPendingIntent)
            .setCustomLayout(buildCustomButtons(currentLiked))
            .build()
        activeSession = mediaSession
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaLibrarySession? = mediaSession

    override fun onTaskRemoved(rootIntent: Intent?) {
        val player = mediaSession?.player
        if (player == null || !player.playWhenReady || player.mediaItemCount == 0) {
            stopSelf()
        }
    }

    override fun onDestroy() {
        activeSession = null
        mediaSession?.release()
        mediaSession = null
        super.onDestroy()
    }
}
