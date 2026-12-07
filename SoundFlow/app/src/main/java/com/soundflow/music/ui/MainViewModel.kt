package com.soundflow.music.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.soundflow.music.SoundFlowApp
import com.soundflow.music.data.downloader.MusicDownloader
import com.soundflow.music.data.local.AudioScanner
import com.soundflow.music.data.local.PlaylistEntity
import com.soundflow.music.data.model.Song
import com.soundflow.music.data.remote.YouTubeService
import com.soundflow.music.service.MusicController
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.random.Random

enum class AppTab {
    LOCAL, STREAM, PLAYLIST
}

enum class CheckStatus {
    IDLE, CHECKING, PLAYABLE, UNAVAILABLE
}

data class StreamItemStatus(
    val checkStatus: CheckStatus = CheckStatus.IDLE,
    val message: String? = null
)

class MainViewModel(application: Application) : AndroidViewModel(application) {

    private val audioScanner = AudioScanner(application)
    private val youtubeService = YouTubeService()
    private val downloader = MusicDownloader(application)
    private val playlistDao = (application as SoundFlowApp).database.playlistDao()

    val musicController = MusicController(application)

    private val _currentTab = MutableStateFlow(AppTab.LOCAL)
    val currentTab: StateFlow<AppTab> = _currentTab.asStateFlow()

    // State Lagu Lokal (Offline)
    private val _localSongs = MutableStateFlow<List<Song>>(emptyList())
    val localSongs: StateFlow<List<Song>> = _localSongs.asStateFlow()

    private val _isScanning = MutableStateFlow(false)
    val isScanning: StateFlow<Boolean> = _isScanning.asStateFlow()

    // State Stream YouTube (Online)
    private val _searchResults = MutableStateFlow<List<Song>>(emptyList())
    val searchResults: StateFlow<List<Song>> = _searchResults.asStateFlow()

    private val _recommendedSongs = MutableStateFlow<List<Song>>(emptyList())
    val recommendedSongs: StateFlow<List<Song>> = _recommendedSongs.asStateFlow()

    private val _isSearching = MutableStateFlow(false)
    val isSearching: StateFlow<Boolean> = _isSearching.asStateFlow()

    private val _downloadStatus = MutableStateFlow<Map<String, String>>(emptyMap())
    val downloadStatus: StateFlow<Map<String, String>> = _downloadStatus.asStateFlow()

    // Status cek & putar stream YouTube (tanpa download)
    private val _streamStatus = MutableStateFlow<Map<String, StreamItemStatus>>(emptyMap())
    val streamStatus: StateFlow<Map<String, StreamItemStatus>> = _streamStatus.asStateFlow()

    // Antrean aktif untuk YouTube Stream (agar Next, Next Acak Sekali, dan Shuffle Acak bekerja)
    private var currentStreamQueue: List<Song> = emptyList()
    private var currentStreamIndex: Int = -1
    private var isPlayingStreamQueue: Boolean = false

    // State Playlists
    private val _playlists = MutableStateFlow<List<PlaylistEntity>>(emptyList())
    val playlists: StateFlow<List<PlaylistEntity>> = _playlists.asStateFlow()

    init {
        musicController.connect()
        loadLocalSongs()
        loadPlaylists()
        loadTrendingMusic()

        viewModelScope.launch {
            while (isActive) {
                musicController.updateProgress()
                delay(500)
            }
        }
    }

    fun selectTab(tab: AppTab) {
        _currentTab.value = tab
    }

    fun loadLocalSongs() {
        viewModelScope.launch {
            _isScanning.value = true
            val songs = audioScanner.scanLocalSongs()
            _localSongs.value = songs
            _isScanning.value = false
        }
    }

    fun loadTrendingMusic() {
        viewModelScope.launch {
            _isSearching.value = true
            val trending = youtubeService.getTrendingMusic()
            _recommendedSongs.value = trending
            _isSearching.value = false
        }
    }

