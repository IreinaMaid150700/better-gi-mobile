package io.github.ireinamaid150700.skiptale.core.vision

import org.opencv.core.Mat
import org.opencv.imgproc.Imgproc

/** Nhận diện hội thoại, lựa chọn và màn đen trên một khung chuẩn hóa (cao 1080) bằng ảnh mẫu. */
class DialogueDetector(private val templates: TemplateLibrary = TemplateLibrary()) {

    /** Nhận diện [frameBgr] (BGR 8 bit). Không thay đổi hay giải phóng [frameBgr]. */
    fun detect(frameBgr: Mat): Scene {
        val gray = Mat()
        try {
            Imgproc.cvtColor(frameBgr, gray, Imgproc.COLOR_BGR2GRAY)
            val w = gray.cols()
            val h = gray.rows()
            val talkMatch = TemplateMatcher.findBest(
                gray, templates.gray(Templates.TALK_INDICATOR), Rois.talkIndicator(w, h), TALK_THRESHOLD,
            )
            val blackRatio = BlackScreen.ratio(gray)
            if (talkMatch == null) {
                val pickups = if (!BlackScreen.isClickable(blackRatio)) PickupDetector.detect(frameBgr, gray, templates) else emptyList()
                return Scene(false, null, emptyList(), null, blackRatio, pickups)
            }

            val options = Rois.options(w, h)
            val exclamation = templates.grayOrNull(Templates.OPTION_EXCLAMATION)?.let {
                TemplateMatcher.findBest(gray, it, options, EXCLAMATION_THRESHOLD)?.box
            }
            val bubbles = TemplateMatcher.findAll(gray, templates.gray(Templates.OPTION_BUBBLE), options, BUBBLE_THRESHOLD)
                .filter { exclamation == null || !exclamation.contains(it.box.center) }
                .map { OptionBubble(it.box, OrangeText.isOrange(OrangeText.ratio(frameBgr, OrangeText.strip(it.box, w)))) }
            return Scene(true, talkMatch.box, bubbles, exclamation, blackRatio)
        } finally {
            gray.release()
        }
    }

    companion object {
        /**
         * Điểm TM_CCOEFF_NORMED tối thiểu của `talk_indicator`. Task 12: trung điểm (0.68935) của 0.8943
         * (talk=true thấp nhất, bỏ ảnh nguồn) và 0.4844 (talk=false cao nhất). Bảng điểm: `templates/SOURCES.md`.
         */
        const val TALK_THRESHOLD = 0.69

        /**
         * Điểm tối thiểu của `option_bubble`. Task 12: trung điểm (0.8527) của 0.9999 (bong bóng thật thấp nhất,
         * bỏ ảnh nguồn) và 0.7055 (chỗ không phải bong bóng cao nhất trong ảnh hội thoại).
         */
        const val BUBBLE_THRESHOLD = 0.85

        /** Điểm tối thiểu của `option_exclamation`. Chưa hiệu chỉnh: corpus chưa có ảnh chấm than. */
        const val EXCLAMATION_THRESHOLD = 0.8
    }
}
