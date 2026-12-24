package io.github.ireinamaid150700.skiptale.core.touchtest

/** Mã tiêu chí. Giao diện tự dịch mã sang chữ. */
enum class CriterionCode {
    /** Bài 1: số lần nhấn thiếu DOWN hoặc thiếu UP (phải bằng 0). */
    TAPS_ALL_RECEIVED,

    /** Bài 1, độ trễ lúc nhấn: p95 − p50. */
    TAPS_PRESS_P95_MINUS_P50,

    /** Bài 1, độ trễ lúc nhấn: p99 − p50. */
    TAPS_PRESS_P99_MINUS_P50,

    /** Bài 1, độ trễ lúc nhấn: p95. */
    TAPS_PRESS_P95,

    /** Bài 1, độ trễ lúc nhả: p95 − p50. */
    TAPS_RELEASE_P95_MINUS_P50,

    /** Bài 1, độ trễ lúc nhả: p99 − p50. */
    TAPS_RELEASE_P99_MINUS_P50,

    /** Bài 1, độ trễ lúc nhả: p95. */
    TAPS_RELEASE_P95,

    /** Bài 1, tham khảo: độ trễ lớn nhất (nhấn và nhả gộp). */
    TAPS_MAX_LATENCY,

    /** Bài 1, tham khảo: số lần chậm hơn p50 quá [SLOW_OVER_P50_MS] (tính riêng nhấn và nhả rồi cộng). */
    TAPS_SLOW_COUNT,

    /** Bài 2: số cử chỉ bị hủy hoặc bị từ chối (phải bằng 0). */
    RANDOM_NO_CANCELLED_GESTURES,

    /** Bài 2: số sự kiện CANCEL màn thử nhận được (phải bằng 0). */
    RANDOM_NO_CANCEL_EVENTS,

    /** Bài 2: số chỗ thứ tự nhấn/nhả lệch kịch bản (phải bằng 0). */
    RANDOM_ORDER_MATCHES,

    /**
     * Bài 2, tham khảo: số cử chỉ bị hủy mỗi phút (kết quả `onCancelled` của cử chỉ Trợ năng), trung bình.
     * Từng phút nằm ở [TouchTestReport.cancelsByMinute].
     */
    RANDOM_CANCELS_PER_MINUTE,

    /**
     * Bài 2, tham khảo: số sự kiện hủy (`ACTION_CANCEL`) màn thử nhận được mỗi phút, trung bình; mỗi sự kiện tính một
     * lần dù có nhiều con trỏ. Từng phút nằm ở [TouchTestReport.cancelEventsByMinute].
     */
    RANDOM_CANCEL_EVENTS_PER_MINUTE,

    /** Bài 2, tham khảo: số cử chỉ ngắt lượt mỗi phút, trung bình. Từng phút nằm ở [TouchTestReport.runBreaksByMinute].
     * Cử chỉ ngắt lượt bị REJECTED (chưa hề gửi) không tính. */
    RANDOM_RUN_BREAKS_PER_MINUTE,

    /** Bài 2, tham khảo: độ lệch thời gian giữ so với kịch bản, p50. */
    RANDOM_HOLD_DEVIATION_P50,

    /** Bài 2, tham khảo: độ lệch thời gian giữ so với kịch bản, p95. */
    RANDOM_HOLD_DEVIATION_P95,

    /** Bài 2, tham khảo: độ lệch thời gian giữ so với kịch bản, lớn nhất. */
    RANDOM_HOLD_DEVIATION_MAX,

    /** Chung: số sự kiện Trợ năng lệch quá [MAX_LANE_OFFSET_PX] so với điểm của làn. */
    ANOMALY_OFF_LANE,

    /** Chung: số sự kiện có nhiều con trỏ hơn số làn đang giữ theo lệnh. */
    ANOMALY_EXTRA_POINTERS,

    /** Chung: số lần làn nhận DOWN khi không có lệnh nhấn nào chưa ghép. */
    ANOMALY_UNEXPECTED_DOWN,

    /** Chung, tham khảo: số lần nhấn mới lớn nhất trong một lượt chạm (`newPressesInRun`), mọi cử chỉ của mọi bài. */
    RUN_MAX_NEW_PRESSES,

    /**
     * Chung, tham khảo: số sự kiện hủy của hệ thống (cờ `FLAG_CANCELED`, như [TouchTestReport.systemCanceledEvents]) mà
     * trong [UNAVOIDABLE_LOOKBACK_MS] ngay trước đó không có dòng UNAVOIDABLE nào cùng bài. Lớn hơn 0 nghĩa là hệ thống vẫn
     * hủy ở chỗ bộ điều khiển tưởng là né được, tức mô hình luật 300 ms có thể sai. `null` khi chưa bài nào chạy.
     */
    SYSTEM_CANCELS_WITHOUT_UNAVOIDABLE,

