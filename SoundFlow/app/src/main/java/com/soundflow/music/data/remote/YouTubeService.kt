package com.soundflow.music.data.remote

import com.soundflow.music.data.model.Song
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import org.schabi.newpipe.extractor.NewPipe
import org.schabi.newpipe.extractor.stream.StreamInfo
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

data class StreamCheckResult(
    val isPlayable: Boolean,
    val streamUrl: String? = null,
    val message: String
)

/**
 * Service pencarian lagu & ekstraksi URL audio YouTube:
 * - Pencarian via YouTube InnerTube API resmi (cepat & tanpa iklan)
 * - Ekstraksi stream audio UTAMA via NewPipeExtractor v0.27.1 langsung dari HP
 *   (tidak bergantung server publik yang sering mati/diblokir!)
 * - Fallback cadangan via Invidious/Piped jika dibutuhkan.
 */
class YouTubeService {

    private val searchClient = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(12, TimeUnit.SECONDS)
        .build()

    private val screenClient = OkHttpClient.Builder()
        .connectTimeout(5, TimeUnit.SECONDS)
        .readTimeout(6, TimeUnit.SECONDS)
        .build()

    private val invidiousResolvers = listOf(
        "https://yt.chocolatemoo53.com",
        "https://invidious.nerdvpn.de",
        "https://inv.nadeko.net"
    )

    private val pipedResolvers = listOf(
        "https://pipedapi.kavin.rocks",
        "https://pipedapi.tokhmi.xyz"
    )

    // Cache sementara URL stream yang sudah lolos ekstraksi (25 menit)
    private val resolvedUrlCache = ConcurrentHashMap<String, Pair<String, Long>>()
    private val cacheTtlMs = 25 * 60 * 1000L

    private val deadResolvers = ConcurrentHashMap<String, Long>()
    private val deadCooldownMs = 2 * 60 * 1000L

    private fun ensureNewPipeInitialized() {
        try {
            if (NewPipe.getDownloader() == null) {
                NewPipe.init(SoundFlowDownloader())
            }
        } catch (_: Exception) {
            try {
                NewPipe.init(SoundFlowDownloader())
            } catch (_: Exception) {
            }
        }
    }

