package com.example.focused

import android.accessibilityservice.AccessibilityService
import android.content.Context
import android.content.Intent
import android.view.accessibility.AccessibilityEvent

class FocusAccessibilityService : AccessibilityService() {

    companion object {
        @Volatile var isFocusedModeActive = false
        @Volatile var reelsShortsOnly = false
        val blockedPackages = mutableSetOf<String>()

        fun reloadFromPrefs(context: Context) {
            val prefs = context.getSharedPreferences("focus_prefs", Context.MODE_PRIVATE)
            blockedPackages.clear()
            blockedPackages.addAll(prefs.getStringSet("blocked_packages", emptySet()) ?: emptySet())
            reelsShortsOnly = prefs.getBoolean("reels_shorts_only", false)
        }
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        reloadFromPrefs(this)
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (!isFocusedModeActive || event == null) return
        val pkg = event.packageName?.toString() ?: return
        if (pkg == packageName) return

        if (blockedPackages.contains(pkg)) {
            if (reelsShortsOnly && pkg == "com.google.android.youtube" && !isYouTubeShortsOpen()) return
            if (reelsShortsOnly && pkg == "com.instagram.android" && !isInstagramReelsOpen()) return

            val intent = Intent(this, MainActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            }
            startActivity(intent)
        }
    }

    private fun isYouTubeShortsOpen(): Boolean {
        val root = rootInActiveWindow ?: return false
        return root.findAccessibilityNodeInfosByViewId("com.google.android.youtube:id/reel_recycler").isNotEmpty()
    }

    private fun isInstagramReelsOpen(): Boolean {
        val root = rootInActiveWindow ?: return false
        return root.findAccessibilityNodeInfosByViewId("com.instagram.android:id/clips_viewer_view_pager").isNotEmpty()
    }

    override fun onInterrupt() {}
}
