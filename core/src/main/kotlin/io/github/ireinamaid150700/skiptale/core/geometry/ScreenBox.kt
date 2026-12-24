package io.github.ireinamaid150700.skiptale.core.geometry

/** Hình chữ nhật trên màn hình thật, theo pixel, cùng hệ tọa độ với cử chỉ. Cạnh phải và cạnh dưới là biên mở. */
data class ScreenBox(val left: Int, val top: Int, val right: Int, val bottom: Int) {
    fun contains(x: Float, y: Float): Boolean = x >= left && x < right && y >= top && y < bottom
}
