package io.github.ireinamaid150700.skiptale.core.music

private const val NS_PER_MS = 1_000_000.0

/** Khoảng cách dài nhất giữa hai khung game khác nhau liền nhau để còn theo được một hoa, ms. Dài hơn thì dễ nhầm hoa. */
const val FALL_MAX_PAIR_GAP_MS = 50.0

/**
 * Độ dời xuống tối đa của mép trên một hoa giữa hai khung game liền nhau, theo khối. Với khối 8 px là 96 px, đủ cho hoa
 * rơi nhanh ở khung thưa, mà vẫn ngắn hơn khoảng cách giữa hai hoa liền nhau trong một làn (hoa dài khoảng 100 px).
 */
const val FALL_MAX_SHIFT_BLOCKS = 12

/**
 * Năng lượng phần dư tối thiểu (tổng bình phương độ lệch quanh trung bình của phần dư sau khi trừ nền, cả làn) để một
 * khung tính là có nốt ở làn đó (xem [distinctFrameTiming]). Giả định độ sáng thang 0..255: ngưỡng tương đương một khối
 * lệch khoảng 32.
 */
const val FALL_MIN_RESIDUAL_ENERGY = 1000.0

/** Tương quan chuẩn hóa tối thiểu ở đỉnh để nhận một bước dời (xem [NoteFallDetector]). */
const val FALL_MIN_PEAK_CORRELATION = 0.6

/**
 * Độ sáng dải giữa tối thiểu của một khối thuộc hoa, thang 0..255 (trung bình R, G, B). Hoa vàng và hoa hồng (luật nhận
 * nốt #16: R ≥ 235, G ≥ 100) sáng khoảng 170–220 ở lõi; thanh nốt giữ khoảng 100–130 và nền vùng đọc ở Lần A không quá
 * khoảng 110. Trên Lần A, mọi ngưỡng từ 120 tới 170 cho 0,638–0,646 px/ms.
 */
const val FALL_FLOWER_MIN_LUMA = 150f

/** Hoa là dãy dài ít nhất chừng này khối (luật nhận nốt #16; hoa thật dài 11–12 khối). */
const val FALL_FLOWER_MIN_BLOCKS = 7

/** Trong một hoa được hở tối đa chừng này khối liền nhau dưới [FALL_FLOWER_MIN_LUMA] (luật nhận nốt #16). */
const val FALL_FLOWER_MAX_GAP_BLOCKS = 2

/** Một nốt cần ít nhất chừng này lần nhìn hoa nằm trọn vùng đọc, ở các khung game khác nhau, mới lấy độ dốc. */
const val FALL_MIN_SIGHTINGS = 8

/** Số nốt tối thiểu để ước tốc độ. */
const val FALL_MIN_NOTES = 5

/** Hồ sơ cột của một khung: [lanes]`[i]` là độ sáng từng khối của làn i, từ trên xuống. */
class ProfileFrame(val timestampNanos: Long, val lanes: List<FloatArray>)

