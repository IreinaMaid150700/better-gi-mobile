package io.github.ireinamaid150700.skiptale.core.engine

import io.github.ireinamaid150700.skiptale.core.geometry.FramePoint
import kotlin.math.roundToInt

/** Các điểm chạm cố định, tính theo tỉ lệ trên khung chuẩn hóa. */
object TapPoints {
    /** Điểm chạm để tua hội thoại; nằm ở nửa trái, ngoài vùng lựa chọn (0.5w–0.833w). */
    const val ADVANCE_X_FRACTION = 0.30
    const val ADVANCE_Y_FRACTION = 0.88

    fun advance(frameWidth: Int, frameHeight: Int): FramePoint = FramePoint(
        (frameWidth * ADVANCE_X_FRACTION).roundToInt(),
        (frameHeight * ADVANCE_Y_FRACTION).roundToInt(),
    )
}
