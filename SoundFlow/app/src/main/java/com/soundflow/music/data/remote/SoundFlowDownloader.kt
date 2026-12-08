package com.soundflow.music.data.remote

import okhttp3.OkHttpClient
import okhttp3.RequestBody.Companion.toRequestBody
import org.schabi.newpipe.extractor.downloader.Downloader
import org.schabi.newpipe.extractor.downloader.Request
import org.schabi.newpipe.extractor.downloader.Response
import org.schabi.newpipe.extractor.exceptions.ReCaptchaException
import java.util.concurrent.TimeUnit

/**
 * Implementasi Downloader berbasis OkHttp untuk NewPipeExtractor,
 * sehingga ekstraksi audio YouTube berjalan langsung dari HP pengguna.
 */
class SoundFlowDownloader : Downloader() {

    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    override fun execute(request: Request): Response {
        val httpMethod = request.httpMethod()
        val url = request.url()
        val headers = request.headers()
        val dataToSend = request.dataToSend()

        val requestBody = when {
            dataToSend != null -> dataToSend.toRequestBody(null)
            httpMethod.equals("POST", ignoreCase = true) ||
                httpMethod.equals("PUT", ignoreCase = true) -> ByteArray(0).toRequestBody(null)
            else -> null
        }

        val okBuilder = okhttp3.Request.Builder()
            .method(httpMethod, requestBody)
            .url(url)

        var hasUserAgent = false
        for ((headerName, headerValues) in headers) {
            if (headerName.equals("User-Agent", ignoreCase = true)) {
                hasUserAgent = true
            }
            if (headerValues.size > 1) {
                okBuilder.removeHeader(headerName)
                for (value in headerValues) {
                    okBuilder.addHeader(headerName, value)
                }
            } else if (headerValues.size == 1) {
                okBuilder.header(headerName, headerValues[0])
            }
        }

        if (!hasUserAgent) {
            okBuilder.header(
                "User-Agent",
                "Mozilla/5.0 (Windows NT 10.0; Win64; x64; rv:128.0) Gecko/20100101 Firefox/128.0"
            )
        }

        client.newCall(okBuilder.build()).execute().use { response ->
            if (response.code == 429) {
                throw ReCaptchaException("reCaptcha Challenge requested", url)
            }

            val responseBodyString = response.body?.string() ?: ""
            return Response(
                response.code,
                response.message,
                response.headers.toMultimap(),
                responseBodyString,
                response.request.url.toString()
            )
        }
    }
}
