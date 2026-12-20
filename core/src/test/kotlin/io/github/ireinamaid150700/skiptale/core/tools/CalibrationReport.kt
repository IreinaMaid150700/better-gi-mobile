package io.github.ireinamaid150700.skiptale.core.tools

import io.github.ireinamaid150700.skiptale.core.OpenCvTestSupport
import io.github.ireinamaid150700.skiptale.core.corpus.Corpus
import io.github.ireinamaid150700.skiptale.core.vision.BlackScreen
import io.github.ireinamaid150700.skiptale.core.vision.Match
import io.github.ireinamaid150700.skiptale.core.vision.OrangeText
import io.github.ireinamaid150700.skiptale.core.vision.Rois
import io.github.ireinamaid150700.skiptale.core.vision.TemplateLibrary
import io.github.ireinamaid150700.skiptale.core.vision.TemplateMatcher
import io.github.ireinamaid150700.skiptale.core.vision.Templates
import org.opencv.core.Mat
import org.opencv.imgproc.Imgproc
import java.util.Locale

/** Ngưỡng thấp của báo cáo: in mọi chỗ khớp từ 0.5 trở lên. */
private const val REPORT_THRESHOLD = 0.5

/** Ngưỡng "không lọc" cho các cột chẩn đoán: lấy điểm cao nhất thật, kể cả dưới 0.5. */
private const val NO_THRESHOLD = -1.0

/** Số chỗ khớp bong bóng cao nhất in ở cột chẩn đoán `bubbleTop`. */
private const val BUBBLE_TOP = 4

/**
 * In một dòng CSV cho mỗi ảnh corpus, dùng để chốt ngưỡng ở Task 12 Step 7.
 *
 * Cột theo plan: nhãn, `talkScore`, `bubbleScores` (ngưỡng 0.5), `exclamationScore` (trống khi chưa có ảnh mẫu),
 * `orangeRatios` theo từng bong bóng, `blackRatio`. Cột chẩn đoán thêm: `talkAt`, `talkMax` và `bubbleTop`
 * lấy điểm cao nhất không qua ngưỡng, để đo khoảng cách giữa hai cụm cả khi điểm dưới 0.5.
 * Mỗi chỗ khớp ghi dạng `score@x:y` (góc trên trái trên khung), các chỗ cách nhau bằng `;`.
 */
fun main() {
    OpenCvTestSupport.ensureLoaded()
    val lib = TemplateLibrary()
    val talkTpl = lib.gray(Templates.TALK_INDICATOR)
    val bubbleTpl = lib.gray(Templates.OPTION_BUBBLE)
    val exclTpl = lib.grayOrNull(Templates.OPTION_EXCLAMATION)

    println(
        "id,talk,bubbles,exclamation,orange,black,talkScore,talkAt,bubbleScores,exclamationScore," +
            "orangeRatios,blackRatio,talkMax,bubbleTop",
    )
    for (sample in Corpus.all()) {
        val bgr = sample.loadBgr()
        val gray = Mat()
        try {
            Imgproc.cvtColor(bgr, gray, Imgproc.COLOR_BGR2GRAY)
            val w = gray.cols()
            val h = gray.rows()
            val talkRoi = Rois.talkIndicator(w, h)
            val optRoi = Rois.options(w, h)

            val talk = TemplateMatcher.findBest(gray, talkTpl, talkRoi, REPORT_THRESHOLD)
            val bubbles = TemplateMatcher.findAll(gray, bubbleTpl, optRoi, REPORT_THRESHOLD)
            val excl = exclTpl?.let { TemplateMatcher.findBest(gray, it, optRoi, REPORT_THRESHOLD) }
            val orange = bubbles.map { OrangeText.ratio(bgr, OrangeText.strip(it.box, w)) }
            val black = BlackScreen.ratio(gray)
            val talkMax = TemplateMatcher.findBest(gray, talkTpl, talkRoi, NO_THRESHOLD)
            val bubbleTop = TemplateMatcher.findAll(gray, bubbleTpl, optRoi, NO_THRESHOLD, maxResults = BUBBLE_TOP)
                .sortedByDescending { it.score }

            val l = sample.label
            println(
                listOf(
                    sample.id, l.talk, l.bubbles, l.exclamation, l.orange, l.black,
                    talk?.let { fmt(it.score) } ?: "",
                    talk?.let { "${it.box.x}:${it.box.y}" } ?: "",
                    bubbles.joinToString(";") { at(it) },
                    if (exclTpl == null) "" else excl?.let { at(it) } ?: "",
                    orange.joinToString(";") { fmt(it) },
                    fmt(black),
                    talkMax?.let { at(it) } ?: "",
                    bubbleTop.joinToString(";") { at(it) },
                ).joinToString(","),
            )
        } finally {
            gray.release()
            bgr.release()
        }
    }
}

private fun fmt(v: Double): String = String.format(Locale.ROOT, "%.4f", v)

private fun at(m: Match): String = "${fmt(m.score)}@${m.box.x}:${m.box.y}"
