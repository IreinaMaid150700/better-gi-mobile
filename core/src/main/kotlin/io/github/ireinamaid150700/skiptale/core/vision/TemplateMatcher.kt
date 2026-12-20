package io.github.ireinamaid150700.skiptale.core.vision

import io.github.ireinamaid150700.skiptale.core.geometry.Box
import org.opencv.core.Core
import org.opencv.core.Mat
import org.opencv.core.Rect
import org.opencv.core.Scalar
import org.opencv.imgproc.Imgproc

/** Một chỗ khớp ảnh mẫu: [box] tính trên toàn khung, [score] là hệ số TM_CCOEFF_NORMED. */
data class Match(val box: Box, val score: Double)

/** So khớp ảnh mẫu xám trên ảnh xám, chỉ trong một vùng tìm kiếm (ROI). */
object TemplateMatcher {
    const val DEFAULT_THRESHOLD = 0.8

    /** Chỗ khớp có điểm cao nhất trong [roi], hoặc `null` nếu không chỗ nào đạt [threshold]. */
    fun findBest(srcGray: Mat, templateGray: Mat, roi: Box, threshold: Double = DEFAULT_THRESHOLD): Match? =
        findAll(srcGray, templateGray, roi, threshold, maxResults = 1).firstOrNull()

    /**
     * Mọi chỗ khớp đạt [threshold] trong [roi], tối đa [maxResults] chỗ, sắp theo `y` rồi theo `x`.
     * Không giải phóng [srcGray] hay [templateGray].
     */
    fun findAll(
        srcGray: Mat,
        templateGray: Mat,
        roi: Box,
        threshold: Double = DEFAULT_THRESHOLD,
        maxResults: Int = 8,
    ): List<Match> {
        val tw = templateGray.cols()
        val th = templateGray.rows()
        val area = roi.clipTo(srcGray.cols(), srcGray.rows())
        if (area.w < tw || area.h < th) return emptyList()

        val src = srcGray.submat(area.toRect())
        val result = Mat()
        try {
            Imgproc.matchTemplate(src, templateGray, result, Imgproc.TM_CCOEFF_NORMED)
            val found = ArrayList<Match>()
            while (found.size < maxResults) {
                val mm = Core.minMaxLoc(result)
                if (mm.maxVal < threshold) break
                val lx = mm.maxLoc.x.toInt()
                val ly = mm.maxLoc.y.toInt()
                found += Match(Box(area.x + lx, area.y + ly, tw, th), mm.maxVal)
                suppress(result, Box(lx - tw / 2, ly - th / 2, tw, th))
            }
            return found.sortedWith(compareBy({ it.box.y }, { it.box.x }))
        } finally {
            result.release()
            src.release()
        }
    }

    /** Gán -1 cho vùng [around] của [result] (đã cắt theo biên) để không bắt lại cùng chỗ. */
    private fun suppress(result: Mat, around: Box) {
        val r = around.clipTo(result.cols(), result.rows())
        if (r.isEmpty) return
        val view = result.submat(r.toRect())
        try {
            view.setTo(Scalar(-1.0))
        } finally {
            view.release()
        }
    }

    private fun Box.toRect() = Rect(x, y, w, h)
}
