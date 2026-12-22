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
import io.github.ireinamaid150700.skiptale.overlay.UidCoverController
import io.github.ireinamaid150700.skiptale.settings.SettingsRepository

/**
 * Chạm thay người dùng bằng `dispatchGesture`, theo dõi gói của cửa sổ đang active, và giữ nút nổi cùng mảng che UID.
 * Không đọc nội dung màn hình của ứng dụng khác, chỉ đọc tên gói.
 * Khi công tắc "Che UID" bật, dịch vụ nhận thêm sự kiện danh sách cửa sổ (xem [WindowTracking]); tắt thì cấu hình như cũ.
 */
class SkipTaleAccessibilityService : AccessibilityService() {

    private val mainHandler = Handler(Looper.getMainLooper())
    private var overlay: OverlayController? = null
    private var cover: UidCoverController? = null

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
        AppState.accessibilityConnected.value = true
        AppLog.i("a11y connected")
        refreshForeground()
        val bubble = OverlayController(this).also { it.show() }
        overlay = bubble
        val tracking = WindowTracking(read = { serviceInfo }, write = { serviceInfo = it })
        cover = UidCoverController(
            context = this,
            enabled = SettingsRepository.get(this).hideUid,
            environment = ServiceCoverEnvironment(this, ::activePackage),
            windowTracking = tracking::set,
            bubble = bubble,
        ).also { it.start() }
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent) {
        // Không dùng event.packageName: nút nổi của chính app và thông báo heads-up cũng sinh sự kiện.
        when (event.eventType) {
            AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED -> {
                refreshForeground()
                cover?.onWindowsChanged()
            }
            // Chỉ đến khi công tắc "Che UID" bật.
            AccessibilityEvent.TYPE_WINDOWS_CHANGED -> cover?.onWindowsChanged()
        }
    }

    override fun onInterrupt() = Unit

    override fun onUnbind(intent: Intent?): Boolean {
        removeWindows()
        markDisconnected()
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        removeWindows()
        markDisconnected()
        super.onDestroy()
    }

    private fun removeWindows() {
        cover?.stop()
        cover = null
        overlay?.hide()
        overlay = null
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

    /**
     * Gửi [gesture] cho bộ điều khiển chạm nhiều làn (màn Thử chạm, 千音雅集). Trả `false` khi hệ thống không nhận;
     * trả `true` thì [onResult] được gọi đúng một lần trên [handler]: `true` khi hoàn thành, `false` khi bị hủy.
     * Không đụng vào [tap] của AutoSkip.
     */
    fun dispatchLaneGesture(gesture: GestureDescription, handler: Handler, onResult: (completed: Boolean) -> Unit): Boolean {
        val callback = object : GestureResultCallback() {
            override fun onCompleted(gestureDescription: GestureDescription?) = onResult(true)

            override fun onCancelled(gestureDescription: GestureDescription?) = onResult(false)
        }
        return dispatchGesture(gesture, callback, handler)
    }

    /**
     * Ẩn hoặc hiện lại nút nổi, giữ nguyên vị trí (xem [OverlayController.setVisible]).
     * Gọi được từ bất kỳ luồng nào; việc đổi chạy trên main thread.
     */
    fun setBubbleVisible(visible: Boolean) {
        mainHandler.post { overlay?.setVisible(visible) }
    }

    companion object {
        @Volatile
        var instance: SkipTaleAccessibilityService? = null
            private set

        const val TAP_DURATION_MS = 50L
    }
}
