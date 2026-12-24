package com.omniverse.superapp

import android.annotation.SuppressLint
import android.content.Intent
import android.content.pm.ActivityInfo
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.View
import android.view.WindowManager
import android.webkit.*
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.startapp.sdk.ads.nativead.NativeAdDetails
import com.startapp.sdk.ads.nativead.NativeAdPreferences
import com.startapp.sdk.ads.nativead.StartAppNativeAd
import com.startapp.sdk.adsbase.Ad
import com.startapp.sdk.adsbase.StartAppAd
import com.startapp.sdk.adsbase.StartAppSDK
import com.startapp.sdk.adsbase.adlisteners.AdEventListener
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import kotlin.concurrent.thread

class MainActivity : AppCompatActivity() {

    private lateinit var webView: WebView
    private lateinit var assistBar: LinearLayout
    private lateinit var assistActions: LinearLayout
    private lateinit var progressBar: ProgressBar
    private lateinit var fullscreenContainer: FrameLayout

    // Native Sponsored Games Ad Card Views
    private lateinit var sponsoredAdCard: LinearLayout
    private lateinit var sponsoredIcon: ImageView
    private lateinit var sponsoredTitle: TextView
    private lateinit var sponsoredDesc: TextView
    private lateinit var sponsoredCta: TextView

    private var customView: View? = null
    private var customViewCallback: WebChromeClient.CustomViewCallback? = null
    private var isLandscape = false
    private var inGame = false
    private var lastBackPress = 0L

    // Smart Anti-Spam Monetization State
    private var videoInterstitial: StartAppAd? = null
    private var nativeAd: StartAppNativeAd? = null
    private var sponsoredAdsList: List<NativeAdDetails> = emptyList()
    private var currentSponsoredIdx = 0
    private var appStartTimeMs = 0L
    private var lastInterstitialMs = 0L
    private var gamesExitedCount = 0
    private var browseSeconds = 0

    private val uiHandler = Handler(Looper.getMainLooper())
    private val browseTicker = object : Runnable {
        override fun run() {
            if (!inGame) {
                browseSeconds += 5
                // If user scrolls/browses for 75s without launching a game, show 1 clean Video/Interstitial ad (120s cooldown)
                val now = System.currentTimeMillis()
                if (browseSeconds >= 75 && (now - appStartTimeMs) >= 45_000L && (now - lastInterstitialMs) >= 120_000L) {
                    browseSeconds = 0
                    showSmartVideoInterstitial()
                }
                // Rotate sponsored native game every 25s for fresh impressions
                if (sponsoredAdsList.size > 1 && browseSeconds % 25 == 0) {
                    currentSponsoredIdx = (currentSponsoredIdx + 1) % sponsoredAdsList.size
                    bindSponsoredAd(sponsoredAdsList[currentSponsoredIdx])
                }
            }
            uiHandler.postDelayed(this, 5000L)
        }
    }

    private val bundledHomeUrl = "file:///android_asset/index.html"
    private val otaUiUrl = "https://raw.githubusercontent.com/rameshwarkharade001-byte/omniverse-apk/main/ota/ui.html"
    private val customGamesUrl = "https://raw.githubusercontent.com/rameshwarkharade001-byte/omniverse-apk/main/custom-games.json"
    private val mobileUA = "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Mobile Safari/537.36"

    private val otaFile: File
        get() = File(filesDir, "ota_ui.html")

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        appStartTimeMs = System.currentTimeMillis()