    fun searchYouTube(query: String) {
        if (query.isBlank()) {
            _searchResults.value = emptyList()
            return
        }
        viewModelScope.launch {
            _isSearching.value = true
            val results = youtubeService.searchSongs(query)
            _searchResults.value = results
            _isSearching.value = false
        }
    }

    /**
     * Putar lagu lokal beserta seluruh daftar sebagai antrean (agar Next/Prev/Shuffle aktif)
     */
    fun playLocalSong(songs: List<Song>, song: Song) {
        if (songs.isEmpty()) return
        isPlayingStreamQueue = false
        val index = songs.indexOfFirst { it.id == song.id }.coerceAtLeast(0)
        musicController.playPlaylist(
            songs = songs,
            startIndex = index,
            shuffle = musicController.isShuffleEnabled.value
        )
    }

    /**
     * Acak Sekali (Lokal): Pilih 1 lagu acak sekarang, selanjutnya berurutan (shuffle mode OFF)
     */
    fun playLocalRandomOnce(songs: List<Song>) {
        if (songs.isEmpty()) return
        isPlayingStreamQueue = false
        val currentId = musicController.currentSong.value?.id
        val currentIdx = songs.indexOfFirst { it.id == currentId }
        var randomIdx = Random.nextInt(songs.size)
        if (songs.size > 1 && randomIdx == currentIdx) {
            randomIdx = (randomIdx + 1) % songs.size
        }
        musicController.playPlaylist(songs = songs, startIndex = randomIdx, shuffle = false)
    }

    /**
     * Shuffle Acak (Lokal): Aktifkan mode acak terus-menerus dan mulai dari lagu acak
     */
    fun playLocalShuffleAll(songs: List<Song>) {
        if (songs.isEmpty()) return
        isPlayingStreamQueue = false
        val randomIdx = Random.nextInt(songs.size)
        musicController.playPlaylist(songs = songs, startIndex = randomIdx, shuffle = true)
    }

    /**
     * Cek apakah lagu YouTube bisa diputar TANPA mengunduhnya
     */
    fun checkYouTubeStream(song: Song) {
        val videoId = song.youtubeVideoId ?: return
        viewModelScope.launch {
            _streamStatus.value = _streamStatus.value + (
                song.id to StreamItemStatus(CheckStatus.CHECKING, "Mengecek stream...")
            )
            val result = youtubeService.checkStreamPlayable(videoId)
            _streamStatus.value = _streamStatus.value + (
                song.id to StreamItemStatus(
                    checkStatus = if (result.isPlayable) CheckStatus.PLAYABLE else CheckStatus.UNAVAILABLE,
                    message = result.message
                )
            )
        }
    }

    /**
     * Putar lagu streaming YouTube dari daftar yang tampil
     */
    fun playStreamSong(queue: List<Song>, song: Song) {
        val videoId = song.youtubeVideoId ?: return
        currentStreamQueue = queue
        currentStreamIndex = queue.indexOfFirst { it.id == song.id }.coerceAtLeast(0)
        isPlayingStreamQueue = true

        viewModelScope.launch {
            _streamStatus.value = _streamStatus.value + (
                song.id to StreamItemStatus(CheckStatus.CHECKING, "Memuat audio...")
            )
            val streamUrl = youtubeService.resolveAudioStreamUrl(videoId)
            if (streamUrl != null) {
                _streamStatus.value = _streamStatus.value + (
                    song.id to StreamItemStatus(CheckStatus.PLAYABLE, "Memutar ▶")
                )
                val streamSong = song.copy(mediaUri = streamUrl)
                musicController.playSong(streamSong)
            } else {
                _streamStatus.value = _streamStatus.value + (
                    song.id to StreamItemStatus(CheckStatus.UNAVAILABLE, "Tidak bisa diputar")
                )
            }
        }
    }

