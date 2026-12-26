package com.omniverse.superapp

import android.app.Activity
import android.view.Gravity
import android.view.ViewGroup
import android.widget.FrameLayout
import com.google.android.gms.ads.*
import com.google.android.gms.ads.interstitial.InterstitialAd
import com.google.android.gms.ads.interstitial.InterstitialAdLoadCallback

object AdMobManager {
    private const val BANNER_ID = "ca-app-pub-7464989654375262/8489208840"
    private const val INTERSTITIAL_ID = "ca-app-pub-7464989654375262/8648156794"
    private var interstitialAd: InterstitialAd? = null
    private var gameCount = 0

    val blockedHosts = listOf(
        "doubleclick.net", "googlesyndication.com", "adservice.google",
        "unityads.unity3d.com", "applovin.com", "vungle.com", "ironsrc.com",
        "startappservice.com", "startappexchange.com", "gamedistribution.com/ads",
        "imasdk.googleapis.com", "pagead2.googlesyndication.com"
    )

    fun isAdUrl(url: String?): Boolean {
        if (url == null) return false
        val low = url.lowercase()
        return blockedHosts.any { low.contains(it) }
    }

    fun init(activity: Activity) {
        MobileAds.initialize(activity) {
            activity.runOnUiThread {
                attachBanner(activity)
                loadInterstitial(activity)
            }
        }
    }

    private fun attachBanner(activity: Activity) {
        val root = activity.findViewById<ViewGroup>(android.R.id.content) ?: return
        val adView = AdView(activity).apply {
            setAdSize(AdSize.BANNER)
            adUnitId = BANNER_ID
        }
        val params = FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT,
            FrameLayout.LayoutParams.WRAP_CONTENT,
            Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
        )
        root.addView(adView, params)
        adView.loadAd(AdRequest.Builder().build())
    }

    fun loadInterstitial(activity: Activity) {
        InterstitialAd.load(activity, INTERSTITIAL_ID, AdRequest.Builder().build(),
            object : InterstitialAdLoadCallback() {
                override fun onAdLoaded(ad: InterstitialAd) { interstitialAd = ad }
                override fun onAdFailedToLoad(err: LoadAdError) { interstitialAd = null }
            })
    }

    fun onGameFinished(activity: Activity) {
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
}
