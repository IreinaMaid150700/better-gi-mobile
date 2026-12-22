package io.github.ireinamaid150700.skiptale.music

/**
 * Tần số quét và nhiệt độ máy, đọc ở đầu, giữa và cuối một lần đo. Gọi được từ luồng nền; không ném lỗi.
 * Phần Android cài đặt trong `AndroidDeviceReadings`.
 */
interface DeviceReadings {
    /** Tần số quét hiện tại của màn hình chính, Hz; `null` khi không đọc được. */
    fun refreshRateHz(): Float?

    /** Nhiệt độ máy, độ C (nhiệt độ pin); `null` khi không đọc được. */
    fun temperatureC(): Float?
}
