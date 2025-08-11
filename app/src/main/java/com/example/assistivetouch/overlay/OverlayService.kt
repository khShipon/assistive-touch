package com.example.assistivetouch.overlay

import android.app.Service
import android.content.Context
import android.content.Intent
import android.graphics.PixelFormat
import android.media.AudioManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.provider.Settings
import android.view.Gravity
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.Button
import com.example.assistivetouch.R
import kotlin.math.abs

class OverlayService : Service() {

    private lateinit var windowManager: WindowManager
    private var bubbleView: View? = null
    private var panelView: View? = null

    private lateinit var bubbleParams: WindowManager.LayoutParams
    private lateinit var panelParams: WindowManager.LayoutParams

    private val audioManager by lazy { getSystemService(Context.AUDIO_SERVICE) as AudioManager }
    private var isPanelVisible = false

    // New: handler and runnable for auto-hide panel after volume change
    private val handler = Handler(Looper.getMainLooper())
    private var hidePanelRunnable: Runnable? = null

    // New: alpha states for bubble visibility
    private val DIM_ALPHA = 0.5f
    private val ACTIVE_ALPHA = 1.0f

    override fun onCreate() {
        super.onCreate()

        if (!Settings.canDrawOverlays(this)) {
            stopSelf()
            return
        }

        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager

        createBubble()
        createPanel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        // Keep service running; overlay remains until user stops service/app
        return START_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun createBubble() {
        if (bubbleView != null) return

        val inflater = LayoutInflater.from(this)
        bubbleView = inflater.inflate(R.layout.overlay_bubble, null)

        val type =
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O)
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
            else
                @Suppress("DEPRECATION") WindowManager.LayoutParams.TYPE_PHONE

        bubbleParams = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            type,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        )
        bubbleParams.gravity = Gravity.TOP or Gravity.START
        bubbleParams.x = 0
        bubbleParams.y = 200

        bubbleView!!.alpha = DIM_ALPHA
        bubbleView!!.setOnTouchListener(DraggableTouchListener())

        try {
            windowManager.addView(bubbleView, bubbleParams)
        } catch (_: Exception) {
        }
    }

    private fun createPanel() {
        if (panelView != null) return

        val inflater = LayoutInflater.from(this)
        panelView = inflater.inflate(R.layout.overlay_panel, null)

        val type =
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O)
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
            else
                @Suppress("DEPRECATION") WindowManager.LayoutParams.TYPE_PHONE

        panelParams = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            type,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        )
        panelParams.gravity = Gravity.TOP or Gravity.START
        panelParams.x = 0
        panelParams.y = 0

        panelView!!.findViewById<Button>(R.id.btnVolumeUp).setOnClickListener {
            adjustVolume(true)
            scheduleAutoHidePanel()
        }
        panelView!!.findViewById<Button>(R.id.btnVolumeDown).setOnClickListener {
            adjustVolume(false)
            scheduleAutoHidePanel()
        }
    }

    private fun togglePanel() {
        if (panelView == null) return

        if (isPanelVisible) {
            cancelAutoHidePanel()
            try {
                windowManager.removeView(panelView)
            } catch (_: Exception) {
            }
            isPanelVisible = false
            setBubbleAlpha(DIM_ALPHA)
        } else {
            // Position panel to the right of bubble if possible, else to the left
            val bubbleW = bubbleView?.width ?: dp(56)
            val bubbleH = bubbleView?.height ?: dp(56)
            val screenW = resources.displayMetrics.widthPixels
            val screenH = resources.displayMetrics.heightPixels

            var px = bubbleParams.x + bubbleW
            val panelWidthEstimate = dp(160)
            if (px + panelWidthEstimate > screenW) {
                px = bubbleParams.x - panelWidthEstimate
                if (px < 0) px = 0
            }
            var py = bubbleParams.y
            if (py + bubbleH > screenH - dp(48)) {
                py = screenH - dp(48) - bubbleH
            }
            if (py < 0) py = 0

            panelParams.x = px
            panelParams.y = py

            cancelAutoHidePanel()
            try {
                windowManager.addView(panelView, panelParams)
            } catch (_: Exception) {
            }
            isPanelVisible = true
            setBubbleAlpha(ACTIVE_ALPHA)
        }
    }

    private fun scheduleAutoHidePanel(delayMs: Long = 2000L) {
        if (!isPanelVisible) return
        cancelAutoHidePanel()
        hidePanelRunnable = Runnable {
            if (isPanelVisible) {
                try {
                    windowManager.removeView(panelView)
                } catch (_: Exception) {
                }
                isPanelVisible = false
                setBubbleAlpha(DIM_ALPHA)
            }
        }
        handler.postDelayed(hidePanelRunnable!!, delayMs)
    }

    private fun cancelAutoHidePanel() {
        hidePanelRunnable?.let { handler.removeCallbacks(it) }
        hidePanelRunnable = null
    }

    private fun setBubbleAlpha(alpha: Float) {
        bubbleView?.alpha = alpha
    }

    private fun adjustVolume(raise: Boolean) {
        val direction = if (raise) AudioManager.ADJUST_RAISE else AudioManager.ADJUST_LOWER
        audioManager.adjustStreamVolume(
            AudioManager.STREAM_MUSIC,
            direction,
            AudioManager.FLAG_SHOW_UI
        )
    }

    override fun onDestroy() {
        super.onDestroy()
        cancelAutoHidePanel()
        try {
            bubbleView?.let { windowManager.removeView(it) }
        } catch (_: Exception) {
        }
        try {
            panelView?.let { windowManager.removeView(it) }
        } catch (_: Exception) {
        }
        bubbleView = null
        panelView = null
    }

    private inner class DraggableTouchListener : View.OnTouchListener {
        private var initialX = 0
        private var initialY = 0
        private var initialTouchX = 0f
        private var initialTouchY = 0f
        private var isDragging = false

        override fun onTouch(v: View, event: MotionEvent): Boolean {
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    initialX = bubbleParams.x
                    initialY = bubbleParams.y
                    initialTouchX = event.rawX
                    initialTouchY = event.rawY
                    isDragging = false
                    setBubbleAlpha(ACTIVE_ALPHA)
                    return true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = (event.rawX - initialTouchX).toInt()
                    val dy = (event.rawY - initialTouchY).toInt()
                    if (!isDragging && (abs(dx) > dp(4) || abs(dy) > dp(4))) {
                        isDragging = true
                        if (isPanelVisible) {
                            // Hide panel while dragging the bubble
                            togglePanel()
                        }
                    }
                    if (isDragging) {
                        bubbleParams.x = clampX(initialX + dx)
                        bubbleParams.y = clampY(initialY + dy)
                        try {
                            windowManager.updateViewLayout(bubbleView, bubbleParams)
                        } catch (_: Exception) {
                        }
                    }
                    return true
                }
                MotionEvent.ACTION_UP -> {
                    if (!isDragging) {
                        // treat as click
                        togglePanel()
                    } else {
                        // Drag ended; set alpha based on panel visibility
                        setBubbleAlpha(if (isPanelVisible) ACTIVE_ALPHA else DIM_ALPHA)
                    }
                    return true
                }
            }
            return false
        }
    }

    private fun clampX(x: Int): Int {
        val screenW = resources.displayMetrics.widthPixels
        val w = bubbleView?.width ?: dp(56)
        return x.coerceIn(0, screenW - w)
    }

    private fun clampY(y: Int): Int {
        val screenH = resources.displayMetrics.heightPixels
        val h = bubbleView?.height ?: dp(56)
        return y.coerceIn(0, screenH - h)
    }

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()
}