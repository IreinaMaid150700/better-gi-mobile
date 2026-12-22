package io.github.ireinamaid150700.skiptale.overlay

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.hardware.display.DisplayManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.Display
import android.view.Gravity
import android.view.View
import android.view.ViewTreeObserver
import android.view.WindowManager
import androidx.core.content.ContextCompat
import io.github.ireinamaid150700.skiptale.core.diag.UidMask
import io.github.ireinamaid150700.skiptale.core.game.ScreenWindow
import io.github.ireinamaid150700.skiptale.core.game.UidCoverRule
import io.github.ireinamaid150700.skiptale.log.AppLog
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlin.math.abs

/** Những gì mảng che cần đọc từ hệ thống ở mỗi lần kiểm. Bản thật nằm trong dịch vụ Trợ năng. */
interface CoverEnvironment {
    /** Danh sách cửa sổ Android báo cho Trợ năng; `null` khi không đọc được. */
    fun windows(): List<ScreenWindow>?

    /** Gói của cửa sổ active; `null` khi không đọc được. */
    fun activePackage(): String?

    /** Máy đang khóa hoặc màn hình tắt. */
    fun isLocked(): Boolean

    /** Màn hình đang sáng: chỉ khi đó mới kiểm lại theo chu kỳ. */
    fun isScreenOn(): Boolean

    /** Kích thước màn hình thật theo hướng xoay hiện tại, gồm cả tai thỏ: (rộng, cao). */
    fun screenSize(): Pair<Int, Int>
}

/**
 * Mảng màu đặc che UID ở góc dưới phải khi Genshin còn hiện trên màn hình (issue 5).
 *
 * Cửa sổ `TYPE_ACCESSIBILITY_OVERLAY` riêng, tách khỏi nút nổi: không nhận chạm, không nhận focus, không có cờ chặn chụp,
 * Trợ năng bỏ qua. Có cửa sổ khi công tắc bật; ẩn hoặc hiện bằng đổi visibility, nên nút nổi chỉ phải đưa lên trên một lần.
 * Hiện hay ẩn do [UidCoverRule] quyết định ở mỗi lần kiểm: khi có sự kiện cửa sổ, khi màn hình sáng hoặc tắt, khi xoay,
 * và mỗi [POLL_MS] lúc công tắc bật và màn hình sáng, để một sự kiện bị lỡ không làm mảng che sai mãi.
 *
 * Mọi hàm chạy trên main thread.
 *
 * @param windowTracking bật hoặc tắt việc nhận sự kiện danh sách cửa sổ của dịch vụ Trợ năng; chỉ bật khi công tắc bật.
 * @param bubble nút nổi, được đưa lên trên mảng che mỗi khi cửa sổ mảng che được thêm.
 * @param locate vị trí thật trên màn hình của mảng che sau khi hệ thống đặt nó.
 */
