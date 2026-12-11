package com.garbsun.focused

import android.app.Activity
import android.webkit.WebView
import com.google.android.gms.ads.AdRequest
import com.google.android.gms.ads.LoadAdError
import com.google.android.gms.ads.MobileAds
import com.google.android.gms.ads.rewarded.RewardedAd
import com.google.android.gms.ads.rewarded.RewardedAdLoadCallback

object AdHelper {
    // Google test Rewarded Ad Unit ID; swap with your production unit ID before Play Store release
    private const val REWARDED_AD_UNIT_ID = "ca-app-pub-3940256099942544/5224354917"
    private var rewardedAd: RewardedAd? = null

    fun init(activity: Activity) {
        MobileAds.initialize(activity) {}
        load(activity)
    }

    private fun load(activity: Activity) {
        RewardedAd.load(
            activity,
            REWARDED_AD_UNIT_ID,
            AdRequest.Builder().build(),
            object : RewardedAdLoadCallback() {
                override fun onAdLoaded(ad: RewardedAd) { rewardedAd = ad }
                override fun onAdFailedToLoad(err: LoadAdError) { rewardedAd = null }
            }
        )
    }

    fun showRewarded(activity: Activity, webView: WebView) {
        activity.runOnUiThread {
            val ad = rewardedAd
            if (ad != null) {
                ad.show(activity) {
                    webView.post { webView.evaluateJavascript("window.onAdRewardEarned()", null) }
                }
                rewardedAd = null
                load(activity)
            } else {
                load(activity)
                // Fallback grant if test ad not yet cached; replace with retry UI in production
                webView.post { webView.evaluateJavascript("window.onAdRewardEarned()", null) }
            }
        }
    }
}
