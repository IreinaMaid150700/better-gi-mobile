package io.github.ireinamaid150700.skiptale.a11y

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.Intent
import android.graphics.Path
import android.os.Handler
import android.os.Looper
import android.view.accessibility.AccessibilityEvent
import io.github.ireinamaid150700.skiptale.AppState
import io.github.ireinamaid150700.skiptale.log.AppLog
import io.github.ireinamaid150700.skiptale.overlay.OverlayController

/**
 * Chạm thay người dùng bằng `dispatchGesture` và theo dõi gói của cửa sổ đang active.
 * Không đọc nội dung màn hình của ứng dụng khác, chỉ đọc tên gói.
 */
class SkipTaleAccessibilityService : AccessibilityService() {

    private val mainHandler = Handler(Looper.getMainLooper())
    private var overlay: OverlayController? = null

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
        AppState.accessibilityConnected.value = true
        AppLog.i("a11y connected")
        refreshForeground()
        overlay = OverlayController(this).also { it.show() }
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent) {
        // Không dùng event.packageName: nút nổi của chính app và thông báo heads-up cũng sinh sự kiện.
        if (event.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) refreshForeground()
    }

    override fun onInterrupt() = Unit

    override fun onUnbind(intent: Intent?): Boolean {
        overlay?.hide()
        overlay = null
        markDisconnected()
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        markDisconnected()
        super.onDestroy()
    }

    private fun markDisconnected() {
        instance = null
        AppState.accessibilityConnected.value = false
        AppLog.i("a11y disconnected")
    }

    fun activePackage(): String? = rootInActiveWindow?.packageName?.toString()

    /**
     * Gọi được từ main thread (sự kiện) và từ luồng nền (vòng lặp chụp).
     * Đọc gói ngoài khóa để không giữ khóa trong lúc gọi IPC; cập nhật tracker và [AppState]
     * trong cùng một khóa (chính tracker, cũng là khóa của `update`) để hai bên luôn khớp nhau.
     */
    fun refreshForeground() {
        val active = activePackage()
        val tracker = AppState.foregroundTracker
        synchronized(tracker) {
            val changed = tracker.update(active)
            val pkg = tracker.currentPackage
            val game = tracker.isGameForeground
            AppState.foregroundPackage.value = pkg
            AppState.gameForeground.value = game
            if (changed) AppLog.i("foreground=$pkg game=$game")
        }
    }

    /**
     * Chạm một lần tại ([x], [y]) trên màn hình thật. Gọi được từ bất kỳ luồng nào;
     * callback kết quả chạy trên main thread. Trả `true` nếu hệ thống nhận gesture.
     */
    fun tap(x: Float, y: Float): Boolean {
        val path = Path().apply { moveTo(x, y) }
        val gesture = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0, TAP_DURATION_MS))
            .build()
        val callback = object : GestureResultCallback() {
            override fun onCompleted(gestureDescription: GestureDescription?) {
                AppLog.i("tap done $x,$y")
            }

            override fun onCancelled(gestureDescription: GestureDescription?) {
                AppLog.w("tap cancelled $x,$y")
            }
        }
        return dispatchGesture(gesture, callback, mainHandler)
    }

    companion object {
        @Volatile
        var instance: SkipTaleAccessibilityService? = null
            private set

        const val TAP_DURATION_MS = 50L
    }
}
