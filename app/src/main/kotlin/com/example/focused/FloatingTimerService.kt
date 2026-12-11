package com.example.focused

import android.app.*
import android.content.Intent
import android.graphics.Color
import android.graphics.PixelFormat
import android.os.*
import android.view.Gravity
import android.view.WindowManager
import android.widget.TextView

class FloatingTimerService : Service() {
    private lateinit var wm: WindowManager
    private lateinit var timerPill: TextView
    private var countDown: CountDownTimer? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val mins = intent?.getIntExtra("minutes", 25) ?: 25
        startForegroundNotification()
        showFloatingPill(mins * 60 * 1000L)
        return START_STICKY
    }

    private fun showFloatingPill(durationMs: Long) {
        wm = getSystemService(WINDOW_SERVICE) as WindowManager
        timerPill = TextView(this).apply {
            setBackgroundColor(Color.parseColor("#E6131A2A"))
            setTextColor(Color.WHITE)
            textSize = 14f
            setPadding(28, 14, 28, 14)
        }
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.END
            x = 24
            y = 140
        }
        wm.addView(timerPill, params)

        countDown?.cancel()
        countDown = object : CountDownTimer(durationMs, 1000) {
            override fun onTick(ms: Long) {
                val m = (ms / 1000) / 60
                val s = (ms / 1000) % 60
                timerPill.text = "🔒 Focused %02d:%02d".format(m, s)
            }
            override fun onFinish() {
                FocusAccessibilityService.isFocusedModeActive = false
                stopSelf()
            }
        }.start()
    }

    private fun startForegroundNotification() {
        val chId = "focus_timer_channel"
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val ch = NotificationChannel(chId, "Focused Mode", NotificationManager.IMPORTANCE_LOW)
            getSystemService(NotificationManager::class.java).createNotificationChannel(ch)
        }
        val notif = Notification.Builder(this, chId)
            .setContentTitle("Focused Mode Active")
            .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
            .build()
        startForeground(1, notif)
    }

    override fun onDestroy() {
        countDown?.cancel()
        if (::timerPill.isInitialized) wm.removeView(timerPill)
        super.onDestroy()
    }

    override fun onBind(intent: Intent?) = null
}
