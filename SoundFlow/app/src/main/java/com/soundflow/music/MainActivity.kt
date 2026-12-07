package com.soundflow.music

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.QueueMusic
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.soundflow.music.data.model.Song
import com.soundflow.music.ui.AppTab
import com.soundflow.music.ui.MainViewModel
import com.soundflow.music.ui.components.AddToPlaylistDialog
import com.soundflow.music.ui.components.BottomPlayerBar
import com.soundflow.music.ui.components.EditMetadataDialog
import com.soundflow.music.ui.screens.LocalSongsScreen
import com.soundflow.music.ui.screens.PlaylistScreen
import com.soundflow.music.ui.screens.StreamScreen
import com.soundflow.music.ui.theme.DarkBackground
import com.soundflow.music.ui.theme.DarkSurface
import com.soundflow.music.ui.theme.PurplePrimary
import com.soundflow.music.ui.theme.SoundFlowTheme
import com.soundflow.music.ui.theme.TextSecondary

class MainActivity : ComponentActivity() {

    private val viewModel: MainViewModel by viewModels()

    private val permissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { permissions ->
        val audioGranted = permissions[Manifest.permission.READ_MEDIA_AUDIO] ?: false ||
                permissions[Manifest.permission.READ_EXTERNAL_STORAGE] ?: false
        if (audioGranted) {
            viewModel.loadLocalSongs()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        checkAndRequestPermissions()

        setContent {
            SoundFlowTheme {
                val currentTab by viewModel.currentTab.collectAsState()
                val currentSong by viewModel.musicController.currentSong.collectAsState()
                val isPlaying by viewModel.musicController.isPlaying.collectAsState()
                val currentPosition by viewModel.musicController.currentPosition.collectAsState()
                val duration by viewModel.musicController.duration.collectAsState()
                val isShuffleEnabled by viewModel.musicController.isShuffleEnabled.collectAsState()
                val repeatMode by viewModel.musicController.repeatMode.collectAsState()

                val favoriteIds by viewModel.favoriteIds.collectAsState()
                val playlists by viewModel.playlists.collectAsState()
                val playlistSongCounts by viewModel.playlistSongCounts.collectAsState()
                val toastMessage by viewModel.toastMessage.collectAsState()

                val snackbarHostState = remember { SnackbarHostState() }
                var songToAddToPlaylist by remember { mutableStateOf<Song?>(null) }
                var songToEditMetadata by remember { mutableStateOf<Song?>(null) }

                LaunchedEffect(toastMessage) {
                    toastMessage?.let { msg ->
                        snackbarHostState.showSnackbar(msg, duration = SnackbarDuration.Short)
                        viewModel.clearToast()
                    }
                }

                Scaffold(
                    containerColor = DarkBackground,
                    snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
                    bottomBar = {
                        Column {
                            BottomPlayerBar(
                                currentSong = currentSong,
                                isPlaying = isPlaying,
                                currentPosition = currentPosition,
                                duration = duration,
                                isShuffleEnabled = isShuffleEnabled,
                                repeatMode = repeatMode,
                                isCurrentFavorite = currentSong?.id?.let { favoriteIds.contains(it) } == true,
                                onTogglePlayPause = { viewModel.musicController.togglePlayPause() },
                                onSkipNext = { viewModel.skipNext() },
                                onSkipPrev = { viewModel.skipPrevious() },
                                onSeekTo = { viewModel.musicController.seekTo(it) },
                                onToggleShuffle = { viewModel.toggleShuffleMode() },
                                onSkipRandomOnce = { viewModel.skipRandomOnce() },
                                onCycleRepeat = { viewModel.cycleRepeatMode() },
                                onToggleFavorite = { viewModel.toggleFavorite(it) },
                                onAddToPlaylist = { songToAddToPlaylist = it }
                            )

                            NavigationBar(
                                containerColor = DarkSurface,
                                tonalElevation = 4.dp
                            ) {
                                NavigationBarItem(
                                    selected = currentTab == AppTab.LOCAL,
                                    onClick = { viewModel.selectTab(AppTab.LOCAL) },
                                    icon = { Icon(Icons.Default.MusicNote, contentDescription = "Offline") },
                                    label = { Text("Lagu HP") },
                                    colors = NavigationBarItemDefaults.colors(
                                        selectedIconColor = PurplePrimary,
                                        selectedTextColor = PurplePrimary,
                                        unselectedIconColor = TextSecondary,
                                        unselectedTextColor = TextSecondary,
                                        indicatorColor = Color.Transparent
                                    )
                                )

                                NavigationBarItem(
                                    selected = currentTab == AppTab.STREAM,
                                    onClick = { viewModel.selectTab(AppTab.STREAM) },
                                    icon = { Icon(Icons.Default.Cloud, contentDescription = "Stream") },
                                    label = { Text("Stream YouTube") },
                                    colors = NavigationBarItemDefaults.colors(
                                        selectedIconColor = PurplePrimary,
                                        selectedTextColor = PurplePrimary,
                                        unselectedIconColor = TextSecondary,
                                        unselectedTextColor = TextSecondary,
                                        indicatorColor = Color.Transparent
                                    )
                                )

                                NavigationBarItem(
                                    selected = currentTab == AppTab.PLAYLIST,
                                    onClick = { viewModel.selectTab(AppTab.PLAYLIST) },
                                    icon = { Icon(Icons.Default.QueueMusic, contentDescription = "Playlist") },
                                    label = { Text("Playlist") },
                                    colors = NavigationBarItemDefaults.colors(
                                        selectedIconColor = PurplePrimary,
                                        selectedTextColor = PurplePrimary,
                                        unselectedIconColor = TextSecondary,
                                        unselectedTextColor = TextSecondary,
                                        indicatorColor = Color.Transparent
                                    )
                                )
                            }
                        }
                    }
                ) { innerPadding ->
                    Box(modifier = Modifier.padding(innerPadding)) {
                        when (currentTab) {
                            AppTab.LOCAL -> {
                                val localSongs by viewModel.localSongs.collectAsState()
                                val isScanning by viewModel.isScanning.collectAsState()
                                LocalSongsScreen(
                                    songs = localSongs,
                                    favoriteIds = favoriteIds,
                                    isScanning = isScanning,
                                    onRefreshScan = { viewModel.loadLocalSongs() },
                                    onSongClick = { list, song -> viewModel.playQueueSong(list, song) },
                                    onPlayRandomOnce = { list -> viewModel.playQueueRandomOnce(list) },
                                    onPlayShuffleAll = { list -> viewModel.playQueueShuffleAll(list) },
                                    onToggleFavorite = { viewModel.toggleFavorite(it) },
                                    onAddToPlaylist = { songToAddToPlaylist = it },
                                    onEditMetadata = { songToEditMetadata = it }
                                )
                            }
                            AppTab.STREAM -> {
                                val searchResults by viewModel.searchResults.collectAsState()
                                val recommendedSongs by viewModel.recommendedSongs.collectAsState()
                                val isSearching by viewModel.isSearching.collectAsState()
                                val downloadStatus by viewModel.downloadStatus.collectAsState()
                                val streamStatus by viewModel.streamStatus.collectAsState()
                                val screeningProgress by viewModel.screeningProgress.collectAsState()
                                val onlyPlayableFilter by viewModel.onlyPlayableFilter.collectAsState()
                                StreamScreen(
                                    searchResults = searchResults,
                                    recommendedSongs = recommendedSongs,
                                    favoriteIds = favoriteIds,
                                    isSearching = isSearching,
                                    downloadStatus = downloadStatus,
                                    streamStatus = streamStatus,
                                    screeningProgress = screeningProgress,
                                    onlyPlayableFilter = onlyPlayableFilter,
                                    onToggleOnlyPlayable = { viewModel.toggleOnlyPlayableFilter() },
                                    onSearch = { viewModel.searchYouTube(it) },
                                    onCheckStream = { viewModel.checkYouTubeStream(it) },
                                    onPlayStream = { list, song -> viewModel.playQueueSong(list, song) },
                                    onPlayRandomOnce = { list -> viewModel.playQueueRandomOnce(list) },
                                    onPlayShuffleAll = { list -> viewModel.playQueueShuffleAll(list) },
                                    onToggleFavorite = { viewModel.toggleFavorite(it) },
                                    onAddToPlaylist = { songToAddToPlaylist = it },
                                    onDownload = { viewModel.downloadSong(it) }
                                )
                            }
                            AppTab.PLAYLIST -> {
                                val favoriteSongs by viewModel.favoriteSongs.collectAsState()
                                val openedPlaylistId by viewModel.openedPlaylistId.collectAsState()
                                val openedPlaylistSongs by viewModel.openedPlaylistSongs.collectAsState()
                                val localSongs by viewModel.localSongs.collectAsState()
                                val downloadStatus by viewModel.downloadStatus.collectAsState()
                                PlaylistScreen(
                                    playlists = playlists,
                                    playlistSongCounts = playlistSongCounts,
                                    favoriteCount = favoriteSongs.size,
                                    openedPlaylistId = openedPlaylistId,
                                    openedPlaylistSongs = openedPlaylistSongs,
                                    allLocalSongs = localSongs,
                                    downloadStatus = downloadStatus,
                                    onCreatePlaylist = { viewModel.createPlaylist(it) },
                                    onDeletePlaylist = { viewModel.deletePlaylist(it) },
                                    onOpenFavorites = { viewModel.openFavorites() },
                                    onOpenPlaylist = { viewModel.openPlaylist(it) },
                                    onCloseDetail = { viewModel.closePlaylistDetail() },
                                    onAddLocalSongToPlaylist = { pid, song -> viewModel.addSongToPlaylist(pid, song) },
                                    onRemoveSongFromPlaylist = { pid, sid -> viewModel.removeSongFromPlaylist(pid, sid) },
                                    onPlaySong = { list, song -> viewModel.playQueueSong(list, song) },
                                    onPlayRandomOnce = { list -> viewModel.playQueueRandomOnce(list) },
                                    onPlayShuffleAll = { list -> viewModel.playQueueShuffleAll(list) },
                                    onDownloadSong = { viewModel.downloadSong(it) }
                                )
                            }
                        }
                    }
                }

                // Dialog global "Masukkan ke Playlist" (bisa dipanggil dari tab mana saja)
                songToAddToPlaylist?.let { song ->
                    AddToPlaylistDialog(
                        song = song,
                        playlists = playlists,
                        playlistSongCounts = playlistSongCounts,
                        onDismiss = { songToAddToPlaylist = null },
                        onSelectPlaylist = { playlistId ->
                            viewModel.addSongToPlaylist(playlistId, song)
                        },
                        onCreateAndAdd = { name ->
                            viewModel.createPlaylistAndAddSong(name, song)
                        }
                    )
                }

                // Dialog Edit Metadata lagu lokal (Judul, Artis, Album)
                songToEditMetadata?.let { song ->
                    EditMetadataDialog(
                        song = song,
                        onDismiss = { songToEditMetadata = null },
                        onSave = { newTitle, newArtist, newAlbum ->
                            viewModel.updateLocalSongMetadata(song, newTitle, newArtist, newAlbum)
                        },
                        onReset = {
                            viewModel.resetLocalSongMetadata(song)
                        }
                    )
                }
            }
        }
    }

    private fun checkAndRequestPermissions() {
        val permissions = mutableListOf<String>()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.READ_MEDIA_AUDIO) != PackageManager.PERMISSION_GRANTED) {
                permissions.add(Manifest.permission.READ_MEDIA_AUDIO)
            }
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                permissions.add(Manifest.permission.POST_NOTIFICATIONS)
            }
        } else {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.READ_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED) {
                permissions.add(Manifest.permission.READ_EXTERNAL_STORAGE)
            }
        }

        if (permissions.isNotEmpty()) {
            permissionLauncher.launch(permissions.toTypedArray())
        }
    }
}
