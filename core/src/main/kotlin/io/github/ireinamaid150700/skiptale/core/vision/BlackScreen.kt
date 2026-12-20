package io.github.ireinamaid150700.skiptale.core.vision

import org.opencv.core.Core
import org.opencv.core.Mat
import org.opencv.core.Rect

/** Nhận màn đen giữa các đoạn hội thoại: tỉ lệ điểm ảnh bằng 0 trong [Rois.blackBand]. */
object BlackScreen {
    const val MIN_RATIO = 0.5
    const val MAX_RATIO = 0.98999

    /**
     * Tỉ lệ điểm ảnh bằng 0 trong dải giữa của ảnh xám [frameGray]; dải rỗng cho `0.0`.
     * Không thay đổi hay giải phóng [frameGray].
     */
    fun ratio(frameGray: Mat): Double {
        val band = Rois.blackBand(frameGray.cols(), frameGray.rows())
        if (band.isEmpty) return 0.0
        val view = frameGray.submat(Rect(band.x, band.y, band.w, band.h))
        try {
            val total = band.w * band.h
            return (total - Core.countNonZero(view)).toDouble() / total
        } finally {
            view.release()
        }
    }

    /** Chạm được khi [ratio] nằm trong `[MIN_RATIO, MAX_RATIO)`. */
    fun isClickable(ratio: Double): Boolean = ratio >= MIN_RATIO && ratio < MAX_RATIO
}
