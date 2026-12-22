package io.github.ireinamaid150700.skiptale.core.touchtest

/**
 * Sự kiện [record] có phải chạm tay không. Đúng khi một trong ba điều xảy ra:
 * loại công cụ là ngón tay, mã thiết bị khác [ACCESSIBILITY_DEVICE_ID], hoặc (từ Android 12) thiếu cờ
 * [FLAG_IS_ACCESSIBILITY_EVENT]. [accessibilityFlagSupported] = máy chạy Android 12 trở lên; dưới đó không có cờ
 * nên không dùng nó để kết luận.
 */
fun isHandTouch(record: TouchRecord, accessibilityFlagSupported: Boolean): Boolean =
    record.toolType == TOOL_TYPE_FINGER ||
        record.deviceId != ACCESSIBILITY_DEVICE_ID ||
        (accessibilityFlagSupported && record.flags and FLAG_IS_ACCESSIBILITY_EVENT == 0)
