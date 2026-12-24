package io.github.ireinamaid150700.skiptale.core.music.play

import io.github.ireinamaid150700.skiptale.core.music.FrameSample
import io.github.ireinamaid150700.skiptale.core.music.FrameTiming
import io.github.ireinamaid150700.skiptale.core.music.frameTiming

/**
 * Số đo tiêu chí phần chụp của một lần chơi (thay đổi kế hoạch ngày 2026-12-23 trên #13, mục 1). Kiểm ở lần chơi đầu
 * của Lần B; trượt tiêu chí nào thì dừng Lần B.
 *
 * @property notes số nốt đã chốt.
 * @property sightingsP05 số lần nhìn mỗi nốt, p05 (tiêu chí chính: ≥ [SIGHTINGS_P05_MIN]). `null` khi chưa có nốt.
 * @property distinctIntervals số khoảng cách giữa hai khung game khác nhau đã tính (chỉ những lúc có nốt trong vùng đọc).
 * @property distinctIntervalP50Ms trung vị của các khoảng đó (gần 16,7 ms là game vẽ 60 khung/giây).
 * @property distinctIntervalP99Ms tiêu chí bắt nghẽn: ≤ [DISTINCT_INTERVAL_P99_MAX_MS].
 * @property distinctIntervalMaxMs khoảng lớn nhất.
 * @property processingP95Ms thời gian nhận nốt cộng đặt lịch mỗi khung chụp, p95 (≤ [PROCESSING_P95_MAX_MS]).
 * @property processingP99Ms như trên, p99 (≤ [PROCESSING_P99_MAX_MS]).
 * @property capture nhịp khung chụp (số khung mỗi giây, khoảng cách p99), chỉ để chẩn đoán.
 */
data class PlayCriteria(
    val notes: Int,
    val sightingsP05: Int?,
    val distinctIntervals: Int,
    val distinctIntervalP50Ms: Double?,
    val distinctIntervalP99Ms: Double?,
    val distinctIntervalMaxMs: Double?,
    val processingP95Ms: Double?,
    val processingP99Ms: Double?,
    val capture: FrameTiming?,
) {
    /** Đạt tiêu chí chính; `null` khi chưa đo được. */
    val sightingsPass: Boolean? get() = sightingsP05?.let { it >= SIGHTINGS_P05_MIN }
    val distinctPass: Boolean? get() = distinctIntervalP99Ms?.let { it <= DISTINCT_INTERVAL_P99_MAX_MS }
    val processingPass: Boolean?
        get() {
            val p95 = processingP95Ms ?: return null
            val p99 = processingP99Ms ?: return null
            return p95 <= PROCESSING_P95_MAX_MS && p99 <= PROCESSING_P99_MAX_MS
        }

    companion object {
        const val SIGHTINGS_P05_MIN = 8
        const val DISTINCT_INTERVAL_P99_MAX_MS = 50.0
        const val PROCESSING_P95_MAX_MS = 5.0
        const val PROCESSING_P99_MAX_MS = 10.0
    }
}

/**
 * Gom số đo cho [PlayCriteria] trong một lần chơi. Gọi [onCapture] cho mọi khung chụp đã xử lý, [onNote] cho mỗi nốt
 * chốt, [onGap] khi ngừng xử lý khung (tạm dừng), để khoảng nghỉ không bị tính là khoảng cách giữa hai khung game.
 * Không an toàn đa luồng.
 */
class PlayStats {
    private var timestamps = LongArray(INITIAL)
    private var processing = LongArray(INITIAL)
    private var captures = 0
    private val sightings = ArrayList<Int>()
    private val distinct = ArrayList<Long>()
    private var lastDistinctAt: Long? = null
    private var lastDistinctHadNotes = false

    /**
     * Một khung chụp lúc [timestampNanos], xử lý (nhận nốt cộng đặt lịch) mất [processingNanos]. [duplicate]: vùng đọc
     * giống hệt khung trước; [notesInZone]: có ít nhất một nốt trong vùng đọc ở khung này.
     */
    fun onCapture(timestampNanos: Long, processingNanos: Long, duplicate: Boolean, notesInZone: Boolean) {
        if (captures == timestamps.size) {
            timestamps = timestamps.copyOf(captures * 2)
            processing = processing.copyOf(captures * 2)
        }
        timestamps[captures] = timestampNanos
        processing[captures] = processingNanos
        captures++
        if (duplicate) return
        val last = lastDistinctAt
        if (last != null && lastDistinctHadNotes) distinct += timestampNanos - last
        lastDistinctAt = timestampNanos
        lastDistinctHadNotes = notesInZone
    }

    fun onNote(note: SeenNote) {
        sightings += note.sightings
    }

