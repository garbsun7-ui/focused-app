package com.garbsun.focused

import android.Manifest
import android.accounts.AccountManager
import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.util.Base64
import android.view.Gravity
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import kotlin.concurrent.thread

class MainActivity : AppCompatActivity() {

    private lateinit var webView: WebView

    private val accountPickerLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val email = result.data?.getStringExtra(AccountManager.KEY_ACCOUNT_NAME)
            if (!email.isNullOrBlank()) {
                val safe = JSONObject.quote(email)
                webView.post {
                    webView.evaluateJavascript("window.onNativeAccountPicked($safe, 'Google')", null)
                }
            }
        }
    }

    private val notifPermLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { _ -> }

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val localCheck = SecurityGuard.verifyLocalIntegrity(this)
        if (!localCheck.allowed) {
            showSecurityLockScreen(localCheck)
            return
        }

        AdHelper.init(this)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED
            ) {
                notifPermLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }

        webView = WebView(this).apply {
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.allowFileAccess = true
            webChromeClient = WebChromeClient()
            webViewClient = WebViewClient()
            addJavascriptInterface(FocusBridge(), "AndroidFocus")
        }
        setContentView(webView)
        webView.loadUrl("file:///android_asset/focused.html")

        thread {
            val gate = SecurityGuard.checkRemoteGate(this)
            if (!gate.allowed) {
                runOnUiThread { showSecurityLockScreen(gate) }
            }
        }
    }

    private fun showSecurityLockScreen(gate: SecurityGuard.GateResult) {
        getSharedPreferences("focused_prefs", Context.MODE_PRIVATE)
            .edit().putBoolean("manual_focus_active", false).apply()

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setBackgroundColor(Color.parseColor("#060914"))
            setPadding(64, 64, 64, 64)
        }
        val title = TextView(this).apply {
            text = gate.title
            textSize = 22f
            setTextColor(Color.parseColor("#F1F5F9"))
            gravity = Gravity.CENTER
        }
        val msg = TextView(this).apply {
            text = gate.message
            textSize = 14f
            setTextColor(Color.parseColor("#94A3B8"))
            gravity = Gravity.CENTER
            setPadding(0, 24, 0, 40)
        }
        root.addView(title)
        root.addView(msg)
        if (gate.actionUrl.isNotBlank()) {
            val btn = Button(this).apply {
                text = "Update on Google Play"
                setBackgroundColor(Color.parseColor("#38BDF8"))
                setTextColor(Color.parseColor("#040814"))
                setOnClickListener {
                    try {
                        startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(gate.actionUrl)))
                    } catch (_: Throwable) {}
                }
            }
            root.addView(btn)
        }
        setContentView(root)
    }

    inner class FocusBridge {
        private val prefs get() = getSharedPreferences("focused_prefs", Context.MODE_PRIVATE)

        @JavascriptInterface
        fun isProVersion(): Boolean = BuildConfig.IS_PRO_VERSION

        @JavascriptInterface
        fun pickGoogleAccount() {
            runOnUiThread {
                val intent = AccountManager.newChooseAccountIntent(
                    null, null, arrayOf("com.google"), null, null, null, null
                )
                accountPickerLauncher.launch(intent)
            }
        }

        @JavascriptInterface
        fun toggleFloatingMiniTimer(seconds: Int, isRunning: Boolean, isStopwatch: Boolean) {
            runOnUiThread {
                if (!Settings.canDrawOverlays(this@MainActivity)) {
                    openOverlaySettings()
                    return@runOnUiThread
                }
                val svc = Intent(this@MainActivity, MiniTimerService::class.java)
                if (MiniTimerService.isShowing) {
                    stopService(svc)
                } else {
                    svc.putExtra("seconds", seconds)
                    svc.putExtra("running", isRunning)
                    svc.putExtra("stopwatch", isStopwatch)
                    startService(svc)
                }
            }
        }

        @JavascriptInterface
        fun saveBlockConfig(configJson: String) {
            prefs.edit().putString("block_config_json", configJson).apply()
        }

        @JavascriptInterface
        fun startFocusedMode(minutes: Int) {
            val endMs = System.currentTimeMillis() + minutes * 60_000L
            prefs.edit()
                .putBoolean("manual_focus_active", true)
                .putLong("manual_focus_end_ms", endMs)
                .apply()
        }

        @JavascriptInterface
        fun stopFocusedMode() {
            prefs.edit()
                .putBoolean("manual_focus_active", false)
                .putLong("manual_focus_end_ms", 0L)
                .apply()
        }

        @JavascriptInterface
        fun showRewardedAd() {
            AdHelper.showRewarded(this@MainActivity, webView)
        }

        @JavascriptInterface
        fun openOverlaySettings() {
            val intent = Intent(
                Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                Uri.parse("package:$packageName")
            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            startActivity(intent)
        }

        @JavascriptInterface
        fun openAccessibilitySettings() {
            val intent = Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            startActivity(intent)
        }

        @JavascriptInterface
        fun getInstalledAppsJson(): String {
            val pm = packageManager
            val intent = Intent(Intent.ACTION_MAIN, null).addCategory(Intent.CATEGORY_LAUNCHER)
            val resolved = pm.queryIntentActivities(intent, PackageManager.MATCH_ALL)
            val arr = JSONArray()
            val seen = HashSet<String>()
            for (ri in resolved) {
                val pkg = ri.activityInfo.packageName
                if (pkg == packageName || !seen.add(pkg)) continue
                val appInfo = ri.activityInfo.applicationInfo
                if ((appInfo.flags and ApplicationInfo.FLAG_SYSTEM) != 0 &&
                    pkg != "com.google.android.youtube" &&
                    pkg != "com.android.chrome"
                ) continue
                val label = ri.loadLabel(pm).toString()
                val iconB64 = drawableToBase64(ri.loadIcon(pm))
                arr.put(JSONObject().apply {
                    put("pkg", pkg)
                    put("name", label)
                    put("iconBase64", iconB64)
                })
            }
            return arr.toString()
        }

        private fun drawableToBase64(drawable: Drawable): String {
            val bmp = if (drawable is BitmapDrawable && drawable.bitmap != null) {
                Bitmap.createScaledBitmap(drawable.bitmap, 96, 96, true)
            } else {
                val b = Bitmap.createBitmap(96, 96, Bitmap.Config.ARGB_8888)
                val c = Canvas(b)
                drawable.setBounds(0, 0, 96, 96)
                drawable.draw(c)
                b
            }
            val out = ByteArrayOutputStream()
            bmp.compress(Bitmap.CompressFormat.PNG, 90, out)
            return Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
        }
    }
}
