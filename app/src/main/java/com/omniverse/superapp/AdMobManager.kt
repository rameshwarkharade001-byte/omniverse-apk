package com.omniverse.superapp

import android.app.Activity
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.webkit.JavascriptInterface
import android.webkit.WebResourceResponse
import android.widget.Button
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import com.google.android.gms.ads.*
import com.google.android.gms.ads.appopen.AppOpenAd
import com.google.android.gms.ads.interstitial.InterstitialAd
import com.google.android.gms.ads.interstitial.InterstitialAdLoadCallback
import com.google.android.gms.ads.nativead.MediaView
import com.google.android.gms.ads.nativead.NativeAd
import com.google.android.gms.ads.nativead.NativeAdOptions
import com.google.android.gms.ads.nativead.NativeAdView
import java.io.ByteArrayInputStream

object AdMobManager {
    private const val APP_OPEN_ID = "ca-app-pub-7464989654375262/2970424329"
    private const val BANNER_ID = "ca-app-pub-7464989654375262/8489208840"
    private const val INTERSTITIAL_ID = "ca-app-pub-7464989654375262/8648156794"
    private const val NATIVE_ID = "ca-app-pub-7464989654375262/8161995789"

    private var appActivity: Activity? = null
    private var bannerView: AdView? = null
    private var nativeContainer: FrameLayout? = null
    private var interstitialAd: InterstitialAd? = null
    private var appOpenShown = false
    var cachedNativeAd: NativeAd? = null
    private var gameCount = 0
    private var inGame = false
    private var meTabVisible = false

    private val blockedHosts = listOf(
        "doubleclick.net", "googlesyndication.com", "adservice.google",
        "unityads.unity3d.com", "applovin.com", "vungle.com", "ironsrc.com",
        "startappservice.com", "startappexchange.com", "gamedistribution.com/ads",
        "html5.api.gamedistribution.com/ad", "imasdk.googleapis.com",
        "pagead2.googlesyndication.com", "adnxs.com", "taboola.com",
        "outbrain.com", "criteo.com", "pubmatic.com", "adsafeprotected.com",
        "moatads.com", "rubiconproject.com", "openx.net", "adcolony.com",
        "chartboost.com", "smartadserver.com", "amazon-adsystem.com",
        "bidswitch.net", "casalemedia.com", "3lift.com", "sharethrough.com"
    )

    class AdBridge {
        @JavascriptInterface
        fun showNative(show: Boolean) {
            setNativeVisible(show)
        }
    }

    fun isAdUrl(url: String?): Boolean {
        if (url == null) return false
        val low = url.lowercase()
        return blockedHosts.any { low.contains(it) }
    }

    fun emptyAdResponse(): WebResourceResponse {
        return WebResourceResponse("text/plain", "utf-8", ByteArrayInputStream(ByteArray(0)))
    }

    fun init(activity: Activity) {
        appActivity = activity
        MobileAds.initialize(activity) {
            activity.runOnUiThread {
                loadAndShowAppOpen(activity)
                attachBannerInLayout(activity)
                setupNativeContainer(activity)
                loadInterstitial(activity)
                // MREC active
            }
        }
    }

    private fun loadAndShowAppOpen(activity: Activity) {
        if (appOpenShown) return
        AppOpenAd.load(
            activity,
            APP_OPEN_ID,
            AdRequest.Builder().build(),
            object : AppOpenAd.AppOpenAdLoadCallback() {
                override fun onAdLoaded(ad: AppOpenAd) {
                    if (!appOpenShown && !activity.isFinishing) {
                        appOpenShown = true
                        ad.show(activity)
                    }
                }
                override fun onAdFailedToLoad(err: LoadAdError) {}
            }
        )
    }

    private fun attachBannerInLayout(activity: Activity) {
        val oldBanner = activity.findViewById<View>(R.id.startAppBanner) ?: return
        val parent = oldBanner.parent as? ViewGroup ?: return
        val index = parent.indexOfChild(oldBanner)
        oldBanner.visibility = View.GONE

        val adView = AdView(activity).apply {
            setAdSize(AdSize.BANNER)
            adUnitId = BANNER_ID
            layoutParams = oldBanner.layoutParams
        }
        bannerView = adView
        parent.addView(adView, index)
        adView.loadAd(AdRequest.Builder().build())
    }

