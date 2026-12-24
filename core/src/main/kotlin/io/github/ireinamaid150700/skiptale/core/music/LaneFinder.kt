package io.github.ireinamaid150700.skiptale.core.music

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt

/** Kết quả tìm làn trên một khung. */
sealed interface LaneSearch {
    data class Found(val layout: LaneLayout) : LaneSearch

    data class NotFound(val miss: LaneMiss) : LaneSearch
}

/**
 * Vì sao không tìm thấy làn. Với chủ, cả ba đều có cùng một lời nhắc: chưa ở kiểu rơi thẳng đứng (垂直模式) hoặc chưa
 * vào màn chơi. Lý do chi tiết chỉ để ghi log.
 */
enum class LaneMiss {
    /** Không hàng nào ở 1/3 dưới khung có đủ số đốm trắng cỡ chấm làn. */
    NOT_ENOUGH_DOTS,

    /** Có hàng đủ đốm nhưng khoảng cách giữa các đốm không đều (ví dụ kiểu rơi vòng cung). */
    NOT_EVEN,

    /** Các đốm cách đều nhưng không cân giữa màn. */
    NOT_CENTERED,
}

/**
 * Tìm [laneCount] chấm trắng trên vạch của 千音雅集 ở kiểu rơi thẳng đứng, lúc game đang đếm ngược (issue #13).
 *
 * Cách tìm:
 * - Quét từng hàng (cách 2 px) ở 1/3 dưới khung, lấy các đoạn điểm trắng liền nhau có bề rộng cỡ một chấm
 *   (khoảng 1–6% chiều cao khung). Vạch ngang nối các chấm dài hơn nhiều, nên các hàng cắt qua vạch bị loại; các hàng
 *   cắt qua chấm ở trên và dưới vạch vẫn dùng được.
 * - Một hàng đạt khi có [laneCount] đoạn liền nhau cách đều trong ±[EVEN_TOLERANCE_PX] px (tính theo khung cao 1080),
 *   khoảng cách 6–16% chiều rộng, và tâm của cả hàng cách giữa khung không quá 3% chiều rộng.
 * - Các hàng đạt có cùng vị trí đốm được gom lại; nhóm đông nhất là kết quả. x của mỗi làn là trung vị tâm đốm của
 *   nhóm. y là trung vị của tâm theo chiều dọc của từng chấm, đo bằng cách dò lên và xuống tại x của làn.
 */
fun findLanes(frame: RgbaFrame, laneCount: Int = MUSIC_LANES): LaneSearch {
    require(laneCount >= 2) { "laneCount $laneCount < 2" }
    val scale = frame.height / REFERENCE_HEIGHT
    val tolerance = max(2.0, EVEN_TOLERANCE_PX * scale)
    val minRun = max(3, (frame.height * MIN_DOT_FRACTION).roundToInt())
    val maxRun = (frame.height * MAX_DOT_FRACTION).roundToInt()

    var sawEnoughRuns = false
    var sawEvenButOffCenter = false
    val rows = ArrayList<Pair<Int, DoubleArray>>()
    var y = frame.height * 2 / 3
    while (y < frame.height) {
        val centers = whiteRunCenters(frame, y, minRun, maxRun)
        if (centers.size >= laneCount) {
            sawEnoughRuns = true
            when (val fit = fitRow(centers, laneCount, frame.width, tolerance)) {
                is RowFit.Fits -> rows += y to fit.centers
                RowFit.OffCenter -> sawEvenButOffCenter = true
                RowFit.Uneven -> Unit
            }
        }
        y += ROW_STEP
    }

    val cluster = largestCluster(rows, tolerance)
    if (cluster == null || cluster.size < max(2, (MIN_ROWS * scale).roundToInt())) {
        val miss = when {
            sawEvenButOffCenter -> LaneMiss.NOT_CENTERED
            sawEnoughRuns -> LaneMiss.NOT_EVEN
            else -> LaneMiss.NOT_ENOUGH_DOTS
        }
        return LaneSearch.NotFound(miss)
    }

    val xs = List(laneCount) { lane -> median(cluster.map { it.second[lane] }).roundToInt() }
    val middleRow = cluster[cluster.size / 2].first
    val gap = max(2, (MAX_GAP_PX * scale).roundToInt())
    val centersY = xs.map { x -> verticalCenter(frame, x, middleRow, gap, maxRun) ?: middleRow.toDouble() }
    return LaneSearch.Found(LaneLayout(xs, median(centersY).roundToInt()))
}

/** Số làn của 千音雅集. */
const val MUSIC_LANES = 6

