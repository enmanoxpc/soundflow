package com.soundflow.music.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Casino
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.PlaylistAdd
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.soundflow.music.data.model.Song
import com.soundflow.music.ui.CheckStatus
import com.soundflow.music.ui.StreamItemStatus
import com.soundflow.music.ui.components.SourceStatusBadge
import com.soundflow.music.ui.theme.AccentGreen
import com.soundflow.music.ui.theme.AccentRed
import com.soundflow.music.ui.theme.DarkSurfaceVariant
import com.soundflow.music.ui.theme.PurpleAccent
import com.soundflow.music.ui.theme.PurplePrimary
import com.soundflow.music.ui.theme.TextPrimary
import com.soundflow.music.ui.theme.TextSecondary

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StreamScreen(
    searchResults: List<Song>,
    recommendedSongs: List<Song>,
    favoriteIds: Set<String>,
    isSearching: Boolean,
    downloadStatus: Map<String, String>,
    streamStatus: Map<String, StreamItemStatus>,
    screeningProgress: Pair<Int, Int>?,
    onlyPlayableFilter: Boolean,
    onToggleOnlyPlayable: () -> Unit,
    onSearch: (String) -> Unit,
    onCheckStream: (Song) -> Unit,
    onPlayStream: (List<Song>, Song) -> Unit,
    onPlayRandomOnce: (List<Song>) -> Unit,
    onPlayShuffleAll: (List<Song>) -> Unit,
    onToggleFavorite: (Song) -> Unit,
    onAddToPlaylist: (Song) -> Unit,
    onDownload: (Song) -> Unit
) {
    var query by remember { mutableStateOf("") }
    val keyboardController = LocalSoftwareKeyboardController.current

    val rawList = if (searchResults.isNotEmpty()) searchResults else recommendedSongs
    val listTitle = if (searchResults.isNotEmpty()) "Hasil Pencarian" else "🔥 Rekomendasi Lagu Populer"

    val playableCount = rawList.count { streamStatus[it.id]?.checkStatus == CheckStatus.PLAYABLE }
    val displayList = remember(rawList, streamStatus, onlyPlayableFilter) {
        if (!onlyPlayableFilter) rawList
        else rawList.filter { streamStatus[it.id]?.checkStatus == CheckStatus.PLAYABLE }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp)
    ) {
        Spacer(modifier = Modifier.height(12.dp))

        // Search Bar YouTube
        OutlinedTextField(
            value = query,
            onValueChange = {
                query = it
                if (it.isBlank()) {
                    onSearch("")
                }
            },
            modifier = Modifier.fillMaxWidth(),
            placeholder = { Text("Cari lagu apa saja di YouTube...", color = TextSecondary) },
            trailingIcon = {
                IconButton(onClick = {
                    keyboardController?.hide()
                    onSearch(query)
                }) {
                    Icon(Icons.Default.Search, contentDescription = "Cari", tint = PurplePrimary)
                }
            },
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = {
                keyboardController?.hide()
                onSearch(query)
            }),
            singleLine = true,
            shape = RoundedCornerShape(12.dp),
            colors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = PurplePrimary,
                unfocusedBorderColor = DarkSurfaceVariant,
                focusedTextColor = TextPrimary,
                unfocusedTextColor = TextPrimary
            )
        )

        Spacer(modifier = Modifier.height(10.dp))

        // Header judul + Chip Filter "Hanya Bisa Diputar"
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = listTitle,
                color = TextPrimary,
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold
            )

            FilterChip(
                selected = onlyPlayableFilter,
                onClick = onToggleOnlyPlayable,
                label = {
                    Text(
                        text = if (onlyPlayableFilter) "Siap ($playableCount) ✓" else "Filter Siap ($playableCount)",
                        fontSize = 11.sp
                    )
                },
                colors = FilterChipDefaults.filterChipColors(
                    selectedContainerColor = AccentGreen.copy(alpha = 0.25f),
                    selectedLabelColor = AccentGreen,
                    labelColor = TextSecondary
                )
            )
        }

        // Bar status Auto-Screening otomatis
        if (screeningProgress != null) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                CircularProgressIndicator(
                    modifier = Modifier.size(13.dp),
                    strokeWidth = 2.dp,
                    color = PurpleAccent
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "Auto-screening lagu yang bisa diputar... (${screeningProgress.first}/${screeningProgress.second})",
                    color = PurpleAccent,
                    fontSize = 11.sp
                )
            }
        }

        if (displayList.isNotEmpty()) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = { onPlayRandomOnce(displayList) },
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, PurplePrimary),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Casino,
                        contentDescription = null,
                        tint = PurplePrimary,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Acak Sekali", color = TextPrimary, fontSize = 12.sp)
                }

                Button(
                    onClick = { onPlayShuffleAll(displayList) },
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = PurplePrimary),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Shuffle,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Shuffle Acak", color = Color.White, fontSize = 12.sp)
                }
            }
            Spacer(modifier = Modifier.height(8.dp))
        }

        if (isSearching) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = PurplePrimary)
            }
        } else if (displayList.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = if (onlyPlayableFilter) "Belum ada lagu yang lolos screening" else "Belum ada lagu",
                        color = TextSecondary,
                        fontSize = 14.sp
                    )
                    if (onlyPlayableFilter) {
                        Spacer(modifier = Modifier.height(8.dp))
                        TextButton(onClick = onToggleOnlyPlayable) {
                            Text("Tampilkan Semua", color = PurplePrimary)
                        }
                    }
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = PaddingValues(bottom = 90.dp)
            ) {
                items(displayList) { song ->
                    val dlStatus = downloadStatus[song.id]
                    val itemStatus = streamStatus[song.id] ?: StreamItemStatus()
                    val isFav = favoriteIds.contains(song.id)

                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .clickable { onPlayStream(displayList, song) },
                        color = DarkSurfaceVariant
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(10.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                AsyncImage(
                                    model = song.artworkUri,
                                    contentDescription = null,
                                    modifier = Modifier
                                        .size(50.dp)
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
                                    Text(
                                        text = "${song.artist} • ${song.durationFormatted}",
                                        color = TextSecondary,
                                        fontSize = 11.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Spacer(modifier = Modifier.height(3.dp))
                                    // Baris status: Badge Online + Hasil Auto-Screening
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        SourceStatusBadge(isLocal = false)

                                        if (dlStatus != null) {
                                            Text(
                                                text = dlStatus,
                                                color = AccentGreen,
                                                fontSize = 10.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        } else {
                                            ScreeningStatusBadge(
                                                status = itemStatus,
                                                onRetry = { onCheckStream(song) }
                                            )
                                        }
                                    }
                                }
                            }

                            Spacer(modifier = Modifier.height(6.dp))

                            // Baris tombol aksi jelas: Favorit, Tambah Playlist, Cek Ulang, Download
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.End,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                IconButton(
                                    onClick = { onToggleFavorite(song) },
                                    modifier = Modifier.size(34.dp)
                                ) {
                                    Icon(
                                        imageVector = if (isFav) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                                        contentDescription = "Favorit",
                                        tint = if (isFav) AccentRed else TextSecondary,
                                        modifier = Modifier.size(19.dp)
                                    )
                                }

                                IconButton(
                                    onClick = { onAddToPlaylist(song) },
                                    modifier = Modifier.size(34.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.PlaylistAdd,
                                        contentDescription = "Tambah ke Playlist",
                                        tint = PurplePrimary,
                                        modifier = Modifier.size(21.dp)
                                    )
                                }

                                IconButton(
                                    onClick = { onCheckStream(song) },
                                    enabled = itemStatus.checkStatus != CheckStatus.CHECKING,
                                    modifier = Modifier.size(34.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Refresh,
                                        contentDescription = "Cek Ulang Stream",
                                        tint = TextSecondary,
                                        modifier = Modifier.size(19.dp)
                                    )
                                }

                                IconButton(
                                    onClick = { onDownload(song) },
                                    modifier = Modifier.size(34.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Download,
                                        contentDescription = "Download jadi Offline",
                                        tint = AccentGreen,
                                        modifier = Modifier.size(20.dp)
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

@Composable
private fun ScreeningStatusBadge(
    status: StreamItemStatus,
    onRetry: () -> Unit
) {
    when (status.checkStatus) {
        CheckStatus.CHECKING -> {
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .background(PurplePrimary.copy(alpha = 0.16f))
                    .padding(horizontal = 6.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                CircularProgressIndicator(
                    modifier = Modifier.size(10.dp),
                    strokeWidth = 1.5.dp,
                    color = PurpleAccent
                )
                Spacer(modifier = Modifier.width(4.dp))
                Text(
                    text = status.message ?: "Mengecek...",
                    color = PurpleAccent,
                    fontSize = 10.sp
                )
            }
        }
        CheckStatus.PLAYABLE -> {
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .background(AccentGreen.copy(alpha = 0.16f))
                    .padding(horizontal = 6.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Default.CheckCircle,
                    contentDescription = null,
                    tint = AccentGreen,
                    modifier = Modifier.size(11.dp)
                )
                Spacer(modifier = Modifier.width(3.dp))
                Text(
                    text = status.message ?: "Bisa diputar ✓",
                    color = AccentGreen,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }
        CheckStatus.UNAVAILABLE -> {
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .background(AccentRed.copy(alpha = 0.16f))
                    .clickable(onClick = onRetry)
                    .padding(horizontal = 6.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Default.ErrorOutline,
                    contentDescription = null,
                    tint = AccentRed,
                    modifier = Modifier.size(11.dp)
                )
                Spacer(modifier = Modifier.width(3.dp))
                Text(
                    text = "Tidak bisa diputar (tap cek)",
                    color = AccentRed,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }
        CheckStatus.IDLE -> {
            Text(
                text = "Menunggu screening...",
                color = TextSecondary,
                fontSize = 10.sp
            )
        }
    }
}
