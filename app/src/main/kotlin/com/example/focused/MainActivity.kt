package com.example.focused

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.webkit.JavascriptInterface
import android.webkit.WebView
import android.webkit.WebViewClient
import org.json.JSONArray
import org.json.JSONObject

class MainActivity : Activity() {
    private lateinit var webView: WebView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        FocusAccessibilityService.reloadFromPrefs(this)

        webView = WebView(this)
        setContentView(webView)
        webView.webViewClient = WebViewClient()
        webView.settings.javaScriptEnabled = true
        webView.settings.domStorageEnabled = true
        webView.addJavascriptInterface(FocusBridge(this), "AndroidFocus")
        webView.loadUrl("file:///android_asset/index.html")
    }

    inner class FocusBridge(private val ctx: Context) {

        @JavascriptInterface
        fun getInstalledAppsJson(): String {
            val pm = ctx.packageManager
            val mainIntent = Intent(Intent.ACTION_MAIN, null).apply {
                addCategory(Intent.CATEGORY_LAUNCHER)
            }
            val apps = pm.queryIntentActivities(mainIntent, PackageManager.MATCH_ALL)
            val safeExclude = setOf(ctx.packageName, "com.android.settings", "com.android.dialer")
            val arr = JSONArray()

            apps.distinctBy { it.activityInfo.packageName }
                .filter { !safeExclude.contains(it.activityInfo.packageName) }
                .sortedBy { it.loadLabel(pm).toString().lowercase() }
                .forEach { info ->
                    arr.put(JSONObject().apply {
                        put("name", info.loadLabel(pm).toString())
                        put("pkg", info.activityInfo.packageName)
                    })
                }
            return arr.toString()
        }

        @JavascriptInterface
        fun saveBlockedApps(csvPackages: String, reelsOnly: Boolean) {
            val set = csvPackages.split(",").map { it.trim() }.filter { it.isNotEmpty() }.toSet()
            ctx.getSharedPreferences("focus_prefs", Context.MODE_PRIVATE).edit()
                .putStringSet("blocked_packages", set)
                .putBoolean("reels_shorts_only", reelsOnly)
                .apply()
            FocusAccessibilityService.reloadFromPrefs(ctx)
        }

        @JavascriptInterface
        fun startFocusedMode(minutes: Int) {
            FocusAccessibilityService.isFocusedModeActive = true
            val svc = Intent(ctx, FloatingTimerService::class.java).putExtra("minutes", minutes)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) ctx.startForegroundService(svc)
            else ctx.startService(svc)
        }

        @JavascriptInterface
        fun stopFocusedMode() {
            FocusAccessibilityService.isFocusedModeActive = false
            ctx.stopService(Intent(ctx, FloatingTimerService::class.java))
        }

        @JavascriptInterface
        fun openPermissionSettings() {
            if (!Settings.canDrawOverlays(ctx)) {
                ctx.startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${ctx.packageName}")))
            } else {
                ctx.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
            }
        }
    }
}
