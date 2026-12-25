package com.omniverse.superapp

import android.Manifest
import android.annotation.SuppressLint
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.LayoutInflater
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
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.startapp.sdk.ads.banner.Banner
import com.startapp.sdk.ads.banner.BannerListener
import com.startapp.sdk.ads.nativead.NativeAdDetails
import com.startapp.sdk.ads.nativead.NativeAdPreferences
import com.startapp.sdk.ads.nativead.StartAppNativeAd
import com.startapp.sdk.adsbase.Ad
import com.startapp.sdk.adsbase.StartAppAd
import com.startapp.sdk.adsbase.StartAppSDK
import com.startapp.sdk.adsbase.adlisteners.AdDisplayListener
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

    private lateinit var sponsoredAdCard: LinearLayout
    private lateinit var sponsoredIcon: ImageView
    private lateinit var sponsoredTitle: TextView
    private lateinit var sponsoredDesc: TextView
    private lateinit var sponsoredCta: TextView
    private lateinit var startAppBanner: Banner

    private lateinit var sponsoredGetOverlay: LinearLayout
    private lateinit var sponsoredSectionHeader: TextView
    private lateinit var nativeSponsoredList: LinearLayout
    private lateinit var topAndroidList: LinearLayout

    private var adsStarted = false
    private var bannerReady = false
    private var customView: View? = null
    private var customViewCallback: WebChromeClient.CustomViewCallback? = null
    private var isLandscape = false
    private var inGame = false
    private var lastBackPress = 0L
    private var gameOpenTimeMs = 0L

    // Smart Anti-Spam Monetization State (remotely tunable via config.json)
    private var videoInterstitial: StartAppAd? = null
    private var interstitialReady = false
    private var nativeAd: StartAppNativeAd? = null
    private var sponsoredAdsList: List<NativeAdDetails> = emptyList()
    private var currentSponsoredIdx = 0
    private var appStartTimeMs = 0L
    private var lastInterstitialMs = 0L
    private var gamesExitedCount = 0
    private var browseSeconds = 0

    private var cfgWarmupMs = 30_000L
    private var cfgCooldownMs = 75_000L
    private var cfgBrowseSec = 75
    private var cfgExitEvery = 2

    private val uiHandler = Handler(Looper.getMainLooper())
    private val browseTicker = object : Runnable {
        override fun run() {
            if (!inGame) {
                browseSeconds += 5
                val now = System.currentTimeMillis()
                if (browseSeconds >= cfgBrowseSec &&
                    (now - appStartTimeMs) >= cfgWarmupMs &&
                    (now - lastInterstitialMs) >= cfgCooldownMs
                ) {
                    browseSeconds = 0
                    showSmartVideoInterstitial()
                }
                if (sponsoredAdsList.size > 1 && browseSeconds % 25 == 0) {
                    currentSponsoredIdx = (currentSponsoredIdx + 1) % sponsoredAdsList.size
                    bindSponsoredAd(sponsoredAdsList[currentSponsoredIdx])
                } else if (sponsoredAdsList.isEmpty() && browseSeconds % 30 == 0) {
                    loadSponsoredNativeAds()
                }
            }
            uiHandler.postDelayed(this, 5000L)
        }
    }

    private val bundledHomeUrl = "file:///android_asset/index.html"
    private val otaUiUrl = "https://raw.githubusercontent.com/rameshwarkharade001-byte/omniverse-apk/main/ota/ui.html"
    private val customGamesUrl = "https://raw.githubusercontent.com/rameshwarkharade001-byte/omniverse-apk/main/custom-games.json"
    private val remoteConfigUrl = "https://raw.githubusercontent.com/rameshwarkharade001-byte/omniverse-apk/main/config.json"
    private val mobileUA = "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Mobile Safari/537.36"

    private val otaFile: File
        get() = File(filesDir, "ota_ui.html")

    private data class TopAndroidGame(
        val title: String,
        val pkg: String,
        val rating: String,
        val size: String,
        val downloads: String,
        val badgeColor: Int
    )

    private val curatedAndroidGames = listOf(
        TopAndroidGame("Block Blast!", "com.block.juggle", "4.8", "145 MB", "270M+", 0xFFE53935.toInt()),
        TopAndroidGame("Ludo King", "com.ludo.king", "4.4", "92 MB", "1B+", 0xFF1E88E5.toInt()),
        TopAndroidGame("BGMI: Battlegrounds India", "com.pubg.imobile", "4.5", "1.1 GB", "100M+", 0xFFFF8F00.toInt()),
        TopAndroidGame("Indian Bikes Driving 3D", "com.Rohit.IndianBikes", "4.4", "130 MB", "100M+", 0xFF43A047.toInt()),
        TopAndroidGame("Roblox", "com.roblox.client", "4.5", "185 MB", "1B+", 0xFF3949AB.toInt()),
        TopAndroidGame("Carrom Pool: Disc Game", "com.miniclip.carrom", "4.5", "125 MB", "500M+", 0xFF8D6E63.toInt()),
        TopAndroidGame("Subway Surfers", "com.kiloo.subwaysurf", "4.6", "175 MB", "1B+", 0xFF8E24AA.toInt()),
        TopAndroidGame("Free Fire MAX", "com.dts.freefiremax", "4.4", "620 MB", "500M+", 0xFFD84315.toInt())
    )

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        appStartTimeMs = System.currentTimeMillis()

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
        startAppBanner = findViewById(R.id.startAppBanner)

        sponsoredGetOverlay = findViewById(R.id.sponsoredGetOverlay)
        sponsoredSectionHeader = findViewById(R.id.sponsoredSectionHeader)
        nativeSponsoredList = findViewById(R.id.nativeSponsoredList)
        topAndroidList = findViewById(R.id.topAndroidList)

        findViewById<TextView>(R.id.btnCloseGetOverlay).setOnClickListener {
            sponsoredGetOverlay.visibility = View.GONE
        }
        populateTopAndroidGamesList()

        // Initialize Start.io 5.x SDK AFTER views are bound (App ID: 211284057)
        try {
            StartAppSDK.initParams(applicationContext, "211284057")
                .setReturnAdsEnabled(false)
                .setCallback {
                    runOnUiThread { startAdsOnce() }
                }
                .init()
        } catch (_: Exception) {}
        uiHandler.postDelayed({ startAdsOnce() }, 1800L)

        setupWebView()
        setupAssistBar()
        setupBackHandler()
        setupDailyNotifications()

        loadHomePage()
        checkOtaUpdateInBackground()
        fetchRemoteConfigInBackground()
        uiHandler.postDelayed(browseTicker, 5000L)
    }

    override fun onDestroy() {
        uiHandler.removeCallbacks(browseTicker)
        super.onDestroy()
    }

    private fun setupDailyNotifications() {
        DailyGameNotificationReceiver.scheduleDaily(this)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val prefs = getSharedPreferences("omniverse_prefs", MODE_PRIVATE)
            val asked = prefs.getBoolean("notif_asked_v14", false)
            if (!asked && ContextCompat.checkSelfPermission(
                    this,
                    Manifest.permission.POST_NOTIFICATIONS
                ) != PackageManager.PERMISSION_GRANTED
            ) {
                prefs.edit().putBoolean("notif_asked_v14", true).apply()
                uiHandler.postDelayed({
                    ActivityCompat.requestPermissions(
                        this,
                        arrayOf(Manifest.permission.POST_NOTIFICATIONS),
                        1409
                    )
                }, 2500L)
            }
        }
    }

    private fun startAdsOnce() {
        if (adsStarted) return
        adsStarted = true
        setupStartIoAds()
    }

    private fun updateBottomAdVisibility() {
        if (inGame) {
            sponsoredAdCard.visibility = View.GONE
            startAppBanner.visibility = View.GONE
        } else if (sponsoredAdsList.isNotEmpty()) {
            sponsoredAdCard.visibility = View.VISIBLE
            startAppBanner.visibility = View.GONE
        } else if (bannerReady) {
            sponsoredAdCard.visibility = View.GONE
            startAppBanner.visibility = View.VISIBLE
        } else {
            // Zero empty black strip when no ad is filled!
            sponsoredAdCard.visibility = View.GONE
            startAppBanner.visibility = View.GONE
        }
    }

    private fun setupStartIoAds() {
        try {
            updateBottomAdVisibility()
            setupBannerWithListener()
            preloadVideoInterstitial()
            loadSponsoredNativeAds()
        } catch (_: Exception) {}
    }

    private fun setupBannerWithListener() {
        try {
            startAppBanner.setBannerListener(object : BannerListener {
                override fun onReceiveAd(banner: View?) {
                    bannerReady = true
                    runOnUiThread { updateBottomAdVisibility() }
                }

                override fun onFailedToReceiveAd(banner: View?) {
                    bannerReady = false
                    runOnUiThread { updateBottomAdVisibility() }
                }

                override fun onImpression(banner: View?) {}
                override fun onClick(banner: View?) {}
            })
            startAppBanner.loadAd()
        } catch (_: Exception) {}
    }

    private fun preloadVideoInterstitial() {
        try {
            interstitialReady = false
            val adObj = StartAppAd(this)
            videoInterstitial = adObj
            adObj.loadAd(StartAppAd.AdMode.VIDEO, object : AdEventListener {
                override fun onReceiveAd(ad: Ad) {
                    interstitialReady = true
                }

                override fun onFailedToReceiveAd(ad: Ad?) {
                    // Fallback to standard 5-10s skippable fullscreen interstitial
                    try {
                        adObj.loadAd(StartAppAd.AdMode.AUTOMATIC, object : AdEventListener {
                            override fun onReceiveAd(a: Ad) { interstitialReady = true }
                            override fun onFailedToReceiveAd(a: Ad?) { interstitialReady = false }
                        })
                    } catch (_: Exception) {}
                }
            })
        } catch (_: Exception) {}
    }

    private fun showSmartVideoInterstitial() {
        try {
            val now = System.currentTimeMillis()
            if ((now - appStartTimeMs) < cfgWarmupMs) return
            if ((now - lastInterstitialMs) < cfgCooldownMs) return
            val ad = videoInterstitial ?: run {
                preloadVideoInterstitial()
                return
            }
            if (interstitialReady) {
                interstitialReady = false
                lastInterstitialMs = now
                ad.showAd(object : AdDisplayListener {
                    override fun adHidden(a: Ad) {
                        preloadVideoInterstitial()
                    }
                    override fun adDisplayed(a: Ad) {}
                    override fun adClicked(a: Ad) {}
                    override fun adNotDisplayed(a: Ad) {
                        preloadVideoInterstitial()
                    }
                })
            } else {
                preloadVideoInterstitial()
            }
        } catch (_: Exception) {}
    }

    private fun loadSponsoredNativeAds() {
        try {
            val prefs = NativeAdPreferences().apply {
                setAdsNumber(8)
                setAutoBitmapDownload(true)
            }
            val nAd = StartAppNativeAd(applicationContext)
            nativeAd = nAd
            nAd.setPreferences(prefs)
            nAd.loadAd(object : AdEventListener {
                override fun onReceiveAd(ad: Ad) {
                    val list = nAd.nativeAds
                    if (!list.isNullOrEmpty()) {
                        sponsoredAdsList = list
                        currentSponsoredIdx = 0
                        runOnUiThread {
                            if (!inGame) bindSponsoredAd(sponsoredAdsList[0])
                            populateNativeSponsoredGetList()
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
            val cta = ad.callToAction
            sponsoredCta.text = if (!cta.isNullOrBlank()) cta.uppercase() else "GET"
            val bmp = ad.imageBitmap
            if (bmp != null) {
                sponsoredIcon.setImageBitmap(bmp)
            }
            updateBottomAdVisibility()
            ad.registerViewForInteraction(sponsoredAdCard)
        } catch (_: Exception) {}
    }

    private fun populateNativeSponsoredGetList() {
        try {
            nativeSponsoredList.removeAllViews()
            if (sponsoredAdsList.isEmpty()) {
                sponsoredSectionHeader.visibility = View.GONE
                return
            }
            sponsoredSectionHeader.visibility = View.VISIBLE
            val inflater = LayoutInflater.from(this)
            for (ad in sponsoredAdsList) {
                val row = inflater.inflate(R.layout.item_get_game, nativeSponsoredList, false)
                val icon = row.findViewById<ImageView>(R.id.getItemIcon)
                val badge = row.findViewById<TextView>(R.id.getItemAdBadge)
                val title = row.findViewById<TextView>(R.id.getItemTitle)
                val meta = row.findViewById<TextView>(R.id.getItemMeta)
                val btn = row.findViewById<TextView>(R.id.getItemBtn)

                badge.visibility = View.VISIBLE
                title.text = ad.title ?: "Sponsored Game"
                val ratingStr = if (ad.rating > 0f) "★ ${String.format("%.1f", ad.rating)} • " else "★ 4.6 • "
                meta.text = "${ratingStr}${ad.category ?: "Free Install"}"
                btn.text = if (!ad.callToAction.isNullOrBlank() && ad.callToAction.length <= 8) ad.callToAction else "Get"
                ad.imageBitmap?.let { icon.setImageBitmap(it) }

                // Register with Start.io SDK so every impression & install is officially tracked & paid
                ad.registerViewForInteraction(row)
                nativeSponsoredList.addView(row)
            }
        } catch (_: Exception) {}
    }

    private fun populateTopAndroidGamesList() {
        topAndroidList.removeAllViews()
        val inflater = LayoutInflater.from(this)
        for (game in curatedAndroidGames) {
            val row = inflater.inflate(R.layout.item_get_game, topAndroidList, false)
            val icon = row.findViewById<ImageView>(R.id.getItemIcon)
            val title = row.findViewById<TextView>(R.id.getItemTitle)
            val meta = row.findViewById<TextView>(R.id.getItemMeta)
            val btn = row.findViewById<TextView>(R.id.getItemBtn)

            val bg = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = 24f
                setColor(game.badgeColor)
            }
            icon.background = bg
            icon.setImageResource(R.mipmap.ic_launcher)

            title.text = game.title
            meta.text = "★ ${game.rating} | ${game.size} | ↓ ${game.downloads}"
            btn.text = "Get"

            val openPlayStore = View.OnClickListener {
                openPlayStoreListing(game.pkg)
            }
            row.setOnClickListener(openPlayStore)
            btn.setOnClickListener(openPlayStore)
            topAndroidList.addView(row)
        }
    }

    private fun openPlayStoreListing(packageName: String) {
        try {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=$packageName")))
        } catch (_: Exception) {
            try {
                startActivity(
                    Intent(
                        Intent.ACTION_VIEW,
                        Uri.parse("https://play.google.com/store/apps/details?id=$packageName")
                    )
                )
            } catch (_: Exception) {
                Toast.makeText(this, "Unable to open Google Play", Toast.LENGTH_SHORT).show()
            }
        }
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

    private fun fetchRemoteConfigInBackground() {
        thread {
            try {
                val raw = fetchUrlText("$remoteConfigUrl?t=${System.currentTimeMillis()}") ?: return@thread
                val obj = JSONObject(raw)
                cfgWarmupMs = (obj.optInt("interstitialWarmupSec", 30).coerceIn(15, 180)) * 1000L
                cfgCooldownMs = (obj.optInt("interstitialCooldownSec", 75).coerceIn(45, 300)) * 1000L
                cfgBrowseSec = obj.optInt("browseAdSec", 75).coerceIn(45, 240)
                cfgExitEvery = obj.optInt("exitAdEvery", 2).coerceIn(1, 5)
                val safeJs = JSONObject.quote(raw)
                runOnUiThread {
                    webView.evaluateJavascript("window.onRemoteConfig && window.onRemoteConfig($safeJs);", null)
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
                updateBottomAdVisibility()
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
        val playedDurationMs = if (gameOpenTimeMs > 0L) System.currentTimeMillis() - gameOpenTimeMs else 0L
        inGame = false
        browseSeconds = 0
        assistActions.visibility = View.GONE
        setImmersiveFullscreen(false)
        isLandscape = false
        requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
        loadHomePage()

        gamesExitedCount++
        if (gamesExitedCount % cfgExitEvery == 0 || playedDurationMs >= 60_000L) {
            uiHandler.postDelayed({ showSmartVideoInterstitial() }, 350L)
        }
    }

    private fun setupBackHandler() {
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (customView != null) {
                    webView.webChromeClient?.onHideCustomView()
                } else if (sponsoredGetOverlay.visibility == View.VISIBLE) {
                    sponsoredGetOverlay.visibility = View.GONE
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
                gameOpenTimeMs = System.currentTimeMillis()
                browseSeconds = 0
                sponsoredGetOverlay.visibility = View.GONE
                updateBottomAdVisibility()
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
        fun openGetGamesPanel() {
            runOnUiThread {
                if (sponsoredAdsList.isEmpty()) {
                    loadSponsoredNativeAds()
                } else {
                    populateNativeSponsoredGetList()
                }
                sponsoredGetOverlay.visibility = View.VISIBLE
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
