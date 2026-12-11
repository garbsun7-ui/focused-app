package com.garbsun.focused

import android.accessibilityservice.AccessibilityService
import android.content.Context
import android.graphics.Color
import android.graphics.ImageDecoder
import android.graphics.PixelFormat
import android.graphics.drawable.AnimatedImageDrawable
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
import org.json.JSONObject
import java.util.Calendar

class FocusAccessibilityService : AccessibilityService() {

    private var overlayView: LinearLayout? = null
    private var lastOverlayMs = 0L

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        val pkg = event?.packageName?.toString() ?: return
        if (pkg == packageName || pkg == "com.android.systemui") return

        val prefs = getSharedPreferences("focused_prefs", Context.MODE_PRIVATE)
        val now = System.currentTimeMillis()
        val manualActive = prefs.getBoolean("manual_focus_active", false) &&
            prefs.getLong("manual_focus_end_ms", 0L) > now

        val cfgStr = prefs.getString("block_config_json", null) ?: return
        val cfg = try { JSONObject(cfgStr) } catch (_: Exception) { return }

        val isPro = BuildConfig.IS_PRO_VERSION || cfg.optBoolean("isPro", false)
        val rewardUnlocked = isPro || cfg.optLong("rewardExpiryMs", 0L) > now
        val scheduleActive = cfg.optBoolean("autoScheduleBlock", false) &&
            rewardUnlocked && isInsideSchedule(cfg)

        if (!manualActive && !scheduleActive) return

        val blockedArr = cfg.optJSONArray("blockedPkgs") ?: return
        var isBlockedPkg = false
        for (i in 0 until blockedArr.length()) {
            if (blockedArr.optString(i) == pkg) { isBlockedPkg = true; break }
        }
        val reelsOnly = cfg.optBoolean("reelsOnly", true)

        if (reelsOnly && (pkg == "com.google.android.youtube" || pkg == "com.instagram.android")) {
            if (isShortFormFeedVisible(rootInActiveWindow, pkg)) {
                triggerBlock(pkg, "Reels & Shorts are blocked during Focus")
            }
            return
        }

        if (isBlockedPkg) {
            triggerBlock(pkg, "Stay locked in—distracting apps are guarded.")
        }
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
            val startM = st[0].toInt() * 60 + st[1].toInt()
            val endM = en[0].toInt() * 60 + en[1].toInt()
            val inside = if (endM >= startM) (cur in startM until endM) else (cur >= startM || cur < endM)
            if (inside) return true
        }
        return false
    }

    private fun isShortFormFeedVisible(node: AccessibilityNodeInfo?, pkg: String): Boolean {
        if (node == null) return false
        val id = node.viewIdResourceName ?: ""
        if (pkg == "com.google.android.youtube" && id.contains("reel", ignoreCase = true)) return true
        if (pkg == "com.instagram.android" && id.contains("clips", ignoreCase = true)) return true
        for (i in 0 until node.childCount) {
            if (isShortFormFeedVisible(node.getChild(i), pkg)) return true
        }
        return false
    }

    private fun triggerBlock(pkg: String, message: String) {
        performGlobalAction(GLOBAL_ACTION_HOME)
        val now = System.currentTimeMillis()
        if (now - lastOverlayMs < 2000) return
        lastOverlayMs = now
        if (!Settings.canDrawOverlays(this)) return

        Handler(Looper.getMainLooper()).post { showTransparentOwlOverlay(message) }
    }

    private fun showTransparentOwlOverlay(message: String) {
        val wm = getSystemService(WINDOW_SERVICE) as WindowManager
        overlayView?.let { try { wm.removeView(it) } catch (_: Exception) {} }

        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setBackgroundColor(Color.TRANSPARENT)
            setPadding(48, 48, 48, 48)
        }

        val owlView = ImageView(this).apply {
            val source = ImageDecoder.createSource(resources, R.drawable.owl_strict)
            val drawable = ImageDecoder.decodeDrawable(source)
            setImageDrawable(drawable)
            if (drawable is AnimatedImageDrawable) drawable.start()
        }
        container.addView(owlView, LinearLayout.LayoutParams(520, 520))

        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setBackgroundColor(Color.parseColor("#E60D1326"))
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
                overlayView?.let { try { wm.removeView(it) } catch (_: Exception) {} }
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
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT
        )
        overlayView = container
        wm.addView(container, params)
    }

    override fun onInterrupt() {}
}