private const val REFERENCE_HEIGHT = 1080.0
private const val EVEN_TOLERANCE_PX = 3.0
private const val MIN_DOT_FRACTION = 0.008
private const val MAX_DOT_FRACTION = 0.06
private const val MIN_SPACING_FRACTION = 0.06
private const val MAX_SPACING_FRACTION = 0.16
private const val CENTER_TOLERANCE_FRACTION = 0.03
private const val ROW_STEP = 2

/** Số hàng đạt tối thiểu của nhóm (theo khung cao 1080); chấm cao khoảng 40 px nên có khoảng 15 hàng. */
private const val MIN_ROWS = 4

/** Khi dò dọc trong chấm, bỏ qua một quãng không trắng ngắn hơn số này (vạch mờ vẽ đè lên chấm). */
private const val MAX_GAP_PX = 6.0

/** Điểm trắng: cả ba kênh từ 215 và gần như không màu. Nền lửa cam có B thấp, vạch mờ có B khoảng 190–205. */
private fun isWhite(frame: RgbaFrame, x: Int, y: Int): Boolean {
    val r = frame.r(x, y)
    val g = frame.g(x, y)
    val b = frame.b(x, y)
    if (r < WHITE_MIN || g < WHITE_MIN || b < WHITE_MIN) return false
    return maxOf(r, g, b) - minOf(r, g, b) <= WHITE_MAX_SPREAD
}

private const val WHITE_MIN = 215
private const val WHITE_MAX_SPREAD = 45

private fun whiteRunCenters(frame: RgbaFrame, y: Int, minRun: Int, maxRun: Int): DoubleArray {
    val out = ArrayList<Double>()
    var start = -1
    for (x in 0..frame.width) {
        val white = x < frame.width && isWhite(frame, x, y)
        if (white && start < 0) start = x
        if (!white && start >= 0) {
            val length = x - start
            if (length in minRun..maxRun) out += start + (length - 1) / 2.0
            start = -1
        }
    }
    return out.toDoubleArray()
}

private sealed interface RowFit {
    class Fits(val centers: DoubleArray) : RowFit

    data object OffCenter : RowFit

    data object Uneven : RowFit
}

private fun fitRow(centers: DoubleArray, laneCount: Int, width: Int, tolerance: Double): RowFit {
    var offCenter = false
    for (first in 0..centers.size - laneCount) {
        val window = centers.copyOfRange(first, first + laneCount)
        val spacing = (window.last() - window.first()) / (laneCount - 1)
        if (spacing < width * MIN_SPACING_FRACTION || spacing > width * MAX_SPACING_FRACTION) continue
        val even = (1 until laneCount).all { abs(window[it] - window[it - 1] - spacing) <= tolerance }
        if (!even) continue
        val middle = (window.first() + window.last()) / 2
        if (abs(middle - width / 2.0) <= width * CENTER_TOLERANCE_FRACTION) return RowFit.Fits(window)
        offCenter = true
    }
    return if (offCenter) RowFit.OffCenter else RowFit.Uneven
}

/** Nhóm các hàng có cùng vị trí đốm (từng đốm lệch không quá [tolerance]); trả nhóm đông nhất, theo thứ tự hàng. */
private fun largestCluster(rows: List<Pair<Int, DoubleArray>>, tolerance: Double): List<Pair<Int, DoubleArray>>? {
    val clusters = ArrayList<MutableList<Pair<Int, DoubleArray>>>()
    for (row in rows) {
        val home = clusters.firstOrNull { c ->
            val ref = c.first().second
            ref.indices.all { abs(ref[it] - row.second[it]) <= tolerance }
        }
        if (home != null) home += row else clusters += mutableListOf(row)
    }
    return clusters.maxByOrNull { it.size }
}

/** Tâm theo chiều dọc của chấm chứa ([x], [fromY]): dò lên và xuống tới hết điểm trắng, bỏ qua quãng hở ngắn. */
private fun verticalCenter(frame: RgbaFrame, x: Int, fromY: Int, gap: Int, maxExtent: Int): Double? {
    if (!isWhite(frame, x, fromY)) return null
    fun edge(step: Int): Int {
        var last = fromY
        var y = fromY + step
        while (y in 0 until frame.height && abs(y - fromY) <= maxExtent) {
            if (isWhite(frame, x, y)) {
                last = y
            } else if (abs(y - last) > gap) {
                break
            }
            y += step
        }
        return last
    }
    return (edge(-1) + edge(1)) / 2.0
}

private fun median(values: List<Double>): Double {
    val s = values.sorted()
    return if (s.size % 2 == 1) s[s.size / 2] else (s[s.size / 2 - 1] + s[s.size / 2]) / 2
}
