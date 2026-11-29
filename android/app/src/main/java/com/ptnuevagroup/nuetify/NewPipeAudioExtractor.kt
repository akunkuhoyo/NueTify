package com.ptnuevagroup.nuetify

import okhttp3.OkHttpClient
import okhttp3.RequestBody.Companion.toRequestBody
import org.schabi.newpipe.extractor.NewPipe
import org.schabi.newpipe.extractor.ServiceList
import org.schabi.newpipe.extractor.downloader.Downloader
import org.schabi.newpipe.extractor.downloader.Request
import org.schabi.newpipe.extractor.downloader.Response
import org.schabi.newpipe.extractor.stream.AudioStream
import org.schabi.newpipe.extractor.stream.StreamInfo
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.TimeUnit

object NewPipeAudioExtractor {

    private const val BROWSER_UA =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64; rv:128.0) Gecko/20100101 Firefox/128.0"

    private val okHttpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(20, TimeUnit.SECONDS)
            .readTimeout(45, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .build()
    }

    @Volatile
    private var initialized = false

    private class OkHttpNewPipeDownloader : Downloader() {
        override fun execute(request: Request): Response {
            val method = request.httpMethod()
            val url = request.url()
            val headers = request.headers()
            val data = request.dataToSend()

            val body = when {
                data != null -> data.toRequestBody(null)
                method == "POST" || method == "PUT" -> ByteArray(0).toRequestBody(null)
                else -> null
            }

            val reqBuilder = okhttp3.Request.Builder()
                .method(method, body)
                .url(url)
                .header("User-Agent", BROWSER_UA)

            for ((k, values) in headers) {
                reqBuilder.removeHeader(k)
                for (v in values) {
                    reqBuilder.addHeader(k, v)
                }
            }

            okHttpClient.newCall(reqBuilder.build()).execute().use { resp ->
                val respBody = resp.body?.string() ?: ""
                val latestUrl = resp.request.url.toString()
                return Response(
                    resp.code,
                    resp.message,
                    resp.headers.toMultimap(),
                    respBody,
                    latestUrl
                )
            }
        }
    }

    @Synchronized
    private fun ensureInit() {
        if (!initialized) {
            NewPipe.init(OkHttpNewPipeDownloader())
            initialized = true
        }
    }

    data class DownloadResult(
        val file: File,
        val ext: String,
        val mimeType: String
    )

    fun downloadAudio(
        videoId: String,
        outputDir: File,
        safeId: String,
        durationSec: Int,
        onProgress: (Int, String) -> Unit
    ): DownloadResult {
        ensureInit()
        onProgress(5, "Mengekstrak stream audio...")

        val watchUrl = "https://" + "www.youtube.com/watch?v=$videoId"
        val streamInfo = StreamInfo.getInfo(ServiceList.YouTube, watchUrl)

        val candidates = mutableListOf<Triple<String, String, String>>()

        // 1. Pure audio streams (prefer M4A/MP4, then WEBM/Opus, highest bitrate)
        val audioStreams: List<AudioStream> = streamInfo.audioStreams
            .filter { !it.content.isNullOrBlank() && it.isUrl }
            .sortedWith(
                compareByDescending<AudioStream> {
                    (it.format?.mimeType ?: "").contains("mp4", ignoreCase = true)
                }.thenByDescending { it.averageBitrate }
            )

        for (a in audioStreams) {
            val mime = a.format?.mimeType ?: "audio/mp4"
            val ext = if (mime.contains("webm", ignoreCase = true)) "webm" else "m4a"
            candidates.add(Triple(a.content, ext, mime))
        }

        // 2. Progressive muxed video/mp4 fallback (e.g. itag 18) if audio-only streams fail
        val muxedStreams = streamInfo.videoStreams
            .filter { !it.content.isNullOrBlank() && it.isUrl && (it.format?.mimeType ?: "").contains("mp4", ignoreCase = true) }
            .sortedBy { it.resolution?.replace(Regex("[^0-9]"), "")?.toIntOrNull() ?: 999 }

        for (v in muxedStreams) {
            candidates.add(Triple(v.content, "m4a", "audio/mp4"))
        }

        if (candidates.isEmpty()) {
            throw IllegalStateException("Tidak ada stream audio yang tersedia")
        }

        outputDir.mkdirs()
        val errors = mutableListOf<String>()

        for ((streamUrl, ext, mime) in candidates) {
            val targetFile = File(outputDir, "$safeId.$ext")
            try {
                if (targetFile.exists()) targetFile.delete()
                onProgress(10, "Mengunduh audio...")

                val req = okhttp3.Request.Builder()
                    .url(streamUrl)
                    .header("User-Agent", BROWSER_UA)
                    .header("Accept", "*/*")
                    .header("Accept-Encoding", "identity")
                    .build()

                okHttpClient.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) {
                        errors.add("http:${resp.code}")
                        return@use
                    }
                    val body = resp.body ?: run {
                        errors.add("empty-body")
                        return@use
                    }
                    val totalLen = body.contentLength().let { cl ->
                        if (cl > 0L) cl else maxOf(2_500_000L, durationSec.toLong() * 18_000L)
                    }
                    var downloaded = 0L
                    var lastPct = 10
                    var lastEmit = 0L

                    body.byteStream().use { input ->
                        FileOutputStream(targetFile).use { output ->
                            val buf = ByteArray(16 * 1024)
                            while (true) {
                                val read = input.read(buf)
                                if (read == -1) break
                                output.write(buf, 0, read)
                                downloaded += read
                                val pct = (10 + ((downloaded * 82) / totalLen).toInt()).coerceIn(10, 92)
                                val now = System.currentTimeMillis()
                                if (pct >= lastPct + 2 || now - lastEmit >= 200L) {
                                    lastPct = pct
                                    lastEmit = now
                                    onProgress(pct, "Mengunduh... $pct%")
                                }
                            }
                            output.flush()
                        }
                    }
                }

                if (targetFile.exists() && targetFile.length() > 10_000L) {
                    return DownloadResult(targetFile, ext, mime)
                } else {
                    if (targetFile.exists()) targetFile.delete()
                    errors.add("too-small")
                }
            } catch (e: Throwable) {
                if (targetFile.exists()) targetFile.delete()
                errors.add(e.javaClass.simpleName)
            }
        }

        throw IllegalStateException("NewPipe gagal (${errors.take(3).joinToString(",")})")
    }
}
