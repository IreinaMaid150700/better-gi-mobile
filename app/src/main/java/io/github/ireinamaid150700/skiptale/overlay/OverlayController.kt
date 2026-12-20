package io.github.ireinamaid150700.skiptale.overlay

import android.accessibilityservice.AccessibilityService
import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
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
import io.github.ireinamaid150700.skiptale.core.game.RunnerStatus
import io.github.ireinamaid150700.skiptale.log.AppLog
import io.github.ireinamaid150700.skiptale.ui.MainActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Nút nổi chính thức, từ trên xuống: chấm trạng thái (đồng thời là tay cầm để kéo), nút ⏻ bật/tắt tự động,
 * nút ⏭ chỉ tua không chọn, nút 📷 chụp ảnh mẫu. Cửa sổ `TYPE_ACCESSIBILITY_OVERLAY` của [service]
 * nên không cần quyền hiển thị đè. Mọi hàm gọi trên main thread, sau `onServiceConnected`.
 */
class OverlayController(private val service: AccessibilityService) {

    private val prefs = service.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private var root: View? = null

    /** Coroutine theo dõi [AppState] cho chấm và nút ⏭; tạo ở [show], hủy ở [hide]. */
    private var scope: CoroutineScope? = null

    /** Chấm trạng thái: tô màu theo [shownStatus]. */
    private val statusDot = GradientDrawable().apply {
        shape = GradientDrawable.OVAL
        setColor(COLOR_OFF)
    }

    /** Nền nút ⏭: trong suốt khi tắt, [TUA_ON_COLOR] khi bật. */
    private val tuaBackground = GradientDrawable().apply { setColor(Color.TRANSPARENT) }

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
        observeState()
    }

    fun hide() {
        scope?.cancel()
        scope = null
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
        tuaBackground.cornerRadius = dp(BUTTON_CORNER_DP).toFloat()
        val handle = View(service).apply {
            background = statusDot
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
            addView(
                iconButton(R.string.overlay_toggle_icon, R.string.overlay_toggle_label, R.string.overlay_toggle) {
                    onAutoSkipClick()
                },
            )
            addView(
                iconButton(R.string.overlay_tua_only_icon, R.string.overlay_tua_only_label, R.string.overlay_tua_only) {
                    onTuaOnlyClick()
                }.apply { background = tuaBackground },
            )
            addView(
                iconButton(R.string.overlay_sample_icon, R.string.overlay_sample_label, R.string.overlay_sample) {
                    onSampleClick()
                },
            )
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

    /** Đèn và nút ⏭ bám theo [AppState] trong suốt thời gian nút nổi hiện. */
    private fun observeState() {
        val s = CoroutineScope(Dispatchers.Main).also { scope = it }
        s.launch {
            combine(AppState.status, AppState.autoSkipEnabled, AppState.captureActive) { _, _, _ -> shownStatus() }
                .collect { statusDot.setColor(statusColor(it)) }
        }
        s.launch {
            AppState.tuaOnly.collect { tuaBackground.setColor(if (it) TUA_ON_COLOR else Color.TRANSPARENT) }
        }
    }

    /**
     * Trạng thái đưa lên đèn. [AppState.status] chỉ do runner ghi, mà runner chỉ chạy khi đang chụp:
     * khi chưa chụp, trạng thái có thể còn là OFF nên đèn sẽ không báo cần quyền chụp.
     * Vì vậy: tắt tự động thì OFF, bật mà chưa chụp thì NEED_CAPTURE, còn lại theo [AppState.status].
     */
    private fun shownStatus(): RunnerStatus = when {
        !AppState.autoSkipEnabled.value -> RunnerStatus.OFF
        !AppState.captureActive.value -> RunnerStatus.NEED_CAPTURE
        else -> AppState.status.value
    }

    private fun statusColor(status: RunnerStatus): Int = when (status) {
        RunnerStatus.OFF -> COLOR_OFF
        RunnerStatus.NEED_ACCESSIBILITY, RunnerStatus.NEED_CAPTURE -> COLOR_NEED
        RunnerStatus.PAUSED_NOT_GAME -> COLOR_PAUSED
        RunnerStatus.IDLE -> COLOR_IDLE
        RunnerStatus.IN_TALK -> COLOR_IN_TALK
        RunnerStatus.WAITING_USER_OPTION -> COLOR_WAITING
    }

    /** Bật/tắt tự động. Bật mà chưa chụp màn hình thì mở MainActivity để tự mở hộp thoại xin quyền. */
    private fun onAutoSkipClick() {
        val turnOn = !AppState.autoSkipEnabled.value
        AppState.autoSkipEnabled.value = turnOn
        if (turnOn && !AppState.captureActive.value) requestCapture()
    }

    private fun onTuaOnlyClick() {
        AppState.tuaOnly.value = !AppState.tuaOnly.value
    }

    private fun onSampleClick() {
        if (!AppState.captureActive.value) {
            Toast.makeText(service, R.string.need_capture, Toast.LENGTH_SHORT).show()
            return
        }
        AppState.sampleRequests.tryEmit(Unit)
    }

    private fun requestCapture() {
        service.startActivity(
            Intent(service, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                .putExtra(MainActivity.EXTRA_REQUEST_CAPTURE, true),
        )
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
        const val HANDLE_DP = 16
        const val BUTTON_DP = 56
        const val BUTTON_CORNER_DP = 8
        const val LABEL_SP = 14f
        const val TEXT_COLOR = 0xFFFFFFFF.toInt()
        const val BACKGROUND_COLOR = 0xCC202124.toInt()
        const val TUA_ON_COLOR = 0xFFFB8C00.toInt()
        const val COLOR_OFF = 0xFF9E9E9E.toInt()
        const val COLOR_NEED = 0xFFE53935.toInt()
        const val COLOR_PAUSED = 0xFFFFB300.toInt()
        const val COLOR_IDLE = 0xFF43A047.toInt()
        const val COLOR_IN_TALK = 0xFF1E88E5.toInt()
        const val COLOR_WAITING = 0xFFFB8C00.toInt()
    }
}
