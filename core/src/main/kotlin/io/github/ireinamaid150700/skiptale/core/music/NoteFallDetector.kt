package io.github.ireinamaid150700.skiptale.core.music

import kotlin.math.abs
import kotlin.math.sqrt

/** Tương quan ở độ dời dương phải hơn tương quan ở độ dời 0 ít nhất chừng này, để thay đổi tại chỗ không bị tính là dời. */
private const val FALL_MIN_PEAK_MARGIN = 0.2

/**
 * Độ dời lớn nhất được xét giữa hai khung, theo khối (khối dài 1/58 cột, khoảng 8 px ở khung cao 1080). Nốt rơi khoảng
 * 0,8 px/ms, tức gần 2 khối mỗi khung ở 60 khung mỗi giây; 8 khối đủ cho khung 30 fps, khung trễ, hay tốc độ rơi gấp
 * đôi. Dời xa hơn thì không giống nốt rơi.
 */
private const val FALL_DETECT_MAX_SHIFT_BLOCKS = 8

/**
 * Nhận ra nốt đang rơi ở nửa trên các cột, phân biệt với thay đổi tại chỗ như lửa nhấp nháy hay số đếm ngược đổi số.
 *
 * Mỗi khung, với mỗi làn, lấy hiệu của dải giữa (3 kênh màu, nửa trên cột) giữa khung này và khung trước. Nốt rơi làm
 * cả mép trên lẫn mép dưới của nó dời xuống, nên hiệu của khung sau giống hiệu của khung trước dời xuống vài khối. Thay
 * đổi tại chỗ thì hiệu không dời: tương quan lớn nhất nằm ở độ dời 0, hoặc không có tương quan. Lửa bốc lên thì dời lên,
 * cũng không tính.
 *
 * Một cặp hiệu liền nhau của một làn là một bước dời xuống khi:
 * - mỗi hiệu có ít nhất một khối đổi hơn `noteDelta` ở một kênh (bỏ nhiễu nhỏ);
 * - trên các độ dời từ 0 tới [FALL_DETECT_MAX_SHIFT_BLOCKS] khối, tương quan lớn nhất nằm ở độ dời dương, ít nhất
 *   [FALL_MIN_PEAK_CORRELATION], và hơn tương quan ở độ dời 0 ít nhất [FALL_MIN_PEAK_MARGIN].
 *
 * Một làn có `stepsNeeded` bước dời xuống liền nhau thì coi là có nốt rơi. Hai khung cách nhau hơn [FALL_MAX_PAIR_GAP_MS]
 * thì mọi làn đếm lại từ đầu. Không an toàn khi gọi từ nhiều luồng.
 */
class NoteFallDetector(private val lanes: Int, private val noteDelta: Float, private val stepsNeeded: Int) {
    private val upper = LaneGeometry.PROFILE_BLOCKS / 2
    private var previous: FrameSample? = null

    /** Hiệu gần nhất của từng làn, `[kênh][khối]`; `null` khi hiệu đó không đổi đủ để xét. */
    private val lastDiff = arrayOfNulls<Array<FloatArray>>(lanes)
    private val steps = IntArray(lanes)

    /** Thêm khung [sample]. Trả `true` khi, tính cả khung này, một làn có đủ số bước dời xuống liền nhau. */
    fun offer(sample: FrameSample): Boolean {
        val prev = previous
        previous = sample
        val gapNanos = if (prev == null) Long.MAX_VALUE else sample.timestampNanos - prev.timestampNanos
        if (prev == null || gapNanos <= 0 || gapNanos > FALL_MAX_PAIR_GAP_MS * NS_PER_MS) {
            lastDiff.fill(null)
            steps.fill(0)
            return false
        }
        var falling = false
        for (lane in 0 until lanes) {
            val diff = Array(3) { c -> FloatArray(upper) { b -> (sample.core(lane, b, c) - prev.core(lane, b, c)).toFloat() } }
            val changed = diff.any { channel -> channel.any { abs(it) > noteDelta } }
            val before = lastDiff[lane]
            lastDiff[lane] = if (changed) diff else null
            steps[lane] = if (changed && before != null && shiftsDown(before, diff)) steps[lane] + 1 else 0
            if (steps[lane] >= stepsNeeded) falling = true
        }
        return falling
    }

    private fun shiftsDown(before: Array<FloatArray>, after: Array<FloatArray>): Boolean {
        val maxShift = minOf(FALL_DETECT_MAX_SHIFT_BLOCKS, upper - 2)
        val corr = DoubleArray(maxShift + 1) { correlation(before, after, it) }
        var peak = 0
        for (s in 1..maxShift) if (corr[s] > corr[peak]) peak = s
        return peak > 0 && corr[peak] >= FALL_MIN_PEAK_CORRELATION && corr[peak] - corr[0] >= FALL_MIN_PEAK_MARGIN
    }

    /**
     * Tương quan chuẩn hóa giữa [before] dời xuống [s] khối và [after], gộp cả 3 kênh, trên phần chồng nhau. Không trừ
     * trung bình: phần nền đứng yên đã cho hiệu 0. Trừ trung bình thì hai vùng không chồng nhau (lửa bật rồi tắt) lại
     * cho tương quan dương giả ở độ dời lớn. Cả cột sáng lên đều cho tương quan bằng nhau ở mọi độ dời, nên đỉnh nằm ở
     * độ dời 0 và không được tính.
     */
    private fun correlation(before: Array<FloatArray>, after: Array<FloatArray>, s: Int): Double {
        if (upper - s < 2) return 0.0
        var cross = 0.0
        var beforeEnergy = 0.0
        var afterEnergy = 0.0
        for (c in 0 until 3) {
            for (b in s until upper) {
                val x = before[c][b - s].toDouble()
                val y = after[c][b].toDouble()
                cross += x * y
                beforeEnergy += x * x
                afterEnergy += y * y
            }
        }
        val norm = sqrt(beforeEnergy * afterEnergy)
        return if (norm < 1e-9) 0.0 else cross / norm
    }

    private companion object {
        const val NS_PER_MS = 1_000_000.0
    }
}
