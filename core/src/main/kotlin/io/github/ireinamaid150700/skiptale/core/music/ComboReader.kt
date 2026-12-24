package io.github.ireinamaid150700.skiptale.core.music

import io.github.ireinamaid150700.skiptale.core.geometry.Box
import io.github.ireinamaid150700.skiptale.core.vision.TemplateLibrary
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.roundToInt

/** Số combo đọc được từ một khung (xem [ComboReader]). */
sealed interface ComboReading {
    /** Không thấy nhãn COMBO: khung không phải màn chơi, hoặc có thứ che vùng combo. */
    data object NoLabel : ComboReading

    /** Có nhãn mà không có chữ số: combo về 0 giữa bài (lúc đếm ngược combo hiện "0", không phải [Hidden]). */
    data object Hidden : ComboReading

    data class Value(val value: Int) : ComboReading

    /** Có [digits] chữ số nhưng có chữ số không khớp mẫu nào đủ tin (mẫu chưa có, hoặc bị che). Không đoán. */
    data class Unreadable(val digits: Int) : ComboReading
}

/**
 * Đọc số combo ở giữa mép trên màn chơi bài 千音雅集 (chữ số trắng, nhãn "COMBO" trắng ngay dưới).
 *
 * **Vị trí cố định:** vùng chữ số cố định theo tỉ lệ màn (giữa màn ngang, y 25 tới 110 ở khung cao 1080), không phụ thuộc
 * nhãn. Nhãn "COMBO" chỉ dùng để xác nhận có combo (không có nhãn thì [ComboReading.NoLabel]); không làm mốc vị trí.
 *
 * **Vùng đọc** ([region]): tính theo khung chuẩn cao 1080, hệ số `s = cao / 1080`; tâm ngang là `rộng / 2` (nhãn và chữ
 * số căn giữa quanh x = 1188 trên khung 2376). Hộp rộng 240 s, từ y = 25 s tới 140 s: chữ số ở y ≈ 32–105, nhãn ở
 * y ≈ 113–131. Chỉ đọc hộp này, không chép khung.
 *
 * **Cách đọc:** điểm ảnh "trắng" khi kênh nhỏ nhất của R, G, B ≥ 200 (hoa vàng hay hồng có B thấp nên không tính, ánh
 * xanh của "Tốt" nằm ngoài hộp). (1) Nhãn: hộp bao của điểm trắng trong dải y 108 s–140 s phải cỡ nhãn mẫu và khớp
 * mẫu `templates/combo/label.png` sau khi co về lưới 48×10. (2) Chữ số: trong dải y 25 s–110 s, mỗi dải cột liên tục có
 * điểm trắng là một chữ số (dải dưới 40 s² điểm trắng là nhiễu); mỗi chữ số lấy hộp bao, co về lưới 16×24 và so với mẫu
 * `templates/combo/digit_<d>.png` bằng sai khác trung bình tuyệt đối. Hộp bao làm kích thước chữ số không ảnh hưởng, nên
 * hiệu ứng nảy của combo (chữ cao 52–73 px trên khung 1080) không làm sai kết quả.
 *
 * **Mẫu chữ số:** Lần A có 0, 1, 2, 3, 4, 6, 8. Chữ số thiếu mẫu (5, 7, 9) không khớp mẫu nào đủ gần nên trả
 * [ComboReading.Unreadable]. Thêm mẫu: cắt chữ số từ khung thật bằng `:core:cropTemplate` thành `combo/digit_<d>.png`
 * (không phải sửa mã). Ngưỡng ([MAX_DISTANCE], [MIN_MARGIN]) chọn từ số đo trên 5 phần cắt thật có chữ số của Lần A (8 chữ số) (test
 * `ComboReaderTest` tính lại và khẳng định): cùng chữ số lệch nhiều nhất 0,044 (chữ 4 ở t50s so với mẫu cắt từ t40s), chữ số
 * khác gần nhất 0,178 (chữ 8). Ngưỡng 0,08 nằm dưới nửa khoảng đó, cộng chênh tối thiểu 0,05 giữa mẫu gần nhất và gần nhì.
 *
 * **Tốc độ:** một lần [read] đo trên JVM (máy phát triển, khung 2376×1080, đã khởi động) khoảng 0,08 ms (xem
 * trung bình 2000 lần đọc sau 500 lần khởi động; không còn test đo giờ vì kết quả trên CI không ổn định); không cấp phát mảng theo khung (dùng bộ đệm giữ lại), nên
 * **không an toàn khi gọi từ nhiều luồng**: mỗi luồng dùng một [ComboReader].
 */
