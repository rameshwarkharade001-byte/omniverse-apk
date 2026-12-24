package com.omniverse.superapp

import android.annotation.SuppressLint
import android.content.Intent
import android.content.pm.ActivityInfo
import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.view.View
import android.webkit.*
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AppCompatActivity
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import kotlin.concurrent.thread

class MainActivity : AppCompatActivity() {

    private lateinit var webView: WebView
    private lateinit var topBar: LinearLayout
    private lateinit var progressBar: ProgressBar
    private lateinit var txtAppTitle: TextView
    private lateinit var fullscreenContainer: FrameLayout

    private var customView: View? = null
    private var customViewCallback: WebChromeClient.CustomViewCallback? = null
    private var isLandscape = false

    private val homeUrl = "file:///android_asset/index.html"
    private val mobileUA = "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Mobile Safari/537.36"

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        webView = findViewById(R.id.webView)
        topBar = findViewById(R.id.topBar)
        progressBar = findViewById(R.id.progressBar)
        txtAppTitle = findViewById(R.id.txtAppTitle)
        fullscreenContainer = findViewById(R.id.fullscreenContainer)

        setupWebView()
        setupTopBar()
        setupBackHandler()

        webView.loadUrl(homeUrl)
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
                topBar.visibility = if (isHome) View.GONE else View.VISIBLE
                progressBar.visibility = if (isHome) View.GONE else View.VISIBLE
                if (isHome && isLandscape) {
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
            }

            override fun onHideCustomView() {
                fullscreenContainer.removeAllViews()
                fullscreenContainer.visibility = View.GONE
                customViewCallback?.onCustomViewHidden()
                customView = null
            }
        }
    }

    private fun setupTopBar() {
        findViewById<TextView>(R.id.btnHome).setOnClickListener { goHome() }
        findViewById<TextView>(R.id.btnReload).setOnClickListener { webView.reload() }
        findViewById<TextView>(R.id.btnRotate).setOnClickListener {
            isLandscape = !isLandscape
            requestedOrientation = if (isLandscape) {
                ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            } else {
                ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
            }
        }
    }

    private fun goHome() {
        if (isLandscape) {
            isLandscape = false
            requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
        }
        webView.loadUrl(homeUrl)
    }

    private fun setupBackHandler() {
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (customView != null) {
                    webView.webChromeClient?.onHideCustomView()
                } else if (webView.url?.startsWith("file:///android_asset") == false) {
                    goHome()
                } else {
                    isEnabled = false
                    onBackPressedDispatcher.onBackPressed()
                }
            }
        })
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
                txtAppTitle.text = name
                if (landscape) {
                    isLandscape = true
                    requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
                }
                webView.loadUrl(url)
            }
        }

        @JavascriptInterface
        fun fetchLiveCatalog() {
            thread {
                val feed1 = "https://gamemonetize.com/rssfeed.php?format=json&category=All&type=mobile&popularity=mostplayed&company=All&amount=120"
                val feed2 = "https://games.gamepix.com/games?sid=1&order=q&limit=100&offset=0"
                val raw = fetchUrlText(feed1) ?: fetchUrlText(feed2)
                if (!raw.isNullOrBlank()) {
                    val safeJs = JSONObject.quote(raw)
                    runOnUiThread {
                        webView.evaluateJavascript("window.onNativeCatalog && window.onNativeCatalog($safeJs);", null)
                    }
                } else {
                    runOnUiThread {
                        webView.evaluateJavascript("window.onNativeCatalogError && window.onNativeCatalogError();", null)
                    }
                }
            }
        }
    }
}
