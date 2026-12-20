package io.github.ireinamaid150700.skiptale.core.geometry

import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Quy đổi giữa màn hình thật và khung chuẩn hóa cao [REFERENCE_HEIGHT].
 * Kích thước thô được coi là màn hình ngang, bất kể thứ tự truyền vào.
 */
class CaptureGeometry(rawWidth: Int, rawHeight: Int) {
    init {
        require(rawWidth > 0 && rawHeight > 0) { "Kích thước không hợp lệ: ${rawWidth}x$rawHeight" }
    }

    val screenWidth: Int = max(rawWidth, rawHeight)
    val screenHeight: Int = min(rawWidth, rawHeight)
    val frameHeight: Int = REFERENCE_HEIGHT

    /** Số chẵn gần nhất với screenWidth * 1080 / screenHeight. */
    val frameWidth: Int = 2 * (screenWidth * REFERENCE_HEIGHT.toDouble() / screenHeight / 2).roundToInt()

    fun toScreen(p: FramePoint): ScreenPoint = ScreenPoint(
        (p.x.toDouble() * screenWidth / frameWidth).toFloat(),
        (p.y.toDouble() * screenHeight / REFERENCE_HEIGHT).toFloat(),
    )

    companion object {
        const val REFERENCE_HEIGHT = 1080
    }
}
