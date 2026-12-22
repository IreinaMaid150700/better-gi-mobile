package io.github.ireinamaid150700.skiptale.core.vision

import io.github.ireinamaid150700.skiptale.core.geometry.Box
import org.opencv.core.Mat
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Nhận diện các dòng vật nhặt bên phải màn hình trên khung chuẩn hóa (cao 1080) khi không hội thoại.
 *
 * Dùng giá trị kênh màu lớn nhất `max(B, G, R)` kết hợp ngưỡng tương đối theo nền của chính từng dòng
 * (`bgMedian`), nên nhận diện được cả chữ trắng lẫn chữ màu hiếm (xanh lá, xanh dương, tím, vàng) trên
 * cả nền tối lẫn nền tuyết sáng. Những dòng khớp [Templates.OPTION_BUBBLE] (gợi ý nói chuyện NPC) bị loại bỏ.
 */
object PickupDetector {
    private const val PILL_HEIGHT_RATIO = 52.0 / 1080.0
    private const val STEP_Y = 4
    private const val STEP_X = 4
    private const val MIN_TEXT_BRIGHT = 225
    private const val TEXT_CONTRAST = 25
    private const val MAX_BORDER_MEDIAN_DIFF = 35
    private const val MIN_ICON_RANGE = 70
    private const val MIN_MAX_TRANSITIONS = 14
    private const val MIN_SUM_TRANSITIONS = 44
    private const val MAX_MINIMAP_MEAN = 115.0
    private const val GEAR_THRESHOLD = 0.78

    fun detect(frameBgr: Mat, gray: Mat, templates: TemplateLibrary): List<Box> {
        val w = gray.cols()
        val h = gray.rows()
        if (w <= h || w <= 0 || h <= 0) return emptyList()
        if (!hasDarkMinimap(gray, w, h)) return emptyList()

        val pillH = (h * PILL_HEIGHT_RATIO).roundToInt().coerceAtLeast(24)
        val yStart = (h * 0.34).roundToInt().coerceAtLeast(0)
        val yEnd = ((h * 0.72).roundToInt() - pillH).coerceAtMost(h - pillH)
        if (yEnd < yStart) return emptyList()

        val textX0 = (w * 0.62).roundToInt()
        val textX1 = (w * 0.75).roundToInt().coerceAtMost(w)
        val iconX0 = (w * 0.59).roundToInt()
        val iconX1 = (w * 0.618).roundToInt().coerceAtMost(w)
        val pillX0 = (w * 0.585).roundToInt()
        val pillX1 = (w * 0.76).roundToInt().coerceAtMost(w)
        if (textX1 <= textX0 || iconX1 <= iconX0) return emptyList()

        val textCols = (textX1 - textX0 + STEP_X - 1) / STEP_X
        val textStartEndX = (w * 0.665).roundToInt().coerceAtMost(textX1)
        val midRows = ((pillH * 0.46).roundToInt() / 2).coerceAtLeast(4)
        val minMidBright = (textCols * midRows * 0.075).roundToInt().coerceAtLeast(68)
        val minStartBright = (minMidBright / 4).coerceAtLeast(18)

        val roiX0 = iconX0
        val roiW = textX1 - roiX0
        val roiH = yEnd + pillH - yStart
        val channels = frameBgr.channels().coerceAtLeast(1)
        val sub = frameBgr.submat(yStart, yStart + roiH, roiX0, roiX0 + roiW)
        val raw = ByteArray(roiW * roiH * channels)
        try {
            sub.get(0, 0, raw)
        } finally {
            sub.release()
        }

        // Rút gọn mỗi pixel trong ROI thành max(B, G, R) để bắt chữ màu hiếm (xanh lá, xanh dương...).
        val buf = ByteArray(roiW * roiH)
        if (channels >= 3) {
            var i = 0
            var j = 0
            while (i < buf.size) {
                val b = raw[j].toInt() and 0xFF
                val g = raw[j + 1].toInt() and 0xFF
                val r = raw[j + 2].toInt() and 0xFF
                buf[i++] = max(b, max(g, r)).toByte()
                j += channels
            }
        } else {
            System.arraycopy(raw, 0, buf, 0, buf.size)
        }

        val borderScratch = IntArray(textCols * pillH)
        val scored = ArrayList<Pair<Int, Int>>()
        var y = yStart
        while (y <= yEnd) {
            val score = scoreWindow(
                buf, roiW, y - yStart, pillH, textX0 - roiX0, textX1 - roiX0, textStartEndX - roiX0,
                iconX0 - roiX0, iconX1 - roiX0, minMidBright, minStartBright, borderScratch,
            )
            if (score > 0) scored += y to score
            y += STEP_Y
        }
        if (scored.isEmpty()) return emptyList()

        val bubbleTemplate = templates.grayOrNull(Templates.OPTION_BUBBLE)
        val gearTemplate = templates.grayOrNull(Templates.OPTION_GEAR)
        val grouped = groupPeaks(scored, pillH)
        return grouped.mapNotNull { peakY ->
            val box = Box(pillX0, peakY, pillX1 - pillX0, pillH)
            val iconRoi = Box((w * 0.575).roundToInt(), (peakY - 12).coerceAtLeast(0), (w * 0.06).roundToInt(), pillH + 24)
            if (bubbleTemplate != null &&
                TemplateMatcher.findBest(gray, bubbleTemplate, iconRoi, DialogueDetector.BUBBLE_THRESHOLD) != null
            ) {
                return@mapNotNull null
            }
            if (gearTemplate != null &&
                TemplateMatcher.findBest(gray, gearTemplate, iconRoi, GEAR_THRESHOLD) != null
            ) {
                return@mapNotNull null
            }
            box
        }
    }

