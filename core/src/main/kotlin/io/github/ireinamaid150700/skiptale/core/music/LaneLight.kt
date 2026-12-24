package io.github.ireinamaid150700.skiptale.core.music

/** Một khung cho [LaneLight]: mốc và R, G, B của vành trong từng làn (`làn * 3 + kênh`), như [FrameSample.ringInner]. */
class RingFrame(val timestampNanos: Long, val ringInner: IntArray)

/**
 * Cách nhận một làn sáng lên sau khi chạm (Tech lead chốt ngày 2026-12-23 từ log Lần A), dùng chung cho chạm thử của
 * công cụ Đo và cho PR C1:
 * - mức sáng của làn là trung bình R, G, B của vành trong (bán kính 35 trên khung cao 1080) ([level]);
 * - nền của làn là trung vị mức sáng các khung trong [REFERENCE_MS] trước lúc gửi chạm ([reference]);
 * - làn sáng khi mức sáng tăng ít nhất [RISE] so với nền, ở một khung trong (0, [SEARCH_MS]] sau lúc gửi; mốc sáng là
 *   khung đầu tiên như vậy ([firstLitAt]).
 *
 * Trên Lần A, làn được chạm tăng +80 tới +87 và sáng sau 47–61 ms; làn không chạm lệch nhiều nhất 3.
 */
object LaneLight {
    /** Mức tăng tối thiểu so với nền để tính là sáng. */
    const val RISE = 30f

    /** Độ dài cửa sổ lấy nền, ngay trước lúc gửi chạm, ms. */
    const val REFERENCE_MS = 100L

    /** Chỉ tìm khung sáng trong chừng này sau lúc gửi chạm, ms. */
    const val SEARCH_MS = 150L

    private const val NS_PER_MS = 1_000_000L

    /** Mức sáng của làn [lane]: trung bình R, G, B của vành trong. */
    fun level(ringInner: IntArray, lane: Int): Float =
        (ringInner[lane * 3] + ringInner[lane * 3 + 1] + ringInner[lane * 3 + 2]) / 3f

    /**
     * Nền của làn [lane] cho lần chạm gửi lúc [sentAtNanos]: trung vị mức sáng các khung trong [frames] có mốc trong
     * `[sentAt - REFERENCE_MS, sentAt)`. `null` khi không có khung nào trong cửa sổ đó.
     */
    fun reference(frames: List<RingFrame>, lane: Int, sentAtNanos: Long): Float? {
        val from = sentAtNanos - REFERENCE_MS * NS_PER_MS
        val levels = frames.filter { it.timestampNanos in from until sentAtNanos }.map { level(it.ringInner, lane) }.sorted()
        if (levels.isEmpty()) return null
        val mid = levels.size / 2
        return if (levels.size % 2 == 1) levels[mid] else (levels[mid - 1] + levels[mid]) / 2
    }

    /** Khung [frame] làm làn [lane] sáng: nằm trong cửa sổ tìm sau [sentAtNanos] và tăng ít nhất [RISE] so với [reference]. */
    fun isLit(frame: RingFrame, lane: Int, reference: Float, sentAtNanos: Long): Boolean {
        val after = frame.timestampNanos - sentAtNanos
        return after > 0 && after <= SEARCH_MS * NS_PER_MS && level(frame.ringInner, lane) - reference >= RISE
    }

    /** Mốc khung sáng đầu tiên của làn [lane] sau lần chạm gửi lúc [sentAtNanos], hoặc `null` khi không sáng hay không có nền. */
    fun firstLitAt(frames: List<RingFrame>, lane: Int, sentAtNanos: Long): Long? {
        val reference = reference(frames, lane, sentAtNanos) ?: return null
        return frames.firstOrNull { isLit(it, lane, reference, sentAtNanos) }?.timestampNanos
    }
}
