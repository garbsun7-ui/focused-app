package com.garbsun.focused

import android.annotation.SuppressLint
import android.app.Service
import android.content.Intent
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.provider.Settings
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView

class MiniTimerService : Service() {

    companion object {
        var isShowing = false
    }

    private var wm: WindowManager? = null
    private var rootView: LinearLayout? = null
    private var timerText: TextView? = null
    private val handler = Handler(Looper.getMainLooper())
    private var seconds = 1500
    private var running = false
    private var stopwatch = false

    private val ticker = object : Runnable {
        override fun run() {
            if (running) {
                if (stopwatch) seconds++ else if (seconds > 0) seconds--
                updateLabel()
            }
            handler.postDelayed(this, 1000L)
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    @SuppressLint("ClickableViewAccessibility")
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (!Settings.canDrawOverlays(this)) {
            stopSelf()
            return START_NOT_STICKY
        }
        seconds = intent?.getIntExtra("seconds", 1500) ?: 1500
        running = intent?.getBooleanExtra("running", false) ?: false
        stopwatch = intent?.getBooleanExtra("stopwatch", false) ?: false

        if (rootView != null) {
            updateLabel()
            return START_STICKY
        }

        wm = getSystemService(WINDOW_SERVICE) as WindowManager
        val bg = GradientDrawable().apply {
            setColor(Color.parseColor("#EE0D1326"))
            cornerRadius = 60f
            setStroke(3, Color.parseColor("#38BDF8"))
        }

        val container = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = bg
            setPadding(26, 16, 26, 16)
        }

        val icon = ImageView(this).apply {
            setImageResource(R.mipmap.ic_launcher)
        }
        container.addView(icon, LinearLayout.LayoutParams(54, 54))

        val tv = TextView(this).apply {
            textSize = 16f
            setTextColor(Color.parseColor("#F1F5F9"))
            setPadding(18, 0, 18, 0)
        }
        timerText = tv
        container.addView(tv)

        val closeBtn = TextView(this).apply {
            text = "✕"
            textSize = 14f
            setTextColor(Color.parseColor("#94A3B8"))
            setPadding(10, 4, 4, 4)
            setOnClickListener { stopSelf() }
        }
        container.addView(closeBtn)

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = 40
            y = 220
        }

        var initX = 0
        var initY = 0
        var touchX = 0f
        var touchY = 0f
        container.setOnTouchListener { _: View, event: MotionEvent ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    initX = params.x
                    initY = params.y
                    touchX = event.rawX
                    touchY = event.rawY
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    params.x = initX + (event.rawX - touchX).toInt()
                    params.y = initY + (event.rawY - touchY).toInt()
                    try { wm?.updateViewLayout(container, params) } catch (_: Exception) {}
                    true
                }
                else -> false
            }
        }

        rootView = container
        wm?.addView(container, params)
        isShowing = true
        updateLabel()
        handler.removeCallbacks(ticker)
        handler.postDelayed(ticker, 1000L)
        return START_STICKY
    }

    private fun updateLabel() {
        val m = seconds / 60
        val s = seconds % 60
        timerText?.text = String.format("%02d:%02d", m, s)
    }

    override fun onDestroy() {
        handler.removeCallbacks(ticker)
        rootView?.let { try { wm?.removeViewImmediate(it) } catch (_: Exception) {} }
        rootView = null
        isShowing = false
        super.onDestroy()
    }
}
