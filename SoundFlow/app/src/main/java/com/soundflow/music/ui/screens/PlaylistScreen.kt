package com.soundflow.music.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Casino
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.QueueMusic
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.soundflow.music.data.local.PlaylistEntity
import com.soundflow.music.data.model.Song
import com.soundflow.music.ui.MainViewModel
import com.soundflow.music.ui.components.SourceStatusBadge
import com.soundflow.music.ui.theme.AccentGreen
import com.soundflow.music.ui.theme.AccentRed
import com.soundflow.music.ui.theme.DarkSurface
import com.soundflow.music.ui.theme.DarkSurfaceVariant
import com.soundflow.music.ui.theme.PurplePrimary
import com.soundflow.music.ui.theme.TextPrimary
import com.soundflow.music.ui.theme.TextSecondary

private enum class SourceFilter {
    ALL, OFFLINE, ONLINE
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PlaylistScreen(
    playlists: List<PlaylistEntity>,
    playlistSongCounts: Map<Long, Int>,
    favoriteCount: Int,
    openedPlaylistId: Long?,
    openedPlaylistSongs: List<Song>,
    allLocalSongs: List<Song>,
    downloadStatus: Map<String, String>,
    onCreatePlaylist: (String) -> Unit,
    onDeletePlaylist: (Long) -> Unit,
    onOpenFavorites: () -> Unit,
    onOpenPlaylist: (Long) -> Unit,
    onCloseDetail: () -> Unit,
    onAddLocalSongToPlaylist: (Long, Song) -> Unit,
    onRemoveSongFromPlaylist: (Long, String) -> Unit,
    onPlaySong: (List<Song>, Song) -> Unit,
    onPlayRandomOnce: (List<Song>) -> Unit,
    onPlayShuffleAll: (List<Song>) -> Unit,
    onDownloadSong: (Song) -> Unit
) {
    var showCreateDialog by remember { mutableStateOf(false) }
    var newPlaylistName by remember { mutableStateOf("") }
    var showPickLocalSongsDialog by remember { mutableStateOf(false) }

    if (openedPlaylistId != null) {
        // ==================== TAMPILAN DETAIL PLAYLIST / FAVORIT ====================
        val isFavorites = openedPlaylistId == MainViewModel.FAVORITES_PLAYLIST_ID
        val title = if (isFavorites) "❤️ Lagu Favorit"
        else playlists.find { it.id == openedPlaylistId }?.name ?: "Playlist"

        var filter by remember { mutableStateOf(SourceFilter.ALL) }

        val displayedSongs = remember(openedPlaylistSongs, filter) {
            when (filter) {
                SourceFilter.ALL -> openedPlaylistSongs
                SourceFilter.OFFLINE -> openedPlaylistSongs.filter { it.isLocal }
                SourceFilter.ONLINE -> openedPlaylistSongs.filter { !it.isLocal }
            }
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp)
        ) {
            Spacer(modifier = Modifier.height(10.dp))

            // Header Back + Judul + Tombol Tambah Lagu HP
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onCloseDetail) {
                    Icon(Icons.Default.ArrowBack, contentDescription = "Kembali", tint = TextPrimary)
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = title,
                        color = TextPrimary,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "${openedPlaylistSongs.size} lagu (${openedPlaylistSongs.count { it.isLocal }} Offline • ${openedPlaylistSongs.count { !it.isLocal }} Online)",
                        color = TextSecondary,
                        fontSize = 11.sp
                    )
                }

