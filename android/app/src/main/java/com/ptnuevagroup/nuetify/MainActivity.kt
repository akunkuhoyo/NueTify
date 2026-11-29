package com.ptnuevagroup.nuetify

import android.Manifest
import android.annotation.SuppressLint
import android.app.DownloadManager
import android.content.BroadcastReceiver
import android.content.IntentFilter
import androidx.core.content.FileProvider
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.media.AudioManager
import android.media.audiofx.BassBoost
import android.media.audiofx.Equalizer
import android.media.audiofx.LoudnessEnhancer
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.provider.MediaStore
import android.util.Base64
import android.view.View
import android.webkit.CookieManager
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import java.io.FileInputStream
import java.net.URLEncoder
import org.json.JSONObject
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.browser.customtabs.CustomTabsIntent
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import org.json.JSONArray
import java.io.File
import java.io.FileOutputStream
import android.provider.Settings
import java.net.HttpURLConnection
import java.net.URL
import java.io.OutputStreamWriter

class BackgroundWebView(context: Context) : WebView(context) {
    override fun onWindowVisibilityChanged(visibility: Int) {
       super.onWindowVisibilityChanged(View.VISIBLE)
    }

    override fun onVisibilityChanged(changedView: View, visibility: Int) {
        super.onVisibilityChanged(changedView, View.VISIBLE)
    }
}

class MainActivity : AppCompatActivity() {

    private val appUrl = "https://nuetify.vercel.app/"
    private var triedOfflineCacheFallback = false
    private var showingFallbackScreen = false
    private var networkCallback: ConnectivityManager.NetworkCallback? = null
    private lateinit var webView: BackgroundWebView
    private var equalizer: Equalizer? = null
    private var bassBoost: BassBoost? = null
    private var loudnessEnhancer: LoudnessEnhancer? = null
    private var lastEqBandsJson: String = ""
    private var lastBassBoostOn: Boolean = false
    private var desiredEqEnabled = false
    private var desiredBassBoostEnabled = false
    private var desiredLoudnessEnabled = false
    private val eqExecutor = java.util.concurrent.Executors.newSingleThreadExecutor()

    private fun getInstalledAppVersion(): String {
        return try {
            val info = packageManager.getPackageInfo(packageName, 0)
            info.versionName ?: "1.0.0"
        } catch (_: Exception) {
            "1.0.0"
        }
    }
    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        activeInstance = java.lang.ref.WeakReference(this)
        NotificationPushReceiver.scheduleNext(this)
        PushKeepAliveWorker.ensureScheduled(this)
        NotificationPushReceiver.pollNow(this)

