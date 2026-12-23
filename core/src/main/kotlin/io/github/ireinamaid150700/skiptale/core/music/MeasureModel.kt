package io.github.ireinamaid150700.skiptale.core.music

/**
 * Vị trí 6 làn và vạch mà công cụ Đo 千音雅集 tự tìm, tọa độ pixel trên khung chụp (trùng tọa độ màn hình khi khung
 * cùng cỡ màn hình). Điểm chạm của làn `i` là ([xs]`[i]`, [y]), tức tâm chấm trắng trên vạch.
 */
data class LaneLayout(val xs: List<Int>, val y: Int) {
    /** Khoảng cách trung bình giữa hai làn liền nhau, pixel. */
    val spacing: Double get() = if (xs.size < 2) 0.0 else (xs.last() - xs.first()).toDouble() / (xs.size - 1)
}

/**
 * Một nốt của bài, để tính kiểu chạm bài đòi hỏi ([TouchPattern]).
 * Nốt chạm có [endMs] = [startMs]; nốt giữ có [endMs] > [startMs] (lúc nhả).
 */
data class NoteSpan(val lane: Int, val startMs: Long, val endMs: Long) {
    init {
        require(endMs >= startMs) { "note ends at $endMs before it starts at $startMs" }
    }

    val isHold: Boolean get() = endMs > startMs
}

/**
 * Kiểu chạm một bài đòi hỏi, tính từ danh sách nốt (issue #13, User Story 11).
 *
 * @property notes số nốt.
 * @property maxNewPressesInRun số lần nhấn mới lớn nhất trong một lượt chạm (khoảng thời gian luôn còn ít nhất một
 *   ngón giữ), khi nốt chạm được giữ đúng thời gian giữ nốt ngắn.
 * @property threeDownsWithinWindow số lần nhấn mà 3 lần nhấn mới nhất (tính cả lần này, mọi làn) đặt xuống trong
 *   khoảng ngắn hơn ngưỡng (mặc định 300 ms).
 * @property threeHeldWithinWindow như [threeDownsWithinWindow], thêm điều kiện ngay sau lần nhấn có từ 3 ngón giữ.
 * @property threeLaneChords số hợp âm từ 3 làn trở lên (các nốt bắt đầu cách nhau không quá cửa sổ hợp âm).
 * @property holdNotes số nốt giữ.
 * @property holdMinMs độ dài ngắn nhất của nốt giữ; `null` khi không có nốt giữ. Tương tự [holdP50Ms], [holdMaxMs].
 */
data class TouchPattern(
    val notes: Int,
    val maxNewPressesInRun: Int,
    val threeDownsWithinWindow: Int,
    val threeHeldWithinWindow: Int,
    val threeLaneChords: Int,
    val holdNotes: Int,
    val holdMinMs: Long?,
    val holdP50Ms: Long?,
    val holdMaxMs: Long?,
)

/**
 * Nhịp khung của một lần đo (tiêu chí phần chụp của Tech lead: ≥ 55 khung/giây, khoảng cách p99 ≤ 34 ms,
 * xử lý mỗi khung p95 ≤ 2 ms).
 *
 * @property frames số khung đã nhận.
 * @property durationMs từ khung đầu tới khung cuối, theo mốc thời gian của khung.
 */
data class FrameTiming(
    val frames: Int,
    val durationMs: Double,
    val fps: Double,
    val intervalP50Ms: Double,
    val intervalP99Ms: Double,
    val processingP95Ms: Double,
)

/**
 * Một lần chạm thử lúc đếm ngược: chạm làn [lane] giữ [holdMs] ms rồi chờ vành quanh chấm sáng xanh.
 *
 * @property accepted hệ thống nhận cử chỉ (không bị từ chối hay hủy).
 * @property roundTripMs từ lúc gửi cử chỉ tới khung đầu tiên thấy vành sáng; `null` khi không thấy sáng (không đo được).
 * @property abortedBy chạm thử kết thúc giữa lần chạm này (chưa sáng, chưa hết giờ chờ) vì lý do này; `null` khi lần chạm
 *   chạy hết. Lần bị cắt ngang mà không sáng không có nghĩa là game không nhận mức giữ đó.
 */