    private fun scoreWindow(
        buf: ByteArray,
        w: Int,
        y: Int,
        pillH: Int,
        textX0: Int,
        textX1: Int,
        textStartEndX: Int,
        iconX0: Int,
        iconX1: Int,
        minMidBright: Int,
        minStartBright: Int,
        borderScratch: IntArray,
    ): Int {
        val topStart = y + (pillH * 0.07).roundToInt().coerceAtLeast(2)
        val topEnd = y + (pillH * 0.22).roundToInt()
        val midStart = y + (pillH * 0.32).roundToInt()
        val midEnd = y + (pillH * 0.80).roundToInt()
        val botStart = y + (pillH * 0.82).roundToInt()
        val botEnd = y + (pillH * 0.96).roundToInt()

        var topCount = 0
        var yy = topStart
        while (yy < topEnd) {
            val rowOff = yy * w
            var xx = textX0
            while (xx < textX1) {
                borderScratch[topCount++] = buf[rowOff + xx].toInt() and 0xFF
                xx += STEP_X
            }
            yy += 2
        }
        var botCount = 0
        yy = botStart
        while (yy < botEnd) {
            val rowOff = yy * w
            var xx = textX0
            while (xx < textX1) {
                borderScratch[topCount + botCount] = buf[rowOff + xx].toInt() and 0xFF
                botCount++
                xx += STEP_X
            }
            yy += 2
        }
        if (topCount == 0 || botCount == 0) return 0

        borderScratch.sort(0, topCount)
        val topMedian = borderScratch[topCount / 2]
        borderScratch.sort(topCount, topCount + botCount)
        val botMedian = borderScratch[topCount + botCount / 2]
        if (kotlin.math.abs(topMedian - botMedian) > MAX_BORDER_MEDIAN_DIFF) return 0

        val bgMedian = (topMedian + botMedian) / 2
        val thresh = max(MIN_TEXT_BRIGHT, bgMedian + TEXT_CONTRAST)

        var topBright = 0
        for (i in 0 until topCount) {
            if (borderScratch[i] >= thresh) topBright++
        }
        var botBright = 0
        for (i in topCount until topCount + botCount) {
            if (borderScratch[i] >= thresh) botBright++
        }

        var midBright = 0
        var startBright = 0
        var midNonWhite = 0
        var midTotal = 0
        val nonWhiteMax = bgMedian + 16
        yy = midStart
        while (yy < midEnd) {
            val rowOff = yy * w
            var xx = textX0
            while (xx < textX1) {
                val v = buf[rowOff + xx].toInt() and 0xFF
                if (v >= thresh) {
                    midBright++
                    if (xx < textStartEndX) startBright++
                }
                if (v <= nonWhiteMax) midNonWhite++
                midTotal++
                xx += STEP_X
            }
            yy += 2
        }

        if (midBright < minMidBright || startBright < minStartBright) return 0
        if (midNonWhite < (midTotal * 0.30).roundToInt()) return 0
        val borderCap = max(12, midBright / 4)
        if (topBright > borderCap || botBright > borderCap) return 0

        // Kiểm tra số lần chuyển tiếp tối<->sáng theo chiều ngang ở phần chữ:
        // chữ thật có nhiều nét mảnh tách rời, còn mảng băng/tuyết phát sáng là khối đặc ít chuyển tiếp.
        var maxTr = 0
        var sumTr = 0
        val trStartY = y + (pillH * 0.42).roundToInt()
        val trEndY = y + (pillH * 0.70).roundToInt()
        yy = trStartY
        while (yy < trEndY) {
            val rowOff = yy * w
            var prev = (buf[rowOff + textX0].toInt() and 0xFF) >= thresh
            var tr = 0
            var xx = textX0 + 2
            while (xx < textX1) {
                val cur = (buf[rowOff + xx].toInt() and 0xFF) >= thresh
                if (cur != prev) {
                    tr++
                    prev = cur
                }
                xx += 2
            }
            if (tr > maxTr) maxTr = tr
            sumTr += tr
            yy += 4
        }
        if (maxTr < MIN_MAX_TRANSITIONS || sumTr < MIN_SUM_TRANSITIONS) return 0

        var minIcon = 255
        var maxIcon = 0
        yy = y + (pillH * 0.20).roundToInt()
        val iconEndY = y + (pillH * 0.82).roundToInt()
        while (yy < iconEndY) {
            val rowOff = yy * w
            var xx = iconX0
            while (xx < iconX1) {
                val v = buf[rowOff + xx].toInt() and 0xFF
                if (v < minIcon) minIcon = v
                if (v > maxIcon) maxIcon = v
                xx += 3
            }
            yy += 3
        }
        if (maxIcon - minIcon < MIN_ICON_RANGE) return 0

        return midBright
    }

