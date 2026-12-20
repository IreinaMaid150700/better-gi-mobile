package io.github.ireinamaid150700.skiptale.core.geometry

import kotlin.math.max

/** Điểm trên khung chuẩn hóa (cao [CaptureGeometry.REFERENCE_HEIGHT]). */
data class FramePoint(val x: Int, val y: Int)

/** Điểm trên màn hình thật, theo pixel. */
data class ScreenPoint(val x: Float, val y: Float)

/** Hình chữ nhật trên khung chuẩn hóa. Cạnh phải và cạnh dưới là biên mở. */
data class Box(val x: Int, val y: Int, val w: Int, val h: Int) {
    val right: Int get() = x + w
    val bottom: Int get() = y + h
    val center: FramePoint get() = FramePoint(x + w / 2, y + h / 2)
    val isEmpty: Boolean get() = w <= 0 || h <= 0

    fun contains(p: FramePoint): Boolean = p.x >= x && p.x < right && p.y >= y && p.y < bottom

    fun clipTo(width: Int, height: Int): Box {
        val x1 = x.coerceIn(0, width)
        val y1 = y.coerceIn(0, height)
        val x2 = right.coerceIn(0, width)
        val y2 = bottom.coerceIn(0, height)
        return Box(x1, y1, max(0, x2 - x1), max(0, y2 - y1))
    }
}
