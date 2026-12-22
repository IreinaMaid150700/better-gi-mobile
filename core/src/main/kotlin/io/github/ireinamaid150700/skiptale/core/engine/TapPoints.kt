package io.github.ireinamaid150700.skiptale.core.engine

import io.github.ireinamaid150700.skiptale.core.geometry.Box
import io.github.ireinamaid150700.skiptale.core.geometry.FramePoint
import kotlin.math.roundToInt

/** Các điểm chạm cố định, tính theo tỉ lệ trên khung chuẩn hóa. */
object TapPoints {
    /** Điểm chạm để tua hội thoại; nằm ở nửa trái, ngoài vùng lựa chọn (0.5w–0.833w). */
    const val ADVANCE_X_FRACTION = 0.30
    const val ADVANCE_Y_FRACTION = 0.88
    private const val PICKUP_ABOVE_FRACTION = 0.09
    private const val PICKUP_MIN_Y_FRACTION = 0.18

    fun advance(frameWidth: Int, frameHeight: Int): FramePoint = FramePoint(
        (frameWidth * ADVANCE_X_FRACTION).roundToInt(),
        (frameHeight * ADVANCE_Y_FRACTION).roundToInt(),
    )

    /**
     * Điểm chạm ngay phía trên dòng vật nhặt đầu tiên (ngoài vùng danh sách):
     * trên bản mobile, chạm vùng này sẽ kích hoạt cơ chế nhặt toàn bộ đồ lân cận cùng lúc.
     */
    fun pickupCollectAll(topPickup: Box, frameHeight: Int): FramePoint {
        val offset = (frameHeight * PICKUP_ABOVE_FRACTION).roundToInt()
        val minY = (frameHeight * PICKUP_MIN_Y_FRACTION).roundToInt()
        return FramePoint(topPickup.center.x, (topPickup.y - offset).coerceAtLeast(minY))
    }
}
