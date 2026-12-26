package com.omniverse.superapp

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.media.MediaPlayer
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.text.Editable
import android.text.TextWatcher
import android.util.LruCache
import android.view.animation.DecelerateInterpolator
import android.view.animation.OvershootInterpolator
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import java.io.ByteArrayInputStream
import java.io.FileOutputStream
import java.util.concurrent.Executors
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
    private lateinit var topAndroidHeader: TextView
    private lateinit var dynamicPlaySearchContainer: LinearLayout
    private lateinit var getGamesSearchInput: EditText
    private lateinit var btnClearGetSearch: TextView
    private lateinit var splashOverlay: FrameLayout
    private lateinit var splashRingOuter: View
    private lateinit var splashGlowRing: View
    private lateinit var splashAccentLine: View
    private lateinit var splashLogo: ImageView
    private lateinit var splashTitle: TextView
    private lateinit var splashSubtitle: TextView

    private val iconExecutor = Executors.newFixedThreadPool(4)
    private val iconMemoryCache = LruCache<String, Bitmap>(48)
    private val iconInFlight = mutableSetOf<String>()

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
        val badgeColor: Int,
        val tags: String = ""
    )

    private val curatedAndroidGames = listOf(
        TopAndroidGame("BGMI: Battlegrounds India", "com.pubg.imobile", "4.5", "1.1 GB", "100M+", 0xFFFF8F00.toInt(), "pubg battle royale shooting action"),
        TopAndroidGame("Free Fire MAX", "com.dts.freefiremax", "4.4", "620 MB", "500M+", 0xFFD84315.toInt(), "garena ff battle royale shooting action"),
        TopAndroidGame("Subway Surfers", "com.kiloo.subwaysurf", "4.6", "175 MB", "1B+", 0xFF8E24AA.toInt(), "runner endless arcade"),
        TopAndroidGame("Ludo King", "com.ludo.king", "4.4", "92 MB", "1B+", 0xFF1E88E5.toInt(), "board multiplayer family"),
        TopAndroidGame("Indian Bikes Driving 3D", "com.Rohit.IndianBikes", "4.4", "130 MB", "100M+", 0xFF43A047.toInt(), "bike car driving open world gta"),
        TopAndroidGame("Call of Duty: Mobile", "com.activision.callofduty.shooter", "4.5", "2.4 GB", "100M+", 0xFF455A64.toInt(), "cod fps shooting multiplayer action"),
        TopAndroidGame("Roblox", "com.roblox.client", "4.5", "185 MB", "1B+", 0xFF3949AB.toInt(), "sandbox multiplayer adventure"),
        TopAndroidGame("Clash of Clans", "com.supercell.clashofclans", "4.6", "340 MB", "500M+", 0xFFF57C00.toInt(), "coc strategy base war"),
        TopAndroidGame("Asphalt Legends Unite", "com.gameloft.android.ANMP.GloftA9HM", "4.5", "2.8 GB", "100M+", 0xFFD81B60.toInt(), "car racing speed drift"),
        TopAndroidGame("Hill Climb Racing", "com.fingersoft.hillclimb", "4.5", "88 MB", "1B+", 0xFFC62828.toInt(), "car racing physics offline"),
        TopAndroidGame("Carrom Pool: Disc Game", "com.miniclip.carrom", "4.5", "125 MB", "500M+", 0xFF8D6E63.toInt(), "board strike multiplayer"),
        TopAndroidGame("Block Blast!", "com.block.juggle", "4.8", "145 MB", "270M+", 0xFFE53935.toInt(), "puzzle brain offline"),
        TopAndroidGame("Real Cricket 24", "com.nautilus.realcricket", "4.4", "890 MB", "50M+", 0xFF00897B.toInt(), "cricket sports ipl bat"),
        TopAndroidGame("8 Ball Pool", "com.miniclip.eightballpool", "4.5", "105 MB", "1B+", 0xFF1565C0.toInt(), "billiards pool sports multiplayer"),
        TopAndroidGame("Shadow Fight 2", "com.nekki.shadowfight", "4.6", "150 MB", "500M+", 0xFF37474F.toInt(), "fighting ninja martial arts offline"),
        TopAndroidGame("Temple Run 2", "com.imangi.templerun2", "4.4", "135 MB", "1B+", 0xFF6D4C41.toInt(), "runner endless adventure offline"),
        TopAndroidGame("Candy Crush Saga", "com.king.candycrushsaga", "4.6", "110 MB", "1B+", 0xFFEC407A.toInt(), "puzzle match casual"),
        TopAndroidGame("Traffic Rider", "com.skgames.trafficrider", "4.7", "140 MB", "500M+", 0xFF5E35B1.toInt(), "bike racing highway speed offline"),
        TopAndroidGame("Dr. Driving", "com.ansangha.drdriving", "4.4", "22 MB", "500M+", 0xFF2E7D32.toInt(), "car driving parking lite offline"),
        TopAndroidGame("Stumble Guys", "com.kitkagames.fallbuddies", "4.4", "210 MB", "100M+", 0xFF039BE5.toInt(), "party multiplayer royale"),
        TopAndroidGame("Among Us", "com.innersloth.spacemafia", "4.1", "260 MB", "500M+", 0xFFE53935.toInt(), "impostor multiplayer mystery"),
        TopAndroidGame("Brawl Stars", "com.supercell.brawlstars", "4.5", "610 MB", "500M+", 0xFFFFB300.toInt(), "action arena multiplayer supercell"),
        TopAndroidGame("Clash Royale", "com.supercell.clashroyale", "4.4", "520 MB", "500M+", 0xFF1976D2.toInt(), "card strategy battle supercell"),
        TopAndroidGame("eFootball", "jp.konami.pesam", "4.4", "2.5 GB", "100M+", 0xFF283593.toInt(), "football soccer pes sports"),
        TopAndroidGame("Dream League Soccer", "com.firsttouchgames.dls7", "4.5", "540 MB", "100M+", 0xFF00ACC1.toInt(), "dls football soccer sports"),
        TopAndroidGame("Chess - Play & Learn", "com.chess", "4.8", "95 MB", "100M+", 0xFF558B2F.toInt(), "chess board brain strategy"),
        TopAndroidGame("Minecraft", "com.mojang.minecraftpe", "4.5", "780 MB", "50M+", 0xFF388E3C.toInt(), "sandbox survival craft build"),
        TopAndroidGame("Sniper 3D: Gun Shooting", "com.fungames.sniper3d", "4.6", "185 MB", "500M+", 0xFFBF360C.toInt(), "sniper fps gun shooting action"),
        TopAndroidGame("Mini Militia - Doodle Army", "com.appsomniacs.da2", "4.3", "65 MB", "100M+", 0xFF689F38.toInt(), "shooting multiplayer 2d action"),
        TopAndroidGame("Talking Tom Gold Run", "com.outfit7.talkingtomgoldrun", "4.5", "130 MB", "500M+", 0xFFFB8C00.toInt(), "runner kids endless arcade")
    )

    // Third-party HTML5 game ad-serving domains blocked ONLY inside gameplay WebView
    // (Never affects our own Start.io native SDK ads!)
    private val gameAdBlockedHosts = listOf(
        "doubleclick.net",
        "googlesyndication.com",
        "googleadservices.com",
        "imasdk.googleapis.com",
        "adservice.google.com",
        "pagead2.googlesyndication.com",
        "adnxs.com",
        "rubiconproject.com",
        "pubmatic.com",
        "openx.net",
        "criteo.com",
        "casalemedia.com",
        "amazon-adsystem.com",
        "smartadserver.com",
        "adsrvr.org",
        "bidswitch.net",
        "spotxchange.com",
        "springserve.com",
        "2mdn.net",
        "moatads.com",
        "taboola.com",
        "outbrain.com",
        "popads.net",
        "propellerads.com",
        "adcolony.com",
        "unityads.unity3d.com",
        "vungle.com",
        "applovin.com",
        "smaato.net",
        "yieldmo.com",
        "sharethrough.com",
        "33across.com",
        "gumgum.com",
        "indexww.com",
        "lijit.com",
        "quantserve.com",
        "scorecardresearch.com",
        "ads.gamemonetize.com"
    )

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        AdMobManager.init(this)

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
        topAndroidHeader = findViewById(R.id.topAndroidHeader)
        dynamicPlaySearchContainer = findViewById(R.id.dynamicPlaySearchContainer)
        getGamesSearchInput = findViewById(R.id.getGamesSearchInput)
        btnClearGetSearch = findViewById(R.id.btnClearGetSearch)

        splashOverlay = findViewById(R.id.splashOverlay)
        splashRingOuter = findViewById(R.id.splashRingOuter)
        splashGlowRing = findViewById(R.id.splashGlowRing)
        splashAccentLine = findViewById(R.id.splashAccentLine)
        splashLogo = findViewById(R.id.splashLogo)
        splashTitle = findViewById(R.id.splashTitle)
        splashSubtitle = findViewById(R.id.splashSubtitle)
        playSplashAnimation()

        findViewById<TextView>(R.id.btnCloseGetOverlay).setOnClickListener {
            sponsoredGetOverlay.visibility = View.GONE
        }
        setupGetGamesSearch()
        populateTopAndroidGamesList("")

        // Initialize Start.io 5.x SDK AFTER views are bound (App ID: 211284057)
        try {
            StartAppAd.disableSplash()
            // Start.io disabled
        // .setReturnAdsEnabled(false)
        // .setCallback {
        // runOnUiThread { startAdsOnce() }
        // }
        // .init()
        } catch (_: Exception) {}
        uiHandler.postDelayed({ startAdsOnce() }, 1800L)

        setupWebView()
        webView.addJavascriptInterface(AdMobManager.AdBridge(), "AdBridge")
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
        try { iconExecutor.shutdownNow() } catch (_: Exception) {}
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
            startAppBanner.visibility = View.GONE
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
                    uiHandler.postDelayed({
                        try {
                            if (!bannerReady && !isFinishing) Unit
                        } catch (_: Exception) {}
                    }, 35_000L)
                }

                override fun onImpression(banner: View?) {}
                override fun onClick(banner: View?) {}
            })
            Unit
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

    private fun playStartupChime() {
        try {
            val am = getSystemService(Context.AUDIO_SERVICE) as? AudioManager
            if (am != null && am.ringerMode != AudioManager.RINGER_MODE_NORMAL) return
            val mp = MediaPlayer.create(this, R.raw.omniverse_startup) ?: return
            mp.setVolume(0.55f, 0.55f)
            mp.setOnCompletionListener { player ->
                try { player.release() } catch (_: Exception) {}
            }
            mp.setOnErrorListener { player, _, _ ->
                try { player.release() } catch (_: Exception) {}
                true
            }
            mp.start()
        } catch (_: Exception) {}
    }

    private fun playSplashAnimation() {
        try {
            playStartupChime()

            splashLogo.scaleX = 0.42f
            splashLogo.scaleY = 0.42f
            splashLogo.rotation = -14f
            splashLogo.alpha = 0f

            splashGlowRing.scaleX = 0.45f
            splashGlowRing.scaleY = 0.45f
            splashGlowRing.alpha = 0f

            splashRingOuter.scaleX = 0.55f
            splashRingOuter.scaleY = 0.55f
            splashRingOuter.alpha = 0.9f

            splashTitle.translationY = 30f
            splashTitle.alpha = 0f

            splashAccentLine.scaleX = 0f
            splashAccentLine.alpha = 0f

            splashSubtitle.translationY = 20f
            splashSubtitle.alpha = 0f

            // 1. 3D spring entrance of glowing orange gamepad logo
            splashLogo.animate()
                .alpha(1f)
                .scaleX(1.05f)
                .scaleY(1.05f)
                .rotation(0f)
                .setDuration(620L)
                .setInterpolator(OvershootInterpolator(1.35f))
                .withEndAction {
                    splashLogo.animate()
                        .scaleX(1f)
                        .scaleY(1f)
                        .setDuration(300L)
                        .start()
                }
                .start()

            // 2. Pulsing orange neon halo glow
            splashGlowRing.animate()
                .alpha(1f)
                .scaleX(1.12f)
                .scaleY(1.12f)
                .setDuration(750L)
                .setInterpolator(DecelerateInterpolator())
                .start()

            // 3. Expanding outer shockwave ring
            splashRingOuter.animate()
                .scaleX(1.6f)
                .scaleY(1.6f)
                .alpha(0f)
                .setStartDelay(120L)
                .setDuration(920L)
                .setInterpolator(DecelerateInterpolator())
                .start()

            // 4. Staggered cinematic brand text + expanding orange accent beam
            splashTitle.animate()
                .alpha(1f)
                .translationY(0f)
                .setStartDelay(220L)
                .setDuration(440L)
                .setInterpolator(DecelerateInterpolator())
                .start()

            splashAccentLine.animate()
                .alpha(1f)
                .scaleX(1f)
                .setStartDelay(340L)
                .setDuration(420L)
                .setInterpolator(DecelerateInterpolator())
                .start()

            splashSubtitle.animate()
                .alpha(1f)
                .translationY(0f)
                .setStartDelay(420L)
                .setDuration(420L)
                .setInterpolator(DecelerateInterpolator())
                .start()

            // 5. Smooth cinematic zoom-fade exit
            uiHandler.postDelayed({
                if (!isFinishing && splashOverlay.visibility == View.VISIBLE) {
                    splashOverlay.animate()
                        .alpha(0f)
                        .scaleX(1.06f)
                        .scaleY(1.06f)
                        .setDuration(360L)
                        .withEndAction { splashOverlay.visibility = View.GONE }
                        .start()
                }
            }, 1650L)
        } catch (_: Exception) {
            splashOverlay.visibility = View.GONE
        }
    }

    private fun setupGetGamesSearch() {
        btnClearGetSearch.setOnClickListener {
            getGamesSearchInput.setText("")
        }
        getGamesSearchInput.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                val q = s?.toString()?.trim() ?: ""
                btnClearGetSearch.visibility = if (q.isEmpty()) View.GONE else View.VISIBLE
                populateTopAndroidGamesList(q)
            }
            override fun afterTextChanged(s: Editable?) {}
        })
        getGamesSearchInput.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_SEARCH) {
                val q = getGamesSearchInput.text?.toString()?.trim() ?: ""
                if (q.isNotEmpty()) {
                    openPlayStoreSearch(q)
                }
                true
            } else {
                false
            }
        }
    }

    private fun createMonogramBitmap(title: String, bgColor: Int): Bitmap {
        val size = 128
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = bgColor }
        canvas.drawRoundRect(RectF(0f, 0f, size.toFloat(), size.toFloat()), 26f, 26f, bgPaint)

        val parts = title.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
        val initials = when {
            parts.size >= 2 -> "${parts[0][0]}${parts[1][0]}".uppercase()
            parts.isNotEmpty() -> parts[0].take(2).uppercase()
            else -> "OG"
        }
        val txtPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 48f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
        }
        val y = (size / 2f) - ((txtPaint.descent() + txtPaint.ascent()) / 2f)
        canvas.drawText(initials, size / 2f, y, txtPaint)
        return bmp
    }

    private fun loadPlayStoreIcon(pkg: String, title: String, badgeColor: Int, imageView: ImageView) {
        imageView.tag = pkg
        imageView.clipToOutline = true

        iconMemoryCache.get(pkg)?.let {
            imageView.setImageBitmap(it)
            return
        }

        // Immediate crisp monogram badge so icon is never blank or repetitive while loading
        imageView.setImageBitmap(createMonogramBitmap(title, badgeColor))

        iconExecutor.execute {
            try {
                val cacheFolder = File(cacheDir, "game_icons").apply { mkdirs() }
                val diskFile = File(cacheFolder, "$pkg.png")
                if (diskFile.exists() && diskFile.length() > 500L) {
                    val bmp = BitmapFactory.decodeFile(diskFile.absolutePath)
                    if (bmp != null) {
                        iconMemoryCache.put(pkg, bmp)
                        runOnUiThread {
                            if (imageView.tag == pkg) imageView.setImageBitmap(bmp)
                        }
                        return@execute
                    }
                }

                synchronized(iconInFlight) {
                    if (!iconInFlight.add(pkg)) return@execute
                }
                try {
                    val pageConn = URL("https://play.google.com/store/apps/details?id=$pkg&hl=en")
                        .openConnection() as HttpURLConnection
                    pageConn.connectTimeout = 5000
                    pageConn.readTimeout = 5000
                    pageConn.setRequestProperty("User-Agent", mobileUA)
                    val html = pageConn.inputStream.bufferedReader().use { it.readText() }
                    pageConn.disconnect()

                    val match = Regex("""property=["']og:image["'][^>]*content=["']([^"']+)["']""")
                        .find(html)
                        ?: Regex("""content=["'](https://play-lh\.googleusercontent\.com/[^"']+)["']""")
                            .find(html)
                    var iconUrl = match?.groupValues?.getOrNull(1) ?: return@execute
                    if (!iconUrl.contains("=s")) {
                        iconUrl = "$iconUrl=s160"
                    }

                    val imgConn = URL(iconUrl).openConnection() as HttpURLConnection
                    imgConn.connectTimeout = 5000
                    imgConn.readTimeout = 5000
                    val bytes = imgConn.inputStream.use { it.readBytes() }
                    imgConn.disconnect()

                    val bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: return@execute
                    try {
                        FileOutputStream(diskFile).use { out ->
                            bmp.compress(Bitmap.CompressFormat.PNG, 92, out)
                        }
                    } catch (_: Exception) {}

                    iconMemoryCache.put(pkg, bmp)
                    runOnUiThread {
                        if (imageView.tag == pkg) imageView.setImageBitmap(bmp)
                    }
                } finally {
                    synchronized(iconInFlight) { iconInFlight.remove(pkg) }
                }
            } catch (_: Exception) {}
        }
    }

    private fun openPlayStoreSearch(query: String) {
        val encoded = try {
            URLEncoder.encode(query, "UTF-8")
        } catch (_: Exception) {
            query
        }
        try {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("market://search?q=$encoded&c=apps")))
        } catch (_: Exception) {
            try {
                startActivity(
                    Intent(
                        Intent.ACTION_VIEW,
                        Uri.parse("https://play.google.com/store/search?q=$encoded&c=apps")
                    )
                )
            } catch (_: Exception) {
                Toast.makeText(this, "Unable to open Google Play", Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun renderDynamicPlaySearch(query: String) {
        dynamicPlaySearchContainer.removeAllViews()
        if (query.isEmpty()) {
            dynamicPlaySearchContainer.visibility = View.GONE
            return
        }
        dynamicPlaySearchContainer.visibility = View.VISIBLE
        val inflater = LayoutInflater.from(this)
        val row = inflater.inflate(R.layout.item_get_game, dynamicPlaySearchContainer, false)
        val icon = row.findViewById<ImageView>(R.id.getItemIcon)
        val title = row.findViewById<TextView>(R.id.getItemTitle)
        val meta = row.findViewById<TextView>(R.id.getItemMeta)
        val btn = row.findViewById<TextView>(R.id.getItemBtn)

        icon.clipToOutline = true
        icon.setImageResource(R.drawable.omniverse_logo)
        title.text = "Search '$query' on Play Store"
        meta.text = "Find & install any official Android game instantly"
        btn.text = "Search"

        val click = View.OnClickListener { openPlayStoreSearch(query) }
        row.setOnClickListener(click)
        btn.setOnClickListener(click)
        dynamicPlaySearchContainer.addView(row)
    }

    private fun populateTopAndroidGamesList(query: String = "") {
        val q = query.trim().lowercase()
        renderDynamicPlaySearch(query.trim())

        val filtered = if (q.isEmpty()) {
            curatedAndroidGames
        } else {
            curatedAndroidGames.filter {
                it.title.lowercase().contains(q) ||
                    it.tags.lowercase().contains(q) ||
                    it.pkg.lowercase().contains(q)
            }
        }

        topAndroidHeader.text = if (q.isEmpty()) {
            "Top Android Games (${curatedAndroidGames.size})"
        } else {
            "Matching Games (${filtered.size})"
        }

        topAndroidList.removeAllViews()
        val inflater = LayoutInflater.from(this)
        for (game in filtered) {
            val row = inflater.inflate(R.layout.item_get_game, topAndroidList, false)
            val icon = row.findViewById<ImageView>(R.id.getItemIcon)
            val title = row.findViewById<TextView>(R.id.getItemTitle)
            val meta = row.findViewById<TextView>(R.id.getItemMeta)
            val btn = row.findViewById<TextView>(R.id.getItemBtn)

            loadPlayStoreIcon(game.pkg, game.title, game.badgeColor, icon)

            title.text = game.title
            meta.text = "★ ${game.rating} | ${game.size} | ${game.downloads}"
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
        AdMobManager.onReturnHome(this)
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
                    // Silent background OTA update: zero popup banner for users; applies smoothly on next home load
                    otaFile.writeText(remoteHtml)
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
            override fun shouldInterceptRequest(
                view: WebView?,
                request: WebResourceRequest?
            ): WebResourceResponse? {
                if (AdMobManager.isAdUrl(request?.url?.toString())) return AdMobManager.emptyAdResponse()
                if (inGame) {
                    val host = request?.url?.host?.lowercase() ?: ""
                    val fullUrl = request?.url?.toString()?.lowercase() ?: ""
                    val isBlockedAd = gameAdBlockedHosts.any { host == it || host.endsWith(".$it") } ||
                        fullUrl.contains("gamemonetize.com/ads") ||
                        fullUrl.contains("/pagead/") ||
                        fullUrl.contains("ima3.js")
                    if (isBlockedAd) {
                        return WebResourceResponse(
                            "text/plain",
                            "utf-8",
                            ByteArrayInputStream(ByteArray(0))
                        )
                    }
                }
                return super.shouldInterceptRequest(view, request)
            }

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
        AdMobManager.markGameStarted()
            runOnUiThread {
                inGame = true
                gameOpenTimeMs = System.currentTimeMillis()
                browseSeconds = 0
                sponsoredGetOverlay.visibility = View.GONE
                updateBottomAdVisibility()
                setImmersiveFullscreen(true)
                if (landscape) {
                    isLandscape = true
                    requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_FULL_USER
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