                if (!isFavorites) {
                    FilledTonalButton(
                        onClick = { showPickLocalSongsDialog = true },
                        shape = RoundedCornerShape(10.dp),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
                    ) {
                        Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Lagu HP", fontSize = 12.sp)
                    }
                }
            }

            // Filter chips: Semua / Offline / Online
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilterChip(
                    selected = filter == SourceFilter.ALL,
                    onClick = { filter = SourceFilter.ALL },
                    label = { Text("Semua", fontSize = 12.sp) }
                )
                FilterChip(
                    selected = filter == SourceFilter.OFFLINE,
                    onClick = { filter = SourceFilter.OFFLINE },
                    label = { Text("Offline", fontSize = 12.sp) }
                )
                FilterChip(
                    selected = filter == SourceFilter.ONLINE,
                    onClick = { filter = SourceFilter.ONLINE },
                    label = { Text("Online", fontSize = 12.sp) }
                )
            }

            if (displayedSongs.isNotEmpty()) {
                Spacer(modifier = Modifier.height(6.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = { onPlayRandomOnce(displayedSongs) },
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, PurplePrimary),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
                    ) {
                        Icon(Icons.Default.Casino, contentDescription = null, tint = PurplePrimary, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Acak Sekali", color = TextPrimary, fontSize = 12.sp)
                    }

                    Button(
                        onClick = { onPlayShuffleAll(displayedSongs) },
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(10.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = PurplePrimary),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
                    ) {
                        Icon(Icons.Default.Shuffle, contentDescription = null, tint = Color.White, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Shuffle Acak", color = Color.White, fontSize = 12.sp)
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            if (displayedSongs.isEmpty()) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(
                            imageVector = if (isFavorites) Icons.Default.Favorite else Icons.Default.QueueMusic,
                            contentDescription = null,
                            tint = TextSecondary,
                            modifier = Modifier.size(56.dp)
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                        Text(
                            text = if (isFavorites) "Belum ada lagu favorit" else "Playlist ini masih kosong",
                            color = TextSecondary,
                            fontSize = 14.sp
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = if (isFavorites) {
                                "Tap ikon ❤️ di Lagu HP atau Stream YouTube"
                            } else {
                                "Tap tombol '+ Lagu HP' di atas atau ikon '+' di Lagu HP / YouTube"
                            },
                            color = TextSecondary,
                            fontSize = 12.sp
                        )
                    }
                }
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    contentPadding = PaddingValues(bottom = 90.dp)
                ) {
                    items(displayedSongs) { song ->
                        val dlStatus = downloadStatus[song.id]
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .clickable { onPlaySong(displayedSongs, song) },
                            color = DarkSurfaceVariant
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                AsyncImage(
                                    model = song.artworkUri ?: "https://images.unsplash.com/photo-1511671782779-c97d3d27a1d4?w=100",
                                    contentDescription = null,
                                    modifier = Modifier
                                        .size(46.dp)
                                        .clip(RoundedCornerShape(6.dp)),
                                    contentScale = ContentScale.Crop
                                )

                                Spacer(modifier = Modifier.width(10.dp))

                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = song.title,
                                        color = TextPrimary,
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.Medium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Spacer(modifier = Modifier.height(2.dp))
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        SourceStatusBadge(isLocal = song.isLocal)
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text(
                                            text = "${song.artist} • ${song.durationFormatted}",
                                            color = TextSecondary,
                                            fontSize = 11.sp,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    if (dlStatus != null) {
                                        Text(
                                            text = dlStatus,
                                            color = AccentGreen,
                                            fontSize = 10.sp,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                    }
                                }

                                // Jika lagu masih Online, tampilkan tombol Download agar bisa jadi Offline!
                                if (!song.isLocal && song.youtubeVideoId != null) {
                                    IconButton(
                                        onClick = { onDownloadSong(song) },
                                        modifier = Modifier.size(36.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Download,
                                            contentDescription = "Download jadi Offline",
                                            tint = AccentGreen,
                                            modifier = Modifier.size(20.dp)
                                        )
                                    }
                                }

                                IconButton(
                                    onClick = { onRemoveSongFromPlaylist(openedPlaylistId, song.id) },
                                    modifier = Modifier.size(36.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.DeleteOutline,
                                        contentDescription = "Hapus",
                                        tint = AccentRed,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // Dialog Tambah Lagu Lokal langsung dari dalam Playlist
        if (showPickLocalSongsDialog && !isFavorites) {
            AlertDialog(
                onDismissRequest = { showPickLocalSongsDialog = false },
                containerColor = DarkSurface,
                title = { Text("Pilih Lagu HP", color = TextPrimary, fontSize = 17.sp, fontWeight = FontWeight.Bold) },
                text = {
                    if (allLocalSongs.isEmpty()) {
                        Text("Tidak ada lagu offline di HP.", color = TextSecondary)
                    } else {
                        LazyColumn(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 320.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            items(allLocalSongs) { localSong ->
                                Surface(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(8.dp))
                                        .clickable {
                                            onAddLocalSongToPlaylist(openedPlaylistId, localSong)
                                        },
                                    color = DarkSurfaceVariant
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(10.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = localSong.title,
                                                color = TextPrimary,
                                                fontSize = 13.sp,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Text(
                                                text = localSong.artist,
                                                color = TextSecondary,
                                                fontSize = 11.sp,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                        Icon(Icons.Default.Add, contentDescription = "Tambah", tint = PurplePrimary)
                                    }
                                }
                            }
                        }
                    }
                },
                confirmButton = {
                    TextButton(onClick = { showPickLocalSongsDialog = false }) {
                        Text("Selesai", color = PurplePrimary)
                    }
                }
            )
        }
        return
    }

    // ==================== TAMPILAN DAFTAR PLAYLIST & FAVORIT ====================
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp)
    ) {
        Spacer(modifier = Modifier.height(12.dp))

        // Kartu Favorit (selalu di atas — berisi lagu Offline & Online favorit)
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .clickable(onClick = onOpenFavorites),
            color = AccentRed.copy(alpha = 0.16f),
            border = BorderStroke(1.dp, AccentRed.copy(alpha = 0.5f))
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Icons.Default.Favorite, contentDescription = null, tint = AccentRed, modifier = Modifier.size(28.dp))
                Spacer(modifier = Modifier.width(14.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Lagu Favorit",
                        color = TextPrimary,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "$favoriteCount lagu (Offline & Online)",
                        color = TextSecondary,
                        fontSize = 12.sp
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        // Tombol Buat Playlist Baru
        Button(
            onClick = { showCreateDialog = true },
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(12.dp),
            colors = ButtonDefaults.buttonColors(containerColor = PurplePrimary)
        ) {
            Icon(Icons.Default.Add, contentDescription = null)
            Spacer(modifier = Modifier.width(8.dp))
            Text("Buat Playlist Baru", fontWeight = FontWeight.SemiBold)
        }

        Spacer(modifier = Modifier.height(14.dp))

        if (playlists.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(Icons.Default.QueueMusic, contentDescription = null, tint = TextSecondary, modifier = Modifier.size(58.dp))
                    Spacer(modifier = Modifier.height(10.dp))
                    Text("Belum ada playlist buatanmu", color = TextSecondary, fontSize = 15.sp)
                    Spacer(modifier = Modifier.height(6.dp))
                    Text("Buat playlist atau tap ikon '+' pada lagu manapun", color = TextSecondary, fontSize = 12.sp)
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = PaddingValues(bottom = 90.dp)
            ) {
                items(playlists) { playlist ->
                    val count = playlistSongCounts[playlist.id] ?: 0
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .clickable { onOpenPlaylist(playlist.id) },
                        color = DarkSurfaceVariant
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Default.QueueMusic, contentDescription = null, tint = PurplePrimary)
                            Spacer(modifier = Modifier.width(14.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = playlist.name,
                                    color = TextPrimary,
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.Medium
                                )
                                Text(
                                    text = "$count lagu",
                                    color = TextSecondary,
                                    fontSize = 12.sp
                                )
                            }
                            IconButton(onClick = { onDeletePlaylist(playlist.id) }) {
                                Icon(
                                    imageVector = Icons.Default.DeleteOutline,
                                    contentDescription = "Hapus Playlist",
                                    tint = TextSecondary
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (showCreateDialog) {
        AlertDialog(
            onDismissRequest = { showCreateDialog = false },
            containerColor = DarkSurface,
            title = { Text("Playlist Baru", color = TextPrimary) },
            text = {
                OutlinedTextField(
                    value = newPlaylistName,
                    onValueChange = { newPlaylistName = it },
                    placeholder = { Text("Nama playlist...", color = TextSecondary) },
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = PurplePrimary,
                        focusedTextColor = TextPrimary,
                        unfocusedTextColor = TextPrimary
                    )
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    onCreatePlaylist(newPlaylistName)
                    newPlaylistName = ""
                    showCreateDialog = false
                }) {
                    Text("Buat", color = PurplePrimary)
                }
            },
            dismissButton = {
                TextButton(onClick = { showCreateDialog = false }) {
                    Text("Batal", color = TextSecondary)
                }
            }
        )
    }
}
