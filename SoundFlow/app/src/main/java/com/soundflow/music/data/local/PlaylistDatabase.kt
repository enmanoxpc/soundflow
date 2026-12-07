package com.soundflow.music.data.local

import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.RoomDatabase
import com.soundflow.music.data.model.Song

@Entity(tableName = "playlists")
data class PlaylistEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "playlist_songs", primaryKeys = ["playlistId", "songId"])
data class PlaylistSongCrossRef(
    val playlistId: Long,
    val songId: String,
    val title: String,
    val artist: String,
    val mediaUri: String,
    val artworkUri: String?,
    val durationMs: Long,
    val isLocal: Boolean,
    val youtubeVideoId: String? = null,
    val addedAt: Long = System.currentTimeMillis()
) {
    fun toSong(): Song = Song(
        id = songId,
        title = title,
        artist = artist,
        album = if (isLocal) "Offline" else "YouTube Music",
        durationMs = durationMs,
        mediaUri = mediaUri,
        artworkUri = artworkUri,
        isLocal = isLocal,
        isDownloaded = isLocal,
        youtubeVideoId = youtubeVideoId
    )
}

@Entity(tableName = "favorite_songs")
data class FavoriteSongEntity(
    @PrimaryKey val songId: String,
    val title: String,
    val artist: String,
    val mediaUri: String,
    val artworkUri: String?,
    val durationMs: Long,
    val isLocal: Boolean,
    val youtubeVideoId: String? = null,
    val addedAt: Long = System.currentTimeMillis()
) {
    fun toSong(): Song = Song(
        id = songId,
        title = title,
        artist = artist,
        album = if (isLocal) "Offline" else "YouTube Music",
        durationMs = durationMs,
        mediaUri = mediaUri,
        artworkUri = artworkUri,
        isLocal = isLocal,
        isDownloaded = isLocal,
        youtubeVideoId = youtubeVideoId
    )
}

@Entity(tableName = "custom_metadata")
data class CustomMetadataEntity(
    @PrimaryKey val songId: String,
    val title: String,
    val artist: String,
    val album: String
)

@Dao
interface CustomMetadataDao {
    @Query("SELECT * FROM custom_metadata")
    suspend fun getAllMetadata(): List<CustomMetadataEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertMetadata(metadata: CustomMetadataEntity)

    @Query("DELETE FROM custom_metadata WHERE songId = :songId")
    suspend fun deleteMetadata(songId: String)
}

@Dao
interface PlaylistDao {
    @Query("SELECT * FROM playlists ORDER BY createdAt DESC")
    suspend fun getAllPlaylists(): List<PlaylistEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun createPlaylist(playlist: PlaylistEntity): Long

    @Query("DELETE FROM playlists WHERE id = :playlistId")
    suspend fun deletePlaylist(playlistId: Long)

    @Query("DELETE FROM playlist_songs WHERE playlistId = :playlistId")
    suspend fun deleteAllSongsForPlaylist(playlistId: Long)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun addSongToPlaylist(crossRef: PlaylistSongCrossRef)

    @Query("DELETE FROM playlist_songs WHERE playlistId = :playlistId AND songId = :songId")
    suspend fun removeSongFromPlaylist(playlistId: Long, songId: String)

    @Query("SELECT * FROM playlist_songs WHERE playlistId = :playlistId ORDER BY addedAt DESC")
    suspend fun getSongsForPlaylist(playlistId: Long): List<PlaylistSongCrossRef>

    @Query("SELECT COUNT(*) FROM playlist_songs WHERE playlistId = :playlistId")
    suspend fun getSongCountForPlaylist(playlistId: Long): Int

    @Query("UPDATE playlist_songs SET isLocal = 1, mediaUri = :localUri WHERE songId = :songId")
    suspend fun markSongAsOfflineInPlaylists(songId: String, localUri: String)

    @Query("UPDATE playlist_songs SET title = :title, artist = :artist WHERE songId = :songId")
    suspend fun updateSongMetadataInPlaylists(songId: String, title: String, artist: String)
}

@Dao
interface FavoriteDao {
    @Query("SELECT * FROM favorite_songs ORDER BY addedAt DESC")
    suspend fun getAllFavorites(): List<FavoriteSongEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun addFavorite(song: FavoriteSongEntity)

    @Query("DELETE FROM favorite_songs WHERE songId = :songId")
    suspend fun removeFavorite(songId: String)

    @Query("UPDATE favorite_songs SET isLocal = 1, mediaUri = :localUri WHERE songId = :songId")
    suspend fun markFavoriteAsOffline(songId: String, localUri: String)

    @Query("UPDATE favorite_songs SET title = :title, artist = :artist WHERE songId = :songId")
    suspend fun updateFavoriteMetadata(songId: String, title: String, artist: String)
}

@Database(
    entities = [
        PlaylistEntity::class,
        PlaylistSongCrossRef::class,
        FavoriteSongEntity::class,
        CustomMetadataEntity::class
    ],
    version = 3,
    exportSchema = false
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun playlistDao(): PlaylistDao
    abstract fun favoriteDao(): FavoriteDao
    abstract fun customMetadataDao(): CustomMetadataDao
}
