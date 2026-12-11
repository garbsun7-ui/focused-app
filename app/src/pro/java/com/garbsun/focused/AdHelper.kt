package com.garbsun.focused

import android.app.Activity
import android.webkit.WebView

object AdHelper {
    fun init(activity: Activity) {}
    fun showRewarded(activity: Activity, webView: WebView) {
        webView.post { webView.evaluateJavascript("window.onAdRewardEarned()", null) }
    }
}
