package io.github.ireinamaid150700.skiptale.core.music

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Hình học các vùng đọc quanh mỗi làn, theo khung cao [frameHeight] (số đo gốc theo khung cao 1080, chốt với Tech lead
 * ngày 2026-12-22):
 * - tâm chấm: ô 5x5;
 * - hai vòng quanh tâm, bán kính 35 px và 60 px, mỗi vòng 16 điểm (ánh xanh khi chạm và vòng đỏ khi trượt nằm khoảng
 *   45–90 px quanh tâm);
 * - cột của làn: rộng 120 px, từ 400 px trên vạch tới 64 px dưới vạch, chia thành [PROFILE_BLOCKS] khối theo chiều dọc.
 *   Dải giữa rộng 40 px là lõi bông hoa.
 */
class LaneGeometry(val layout: LaneLayout, val frameWidth: Int, val frameHeight: Int) {
    private val scale = frameHeight / 1080.0

    val dotHalf: Int = max(1, (2 * scale).roundToInt())
    val ringInner: Int = max(2, (35 * scale).roundToInt())
    val ringOuter: Int = max(3, (60 * scale).roundToInt())
    val columnWidth: Int = max(4, (120 * scale).roundToInt()).let { it - it % 2 }
    val coreWidth: Int = max(2, (40 * scale).roundToInt()).let { it - it % 2 }
    val columnTop: Int = (layout.y - (400 * scale).roundToInt()).coerceAtLeast(0)
    val columnBottom: Int = (layout.y + (64 * scale).roundToInt()).coerceAtMost(frameHeight)
    val columnHeight: Int get() = columnBottom - columnTop

    /** Mép trái cột của làn [lane], đã kẹp trong khung. */
    fun columnLeft(lane: Int): Int = (layout.xs[lane] - columnWidth / 2).coerceIn(0, frameWidth - columnWidth)

    /** Dòng đầu (tính từ [columnTop]) của khối [block]; khối cuối kết thúc ở [columnHeight]. */
    fun blockStart(block: Int): Int = block * columnHeight / PROFILE_BLOCKS

    companion object {
        const val PROFILE_BLOCKS = 58
        const val RING_POINTS = 16

        /**
         * Số khối đầu cột nằm trong vùng đọc của luật nhận nốt (#16): từ đỉnh cột (400 px trên vạch) tới 119 px trên vạch,
         * tức y 509–790 ở khung 1080. Khối thứ 35 kết thúc ở 280 px trong cột 464 px, còn trên mép 281 px; khối kế tiếp đã
         * chạm vùng ánh sáng quanh chấm (bắt đầu khoảng y 797).
         */
        const val READ_ZONE_BLOCKS = 35
    }
}

/**
 * Số đọc của một khung tại các làn, mỗi giá trị là một kênh màu 0..255.
 *
 * - [dot], [ringInner], [ringOuter]: `lane * 3 + kênh` (kênh 0 = R, 1 = G, 2 = B).
 * - [profile]: hồ sơ cột, `((lane * PROFILE_BLOCKS + khối) * 2 + bề rộng) * 3 + kênh`, bề rộng 0 = cả cột 120 px,
 *   1 = dải giữa 40 px. Khối đánh số từ trên xuống.
 */
class FrameSample(
    val timestampNanos: Long,
    val dot: IntArray,
    val ringInner: IntArray,
    val ringOuter: IntArray,
    val profile: ByteArray,
) {
    fun dotMin(lane: Int): Int = minOf(dot[lane * 3], dot[lane * 3 + 1], dot[lane * 3 + 2])

    /** Độ "xanh" của vòng: B trừ kênh lớn hơn trong R và G. Trắng hay cam cho số âm hoặc gần 0, ánh xanh cho số dương lớn. */
    fun blueness(lane: Int, outer: Boolean): Int {
        val ring = if (outer) ringOuter else ringInner
        return ring[lane * 3 + 2] - maxOf(ring[lane * 3], ring[lane * 3 + 1])
    }

    /** Kênh [channel] (0 = R, 1 = G, 2 = B) của dải giữa ở khối [block] của làn [lane]. */
    fun core(lane: Int, block: Int, channel: Int): Int =
        profile[((lane * LaneGeometry.PROFILE_BLOCKS + block) * 2 + 1) * 3 + channel].toInt() and 0xFF

    /** Độ sáng trung bình (R+G+B)/3 của dải giữa ở mỗi khối của làn [lane], từ trên xuống. */
    fun coreLuma(lane: Int): FloatArray = FloatArray(LaneGeometry.PROFILE_BLOCKS) { block ->
        val base = ((lane * LaneGeometry.PROFILE_BLOCKS + block) * 2 + 1) * 3
        ((profile[base].toInt() and 0xFF) + (profile[base + 1].toInt() and 0xFF) + (profile[base + 2].toInt() and 0xFF)) / 3f
    }
}

