package com.omniverse.superapp

import android.app.Activity
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.webkit.JavascriptInterface
import android.webkit.WebResourceResponse
import android.widget.FrameLayout
import com.google.android.gms.ads.*
import com.google.android.gms.ads.appopen.AppOpenAd
import com.google.android.gms.ads.interstitial.InterstitialAd
import com.google.android.gms.ads.interstitial.InterstitialAdLoadCallback
import java.io.ByteArrayInputStream

object AdMobManager {
    private const val APP_OPEN_ID = "ca-app-pub-7464989654375262/2970424329"
    private const val BANNER_ID = "ca-app-pub-7464989654375262/8489208840"
    private const val INTERSTITIAL_ID = "ca-app-pub-7464989654375262/8648156794"

    private var appActivity: Activity? = null
    private var bannerView: AdView? = null
    private var mrecContainer: FrameLayout? = null
    private var interstitialAd: InterstitialAd? = null
    private var appOpenShown = false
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
                setupMrecContainer(activity)
                loadInterstitial(activity)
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

    private fun setupMrecContainer(activity: Activity) {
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
        mrecContainer = box
        root.addView(box)
    }

    fun setNativeVisible(visible: Boolean) {
        meTabVisible = visible
        mrecContainer?.post {
            mrecContainer?.bringToFront()
            mrecContainer?.visibility = if (visible && !inGame) View.VISIBLE else View.GONE
        }
    }

    fun setBannerVisible(visible: Boolean) {
        bannerView?.post {
            bannerView?.visibility = if (visible) View.VISIBLE else View.GONE
        }
    }

    fun loadInterstitial(activity: Activity) {
        InterstitialAd.load(
            activity,
            INTERSTITIAL_ID,
            AdRequest.Builder().build(),
            object : InterstitialAdLoadCallback() {
                override fun onAdLoaded(ad: InterstitialAd) { interstitialAd = ad }
                override fun onAdFailedToLoad(err: LoadAdError) { interstitialAd = null }
            }
        )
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