/**
 * Tốc độ rơi ước được, pixel mỗi ms, hoặc `null` khi không đủ dữ liệu. Cùng cách với luật nhận nốt C1 (#16, Tech lead
 * chốt sau Lần A), để C1 dùng lại khi ước tốc độ trong lúc chơi.
 *
 * Cách tính:
 * - Bỏ khung trùng trước (xem [distinctFrames]): máy chụp nhanh hơn game vẽ, nên một khung game thường được chụp hai
 *   lần. Nếu giữ, hai lần chụp của một khung cho hoa đứng yên trong lúc thời gian vẫn chạy.
 * - Hoa ở một khung là dãy khối sáng từ [FALL_FLOWER_MIN_LUMA], hở tối đa [FALL_FLOWER_MAX_GAP_BLOCKS] khối, dài ít nhất
 *   [FALL_FLOWER_MIN_BLOCKS] khối, tìm trên cả cột.
 * - Chỉ dùng hoa nằm trọn vùng đọc: không chạm khối đầu cột (mép trên vùng đọc), và kết thúc trước khối
 *   [LaneGeometry.READ_ZONE_BLOCKS], tức mép dưới trên y 790 ở khung 1080, chưa vào vùng ánh sáng quanh chấm. Hoa bị
 *   cắt ở mép vùng có một mép đứng yên trong lúc thời gian vẫn chạy, làm độ dốc thấp đi (bản trước dùng cả cột và ra
 *   0,619 trên Lần A).
 * - Theo từng hoa qua các khung game liền nhau của một làn: hoa ở khung sau là hoa nằm trọn vùng đọc có mép trên dời
 *   xuống ít nhất (0 tới [FALL_MAX_SHIFT_BLOCKS] khối) so với lần nhìn trước. Hai khung cách nhau hơn
 *   [FALL_MAX_PAIR_GAP_MS] thì mọi hoa đang theo kết thúc.
 * - Vị trí của hoa là mép trên (khối đầu của dãy). Mép dưới ở Lần A bị thanh nốt giữ và hiệu ứng phía dưới kéo lệch ở
 *   làn 3 và 4, mép trên thì không.
 * - Mỗi nốt có từ [FALL_MIN_SIGHTINGS] lần nhìn cho một độ dốc: đường thẳng bình phương tối thiểu của vị trí theo thời
 *   gian, đổi ra px/ms bằng [blockPx] (số thực: cao cột chia số khối, không làm tròn xuống, vì màn khác 1080 cho khối không nguyên).
 * - Kết quả là trung vị độ dốc của các nốt, nếu có ít nhất [minNotes] nốt; nếu không thì `null`.
 *
 * Làn có số khối khác [LaneGeometry.PROFILE_BLOCKS] bị bỏ qua ở khung đó.
 */
fun estimateFallSpeed(frames: List<ProfileFrame>, blockPx: Double, minNotes: Int = FALL_MIN_NOTES): Double? {
    require(blockPx > 0.0) { "blockPx $blockPx" }
    val distinct = distinctFrames(frames)
    val laneCount = distinct.minOfOrNull { it.lanes.size } ?: return null
    val slopes = ArrayList<Double>()
    for (lane in 0 until laneCount) {
        for (track in flowerTracks(distinct, lane)) {
            if (track.size >= FALL_MIN_SIGHTINGS) slopes += slope(track) * blockPx
        }
    }
    if (slopes.size < minNotes) return null
    return median(slopes.toDoubleArray())
}

/** Một lần nhìn một hoa: lúc [tMs] (ms, từ khung đầu), mép trên ở khối [top]. */
private class Sighting(val tMs: Double, val top: Int)

/** Các hoa đã theo được ở làn [lane] của [frames] (khung game khác nhau), mỗi hoa là các lần nhìn theo thứ tự. */
private fun flowerTracks(frames: List<ProfileFrame>, lane: Int): List<List<Sighting>> {
    val done = ArrayList<List<Sighting>>()
    var active = ArrayList<MutableList<Sighting>>()
    var previousNs: Long? = null
    val originNs = frames.firstOrNull()?.timestampNanos ?: 0L
    for (frame in frames) {
        val profile = frame.lanes[lane]
        if (profile.size != LaneGeometry.PROFILE_BLOCKS) continue
        val prev = previousNs
        if (prev != null && frame.timestampNanos - prev > FALL_MAX_PAIR_GAP_MS * NS_PER_MS) {
            done += active
            active = ArrayList()
        }
        previousNs = frame.timestampNanos
        val tMs = (frame.timestampNanos - originNs) / NS_PER_MS
        val tops = flowerTopsInReadZone(profile)
        val used = BooleanArray(tops.size)
        val next = ArrayList<MutableList<Sighting>>()
        for (track in active) {
            val last = track.last().top
            var best = -1
            for (i in tops.indices) {
                val shift = tops[i] - last
                if (used[i] || shift < 0 || shift > FALL_MAX_SHIFT_BLOCKS) continue
                if (best < 0 || shift < tops[best] - last) best = i
            }
            if (best < 0) {
                done += track
            } else {
                used[best] = true
                track += Sighting(tMs, tops[best])
                next += track
            }
        }
        for (i in tops.indices) if (!used[i]) next += mutableListOf(Sighting(tMs, tops[i]))
        active = next
    }
    done += active
    return done
}