    /** Kiểm tra vùng minimap tròn tối ở góc trên trái; loại bỏ màn hình chính hoặc cửa sổ thu nhỏ khi vuốt thoát. */
    private fun hasDarkMinimap(gray: Mat, w: Int, h: Int): Boolean {
        val x0 = (w * 0.105).roundToInt()
        val y0 = (h * 0.09).roundToInt()
        val mw = ((w * 0.130).roundToInt() - x0).coerceAtLeast(8)
        val mh = ((h * 0.14).roundToInt() - y0).coerceAtLeast(8)
        val sub = gray.submat(y0, (y0 + mh).coerceAtMost(h), x0, (x0 + mw).coerceAtMost(w))
        val buf = ByteArray(sub.cols() * sub.rows())
        try {
            sub.get(0, 0, buf)
        } finally {
            sub.release()
        }
        var sum = 0L
        for (b in buf) sum += b.toInt() and 0xFF
        return sum.toDouble() / buf.size < MAX_MINIMAP_MEAN
    }

    /** Gom các cửa sổ liền kề thành một đỉnh duy nhất cho mỗi dòng vật nhặt, sắp từ trên xuống. */
    private fun groupPeaks(scored: List<Pair<Int, Int>>, pillH: Int): List<Int> {
        val result = ArrayList<Int>()
        var bestY = scored[0].first
        var bestScore = scored[0].second
        var lastY = scored[0].first
        for (i in 1 until scored.size) {
            val (y, s) = scored[i]
            if (y - lastY <= pillH / 2) {
                if (s > bestScore) {
                    bestY = y
                    bestScore = s
                }
            } else {
                result += bestY
                bestY = y
                bestScore = s
            }
            lastY = y
        }
        result += bestY
        return result
    }
}
