package com.soundflow.music.ui

import android.app.Application
import android.content.ContentValues
import android.net.Uri
import android.provider.MediaStore
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.soundflow.music.SoundFlowApp
import com.soundflow.music.data.downloader.MusicDownloader
import com.soundflow.music.data.local.AudioScanner
import com.soundflow.music.data.local.CustomMetadataEntity
import com.soundflow.music.data.local.FavoriteSongEntity
import com.soundflow.music.data.local.PlaylistEntity
import com.soundflow.music.data.local.PlaylistSongCrossRef
import com.soundflow.music.data.model.Song
import com.soundflow.music.data.remote.YouTubeService
import com.soundflow.music.service.MusicController
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import java.util.concurrent.atomic.AtomicInteger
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

    companion object {
        const val FAVORITES_PLAYLIST_ID = -1L
    }

    private val audioScanner = AudioScanner(application)
    private val youtubeService = YouTubeService()
    private val downloader = MusicDownloader(application)
    private val database = (application as SoundFlowApp).database
    private val playlistDao = database.playlistDao()
    private val favoriteDao = database.favoriteDao()
    private val customMetadataDao = database.customMetadataDao()

    val musicController = MusicController(application)

    private val _currentTab = MutableStateFlow(AppTab.LOCAL)
    val currentTab: StateFlow<AppTab> = _currentTab.asStateFlow()

    // Pesan notifikasi singkat (Snackbar)
    private val _toastMessage = MutableStateFlow<String?>(null)
    val toastMessage: StateFlow<String?> = _toastMessage.asStateFlow()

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

    // Status screening & putar stream YouTube
    private val _streamStatus = MutableStateFlow<Map<String, StreamItemStatus>>(emptyMap())
    val streamStatus: StateFlow<Map<String, StreamItemStatus>> = _streamStatus.asStateFlow()

    // Progres auto-screening: Pair(sudahDicek, totalDicek) atau null jika selesai
    private val _screeningProgress = MutableStateFlow<Pair<Int, Int>?>(null)
    val screeningProgress: StateFlow<Pair<Int, Int>?> = _screeningProgress.asStateFlow()

    private val _onlyPlayableFilter = MutableStateFlow(false)
    val onlyPlayableFilter: StateFlow<Boolean> = _onlyPlayableFilter.asStateFlow()

    private var screeningJob: Job? = null

    // Antrean aktif untuk daftar yang memuat lagu online (Stream / Playlist campuran / Favorit)
    private var activeMixedQueue: List<Song> = emptyList()
    private var activeMixedIndex: Int = -1
    private var isUsingMixedQueue: Boolean = false

    // State Favorit (Offline & Online)
    private val _favoriteSongs = MutableStateFlow<List<Song>>(emptyList())
    val favoriteSongs: StateFlow<List<Song>> = _favoriteSongs.asStateFlow()

    private val _favoriteIds = MutableStateFlow<Set<String>>(emptySet())
    val favoriteIds: StateFlow<Set<String>> = _favoriteIds.asStateFlow()

    // State Playlists
    private val _playlists = MutableStateFlow<List<PlaylistEntity>>(emptyList())
    val playlists: StateFlow<List<PlaylistEntity>> = _playlists.asStateFlow()

    private val _playlistSongCounts = MutableStateFlow<Map<Long, Int>>(emptyMap())
    val playlistSongCounts: StateFlow<Map<Long, Int>> = _playlistSongCounts.asStateFlow()

    private val _openedPlaylistId = MutableStateFlow<Long?>(null)
    val openedPlaylistId: StateFlow<Long?> = _openedPlaylistId.asStateFlow()

    private val _openedPlaylistSongs = MutableStateFlow<List<Song>>(emptyList())
    val openedPlaylistSongs: StateFlow<List<Song>> = _openedPlaylistSongs.asStateFlow()

    init {
        musicController.connect()
        loadLocalSongs()
        loadPlaylists()
        loadFavorites()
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

    fun clearToast() {
        _toastMessage.value = null
    }

    fun toggleOnlyPlayableFilter() {
        _onlyPlayableFilter.value = !_onlyPlayableFilter.value
    }

    fun loadLocalSongs() {
        viewModelScope.launch {
            _isScanning.value = true
            val scanned = audioScanner.scanLocalSongs()
            val overrides = customMetadataDao.getAllMetadata().associateBy { it.songId }
            val merged = scanned.map { song ->
                val meta = overrides[song.id]
                if (meta != null) {
                    song.copy(
                        title = meta.title,
                        artist = meta.artist,
                        album = meta.album
                    )
                } else {
                    song
                }
            }
            _localSongs.value = merged
            _isScanning.value = false
        }
    }

    /**
     * Edit metadata lagu lokal (Judul, Artis, Album).
     * Disimpan permanen di database aplikasi (langsung sinkron ke Lagu HP, Favorit, & Playlist)
     * sekaligus mencoba update ke MediaStore Android jika izin memungkinkan.
     */
    fun updateLocalSongMetadata(song: Song, newTitle: String, newArtist: String, newAlbum: String) {
        viewModelScope.launch {
            customMetadataDao.upsertMetadata(
                CustomMetadataEntity(
                    songId = song.id,
                    title = newTitle,
                    artist = newArtist,
                    album = newAlbum
                )
            )
            playlistDao.updateSongMetadataInPlaylists(song.id, newTitle, newArtist)
            favoriteDao.updateFavoriteMetadata(song.id, newTitle, newArtist)

            // Best-effort update ke MediaStore sistem (aman di Android 10-14 dengan try-catch)
            try {
                if (song.mediaUri.startsWith("content://")) {
                    val values = ContentValues().apply {
                        put(MediaStore.Audio.Media.TITLE, newTitle)
                        put(MediaStore.Audio.Media.ARTIST, newArtist)
                        put(MediaStore.Audio.Media.ALBUM, newAlbum)
                    }
                    getApplication<Application>().contentResolver.update(
                        Uri.parse(song.mediaUri),
                        values,
                        null,
                        null
                    )
                }
            } catch (_: Exception) {
                // Scoped Storage Android 11+ mungkin membatasi tulis MediaStore,
                // namun metadata tetap tersimpan permanen di database lokal aplikasi.
            }

            _localSongs.value = _localSongs.value.map {
                if (it.id == song.id) it.copy(title = newTitle, artist = newArtist, album = newAlbum)
                else it
            }
            loadFavorites()
            refreshOpenedPlaylist()
            _toastMessage.value = "Metadata lagu diperbarui ✓"
        }
    }

    /**
     * Kembalikan metadata lagu lokal ke bawaan asli file
     */
    fun resetLocalSongMetadata(song: Song) {
        viewModelScope.launch {
            customMetadataDao.deleteMetadata(song.id)
            val freshSongs = audioScanner.scanLocalSongs()
            val original = freshSongs.find { it.id == song.id }
            if (original != null) {
                playlistDao.updateSongMetadataInPlaylists(song.id, original.title, original.artist)
                favoriteDao.updateFavoriteMetadata(song.id, original.title, original.artist)
            }
            loadLocalSongs()
            loadFavorites()
            refreshOpenedPlaylist()
            _toastMessage.value = "Metadata dikembalikan ke asli"
        }
    }

    fun loadTrendingMusic() {
        viewModelScope.launch {
            _isSearching.value = true
            val trending = youtubeService.getTrendingMusic()
            _recommendedSongs.value = trending
            _isSearching.value = false
            if (trending.isNotEmpty()) {
                startAutoScreening(trending)
            }
        }
    }

    fun searchYouTube(query: String) {
        if (query.isBlank()) {
            _searchResults.value = emptyList()
            if (_recommendedSongs.value.isNotEmpty()) {
                startAutoScreening(_recommendedSongs.value)
            }
            return
        }
        viewModelScope.launch {
            _isSearching.value = true
            val results = youtubeService.searchSongs(query)
            _searchResults.value = results
            _isSearching.value = false
            if (results.isNotEmpty()) {
                startAutoScreening(results)
            }
        }
    }

    /**
     * Auto-screening otomatis saat hasil pencarian/rekomendasi YouTube muncul,
     * sehingga pengguna langsung tahu mana lagu yang bisa diputar tanpa cek manual satu-satu.
     */
    private fun startAutoScreening(songs: List<Song>) {
        screeningJob?.cancel()
        val targetSongs = songs.filter { !it.isLocal && it.youtubeVideoId != null }.take(15)
        if (targetSongs.isEmpty()) {
            _screeningProgress.value = null
            return
        }

        screeningJob = viewModelScope.launch {
            val semaphore = Semaphore(3)
            val checkedCounter = AtomicInteger(0)
            val total = targetSongs.size
            _screeningProgress.value = Pair(0, total)

            val jobs = targetSongs.map { song ->
                launch {
                    val existing = _streamStatus.value[song.id]
                    if (existing != null && existing.checkStatus == CheckStatus.PLAYABLE) {
                        val done = checkedCounter.incrementAndGet()
                        _screeningProgress.value = Pair(done, total)
                        return@launch
                    }

                    val videoId = song.youtubeVideoId ?: return@launch
                    semaphore.withPermit {
                        _streamStatus.value = _streamStatus.value + (
                            song.id to StreamItemStatus(CheckStatus.CHECKING, "Screening...")
                        )
                        val result = youtubeService.checkStreamPlayable(videoId, forceRefresh = false)
                        _streamStatus.value = _streamStatus.value + (
                            song.id to StreamItemStatus(
                                checkStatus = if (result.isPlayable) CheckStatus.PLAYABLE else CheckStatus.UNAVAILABLE,
                                message = result.message
                            )
                        )
                        val done = checkedCounter.incrementAndGet()
                        _screeningProgress.value = Pair(done, total)
                    }
                }
            }
            jobs.joinAll()
            _screeningProgress.value = null
        }
    }

    /**
     * Cek ulang manual satu lagu YouTube (tanpa download)
     */
    fun checkYouTubeStream(song: Song) {
        val videoId = song.youtubeVideoId ?: return
        viewModelScope.launch {
            _streamStatus.value = _streamStatus.value + (
                song.id to StreamItemStatus(CheckStatus.CHECKING, "Mengecek stream...")
            )
            val result = youtubeService.checkStreamPlayable(videoId, forceRefresh = true)
            _streamStatus.value = _streamStatus.value + (
                song.id to StreamItemStatus(
                    checkStatus = if (result.isPlayable) CheckStatus.PLAYABLE else CheckStatus.UNAVAILABLE,
                    message = result.message
                )
            )
        }
    }

    /**
     * Putar lagu dari antrean manapun (Lokal, Stream YouTube, Favorit, atau Playlist campuran)
     */
    fun playQueueSong(queue: List<Song>, song: Song) {
        if (queue.isEmpty()) return

        // Jika seluruh antrean adalah file lokal offline, serahkan langsung ke ExoPlayer playlist
        if (queue.all { it.isLocal }) {
            isUsingMixedQueue = false
            val index = queue.indexOfFirst { it.id == song.id }.coerceAtLeast(0)
            musicController.playPlaylist(
                songs = queue,
                startIndex = index,
                shuffle = musicController.isShuffleEnabled.value
            )
            return
        }

        // Antrean memuat lagu Online (Stream / Playlist campuran / Favorit)
        activeMixedQueue = queue
        activeMixedIndex = queue.indexOfFirst { it.id == song.id }.coerceAtLeast(0)
        isUsingMixedQueue = true

        if (song.isLocal) {
            musicController.playSong(song)
            return
        }

        val videoId = song.youtubeVideoId ?: return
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
                _toastMessage.value = "Gagal memutar '${song.title}' (stream tidak tersedia)"
            }
        }
    }

    /**
     * Acak Sekali: Pilih 1 lagu acak sekarang, selanjutnya berurutan (shuffle mode OFF)
     */
    fun playQueueRandomOnce(queue: List<Song>) {
        if (queue.isEmpty()) return
        val currentId = musicController.currentSong.value?.id
        val currentIdx = queue.indexOfFirst { it.id == currentId }
        var randomIdx = Random.nextInt(queue.size)
        if (queue.size > 1 && randomIdx == currentIdx) {
            randomIdx = (randomIdx + 1) % queue.size
        }

        if (queue.all { it.isLocal }) {
            isUsingMixedQueue = false
            musicController.playPlaylist(songs = queue, startIndex = randomIdx, shuffle = false)
        } else {
            musicController.setShuffleEnabled(false)
            playQueueSong(queue, queue[randomIdx])
        }
    }

    /**
     * Shuffle Acak: Aktifkan mode acak terus-menerus dan mulai dari lagu acak
     */
    fun playQueueShuffleAll(queue: List<Song>) {
        if (queue.isEmpty()) return
        val randomIdx = Random.nextInt(queue.size)

        if (queue.all { it.isLocal }) {
            isUsingMixedQueue = false
            musicController.playPlaylist(songs = queue, startIndex = randomIdx, shuffle = true)
        } else {
            musicController.setShuffleEnabled(true)
            playQueueSong(queue, queue[randomIdx])
        }
    }

    fun skipNext() {
        if (isUsingMixedQueue && activeMixedQueue.isNotEmpty()) {
            val nextIdx = if (musicController.isShuffleEnabled.value && activeMixedQueue.size > 1) {
                var r = Random.nextInt(activeMixedQueue.size)
                if (r == activeMixedIndex) r = (r + 1) % activeMixedQueue.size
                r
            } else {
                (activeMixedIndex + 1) % activeMixedQueue.size
            }
            playQueueSong(activeMixedQueue, activeMixedQueue[nextIdx])
        } else {
            musicController.skipToNext()
        }
    }

    fun skipPrevious() {
        if (isUsingMixedQueue && activeMixedQueue.isNotEmpty()) {
            val prevIdx = if (activeMixedIndex > 0) activeMixedIndex - 1 else activeMixedQueue.lastIndex
            playQueueSong(activeMixedQueue, activeMixedQueue[prevIdx])
        } else {
            musicController.skipToPrevious()
        }
    }

    fun skipRandomOnce() {
        if (isUsingMixedQueue && activeMixedQueue.size > 1) {
            playQueueRandomOnce(activeMixedQueue)
        } else if (musicController.hasQueue()) {
            musicController.skipToRandomOnce()
        } else if (_localSongs.value.isNotEmpty()) {
            playQueueRandomOnce(_localSongs.value)
        }
    }

    fun toggleShuffleMode() {
        musicController.toggleShuffle()
    }

    fun cycleRepeatMode() {
        musicController.cycleRepeatMode()
    }

    /**
     * Download lagu Online menjadi file Offline di HP,
     * lalu otomatis update status lagu tersebut di Playlist & Favorit menjadi Offline!
     */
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
                onCompleted = { file ->
                    _downloadStatus.value = _downloadStatus.value + (song.id to "Tersimpan (Offline) ✓")
                    val localUri = Uri.fromFile(file).toString()
                    viewModelScope.launch {
                        playlistDao.markSongAsOfflineInPlaylists(song.id, localUri)
                        favoriteDao.markFavoriteAsOffline(song.id, localUri)
                        loadFavorites()
                        refreshOpenedPlaylist()
                        loadLocalSongs()
                        _toastMessage.value = "'${song.title}' tersimpan untuk mode Offline ✓"
                    }
                },
                onError = { err ->
                    _downloadStatus.value = _downloadStatus.value + (song.id to "Error: $err")
                }
            )
        }
    }

    // ==================== FAVORIT ====================

    private fun loadFavorites() {
        viewModelScope.launch {
            val favs = favoriteDao.getAllFavorites().map { it.toSong() }
            _favoriteSongs.value = favs
            _favoriteIds.value = favs.map { it.id }.toSet()
            if (_openedPlaylistId.value == FAVORITES_PLAYLIST_ID) {
                _openedPlaylistSongs.value = favs
            }
        }
    }

    fun toggleFavorite(song: Song) {
        viewModelScope.launch {
            if (_favoriteIds.value.contains(song.id)) {
                favoriteDao.removeFavorite(song.id)
                _toastMessage.value = "Dihapus dari Favorit"
            } else {
                favoriteDao.addFavorite(
                    FavoriteSongEntity(
                        songId = song.id,
                        title = song.title,
                        artist = song.artist,
                        mediaUri = song.mediaUri,
                        artworkUri = song.artworkUri,
                        durationMs = song.durationMs,
                        isLocal = song.isLocal,
                        youtubeVideoId = song.youtubeVideoId
                    )
                )
                _toastMessage.value = "Ditambahkan ke Favorit ❤️"
            }
            loadFavorites()
        }
    }

    // ==================== PLAYLIST ====================

    private fun loadPlaylists() {
        viewModelScope.launch {
            val all = playlistDao.getAllPlaylists()
            _playlists.value = all
            val counts = mutableMapOf<Long, Int>()
            for (p in all) {
                counts[p.id] = playlistDao.getSongCountForPlaylist(p.id)
            }
            _playlistSongCounts.value = counts
        }
    }

    fun createPlaylist(name: String) {
        if (name.isBlank()) return
        viewModelScope.launch {
            playlistDao.createPlaylist(PlaylistEntity(name = name.trim()))
            loadPlaylists()
            _toastMessage.value = "Playlist '${name.trim()}' dibuat"
        }
    }

    fun createPlaylistAndAddSong(name: String, song: Song) {
        if (name.isBlank()) return
        viewModelScope.launch {
            val newId = playlistDao.createPlaylist(PlaylistEntity(name = name.trim()))
            playlistDao.addSongToPlaylist(
                PlaylistSongCrossRef(
                    playlistId = newId,
                    songId = song.id,
                    title = song.title,
                    artist = song.artist,
                    mediaUri = song.mediaUri,
                    artworkUri = song.artworkUri,
                    durationMs = song.durationMs,
                    isLocal = song.isLocal,
                    youtubeVideoId = song.youtubeVideoId
                )
            )
            loadPlaylists()
            _toastMessage.value = "Ditambahkan ke '${name.trim()}'"
        }
    }

    fun addSongToPlaylist(playlistId: Long, song: Song) {
        viewModelScope.launch {
            playlistDao.addSongToPlaylist(
                PlaylistSongCrossRef(
                    playlistId = playlistId,
                    songId = song.id,
                    title = song.title,
                    artist = song.artist,
                    mediaUri = song.mediaUri,
                    artworkUri = song.artworkUri,
                    durationMs = song.durationMs,
                    isLocal = song.isLocal,
                    youtubeVideoId = song.youtubeVideoId
                )
            )
            val playlistName = _playlists.value.find { it.id == playlistId }?.name ?: "Playlist"
            loadPlaylists()
            refreshOpenedPlaylist()
            _toastMessage.value = "Ditambahkan ke '$playlistName'"
        }
    }

    fun removeSongFromPlaylist(playlistId: Long, songId: String) {
        viewModelScope.launch {
            if (playlistId == FAVORITES_PLAYLIST_ID) {
                favoriteDao.removeFavorite(songId)
                loadFavorites()
                _toastMessage.value = "Dihapus dari Favorit"
            } else {
                playlistDao.removeSongFromPlaylist(playlistId, songId)
                loadPlaylists()
                refreshOpenedPlaylist()
                _toastMessage.value = "Lagu dihapus dari playlist"
            }
        }
    }

    fun deletePlaylist(playlistId: Long) {
        viewModelScope.launch {
            playlistDao.deleteAllSongsForPlaylist(playlistId)
            playlistDao.deletePlaylist(playlistId)
            if (_openedPlaylistId.value == playlistId) {
                _openedPlaylistId.value = null
                _openedPlaylistSongs.value = emptyList()
            }
            loadPlaylists()
            _toastMessage.value = "Playlist dihapus"
        }
    }

    fun openFavorites() {
        _openedPlaylistId.value = FAVORITES_PLAYLIST_ID
        _openedPlaylistSongs.value = _favoriteSongs.value
    }

    fun openPlaylist(playlistId: Long) {
        _openedPlaylistId.value = playlistId
        viewModelScope.launch {
            _openedPlaylistSongs.value = playlistDao.getSongsForPlaylist(playlistId).map { it.toSong() }
        }
    }

    fun closePlaylistDetail() {
        _openedPlaylistId.value = null
        _openedPlaylistSongs.value = emptyList()
    }

    private suspend fun refreshOpenedPlaylist() {
        val openedId = _openedPlaylistId.value ?: return
        if (openedId == FAVORITES_PLAYLIST_ID) {
            _openedPlaylistSongs.value = favoriteDao.getAllFavorites().map { it.toSong() }
        } else {
            _openedPlaylistSongs.value = playlistDao.getSongsForPlaylist(openedId).map { it.toSong() }
        }
    }

    override fun onCleared() {
        super.onCleared()
        screeningJob?.cancel()
        musicController.release()
    }
}
