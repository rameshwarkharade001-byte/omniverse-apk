package com.omniverse.superapp

import android.app.Activity
import android.view.View
import android.view.ViewGroup
import android.webkit.WebResourceResponse
import com.google.android.gms.ads.*
import com.google.android.gms.ads.interstitial.InterstitialAd
import com.google.android.gms.ads.interstitial.InterstitialAdLoadCallback
import com.google.android.gms.ads.nativead.NativeAd
import java.io.ByteArrayInputStream

object AdMobManager {
    private const val BANNER_ID = "ca-app-pub-7464989654375262/8489208840"
    private const val INTERSTITIAL_ID = "ca-app-pub-7464989654375262/8648156794"
    private const val NATIVE_ID = "ca-app-pub-7464989654375262/8161995789"

    private var bannerView: AdView? = null
    private var interstitialAd: InterstitialAd? = null
    var cachedNativeAd: NativeAd? = null
    private var gameCount = 0
    private var inGame = false

    private val blockedHosts = listOf(
        "doubleclick.net", "googlesyndication.com", "adservice.google",
        "unityads.unity3d.com", "applovin.com", "vungle.com", "ironsrc.com",
        "startappservice.com", "startappexchange.com", "gamedistribution.com/ads",
        "imasdk.googleapis.com", "pagead2.googlesyndication.com",
        "adnxs.com", "taboola.com", "outbrain.com", "criteo.com", "pubmatic.com",
        "adsafeprotected.com", "moatads.com", "rubiconproject.com", "openx.net"
    )

    fun isAdUrl(url: String?): Boolean {
        if (url == null) return false
        val low = url.lowercase()
        return blockedHosts.any { low.contains(it) }
    }

    fun emptyAdResponse(): WebResourceResponse {
        return WebResourceResponse("text/plain", "utf-8", ByteArrayInputStream(ByteArray(0)))
    }

    fun init(activity: Activity) {
        MobileAds.initialize(activity) {
            activity.runOnUiThread {
                attachBannerInLayout(activity)
                loadInterstitial(activity)
                loadNativeAd(activity)
            }
        }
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
        val loader = AdLoader.Builder(activity, NATIVE_ID)
            .forNativeAd { ad ->
                cachedNativeAd?.destroy()
                cachedNativeAd = ad
            }
            .build()
        loader.loadAd(AdRequest.Builder().build())
    }

    fun markGameStarted() {
        inGame = true
        setBannerVisible(false)
    }

    fun onReturnHome(activity: Activity) {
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