        window.statusBarColor = Color.parseColor("#121212")
        window.navigationBarColor = Color.parseColor("#121212")

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED
            ) {
                ActivityCompat.requestPermissions(
                    this,
                    arrayOf(Manifest.permission.POST_NOTIFICATIONS),
                    100
                )
            }
        }

        initAudioEffects()

        webView = BackgroundWebView(this).apply {
            setBackgroundColor(Color.parseColor("#121212"))
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.databaseEnabled = true
            settings.mediaPlaybackRequiresUserGesture = false
            settings.mixedContentMode = WebSettings.MIXED_CONTENT_ALWAYS_ALLOW
            settings.userAgentString = "${settings.userAgentString} NueTifyAndroid/1.3 NueTifyAppVer/${getInstalledAppVersion()}"
            settings.cacheMode = if (isNetworkAvailable()) WebSettings.LOAD_DEFAULT else WebSettings.LOAD_CACHE_ELSE_NETWORK
            settings.setSupportMultipleWindows(true)
            webViewClient = object : WebViewClient() {
                override fun shouldInterceptRequest(
                    view: WebView?,
                    request: WebResourceRequest?
                ): WebResourceResponse? {
                    val path = request?.url?.path ?: ""
                    if (path.startsWith("/offline-audio/")) {
                        val fileName = request?.url?.lastPathSegment?.trim().orEmpty()
                        if (fileName.isNotEmpty() && !fileName.contains("..")) {
                            val file = File(File(filesDir, "offline_audio"), fileName)
                            if (file.exists() && file.length() > 0L) {
                                val totalLen = file.length()
                                val mime = if (fileName.endsWith(".webm", ignoreCase = true)) "audio/webm" else "audio/mp4"
                                val rangeHeader = request?.requestHeaders?.entries
                                    ?.firstOrNull { it.key.equals("Range", ignoreCase = true) }
                                    ?.value
                                if (rangeHeader != null && rangeHeader.startsWith("bytes=")) {
                                    val spec = rangeHeader.removePrefix("bytes=").substringBefore(",").trim()
                                    val parts = spec.split("-")
                                    val start = parts.getOrNull(0)?.toLongOrNull()?.coerceAtLeast(0L) ?: 0L
                                    val rawEnd = parts.getOrNull(1)?.toLongOrNull() ?: (totalLen - 1L)
                                    val end = rawEnd.coerceIn(start, totalLen - 1L)
                                    val chunkLen = (end - start + 1L).coerceAtLeast(1L)
                                    val fis = FileInputStream(file)
                                    var remainingToSkip = start
                                    while (remainingToSkip > 0L) {
                                        val skipped = fis.skip(remainingToSkip)
                                        if (skipped <= 0L) break
                                        remainingToSkip -= skipped
                                    }
                                    val boundedStream = object : java.io.InputStream() {
                                        private var remaining = chunkLen
                                        override fun read(): Int {
                                            if (remaining <= 0L) return -1
                                            val b = fis.read()
                                            if (b != -1) remaining--
                                            return b
                                        }
                                        override fun read(b: ByteArray, off: Int, len: Int): Int {
                                            if (remaining <= 0L) return -1
                                            val toRead = minOf(len.toLong(), remaining).toInt()
                                            val count = fis.read(b, off, toRead)
                                            if (count > 0) remaining -= count
                                            return count
                                        }
                                        override fun close() {
                                            fis.close()
                                        }
                                    }
                                    return WebResourceResponse(
                                        mime,
                                        null,
                                        206,
                                        "Partial Content",
                                        mapOf(
                                            "Content-Range" to "bytes $start-$end/$totalLen",
                                            "Accept-Ranges" to "bytes",
                                            "Content-Length" to chunkLen.toString(),
                                            "Access-Control-Allow-Origin" to "*"
                                        ),
                                        boundedStream
                                    )
                                }
                                return WebResourceResponse(
                                    mime,
                                    null,
                                    200,
                                    "OK",
                                    mapOf(
                                        "Accept-Ranges" to "bytes",
                                        "Content-Length" to totalLen.toString(),
                                        "Access-Control-Allow-Origin" to "*"
                                    ),
                                    FileInputStream(file)
                                )
                            }
                        }
                    }
                    return super.shouldInterceptRequest(view, request)
                }
                override fun shouldOverrideUrlLoading(
                    view: WebView?,
                    request: WebResourceRequest?
                ): Boolean {
                    val uri = request?.url ?: return false
              val scheme = (uri.scheme ?: "").lowercase()
val host = (uri.host ?: "").lowercase()
if (scheme != "http" && scheme != "https") {
openExternalUri(uri)
return true
}
if (host.contains("accounts.google.com") || uri.toString().contains("/auth/v1/authorize")) {
launchExternalBrowser(uri)
return true
}
if (host != "nuetify.vercel.app" && !host.endsWith(".nuetify.vercel.app")) {
openExternalUri(uri)
return true
}
                    return false
                }
                override fun onPageFinished(view: WebView?, url: String?) {
                    super.onPageFinished(view, url)
                    if (url?.startsWith("https://nuetify.vercel.app") == true) {
                        triedOfflineCacheFallback = false
                        showingFallbackScreen = false
                    }
                }

                override fun onReceivedError(
                    view: WebView?,
                    request: WebResourceRequest?,
                    error: WebResourceError?
                ) {
                    super.onReceivedError(view, request, error)
                    if (request?.isForMainFrame == true) {
                        if (!triedOfflineCacheFallback) {
                            triedOfflineCacheFallback = true
                            view?.settings?.cacheMode = WebSettings.LOAD_CACHE_ONLY
                            view?.loadUrl(appUrl)
                        } else {
                            showingFallbackScreen = true
                            view?.loadDataWithBaseURL(
                                appUrl,
                                buildOfflineShellHtml(),
                                "text/html",
                                "UTF-8",
                                null
                            )
                        }
                    }
                }
            }
            webChromeClient =object : WebChromeClient() {
override fun onCreateWindow(
view: WebView?,
isDialog: Boolean,
isUserGesture: Boolean,
resultMsg: android.os.Message?
): Boolean {
val result = view?.hitTestResult
val data = result?.extra
if (!data.isNullOrBlank()) {
try {
openExternalUri(Uri.parse(data))
return false
} catch (_: Exception) {}
}
val transport = resultMsg?.obj as? WebView.WebViewTransport ?: return false
val tempWebView = WebView(this@MainActivity)
tempWebView.webViewClient = object : WebViewClient() {
override fun shouldOverrideUrlLoading(v: WebView?, request: WebResourceRequest?): Boolean {
val targetUri = request?.url
if (targetUri != null) {
openExternalUri(targetUri)
}
try {
tempWebView.destroy()
} catch (_: Exception) {}
return true
}
}
transport.webView = tempWebView
resultMsg.sendToTarget()
return true
}
            }
            addJavascriptInterface(NativeBridge(), "NueTifyNative")
        }

        CookieManager.getInstance().setAcceptCookie(true)
        CookieManager.getInstance().setAcceptThirdPartyCookies(webView, true)

        setContentView(webView)

        MusicForegroundService.onActionListener = { action ->
            runOnUiThread {
                if (action != "REPEAT" && action != "SHUFFLE") webView.onResume()
                webView.resumeTimers()
                webView.evaluateJavascript(
                    "window.dispatchEvent(new CustomEvent('nuetify-native-action', { detail: '$action' }));",
                    null
                )
            }
        }

        MusicForegroundService.onSeekListener = { posMs ->
            runOnUiThread {
                val sec = posMs / 1000.0
                webView.onResume()
                webView.resumeTimers()
                webView.evaluateJavascript(
                    "window.dispatchEvent(new CustomEvent('nuetify-native-seek', { detail: $sec }));",
                    null
                )
            }
        }

        if (intent?.data?.scheme == "nuetify") {
            handleAuthDeepLink(intent)
        } else {
            webView.loadUrl("https://nuetify.vercel.app/")
        }
        try {
            val cm = getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            val callback = object : ConnectivityManager.NetworkCallback() {
                override fun onAvailable(network: Network) {
                    runOnUiThread {
                        if (::webView.isInitialized) {
                            webView.settings.cacheMode = WebSettings.LOAD_DEFAULT
                            if (showingFallbackScreen) {
                                triedOfflineCacheFallback = false
                                showingFallbackScreen = false
                                webView.loadUrl(appUrl)
                            }
                        }
                    }
                }
            }
            networkCallback = callback
            val request = NetworkRequest.Builder()
                .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                .build()
            cm?.registerNetworkCallback(request, callback)
        } catch (_: Exception) {
        }
    }

    private fun isNetworkAvailable(): Boolean {
        return try {
            val cm = getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                val network = cm.activeNetwork ?: return false
                val capabilities = cm.getNetworkCapabilities(network) ?: return false
                capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            } else {
                @Suppress("DEPRECATION")
                cm.activeNetworkInfo?.isConnected == true
            }
        } catch (_: Exception) {
            false
        }
    }

    private fun buildOfflineShellHtml(): String {
        return """
            <!DOCTYPE html>
            <html lang="id">
            <head>
                <meta charset="UTF-8" />
                <meta name="viewport" content="width=device-width, initial-scale=1.0, maximum-scale=1.0, user-scalable=no" />
                <style>
                    * { box-sizing: border-box; margin: 0; padding: 0; }
                    html, body {
                        width: 100%;
                        height: 100%;
                        background-color: #121212;
                        color: #FFFFFF;
                        font-family: -apple-system, BlinkMacSystemFont, "Segoe UI", Roboto, sans-serif;
                        display: flex;
                        align-items: center;
                        justify-content: center;
                        text-align: center;
                        padding: 24px;
                    }
                    .container {
                        max-width: 340px;
                        display: flex;
                        flex-direction: column;
                        align-items: center;
                        gap: 16px;
                    }
                    .icon-wrap {
                        width: 72px;
                        height: 72px;
                        border-radius: 50%;
                        background: rgba(192, 192, 192, 0.12);
                        display: flex;
                        align-items: center;
                        justify-content: center;
                        margin-bottom: 4px;
                    }
                    h1 {
                        font-size: 22px;
                        font-weight: 700;
                        color: #FFFFFF;
                    }
                    p {
                        font-size: 14px;
                        line-height: 1.5;
                        color: #B3B3B3;
                    }
                    button {
                        margin-top: 8px;
                        background-color: #C0C0C0;
                        color: #121212;
                        border: none;
                        border-radius: 9999px;
                        padding: 12px 28px;
                        font-size: 14px;
                        font-weight: 600;
                        cursor: pointer;
                    }
                    button:active {
                        opacity: 0.85;
                    }
                </style>
            </head>
            <body>
                <div class="container">
                    <div class="icon-wrap">
                        <svg width="36" height="36" viewBox="0 0 24 24" fill="none" stroke="#C0C0C0" stroke-width="2" stroke-linecap="round" stroke-linejoin="round">
                            <path d="M9 18V5l12-2v13"></path>
                            <circle cx="6" cy="18" r="3"></circle>
                            <circle cx="18" cy="16" r="3"></circle>
                        </svg>
                    </div>
                    <h1>Mode Offline</h1>
                    <p>Tidak ada koneksi internet saat ini. Sambungkan internet sekali untuk menyimpan data aplikasi, atau ketuk tombol di bawah.</p>
                    <button type="button" onclick="window.NueTifyNative && window.NueTifyNative.retryConnection()">Coba Hubungkan Ulang</button>
                </div>
            </body>
            </html>
        """.trimIndent()
    }
    private fun openExternalUri(uri: Uri) {
        try {
            startActivity(Intent(Intent.ACTION_VIEW, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            return
        } catch (_: Exception) {}
        try {
            startActivity(Intent(Intent.ACTION_VIEW, uri).setPackage("com.android.chrome").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            return
        } catch (_: Exception) {}
        launchExternalBrowser(uri)
    }

    private fun launchExternalBrowser(uri: Uri) {
        try {
            val customTabs = CustomTabsIntent.Builder()
                .setShowTitle(true)
                .build()
            customTabs.launchUrl(this, uri)
        } catch (_: Exception) {
            try {
                startActivity(Intent(Intent.ACTION_VIEW, uri))
            } catch (_: Exception) {
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleAuthDeepLink(intent)
    }

    private fun handleAuthDeepLink(intent: Intent?) {
        val uri = intent?.data ?: return
        if (uri.scheme == "nuetify" && uri.host == "auth") {
            val fragment = uri.encodedFragment
            val query = uri.encodedQuery
            val targetUrl = buildString {
                append("https://nuetify.vercel.app/")
                if (!query.isNullOrBlank()) append("?").append(query)
                if (!fragment.isNullOrBlank()) append("#").append(fragment)
            }
            webView.loadUrl(targetUrl)
        }
    }

    private fun initAudioEffects() {
        try {
            equalizer = Equalizer(0, 0).apply { enabled = false }
        } catch (_: Exception) {
            equalizer = null
        }
        try {
            bassBoost = BassBoost(0, 0).apply { enabled = false }
        } catch (_: Exception) {
            bassBoost = null
        }
        try {
            loudnessEnhancer = LoudnessEnhancer(0).apply { enabled = false }
        } catch (_: Exception) {
            loudnessEnhancer = null
        }
    }

    fun updateHardwareAudioEffectsEnabled() {
        eqExecutor.execute {
            val shouldEnable = isNueTifyPlaying && !hasExternalAudioFocusLoss
            try { equalizer?.enabled = shouldEnable && desiredEqEnabled } catch (_: Exception) {}
            try { bassBoost?.enabled = shouldEnable && desiredBassBoostEnabled } catch (_: Exception) {}
            try { loudnessEnhancer?.enabled = shouldEnable && desiredLoudnessEnabled } catch (_: Exception) {}
        }
    }

    override fun onPause() {
        super.onPause()
        CookieManager.getInstance().flush()
        if (::webView.isInitialized) {
            webView.onResume()
            webView.resumeTimers()
        }
    }

    override fun onStop() {
        super.onStop()
        NotificationPushReceiver.scheduleNext(this)
        CookieManager.getInstance().flush()
        if (::webView.isInitialized) {
            webView.onResume()
            webView.resumeTimers()
        }
    }

    override fun onDestroy() {
        NotificationPushReceiver.scheduleNext(this)
        try {equalizer?.enabled = false;  equalizer?.release() } catch (_: Exception) {}
        try {bassBoost?.enabled = false;  bassBoost?.release() } catch (_: Exception) {}
        try {loudnessEnhancer?.enabled = false;  loudnessEnhancer?.release() } catch (_: Exception) {}
        try {
            networkCallback?.let { callback ->
                val cm = getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
                cm?.unregisterNetworkCallback(callback)
            }
            networkCallback = null
        } catch (_: Exception) {
        }
        try { eqExecutor.shutdownNow() } catch (_: Exception) {}
        super.onDestroy()
    }

    inner class NativeBridge {
        @JavascriptInterface
        fun getOfflineTracks(): String {
            return try {
                val prefs = getSharedPreferences("nuetify_offline_tracks", Context.MODE_PRIVATE)
                val raw = prefs.getString("tracks_json", "[]") ?: "[]"
                val arr = JSONArray(raw)
                val valid = JSONArray()
                val audioDir = File(filesDir, "offline_audio")
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val fn = obj.optString("fileName")
                    if (fn.isNotEmpty()) {
                        val f = File(audioDir, fn)
                        if (f.exists() && f.length() > 0L) {
                            valid.put(obj)
                        }
                    }
                }
                valid.toString()
            } catch (_: Throwable) {
                "[]"
            }
        }

        @JavascriptInterface
        fun deleteOfflineTrack(videoId: String): Boolean {
            return try {
                val safeId = videoId.replace(Regex("[^a-zA-Z0-9_-]"), "")
                val audioDir = File(filesDir, "offline_audio")
                if (safeId.isNotEmpty()) {
                    File(audioDir, "$safeId.m4a").let { if (it.exists()) it.delete() }
                    File(audioDir, "$safeId.webm").let { if (it.exists()) it.delete() }
                }
                val prefs = getSharedPreferences("nuetify_offline_tracks", Context.MODE_PRIVATE)
                val raw = prefs.getString("tracks_json", "[]") ?: "[]"
                val arr = JSONArray(raw)
                val updated = JSONArray()
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    if (obj.optString("videoId") != videoId) {
                        updated.put(obj)
                    }
                }
                prefs.edit().putString("tracks_json", updated.toString()).apply()
                true
            } catch (_: Throwable) {
                false
            }
        }
        private fun extractDirectAudioStream(videoId: String): Pair<String, String>? {
val endpoint = "https://" + "www.youtube.com/youtubei/v1/player?prettyPrint=false"
val clients = listOf(
mapOf("name" to "ANDROID_VR", "version" to "1.60.19", "ua" to "com.google.android.apps.youtube.vr.oculus/1.60.19 (Linux; U; Android 12L; eureka-user Build/SQ3A.220605.009.A1) gzip", "sdk" to 32),
mapOf("name" to "IOS", "version" to "19.45.4", "ua" to "com.google.ios.youtube/19.45.4 (iPhone16,2; U; CPU iOS 18_1_0 like Mac OS X;)", "model" to "iPhone16,2"),
mapOf("name" to "ANDROID", "version" to "19.45.38", "ua" to "com.google.android.youtube/19.45.38 (Linux; U; Android 14) gzip", "sdk" to 34)
)
for (c in clients) {
try {
val cName = c["name"] as String
val cVer = c["version"] as String
val cUa = c["ua"] as String
val clientJson = JSONObject().apply {
put("clientName", cName)
put("clientVersion", cVer)
put("hl", "en")
put("gl", "US")
(c["sdk"] as? Int)?.let { put("androidSdkVersion", it) }
(c["model"] as? String)?.let { put("deviceModel", it) }
}
val payload = JSONObject().apply {
put("videoId", videoId)
put("context", JSONObject().put("client", clientJson))
put("contentCheckOk", true)
put("racyCheckOk", true)
}.toString()
val conn = (URL(endpoint).openConnection() as HttpURLConnection).apply {
requestMethod = "POST"
connectTimeout = 15000
readTimeout = 15000
doOutput = true
setRequestProperty("Content-Type", "application/json")
setRequestProperty("User-Agent", cUa)
}
OutputStreamWriter(conn.outputStream, "UTF-8").use { it.write(payload) }
if (conn.responseCode !in 200..299) {
conn.disconnect()
continue
}
val respText = conn.inputStream.bufferedReader().use { it.readText() }
conn.disconnect()
val streamingData = JSONObject(respText).optJSONObject("streamingData") ?: continue
val candidates = mutableListOf<Triple<String, String, Int>>()
for (arrKey in listOf("adaptiveFormats", "formats")) {
val arr = streamingData.optJSONArray(arrKey) ?: continue
for (i in 0 until arr.length()) {
val f = arr.optJSONObject(i) ?: continue
val u = f.optString("url", "")
val m = f.optString("mimeType", "")
if (u.isNotEmpty() && m.startsWith("audio/")) {
candidates.add(Triple(u, m.substringBefore(";").trim(), f.optInt("bitrate", 0)))
}
}
}
val bestMp4 = candidates.filter { it.second.startsWith("audio/mp4") }.maxByOrNull { it.third }
val bestWebm = candidates.filter { it.second.startsWith("audio/webm") }.maxByOrNull { it.third }
val chosen = bestMp4 ?: bestWebm ?: candidates.maxByOrNull { it.third }
if (chosen != null) return Pair(chosen.first, chosen.second)
} catch (_: Throwable) {}
}
return null
}

        @JavascriptInterface
        fun downloadTrack(
            videoId: String,
            title: String,
            artist: String,
            thumbnail: String,
            durationSec: Int
        ) {
            fun notifyProgress(pct: Int, status: String, msg: String) {
                runOnUiThread {
                    if (::webView.isInitialized) {
                        webView.evaluateJavascript(
                            "window.__nuetifyTrackDownloadProgress && window.__nuetifyTrackDownloadProgress(${JSONObject.quote(videoId)}, $pct, ${JSONObject.quote(status)}, ${JSONObject.quote(msg)});",
                            null
                        )
                    }
                }
            }

            Thread {
                var internalFile: File? = null
                try {
                    val safeId = videoId.replace(Regex("[^a-zA-Z0-9_-]"), "")
                    if (safeId.isEmpty()) {
                        notifyProgress(0, "error", "Gagal mengunduh lagu")
                        return@Thread
                    }
                  notifyProgress(2, "downloading", "Mencari sumber audio...")
val directStream = extractDirectAudioStream(videoId)
val downloadUrl = directStream?.first ?: ("https://" + "nuetify.vercel.app/api/music/download?videoId=" + URLEncoder.encode(videoId, "UTF-8") + "&title=" + URLEncoder.encode(title, "UTF-8") + "&artist=" + URLEncoder.encode(artist, "UTF-8"))
notifyProgress(8, "downloading", "Mengunduh audio...")
                    val conn = (java.net.URL(downloadUrl).openConnection() as java.net.HttpURLConnection).apply {
                        connectTimeout = 20000
                        readTimeout = 60000
                        instanceFollowRedirects = true
                        requestMethod = "GET"
setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Mobile Safari/537.36")
                    }
                    val code = conn.responseCode
                    if (code !in 200..299) {
                        conn.disconnect()
                        notifyProgress(0, "error", "Gagal mengunduh lagu")
                        return@Thread
                    }
                  val contentType = (conn.contentType ?: "").ifBlank { directStream?.second ?: "" }
val ext = if (contentType.contains("webm", ignoreCase = true)) "webm" else "m4a"
val rawLen = conn.contentLengthLong.let { if (it > 0L) it else conn.contentLength.toLong() }
val totalBytes = if (rawLen > 0L) rawLen else maxOf(2_500_000L, durationSec.toLong() * 18_000L)
                    val audioDir = File(filesDir, "offline_audio").apply { mkdirs() }
                    val targetFile = File(audioDir, "$safeId.$ext")
                    internalFile = targetFile

                    conn.inputStream.use { input ->
                        java.io.FileOutputStream(targetFile).use { output ->
                            val buf = ByteArray(16384)
                            var downloaded = 0L
                          var lastPct = 8
var lastNotifyMs = 0L
while (true) {
val read = input.read(buf)
if (read == -1) break
output.write(buf, 0, read)
downloaded += read
val pct = (8 + ((downloaded * 84L) / totalBytes).toInt()).coerceIn(8, 92)
val now = System.currentTimeMillis()
if (pct != lastPct && (pct - lastPct >= 2 || now - lastNotifyMs >= 200L || pct == 92)) {
lastPct = pct
lastNotifyMs = now
notifyProgress(pct, "downloading", "Mengunduh... $pct%")
}
                            }
                            output.flush()
                        }
                    }
                    conn.disconnect()

                   if (!targetFile.exists() || targetFile.length() <= 10_000L) {
targetFile.delete()
throw IllegalStateException("File audio kosong")
}
notifyProgress(95, "downloading", "Menyimpan ke Download/NueTify...")

                    val rawLabel = if (artist.isNotBlank() && title.isNotBlank()) {
                        "$artist - $title"
                    } else if (title.isNotBlank()) {
                        title
                    } else {
                        safeId
                    }
                    val safeBase = rawLabel
                        .replace(Regex("[<>:\"/\\\\|?*\\x00-\\x1F]"), "")
                        .replace(Regex("\\s+"), " ")
                        .trim()
                        .take(100)
                        .ifEmpty { safeId }
                    val publicName = "$safeBase.$ext"
                    val mimeType = if (ext == "webm") "audio/webm" else "audio/mp4"

                    try {
                        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q) {
                            val values = ContentValues().apply {
                                put(MediaStore.Downloads.DISPLAY_NAME, publicName)
                                put(MediaStore.Downloads.MIME_TYPE, mimeType)
                                put(MediaStore.Downloads.RELATIVE_PATH, android.os.Environment.DIRECTORY_DOWNLOADS + "/NueTify/")
                                put(MediaStore.Downloads.IS_PENDING, 1)
                            }
                            val resolver = contentResolver
                            val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                            if (uri != null) {
                                resolver.openOutputStream(uri)?.use { out ->
                                    FileInputStream(targetFile).use { inp ->
                                        inp.copyTo(out)
                                    }
                                }
                                values.clear()
                                values.put(MediaStore.Downloads.IS_PENDING, 0)
                                resolver.update(uri, values, null, null)
                            }
                        } else {
                            val dir = File(
                                android.os.Environment.getExternalStoragePublicDirectory(android.os.Environment.DIRECTORY_DOWNLOADS),
                                "NueTify"
                            ).apply { mkdirs() }
                            val pubFile = File(dir, publicName)
                            FileInputStream(targetFile).use { inp ->
                                java.io.FileOutputStream(pubFile).use { out ->
                                    inp.copyTo(out)
                                }
                            }
                        }
                    } catch (_: Throwable) {
                    }

                    val prefs = getSharedPreferences("nuetify_offline_tracks", Context.MODE_PRIVATE)
                    val raw = prefs.getString("tracks_json", "[]") ?: "[]"
                    val oldArr = JSONArray(raw)
                    val newArr = JSONArray()
                    val entry = JSONObject().apply {
                        put("videoId", videoId)
                        put("title", title)
                        put("artist", artist)
                        put("thumbnail", thumbnail)
                        put("duration", durationSec)
                        put("fileName", "$safeId.$ext")
                        put("publicPath", "Download/NueTify/$publicName")
                        put("sizeBytes", targetFile.length())
                        put("downloadedAt", System.currentTimeMillis())
                    }
                    newArr.put(entry)
                    for (i in 0 until oldArr.length()) {
                        val oldObj = oldArr.optJSONObject(i) ?: continue
                        if (oldObj.optString("videoId") != videoId) {
                            newArr.put(oldObj)
                        }
                    }
                    prefs.edit().putString("tracks_json", newArr.toString()).apply()

                    notifyProgress(100, "done", "Tersimpan di Download/NueTify")
                } catch (e: Throwable) {
                    try {
                        internalFile?.let { if (it.exists()) it.delete() }
                    } catch (_: Throwable) {
                    }
                    notifyProgress(0, "error", e.message?.take(80) ?: "Gagal mengunduh lagu")
                }
            }.start()
        }
        @JavascriptInterface
        fun getAppVersion(): String = getInstalledAppVersion()
        @JavascriptInterface
        fun showPushNotification(id: String, title: String, body: String) {
            NotificationPushReceiver.showNotification(this@MainActivity, id, title, body)
        }
        @JavascriptInterface
        fun openExternalAuth(url: String) {
            runOnUiThread {
                launchExternalBrowser(Uri.parse(url))
            }
        }
        @JavascriptInterface
        fun retryConnection() {
            runOnUiThread {
                triedOfflineCacheFallback = false
                showingFallbackScreen = false
                webView.settings.cacheMode = if (isNetworkAvailable()) {
                    WebSettings.LOAD_DEFAULT
                } else {
                    WebSettings.LOAD_CACHE_ELSE_NETWORK
                }
                webView.loadUrl(appUrl)
            }
        }

        
        @JavascriptInterface
        fun updateMediaState(
            title: String,
            artist: String,
            isPlaying: Boolean,
            shuffleOn: Boolean,
            repeatMode: String,
            artworkUrl: String,
            positionMs: Long,
            durationMs: Long
        ) {
            isNueTifyPlaying = isPlaying
            if (isPlaying) hasExternalAudioFocusLoss = false
            updateHardwareAudioEffectsEnabled()
            val intent = Intent(this@MainActivity, MusicForegroundService::class.java).apply {
                action = MusicForegroundService.ACTION_UPDATE
                putExtra("title", title)
                putExtra("artist", artist)
                putExtra("isPlaying", isPlaying)
                putExtra("shuffleOn", shuffleOn)
                putExtra("repeatMode", repeatMode)
                putExtra("artworkUrl", artworkUrl)
                putExtra("positionMs", positionMs)
                putExtra("durationMs", durationMs)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                ContextCompat.startForegroundService(this@MainActivity, intent)
            } else {
                startService(intent)
            }
        }

        @JavascriptInterface
        fun updateMediaPosition(positionMs: Long, durationMs: Long, isPlaying: Boolean) {
            isNueTifyPlaying = isPlaying
            if (isPlaying) hasExternalAudioFocusLoss = false
            updateHardwareAudioEffectsEnabled()
            val intent = Intent(this@MainActivity, MusicForegroundService::class.java).apply {
                action = MusicForegroundService.ACTION_POSITION
                putExtra("positionMs", positionMs)
                putExtra("durationMs", durationMs)
                putExtra("isPlaying", isPlaying)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                ContextCompat.startForegroundService(this@MainActivity, intent)
            } else {
                startService(intent)
            }
        }

        @JavascriptInterface
        fun setEqualizer(bandsJson: String, bassBoostOn: Boolean) {
                   if (bandsJson == lastEqBandsJson && bassBoostOn == lastBassBoostOn) return;
            lastEqBandsJson = bandsJson; lastBassBoostOn = bassBoostOn;
            eqExecutor.execute {
                try {
                    if (equalizer == null && bassBoost == null && loudnessEnhancer == null) {
                        initAudioEffects()
                    }
                    val arr = JSONArray(bandsJson)
                    val gainsDb = DoubleArray(arr.length()) { i -> arr.optDouble(i, 0.0) }
                    val eq = equalizer
                    var extraBoostMb = 0
                    if (eq != null) {
                        val numBands = eq.numberOfBands.toInt()
                        val minLevel = eq.bandLevelRange[0].toInt()
                        val maxLevel = eq.bandLevelRange[1].toInt()
                        val anyNonZero = gainsDb.any { it != 0.0 }
                       //  eq.enabled = anyNonZero
                        for (b in 0 until numBands) {
                            val idx = if (gainsDb.isNotEmpty()) {
                                ((b.toDouble() / numBands) * gainsDb.size).toInt().coerceIn(0, gainsDb.size - 1)
                            } else 0
                            val targetMb = (gainsDb[idx] * 100.0).toInt()
                            val clamped = targetMb.coerceIn(minLevel, maxLevel)
                            eq.setBandLevel(b.toShort(), clamped.toShort())
                            if (targetMb > maxLevel) {
                                val overflow = targetMb - maxLevel
                                if (overflow > extraBoostMb) extraBoostMb = overflow
                            }
                        }
                    }
                    loudnessEnhancer?.let { le ->
                        if (extraBoostMb > 0) {
                            le.setTargetGain(extraBoostMb.coerceAtMost(2500))
                            // le.enabled = true
                        } else {
                            le.setTargetGain(0)
                            le.enabled = false
                        }
                    }
                    bassBoost?.let { bb ->
                        if (bassBoostOn) {
                            bb.setStrength(800.toShort())
                            // bb.enabled = true
                        } else {
                            bb.setStrength(0.toShort())
                            bb.enabled = false
                        }
                    desiredEqEnabled = gainsDb.any { it != 0.0 }
                    desiredBassBoostEnabled = bassBoostOn
                    desiredLoudnessEnabled = extraBoostMb > 0
                    updateHardwareAudioEffectsEnabled()   
                    }
                } catch (_: Exception) {
                }
            }
        }

                       @JavascriptInterface
        fun setSystemVolume(percent: Int) {
    runOnUiThread {
                try {
                    val am = getSystemService(Context.AUDIO_SERVICE) as AudioManager
                    val maxVol = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
                    val clamped = percent.coerceIn(0, 100)
                    val target = Math.round((clamped / 100.0) * maxVol).toInt().coerceIn(0, maxVol)
                    am.setStreamVolume(AudioManager.STREAM_MUSIC, target, 0)
                } catch (_: Exception) {
                }
    }
        }
        @JavascriptInterface
        fun savePngImage(base64DataUrl: String, filename: String): Boolean {
            return try {
                val cleanBase64 = base64DataUrl.substringAfter("base64,", base64DataUrl)
                val bytes = Base64.decode(cleanBase64, Base64.DEFAULT)
                val safeName = if (filename.endsWith(".png")) filename else "$filename.png"
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    val values = ContentValues().apply {
                        put(MediaStore.Images.Media.DISPLAY_NAME, safeName)
                        put(MediaStore.Images.Media.MIME_TYPE, "image/png")
                        put(MediaStore.Images.Media.RELATIVE_PATH, Environment.DIRECTORY_PICTURES + "/NueTify")
                        put(MediaStore.Images.Media.IS_PENDING, 1)
                    }
                    val uri = contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
                        ?: return false
                    contentResolver.openOutputStream(uri)?.use { it.write(bytes) }
                    values.clear()
                    values.put(MediaStore.Images.Media.IS_PENDING, 0)
                    contentResolver.update(uri, values, null, null)
                } else {
                    @Suppress("DEPRECATION")
                    val dir = File(
                        Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES),
                        "NueTify"
                    )
                    if (!dir.exists()) dir.mkdirs()
                    FileOutputStream(File(dir, safeName)).use { it.write(bytes) }
                }
                runOnUiThread {
                    Toast.makeText(
                        this@MainActivity,
                        "Kartu lirik disimpan ke Galeri (Pictures/NueTify)",
                        Toast.LENGTH_SHORT
                    ).show()
                }
                true
            } catch (_: Exception) {
                false
            }
        } 
        @JavascriptInterface
        fun getAppVersionName(): String {
            return try {
                packageManager.getPackageInfo(packageName, 0).versionName ?: ""
                } catch (_: Exception) {
                ""
            }
        }


        @JavascriptInterface
        fun downloadAndInstallApk(url: String, version: String) {
            val fileName = "NueTify-${version}.apk"
            val safeFile = fileName.replace("'", "\\'")
            fun reportProgress(pct: Int, statusStr: String) {
                runOnUiThread {
                    val js = "window.__nuetifyUpdateProgress && window.__nuetifyUpdateProgress($pct, '$statusStr', '$safeFile');"
                    webView.evaluateJavascript(js, null)
                }
            }
            runOnUiThread {
                Toast.makeText(this@MainActivity, "Mengunduh update NueTify...", Toast.LENGTH_LONG).show()
            }
        Thread {
    try {
        reportProgress(2, "downloading")
        var currentUrl = url
        var conn: HttpURLConnection? = null
        var hops = 0
        while (hops < 8) {
            val u = URL(currentUrl)
            val c = (u.openConnection() as HttpURLConnection).apply {
                instanceFollowRedirects = false
                connectTimeout = 15000
                readTimeout = 30000
                setRequestProperty("User-Agent", "NueTifyAndroid/1.0")
            }
            val code = c.responseCode
            if (code == HttpURLConnection.HTTP_MOVED_PERM ||
                code == HttpURLConnection.HTTP_MOVED_TEMP ||
                code == HttpURLConnection.HTTP_SEE_OTHER ||
                code == 307 || code == 308
            ) {
                val loc = c.getHeaderField("Location")
                c.disconnect()
                if (loc.isNullOrBlank()) throw Exception("Redirect without Location")
                currentUrl = URL(u, loc).toString()
                hops++
            } else {
                conn = c
                break
            }
        }
        val activeConn = conn ?: throw Exception("Too many redirects")
        if (activeConn.responseCode !in 200..299) {
            val errCode = activeConn.responseCode
            activeConn.disconnect()
            throw Exception("HTTP $errCode")
        }
        val contentLength = activeConn.getHeaderField("Content-Length")?.toLongOrNull()
            ?: activeConn.contentLength.toLong()
        val totalBytes = if (contentLength > 0L) contentLength else 2_800_000L
        val outFile = File(cacheDir, fileName)
        activeConn.inputStream.use { input ->
            FileOutputStream(outFile).use { output ->
                val buffer = ByteArray(16384)
                var bytesRead = 0L
                var lastUpdate = 0L
                while (true) {
                    val read = input.read(buffer)
                    if (read == -1) break
                    output.write(buffer, 0, read)
                    bytesRead += read
                    val now = System.currentTimeMillis()
                    if (now - lastUpdate >= 150L) {
                        lastUpdate = now
                        val pct = ((bytesRead * 100L) / totalBytes).toInt().coerceIn(2, 99)
                        reportProgress(pct, "downloading")
                    }
                }
                output.flush()
            }
        }
        activeConn.disconnect()
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val values = ContentValues().apply {
                    put(MediaStore.Downloads.DISPLAY_NAME, fileName)
                    put(MediaStore.Downloads.MIME_TYPE, "application/vnd.android.package-archive")
                    put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS)
                }
                val uri = contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                if (uri != null) {
                    contentResolver.openOutputStream(uri)?.use { dest ->
                        outFile.inputStream().use { src -> src.copyTo(dest) }
                    }
                }
            } else {
                @Suppress("DEPRECATION")
                val dlDir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
                if (dlDir != null && (dlDir.exists() || dlDir.mkdirs())) {
                    outFile.copyTo(File(dlDir, fileName), overwrite = true)
                }
            }
        } catch (_: Exception) {
        }
        reportProgress(100, "installing")
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && !packageManager.canRequestPackageInstalls()) {
            runOnUiThread {
                Toast.makeText(
                    this@MainActivity,
                    "Aktifkan izin 'Instal aplikasi tidak dikenal' untuk NueTify, lalu tekan Update lagi.",
                    Toast.LENGTH_LONG
                ).show()
                startActivity(
                    Intent(
                        Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                        Uri.parse("package:$packageName")
                    ).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
                )
            }
            return@Thread
        }
        val apkUri = FileProvider.getUriForFile(this@MainActivity, "${packageName}.fileprovider", outFile)
        val installIntent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(apkUri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runOnUiThread {
            startActivity(installIntent)
        }
        reportProgress(100, "completed")
    } catch (_: Exception) {
        reportProgress(0, "error")
    }
}.start()    

        }
