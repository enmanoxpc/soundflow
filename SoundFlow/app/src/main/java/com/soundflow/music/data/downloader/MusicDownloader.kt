package com.soundflow.music.data.downloader

import android.content.ContentValues
import android.content.Context
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import com.soundflow.music.data.model.Song
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.TimeUnit

/**
 * Downloader lagu dari mode stream ke file audio offline di HP.
 * Mendukung Scoped Storage Android 10–14 (via MediaStore) maupun Android 7–9,
 * tersimpan di folder Music/SoundFlow/ dan langsung muncul di tab Lagu HP.
 */
class MusicDownloader(private val context: Context) {

    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .build()

    suspend fun downloadSong(
        song: Song,
        streamUrl: String,
        onProgress: (Int) -> Unit = {},
        onCompleted: (String) -> Unit = {},
        onError: (String) -> Unit = {}
    ) = withContext(Dispatchers.IO) {
        try {
            val safeTitle = song.title.replace(Regex("[\\\\/:*?\"<>|]"), "_").trim().take(60)
            val safeArtist = song.artist.replace(Regex("[\\\\/:*?\"<>|]"), "_").trim().take(40)
            val displayName = "$safeArtist - $safeTitle.m4a"

            val request = Request.Builder()
                .url(streamUrl)
                .header(
                    "User-Agent",
                    "Mozilla/5.0 (Windows NT 10.0; Win64; x64; rv:128.0) Gecko/20100101 Firefox/128.0"
                )
                .build()

            httpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    onError("HTTP ${response.code}")
                    return@withContext
                }

                val body = response.body ?: run {
                    onError("Respon kosong")
                    return@withContext
                }

                val totalBytes = body.contentLength()
                val inputStream = body.byteStream()

                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    // Android 10–14: Simpan aman via MediaStore ke Music/SoundFlow/
                    val resolver = context.contentResolver
                    val contentValues = ContentValues().apply {
                        put(MediaStore.Audio.Media.DISPLAY_NAME, displayName)
                        put(MediaStore.Audio.Media.TITLE, song.title)
                        put(MediaStore.Audio.Media.ARTIST, song.artist)
                        put(MediaStore.Audio.Media.ALBUM, "SoundFlow")
                        put(MediaStore.Audio.Media.MIME_TYPE, "audio/mp4")
                        put(MediaStore.Audio.Media.IS_MUSIC, 1)
                        put(MediaStore.Audio.Media.RELATIVE_PATH, "${Environment.DIRECTORY_MUSIC}/SoundFlow")
                        put(MediaStore.Audio.Media.IS_PENDING, 1)
                    }

                    val audioUri = resolver.insert(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, contentValues)
                        ?: run {
                            onError("Gagal membuat file di Music/SoundFlow")
                            return@withContext
                        }

                    try {
                        resolver.openOutputStream(audioUri)?.use { outputStream ->
                            val buffer = ByteArray(8 * 1024)
                            var bytesRead: Int
                            var downloadedBytes = 0L

                            while (inputStream.read(buffer).also { bytesRead = it } != -1) {
                                outputStream.write(buffer, 0, bytesRead)
                                downloadedBytes += bytesRead
                                if (totalBytes > 0) {
                                    val progress = ((downloadedBytes * 100) / totalBytes).toInt()
                                    onProgress(progress)
                                }
                            }
                            outputStream.flush()
                        }

                        contentValues.clear()
                        contentValues.put(MediaStore.Audio.Media.IS_PENDING, 0)
                        resolver.update(audioUri, contentValues, null, null)

                        onCompleted(audioUri.toString())
                    } catch (e: Exception) {
                        resolver.delete(audioUri, null, null)
                        throw e
                    }
                } else {
                    // Android 7–9
                    val musicDir = File(
                        Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MUSIC),
                        "SoundFlow"
                    )
                    if (!musicDir.exists()) {
                        musicDir.mkdirs()
                    }
                    val targetFile = File(musicDir, displayName)
                    FileOutputStream(targetFile).use { outputStream ->
                        val buffer = ByteArray(8 * 1024)
                        var bytesRead: Int
                        var downloadedBytes = 0L

                        while (inputStream.read(buffer).also { bytesRead = it } != -1) {
                            outputStream.write(buffer, 0, bytesRead)
                            downloadedBytes += bytesRead
                            if (totalBytes > 0) {
                                val progress = ((downloadedBytes * 100) / totalBytes).toInt()
                                onProgress(progress)
                            }
                        }
                        outputStream.flush()
                    }

                    MediaScannerConnection.scanFile(
                        context,
                        arrayOf(targetFile.absolutePath),
                        arrayOf("audio/mp4")
                    ) { _, _ -> }

                    onCompleted(Uri.fromFile(targetFile).toString())
                }
            }
        } catch (e: Exception) {
            onError(e.localizedMessage ?: "Gagal mengunduh")
        }
    }
}
