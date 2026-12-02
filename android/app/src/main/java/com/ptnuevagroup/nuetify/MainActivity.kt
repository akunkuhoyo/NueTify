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
import java.util.concurrent.ConcurrentHashMap
class BackgroundWebView(context: Context) : WebView(context) {
    override fun onWindowVisibilityChanged(visibility: Int) {
       super.onWindowVisibilityChanged(View.VISIBLE)
    }

    override fun onVisibilityChanged(changedView: View, visibility: Int) {
        super.onVisibilityChanged(changedView, View.VISIBLE)
    }
}

class MainActivity : AppCompatActivity() {

    private val appUrl = "https://nuetify.netlify.app/"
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
    private data class CapturedAudioStream(val cleanUrl: String, val mimeType: String, val clen: Long, val headers: Map<String, String>, val capturedAt: Long)
    @Volatile private var activeVideoId: String = ""
private val capturedAudioMap = ConcurrentHashMap<String, CapturedAudioStream>()
private fun stripPlaybackParams(rawUrl: String): String {
        val uri = Uri.parse(rawUrl)
        val excluded = setOf("range", "rn", "rbuf", "ump", "srfvp", "alr")
        val builder = uri.buildUpon().clearQuery()
        for (name in uri.queryParameterNames) {
            if (name.lowercase() !in excluded) {
                for (value in uri.getQueryParameters(name)) {
                    builder.appendQueryParameter(name, value)
                }
            }
        }
        return builder.build().toString()
}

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
                    val reqUri = request?.url
                    if (reqUri != null) {
                        val host = (reqUri.host ?: "").lowercase()
                        val path = (reqUri.path ?: "").lowercase()
                        if (host.contains("googlevideo.com") && path.contains("videoplayback")) {
                            val mimeParam = (reqUri.getQueryParameter("mime") ?: "").lowercase()
                            val itag = reqUri.getQueryParameter("itag") ?: ""
                            val vid = activeVideoId
                            if ((mimeParam.startsWith("audio/") || itag in listOf("140", "139", "251", "250", "249")) && vid.isNotEmpty()) {
                                val clen = reqUri.getQueryParameter("clen")?.toLongOrNull() ?: 0L
                                val resolvedMime = if (itag == "140" || itag == "139" || mimeParam.contains("mp4")) "audio/mp4" else "audio/webm"
                                val cleanUrl = stripPlaybackParams(reqUri.toString())
                                val headers = mutableMapOf<String, String>()
                                request.requestHeaders?.forEach { (k, v) ->
                                    if (k.equals("User-Agent", true) ||
                                        k.equals("Origin", true) ||
                                        k.equals("Referer", true) ||
                                        k.equals("Cookie", true)
                                    ) {
                                        headers[k] = v
                                    }
                                }
                                val existing = capturedAudioMap[vid]
                                val shouldStore = existing == null ||
                                    (resolvedMime == "audio/mp4" && existing.mimeType != "audio/mp4") ||
                                    (resolvedMime == existing.mimeType && clen >= existing.clen)
                                if (shouldStore) {
                                    capturedAudioMap[vid] = CapturedAudioStream(
                                        cleanUrl = cleanUrl,
                                        mimeType = resolvedMime,
                                        clen = clen,
                                        headers = headers,
                                        capturedAt = System.currentTimeMillis()
                                    )
                                }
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
if (host != "nuetify.netlify.app" && !host.endsWith(".nuetify.netlify.app")) {
openExternalUri(uri)
return true
}
                    return false
                }
                override fun onPageFinished(view: WebView?, url: String?) {
                    super.onPageFinished(view, url)
                    if (url?.startsWith("https://nuetify.netlify.app") == true) {
                        triedOfflineCacheFallback = false
                        showingFallbackScreen = false
view?.evaluateJavascript("(function(){document.querySelectorAll('[id*=\"netlify\" i],[class*=\"netlify\" i],iframe[src*=\"netlify\" i]').forEach(function(e){e.remove();});})()", null)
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
            webView.loadUrl("https://nuetify.netlify.app/")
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
                append("https://nuetify.netlify.app/")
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

    private data class AudioCandidate(val url: String, val mimeType: String, val userAgent: String, val source: String)
    inner class NativeBridge { 
        @JavascriptInterface
        fun setActiveVideoId(videoId: String) {
            activeVideoId = videoId.trim()
        }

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
    
        private fun extractInnertubeCandidates(videoId: String): List<AudioCandidate> {
            val candidates = mutableListOf<AudioCandidate>()
        val endpoint = "https://" + "www.youtube.com/youtubei/v1/player?prettyPrint=false"
            val clients = listOf(
                JSONObject().apply {
                    put("source", "ANDROID_VR")
                    put("clientId", "28")
                    put("clientVersion", "1.60.19")
                    put("userAgent", "com.google.android.apps.youtube.vr.oculus/1.60.19 (Linux; U; Android 12L; eureka-user Build/SQ3A.220605.009.A1) gzip")
                    put("clientObj", JSONObject().apply {
                        put("clientName", "ANDROID_VR")
                        put("clientVersion", "1.60.19")
                        put("deviceMake", "Oculus")
                        put("deviceModel", "Quest 3")
                        put("osName", "Android")
                        put("osVersion", "12L")
                        put("androidSdkVersion", 32)
                        put("hl", "en")
                        put("gl", "US")
                    })
                },
                JSONObject().apply {
                    put("source", "ANDROID_MUSIC")
                    put("clientId", "21")
                    put("clientVersion", "7.27.52")
                    put("userAgent", "com.google.android.apps.youtube.music/7.27.52 (Linux; U; Android 14) gzip")
                    put("clientObj", JSONObject().apply {
                        put("clientName", "ANDROID_MUSIC")
                        put("clientVersion", "7.27.52")
                        put("osName", "Android")
                        put("osVersion", "14")
                        put("androidSdkVersion", 34)
                        put("hl", "en")
                        put("gl", "US")
                    })
                },
                JSONObject().apply {
                    put("source", "IOS")
                    put("clientId", "5")
                    put("clientVersion", "19.45.4")
                    put("userAgent", "com.google.ios.youtube/19.45.4 (iPhone16,2; U; CPU iOS 18_1_0 like Mac OS X;)")
                    put("clientObj", JSONObject().apply {
                        put("clientName", "IOS")
                        put("clientVersion", "19.45.4")
                        put("deviceMake", "Apple")
                        put("deviceModel", "iPhone16,2")
                        put("osName", "iPhone")
                        put("osVersion", "18.1.0.22B83")
                        put("hl", "en")
                        put("gl", "US")
                    })
                },
                JSONObject().apply {
                    put("source", "ANDROID")
                    put("clientId", "3")
                    put("clientVersion", "19.45.38")
                    put("userAgent", "com.google.android.youtube/19.45.38 (Linux; U; Android 14) gzip")
                    put("clientObj", JSONObject().apply {
                        put("clientName", "ANDROID")
                        put("clientVersion", "19.45.38")
                        put("osName", "Android")
                        put("osVersion", "14")
                        put("androidSdkVersion", 34)
                        put("hl", "en")
                        put("gl", "US")
                    })
                }
            )

            for (cfg in clients) {
                var conn: java.net.HttpURLConnection? = null
                try {
                    val source = cfg.getString("source")
                    val clientId = cfg.getString("clientId")
                    val clientVersion = cfg.getString("clientVersion")
                    val ua = cfg.getString("userAgent")
                    val body = JSONObject().apply {
                        put("videoId", videoId)
                        put("context", JSONObject().put("client", cfg.getJSONObject("clientObj")))
                        put("contentCheckOk", true)
                        put("racyCheckOk", true)
                    }
                    conn = (java.net.URL(endpoint).openConnection() as java.net.HttpURLConnection).apply {
                        requestMethod = "POST"
                        doOutput = true
                        connectTimeout = 8000
                        readTimeout = 10000
                        setRequestProperty("Content-Type", "application/json")
                        setRequestProperty("User-Agent", ua)
                        setRequestProperty("X-YouTube-Client-Name", clientId)
                        setRequestProperty("X-YouTube-Client-Version", clientVersion)
                    }
                    conn.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
                    if (conn.responseCode in 200..299) {
                        val jsonStr = conn.inputStream.bufferedReader().use { it.readText() }
                        val json = JSONObject(jsonStr)
                        val formats = json.optJSONObject("streamingData")?.optJSONArray("adaptiveFormats")
                        if (formats != null) {
                            var bestMp4Url: String? = null
                            var bestMp4Mime = "audio/mp4"
                            var bestMp4Bitrate = -1
                            var bestWebmUrl: String? = null
                            var bestWebmMime = "audio/webm"
                            var bestWebmBitrate = -1
                            for (i in 0 until formats.length()) {
                                val fmt = formats.optJSONObject(i) ?: continue
                                val mime = fmt.optString("mimeType", "")
                                if (!mime.startsWith("audio/")) continue
                                val url = fmt.optString("url", "")
                                if (url.isBlank()) continue
                                val bitrate = fmt.optInt("bitrate", 0)
                                if (mime.contains("audio/mp4", ignoreCase = true) && bitrate > bestMp4Bitrate) {
                                    bestMp4Bitrate = bitrate
                                    bestMp4Url = url
                                    bestMp4Mime = mime
                                } else if (mime.contains("audio/webm", ignoreCase = true) && bitrate > bestWebmBitrate) {
                                    bestWebmBitrate = bitrate
                                    bestWebmUrl = url
                                    bestWebmMime = mime
                                }
                            }
                            if (!bestMp4Url.isNullOrBlank()) {
                                candidates.add(AudioCandidate(bestMp4Url, bestMp4Mime, ua, source))
                            } else if (!bestWebmUrl.isNullOrBlank()) {
                                candidates.add(AudioCandidate(bestWebmUrl, bestWebmMime, ua, source))
                            }
                        }
                    }
                } catch (_: Throwable) {
                } finally {
                    conn?.disconnect()
                }
            }
            return candidates
        }

        private fun extractPublicFallbackCandidates(videoId: String): List<AudioCandidate> {
            val candidates = mutableListOf<AudioCandidate>()
            val chromeUa = "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Mobile Safari/537.36"
            val invidiousHosts = listOf("inv.nadeko.net", "invidious.nerdvpn.de", "yewtu.be")
            for (host in invidiousHosts) {
                var conn: java.net.HttpURLConnection? = null
                try {
                    val apiUrl = "https://$host/api/v1/videos/$videoId"
                    conn = (java.net.URL(apiUrl).openConnection() as java.net.HttpURLConnection).apply {
                        requestMethod = "GET"
                        connectTimeout = 7000
                        readTimeout = 9000
                        setRequestProperty("User-Agent", chromeUa)
                    }
                    if (conn.responseCode in 200..299) {
                        val json = JSONObject(conn.inputStream.bufferedReader().use { it.readText() })
                        val formats = json.optJSONArray("adaptiveFormats")
                        if (formats != null) {
                            var bestMp4Url: String? = null
                            var bestMp4Mime = "audio/mp4"
                            var bestMp4Bitrate = -1
                            var bestWebmUrl: String? = null
                            var bestWebmMime = "audio/webm"
                            var bestWebmBitrate = -1
                            for (i in 0 until formats.length()) {
                                val fmt = formats.optJSONObject(i) ?: continue
                                val type = fmt.optString("type", "")
                                if (!type.startsWith("audio/")) continue
                                val url = fmt.optString("url", "")
                                if (url.isBlank()) continue
                                val bitrate = fmt.optString("bitrate", "0").toIntOrNull() ?: fmt.optInt("bitrate", 0)
                                if (type.contains("audio/mp4", ignoreCase = true) && bitrate > bestMp4Bitrate) {
                                    bestMp4Bitrate = bitrate
                                    bestMp4Url = url
                                    bestMp4Mime = type
                                } else if (type.contains("audio/webm", ignoreCase = true) && bitrate > bestWebmBitrate) {
                                    bestWebmBitrate = bitrate
                                    bestWebmUrl = url
                                    bestWebmMime = type
                                }
                            }
                            if (!bestMp4Url.isNullOrBlank()) {
                                candidates.add(AudioCandidate(bestMp4Url, bestMp4Mime, chromeUa, "invidious:$host"))
                            } else if (!bestWebmUrl.isNullOrBlank()) {
                                candidates.add(AudioCandidate(bestWebmUrl, bestWebmMime, chromeUa, "invidious:$host"))
                            }
                        }
                    }
                } catch (_: Throwable) {
                } finally {
                    conn?.disconnect()
                }
            }

            val pipedHosts = listOf("pipedapi.kavin.rocks", "api.piped.private.coffee")
            for (host in pipedHosts) {
                var conn: java.net.HttpURLConnection? = null
                try {
                    val apiUrl = "https://$host/streams/$videoId"
                    conn = (java.net.URL(apiUrl).openConnection() as java.net.HttpURLConnection).apply {
                        requestMethod = "GET"
                        connectTimeout = 7000
                        readTimeout = 9000
                        setRequestProperty("User-Agent", chromeUa)
                    }
                    if (conn.responseCode in 200..299) {
                        val json = JSONObject(conn.inputStream.bufferedReader().use { it.readText() })
                        val streams = json.optJSONArray("audioStreams")
                        if (streams != null) {
                            var bestMp4Url: String? = null
                            var bestMp4Mime = "audio/mp4"
                            var bestMp4Bitrate = -1
                            var bestOtherUrl: String? = null
                            var bestOtherMime = "audio/webm"
                            var bestOtherBitrate = -1
                            for (i in 0 until streams.length()) {
                                val st = streams.optJSONObject(i) ?: continue
                                val url = st.optString("url", "")
                                if (url.isBlank()) continue
                                val mime = st.optString("mimeType", "audio/mp4")
                                val bitrate = st.optInt("bitrate", 0)
                                if ((mime.contains("mp4", ignoreCase = true) || mime.contains("m4a", ignoreCase = true)) && bitrate > bestMp4Bitrate) {
                                    bestMp4Bitrate = bitrate
                                    bestMp4Url = url
                                    bestMp4Mime = mime
                                } else if (bitrate > bestOtherBitrate) {
                                    bestOtherBitrate = bitrate
                                    bestOtherUrl = url
                                    bestOtherMime = mime
                                }
                            }
                            if (!bestMp4Url.isNullOrBlank()) {
                                candidates.add(AudioCandidate(bestMp4Url, bestMp4Mime, chromeUa, "piped:$host"))
                            } else if (!bestOtherUrl.isNullOrBlank()) {
                                candidates.add(AudioCandidate(bestOtherUrl, bestOtherMime, chromeUa, "piped:$host"))
                            }
                        }
                    }
                } catch (_: Throwable) {
                } finally {
                    conn?.disconnect()
                }
            }
            return candidates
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
                val errors = mutableListOf<String>()
                var downloadedExt = "m4a"
                var downloadedFile: File? = null
                val chromeUa = "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Mobile Safari/537.36"

                fun tryDownloadList(candidates: List<AudioCandidate>): Boolean {
                    for (candidate in candidates) {
                        var conn: java.net.HttpURLConnection? = null
                        try {
                            conn = (java.net.URL(candidate.url).openConnection() as java.net.HttpURLConnection).apply {
                                requestMethod = "GET"
                                setRequestProperty("User-Agent", candidate.userAgent)
                                setRequestProperty("Accept", "*/*")
                                setRequestProperty("Accept-Encoding", "identity")
                                connectTimeout = 15000
                                readTimeout = 45000
                                instanceFollowRedirects = true
                            }
                            val code = conn.responseCode
                            if (code !in 200..299) {
                                errors.add("${candidate.source}:$code")
                                conn.disconnect()
                                continue
                            }
                            val respType = conn.contentType ?: ""
                            if (respType.contains("text/html", ignoreCase = true) || respType.contains("application/json", ignoreCase = true)) {
                                errors.add("${candidate.source}:badtype")
                                conn.disconnect()
                                continue
                            }
                            val contentType = respType.ifBlank { candidate.mimeType }
                            val ext = if (contentType.contains("webm", ignoreCase = true)) "webm" else "m4a"
                            val rawLen = conn.contentLengthLong.let { if (it > 0L) it else conn.contentLength.toLong() }
                            val totalBytes = if (rawLen > 0L) rawLen else maxOf(2_500_000L, durationSec.toLong() * 18_000L)
                            val audioDir = File(filesDir, "offline_audio").apply { mkdirs() }
                            val candidateFile = File(audioDir, "$safeId.$ext")
                            internalFile = candidateFile
                            notifyProgress(10, "downloading", "Mengunduh audio...")
                            conn.inputStream.use { input ->
                                java.io.FileOutputStream(candidateFile).use { output ->
                                    val buf = ByteArray(16384)
                                    var downloaded = 0L
                                    var lastPct = 10
                                    var lastNotifyMs = 0L
                                    while (true) {
                                        val read = input.read(buf)
                                        if (read == -1) break
                                        output.write(buf, 0, read)
                                        downloaded += read
                                        val pct = (10 + ((downloaded * 82L) / totalBytes).toInt()).coerceIn(10, 92)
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
                            if (!candidateFile.exists() || candidateFile.length() <= 10_000L) {
                                candidateFile.delete()
                                errors.add("${candidate.source}:small")
                                continue
                            }
                            downloadedExt = ext
                            downloadedFile = candidateFile
                            return true
                        } catch (e: Exception) {
                            conn?.disconnect()
                            errors.add("${candidate.source}:${e.javaClass.simpleName}")
                            continue
                        }
                    }
                    return false
                }
                notifyProgress(2, "downloading", "Mencari sumber audio...")
                var downloadSucceeded = false; var downloadedMimeType: String? = null
                    val offlineDir = File(filesDir, "offline_audio").apply { mkdirs() }
                    try { val npRes = NewPipeAudioExtractor.downloadAudio(videoId, offlineDir, safeId, durationSec) { pct, msg -> notifyProgress(pct, "downloading", msg) }; downloadedFile = npRes.file; downloadedExt = npRes.ext; downloadedMimeType = npRes.mimeType; downloadSucceeded = true } catch (npErr: Throwable) { errors.add("np:" + (npErr.message?.take(45) ?: npErr.javaClass.simpleName)) }
                    
                var captured = capturedAudioMap[videoId]; if (!downloadSucceeded) {
                if (captured == null) {
                    for (attempt in 0 until 5) {
                        Thread.sleep(500L)
                        captured = capturedAudioMap[videoId]
                        if (captured != null) break
                    }
                }
                if (captured != null) {
                    try {
                        val liveExt = if (captured.mimeType.contains("webm", ignoreCase = true)) "webm" else "m4a"
                        val liveAudioDir = File(filesDir, "offline_audio").apply { mkdirs() }
                        val internalFile = File(liveAudioDir, "$safeId.$liveExt")
                        val chunkSize = 512L * 1024L
                        val totalLen = captured.clen
                        val estTotal = if (totalLen > 0L) totalLen else maxOf(2_500_000L, durationSec.toLong() * 18_000L)
                        var offset = 0L
                        var lastPct = 10
                        var lastNotifyMs = 0L
                        notifyProgress(10, "downloading", "Mengunduh audio...")
                        java.io.FileOutputStream(internalFile).use { output ->
                            val buf = ByteArray(16384)
                            while (totalLen <= 0L || offset < totalLen) {
                                val end = if (totalLen > 0L) minOf(offset + chunkSize - 1L, totalLen - 1L) else (offset + chunkSize - 1L)
                                val sep = if (captured.cleanUrl.contains("?")) "&" else "?"
                                val chunkUrl = "${captured.cleanUrl}${sep}range=$offset-$end"
                                val conn = (URL(chunkUrl).openConnection() as HttpURLConnection).apply {
                                    requestMethod = "GET"
                                    connectTimeout = 15000
                                    readTimeout = 20000
                                    instanceFollowRedirects = true
                                    captured.headers.forEach { (k, v) -> setRequestProperty(k, v) }
                                    setRequestProperty("Accept", "*/*")
                                    setRequestProperty("Accept-Encoding", "identity")
                                }
                                try {
                                    val code = conn.responseCode
                                    if (code == 416) {
                                        break
                                    }
                                    if (code !in 200..299) {
                                        errors.add("live:$code")
                                        break
                                    }
                                    var chunkBytes = 0L
                                    conn.inputStream.use { input ->
                                        while (true) {
                                            val read = input.read(buf)
                                            if (read == -1) break
                                            output.write(buf, 0, read)
                                            chunkBytes += read
                                            offset += read
                                            val pct = (10 + ((offset * 82L) / estTotal).toInt()).coerceIn(10, 92)
                                            val now = System.currentTimeMillis()
                                            if (pct != lastPct && (pct - lastPct >= 2 || now - lastNotifyMs >= 200L || pct == 92)) {
                                                lastPct = pct
                                                lastNotifyMs = now
                                                notifyProgress(pct, "downloading", "Mengunduh... $pct%")
                                            }
                                        }
                                    }
                                    if (chunkBytes == 0L) {
                                        break
                                    }
                                } finally {
                                    conn.disconnect()
                                }
                            }
                            output.flush()
                        }
                        if (internalFile.exists() && internalFile.length() > 10_000L) {
                            downloadedExt = liveExt
                            downloadedFile = internalFile
                            downloadSucceeded = true
                        } else {
                            internalFile.delete()
                            errors.add("live:small")
                        }
                    } catch (e: Exception) {
                        errors.add("live:${e.javaClass.simpleName}")
                    }
                }            }
                var downloadSuccess = downloadSucceeded
                if (!downloadSuccess) {

                downloadSuccess = tryDownloadList(extractInnertubeCandidates(videoId))
                if (!downloadSuccess) {
                    val proxyUrl = "https://" + "nuetify.netlify.app/api/music/download?videoId=" +
                        URLEncoder.encode(videoId, "UTF-8") +
                        "&title=" + URLEncoder.encode(title, "UTF-8") +
                        "&artist=" + URLEncoder.encode(artist, "UTF-8")
                    val fallbackCandidates = extractPublicFallbackCandidates(videoId) +
                        AudioCandidate(proxyUrl, "audio/mp4", chromeUa, "proxy")
                    downloadSuccess = tryDownloadList(fallbackCandidates)
                }
                }
                if (!downloadSuccess || downloadedFile == null) {
                    if (captured == null) {
                        throw IllegalStateException("Putar lagu ini 1-2 detik dulu lalu klik Download")
                    }
                    throw IllegalStateException("Gagal mengunduh (${errors.take(4).joinToString(", ")})")
                }
                val ext = downloadedExt
                val targetFile = downloadedFile!!
                    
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
                    val mimeType = downloadedMimeType ?: if (ext == "webm") "audio/webm" else "audio/mp4"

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
                val tmpFile = File(cacheDir, "$fileName.tmp")
                if (tmpFile.exists()) tmpFile.delete()
                if (outFile.exists()) outFile.delete()
                var bytesRead = 0L
        activeConn.inputStream.use { input ->
            FileOutputStream(tmpFile).use { output ->
                val buffer = ByteArray(16384)
                // var bytesRead = 0L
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
            if (contentLength > 0L && bytesRead < contentLength) {
                tmpFile.delete()
                throw Exception("Unduhan tidak lengkap")
            }
            val header = ByteArray(2)
            val headerRead = tmpFile.inputStream().use { it.read(header) }
            if (headerRead < 2 || header[0] != 0x50.toByte() || header[1] != 0x4B.toByte()) {
                tmpFile.delete()
                throw Exception("File APK tidak valid (header bukan PK)")
            }
            if (!tmpFile.renameTo(outFile)) {
                tmpFile.copyTo(outFile, overwrite = true)
                tmpFile.delete()
            }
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