/**
 * Khối đầu của các hoa nằm trọn vùng đọc trong [profile] (độ sáng từng khối, từ trên xuống), từ trên xuống. Dãy được tìm
 * trên cả cột, nên hoa đã chạm vùng ánh sáng quanh chấm tạo một dãy kéo dài quá vùng đọc và bị bỏ.
 */
internal fun flowerTopsInReadZone(profile: FloatArray): List<Int> {
    val out = ArrayList<Int>()
    var b = 0
    while (b < profile.size) {
        if (profile[b] < FALL_FLOWER_MIN_LUMA) {
            b++
            continue
        }
        val start = b
        var last = b
        var gap = 0
        b++
        while (b < profile.size) {
            if (profile[b] >= FALL_FLOWER_MIN_LUMA) {
                last = b
                gap = 0
            } else if (++gap > FALL_FLOWER_MAX_GAP_BLOCKS) {
                break
            }
            b++
        }
        val long = last - start + 1 >= FALL_FLOWER_MIN_BLOCKS
        if (long && start > 0 && last < LaneGeometry.READ_ZONE_BLOCKS) out += start
        b = last + 1
    }
    return out
}

/** Độ dốc (khối mỗi ms) của đường thẳng bình phương tối thiểu qua các lần nhìn [track] (ít nhất hai mốc khác nhau). */
private fun slope(track: List<Sighting>): Double {
    val meanT = track.sumOf { it.tMs } / track.size
    val meanY = track.sumOf { it.top.toDouble() } / track.size
    var sxx = 0.0
    var sxy = 0.0
    for (s in track) {
        sxx += (s.tMs - meanT) * (s.tMs - meanT)
        sxy += (s.tMs - meanT) * (s.top - meanY)
    }
    return sxy / sxx
}

/**
 * Nhịp vẽ của game, đo trên các khung game khác nhau (xem [distinctFrames]), khác với nhịp chụp ở [FrameTiming].
 *
 * @property intervals số khoảng cách được tính.
 * @property excludedIntervals số khoảng cách bị bộ lọc "có nốt" loại vì khung đầu không có nốt nào; cộng với
 *   [intervals] là mọi khoảng giữa hai khung game khác nhau liền nhau.
 * @property fps số khung game khác nhau mỗi giây: [intervals] chia cho tổng độ dài các khoảng đó.
 * @property intervalP50Ms trung vị khoảng cách giữa hai khung game khác nhau liền nhau, ms.
 * @property intervalP99Ms phân vị 99 của khoảng cách đó, ms.
 */
data class DistinctFrameTiming(
    val intervals: Int,
    val fps: Double,
    val intervalP50Ms: Double,
    val intervalP99Ms: Double,
    val excludedIntervals: Int,
)

/**
 * Nhịp khung game khác nhau trong [frames], hoặc `null` khi không có khoảng nào được tính.
 *
 * Chỉ tính những lúc có ít nhất một nốt trong vùng đọc: khoảng từ một khung tới khung khác nhau kế tiếp được tính khi
 * khung đầu có nốt ở ít nhất một làn (năng lượng phần dư từ [FALL_MIN_RESIDUAL_ENERGY] sau khi trừ nền, nền mỗi khối là
 * trung vị qua mọi khung). Lúc không có nốt, hình có thể đứng yên lâu mà game vẫn vẽ đều, nên khoảng đó không nói gì về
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
        excludedIntervals = distinct.size - 1 - intervals.size,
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

/** Tổng bình phương độ lệch của [values] quanh trung bình của chúng. */
private fun centeredEnergy(values: FloatArray): Double {
    val mean = values.average()
    return values.sumOf { (it - mean) * (it - mean) }
}

/** Trung vị của [values] (sắp lại tại chỗ); trung bình hai phần tử giữa khi số phần tử chẵn. */
private fun median(values: DoubleArray): Double {
    values.sort()
    val mid = values.size / 2
    return if (values.size % 2 == 1) values[mid] else (values[mid - 1] + values[mid]) / 2
}
