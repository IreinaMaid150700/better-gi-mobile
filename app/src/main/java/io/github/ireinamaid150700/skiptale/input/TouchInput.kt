package io.github.ireinamaid150700.skiptale.input

import io.github.ireinamaid150700.skiptale.a11y.SkipTaleAccessibilityService
import io.github.ireinamaid150700.skiptale.core.geometry.ScreenPoint

/** Chạm một lần vào điểm trên màn hình thật. Trả `true` nếu hệ thống nhận lệnh chạm. */
interface TouchInput {
    fun tap(point: ScreenPoint): Boolean
}

/** Chạm qua Accessibility service. Trả `false` khi service chưa kết nối. */
class AccessibilityTouchInput : TouchInput {
    override fun tap(point: ScreenPoint): Boolean =
        SkipTaleAccessibilityService.instance?.tap(point.x, point.y) ?: false
}
