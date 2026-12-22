package io.github.ireinamaid150700.skiptale.a11y

import android.accessibilityservice.AccessibilityServiceInfo
import android.view.accessibility.AccessibilityEvent
import io.github.ireinamaid150700.skiptale.log.AppLog

/**
 * Bật hoặc tắt việc nhận danh sách cửa sổ của dịch vụ Trợ năng lúc đang chạy, cho mảng che UID.
 *
 * Bật: thêm sự kiện `TYPE_WINDOWS_CHANGED` và cờ `FLAG_RETRIEVE_INTERACTIVE_WINDOWS` (thiếu cờ này `getWindows()` trả rỗng).
 * Tắt: trả `eventTypes` và `flags` về đúng giá trị đọc được ở lần gọi đầu, tức cấu hình lúc dịch vụ kết nối.
 * Phần còn lại của cấu hình không đụng tới. Đổi qua `setServiceInfo` nên người dùng không phải bật lại Trợ năng.
 *
 * @param read đọc cấu hình hiện tại (`AccessibilityService.getServiceInfo`); `null` khi dịch vụ chưa hoặc không còn kết nối.
 * @param write ghi cấu hình (`AccessibilityService.setServiceInfo`).
 */
class WindowTracking(
    private val read: () -> AccessibilityServiceInfo?,
    private val write: (AccessibilityServiceInfo) -> Unit,
) {
    /** `eventTypes` và `flags` lúc dịch vụ kết nối. */
    private var original: Pair<Int, Int>? = null

    fun set(on: Boolean) {
        val info = read()
        if (info == null) {
            AppLog.w("window tracking ${state(on)}: no service info")
            return
        }
        val (types, flags) = original ?: (info.eventTypes to info.flags).also { original = it }
        val nextTypes = if (on) types or AccessibilityEvent.TYPE_WINDOWS_CHANGED else types
        val nextFlags = if (on) flags or AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS else flags
        if (info.eventTypes == nextTypes && info.flags == nextFlags) return
        info.eventTypes = nextTypes
        info.flags = nextFlags
        write(info)
        AppLog.i("window tracking ${state(on)}")
    }

    private fun state(on: Boolean) = if (on) "on" else "off"
}
