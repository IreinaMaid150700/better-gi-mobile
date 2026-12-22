package io.github.ireinamaid150700.skiptale.core.music

/**
 * Ngân sách dung lượng ảnh của một lần đo, để gói Xuất log nhỏ mà vẫn giữ đủ các phần kế hoạch cần:
 * - khung đầy đủ có ngân sách riêng [fullLimitBytes], nên cột thô không làm mất khung đầy đủ định kỳ của nửa sau bài;
 * - cột thô có [columnsLimitBytes], chia đều cho [windows] cửa sổ, nên cửa sổ đầu không làm mất cửa sổ sau;
 * - trong một cửa sổ, trước khi đợt lấy đủ mọi khung bắt đầu, khung thưa chỉ dùng tới nửa phần của cửa sổ, nửa còn lại
 *   để dành cho đợt đó. Từ lúc đợt bắt đầu, mọi khung của cửa sổ dùng chung cả phần.
 *
 * Trước khi giao một ảnh cho luồng ghi, gọi [reserveFull] hoặc [reserveColumns]. Được nhận thì chỗ được giữ bằng dung
 * lượng ước lượng: trung bình các ảnh cùng loại đã ghi xong, hoặc `firstGuess` khi chưa có ảnh nào. Ghi xong thì gọi
 * [settle] đúng một lần với dung lượng thật (0 khi không ghi được). Chỗ của ảnh đang chờ ghi đã được tính, nên ngân
 * sách không bị vượt dù hàng chờ dài. An toàn khi gọi từ nhiều luồng.
 */
class ImageBudget(
    val fullLimitBytes: Long,
    val columnsLimitBytes: Long,
    val windows: Int,
) {
    init {
        require(windows >= 1) { "windows $windows < 1" }
        require(fullLimitBytes >= 0 && columnsLimitBytes >= 0) { "negative limit" }
    }

    /** Chỗ đã giữ cho một ảnh. [sampled] = dung lượng thật được tính vào ước lượng. */
    class Reservation internal constructor(internal val bucket: Int, internal val estimate: Long, internal val sampled: Boolean)

    /** Phần đã dùng của từng ngăn, kể cả chỗ đang giữ: ngăn 0 là khung đầy đủ, ngăn `1 + i` là cửa sổ cột `i`. */
    private val used = LongArray(windows + 1)
    private val burstStarted = BooleanArray(windows)

    /** Tổng dung lượng các ảnh đã ghi xong, theo ngăn. */
    private val written = LongArray(windows + 1)

    /** Dung lượng và số ảnh dùng cho ước lượng, theo loại: 0 là khung đầy đủ, 1 là cột thô. */
    private val sampleBytes = LongArray(2)
    private val sampleCount = IntArray(2)

    /**
     * Giữ chỗ cho một khung đầy đủ. [always] = luôn nhận kể cả khi hết ngân sách (khung lúc tìm làn); chỗ đó vẫn tính
     * vào ngân sách nhưng không tính vào ước lượng, vì là PNG còn khung định kỳ là JPEG. Trả `null` khi hết ngân sách.
     */
    @Synchronized
    fun reserveFull(firstGuess: Long, always: Boolean = false): Reservation? =
        reserve(bucket = 0, limit = fullLimitBytes, firstGuess = firstGuess, always = always)

    /** Giữ chỗ cho cột thô của một khung thuộc cửa sổ [window]; [burst] = trong đợt lấy đủ mọi khung. */
    @Synchronized
    fun reserveColumns(window: Int, burst: Boolean, firstGuess: Long): Reservation? {
        require(window in 0 until windows) { "window $window not in 0 until $windows" }
        if (burst) burstStarted[window] = true
        val share = columnsLimitBytes / windows
        return reserve(bucket = 1 + window, limit = if (burstStarted[window]) share else share / 2, firstGuess, always = false)
    }

    /** Ảnh của [reservation] đã ghi xong với [actualBytes] (0 khi không ghi được): thay chỗ ước lượng bằng số thật. */
    @Synchronized
    fun settle(reservation: Reservation, actualBytes: Long) {
        used[reservation.bucket] += actualBytes - reservation.estimate
        written[reservation.bucket] += actualBytes
        if (reservation.sampled && actualBytes > 0) {
            val kind = kind(reservation.bucket)
            sampleBytes[kind] += actualBytes
            sampleCount[kind]++
        }
    }

    /** Tổng dung lượng ảnh, kể cả chỗ đang giữ cho ảnh chờ ghi. */
    @Synchronized
    fun usedBytes(): Long = used.sum()

    /** Tổng dung lượng các ảnh đã ghi xong. */
    @Synchronized
    fun writtenBytes(): Long = written.sum()

    /** Dung lượng các ảnh cột đã ghi xong của từng cửa sổ. */
    @Synchronized
    fun columnsWrittenByWindow(): List<Long> = (0 until windows).map { written[1 + it] }

    private fun reserve(bucket: Int, limit: Long, firstGuess: Long, always: Boolean): Reservation? {
        val kind = kind(bucket)
        val estimate = if (sampleCount[kind] > 0) sampleBytes[kind] / sampleCount[kind] else firstGuess
        if (!always && used[bucket] + estimate > limit) return null
        used[bucket] += estimate
        return Reservation(bucket, estimate, sampled = !always)
    }

    private fun kind(bucket: Int) = if (bucket == 0) 0 else 1
}
