package io.github.ireinamaid150700.skiptale.core.vision

import io.github.ireinamaid150700.skiptale.core.geometry.Box
import org.opencv.core.Core
import org.opencv.core.Mat
import org.opencv.core.Rect
import org.opencv.core.Scalar
import kotlin.math.min

/** Nhận lựa chọn có chữ màu cam: đếm điểm ảnh cam trong dải bên phải bong bóng. */
object OrangeText {
    const val RATIO_THRESHOLD = 0.03
    const val STRIP_GAP = 8
    const val STRIP_WIDTH = 535

    // Màu cam RGB (243–255, 195–205, 48–55), viết theo thứ tự BGR của OpenCV.
    private val LOWER_BGR = Scalar(48.0, 195.0, 243.0)
    private val UPPER_BGR = Scalar(55.0, 205.0, 255.0)

    /** Dải bắt đầu cách cạnh phải [bubble] [STRIP_GAP] px, rộng tối đa [STRIP_WIDTH] px, bị cắt ở mép khung. */
    fun strip(bubble: Box, frameWidth: Int): Box {
        val x = bubble.right + STRIP_GAP
        return Box(x, bubble.y, min(STRIP_WIDTH, frameWidth - x).coerceAtLeast(0), bubble.h)
    }

    /**
     * Tỉ lệ điểm ảnh cam trong [strip] (đã cắt theo biên [frameBgr]); dải rỗng cho `0.0`.
     * Không thay đổi hay giải phóng [frameBgr].
     */
    fun ratio(frameBgr: Mat, strip: Box): Double {
        val area = strip.clipTo(frameBgr.cols(), frameBgr.rows())
        if (area.isEmpty) return 0.0
        val view = frameBgr.submat(Rect(area.x, area.y, area.w, area.h))
        val mask = Mat()
        try {
            Core.inRange(view, LOWER_BGR, UPPER_BGR, mask)
            return Core.countNonZero(mask).toDouble() / (area.w * area.h)
        } finally {
            mask.release()
            view.release()
        }
    }

    /** Cam khi [ratio] lớn hơn hẳn [RATIO_THRESHOLD]. */
    fun isOrange(ratio: Double): Boolean = ratio > RATIO_THRESHOLD
}