class ComboReader(private val library: TemplateLibrary = TemplateLibrary()) {
    private class Grid(val cells: FloatArray, val aspect: Float)

    private val label: Grid? by lazy { library.grayOrNull(LABEL)?.let { gridOf(it.toMask(), it.cols(), it.rows(), LABEL_W, LABEL_H) } }
    private val digits: List<Grid?> by lazy {
        List(10) { d -> library.grayOrNull(digitName(d))?.let { gridOf(it.toMask(), it.cols(), it.rows(), GLYPH_W, GLYPH_H) } }
    }

    private var mask = BooleanArray(0)
    private var colCount = IntArray(0)
    private val cellsScratch = FloatArray(maxOf(LABEL_W * LABEL_H, GLYPH_W * GLYPH_H))

    /** Chỉ cho test: ghi (chữ số gần nhất, khoảng cách tốt nhất, khoảng cách tốt nhì) của từng chữ số đã đọc. */
    private var trace: ArrayList<FloatArray>? = null

    internal fun digitScores(frame: RgbaFrame): List<FloatArray> {
        val out = ArrayList<FloatArray>()
        trace = out
        try {
            read(frame)
        } finally {
            trace = null
        }
        return out
    }

    /** Đọc số combo của [frame]. */
    fun read(frame: RgbaFrame): ComboReading {
        val labelGrid = label ?: return ComboReading.NoLabel
        val s = frame.height / REF_HEIGHT
        val box = region(frame.width, frame.height).clipTo(frame.width, frame.height)
        if (box.isEmpty) return ComboReading.NoLabel
        val w = box.w
        val h = box.h
        if (mask.size < w * h) mask = BooleanArray(w * h)
        if (colCount.size < w) colCount = IntArray(w)
        for (y in 0 until h) {
            val row = (box.y + y) * frame.rowStride + box.x * 4
            val buf = frame.pixels
            for (x in 0 until w) {
                val i = row + x * 4
                val r = buf.get(i).toInt() and 0xFF
                val g = buf.get(i + 1).toInt() and 0xFF
                val b = buf.get(i + 2).toInt() and 0xFF
                mask[y * w + x] = minOf(r, minOf(g, b)) >= WHITE
            }
        }
        // Nhãn
        val ly0 = (LABEL_BAND_TOP * s).roundToInt() - box.y
        val ly1 = (LABEL_BAND_BOTTOM * s).roundToInt() - box.y
        if (!matchLabel(labelGrid, w, ly0.coerceIn(0, h), ly1.coerceIn(0, h), s)) return ComboReading.NoLabel
        // Chữ số
        val dy0 = ((DIGIT_BAND_TOP * s).roundToInt() - box.y).coerceIn(0, h)
        val dy1 = ((DIGIT_BAND_BOTTOM * s).roundToInt() - box.y).coerceIn(0, h)
        java.util.Arrays.fill(colCount, 0, w, 0)
        for (y in dy0 until dy1) for (x in 0 until w) if (mask[y * w + x]) colCount[x]++
        var count = 0
        var value = 0
        var unreadable = false
        var x = 0
        while (x < w) {
            if (colCount[x] == 0) { x++; continue }
            val x0 = x
            while (x < w && colCount[x] > 0) x++
            val glyph = glyphBox(w, x0, x, dy0, dy1, s) ?: continue
            count++
            val d = if (count > MAX_DIGITS) -1 else matchDigit(glyph, w, s)
            if (d < 0) unreadable = true else value = value * 10 + d
        }
        return when {
            count == 0 -> ComboReading.Hidden
            unreadable -> ComboReading.Unreadable(count)
            else -> ComboReading.Value(value)
        }
    }

    /** Hộp bao (x0, y0, x1, y1; mở ở cuối) của điểm trắng trong dải cột [x0], [x1); `null` khi ít điểm hơn ngưỡng nhiễu. */
    private fun glyphBox(w: Int, x0: Int, x1: Int, y0: Int, y1: Int, s: Double): IntArray? {
        var minY = Int.MAX_VALUE
        var maxY = -1
        var n = 0
        for (y in y0 until y1) for (x in x0 until x1) if (mask[y * w + x]) {
            n++
            if (y < minY) minY = y
            if (y > maxY) maxY = y
        }
        if (n < MIN_GLYPH_PIXELS * s * s) return null
        return intArrayOf(x0, minY, x1, maxY + 1)
    }

