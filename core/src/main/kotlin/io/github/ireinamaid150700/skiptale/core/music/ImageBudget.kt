package io.github.ireinamaid150700.skiptale.core.music

/**
 * Cách chọn khung lưu cột thô trong mỗi cửa sổ (chốt với Tech lead ngày 2026-12-23):
 * - đợt [burstFrames] khung liền nhau được giữ chỗ trước tiên, từ đầu cửa sổ cho tới khi đợt qua hết;
 * - phần còn lại của cửa sổ dành cho khung thưa, rải đều tới hết cửa sổ: khoảng cách tới khung thưa kế tiếp bằng thời
 *   gian còn lại của cửa sổ chia cho số khung thưa còn vừa ngân sách. Số đó tính theo cỡ trung bình các ảnh cột đã ghi,
 *   nên file lớn thì lấy thưa hơn, thay vì hết chỗ giữa cửa sổ;
 * - hai khung thưa cách nhau ít nhất [sparseMinGapMs], để không lấy dày hơn định dạng đã chốt (1 trong 8 khung ở 60 khung
 *   mỗi giây) khi file nhỏ.
 *
 * @property windowsMs độ dài từng cửa sổ, ms.
 */
data class ColumnPlan(
    val windowsMs: List<Long>,
    val burstFrames: Int,
    val sparseMinGapMs: Long,
) {
    init {
        require(windowsMs.isNotEmpty()) { "no column window" }
        require(burstFrames >= 0 && sparseMinGapMs >= 0) { "negative plan value" }
    }
}

/**
 * Ngân sách dung lượng ảnh của một lần đo, để gói Xuất log nhỏ mà vẫn giữ đủ các phần kế hoạch cần:
 * - khung đầy đủ có ngân sách riêng [fullLimitBytes], nên cột thô không làm mất khung đầy đủ định kỳ của nửa sau bài;
 * - cột thô có [columnsLimitBytes], chia đều cho các cửa sổ của [plan], nên cửa sổ đầu không lấy phần của cửa sổ sau;
 * - trong một cửa sổ, khung nào được lưu theo [ColumnPlan].
 *
 * Trước khi giao một ảnh cho luồng ghi, gọi [reserveFull] hoặc [offerColumns]. Được nhận thì chỗ được giữ bằng dung
 * lượng ước lượng: trung bình các ảnh cùng loại đã ghi xong, hoặc `firstGuess` khi chưa có ảnh nào. Ghi xong thì gọi
 * [settle] đúng một lần với dung lượng thật (0 khi không ghi được). Chỗ của ảnh đang chờ ghi đã được tính, nên ngân
 * sách không bị vượt dù hàng chờ dài. An toàn khi gọi từ nhiều luồng.
 */