    private fun setupNativeContainer(activity: Activity) {
        val d = activity.resources.displayMetrics.density
        val root = activity.findViewById<ViewGroup>(android.R.id.content) ?: return
        val box = FrameLayout(activity).apply {
            visibility = View.GONE
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT,
                FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
            ).apply {
                bottomMargin = (135 * d).toInt()
            }
        }
        val mrec = AdView(activity).apply {
            setAdSize(AdSize.MEDIUM_RECTANGLE)
            adUnitId = BANNER_ID
        }
        box.addView(mrec)
        mrec.loadAd(AdRequest.Builder().build())
        nativeContainer = box
        root.addView(box)
    }

    private fun renderNativeAd(activity: Activity, ad: NativeAd) {
        val container = nativeContainer ?: return
        val d = activity.resources.displayMetrics.density
        container.removeAllViews()

        val adView = NativeAdView(activity)
        val card = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding((10 * d).toInt(), (10 * d).toInt(), (10 * d).toInt(), (10 * d).toInt())
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#181A20"))
                cornerRadius = 16 * d
                setStroke((1 * d).toInt(), Color.parseColor("#44FF6B00"))
            }
        }

        val mediaView = MediaView(activity).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                (145 * d).toInt()
            ).apply {
                bottomMargin = (8 * d).toInt()
            }
        }
        card.addView(mediaView)
        adView.mediaView = mediaView

        val row = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        val textCol = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        val headline = TextView(activity).apply {
            text = ad.headline ?: "Sponsored"
            textSize = 13f
            setTextColor(Color.WHITE)
            setTypeface(null, Typeface.BOLD)
            maxLines = 1
        }
        val body = TextView(activity).apply {
            text = ad.body ?: ""
            textSize = 11f
            setTextColor(Color.parseColor("#AAAAAA"))
            maxLines = 1
        }
        textCol.addView(headline)
        textCol.addView(body)
        row.addView(textCol)

        val cta = Button(activity).apply {
            text = ad.callToAction ?: "Open"
            textSize = 11f
            setTextColor(Color.WHITE)
            isAllCaps = false
            setPadding((12 * d).toInt(), (4 * d).toInt(), (12 * d).toInt(), (4 * d).toInt())
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#FF6B00"))
                cornerRadius = 10 * d
            }
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                (34 * d).toInt()
            ).apply {
                leftMargin = (8 * d).toInt()
            }
        }
        row.addView(cta)
        card.addView(row)

        adView.addView(card)
        adView.headlineView = headline
        adView.bodyView = body
        adView.callToActionView = cta
        adView.setNativeAd(ad)

        container.addView(adView)
        container.bringToFront()
        container.visibility = if (meTabVisible && !inGame) View.VISIBLE else View.GONE

        // Auto-refresh video native ad every 45s while Me tab is open
        container.postDelayed({
            if (meTabVisible && !inGame && !activity.isFinishing) {
                // MREC active
            }
        }, 45000L)
    }

    fun setNativeVisible(visible: Boolean) {
        meTabVisible = visible
        if (visible && cachedNativeAd == null) {
            appActivity?.let { loadNativeAd(it) }
        }
        nativeContainer?.post {
            nativeContainer?.bringToFront()
            nativeContainer?.visibility =
                if (visible && !inGame) View.VISIBLE else View.GONE
        }
    }

    fun setBannerVisible(visible: Boolean) {
        bannerView?.post {
            bannerView?.visibility = if (visible) View.VISIBLE else View.GONE
        }
    }

    fun loadInterstitial(activity: Activity) {
        InterstitialAd.load(activity, INTERSTITIAL_ID, AdRequest.Builder().build(),
            object : InterstitialAdLoadCallback() {
                override fun onAdLoaded(ad: InterstitialAd) { interstitialAd = ad }
                override fun onAdFailedToLoad(err: LoadAdError) { interstitialAd = null }
            })
    }

    fun loadNativeAd(activity: Activity) {
        val videoOpts = VideoOptions.Builder().setStartMuted(true).build()
        val nativeOpts = NativeAdOptions.Builder()
            .setVideoOptions(videoOpts)
            .build()
        val loader = AdLoader.Builder(activity, NATIVE_ID)
            .forNativeAd { ad ->
                cachedNativeAd?.destroy()
                cachedNativeAd = ad
                activity.runOnUiThread { renderNativeAd(activity, ad) }
            }
            .withNativeAdOptions(nativeOpts)
            .withAdListener(object : AdListener() {
                override fun onAdFailedToLoad(err: LoadAdError) {
                    nativeContainer?.postDelayed({ // MREC active }, 15000L)
                }
            })
            .build()
        loader.loadAd(AdRequest.Builder().build())
    }

    fun setImmersiveFullscreen(activity: Activity, enable: Boolean) {
        activity.runOnUiThread {
            @Suppress("DEPRECATION")
            activity.window.decorView.systemUiVisibility = if (enable) {
                (View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                    or View.SYSTEM_UI_FLAG_FULLSCREEN
                    or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                    or View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                    or View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                    or View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN)
            } else {
                View.SYSTEM_UI_FLAG_VISIBLE
            }
        }
    }

    fun markGameStarted() {
        inGame = true
        setBannerVisible(false)
        setNativeVisible(false)
        appActivity?.let { setImmersiveFullscreen(it, true) }
    }

    fun onReturnHome(activity: Activity) {
        setImmersiveFullscreen(activity, false)
        setBannerVisible(true)
        if (!inGame) return
        inGame = false
        gameCount++
        if (gameCount >= 2 && interstitialAd != null) {
            gameCount = 0
            interstitialAd?.show(activity)
            interstitialAd = null
            loadInterstitial(activity)
        } else if (interstitialAd == null) {
            loadInterstitial(activity)
        }
    }

    fun onGameFinished(activity: Activity) {
        onReturnHome(activity)
    }
}