        // Initialize Start.io Monetization SDK (App ID: 211284057)
        try {
            StartAppSDK.init(this, "211284057", false)
            StartAppAd.disableSplash()
        } catch (_: Exception) {}

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            window.attributes.layoutInDisplayCutoutMode =
                WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        }

        setContentView(R.layout.activity_main)

        webView = findViewById(R.id.webView)
        assistBar = findViewById(R.id.assistBar)
        assistActions = findViewById(R.id.assistActions)
        progressBar = findViewById(R.id.progressBar)
        fullscreenContainer = findViewById(R.id.fullscreenContainer)

        sponsoredAdCard = findViewById(R.id.sponsoredAdCard)
        sponsoredIcon = findViewById(R.id.sponsoredIcon)
        sponsoredTitle = findViewById(R.id.sponsoredTitle)
        sponsoredDesc = findViewById(R.id.sponsoredDesc)
        sponsoredCta = findViewById(R.id.sponsoredCta)

        setupWebView()
        setupAssistBar()
        setupBackHandler()
        setupStartIoAds()

        loadHomePage()
        checkOtaUpdateInBackground()
        uiHandler.postDelayed(browseTicker, 5000L)
    }

    override fun onDestroy() {
        uiHandler.removeCallbacks(browseTicker)
        super.onDestroy()
    }

    private fun setupStartIoAds() {
        try {
            videoInterstitial = StartAppAd(this)
            preloadVideoInterstitial()
            loadSponsoredNativeAds()
        } catch (_: Exception) {}
    }

    private fun preloadVideoInterstitial() {
        try {
            videoInterstitial?.loadAd(StartAppAd.AdMode.VIDEO, object : AdEventListener {
                override fun onReceiveAd(ad: Ad) {}
                override fun onFailedToReceiveAd(ad: Ad?) {
                    // Fallback to standard closeable fullscreen interstitial if no video available
                    try { videoInterstitial?.loadAd(StartAppAd.AdMode.AUTOMATIC) } catch (_: Exception) {}
                }
            })
        } catch (_: Exception) {}
    }

    private fun showSmartVideoInterstitial() {
        try {
            val now = System.currentTimeMillis()
            if ((now - appStartTimeMs) < 45_000L) return
            if ((now - lastInterstitialMs) < 60_000L) return
            val ad = videoInterstitial ?: return
            if (ad.isReady) {
                lastInterstitialMs = now
                ad.showAd()
                preloadVideoInterstitial()
            } else {
                preloadVideoInterstitial()
            }
        } catch (_: Exception) {}
    }

    private fun loadSponsoredNativeAds() {
        try {
            val nAd = StartAppNativeAd(this)
            nativeAd = nAd
            val prefs = NativeAdPreferences()
                .setAdsNumber(5)
                .setAutoBitmapDownload(false)
                .setPrimaryImageSize(2)
            nAd.loadAd(prefs, object : AdEventListener {
                override fun onReceiveAd(ad: Ad) {
                    val list = nAd.nativeAds
                    if (!list.isNullOrEmpty()) {
                        sponsoredAdsList = list
                        currentSponsoredIdx = 0
                        runOnUiThread {
                            if (!inGame) bindSponsoredAd(sponsoredAdsList[0])
                        }
                    }
                }
                override fun onFailedToReceiveAd(ad: Ad?) {}
            })
        } catch (_: Exception) {}
    }

    private fun bindSponsoredAd(ad: NativeAdDetails) {
        try {
            sponsoredTitle.text = ad.title ?: "Featured Game"
            val ratingTxt = if (ad.rating > 0f) "★ ${String.format("%.1f", ad.rating)} • " else ""
            sponsoredDesc.text = "${ratingTxt}${ad.description ?: "Sponsored Game"}"
            sponsoredCta.text = if (!ad.callToAction.isNullOrBlank()) ad.callToAction.uppercase() else "INSTALL"
            sponsoredAdCard.visibility = if (inGame) View.GONE else View.VISIBLE

            // Register native view with Start.io for real Impression (eCPM) + Install (CPI) tracking
            ad.registerViewForInteraction(sponsoredAdCard)

            val imgUrl = ad.imageUrl
            if (!imgUrl.isNullOrBlank()) {
                thread {
                    try {
                        val bmp = BitmapFactory.decodeStream(URL(imgUrl).openStream())
                        if (bmp != null) {
                            runOnUiThread { sponsoredIcon.setImageBitmap(bmp) }
                        }
                    } catch (_: Exception) {}
                }
            }
        } catch (_: Exception) {}
    }

    private fun extractUiVersion(html: String): Int {
        val m = Regex("OMNIVERSE_UI_VERSION:\\s*(\\d+)").find(html)
        return m?.groupValues?.getOrNull(1)?.toIntOrNull() ?: 0
    }

    private fun getActiveHomeUrl(): String {
        return try {
            val bundledHtml = assets.open("index.html").bufferedReader().use { it.readText() }
            val bundledVer = extractUiVersion(bundledHtml)
            if (otaFile.exists() && otaFile.length() > 3000) {
                val cachedHtml = otaFile.readText()
                val cachedVer = extractUiVersion(cachedHtml)
                if (cachedVer >= bundledVer && cachedHtml.contains("<!DOCTYPE html>", ignoreCase = true)) {
                    return otaFile.toURI().toString()
                }
            }
            bundledHomeUrl
        } catch (e: Exception) {
            bundledHomeUrl
        }
    }

    private fun loadHomePage() {
        webView.loadUrl(getActiveHomeUrl())
    }

    private fun checkOtaUpdateInBackground() {
        thread {
            try {
                val remoteHtml = fetchUrlText("$otaUiUrl?t=${System.currentTimeMillis()}") ?: return@thread
                if (!remoteHtml.contains("<!DOCTYPE html>", ignoreCase = true)) return@thread
                val remoteVer = extractUiVersion(remoteHtml)
                if (remoteVer <= 0) return@thread

                val bundledVer = try {
                    extractUiVersion(assets.open("index.html").bufferedReader().use { it.readText() })
                } catch (e: Exception) { 0 }

                val currentCachedVer = if (otaFile.exists()) {
                    try { extractUiVersion(otaFile.readText()) } catch (e: Exception) { 0 }
                } else 0

                val activeVer = maxOf(bundledVer, currentCachedVer)
                if (remoteVer > activeVer) {
                    otaFile.writeText(remoteHtml)
                    runOnUiThread {
                        if (!inGame) {
                            webView.evaluateJavascript("window.onOtaUpdateReady && window.onOtaUpdateReady($remoteVer);", null)
                        }
                    }
                }
            } catch (_: Exception) {}
        }
    }

    private fun setImmersiveFullscreen(enabled: Boolean) {
        WindowCompat.setDecorFitsSystemWindows(window, !enabled)
        val controller = WindowInsetsControllerCompat(window, window.decorView)
        if (enabled) {
            controller.hide(WindowInsetsCompat.Type.systemBars())
            controller.systemBarsBehavior =
                WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        } else {
            controller.show(WindowInsetsCompat.Type.systemBars())
        }
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun setupWebView() {
        webView.setBackgroundColor(Color.BLACK)
        val s = webView.settings
        s.javaScriptEnabled = true
        s.domStorageEnabled = true
        s.databaseEnabled = true
        s.allowFileAccess = true
        s.allowContentAccess = true
        s.mediaPlaybackRequiresUserGesture = false
        s.useWideViewPort = true
        s.loadWithOverviewMode = true
        s.mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
        s.cacheMode = WebSettings.LOAD_DEFAULT
        s.userAgentString = mobileUA

        val cm = CookieManager.getInstance()
        cm.setAcceptCookie(true)
        cm.setAcceptThirdPartyCookies(webView, true)

        webView.addJavascriptInterface(GameBridge(), "OmniverseGames")

        webView.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                val url = request?.url?.toString() ?: return false
                if (url.startsWith("http://") || url.startsWith("https://") || url.startsWith("file://")) {
                    return false
                }
                return try {
                    startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
                    true
                } catch (e: Exception) {
                    true
                }
            }

            override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                val isHome = url == null || url.startsWith("file://")
                inGame = !isHome
                assistBar.visibility = if (isHome) View.GONE else View.VISIBLE
                assistActions.visibility = View.GONE
                progressBar.visibility = if (isHome) View.GONE else View.VISIBLE
                sponsoredAdCard.visibility = if (isHome && sponsoredAdsList.isNotEmpty()) View.VISIBLE else View.GONE
                setImmersiveFullscreen(!isHome)
                if (isHome) {
                    isLandscape = false
                    requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
                }
            }

            override fun onPageFinished(view: WebView?, url: String?) {
                progressBar.visibility = View.GONE
                CookieManager.getInstance().flush()
            }

            override fun onReceivedError(
                view: WebView?,
                request: WebResourceRequest?,
                error: WebResourceError?
            ) {
                if (request?.isForMainFrame == true && inGame) {
                    runOnUiThread {
                        Toast.makeText(this@MainActivity, "No internet! Returning to Home.", Toast.LENGTH_SHORT).show()
                        goHome()
                    }
                }
            }
        }

        webView.webChromeClient = object : WebChromeClient() {
            override fun onProgressChanged(view: WebView?, newProgress: Int) {
                progressBar.progress = newProgress
                if (newProgress >= 100) progressBar.visibility = View.GONE
            }

            override fun onShowCustomView(view: View?, callback: CustomViewCallback?) {
                if (customView != null) {
                    callback?.onCustomViewHidden()
                    return
                }
                customView = view
                customViewCallback = callback
                fullscreenContainer.addView(view)
                fullscreenContainer.visibility = View.VISIBLE
                setImmersiveFullscreen(true)
            }

            override fun onHideCustomView() {
                fullscreenContainer.removeAllViews()
                fullscreenContainer.visibility = View.GONE
                customViewCallback?.onCustomViewHidden()
                customView = null
            }
        }
    }

    private fun setupAssistBar() {
        findViewById<TextView>(R.id.btnAssistToggle).setOnClickListener {
            assistActions.visibility =
                if (assistActions.visibility == View.VISIBLE) View.GONE else View.VISIBLE
        }
        findViewById<TextView>(R.id.btnHome).setOnClickListener { goHome() }
        findViewById<TextView>(R.id.btnReload).setOnClickListener {
            assistActions.visibility = View.GONE
            webView.reload()
        }
        findViewById<TextView>(R.id.btnRotate).setOnClickListener {
            assistActions.visibility = View.GONE
            isLandscape = !isLandscape
            requestedOrientation = if (isLandscape) {
                ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            } else {
                ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
            }
        }
    }

    private fun goHome() {
        inGame = false
        browseSeconds = 0
        assistActions.visibility = View.GONE
        setImmersiveFullscreen(false)
        isLandscape = false
        requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
        loadHomePage()

        gamesExitedCount++
        if (gamesExitedCount % 2 == 0) {
            uiHandler.postDelayed({ showSmartVideoInterstitial() }, 350L)
        }
    }

    private fun setupBackHandler() {
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (customView != null) {
                    webView.webChromeClient?.onHideCustomView()
                } else if (inGame) {
                    val now = System.currentTimeMillis()
                    if (now - lastBackPress < 1800) {
                        goHome()
                    } else {
                        lastBackPress = now
                        assistActions.visibility = View.VISIBLE
                        Toast.makeText(this@MainActivity, "Press Back again or tap EXIT", Toast.LENGTH_SHORT).show()
                    }
                } else {
                    isEnabled = false
                    onBackPressedDispatcher.onBackPressed()
                }
            }
        })
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus && inGame) {
            setImmersiveFullscreen(true)
        }
    }

    private fun fetchUrlText(urlStr: String): String? {
        return try {
            val conn = URL(urlStr).openConnection() as HttpURLConnection
            conn.connectTimeout = 9000
            conn.readTimeout = 9000
            conn.setRequestProperty("User-Agent", mobileUA)
            if (conn.responseCode == 200) {
                conn.inputStream.bufferedReader().use { it.readText() }
            } else null
        } catch (e: Exception) {
            null
        }
    }

    inner class GameBridge {
        @JavascriptInterface
        fun openGame(name: String, url: String, landscape: Boolean) {
            runOnUiThread {
                inGame = true
                browseSeconds = 0
                sponsoredAdCard.visibility = View.GONE
                setImmersiveFullscreen(true)
                if (landscape) {
                    isLandscape = true
                    requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
                } else {
                    isLandscape = false
                    requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
                }
                webView.loadUrl(url)
            }
        }

        @JavascriptInterface
        fun shareApp(text: String) {
            runOnUiThread {
                try {
                    val shareIntent = Intent(Intent.ACTION_SEND).apply {
                        type = "text/plain"
                        putExtra(Intent.EXTRA_SUBJECT, "OMNIVERSE GAMES")
                        putExtra(Intent.EXTRA_TEXT, text)
                    }
                    startActivity(Intent.createChooser(shareIntent, "Share OMNIVERSE GAMES"))
                } catch (_: Exception) {
                    Toast.makeText(this@MainActivity, "Unable to open share menu", Toast.LENGTH_SHORT).show()
                }
            }
        }

        @JavascriptInterface
        fun applyOtaUpdate() {
            runOnUiThread {
                loadHomePage()
                Toast.makeText(this@MainActivity, "OMNIVERSE Updated!", Toast.LENGTH_SHORT).show()
            }
        }

        @JavascriptInterface
        fun fetchCustomGames() {
            thread {
                val raw = fetchUrlText("$customGamesUrl?t=${System.currentTimeMillis()}")
                if (!raw.isNullOrBlank()) {
                    val safeJs = JSONObject.quote(raw)
                    runOnUiThread {
                        webView.evaluateJavascript("window.onCustomGames && window.onCustomGames($safeJs);", null)
                    }
                }
            }
        }

        @JavascriptInterface
        fun fetchCatalogBatch(source: String, category: String, page: Int, popularity: String) {
            thread {
                val urlStr = if (source == "gamepix") {
                    val offset = (page - 1) * 96
                    "https://games.gamepix.com/games?sid=1&order=q&limit=96&offset=$offset"
                } else {
                    val catEnc = URLEncoder.encode(category, "UTF-8")
                    val popEnc = URLEncoder.encode(popularity, "UTF-8")
                    "https://gamemonetize.com/rssfeed.php?format=json&category=$catEnc&type=mobile&popularity=$popEnc&company=All&amount=120&page=$page"
                }
                val raw = fetchUrlText(urlStr)
                if (!raw.isNullOrBlank()) {
                    val safeJs = JSONObject.quote(raw)
                    val safeSrc = JSONObject.quote(source)
                    runOnUiThread {
                        webView.evaluateJavascript("window.onNativeBatch && window.onNativeBatch($safeJs, $safeSrc, $page);", null)
                    }
                } else {
                    runOnUiThread {
                        webView.evaluateJavascript("window.onNativeBatchError && window.onNativeBatchError();", null)
                    }
                }
            }
        }

        @JavascriptInterface
        fun searchCloudGames(query: String) {
            thread {
                val qEnc = URLEncoder.encode(query.trim(), "UTF-8")
                val gmUrl = "https://gamemonetize.com/rssfeed.php?format=json&category=All&type=mobile&popularity=mostplayed&company=All&amount=80&name=$qEnc"
                val raw = fetchUrlText(gmUrl)
                val safeQ = JSONObject.quote(query)
                if (!raw.isNullOrBlank()) {
                    val safeJs = JSONObject.quote(raw)
                    runOnUiThread {
                        webView.evaluateJavascript("window.onNativeSearchResult && window.onNativeSearchResult($safeQ, $safeJs);", null)
                    }
                } else {
                    runOnUiThread {
                        webView.evaluateJavascript("window.onNativeSearchError && window.onNativeSearchError($safeQ);", null)
                    }
                }
            }
        }
    }
}