    /**
     * Pencarian YouTube resmi via InnerTube API
     */
    suspend fun searchSongs(query: String): List<Song> = withContext(Dispatchers.IO) {
        val songs = mutableListOf<Song>()
        try {
            val jsonBody = JSONObject().apply {
                put("context", JSONObject().apply {
                    put("client", JSONObject().apply {
                        put("clientName", "WEB")
                        put("clientVersion", "2.20230526.01.00")
                        put("hl", "id")
                        put("gl", "ID")
                    })
                })
                put("query", query)
            }

            val requestBody = jsonBody.toString().toRequestBody("application/json".toMediaType())
            val request = Request.Builder()
                .url("https://www.youtube.com/youtubei/v1/search")
                .post(requestBody)
                .header("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64)")
                .build()

            searchClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return@use

                val responseStr = response.body?.string() ?: return@use
                val rootJson = JSONObject(responseStr)

                val contents = rootJson.optJSONObject("contents")
                    ?.optJSONObject("twoColumnSearchResultsRenderer")
                    ?.optJSONObject("primaryContents")
                    ?.optJSONObject("sectionListRenderer")
                    ?.optJSONArray("contents") ?: return@use

                for (i in 0 until contents.length()) {
                    val section = contents.optJSONObject(i) ?: continue
                    val itemSection = section.optJSONObject("itemSectionRenderer") ?: continue
                    val items = itemSection.optJSONArray("contents") ?: continue

                    for (j in 0 until items.length()) {
                        val item = items.optJSONObject(j) ?: continue
                        val video = item.optJSONObject("videoRenderer") ?: continue

                        val videoId = video.optString("videoId")
                        if (videoId.isEmpty()) continue

                        val titleRuns = video.optJSONObject("title")?.optJSONArray("runs")
                        val title = titleRuns?.optJSONObject(0)?.optString("text") ?: "Unknown Title"

                        val channelRuns = video.optJSONObject("ownerText")?.optJSONArray("runs")
                            ?: video.optJSONObject("shortBylineText")?.optJSONArray("runs")
                        val channel = channelRuns?.optJSONObject(0)?.optString("text") ?: "YouTube Music"

                        val thumbs = video.optJSONObject("thumbnail")?.optJSONArray("thumbnails")
                        val thumbUrl = thumbs?.optJSONObject(thumbs.length() - 1)?.optString("url")

                        val durationText = video.optJSONObject("lengthText")?.optString("simpleText") ?: ""

                        songs.add(
                            Song(
                                id = "yt_$videoId",
                                title = title,
                                artist = channel,
                                album = "YouTube Music",
                                durationMs = parseDuration(durationText),
                                mediaUri = "",
                                artworkUri = thumbUrl,
                                isLocal = false,
                                isDownloaded = false,
                                youtubeVideoId = videoId
                            )
                        )
                    }
                }
            }
        } catch (e: Exception) {
            e.printStackTrace()
        }
        songs
    }

    /**
     * Dapatkan daftar rekomendasi lagu hits terkini
     */
    suspend fun getTrendingMusic(): List<Song> {
        return searchSongs("Lagu Populer Indonesia Terkini")
    }

    /**
     * Cek & screening apakah stream audio bisa diputar TANPA mengunduh lagunya.
     */
    suspend fun checkStreamPlayable(videoId: String, forceRefresh: Boolean = false): StreamCheckResult =
        withContext(Dispatchers.IO) {
            if (forceRefresh) {
                deadResolvers.clear()
            }
            val streamUrl = resolveAudioStreamUrl(videoId, forceRefresh = forceRefresh)
                ?: return@withContext StreamCheckResult(
                    isPlayable = false,
                    streamUrl = null,
                    message = "Tidak bisa diputar"
                )

            try {
                val testRequest = Request.Builder()
                    .url(streamUrl)
                    .header(
                        "User-Agent",
                        "Mozilla/5.0 (Windows NT 10.0; Win64; x64; rv:128.0) Gecko/20100101 Firefox/128.0"
                    )
                    .header("Range", "bytes=0-1023")
                    .get()
                    .build()

                screenClient.newCall(testRequest).execute().use { response ->
                    if (response.isSuccessful) {
                        resolvedUrlCache[videoId] = Pair(streamUrl, System.currentTimeMillis())
                        StreamCheckResult(
                            isPlayable = true,
                            streamUrl = streamUrl,
                            message = "Bisa diputar ✓"
                        )
                    } else {
                        resolvedUrlCache.remove(videoId)
                        StreamCheckResult(
                            isPlayable = false,
                            streamUrl = null,
                            message = "Tidak bisa diputar (${response.code})"
                        )
                    }
                }
            } catch (e: Exception) {
                resolvedUrlCache.remove(videoId)
                StreamCheckResult(
                    isPlayable = false,
                    streamUrl = null,
                    message = "Tidak bisa diputar"
                )
            }
        }

    /**
     * Dapatkan URL streaming audio langsung (M4A/Opus):
     * 1. Prioritas utama: NewPipeExtractor langsung dari HP (tanpa server perantara!)
     * 2. Fallback: Invidious / Piped
     */
    suspend fun resolveAudioStreamUrl(
        videoId: String,
        forceRefresh: Boolean = false
    ): String? = withContext(Dispatchers.IO) {
        if (!forceRefresh) {
            val cached = resolvedUrlCache[videoId]
            if (cached != null && (System.currentTimeMillis() - cached.second) < cacheTtlMs) {
                return@withContext cached.first
            }
        }

        // 1. EKSTRAKSI LANGSUNG DARI HP VIA NEWPIPE EXTRACTOR
        val directUrl = resolveViaNewPipe(videoId)
        if (directUrl != null) {
            resolvedUrlCache[videoId] = Pair(directUrl, System.currentTimeMillis())
            return@withContext directUrl
        }

        // 2. FALLBACK CADANGAN: Invidious
        for (baseUrl in invidiousResolvers) {
            if (isTemporarilyDead(baseUrl)) continue
            val resolved = resolveFromInvidious(baseUrl, videoId)
            if (resolved != null) {
                deadResolvers.remove(baseUrl)
                resolvedUrlCache[videoId] = Pair(resolved, System.currentTimeMillis())
                return@withContext resolved
            } else {
                deadResolvers[baseUrl] = System.currentTimeMillis()
            }
        }

        // 3. FALLBACK CADANGAN: Piped
        for (baseUrl in pipedResolvers) {
            if (isTemporarilyDead(baseUrl)) continue
            val resolved = resolveFromPiped(baseUrl, videoId)
            if (resolved != null) {
                deadResolvers.remove(baseUrl)
                resolvedUrlCache[videoId] = Pair(resolved, System.currentTimeMillis())
                return@withContext resolved
            } else {
                deadResolvers[baseUrl] = System.currentTimeMillis()
            }
        }

        null
    }

    private fun resolveViaNewPipe(videoId: String): String? {
        return try {
            ensureNewPipeInitialized()
            val watchUrl = "https://www.youtube.com/watch?v=$videoId"
            val streamInfo = StreamInfo.getInfo(watchUrl)
            val audioStreams = streamInfo.audioStreams
                .filter { it.isUrl && !it.content.isNullOrBlank() }

            if (audioStreams.isEmpty()) return null

            // Utamakan format M4A/MP4A agar mulus di ExoPlayer & saat didownload ke .m4a
            val bestM4a = audioStreams
                .filter {
                    val codec = it.codec?.lowercase() ?: ""
                    val mime = it.format?.mimeType?.lowercase() ?: ""
                    codec.contains("mp4a") || mime.contains("mp4") || mime.contains("m4a")
                }
                .maxByOrNull { it.averageBitrate }

            val chosen = bestM4a ?: audioStreams.maxByOrNull { it.averageBitrate }
            chosen?.content
        } catch (e: Exception) {
            e.printStackTrace()
            null
        }
    }

    private fun isTemporarilyDead(baseUrl: String): Boolean {
        val failedAt = deadResolvers[baseUrl] ?: return false
        return (System.currentTimeMillis() - failedAt) < deadCooldownMs
    }

    private fun resolveFromInvidious(baseUrl: String, videoId: String): String? {
        return try {
            val request = Request.Builder()
                .url("$baseUrl/api/v1/videos/$videoId")
                .header("User-Agent", "SoundFlow-Android/1.0")
                .build()

            screenClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return null

                val responseStr = response.body?.string() ?: return null
                val json = JSONObject(responseStr)
                val formats = json.optJSONArray("adaptiveFormats") ?: return null

                var bestUrl: String? = null
                var bestBitrate = 0

                for (i in 0 until formats.length()) {
                    val format = formats.optJSONObject(i) ?: continue
                    val type = format.optString("type")
                    val streamUrl = format.optString("url")
                    val bitrate = format.optInt("bitrate", 0)

                    if (type.startsWith("audio/") && streamUrl.isNotEmpty() && bitrate > bestBitrate) {
                        bestBitrate = bitrate
                        bestUrl = streamUrl
                    }
                }
                bestUrl
            }
        } catch (e: Exception) {
            null
        }
    }

    private fun resolveFromPiped(baseUrl: String, videoId: String): String? {
        return try {
            val request = Request.Builder()
                .url("$baseUrl/streams/$videoId")
                .header("User-Agent", "SoundFlow-Android/1.0")
                .build()

            screenClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return null

                val responseStr = response.body?.string() ?: return null
                val json = JSONObject(responseStr)
                val audioStreams = json.optJSONArray("audioStreams") ?: return null

                var bestUrl: String? = null
                var bestBitrate = 0

                for (i in 0 until audioStreams.length()) {
                    val streamObj = audioStreams.optJSONObject(i) ?: continue
                    val streamUrl = streamObj.optString("url")
                    val bitrate = streamObj.optInt("bitrate", 0)

                    if (streamUrl.isNotEmpty() && bitrate > bestBitrate) {
                        bestBitrate = bitrate
                        bestUrl = streamUrl
                    }
                }
                bestUrl
            }
        } catch (e: Exception) {
            null
        }
    }

    private fun parseDuration(text: String): Long {
        if (text.isBlank()) return 180_000L
        val parts = text.split(":")
        var totalSec = 0L
        for (p in parts) {
            totalSec = totalSec * 60 + (p.toLongOrNull() ?: 0L)
        }
        return totalSec * 1000L
    }
}