    /** Số chữ số khớp [glyph], hoặc -1 khi không khớp mẫu nào đủ tin. */
    private fun matchDigit(glyph: IntArray, w: Int, s: Double): Int {
        val bw = glyph[2] - glyph[0]
        val bh = glyph[3] - glyph[1]
        if (bh < GLYPH_MIN_H * s || bh > GLYPH_MAX_H * s) return -1
        val cells = cellsScratch
        fillCells(mask, w, glyph[0], glyph[1], bw, bh, GLYPH_W, GLYPH_H, cells)
        val aspect = bw.toFloat() / bh
        var best = -1
        var bestD = Float.MAX_VALUE
        var second = Float.MAX_VALUE
        for (d in 0 until 10) {
            val t = digits[d] ?: continue
            if (abs(aspect - t.aspect) > MAX_ASPECT_DIFF * t.aspect) continue
            val dist = distance(cells, t.cells, GLYPH_W * GLYPH_H)
            if (dist < bestD) { second = bestD; bestD = dist; best = d } else if (dist < second) second = dist
        }
        trace?.add(floatArrayOf(best.toFloat(), bestD, second))
        if (best < 0 || bestD > MAX_DISTANCE || second - bestD < MIN_MARGIN) return -1
        return best
    }

    private fun matchLabel(template: Grid, w: Int, y0: Int, y1: Int, s: Double): Boolean {
        if (y1 <= y0) return false
        var minX = Int.MAX_VALUE
        var maxX = -1
        var minY = Int.MAX_VALUE
        var maxY = -1
        for (y in y0 until y1) for (x in 0 until w) if (mask[y * w + x]) {
            if (x < minX) minX = x
            if (x > maxX) maxX = x
            if (y < minY) minY = y
            if (y > maxY) maxY = y
        }
        if (maxX < 0) return false
        val bw = maxX - minX + 1
        val bh = maxY - minY + 1
        if (bw < LABEL_MIN_W * s || bw > LABEL_MAX_W * s || bh < LABEL_MIN_H * s || bh > LABEL_MAX_H * s) return false
        fillCells(mask, w, minX, minY, bw, bh, LABEL_W, LABEL_H, cellsScratch)
        return distance(cellsScratch, template.cells, LABEL_W * LABEL_H) <= LABEL_MAX_DISTANCE
    }

    private fun distance(a: FloatArray, b: FloatArray, n: Int): Float {
        var sum = 0f
        for (i in 0 until n) sum += abs(a[i] - b[i])
        return sum / n
    }

    /** Mặt nạ trắng của ảnh mẫu xám (luma ≥ [WHITE]). */
    private fun org.opencv.core.Mat.toMask(): BooleanArray {
        val bytes = ByteArray(cols() * rows())
        get(0, 0, bytes)
        return BooleanArray(bytes.size) { (bytes[it].toInt() and 0xFF) >= WHITE }
    }

    /** Lưới của mặt nạ [m] cỡ [mw]×[mh]: lấy hộp bao điểm trắng, co về [gw]×[gh]. */
    private fun gridOf(m: BooleanArray, mw: Int, mh: Int, gw: Int, gh: Int): Grid {
        var minX = Int.MAX_VALUE
        var maxX = -1
        var minY = Int.MAX_VALUE
        var maxY = -1
        for (y in 0 until mh) for (x in 0 until mw) if (m[y * mw + x]) {
            if (x < minX) minX = x
            if (x > maxX) maxX = x
            if (y < minY) minY = y
            if (y > maxY) maxY = y
        }
        check(maxX >= 0) { "template without white pixel" }
        val bw = maxX - minX + 1
        val bh = maxY - minY + 1
        val cells = FloatArray(gw * gh)
        fillCells(m, mw, minX, minY, bw, bh, gw, gh, cells)
        return Grid(cells, bw.toFloat() / bh)
    }

