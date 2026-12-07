package com.soundflow.music.service

import android.content.ComponentName
import android.content.Context
import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.ListenableFuture
import com.google.common.util.concurrent.MoreExecutors
import com.soundflow.music.data.model.Song
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.random.Random

/**
 * Controller penghubung antara UI Jetpack Compose dengan Background MusicService.
 * Mendukung antrean penuh, Shuffle Acak (terus-menerus), Next Acak Sekali, dan Repeat Mode.
 */
@OptIn(UnstableApi::class)
class MusicController(private val context: Context) {

    private var controllerFuture: ListenableFuture<MediaController>? = null
    var mediaController: MediaController? = null
        private set

    private val _currentSong = MutableStateFlow<Song?>(null)
    val currentSong: StateFlow<Song?> = _currentSong.asStateFlow()

    private val _isPlaying = MutableStateFlow(false)
    val isPlaying: StateFlow<Boolean> = _isPlaying.asStateFlow()

    private val _currentPosition = MutableStateFlow(0L)
    val currentPosition: StateFlow<Long> = _currentPosition.asStateFlow()

    private val _duration = MutableStateFlow(0L)
    val duration: StateFlow<Long> = _duration.asStateFlow()

    private val _isShuffleEnabled = MutableStateFlow(false)
    val isShuffleEnabled: StateFlow<Boolean> = _isShuffleEnabled.asStateFlow()

    private val _repeatMode = MutableStateFlow(Player.REPEAT_MODE_OFF)
    val repeatMode: StateFlow<Int> = _repeatMode.asStateFlow()

    fun connect(onConnected: () -> Unit = {}) {
        val sessionToken = SessionToken(context, ComponentName(context, MusicService::class.java))
        controllerFuture = MediaController.Builder(context, sessionToken).buildAsync()
        controllerFuture?.addListener({
            try {
                mediaController = controllerFuture?.get()
                setupPlayerListener()
                onConnected()
            } catch (e: Exception) {
                e.printStackTrace()
            }
        }, MoreExecutors.directExecutor())
    }

    private fun setupPlayerListener() {
        val controller = mediaController ?: return
        _isShuffleEnabled.value = controller.shuffleModeEnabled
        _repeatMode.value = controller.repeatMode

        controller.addListener(object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) {
                _isPlaying.value = isPlaying
            }

            override fun onShuffleModeEnabledChanged(shuffleModeEnabled: Boolean) {
                _isShuffleEnabled.value = shuffleModeEnabled
            }

            override fun onRepeatModeChanged(repeatMode: Int) {
                _repeatMode.value = repeatMode
            }

            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                mediaItem?.let { item ->
                    val metadata = item.mediaMetadata
                    val localUri = item.localConfiguration?.uri
                    val uriStr = localUri?.toString() ?: item.requestMetadata.mediaUri?.toString() ?: ""
                    val isLocalFile = localUri?.scheme == "content" ||
                        localUri?.scheme == "file" ||
                        !item.mediaId.startsWith("yt_")
                    val ytId = if (item.mediaId.startsWith("yt_")) {
                        item.mediaId.removePrefix("yt_")
                    } else null

                    _currentSong.value = Song(
                        id = item.mediaId,
                        title = metadata.title?.toString() ?: "Unknown Title",
                        artist = metadata.artist?.toString() ?: "Unknown Artist",
                        album = metadata.albumTitle?.toString() ?: "",
                        mediaUri = uriStr,
                        artworkUri = metadata.artworkUri?.toString(),
                        durationMs = mediaController?.duration?.coerceAtLeast(0L) ?: 0L,
                        isLocal = isLocalFile,
                        isDownloaded = isLocalFile,
                        youtubeVideoId = ytId
                    )
                }
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                if (playbackState == Player.STATE_READY) {
                    _duration.value = mediaController?.duration?.coerceAtLeast(0L) ?: 0L
                }
            }
        })
    }

    fun playSong(song: Song) {
        val controller = mediaController ?: return
        val mediaItem = song.toMediaItem()

        controller.setMediaItem(mediaItem)
        controller.prepare()
        controller.play()
        _currentSong.value = song
    }

    fun playPlaylist(songs: List<Song>, startIndex: Int = 0, shuffle: Boolean = _isShuffleEnabled.value) {
        val controller = mediaController ?: return
        if (songs.isEmpty()) return

        val safeIndex = startIndex.coerceIn(0, songs.lastIndex)
        val mediaItems = songs.map { it.toMediaItem() }

        controller.shuffleModeEnabled = shuffle
        _isShuffleEnabled.value = shuffle

        controller.setMediaItems(mediaItems, safeIndex, 0L)
        controller.prepare()
        controller.play()
        _currentSong.value = songs[safeIndex]
    }

    fun setShuffleEnabled(enabled: Boolean) {
        val controller = mediaController
        if (controller != null) {
            controller.shuffleModeEnabled = enabled
        }
        _isShuffleEnabled.value = enabled
    }

    fun toggleShuffle() {
        setShuffleEnabled(!_isShuffleEnabled.value)
    }

    fun cycleRepeatMode() {
        val nextMode = when (_repeatMode.value) {
            Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL
            Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
            else -> Player.REPEAT_MODE_OFF
        }
        mediaController?.repeatMode = nextMode
        _repeatMode.value = nextMode
    }

    /**
     * Lompat ke 1 lagu acak SEKALI saja, lalu lanjut berurutan (shuffleMode dimatikan).
     */
    fun skipToRandomOnce(): Boolean {
        val controller = mediaController ?: return false
        val count = controller.mediaItemCount
        if (count <= 1) return false

        val currentIdx = controller.currentMediaItemIndex
        var randomIdx = Random.nextInt(count)
        if (randomIdx == currentIdx) {
            randomIdx = (randomIdx + 1) % count
        }

        controller.shuffleModeEnabled = false
        _isShuffleEnabled.value = false
        controller.seekToDefaultPosition(randomIdx)
        controller.play()
        return true
    }

    fun hasQueue(): Boolean {
        return (mediaController?.mediaItemCount ?: 0) > 1
    }

    fun togglePlayPause() {
        val controller = mediaController ?: return
        if (controller.isPlaying) {
            controller.pause()
        } else {
            controller.play()
        }
    }

    fun seekTo(positionMs: Long) {
        mediaController?.seekTo(positionMs)
    }

    fun skipToNext() {
        val controller = mediaController ?: return
        if (controller.hasNextMediaItem()) {
            controller.seekToNextMediaItem()
        } else if (controller.mediaItemCount > 0) {
            controller.seekToDefaultPosition(0)
            controller.play()
        }
    }

    fun skipToPrevious() {
        val controller = mediaController ?: return
        if (controller.hasPreviousMediaItem()) {
            controller.seekToPreviousMediaItem()
        } else {
            controller.seekTo(0L)
        }
    }

    fun updateProgress() {
        mediaController?.let {
            _currentPosition.value = it.currentPosition
            if (it.duration > 0) {
                _duration.value = it.duration
            }
        }
    }

    fun release() {
        controllerFuture?.let {
            MediaController.releaseFuture(it)
        }
    }

    private fun Song.toMediaItem(): MediaItem {
        val metadata = MediaMetadata.Builder()
            .setTitle(title)
            .setArtist(artist)
            .setAlbumTitle(album)
            .apply {
                if (artworkUri != null) {
                    setArtworkUri(Uri.parse(artworkUri))
                }
            }
            .build()

        return MediaItem.Builder()
            .setMediaId(id)
            .setUri(mediaUri)
            .setMediaMetadata(metadata)
            .build()
    }
}