    /** Bài 2, tham khảo: số lần nhấn bị bỏ vì chạm trần khi giữ từ 2 nốt giữ (số làn bị bỏ, cộng mọi lần). */
    RANDOM_DROPPED,

    /**
     * Bài 3: số sự kiện hủy không giải thích được (phải bằng 0): không có dòng UNAVOIDABLE của Bài 3 trong
     * [UNAVOIDABLE_LOOKBACK_MS] ngay trước, tức hệ thống hủy ở chỗ bộ điều khiển tưởng là né được.
     */
    GAME_UNEXPLAINED_CANCELS,

    /**
     * Bài 3: số cử chỉ bị hủy (`onCancelled`) không giải thích được (phải bằng 0). Một cử chỉ bị hủy giải thích được khi
     * trong [UNAVOIDABLE_LOOKBACK_MS] trước lúc nhận `onCancelled` có dòng UNAVOIDABLE của Bài 3, hoặc có sự kiện hủy
     * của Bài 3 đã giải thích được (xem [GAME_UNEXPLAINED_CANCELS]). Cử chỉ bị hủy ở chỗ khác là dấu hiệu lỗi của bộ điều
     * khiển, ví dụ cử chỉ nối tiếp không khớp các nét đang giữ.
     */
    GAME_UNEXPLAINED_CANCELLED_GESTURES,

    /** Bài 3: số cử chỉ bị từ chối (phải bằng 0). */
    GAME_REJECTED_GESTURES,

    /**
     * Bài 3: `pointerId` lớn nhất trong các cú chạm do app gửi, không tính chạm tay người (phải không quá
     * [MAX_POINTER_ID]).
     */
    GAME_MAX_APP_POINTER_ID,

    /** Bài 3, tham khảo: số cử chỉ bị hủy (không tính cử chỉ bị từ chối), kể cả cử chỉ giải thích được. */
    GAME_CANCELLED_GESTURES,

    /** Bài 3, tham khảo: tổng số sự kiện CANCEL màn thử nhận được, mỗi sự kiện tính một lần. */
    GAME_CANCEL_EVENTS,

    /** Bài 3: số chỗ thứ tự nhấn/nhả lệch kịch bản (phải bằng 0). Lần nhấn bị bỏ có ghi nhận không tính là lệch. */
    GAME_ORDER_MATCHES,

    /** Bài 3, tham khảo: số lần nhả sớm nốt ngắn (số làn nhả sớm, cộng mọi lần). */
    GAME_EARLY_RELEASES,

    /** Bài 3, tham khảo: số ca không né được luật ba ngón (bộ điều khiển vẫn nhấn). */
    GAME_UNAVOIDABLE,

    /** Bài 3, tham khảo: số lần nhấn bị bỏ vì chạm trần (số làn bị bỏ, cộng mọi lần). */
    GAME_DROPPED,

    /** Bài 3, tham khảo: số lần bộ điều khiển đợi nốt ngắn giữ đủ thời gian tối thiểu rồi mới gửi. */
    GAME_DELAYED,

    /** Bài 3, tham khảo: thời gian đợi lớn nhất của một lần đợi, ms. */
    GAME_MAX_DELAY_MS,

    /** Bài 3, tham khảo: số ms còn thiếu lớn nhất tới thời gian giữ tối thiểu trong các ca không né được. */
    GAME_MAX_SHORT_OF_MIN_MS,

    /** Bài 3, tham khảo: số cử chỉ ngắt lượt (không tính cử chỉ ngắt bị REJECTED). */
    GAME_RUN_BREAKS,

    /** Bài 3, tham khảo: số sự kiện hủy màn thử nhận được mỗi phút, trung bình; mỗi sự kiện tính một lần. */
    GAME_CANCEL_EVENTS_PER_MINUTE,

    /**
     * Bài 3, tham khảo: tổng số lần nhấn bị mất trong các bóng hủy của Bài 3 (xem [CancelShadow]); từng bóng nằm ở
     * [TouchTestReport.cancelShadows].
     */
    GAME_PRESSES_LOST_IN_SHADOW,

    /** Một bài đã lên kế hoạch mà chưa chạy, khi lần chạy không bị gián đoạn; `part` là bài đó. */
    PART_NOT_RUN,
}

