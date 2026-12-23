package io.github.ireinamaid150700.skiptale.core.music

import kotlin.math.abs
import kotlin.math.sqrt

private const val NS_PER_MS = 1_000_000.0

/** Khoảng cách ngắn nhất giữa hai khung liền nhau để một cặp được dùng, ms. Ngắn hơn thì độ dời quá nhỏ để đo. */
const val FALL_MIN_PAIR_GAP_MS = 5.0

/** Khoảng cách dài nhất giữa hai khung liền nhau để một cặp được dùng, ms. Dài hơn thì nốt dời quá xa, dễ nhầm nốt. */
const val FALL_MAX_PAIR_GAP_MS = 50.0

/** Độ dời tối đa được thử giữa hai khung, tính theo khối. Với khối 8 px là 96 px, đủ cho nốt rơi nhanh ở khung thưa. */
const val FALL_MAX_SHIFT_BLOCKS = 12

/**
 * Năng lượng phần dư tối thiểu (tổng bình phương độ lệch quanh trung bình của phần dư sau khi trừ nền, cả làn) của mỗi khung trong cặp.
 * Dưới ngưỡng thì làn chỉ có nhiễu, bỏ cặp. Giả định độ sáng thang 0..255: ngưỡng tương đương một khối lệch khoảng 32.
 */
const val FALL_MIN_RESIDUAL_ENERGY = 1000.0

/** Tương quan chuẩn hóa tối thiểu ở đỉnh để nhận một cặp. */
const val FALL_MIN_PEAK_CORRELATION = 0.6

/** Hồ sơ cột của một khung: [lanes]`[i]` là độ sáng từng khối của làn i, từ trên xuống. */
class ProfileFrame(val timestampNanos: Long, val lanes: List<FloatArray>)

/**
 * Tốc độ rơi ước được, pixel mỗi ms, hoặc `null` khi không đủ dữ liệu.
 *
 * Cách tính:
 * - Bỏ khung trùng trước (xem [distinctFrames]): máy chụp nhanh hơn game vẽ, nên một khung game thường được chụp hai
 *   lần. Nếu giữ, cặp "lần chụp sau, khung game kế" có độ dời của cả một khung game mà khoảng cách chỉ nửa khung, làm
 *   tốc độ gấp đôi (Lần A: 1,20 thay vì 0,62 px/ms).
 * - Nền đứng yên bị trừ đi: với mỗi làn, nền của mỗi khối là trung vị độ sáng của khối đó qua mọi khung.
 *   Phần dư bằng hồ sơ trừ nền.
 * - Với mỗi làn và mỗi cặp khung liền nhau có khoảng cách trong [[FALL_MIN_PAIR_GAP_MS], [FALL_MAX_PAIR_GAP_MS]] ms,
 *   tìm độ dời `s` theo khối, từ 0 tới [FALL_MAX_SHIFT_BLOCKS], sao cho tương quan chuẩn hóa giữa phần dư khung
 *   trước dời xuống `s` khối và phần dư khung sau là lớn nhất. Chỉ nhận đỉnh ở độ dời dương, vì nốt chỉ rơi xuống.
 * - Tinh chỉnh dưới một khối bằng nội suy parabol quanh đỉnh (ba điểm `s-1`, `s`, `s+1`).
 * - Bỏ cặp khi phần dư của một trong hai khung có năng lượng dưới [FALL_MIN_RESIDUAL_ENERGY], hoặc khi đỉnh tương
 *   quan dưới [FALL_MIN_PEAK_CORRELATION], hoặc khi đỉnh nằm ở 0 hay ở [FALL_MAX_SHIFT_BLOCKS] (không tinh chỉnh được).
 * - Mỗi cặp cho `s * blockPx / dtMs`. Kết quả là trung vị của mọi cặp được nhận, nếu có ít nhất [minPairs] cặp;
 *   nếu không thì `null`.
 *
 * Làn có số khối khác số khối của khung đầu bị bỏ qua ở khung đó.
 */