class UidCoverController(
    private val context: Context,
    private val enabled: StateFlow<Boolean>,
    private val environment: CoverEnvironment,
    private val windowTracking: (Boolean) -> Unit,
    private val bubble: OverlayController? = null,
    private val locate: (View) -> IntArray = ::locationOnScreen,
) {
    private val handler = Handler(Looper.getMainLooper())

    private val windowManager: WindowManager
        get() = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager

    private var scope: CoroutineScope? = null
    private var view: View? = null
    private var params: WindowManager.LayoutParams? = null

    /** Công tắc bật (theo [enabled]) và bộ điều khiển đang chạy. */
    private var on = false
    private var showing = false
    private var polling = false

    /** Kích thước màn hình mà vị trí hiện tại tính theo; `null` khi chưa đặt. */
    private var placedFor: Pair<Int, Int>? = null

    /** Độ lệch đã học được giữa vị trí xin và vị trí thật, theo kích thước màn hình. */
    private val corrections = HashMap<Pair<Int, Int>, Pair<Int, Int>>()
    private var verify = Verify.DONE
    private var verifyRequestedAt = 0L
    private var lastWindowsLog: String? = null

    private enum class Verify { FIRST, AFTER_CORRECTION, DONE }

    private val poll = object : Runnable {
        override fun run() {
            check()
            if (verify != Verify.DONE && SystemClock.uptimeMillis() - verifyRequestedAt >= VERIFY_FALLBACK_MS) verifyPosition()
            if (polling) handler.postDelayed(this, POLL_MS)
        }
    }

    private val screenReceiver = object : BroadcastReceiver() {
        override fun onReceive(c: Context, intent: Intent) {
            check()
            if (intent.action == Intent.ACTION_SCREEN_OFF) stopPolling() else startPolling()
        }
    }

    private val displayListener = object : DisplayManager.DisplayListener {
        override fun onDisplayAdded(displayId: Int) = Unit
        override fun onDisplayRemoved(displayId: Int) = Unit
        override fun onDisplayChanged(displayId: Int) {
            if (displayId == Display.DEFAULT_DISPLAY) check()
        }
    }

    fun start() {
        if (scope != null) return
        val s = CoroutineScope(Dispatchers.Main.immediate).also { scope = it }
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_USER_PRESENT)
        }
        ContextCompat.registerReceiver(context, screenReceiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
        context.getSystemService(DisplayManager::class.java).registerDisplayListener(displayListener, handler)
        s.launch { enabled.collect { setOn(it) } }
    }

    /** Dịch vụ Trợ năng báo cửa sổ đổi. */
    fun onWindowsChanged() = check()

    /** Trợ năng ngắt: gỡ mảng che, ngừng mọi việc nền. */
    fun stop() {
        scope?.cancel()
        scope = null
        runCatching { context.unregisterReceiver(screenReceiver) }
        context.getSystemService(DisplayManager::class.java).unregisterDisplayListener(displayListener)
        stopPolling()
        removeWindow()
        on = false
    }

    private fun setOn(value: Boolean) {
        if (value == on) return
        on = value
        windowTracking(value)
        if (value) {
            AppLog.i("uid cover on")
            addWindow()
            check()
            startPolling()
        } else {
            stopPolling()
            removeWindow()
            AppLog.i("uid cover off")
        }
    }

    private fun check() {
        if (!on) return
        val (w, h) = environment.screenSize()
        val windows = environment.windows()
        val active = environment.activePackage()
        logWindows(windows, active)
        val show = UidCoverRule.shouldShow(
            enabled = true,
            accessibilityConnected = true,
            locked = environment.isLocked(),
            screenWidth = w,
            screenHeight = h,
            windows = windows,
            activePackage = active,
            showing = showing,
        )
        if (show) place(w, h)
        setShowing(show, active)
    }

    private fun startPolling() {
        if (polling || !on || !environment.isScreenOn()) return
        polling = true
        handler.postDelayed(poll, POLL_MS)
    }

    private fun stopPolling() {
        polling = false
        handler.removeCallbacks(poll)
    }

    private fun addWindow() {
        if (view != null) return
        val radius = 6 * context.resources.displayMetrics.density
        val v = View(context).apply {
            background = GradientDrawable().apply {
                setColor(OPAQUE or UidMask.SCREEN_COVER_RGB)
                // Chỉ bo góc trên trái; ba góc kia sát mép màn hình.
                cornerRadii = floatArrayOf(radius, radius, 0f, 0f, 0f, 0f, 0f, 0f)
            }
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
            visibility = View.GONE
        }
        val lp = WindowManager.LayoutParams(
            1,
            1,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            title = WINDOW_TITLE
            windowAnimations = 0
            // Tọa độ tính trên cả màn hình thật; không cho hệ thống đẩy cửa sổ ra khỏi vùng tai thỏ.
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
            } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
        }
        windowManager.addView(v, lp)
        view = v
        params = lp
        placedFor = null
        showing = false
        bubble?.raise()
    }

    private fun removeWindow() {
        val v = view ?: return
        view = null
        params = null
        placedFor = null
        verify = Verify.DONE
        if (showing) AppLog.i("uid cover hidden: off")
        showing = false
        try {
            windowManager.removeView(v)
        } catch (e: IllegalArgumentException) {
            AppLog.w("uid cover already removed")
        }
    }

    /** Đặt mảng che vào vùng UID của màn hình [w] × [h], cộng độ lệch đã học; đổi màn hình thì kiểm lại vị trí. */
    private fun place(w: Int, h: Int) {
        val size = w to h
        applyPosition(size)
        if (placedFor != size) {
            placedFor = size
            requestVerify()
        }
    }

    private fun applyPosition(size: Pair<Int, Int>) {
        val v = view ?: return
        val lp = params ?: return
        val r = UidMask.region(size.first, size.second)
        val (cx, cy) = corrections[size] ?: (0 to 0)
        if (lp.x == r.x + cx && lp.y == r.y + cy && lp.width == r.w && lp.height == r.h) return
        lp.x = r.x + cx
        lp.y = r.y + cy
        lp.width = r.w
        lp.height = r.h
        windowManager.updateViewLayout(v, lp)
    }

    private fun setShowing(show: Boolean, active: String?) {
        if (show == showing) return
        showing = show
        view?.visibility = if (show) View.VISIBLE else View.GONE
        if (show) {
            val lp = params
            AppLog.i("uid cover shown at ${lp?.x},${lp?.y} ${lp?.width}x${lp?.height} screen=${placedFor?.first}x${placedFor?.second}")
            requestVerify()
        } else {
            AppLog.i("uid cover hidden: active=$active locked=${environment.isLocked()}")
        }
    }

    /** Đọc lại vị trí thật sau lần vẽ kế tiếp; nếu không có lần vẽ nào thì lần kiểm theo chu kỳ sẽ làm. */
    private fun requestVerify() {
        if (!showing) return
        verify = Verify.FIRST
        scheduleVerify()
    }

    private fun scheduleVerify() {
        val v = view ?: return
        verifyRequestedAt = SystemClock.uptimeMillis()
        v.viewTreeObserver.addOnPreDrawListener(object : ViewTreeObserver.OnPreDrawListener {
            override fun onPreDraw(): Boolean {
                if (v.viewTreeObserver.isAlive) v.viewTreeObserver.removeOnPreDrawListener(this)
                handler.post { verifyPosition() }
                return true
            }
        })
    }

    /** So vị trí thật với vùng UID. Lệch thì chỉnh đúng một lần; vẫn lệch thì giữ mảng che và ghi log lỗi. */
    private fun verifyPosition() {
        val v = view ?: return
        val size = placedFor ?: return
        if (!showing || verify == Verify.DONE) return
        val r = UidMask.region(size.first, size.second)
        val loc = locate(v)
        val dx = r.x - loc[0]
        val dy = r.y - loc[1]
        if (abs(dx) <= POSITION_SLACK_PX && abs(dy) <= POSITION_SLACK_PX) {
            verify = Verify.DONE
            AppLog.i("uid cover at ${loc[0]},${loc[1]} ${r.w}x${r.h} screen=${size.first}x${size.second}")
            return
        }
        if (verify == Verify.FIRST) {
            val (cx, cy) = corrections[size] ?: (0 to 0)
            corrections[size] = (cx + dx) to (cy + dy)
            verify = Verify.AFTER_CORRECTION
            AppLog.w("uid cover off by $dx,$dy at ${loc[0]},${loc[1]}, expected ${r.x},${r.y}: correcting")
            applyPosition(size)
            scheduleVerify()
        } else {
            verify = Verify.DONE
            AppLog.e("uid cover still off by $dx,$dy at ${loc[0]},${loc[1]}, expected ${r.x},${r.y}")
        }
    }

    /** Ghi danh sách cửa sổ khi nó đổi, để bổ sung danh sách giữ từ máy thật. Chỉ có tên gói, loại và kích thước. */
    private fun logWindows(windows: List<ScreenWindow>?, active: String?) {
        val text = windows?.joinToString(prefix = "[", postfix = "]") {
            "${it.packageName}:${it.kind}:${it.right - it.left}x${it.bottom - it.top}@${it.left},${it.top}"
        }
        val line = "active=$active windows=$text"
        if (line == lastWindowsLog) return
        lastWindowsLog = line
        AppLog.i("uid cover windows $line")
    }

    companion object {
        /** Tiêu đề cửa sổ, để nhận ra mảng che trong danh sách cửa sổ của hệ thống. */
        const val WINDOW_TITLE = "SkipTale UID cover"

        /** Chu kỳ kiểm lại khi công tắc bật và màn hình sáng. */
        const val POLL_MS = 500L

        /** Không thấy lần vẽ nào sau chừng này thì kiểm vị trí ở lần kiểm theo chu kỳ. */
        private const val VERIFY_FALLBACK_MS = 200L

        /** Sai số làm tròn cho phép khi so vị trí thật. */
        private const val POSITION_SLACK_PX = 1

        private const val OPAQUE = 0xFF shl 24

        private fun locationOnScreen(v: View): IntArray = IntArray(2).also { v.getLocationOnScreen(it) }
    }
}
