package io.github.ireinamaid150700.skiptale.core.touchtest

/** Mã tiêu chí. Giao diện tự dịch mã sang chữ. */
enum class CriterionCode {
    // Bài 1
    TAPS_ALL_RECEIVED, TAPS_P95_MINUS_P50, TAPS_P99_MINUS_P50, TAPS_P95,
    TAPS_MAX_LATENCY, TAPS_SLOW_COUNT,

    // Bài 2
    RANDOM_NO_CANCELLED_GESTURES, RANDOM_NO_CANCEL_EVENTS, RANDOM_ORDER_MATCHES,
    RANDOM_CANCELS_PER_MINUTE, RANDOM_HOLD_DEVIATION_P50, RANDOM_HOLD_DEVIATION_P95, RANDOM_HOLD_DEVIATION_MAX,

    // Bất thường trên sự kiện Trợ năng (chung cho hai bài)
    ANOMALY_OFF_LANE, ANOMALY_EXTRA_POINTERS, ANOMALY_UNEXPECTED_DOWN,
}

enum class CriterionStatus {
    PASSED,
    FAILED,

    /** Chỉ để tham khảo, không tính vào Đạt. */
    INFO,

    /** Bài chứa tiêu chí này chưa chạy. */
    NOT_RUN,
}

enum class CriterionUnit { MS, COUNT, PER_MINUTE }

/**
 * Một dòng của danh sách tiêu chí.
 *
 * @property part bài của tiêu chí; `null` = chung cho cả hai bài.
 * @property measured giá trị đo được; `null` khi không đo được (chưa chạy, hoặc không có mẫu).
 * @property threshold ngưỡng: đạt khi [measured] ≤ ngưỡng; `null` với tiêu chí chỉ tham khảo.
 */
data class Criterion(
    val code: CriterionCode,
    val part: TouchTestPart?,
    val status: CriterionStatus,
    val measured: Double?,
    val threshold: Double?,
    val unit: CriterionUnit,
)

enum class PartStatus { NOT_RUN, PASSED, FAILED }

/** Số liệu của một tập độ trễ, ms. Phân vị theo nearest-rank. Các giá trị `null` khi [count] = 0. */
data class LatencyStats(
    val count: Int,
    val p50Ms: Double?,
    val p95Ms: Double?,
    val p99Ms: Double?,
    val maxMs: Double?,
)

/** Số liệu bài 1 của một mức giữ: số lần nhấn kịch bản đòi, số lần nhận được, độ trễ (nhấn và nhả gộp). */
data class HoldLevelStats(val holdMs: Long, val expected: Int, val received: Int, val latency: LatencyStats)

/**
 * Kết quả chấm một lần chạy.
 *
 * @property invalidReason lý do đầu tiên theo thời gian khi [verdict] là INVALID, ngược lại `null`.
 * @property invalidAtNanos thời điểm của lý do đó.
 * @property criteria danh sách tiêu chí để hiện, kể cả tiêu chí chỉ tham khảo.
 * @property tapLatency độ trễ chung bài 1 (gửi → nhận, nhấn và nhả gộp); `null` khi bài 1 chưa chạy.
 * @property tapLevels số liệu riêng từng mức giữ.
 * @property sendToInject đoạn gửi → tiêm; [injectToHandled] đoạn tiêm → nhận.
 * @property cancelsPerMinute số cử chỉ bị hủy mỗi phút ở bài 2; `null` khi bài 2 chưa chạy.
 * @property holdDeviation độ lệch tuyệt đối giữa thời gian giữ nhận được và của kịch bản (bài 2).
 */
data class TouchTestReport(
    val verdict: Verdict,
    val invalidReason: InvalidReason?,
    val invalidAtNanos: Long?,
    val criteria: List<Criterion>,
    val partStatus: Map<TouchTestPart, PartStatus>,
    val tapLatency: LatencyStats?,
    val tapLevels: List<HoldLevelStats>,
    val sendToInject: LatencyStats?,
    val injectToHandled: LatencyStats?,
    val cancelsPerMinute: Double?,
    val holdDeviation: LatencyStats?,
) {
    /** Các tiêu chí trượt. */
    val failedCriteria: List<Criterion> get() = criteria.filter { it.status == CriterionStatus.FAILED }
}
