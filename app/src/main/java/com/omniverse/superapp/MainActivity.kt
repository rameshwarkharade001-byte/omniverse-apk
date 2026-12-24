package com.omniverse.superapp

import android.annotation.SuppressLint
import android.content.Intent
import android.content.pm.ActivityInfo
import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.view.View
import android.view.WindowManager
import android.webkit.*
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import org.json.JSONObject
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

    private var customView: View? = null
    private var customViewCallback: WebChromeClient.CustomViewCallback? = null
    private var isLandscape = false
    private var inGame = false
    private var lastBackPress = 0L

    private val homeUrl = "file:///android_asset/index.html"
    private val mobileUA = "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Mobile Safari/537.36"

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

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

        setupWebView()
        setupAssistBar()
        setupBackHandler()

        webView.loadUrl(homeUrl)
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
                val isHome = url == null || url.startsWith("file:///android_asset")
                inGame = !isHome
                assistBar.visibility = if (isHome) View.GONE else View.VISIBLE
                assistActions.visibility = View.GONE
                progressBar.visibility = if (isHome) View.GONE else View.VISIBLE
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
        assistActions.visibility = View.GONE
        setImmersiveFullscreen(false)
        isLandscape = false
        requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
        // Future Ad Hook: Show Start.io / Unity Interstitial here on every 3rd game exit
        webView.loadUrl(homeUrl)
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
            conn.connectTimeout = 10000
            conn.readTimeout = 10000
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

        // Dual-Engine Unlimited Catalog: GameMonetize + GamePix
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
    }
}