fun estimateFallSpeed(frames: List<ProfileFrame>, blockPx: Int, minPairs: Int = 20): Double? {
    require(blockPx > 0) { "blockPx $blockPx" }
    val distinct = distinctFrames(frames)
    val speeds = ArrayList<Double>()
    for (lane in laneResiduals(distinct)) {
        for (k in 0 until lane.frames.size - 1) {
            val dtMs = (lane.frames[k + 1].timestampNanos - lane.frames[k].timestampNanos) / NS_PER_MS
            if (dtMs < FALL_MIN_PAIR_GAP_MS || dtMs > FALL_MAX_PAIR_GAP_MS) continue
            if (!lane.hasNote(k) || !lane.hasNote(k + 1)) continue
            val shift = bestShift(lane.residuals[k], lane.residuals[k + 1]) ?: continue
            speeds += shift * blockPx / dtMs
        }
    }
    if (speeds.size < minPairs) return null
    return median(speeds.toDoubleArray())
}

/**
 * Nhịp vẽ của game, đo trên các khung game khác nhau (xem [distinctFrames]), khác với nhịp chụp ở [FrameTiming].
 *
 * @property intervals số khoảng cách được tính.
 * @property fps số khung game khác nhau mỗi giây: [intervals] chia cho tổng độ dài các khoảng đó.
 * @property intervalP50Ms trung vị khoảng cách giữa hai khung game khác nhau liền nhau, ms.
 * @property intervalP99Ms phân vị 99 của khoảng cách đó, ms.
 */
data class DistinctFrameTiming(val intervals: Int, val fps: Double, val intervalP50Ms: Double, val intervalP99Ms: Double)

/**
 * Nhịp khung game khác nhau trong [frames], hoặc `null` khi không có khoảng nào được tính.
 *
 * Chỉ tính những lúc có ít nhất một nốt trong vùng đọc: khoảng từ một khung tới khung khác nhau kế tiếp được tính khi
 * khung đầu có nốt ở ít nhất một làn (năng lượng phần dư từ [FALL_MIN_RESIDUAL_ENERGY], cùng cách trừ nền với
 * [estimateFallSpeed]). Lúc không có nốt, hình có thể đứng yên lâu mà game vẫn vẽ đều, nên khoảng đó không nói gì về
 * nhịp vẽ. Phân vị dùng rank gần nhất, giống [frameTiming].
 */
fun distinctFrameTiming(frames: List<ProfileFrame>): DistinctFrameTiming? {
    val distinct = distinctFrames(frames)
    val withNote = BooleanArray(distinct.size)
    for (lane in laneResiduals(distinct)) {
        for (k in lane.frames.indices) if (lane.hasNote(k)) withNote[lane.frameIndices[k]] = true
    }
    val intervals = (0 until distinct.size - 1).filter { withNote[it] }
        .map { distinct[it + 1].timestampNanos - distinct[it].timestampNanos }
        .sorted()
    if (intervals.isEmpty()) return null
    val totalNs = intervals.sum()
    return DistinctFrameTiming(
        intervals = intervals.size,
        fps = if (totalNs > 0) intervals.size * 1e9 / totalNs else 0.0,
        intervalP50Ms = nearestRank(intervals, 50)!! / NS_PER_MS,
        intervalP99Ms = nearestRank(intervals, 99)!! / NS_PER_MS,
    )
}

/**
 * Các khung game khác nhau trong [frames]: bỏ khung mà hồ sơ cột ở mọi làn giống hệt khung ngay trước nó. Khung giữ
 * lại mang mốc của lần chụp đầu tiên, tức lúc hình đó xuất hiện sớm nhất mà máy thấy.
 */
internal fun distinctFrames(frames: List<ProfileFrame>): List<ProfileFrame> {
    val out = ArrayList<ProfileFrame>(frames.size)
    for ((i, frame) in frames.withIndex()) {
        if (i > 0 && sameProfile(frames[i - 1], frame)) continue
        out += frame
    }
    return out
}

private fun sameProfile(a: ProfileFrame, b: ProfileFrame): Boolean =
    a.lanes.size == b.lanes.size && a.lanes.indices.all { a.lanes[it].contentEquals(b.lanes[it]) }

/**
 * Phần dư của một làn sau khi trừ nền, trên những khung có cùng số khối với khung đầu ở làn đó.
 *
 * @property frameIndices chỉ số trong danh sách khung đưa vào của từng khung được dùng.
 */