/**
 * Đọc [FrameSample] từ khung. Đọc theo từng đoạn hàng bằng bulk get vào một mảng dùng lại, để giữ thời gian xử lý mỗi
 * khung thấp; cột được lấy mẫu cách 2 hàng, cả cột cách 4 điểm, dải giữa cách 2 điểm. Không an toàn khi gọi từ nhiều
 * luồng.
 */
class FrameSampler(private val geometry: LaneGeometry) {
    private val lanes = geometry.layout.xs.size
    private val rowBuf = ByteArray(geometry.columnWidth * 4)
    private val ringOffsets = listOf(geometry.ringInner, geometry.ringOuter).map { radius ->
        List(LaneGeometry.RING_POINTS) { i ->
            val a = 2 * PI * i / LaneGeometry.RING_POINTS
            (radius * cos(a)).roundToInt() to (radius * sin(a)).roundToInt()
        }
    }

    fun sample(frame: RgbaFrame): FrameSample {
        require(frame.width == geometry.frameWidth && frame.height == geometry.frameHeight) { "frame size changed" }
        val dot = IntArray(lanes * 3)
        val inner = IntArray(lanes * 3)
        val outer = IntArray(lanes * 3)
        val y = geometry.layout.y
        for (lane in 0 until lanes) {
            val x = geometry.layout.xs[lane]
            averageBox(frame, x, y, geometry.dotHalf, dot, lane * 3)
            averagePoints(frame, x, y, ringOffsets[0], inner, lane * 3)
            averagePoints(frame, x, y, ringOffsets[1], outer, lane * 3)
        }
        return FrameSample(frame.timestampNanos, dot, inner, outer, profile(frame))
    }

    private fun profile(frame: RgbaFrame): ByteArray {
        val out = ByteArray(lanes * LaneGeometry.PROFILE_BLOCKS * 2 * 3)
        val view = frame.pixels.duplicate()
        val coreStart = (geometry.columnWidth - geometry.coreWidth) / 2
        val coreEnd = coreStart + geometry.coreWidth
        val sums = LongArray(6)
        val counts = IntArray(2)
        for (lane in 0 until lanes) {
            val left = geometry.columnLeft(lane)
            for (block in 0 until LaneGeometry.PROFILE_BLOCKS) {
                sums.fill(0)
                counts.fill(0)
                val rowFrom = geometry.columnTop + geometry.blockStart(block)
                val rowTo = geometry.columnTop + geometry.blockStart(block + 1)
                var row = rowFrom
                while (row < rowTo) {
                    view.position(row * frame.rowStride + left * 4)
                    view.get(rowBuf)
                    var px = 0
                    while (px < geometry.columnWidth) {
                        val i = px * 4
                        val inCore = px in coreStart until coreEnd
                        if (px % 4 == 0) {
                            sums[0] += rowBuf[i].toLong() and 0xFF
                            sums[1] += rowBuf[i + 1].toLong() and 0xFF
                            sums[2] += rowBuf[i + 2].toLong() and 0xFF
                            counts[0]++
                        }
                        if (inCore) {
                            sums[3] += rowBuf[i].toLong() and 0xFF
                            sums[4] += rowBuf[i + 1].toLong() and 0xFF
                            sums[5] += rowBuf[i + 2].toLong() and 0xFF
                            counts[1]++
                        }
                        px += 2
                    }
                    row += 2
                }
                val base = (lane * LaneGeometry.PROFILE_BLOCKS + block) * 2 * 3
                for (w in 0..1) for (c in 0..2) {
                    out[base + w * 3 + c] = (if (counts[w] == 0) 0 else sums[w * 3 + c] / counts[w]).toInt().toByte()
                }
            }
        }
        return out
    }

    private fun averageBox(frame: RgbaFrame, cx: Int, cy: Int, half: Int, out: IntArray, at: Int) {
        var r = 0
        var g = 0
        var b = 0
        var n = 0
        for (y in cy - half..cy + half) for (x in cx - half..cx + half) {
            if (x !in 0 until frame.width || y !in 0 until frame.height) continue
            r += frame.r(x, y)
            g += frame.g(x, y)
            b += frame.b(x, y)
            n++
        }
        if (n == 0) return
        out[at] = r / n
        out[at + 1] = g / n
        out[at + 2] = b / n
    }

    private fun averagePoints(frame: RgbaFrame, cx: Int, cy: Int, offsets: List<Pair<Int, Int>>, out: IntArray, at: Int) {
        var r = 0
        var g = 0
        var b = 0
        var n = 0
        for ((dx, dy) in offsets) {
            val x = cx + dx
            val y = cy + dy
            if (x !in 0 until frame.width || y !in 0 until frame.height) continue
            r += frame.r(x, y)
            g += frame.g(x, y)
            b += frame.b(x, y)
            n++
        }
        if (n == 0) return
        out[at] = r / n
        out[at + 1] = g / n
        out[at + 2] = b / n
    }
}