    companion object {
        private const val LABEL = "templates/combo/label.png"
        private fun digitName(d: Int) = "templates/combo/digit_$d.png"

        /** Chiều cao khung chuẩn của các tọa độ trong lớp này. */
        private const val REF_HEIGHT = 1080.0
        private const val WHITE = 200

        // Hộp vùng đọc và các dải, tính theo khung cao 1080, tâm ngang = rộng / 2.
        private const val REGION_HALF_W = 120.0
        private const val REGION_TOP = 25.0
        private const val REGION_BOTTOM = 140.0
        private const val LABEL_BAND_TOP = 108.0
        private const val LABEL_BAND_BOTTOM = 140.0
        private const val DIGIT_BAND_TOP = 25.0
        private const val DIGIT_BAND_BOTTOM = 110.0

        // Cỡ nhãn: hộp bao 91×19 (nhãn nảy nhẹ: 84–91 × 17–19).
        private const val LABEL_MIN_W = 76.0
        private const val LABEL_MAX_W = 110.0
        private const val LABEL_MIN_H = 14.0
        private const val LABEL_MAX_H = 24.0

        // Chữ số cao 52–73 (lúc nảy); lấy rộng 40–90.
        private const val GLYPH_MIN_H = 40.0
        private const val GLYPH_MAX_H = 90.0
        private const val MIN_GLYPH_PIXELS = 40.0

        /** Số chữ số tối đa của combo (tới 9999); nhiều hơn là nhiễu nên [ComboReading.Unreadable]. Bài dài nhất cũng dưới 1000. */
        private const val MAX_DIGITS = 4

        private const val LABEL_W = 48
        private const val LABEL_H = 10
        private const val GLYPH_W = 16
        private const val GLYPH_H = 24

        /** Sai khác trung bình tuyệt đối tối đa tới mẫu gần nhất; chọn từ số đo ở `ComboReaderTest`. */
        internal const val MAX_DISTANCE = 0.08f

        /** Chênh tối thiểu giữa mẫu gần nhất và gần nhì: gần nhì sát thì không đoán. */
        internal const val MIN_MARGIN = 0.05f

        /**
         * Tỉ lệ rộng/cao của chữ số đọc được lệch tối đa 35% so với mẫu mới được so. Tỉ lệ của 7 mẫu từ 0,39 (chữ 1) tới 0,85
         * (chữ 4 đang nảy); cùng chữ số lệch dưới 0,1. Luật loại sớm mẫu hình dạng khác hẳn (chữ 1 so với chữ khác), không thay
         * cho [MAX_DISTANCE].
         */
        private const val MAX_ASPECT_DIFF = 0.35f

        /**
         * Sai khác trung bình tuyệt đối tối đa giữa lưới nhãn đọc được và nhãn mẫu. Số đo trên 5 khung có nhãn của Lần A: từ 0,006
         * (cùng cỡ với mẫu) tới 0,153 (nhãn đang nảy co 6%). Lấy 0,25: nhãn chỉ để xác nhận có combo, nên nới hơn chữ số.
         */
        private const val LABEL_MAX_DISTANCE = 0.25f

        /**
         * Hình chữ nhật vùng combo trên khung cỡ [width]×[height] (điểm ảnh khung thật), để app lưu phần cắt vùng combo
         * trong Lần B và bổ sung mẫu chữ số 5, 7, 9.
         */
        fun region(width: Int, height: Int): Box {
            val s = height / REF_HEIGHT
            val cx = width / 2.0
            val x = (cx - REGION_HALF_W * s).roundToInt()
            val y = (REGION_TOP * s).roundToInt()
            return Box(x, y, (2 * REGION_HALF_W * s).roundToInt(), (REGION_BOTTOM * s).roundToInt() - y)
        }

        /**
         * Co hộp [bw]×[bh] của [m] (hàng dài [mw], góc ([bx], [by])) về lưới [gw]×[gh]: mỗi ô là phần điểm trắng trong
         * các điểm ảnh nguồn rơi vào ô (ít nhất một điểm).
         */
        private fun fillCells(m: BooleanArray, mw: Int, bx: Int, by: Int, bw: Int, bh: Int, gw: Int, gh: Int, out: FloatArray) {
            for (gy in 0 until gh) {
                val y0 = floor(gy * bh.toDouble() / gh).toInt()
                val y1 = maxOf(y0 + 1, ceil((gy + 1) * bh.toDouble() / gh).toInt()).coerceAtMost(bh)
                for (gx in 0 until gw) {
                    val x0 = floor(gx * bw.toDouble() / gw).toInt()
                    val x1 = maxOf(x0 + 1, ceil((gx + 1) * bw.toDouble() / gw).toInt()).coerceAtMost(bw)
                    var on = 0
                    for (y in y0 until y1) for (x in x0 until x1) if (m[(by + y) * mw + bx + x]) on++
                    out[gy * gw + gx] = on.toFloat() / ((y1 - y0) * (x1 - x0))
                }
            }
        }
    }
}