private class LaneResidual(
    val frames: List<ProfileFrame>,
    val frameIndices: IntArray,
    val residuals: List<FloatArray>,
    private val energies: DoubleArray,
) {
    /** Khung thứ [k] (trong [frames]) có nốt trong vùng đọc ở làn này: năng lượng phần dư từ [FALL_MIN_RESIDUAL_ENERGY]. */
    fun hasNote(k: Int): Boolean = energies[k] >= FALL_MIN_RESIDUAL_ENERGY
}

/**
 * Phần dư từng làn của [frames]: nền mỗi khối là trung vị độ sáng của khối đó qua mọi khung dùng được; làn có dưới
 * 2 khung dùng được hoặc dưới 2 khối bị bỏ.
 */
private fun laneResiduals(frames: List<ProfileFrame>): List<LaneResidual> {
    if (frames.size < 2) return emptyList()
    val laneCount = frames.minOf { it.lanes.size }
    return (0 until laneCount).mapNotNull { lane ->
        val blocks = frames[0].lanes[lane].size
        val indices = frames.indices.filter { frames[it].lanes[lane].size == blocks }.toIntArray()
        if (indices.size < 2 || blocks < 2) return@mapNotNull null
        val usable = indices.map { frames[it] }
        val baseline = FloatArray(blocks) { b -> median(DoubleArray(usable.size) { usable[it].lanes[lane][b].toDouble() }).toFloat() }
        val residuals = usable.map { f -> FloatArray(blocks) { f.lanes[lane][it] - baseline[it] } }
        LaneResidual(usable, indices, residuals, DoubleArray(residuals.size) { centeredEnergy(residuals[it]) })
    }
}

/** Độ dời (khối, có phần lẻ) làm tương quan lớn nhất, hoặc `null` khi cặp không đạt các ngưỡng. */
private fun bestShift(prev: FloatArray, next: FloatArray): Double? {
    val max = minOf(FALL_MAX_SHIFT_BLOCKS, prev.size - 1)
    val corr = DoubleArray(max + 1) { correlation(prev, next, it) }
    var peak = 0
    for (s in 1..max) if (corr[s] > corr[peak]) peak = s
    if (peak == 0 || peak == max || corr[peak] < FALL_MIN_PEAK_CORRELATION) return null
    val before = corr[peak - 1]
    val after = corr[peak + 1]
    val denom = before - 2 * corr[peak] + after
    val offset = if (abs(denom) < 1e-12) 0.0 else 0.5 * (before - after) / denom
    val shift = peak + offset.coerceIn(-0.5, 0.5)
    return if (shift > 0) shift else null
}

/** Tổng bình phương độ lệch của [values] quanh trung bình của chúng. */
private fun centeredEnergy(values: FloatArray): Double {
    val mean = values.average()
    return values.sumOf { (it - mean) * (it - mean) }
}

/**
 * Tương quan Pearson giữa [prev] dời xuống [s] khối và [next], trên phần hai bên chồng nhau (trừ trung bình của
 * từng đoạn đang so, nên phần dư phẳng hay lệch đều cả cột không cho tương quan cao).
 */
private fun correlation(prev: FloatArray, next: FloatArray, s: Int): Double {
    val n = next.size - s
    if (n < 2) return 0.0
    var prevSum = 0.0
    var nextSum = 0.0
    for (b in s until next.size) {
        prevSum += prev[b - s]
        nextSum += next[b]
    }
    val prevMean = prevSum / n
    val nextMean = nextSum / n
    var cross = 0.0
    var prevEnergy = 0.0
    var nextEnergy = 0.0
    for (b in s until next.size) {
        val prevDev = prev[b - s] - prevMean
        val nextDev = next[b] - nextMean
        cross += prevDev * nextDev
        prevEnergy += prevDev * prevDev
        nextEnergy += nextDev * nextDev
    }
    val norm = sqrt(prevEnergy * nextEnergy)
    return if (norm < 1e-9) 0.0 else cross / norm
}

/** Trung vị của [values] (sắp lại tại chỗ); trung bình hai phần tử giữa khi số phần tử chẵn. */
private fun median(values: DoubleArray): Double {
    values.sort()
    val mid = values.size / 2
    return if (values.size % 2 == 1) values[mid] else (values[mid - 1] + values[mid]) / 2
}
