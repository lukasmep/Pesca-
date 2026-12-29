package com.aetherbot.pescalite

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.Rect
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import kotlin.math.abs

class FishingBotService : AccessibilityService() {

    companion object {
        @Volatile var instance: FishingBotService? = null
        @Volatile var isFishingEnabled: Boolean = false
        @Volatile var waterXFrac: Float = 0.24f
        @Volatile var waterYFrac: Float = 0.45f
    }

    private val handler = Handler(Looper.getMainLooper())
    private val tracker = FishingTracker()
    private var wm: WindowManager? = null
    private var hudView: View? = null
    private var statusTv: TextView? = null
    private var toggleBtn: Button? = null

    private var lastBoxLeft = -1
    private var lastBoxTop = -1
    private var lastDragTime = 0L
    private var lastCastTime = 0L
    private var modalWasActive = false

    private val loopRunnable = object : Runnable {
        override fun run() {
            if (isFishingEnabled) {
                tick()
            }
            val delay = if (ScreenCaptureService.isActive) 85L else 180L
            handler.postDelayed(this, delay)
        }
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
        val prefs = getSharedPreferences("pesca_lite", Context.MODE_PRIVATE)
        waterXFrac = prefs.getFloat("water_x", 0.24f)
        waterYFrac = prefs.getFloat("water_y", 0.45f)
        showHud()
        handler.post(loopRunnable)
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {}
    override fun onInterrupt() {}

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        hideHud()
        instance = null
        super.onDestroy()
    }

    private fun showHud() {
        if (hudView != null) return
        wm = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(18, 12, 18, 12)
            setBackgroundColor(Color.parseColor("#CC141B24"))
            gravity = Gravity.CENTER_VERTICAL
        }
        toggleBtn = Button(this).apply {
            text = "🎣 Pesca: OFF"
            textSize = 12f
            setOnClickListener {
                isFishingEnabled = !isFishingEnabled
                text = if (isFishingEnabled) "🎣 Pesca: ON" else "🎣 Pesca: OFF"
                if (isFishingEnabled) tracker.reset() else setStatus("Parado")
            }
        }
        statusTv = TextView(this).apply {
            text = "  Pronto"
            setTextColor(Color.WHITE)
            textSize = 12f
        }
        root.addView(toggleBtn)
        root.addView(statusTv)

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O)
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
            else
                @Suppress("DEPRECATION") WindowManager.LayoutParams.TYPE_PHONE,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
            y = 40
        }

        var dX = 0f; var dY = 0f; var initX = 0; var initY = 0
        root.setOnTouchListener { _, e ->
            when (e.action) {
                MotionEvent.ACTION_DOWN -> {
                    initX = params.x; initY = params.y; dX = e.rawX; dY = e.rawY; false
                }
                MotionEvent.ACTION_MOVE -> {
                    params.x = initX + (e.rawX - dX).toInt()
                    params.y = initY + (e.rawY - dY).toInt()
                    wm?.updateViewLayout(root, params); true
                }
                else -> false
            }
        }
        wm?.addView(root, params)
        hudView = root
    }

    private fun hideHud() {
        hudView?.let { runCatching { wm?.removeView(it) } }
        hudView = null
    }

    private fun setStatus(msg: String) {
        handler.post { statusTv?.text = "  $msg" }
    }

    private fun tick() {
        val frame: Bitmap? = ScreenCaptureService.latestBitmap
        if (frame == null || frame.isRecycled) {
            setStatus("Ative Captura Rápida!")
            return
        }
        val now = System.currentTimeMillis()
        val activeRect: Rect? = if (tracker.isFishingActive(frame)) tracker.getAquariumRect(frame.width, frame.height) else null
        if (activeRect != null) {
            modalWasActive = true
            if (lastBoxLeft >= 0 && (abs(activeRect.left - lastBoxLeft) > 8 || abs(activeRect.top - lastBoxTop) > 8)) {
                tracker.reset()
            }
            lastBoxLeft = activeRect.left
            lastBoxTop = activeRect.top

            val res = tracker.processFrame(frame, now, activeRect)
            if (res.isCalibrating) {
                setStatus("Calibrando aquário...")
            } else if (res.shouldClick && res.clickTarget != null && now - lastDragTime >= res.minDelayMs) {
                lastDragTime = now
                tap(res.clickTarget.x, res.clickTarget.y, res.holdMs)
                setStatus("Peixe (${res.clickTarget.x.toInt()},${res.clickTarget.y.toInt()})")
            } else if (res.fishPos != null) {
                setStatus("No centro ✓")
            }
        } else {
            if (modalWasActive) tracker.resetMotionState()
            modalWasActive = false
            if (now - lastCastTime >= 750L) {
                lastCastTime = now
                tap(frame.width * waterXFrac, frame.height * waterYFrac, 45L)
                setStatus("Jogando isca...")
            }
        }
    }

    private fun tap(x: Float, y: Float, holdMs: Long) {
        val path = Path().apply { moveTo(x, y) }
        val gesture = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0L, holdMs.coerceAtLeast(20L)))
            .build()
        dispatchGesture(gesture, null, null)
    }
}