    /**
     * Acak Sekali (YouTube Stream): Pilih 1 lagu acak sekarang tanpa mengunci mode shuffle
     */
    fun playStreamRandomOnce(queue: List<Song>) {
        if (queue.isEmpty()) return
        musicController.setShuffleEnabled(false)
        var randomIdx = Random.nextInt(queue.size)
        if (queue.size > 1 && randomIdx == currentStreamIndex) {
            randomIdx = (randomIdx + 1) % queue.size
        }
        playStreamSong(queue, queue[randomIdx])
    }

    /**
     * Shuffle Acak (YouTube Stream): Aktifkan mode shuffle terus-menerus dan putar acak
     */
    fun playStreamShuffleAll(queue: List<Song>) {
        if (queue.isEmpty()) return
        musicController.setShuffleEnabled(true)
        val randomIdx = Random.nextInt(queue.size)
        playStreamSong(queue, queue[randomIdx])
    }

    /**
     * Tombol Next di Player (mendukung antrean Lokal & YouTube + Mode Shuffle Acak)
     */
    fun skipNext() {
        if (isPlayingStreamQueue && currentStreamQueue.isNotEmpty()) {
            val nextIdx = if (musicController.isShuffleEnabled.value && currentStreamQueue.size > 1) {
                var r = Random.nextInt(currentStreamQueue.size)
                if (r == currentStreamIndex) r = (r + 1) % currentStreamQueue.size
                r
            } else {
                (currentStreamIndex + 1) % currentStreamQueue.size
            }
            playStreamSong(currentStreamQueue, currentStreamQueue[nextIdx])
        } else {
            musicController.skipToNext()
        }
    }

    /**
     * Tombol Previous di Player
     */
    fun skipPrevious() {
        if (isPlayingStreamQueue && currentStreamQueue.isNotEmpty()) {
            val prevIdx = if (currentStreamIndex > 0) currentStreamIndex - 1 else currentStreamQueue.lastIndex
            playStreamSong(currentStreamQueue, currentStreamQueue[prevIdx])
        } else {
            musicController.skipToPrevious()
        }
    }

    /**
     * Tombol Next Acak Sekali di Player:
     * Langsung lompat ke 1 lagu acak sekali ini saja, lalu kembali berurutan.
     */
    fun skipRandomOnce() {
        if (isPlayingStreamQueue && currentStreamQueue.size > 1) {
            playStreamRandomOnce(currentStreamQueue)
        } else if (musicController.hasQueue()) {
            musicController.skipToRandomOnce()
        } else if (_localSongs.value.isNotEmpty()) {
            playLocalRandomOnce(_localSongs.value)
        }
    }

    fun toggleShuffleMode() {
        musicController.toggleShuffle()
    }

    fun cycleRepeatMode() {
        musicController.cycleRepeatMode()
    }

    fun downloadSong(song: Song) {
        val videoId = song.youtubeVideoId ?: return
        viewModelScope.launch {
            _downloadStatus.value = _downloadStatus.value + (song.id to "Menyiapkan...")
            val streamUrl = youtubeService.resolveAudioStreamUrl(videoId)
            if (streamUrl == null) {
                _downloadStatus.value = _downloadStatus.value + (song.id to "Gagal mendapatkan audio")
                return@launch
            }

            downloader.downloadSong(
                song = song,
                streamUrl = streamUrl,
                onProgress = { progress ->
                    _downloadStatus.value = _downloadStatus.value + (song.id to "Mengunduh $progress%")
                },
                onCompleted = {
                    _downloadStatus.value = _downloadStatus.value + (song.id to "Tersimpan!")
                    loadLocalSongs()
                },
                onError = { err ->
                    _downloadStatus.value = _downloadStatus.value + (song.id to "Error: $err")
                }
            )
        }
    }

    private fun loadPlaylists() {
        viewModelScope.launch {
            _playlists.value = playlistDao.getAllPlaylists()
        }
    }

    fun createPlaylist(name: String) {
        if (name.isBlank()) return
        viewModelScope.launch {
            playlistDao.createPlaylist(PlaylistEntity(name = name))
            loadPlaylists()
        }
    }

    override fun onCleared() {
        super.onCleared()
        musicController.release()
    }
}