    /** Ngừng xử lý khung (tạm dừng): khoảng tới khung kế tiếp không được tính. */
    fun onGap() {
        lastDistinctAt = null
        lastDistinctHadNotes = false
    }

    fun criteria(): PlayCriteria {
        val sortedSightings = sightings.sorted()
        val sortedDistinct = distinct.sorted()
        val sortedProcessing = processing.copyOf(captures).sorted()
        return PlayCriteria(
            notes = sightings.size,
            sightingsP05 = nearestRankInt(sortedSightings, 5),
            distinctIntervals = distinct.size,
            distinctIntervalP50Ms = nearestRankLong(sortedDistinct, 50)?.let { it / NS_PER_MS },
            distinctIntervalP99Ms = nearestRankLong(sortedDistinct, 99)?.let { it / NS_PER_MS },
            distinctIntervalMaxMs = sortedDistinct.lastOrNull()?.let { it / NS_PER_MS },
            processingP95Ms = nearestRankLong(sortedProcessing, 95)?.let { it / NS_PER_MS },
            processingP99Ms = nearestRankLong(sortedProcessing, 99)?.let { it / NS_PER_MS },
            capture = frameTiming(timestamps.copyOf(captures), processing.copyOf(captures)),
        )
    }

    private companion object {
        const val INITIAL = 4096
        const val NS_PER_MS = 1_000_000.0
    }
}

/** Phân vị rank gần nhất (`rank = ceil(p * n / 100)`), như `nearestRank` của phần đo; `null` khi rỗng. */
private fun nearestRankLong(sorted: List<Long>, p: Int): Long? {
    if (sorted.isEmpty()) return null
    val rank = ((p.toLong() * sorted.size + 99) / 100).toInt().coerceIn(1, sorted.size)
    return sorted[rank - 1]
}

private fun nearestRankInt(sorted: List<Int>, p: Int): Int? = nearestRankLong(sorted.map { it.toLong() }, p)?.toInt()

/**
 * Nhận biết lần chơi đã tới hết bài (để danh sách mức chuyển sang mức kế tiếp): đã chốt ít nhất [minNotes] nốt, rồi làn
 * biến mất liên tục từ [goneMs]. Làn là "thấy" khi có ít nhất [VISIBLE_LANES_MIN] chấm làn sáng (cả ba kênh từ
 * [VISIBLE_DOT_MIN]), cùng luật với công cụ Đo.
 *
 * Số chọn từ Lần A (bài Fitness Lesson, 5044 khung): giữa bài làn chỉ mất nhiều nhất 44 ms một lần; hết bài làn mất từ
 * 57,8 s và chủ chạm dừng sau 0,9 s. Ở Lần B chủ đợi màn kết quả hiện đủ số và chụp màn hình rồi mới dừng, nên 1,5 giây
 * là đủ chắc mà không bắt chủ đợi lâu. Đã tới hết bài thì giữ nguyên tới hết lần chơi.
 */
class SongEndTracker(private val minNotes: Int = 20, private val goneMs: Long = 1_500) {
    var complete: Boolean = false
        private set

    /** Mốc khung đầu tiên không còn thấy làn ở lần hết bài; `null` khi chưa hết bài. */
    var lanesGoneAtNanos: Long? = null
        private set

    /** Mốc khung xác nhận hết bài, [goneMs] sau [lanesGoneAtNanos]; `null` khi chưa hết bài. */
    var completedAtNanos: Long? = null
        private set

    private var goneSince: Long? = null

    /** Một khung lúc [nowNanos]: [lanesVisible] theo [visibleLanes], [notes] là số nốt đã chốt tới lúc này. */
    fun onFrame(nowNanos: Long, lanesVisible: Boolean, notes: Int) {
        if (complete) return
        if (lanesVisible || notes < minNotes) {
            goneSince = null
            return
        }
        val since = goneSince ?: nowNanos.also { goneSince = it }
        if (nowNanos - since >= goneMs * 1_000_000L) {
            complete = true
            lanesGoneAtNanos = since
            completedAtNanos = nowNanos
        }
    }

    /** Ngừng xử lý khung (tạm dừng): đếm lại từ đầu khi chơi tiếp. */
    fun onGap() {
        goneSince = null
    }

    companion object {
        const val VISIBLE_DOT_MIN = 180
        const val VISIBLE_LANES_MIN = 4
    }
}

/** Khung [sample] có đủ chấm làn sáng để coi là còn thấy làn (xem [SongEndTracker]). */
fun visibleLanes(sample: FrameSample, lanes: Int): Boolean =
    (0 until lanes).count { sample.dotMin(it) >= SongEndTracker.VISIBLE_DOT_MIN } >= SongEndTracker.VISIBLE_LANES_MIN