@JavascriptInterface
fun openDownloadsFolder() {
runOnUiThread {
try {
val intent = Intent(DownloadManager.ACTION_VIEW_DOWNLOADS).apply {
addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
}
startActivity(intent)
} catch (_: Exception) {
try {
val fallback = Intent(Intent.ACTION_VIEW).apply {
setDataAndType(
Uri.parse("content://com.android.externalstorage.documents/document/primary%3ADownload"),
"vnd.android.document/directory"
)
addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
}
startActivity(fallback)
} catch (_: Exception) {
Toast.makeText(this@MainActivity, "Silakan buka folder Download secara manual", Toast.LENGTH_SHORT).show()
}
}
}
}
}
    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        if (::webView.isInitialized) {
            webView.evaluateJavascript("(function(){ return window.__nuetifyHandleBack ? window.__nuetifyHandleBack() : false; })()") { res ->
                if (res != "true") {
                    if (webView.canGoBack()) webView.goBack() else moveTaskToBack(true)
                }
            }
        } else {
            moveTaskToBack(true)
        }
    }

    companion object {
        @Volatile var isNueTifyPlaying: Boolean = false
        @Volatile var hasExternalAudioFocusLoss: Boolean = false
        private var activeInstance: java.lang.ref.WeakReference<MainActivity>? = null

        fun onExternalAudioFocusLost() {
            hasExternalAudioFocusLoss = true
            isNueTifyPlaying = false
            activeInstance?.get()?.updateHardwareAudioEffectsEnabled()
        }

        fun onExternalAudioFocusGained() {
            hasExternalAudioFocusLoss = false
            activeInstance?.get()?.updateHardwareAudioEffectsEnabled()
        }
    }
}