data class ProbeResult(
    val lane: Int,
    val holdMs: Long,
    val accepted: Boolean,
    val roundTripMs: Double?,
    val abortedBy: ProbeSkipReason? = null,
)

/**
 * Chạm thử kết thúc thế nào; báo một lần cho mỗi lần đo đã thấy làn và đã lên lịch chạm thử.
 *
 * @property reason lý do kết thúc sớm; `null` khi đã gửi hết lịch, hoặc khi lần đo dừng giữa chạm thử ([stoppedBy]).
 * @property sent số lần chạm đã gửi, trên [planned] lần trong lịch.
 * @property stoppedBy lần đo dừng (chủ chạm nút nổi, hết làn...) khi chạm thử chưa kết thúc.
 */
data class ProbingEnd(
    val reason: ProbeSkipReason?,
    val sent: Int,
    val planned: Int,
    val stoppedBy: MeasureStopReason? = null,
) {
    /** Tên ghi vào log: tên của [reason], `STOPPED_<lý do dừng>`, hoặc `ALL_DONE` khi đã gửi hết lịch. */
    val label: String get() = reason?.name ?: stoppedBy?.let { "STOPPED_${it.name}" } ?: "ALL_DONE"
}

/** Vì sao một lần đo dừng. */
enum class MeasureStopReason {
    /** Chủ chạm nút nổi lần nữa. */
    USER,

    /** Không còn thấy 6 làn quá 5 giây, thường là đã sang màn kết quả. */
    LANES_GONE,

    /** Đủ 10 phút. */
    TIME_LIMIT,

    /** Lúc bắt đầu không thấy đủ 6 làn: chưa ở kiểu rơi thẳng đứng hoặc chưa vào màn chơi. Không đo gì. */
    NO_LANES,

    /** Chia sẻ màn hình dừng giữa chừng. */
    CAPTURE_STOPPED,

    /** Trợ năng bị tắt giữa chừng. */
    ACCESSIBILITY_OFF,

    /** Công cụ Đo bị tắt trong lúc đo. */
    TOOL_OFF,

    /** Lỗi không lường trước; chi tiết trong log của app. */
    ERROR,
}

/**
 * Tổng kết của một lần đo, hiện ở mục Chẩn đoán và ghi vào log.
 *
 * @property refreshHz tần số quét đọc ở đầu, giữa và cuối lần đo (phần tử `null` khi không đọc được).
 * @property temperatureC nhiệt độ máy (pin) ở đầu và cuối lần đo, độ C.
 * @property fallSpeedPxPerMs tốc độ rơi ước được, pixel mỗi ms; `null` khi không ước được.
 * @property distinctTiming nhịp khung game khác nhau lúc có nốt trong vùng đọc, trên cùng các khung dùng để ước tốc độ
 *   rơi; `null` khi không tính được.
 * @property touchPattern kiểu chạm của bài; `null` khi chưa có luật nhận nốt đủ tin cậy.
 * @property probingEnd chạm thử kết thúc thế nào; `null` khi chưa thấy làn hoặc không có chạm thử.
 */
data class MeasureSummary(
    val startedAtMillis: Long,
    val stopReason: MeasureStopReason,
    val lanes: LaneLayout?,
    val timing: FrameTiming?,
    val refreshHz: List<Float?>,
    val temperatureC: List<Float?>,
    val fallSpeedPxPerMs: Double?,
    val probes: List<ProbeResult>,
    val touchPattern: TouchPattern?,
    val probingEnd: ProbingEnd? = null,
    val distinctTiming: DistinctFrameTiming? = null,
)
