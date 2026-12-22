package io.github.ireinamaid150700.skiptale.core.diag

import io.github.ireinamaid150700.skiptale.core.geometry.Box
import org.opencv.core.Mat
import org.opencv.core.Rect
import org.opencv.core.Scalar

/**
 * Che UID ở góc dưới phải trước khi bất kỳ ảnh nào rời khỏi điện thoại (ảnh mẫu, khung hình trong log).
 * Dải che bắt đầu ở 0.84 chiều rộng, nằm ngoài vùng lựa chọn (kết thúc ở 0.833 chiều rộng).
 */
object UidMask {
    private const val WIDTH_PERCENT = 16
    private const val HEIGHT_PERCENT = 6

    /** Màu RGB của mảng che UID trên màn hình: `#50586B`, đặc 100%. Ảnh mẫu và log vẫn tô đen. */
    const val SCREEN_COVER_RGB = 0x50586B

    /** Vùng UID trên khung [frameWidth] × [frameHeight], tính bằng số nguyên. */
    fun region(frameWidth: Int, frameHeight: Int): Box {
        val w = frameWidth * WIDTH_PERCENT / 100
        val h = frameHeight * HEIGHT_PERCENT / 100
        return Box(frameWidth - w, frameHeight - h, w, h)
    }

    /** Tô đen vùng UID ngay trên [frameBgr]. */
    fun apply(frameBgr: Mat) {
        val r = region(frameBgr.cols(), frameBgr.rows())
        if (r.isEmpty) return
        val roi = frameBgr.submat(Rect(r.x, r.y, r.w, r.h))
        try {
            roi.setTo(Scalar(0.0, 0.0, 0.0))
        } finally {
            roi.release()
        }
    }
}