/**
 * Tóm tắt luật né của Bài 3.
 *
 * @property status kết quả của Bài 3 ([TouchTestReport.partStatus]).
 * @property cancelEvents tổng số sự kiện hủy của Bài 3.
 * @property unexplainedCancels số sự kiện hủy đó không giải thích được (xem [CriterionCode.GAME_UNEXPLAINED_CANCELS]).
 * @property unavoidableCancels tỉ lệ hủy sau lần không né được theo số ngón; luôn đủ hai nhóm theo thứ tự
 *   [FingerGroup.THREE], [FingerGroup.FOUR_PLUS] khi Bài 3 đã chạy, rỗng khi chưa chạy.
 */
data class DodgeSummary(
    val status: PartStatus,
    val cancelEvents: Int,
    val unexplainedCancels: Int,
    val unavoidableCancels: List<UnavoidableCancels>,
)

/**
 * Một bóng hủy của bài 2 hoặc bài 3: từ lần hủy [cancelNanos] tới [endNanos], lúc kịch bản không còn ngón nào giữ. Các
 * lần nhấn và nhả của kịch bản trong bóng không đem ra so (xem [TouchTestScorer]); từ lần nhấn đầu tiên sau đó so lại đầy
 * đủ. Các lần hủy rơi vào bóng của nhau gộp thành một bóng.
 *
 * @property cancelNanos lần hủy đầu tiên của bóng: giờ sự kiện hủy, hoặc lúc có kết quả của cử chỉ bị hủy hay bị từ chối
 *   (giờ gửi nếu không có).
 * @property cancels số lần hủy (sự kiện hủy và cử chỉ bị hủy hay bị từ chối) đã gộp vào bóng.
 * @property lostPresses số lần nhấn của kịch bản trong bóng mà màn thử không nhận được, chỉ để tham khảo.
 */
data class CancelShadow(
    val part: TouchTestPart,
    val cancelNanos: Long,
    val endNanos: Long,
    val cancels: Int,
    val lostPresses: Int,
)

/** Nhóm số ngón của một lần không né được. */
enum class FingerGroup {
    /** Đúng 3 ngón trong cửa sổ. */
    THREE,

    /** Từ 4 ngón trở lên. */
    FOUR_PLUS,
}

/**
 * Số lần không né được của Bài 3 ở nhóm [fingers] ([cases]) và số lần trong đó bị hủy ngay sau đó ([cancelled]): có sự
 * kiện hủy của Bài 3 trong [UNAVOIDABLE_LOOKBACK_MS] kể từ dòng UNAVOIDABLE.
 */
data class UnavoidableCancels(val fingers: FingerGroup, val cases: Int, val cancelled: Int)

/** Trạng thái một tiêu chí. */
enum class CriterionStatus {
    /** Đạt. */
    PASSED,

    /** Trượt. */
    FAILED,

    /** Chỉ để tham khảo, không tính vào Đạt. */
    INFO,

    /** Bài chứa tiêu chí này chưa chạy. */
    NOT_RUN,
}

/** Đơn vị của giá trị đo và ngưỡng. */
enum class CriterionUnit { MS, COUNT, PER_MINUTE }

/**
 * Một dòng của danh sách tiêu chí.
 *
 * @property part bài của tiêu chí; `null` = chung cho mọi bài.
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

/** Kết quả của một bài. */
enum class PartStatus { NOT_RUN, PASSED, FAILED }

/** Số liệu của một tập độ trễ, ms. Phân vị theo nearest-rank. Các giá trị `null` khi [count] = 0. */
data class LatencyStats(
    val count: Int,
    val p50Ms: Double?,
    val p95Ms: Double?,
    val p99Ms: Double?,
    val maxMs: Double?,
)

/**
 * Số liệu bài 1 của một mức giữ.
 *
 * @property holdMs mức giữ, ms.
 * @property expected số lần nhấn kịch bản đòi ở mức này.
 * @property received số lần nhấn nhận đủ cả DOWN lẫn UP.
 * @property press độ trễ lúc nhấn; [release] độ trễ lúc nhả.
 */
data class HoldLevelStats(
    val holdMs: Long,
    val expected: Int,
    val received: Int,
    val press: LatencyStats,
    val release: LatencyStats,
)

/** Số cử chỉ ngắt lượt ở phút thứ [minute] (từ 1) của bài 2. */
data class MinuteBreaks(val minute: Int, val count: Int)

/** Số sự kiện hủy màn thử nhận được ở phút thứ [minute] (từ 1) của bài 2. */
data class MinuteCancelEvents(val minute: Int, val count: Int)

/** Số cử chỉ bị hủy ở phút thứ [minute] (từ 1) của bài 2. */
data class MinuteCancels(val minute: Int, val count: Int)

