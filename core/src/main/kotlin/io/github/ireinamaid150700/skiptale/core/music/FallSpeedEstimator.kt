package io.github.ireinamaid150700.skiptale.core.music

import kotlin.math.abs
import kotlin.math.sqrt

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
    if (frames.size < 2) return null
    val laneCount = frames.minOf { it.lanes.size }
    val speeds = ArrayList<Double>()
    for (lane in 0 until laneCount) {
        val blocks = frames[0].lanes[lane].size
        val usable = frames.filter { it.lanes[lane].size == blocks }
        if (usable.size < 2 || blocks < 2) continue
        val baseline = FloatArray(blocks) { b -> median(DoubleArray(usable.size) { usable[it].lanes[lane][b].toDouble() }).toFloat() }
        val residuals = usable.map { f -> FloatArray(blocks) { f.lanes[lane][it] - baseline[it] } }
        val energies = residuals.map { r -> centeredEnergy(r) }
        for (i in 0 until usable.size - 1) {
            val dtMs = (usable[i + 1].timestampNanos - usable[i].timestampNanos) / 1_000_000.0
            if (dtMs < FALL_MIN_PAIR_GAP_MS || dtMs > FALL_MAX_PAIR_GAP_MS) continue
            if (energies[i] < FALL_MIN_RESIDUAL_ENERGY || energies[i + 1] < FALL_MIN_RESIDUAL_ENERGY) continue
            val shift = bestShift(residuals[i], residuals[i + 1]) ?: continue
            speeds += shift * blockPx / dtMs
        }
    }
    if (speeds.size < minPairs) return null
    return median(speeds.toDoubleArray())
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
