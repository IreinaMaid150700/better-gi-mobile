package io.github.ireinamaid150700.skiptale.overlay

import android.accessibilityservice.AccessibilityService
import android.annotation.SuppressLint
import android.content.Context
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.annotation.StringRes
import androidx.core.content.edit
import io.github.ireinamaid150700.skiptale.AppState
import io.github.ireinamaid150700.skiptale.R
import io.github.ireinamaid150700.skiptale.capture.ScreenMetrics
import io.github.ireinamaid150700.skiptale.core.engine.TapPoints
import io.github.ireinamaid150700.skiptale.core.geometry.ScreenPoint
import io.github.ireinamaid150700.skiptale.input.AccessibilityTouchInput
import io.github.ireinamaid150700.skiptale.input.TouchInput
import io.github.ireinamaid150700.skiptale.log.AppLog
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Nút nổi bản spike: tay cầm để kéo, nút 📷 chụp ảnh mẫu, nút 👆 chạm thử điểm tua.
 * Cửa sổ `TYPE_ACCESSIBILITY_OVERLAY` của [service] nên không cần quyền hiển thị đè.
 * Mọi hàm gọi trên main thread, sau `onServiceConnected`.
 */
class OverlayController(private val service: AccessibilityService) {

    private val prefs = service.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val handler = Handler(Looper.getMainLooper())
    private val touch: TouchInput = AccessibilityTouchInput()

    private var root: View? = null

    /** WindowManager của chính Accessibility service (mang token của service). */
    private val windowManager: WindowManager
        get() = service.getSystemService(Context.WINDOW_SERVICE) as WindowManager

    fun show() {
        if (root != null) return
        val lp = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = prefs.getInt(KEY_X, 0)
            y = prefs.getInt(KEY_Y, defaultY())
        }
        val view = buildView(lp)
        windowManager.addView(view, lp)
        root = view
    }

    fun hide() {
        handler.removeCallbacksAndMessages(null)
        val view = root ?: return
        root = null
        try {
            windowManager.removeView(view)
        } catch (e: IllegalArgumentException) {
            AppLog.w("overlay already removed")
        }
    }

    /** 40% chiều cao màn hình ngang: game chạy ngang, nên nút luôn nằm trong màn hình khi vào game. */
    private fun defaultY(): Int {
        val (w, h) = ScreenMetrics.realSize(service)
        return (min(w, h) * DEFAULT_Y_FRACTION).roundToInt()
    }

    private fun buildView(lp: WindowManager.LayoutParams): View {
        val handle = View(service).apply {
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(HANDLE_COLOR)
            }
            layoutParams = LinearLayout.LayoutParams(dp(HANDLE_DP), dp(HANDLE_DP)).apply {
                gravity = Gravity.CENTER_HORIZONTAL
                bottomMargin = dp(4)
            }
            setOnTouchListener(DragListener(lp))
        }
        return LinearLayout(service).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            background = GradientDrawable().apply {
                cornerRadius = dp(12).toFloat()
                setColor(BACKGROUND_COLOR)
            }
            setPadding(dp(6), dp(6), dp(6), dp(6))
            addView(handle)
            addView(iconButton(R.string.overlay_sample_icon, R.string.overlay_sample_label, R.string.overlay_sample) { onSampleClick() })
            addView(iconButton(R.string.overlay_test_tap_icon, R.string.overlay_test_tap_label, R.string.overlay_test_tap) { onTestTapClick() })
        }
    }

    /**
     * Icon emoji và nhãn chữ trắng. Chiều rộng cố định: khi để WRAP_CONTENT, chữ trong cửa sổ overlay
     * đo ra rộng 0 nên nút chỉ còn padding và chữ không hiện.
     */
    private fun iconButton(
        @StringRes icon: Int,
        @StringRes label: Int,
        @StringRes description: Int,
        onClick: () -> Unit,
    ): TextView =
        TextView(service).apply {
            text = "${service.getString(icon)}\n${service.getString(label)}"
            setTextColor(TEXT_COLOR)
            contentDescription = service.getString(description)
            textSize = LABEL_SP
            gravity = Gravity.CENTER
            setPadding(dp(8), dp(6), dp(8), dp(6))
            isClickable = true
            setOnClickListener { onClick() }
            layoutParams = LinearLayout.LayoutParams(dp(BUTTON_DP), LinearLayout.LayoutParams.WRAP_CONTENT)
        }

    private fun onSampleClick() {
        if (!AppState.captureActive.value) {
            Toast.makeText(service, R.string.need_capture, Toast.LENGTH_SHORT).show()
            return
        }
        AppState.sampleRequests.tryEmit(Unit)
    }

    /** Chờ 1.5 giây để người dùng kịp nhấc tay khỏi màn hình, rồi chạm vào điểm tua. */
    private fun onTestTapClick() {
        handler.postDelayed({ testTap() }, TEST_TAP_DELAY_MS)
    }

    private fun testTap() {
        val point = AppState.geometry?.let { it.toScreen(TapPoints.advance(it.frameWidth, it.frameHeight)) }
            ?: ScreenMetrics.realSize(service).let { (w, h) -> ScreenPoint(w / 2f, h / 2f) }
        AppLog.i("test tap at ${point.x},${point.y}")
        if (!touch.tap(point)) AppLog.w("test tap rejected")
    }

    private fun dp(value: Int): Int = (value * service.resources.displayMetrics.density).roundToInt()

    /** Kéo tay cầm để di chuyển cả nút nổi; giữ nút trong màn hình và lưu vị trí khi thả tay. */
    @SuppressLint("ClickableViewAccessibility")
    private inner class DragListener(private val lp: WindowManager.LayoutParams) : View.OnTouchListener {
        private var downRawX = 0f
        private var downRawY = 0f
        private var startX = 0
        private var startY = 0
        private var maxX = 0
        private var maxY = 0

        override fun onTouch(v: View, event: MotionEvent): Boolean {
            val view = root ?: return false
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downRawX = event.rawX
                    downRawY = event.rawY
                    startX = lp.x
                    startY = lp.y
                    val (w, h) = ScreenMetrics.realSize(service)
                    maxX = max(0, w - view.width)
                    maxY = max(0, h - view.height)
                }
                MotionEvent.ACTION_MOVE -> {
                    lp.x = (startX + (event.rawX - downRawX).roundToInt()).coerceIn(0, maxX)
                    lp.y = (startY + (event.rawY - downRawY).roundToInt()).coerceIn(0, maxY)
                    windowManager.updateViewLayout(view, lp)
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> prefs.edit {
                    putInt(KEY_X, lp.x)
                    putInt(KEY_Y, lp.y)
                }
            }
            return true
        }
    }

    private companion object {
        const val PREFS_NAME = "overlay"
        const val KEY_X = "x"
        const val KEY_Y = "y"
        const val DEFAULT_Y_FRACTION = 0.40
        const val TEST_TAP_DELAY_MS = 1500L
        const val HANDLE_DP = 16
        const val LABEL_SP = 14f
        const val BUTTON_DP = 56
        const val TEXT_COLOR = 0xFFFFFFFF.toInt()
        const val BACKGROUND_COLOR = 0xCC202124.toInt()
        const val HANDLE_COLOR = 0xFFBDC1C6.toInt()
    }
}
