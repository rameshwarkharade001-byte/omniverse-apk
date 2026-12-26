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
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import com.google.android.gms.ads.*
import com.google.android.gms.ads.interstitial.InterstitialAd
import com.google.android.gms.ads.interstitial.InterstitialAdLoadCallback
import com.google.android.gms.ads.nativead.NativeAd
import com.google.android.gms.ads.nativead.NativeAdOptions
import com.google.android.gms.ads.nativead.NativeAdView
import java.io.ByteArrayInputStream

object AdMobManager {
    private const val BANNER_ID = "ca-app-pub-7464989654375262/8489208840"
    private const val INTERSTITIAL_ID = "ca-app-pub-7464989654375262/8648156794"
    private const val NATIVE_ID = "ca-app-pub-7464989654375262/8161995789"

    private var bannerView: AdView? = null
    private var nativeContainer: FrameLayout? = null
    private var interstitialAd: InterstitialAd? = null
    var cachedNativeAd: NativeAd? = null
    private var gameCount = 0
    private var inGame = false
    private var meTabVisible = false
    private var appActivity: Activity? = null

    private val blockedHosts = listOf(
        "doubleclick.net", "googlesyndication.com", "adservice.google",
        "unityads.unity3d.com", "applovin.com", "vungle.com", "ironsrc.com",
        "startappservice.com", "startappexchange.com", "gamedistribution.com/ads",
        "imasdk.googleapis.com", "pagead2.googlesyndication.com",
        "adnxs.com", "taboola.com", "outbrain.com", "criteo.com", "pubmatic.com",
        "adsafeprotected.com", "moatads.com", "rubiconproject.com", "openx.net"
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
                attachBannerInLayout(activity)
                setupNativeContainer(activity)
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

    private fun setupNativeContainer(activity: Activity) {
        val d = activity.resources.displayMetrics.density
        val root = activity.findViewById<ViewGroup>(android.R.id.content) ?: return
        val box = FrameLayout(activity).apply {
            visibility = View.GONE
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM
            ).apply {
                leftMargin = (14 * d).toInt()
                rightMargin = (14 * d).toInt()
                bottomMargin = (145 * d).toInt()
            }
        }
        nativeContainer = box
        root.addView(box)
    }

    private fun renderNativeAd(activity: Activity, ad: NativeAd) {
        val container = nativeContainer ?: return
        val d = activity.resources.displayMetrics.density
        container.removeAllViews()

        val adView = NativeAdView(activity)
        val card = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding((12 * d).toInt(), (12 * d).toInt(), (12 * d).toInt(), (12 * d).toInt())
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#181A20"))
                cornerRadius = 16 * d
                setStroke((1 * d).toInt(), Color.parseColor("#33FF6B00"))
            }
        }

        val iconView = ImageView(activity).apply {
            layoutParams = LinearLayout.LayoutParams((48 * d).toInt(), (48 * d).toInt()).apply {
                rightMargin = (10 * d).toInt()
            }
        }
        ad.icon?.drawable?.let {
            iconView.setImageDrawable(it)
            card.addView(iconView)
            adView.iconView = iconView
        }

        val textCol = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }

        val badge = TextView(activity).apply {
            text = "AD"
            textSize = 9f
            setTextColor(Color.parseColor("#FF6B00"))
            setTypeface(null, Typeface.BOLD)
        }
        val headline = TextView(activity).apply {
            text = ad.headline ?: ""
            textSize = 14f
            setTextColor(Color.WHITE)
            setTypeface(null, Typeface.BOLD)
            maxLines = 1
        }
        val body = TextView(activity).apply {
            text = ad.body ?: ""
            textSize = 11f
            setTextColor(Color.parseColor("#AAAAAA"))
            maxLines = 2
        }
        textCol.addView(badge)
        textCol.addView(headline)
        textCol.addView(body)
        card.addView(textCol)

        val cta = Button(activity).apply {
            text = ad.callToAction ?: "Open"
            textSize = 11f
            setTextColor(Color.WHITE)
            isAllCaps = false
            setPadding((12 * d).toInt(), (6 * d).toInt(), (12 * d).toInt(), (6 * d).toInt())
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#FF6B00"))
                cornerRadius = 10 * d
            }
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                (36 * d).toInt()
            ).apply {
                leftMargin = (8 * d).toInt()
            }
        }
        card.addView(cta)

        adView.addView(card)
        adView.headlineView = headline
        adView.bodyView = body
        adView.callToActionView = cta
        adView.setNativeAd(ad)

        container.addView(adView)
        container.visibility = if (meTabVisible && !inGame) View.VISIBLE else View.GONE
    }

    fun setNativeVisible(visible: Boolean) {
        meTabVisible = visible
        if (visible && cachedNativeAd == null) {
            appActivity?.let { loadNativeAd(it) }
        }
        nativeContainer?.post {
            nativeContainer?.bringToFront()
            nativeContainer?.visibility =
                if (visible && !inGame && cachedNativeAd != null) View.VISIBLE else View.GONE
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
        val loader = AdLoader.Builder(activity, NATIVE_ID)
            .forNativeAd { ad ->
                cachedNativeAd?.destroy()
                cachedNativeAd = ad
                activity.runOnUiThread { renderNativeAd(activity, ad) }
            }
            .withAdListener(object : AdListener() {
                override fun onAdFailedToLoad(err: LoadAdError) {
                    nativeContainer?.postDelayed({ loadNativeAd(activity) }, 15000L)
                }
            })
            .withNativeAdOptions(NativeAdOptions.Builder().build())
            .build()
        loader.loadAd(AdRequest.Builder().build())
    }

    fun markGameStarted() {
        inGame = true
        setBannerVisible(false)
        setNativeVisible(false)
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
