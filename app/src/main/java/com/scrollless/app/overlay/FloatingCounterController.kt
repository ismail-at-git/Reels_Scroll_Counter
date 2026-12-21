package com.scrollless.app.overlay

import android.content.Context
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.WindowManager
import android.widget.TextView
import com.scrollless.app.R
import com.scrollless.app.data.preferences.AppSettings
import com.scrollless.app.data.preferences.SettingsRepository
import com.scrollless.app.data.repository.DailyUsageRepository
import com.scrollless.app.diagnostics.DiagnosticRecorder
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Shows the persisted daily total in a small accessibility overlay. The overlay never decides
 * what counts as a Reel; it only displays the repository value. It is attached through the
 * accessibility service's window token, so no SYSTEM_ALERT_WINDOW permission is needed.
 */
class FloatingCounterController(
    private val context: Context,
    private val scope: CoroutineScope,
    private val repository: DailyUsageRepository,
    private val settingsRepository: SettingsRepository,
    private val diagnostics: DiagnosticRecorder,
) {
    private val windowManager = context.getSystemService(WindowManager::class.java)
    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop

    private var view: TextView? = null
    private var layoutParams: WindowManager.LayoutParams? = null
    private var countJob: Job? = null

    fun show(settings: AppSettings) {
        if (!settings.overlayEnabled || view != null) return

        val label = TextView(context).apply {
            setTextColor(Color.WHITE)
            textSize = 14f
            setPadding(dp(12), dp(8), dp(12), dp(8))
            background = GradientDrawable().apply {
                cornerRadius = dp(14).toFloat()
                setColor(0xCC0F1115.toInt())
            }
            contentDescription = context.getString(R.string.overlay_description)
            text = context.getString(R.string.overlay_loading)
        }

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            // Not focusable and not modal: touches outside the widget still reach Instagram.
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = if (settings.overlayX >= 0) settings.overlayX else dp(16)
            y = if (settings.overlayY >= 0) settings.overlayY else dp(120)
            title = "ScrollLessCounter"
        }

        label.setOnTouchListener(DragListener(params))
        try {
            windowManager.addView(label, params)
        } catch (e: RuntimeException) {
            diagnostics.record("overlay_error", e::class.java.simpleName)
            return
        }
        view = label
        layoutParams = params
        countJob = scope.launch {
            repository.observeToday().collect { label.text = context.getString(R.string.overlay_count, it) }
        }
    }

    fun hide() {
        countJob?.cancel()
        countJob = null
        view?.let { runCatching { windowManager.removeViewImmediate(it) } }
        view = null
        layoutParams = null
    }

    private inner class DragListener(private val params: WindowManager.LayoutParams) : View.OnTouchListener {
        private var downRawX = 0f
        private var downRawY = 0f
        private var startX = 0
        private var startY = 0
        private var dragging = false

        override fun onTouch(v: View, event: MotionEvent): Boolean {
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downRawX = event.rawX
                    downRawY = event.rawY
                    startX = params.x
                    startY = params.y
                    dragging = false
                    return true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = event.rawX - downRawX
                    val dy = event.rawY - downRawY
                    if (!dragging && hypot(dx, dy) > touchSlop) dragging = true
                    if (dragging) {
                        params.x = clamp(startX + dx.roundToInt(), v.width, context.resources.displayMetrics.widthPixels)
                        params.y = clamp(startY + dy.roundToInt(), v.height, context.resources.displayMetrics.heightPixels)
                        runCatching { windowManager.updateViewLayout(v, params) }
                    }
                    return true
                }
                MotionEvent.ACTION_UP -> {
                    // Persist once per gesture, not on every move.
                    if (dragging) {
                        val x = params.x
                        val y = params.y
                        scope.launch { settingsRepository.saveOverlayPosition(x, y) }
                    } else {
                        v.performClick()
                    }
                    dragging = false
                    return true
                }
                MotionEvent.ACTION_CANCEL -> {
                    dragging = false
                    return true
                }
            }
            return false
        }
    }

    private fun clamp(value: Int, size: Int, screen: Int): Int = value.coerceIn(0, max(0, screen - size))

    private fun dp(value: Int): Int = (value * context.resources.displayMetrics.density).roundToInt()
}
