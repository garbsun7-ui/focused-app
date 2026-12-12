package com.garbsun.focused

import android.accessibilityservice.AccessibilityService
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Color
import android.graphics.ImageDecoder
import android.graphics.PixelFormat
import android.graphics.drawable.AnimatedImageDrawable
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.Gravity
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.Button
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.app.NotificationCompat
import org.json.JSONObject
import java.util.Calendar

class FocusAccessibilityService : AccessibilityService() {

    companion object {
        private const val CHANNEL_ID = "focused_guard_v2"
        private const val NOTIF_ID = 1001
    }

    private var overlayView: LinearLayout? = null
    private var lastOverlayMs = 0L
    private var lastCheckMs = 0L
    private val mainHandler = Handler(Looper.getMainLooper())

    override fun onServiceConnected() {
        super.onServiceConnected()
        startGuardForeground()
    }

    private fun startGuardForeground() {
        try {
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Focused Study Guard",
                NotificationManager.IMPORTANCE_DEFAULT
            ).apply {
                description = "Keeps Focused Pro app blocking active in the background"
                setSound(null, null)
                enableVibration(false)
                setShowBadge(false)
            }
            nm.createNotificationChannel(channel)

            val launchIntent = Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
            }
            val pendingIntent = PendingIntent.getActivity(
                this,
                0,
                launchIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

            val notif: Notification = NotificationCompat.Builder(this, CHANNEL_ID)
                .setSmallIcon(R.mipmap.ic_launcher)
                .setContentTitle("Focused Pro Guard Active")
                .setContentText("App, Shorts/Reels & schedule protection is running.")
                .setOngoing(true)
                .setSilent(true)
                .setPriority(NotificationCompat.PRIORITY_DEFAULT)
                .setContentIntent(pendingIntent)
                .build()

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                startForeground(NOTIF_ID, notif, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
            } else {
                startForeground(NOTIF_ID, notif)
            }
        } catch (_: Throwable) {
            // Never crash onServiceConnected
        }
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        try {
            val pkg = event?.packageName?.toString() ?: return
            if (pkg == packageName || pkg == "com.android.systemui") return

            val now = System.currentTimeMillis()
            val isWindowState = event.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED
            if (!isWindowState && now - lastCheckMs < 300) {
                return
            }
            lastCheckMs = now

            val prefs = getSharedPreferences("focused_prefs", Context.MODE_PRIVATE)
            val manualActive = prefs.getBoolean("manual_focus_active", false) &&
                prefs.getLong("manual_focus_end_ms", 0L) > now

            val cfgStr = prefs.getString("block_config_json", null) ?: return
            val cfg = JSONObject(cfgStr)

            val isPro = BuildConfig.IS_PRO_VERSION || cfg.optBoolean("isPro", false)
            val rewardUnlocked = isPro || cfg.optLong("rewardExpiryMs", 0L) > now
            val scheduleActive = cfg.optBoolean("autoScheduleBlock", false) &&
                rewardUnlocked && isInsideSchedule(cfg)

            if (!manualActive && !scheduleActive) return

            // Anti-uninstall shield: ONLY check PackageInstaller / Settings App Info, or an actual Dialog popup on a launcher
            val isSettingsOrInstaller = pkg == "com.android.settings" ||
                pkg == "com.google.android.packageinstaller" ||
                pkg == "com.android.packageinstaller" ||
                pkg == "com.miui.packageinstaller" ||
                pkg == "com.miui.securitycenter"
            val clsName = event.className?.toString() ?: ""
            val isLauncherUninstallDialog = isWindowState &&
                clsName.contains("Dialog", ignoreCase = true) &&
                (pkg.contains("launcher", ignoreCase = true) ||
                    pkg == "com.miui.home" ||
                    pkg == "com.mi.android.globallauncher")

            if (isSettingsOrInstaller || isLauncherUninstallDialog) {
                if (isFocusedUninstallOrStopScreen(rootInActiveWindow, isLauncherUninstallDialog)) {
                    triggerBlock(
                        "Strict Lock Active: You cannot uninstall or stop Focused until your session finishes.",
                        exitPlayerFirst = false
                    )
                }
                return
            }

            val blockedArr = cfg.optJSONArray("blockedPkgs")
            var isBlockedPkg = false
            if (blockedArr != null) {
                for (i in 0 until blockedArr.length()) {
                    if (blockedArr.optString(i) == pkg) {
                        isBlockedPkg = true
                        break
                    }
                }
            }

            if (isBlockedPkg) {
                triggerBlock("Stay locked in—distracting apps are guarded.", exitPlayerFirst = true)
                return
            }

            val reelsOnly = cfg.optBoolean("reelsOnly", true)
            if (reelsOnly && (pkg == "com.google.android.youtube" || pkg == "com.instagram.android")) {
                if (isShortFormFeedVisible(rootInActiveWindow, pkg, 0)) {
                    triggerBlock("Reels & Shorts are blocked during Focus", exitPlayerFirst = true)
                }
            }
        } catch (_: Throwable) {
            // Never allow an uncaught exception to mark the AccessibilityService as malfunctioning
        }
    }

    private fun isFocusedUninstallOrStopScreen(root: AccessibilityNodeInfo?, isDialogOnly: Boolean): Boolean {
        if (root == null) return false
        var hasFocusedName = false
        var hasDangerAction = false
        var hasExactUninstallPrompt = false

        fun scan(node: AccessibilityNodeInfo?, depth: Int) {
            if (node == null || depth > 12) return
            try {
                val txt = ((node.text?.toString() ?: "") + " " + (node.contentDescription?.toString() ?: "")).trim()
                if (txt.isNotEmpty()) {
                    if (txt.contains("Uninstall Focused", ignoreCase = true) ||
                        txt.contains("Uninstall \"Focused", ignoreCase = true) ||
                        txt.contains("Do you want to uninstall this app", ignoreCase = true)
                    ) {
                        hasExactUninstallPrompt = true
                    }
                    if (txt.contains("Focused", ignoreCase = true) || txt.contains("com.garbsun.focused", ignoreCase = true)) {
                        hasFocusedName = true
                    }
                    if (txt.equals("Uninstall", ignoreCase = true) ||
                        txt.equals("Force stop", ignoreCase = true) ||
                        txt.contains("Use Focused", ignoreCase = true) ||
                        txt.equals("Clear data", ignoreCase = true)
                    ) {
                        hasDangerAction = true
                    }
                }
                for (i in 0 until node.childCount) {
                    scan(node.getChild(i), depth + 1)
                }
            } catch (_: Throwable) {}
        }

        scan(root, 0)
        if (isDialogOnly) {
            return hasExactUninstallPrompt || (hasFocusedName && hasDangerAction)
        }
        return hasFocusedName && (hasDangerAction || hasExactUninstallPrompt)
    }

    private fun isInsideSchedule(cfg: JSONObject): Boolean {
        val slots = cfg.optJSONArray("scheduleSlots") ?: return false
        val cal = Calendar.getInstance()
        val cur = cal.get(Calendar.HOUR_OF_DAY) * 60 + cal.get(Calendar.MINUTE)
        for (i in 0 until slots.length()) {
            val s = slots.optJSONObject(i) ?: continue
            if (!s.optBoolean("enabled", false)) continue
            val st = s.optString("start").split(":")
            val en = s.optString("end").split(":")
            if (st.size != 2 || en.size != 2) continue
            val startM = st[0].toIntOrNull()?.times(60)?.plus(st[1].toIntOrNull() ?: 0) ?: continue
            val endM = en[0].toIntOrNull()?.times(60)?.plus(en[1].toIntOrNull() ?: 0) ?: continue
            val inside = if (endM >= startM) (cur in startM until endM) else (cur >= startM || cur < endM)
            if (inside) return true
        }
        return false
    }

    private fun isShortFormFeedVisible(node: AccessibilityNodeInfo?, pkg: String, depth: Int): Boolean {
        if (node == null || depth > 12) return false
        return try {
            val id = node.viewIdResourceName ?: ""
            if (pkg == "com.google.android.youtube" && id.contains("reel", ignoreCase = true)) return true
            if (pkg == "com.instagram.android" && id.contains("clips", ignoreCase = true)) return true
            for (i in 0 until node.childCount) {
                if (isShortFormFeedVisible(node.getChild(i), pkg, depth + 1)) return true
            }
            false
        } catch (_: Throwable) {
            false
        }
    }

    private fun triggerBlock(message: String, exitPlayerFirst: Boolean) {
        if (exitPlayerFirst) {
            performGlobalAction(GLOBAL_ACTION_BACK)
            mainHandler.postDelayed({
                performGlobalAction(GLOBAL_ACTION_HOME)
            }, 130L)
        } else {
            performGlobalAction(GLOBAL_ACTION_BACK)
            mainHandler.postDelayed({ performGlobalAction(GLOBAL_ACTION_HOME) }, 100L)
        }

        val now = System.currentTimeMillis()
        if (now - lastOverlayMs < 2000) return
        lastOverlayMs = now
        if (!Settings.canDrawOverlays(this)) return

        mainHandler.postDelayed({ showTransparentOwlOverlay(message) }, 160L)
    }

    private fun showTransparentOwlOverlay(message: String) {
        try {
            val wm = getSystemService(WINDOW_SERVICE) as WindowManager
            overlayView?.let { try { wm.removeViewImmediate(it) } catch (_: Exception) {} }

            val container = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                setBackgroundColor(Color.parseColor("#88060914"))
                setPadding(48, 48, 48, 48)
            }

            val owlView = ImageView(this).apply {
                try {
                    val source = ImageDecoder.createSource(resources, R.drawable.owl_strict)
                    val drawable = ImageDecoder.decodeDrawable(source)
                    setImageDrawable(drawable)
                    if (drawable is AnimatedImageDrawable) drawable.start()
                } catch (_: Throwable) {
                    setImageResource(R.mipmap.ic_launcher)
                }
            }
            container.addView(owlView, LinearLayout.LayoutParams(480, 480))

            val card = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                setBackgroundColor(Color.parseColor("#F00D1326"))
                setPadding(48, 36, 48, 36)
            }
            val title = TextView(this).apply {
                text = "Focused Mode Active"
                textSize = 20f
                setTextColor(Color.parseColor("#F1F5F9"))
                gravity = Gravity.CENTER
            }
            val sub = TextView(this).apply {
                text = message
                textSize = 14f
                setTextColor(Color.parseColor("#94A3B8"))
                gravity = Gravity.CENTER
                setPadding(0, 12, 0, 24)
            }
            val btn = Button(this).apply {
                text = "Back to Study"
                setBackgroundColor(Color.parseColor("#38BDF8"))
                setTextColor(Color.parseColor("#040814"))
                setOnClickListener {
                    overlayView?.let { try { wm.removeViewImmediate(it) } catch (_: Exception) {} }
                    overlayView = null
                }
            }
            card.addView(title)
            card.addView(sub)
            card.addView(btn)
            container.addView(card)

            val params = WindowManager.LayoutParams(
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT
            )
            overlayView = container
            wm.addView(container, params)
        } catch (_: Throwable) {
            overlayView = null
        }
    }

    override fun onDestroy() {
        overlayView?.let {
            try { (getSystemService(WINDOW_SERVICE) as WindowManager).removeViewImmediate(it) } catch (_: Exception) {}
        }
        overlayView = null
        try { stopForeground(STOP_FOREGROUND_REMOVE) } catch (_: Throwable) {}
        super.onDestroy()
    }

    override fun onInterrupt() {}
}