class ImageBudget(
    val fullLimitBytes: Long,
    val columnsLimitBytes: Long,
    val plan: ColumnPlan,
) {
    init {
        require(fullLimitBytes >= 0 && columnsLimitBytes >= 0) { "negative limit" }
    }

    private val windows = plan.windowsMs.size

    /** Chỗ đã giữ cho một ảnh. [sampled] = dung lượng thật được tính vào ước lượng. */
    class Reservation internal constructor(
        internal val bucket: Int,
        internal val estimate: Long,
        internal val sampled: Boolean,
        internal val burst: Boolean,
    )

    /** Kết quả của [offerColumns]. */
    sealed interface ColumnOffer {
        /** Lưu khung này, với chỗ đã giữ. */
        class Take(val reservation: Reservation) : ColumnOffer

        /** Khung thưa chưa tới lượt: không lưu, không phải vì thiếu ngân sách. */
        data object NotDue : ColumnOffer

        /** Cửa sổ đã hết chỗ cho khung này. */
        data object OverBudget : ColumnOffer
    }

    /** Phần đã dùng của từng ngăn, kể cả chỗ đang giữ: ngăn 0 là khung đầy đủ, ngăn `1 + i` là cửa sổ cột `i`. */
    private val used = LongArray(windows + 1)

    /** Tổng dung lượng các ảnh đã ghi xong, theo ngăn. */
    private val written = LongArray(windows + 1)

    /** Dung lượng và số ảnh dùng cho ước lượng, theo loại: 0 là khung đầy đủ, 1 là cột thô. */
    private val sampleBytes = LongArray(2)
    private val sampleCount = IntArray(2)

    /** Số khung của đợt đã được đưa tới (lưu hay không), theo cửa sổ. */
    private val burstOffered = IntArray(windows)

    /** Thời điểm (tính từ đầu cửa sổ) của khung thưa gần nhất được lưu, theo cửa sổ; `null` khi chưa có. */
    private val lastSparseMs = arrayOfNulls<Long>(windows)

    /** Số ảnh cột đã ghi xong, theo cửa sổ. */
    private val savedBurst = IntArray(windows)
    private val savedSparse = IntArray(windows)

    /**
     * Giữ chỗ cho một khung đầy đủ. [always] = luôn nhận kể cả khi hết ngân sách (khung lúc tìm làn); chỗ đó vẫn tính
     * vào ngân sách nhưng không tính vào ước lượng, vì là PNG còn khung định kỳ là JPEG. Trả `null` khi hết ngân sách.
     */
    @Synchronized
    fun reserveFull(firstGuess: Long, always: Boolean = false): Reservation? {
        val estimate = estimate(kind = 0, firstGuess)
        if (!always && used[0] + estimate > fullLimitBytes) return null
        return hold(bucket = 0, estimate, sampled = !always, burst = false)
    }

    /**
     * Một khung của cửa sổ [window], ở [offsetMs] tính từ đầu cửa sổ; [burst] = khung thuộc đợt. Trả [ColumnOffer.Take]
     * khi lưu khung này theo [ColumnPlan]: khung của đợt luôn được lưu khi cửa sổ còn chỗ; khung thưa được lưu khi tới
     * lượt và còn chỗ sau phần giữ cho các khung còn lại của đợt.
     */
    @Synchronized
    fun offerColumns(window: Int, offsetMs: Long, burst: Boolean, firstGuess: Long): ColumnOffer {
        require(window in 0 until windows) { "window $window not in 0 until $windows" }
        val bucket = 1 + window
        val share = columnsLimitBytes / windows
        val estimate = estimate(kind = 1, firstGuess).coerceAtLeast(1)
        if (burst) {
            burstOffered[window]++
            if (used[bucket] + estimate > share) return ColumnOffer.OverBudget
            return ColumnOffer.Take(hold(bucket, estimate, sampled = true, burst = true))
        }
        val heldForBurst = (plan.burstFrames - burstOffered[window]).coerceAtLeast(0) * estimate
        val slots = (share - used[bucket] - heldForBurst) / estimate
        if (slots < 1) return ColumnOffer.OverBudget
        val last = lastSparseMs[window]
        if (last != null) {
            val left = (plan.windowsMs[window] - offsetMs).coerceAtLeast(0)
            if (offsetMs - last < maxOf(plan.sparseMinGapMs, left / slots)) return ColumnOffer.NotDue
        }
        lastSparseMs[window] = offsetMs
        return ColumnOffer.Take(hold(bucket, estimate, sampled = true, burst = false))
    }

    /** Ảnh của [reservation] đã ghi xong với [actualBytes] (0 khi không ghi được): thay chỗ ước lượng bằng số thật. */
    @Synchronized
    fun settle(reservation: Reservation, actualBytes: Long) {
        val bucket = reservation.bucket
        used[bucket] += actualBytes - reservation.estimate
        written[bucket] += actualBytes
        if (actualBytes <= 0) return
        if (reservation.sampled) {
            val kind = kind(bucket)
            sampleBytes[kind] += actualBytes
            sampleCount[kind]++
        }
        if (bucket > 0) {
            if (reservation.burst) savedBurst[bucket - 1]++ else savedSparse[bucket - 1]++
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

    /** Số khung của đợt đã ghi xong, theo cửa sổ. */
    @Synchronized
    fun burstSavedByWindow(): List<Int> = savedBurst.toList()

    /** Số khung thưa đã ghi xong, theo cửa sổ. */
    @Synchronized
    fun sparseSavedByWindow(): List<Int> = savedSparse.toList()

    /** Cửa sổ nào cũng đã ghi xong ít nhất [SPARSE_MIN_PER_WINDOW] khung thưa (cửa sổ chưa chạy tới thì chưa đủ). */
    @Synchronized
    fun sparseMinMet(): Boolean = savedSparse.all { it >= SPARSE_MIN_PER_WINDOW }

    private fun estimate(kind: Int, firstGuess: Long): Long =
        if (sampleCount[kind] > 0) sampleBytes[kind] / sampleCount[kind] else firstGuess

    private fun hold(bucket: Int, estimate: Long, sampled: Boolean, burst: Boolean): Reservation {
        used[bucket] += estimate
        return Reservation(bucket, estimate, sampled, burst)
    }

    private fun kind(bucket: Int) = if (bucket == 0) 0 else 1

    companion object {
        /** Khung đầy đủ: khung lúc tìm làn và khung JPEG mỗi 10 giây (bài 4 phút khoảng 25 khung). */
        const val FULL_LIMIT_BYTES = 25L * 1024 * 1024

        /** Cột thô của mọi cửa sổ, chia đều cho từng cửa sổ. */
        const val COLUMNS_LIMIT_BYTES = 75L * 1024 * 1024

        /** Số khung thưa tối thiểu mỗi cửa sổ Tech lead cần (2026-12-23). */
        const val SPARSE_MIN_PER_WINDOW = 30
    }
}