/**
 * Kết quả chấm một lần chạy.
 *
 * @property invalidReason lý do đầu tiên theo thời gian khi [verdict] là INVALID, ngược lại `null`.
 * @property invalidAtNanos thời điểm của lý do đó.
 * @property criteria danh sách tiêu chí để hiện, kể cả tiêu chí chỉ tham khảo.
 * @property tapLatency độ trễ gộp nhấn và nhả của bài 1 (chỉ tham khảo); `null` khi bài 1 chưa chạy.
 * @property tapPress độ trễ lúc nhấn của bài 1; [tapRelease] lúc nhả.
 * @property tapLevels số liệu riêng từng mức giữ.
 * @property sendToInject đoạn gửi → tiêm; [injectToHandled] đoạn tiêm → nhận.
 * @property cancelsPerMinute số cử chỉ bị hủy mỗi phút của bài 2, trung bình trên thời gian đã chạy; `null` khi bài 2
 *   chưa chạy.
 * @property cancelsByMinute số cử chỉ bị hủy của từng phút bài 2 đã chạy; rỗng khi bài 2 chưa chạy.
 * @property runBreaksPerMinute số cử chỉ ngắt lượt mỗi phút của bài 2, trung bình, không tính cử chỉ ngắt bị REJECTED;
 *   `null` như [cancelsPerMinute].
 * @property runBreaksByMinute số cử chỉ ngắt lượt của từng phút bài 2 đã chạy; cử chỉ bị REJECTED không tính.
 * @property cancelEventsPerMinute số sự kiện hủy màn thử nhận được mỗi phút của bài 2, trung bình; `null` như
 *   [cancelsPerMinute]. Khác [cancelsPerMinute]: đây đếm sự kiện chạm `ACTION_CANCEL`, kể cả khi cử chỉ không báo hủy.
 * @property cancelEventsByMinute số sự kiện hủy màn thử nhận được của từng phút bài 2 đã chạy.
 * @property systemCanceledEvents số sự kiện hủy màn thử nhận được có cờ [FLAG_CANCELED] và thuộc một bài (bài 1, 2 hoặc 3; bỏ sự kiện không thuộc bài nào); mỗi sự kiện tính một
 *   lần dù có nhiều con trỏ. Lớn hơn 0 nghĩa là hệ thống Android đã giành chạm.
 * @property gameHoldDeviation độ lệch tuyệt đối giữa thời gian giữ nhận được và của kịch bản ở Bài 3, chỉ tính nốt giữ
 *   ([io.github.ireinamaid150700.skiptale.core.touch.PressKind.HOLD]); `null` khi Bài 3 chưa chạy.
 * @property dodge tóm tắt luật né của Bài 3; `null` khi Bài 3 không được lên kế hoạch.
 * @property systemCancelsWithoutUnavoidable cùng giá trị với tiêu chí [CriterionCode.SYSTEM_CANCELS_WITHOUT_UNAVOIDABLE];
 *   `null` khi chưa bài nào chạy.
 * @property partStatus kết quả của các bài đã lên kế hoạch ([TouchTestInput.scenarios]); bài không có trong đó không chạy.
 * @property holdDeviation độ lệch tuyệt đối giữa thời gian giữ nhận được và của kịch bản (bài 2).
 * @property cancelShadows các bóng hủy của bài 2 và bài 3, theo bài rồi theo giờ.
 */
data class TouchTestReport(
    val verdict: Verdict,
    val invalidReason: InvalidReason?,
    val invalidAtNanos: Long?,
    val criteria: List<Criterion>,
    val partStatus: Map<TouchTestPart, PartStatus>,
    val tapLatency: LatencyStats?,
    val tapPress: LatencyStats?,
    val tapRelease: LatencyStats?,
    val tapLevels: List<HoldLevelStats>,
    val sendToInject: LatencyStats?,
    val injectToHandled: LatencyStats?,
    val cancelsPerMinute: Double?,
    val cancelsByMinute: List<MinuteCancels>,
    val runBreaksPerMinute: Double?,
    val runBreaksByMinute: List<MinuteBreaks>,
    val holdDeviation: LatencyStats?,
    val cancelEventsPerMinute: Double?,
    val cancelEventsByMinute: List<MinuteCancelEvents>,
    val systemCanceledEvents: Int,
    val gameHoldDeviation: LatencyStats?,
    val dodge: DodgeSummary?,
    val systemCancelsWithoutUnavoidable: Int?,
    val cancelShadows: List<CancelShadow> = emptyList(),
) {
    /** Các tiêu chí trượt. */
    val failedCriteria: List<Criterion> get() = criteria.filter { it.status == CriterionStatus.FAILED }
}
