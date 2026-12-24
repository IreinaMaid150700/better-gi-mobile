package io.github.ireinamaid150700.skiptale.core.touchtest

import io.github.ireinamaid150700.skiptale.core.touch.ControllerEvent
import io.github.ireinamaid150700.skiptale.core.touch.GestureOutcome
import io.github.ireinamaid150700.skiptale.core.touch.GesturePlan
import io.github.ireinamaid150700.skiptale.core.touch.LaneChange
import io.github.ireinamaid150700.skiptale.core.touch.PlannedChange

/**
 * Dữ liệu của màn Thử chạm (issue 8). Mọi thời điểm `...Nanos` dùng chung một đồng hồ đơn điệu cùng gốc với
 * thời điểm của sự kiện chạm Android (thời gian kể từ lúc máy khởi động, không tính lúc ngủ), đơn vị ns.
 */
enum class TouchTestPart {
    /** Bài 1: 1000 lần nhấn đơn, không chồng nhau, giữ 30, 50 hoặc 80 ms. */
    TAPS,

    /** Bài 2: 10 phút kịch bản ngẫu nhiên, 6 làn nhấn chồng nhau. */
    RANDOM,

    /** Bài 3 "kiểu game": 5 phút nốt ngắn và nốt giữ, để thử các luật né của bộ điều khiển chạm. Chạy riêng. */
    GAME,
}

/**
 * Kịch bản của một bài: các lần nhấn và nhả, sắp theo [LaneChange.atMs] tăng dần, tính từ đầu bài.
 * Với mỗi làn, nhấn và nhả xen kẽ, bắt đầu bằng nhấn và kết thúc bằng nhả.
 */
data class Scenario(val part: TouchTestPart, val seed: Long, val changes: List<LaneChange>)

/**
 * Một cử chỉ màn thử đã gửi.
 *
 * @property sentNanos ngay trước lúc gọi `dispatchGesture`.
 * @property heldBefore số làn đang giữ trước cử chỉ.
 * @property heldAfter số làn còn giữ sau cử chỉ.
 * @property changes các lần nhấn, nhả cử chỉ này tạo ra, kèm lúc xảy ra tính từ [sentNanos].
 * @property outcome `null` khi lần chạy kết thúc trước lúc có kết quả.
 * @property runBreak cử chỉ ngắt lượt chạm (xem [GesturePlan.breaksRun]): mỗi làn giữ tiếp có một cặp nhả rồi nhấn
 *   cùng mốc trong [changes]; bộ chấm chấp nhận cặp đó.
 * @property newPressesInRun số lần nhấn mới của lượt chạm hiện tại tính cả cử chỉ này
 *   (xem [ControllerEvent.Sent.newPressesInRun]).
 * @property dueNanos lúc định gửi cử chỉ, cùng đồng hồ với [sentNanos] (xem [ControllerEvent.Sent.dueNanos]);
 *   `sentNanos − dueNanos` là độ trễ hẹn giờ, gồm cả lúc đợi nốt ngắn. `null` với cử chỉ không hẹn giờ (nhả mọi làn lúc dừng).
 */
data class GestureRecord(
    val part: TouchTestPart,
    val id: Long,
    val sentNanos: Long,
    val heldBefore: Int,
    val heldAfter: Int,
    val strokeCount: Int,
    val changes: List<PlannedChange>,
    val outcome: GestureOutcome?,
    val resultNanos: Long?,
    val runBreak: Boolean = false,
    val newPressesInRun: Int = 0,
    val dueNanos: Long? = null,
)

/** Loại sự kiện chạm, đã gộp `POINTER_DOWN` vào [DOWN] và `POINTER_UP` vào [UP]. */
enum class TouchAction { DOWN, UP, MOVE, CANCEL }

/**
 * Một con trỏ trong một sự kiện chạm màn thử nhận được. Với [TouchAction.DOWN] và [TouchAction.UP] chỉ ghi con trỏ
 * đổi trạng thái; với [TouchAction.MOVE] và [TouchAction.CANCEL] ghi mọi con trỏ, mỗi con trỏ một bản ghi.
 *
 * @property eventNanos thời điểm ghi trong chính sự kiện (`MotionEvent.getEventTime`), tức lúc hệ thống tiêm nó.
 * @property handledNanos lúc màn thử xử lý sự kiện.
 * @property pointerCount số con trỏ trong sự kiện (với UP, tính cả con trỏ đang nhả).
 * @property lane làn có điểm gần ([x], [y]) nhất; `null` khi màn thử chưa đặt làn.
 * @property distancePx khoảng cách từ ([x], [y]) tới điểm của [lane].
 * @property deviceId `MotionEvent.getDeviceId`; sự kiện của Trợ năng mang −1.
 * @property toolType `MotionEvent.getToolType` của con trỏ, xem [TOOL_TYPE_FINGER].
 * @property flags `MotionEvent.getFlags`, xem [FLAG_IS_ACCESSIBILITY_EVENT].
 */
data class TouchRecord(
    val part: TouchTestPart?,
    val eventNanos: Long,
    val handledNanos: Long,
    val action: TouchAction,
    val pointerId: Int,
    val pointerCount: Int,
    val x: Float,
    val y: Float,
    val lane: Int?,
    val distancePx: Float,
    val deviceId: Int,
    val toolType: Int,
    val flags: Int,
    val pressure: Float,
)

/** Giá trị Android: `MotionEvent.TOOL_TYPE_UNKNOWN`. */
const val TOOL_TYPE_UNKNOWN = 0

/** Giá trị Android: `MotionEvent.TOOL_TYPE_FINGER`. */
const val TOOL_TYPE_FINGER = 1

/** Mã thiết bị của sự kiện do Trợ năng tiêm. */
const val ACCESSIBILITY_DEVICE_ID = -1

/** Cờ Android (ẩn) `MotionEvent.FLAG_IS_ACCESSIBILITY_EVENT`, có từ Android 12 (API 31). */
const val FLAG_IS_ACCESSIBILITY_EVENT = 0x800

/**
 * Cờ Android `MotionEvent.FLAG_CANCELED`: hệ thống đã giành luồng chạm (cử chỉ ba ngón, Breeno...) và gửi sự kiện hủy.
 * Trong log thật các sự kiện này có `flags` = 0x820 (kèm [FLAG_IS_ACCESSIBILITY_EVENT]).
 */
const val FLAG_CANCELED = 0x20

/** Loại luật né đã đổi một lô của bộ điều khiển (xem các sự kiện tương ứng của `ControllerEvent`). */
enum class RuleKind { EARLY_RELEASE, UNAVOIDABLE, DROPPED, DELAYED, RISKY }

/**
 * Một lần luật né đổi một lô của bộ điều khiển, ghi lúc [atNanos] trong [part].
 *
 * @property lanes EARLY_RELEASE: làn nhả sớm; UNAVOIDABLE và RISKY: làn vẫn nhấn; DROPPED: làn bị bỏ; DELAYED: làn nốt
 *   ngắn đang đợi.
 * @property laneMs EARLY_RELEASE: số ms đã giữ; UNAVOIDABLE, RISKY và DELAYED: số ms còn thiếu tới thời gian tối thiểu.
 * @property holds DROPPED: các nốt giữ đang giữ.
 * @property fingersInWindow UNAVOIDABLE: số ngón đặt xuống trong ngưỡng.
 * @property delayMs DELAYED: số ms đợi.
 * @property oldestAgeMs RISKY: số ms từ lúc ngón cũ nhất trong 3 ngón mới nhất đặt xuống.
 */
data class RuleRecord(
    val part: TouchTestPart,
    val atNanos: Long,
    val kind: RuleKind,
    val lanes: Set<Int>,
    val laneMs: Map<Int, Long> = emptyMap(),
    val holds: Set<Int> = emptySet(),
    val fingersInWindow: Int? = null,
    val delayMs: Long? = null,
    val oldestAgeMs: Long? = null,
)

/** Lý do một lần chạy là Không hợp lệ. */
enum class InvalidReason {
    HAND_TOUCH,
    ACCESSIBILITY_OFF,
    SCREEN_OFF,
    INCOMING_CALL,

    /** Màn thử mất focus mà vẫn ở tiền cảnh: thanh thông báo, hộp thoại hệ thống, cửa sổ nổi của app khác... */
    FOCUS_LOST,
    BACKGROUND,
    RECREATED,
    USER_STOPPED,
}

/** Một việc làm gián đoạn lần chạy, màn thử phát hiện lúc [atNanos]. */
data class Interruption(val reason: InvalidReason, val atNanos: Long)

/** Kết luận chung của một lần chạy. */
enum class Verdict {
    /** Đạt cả hai bài trên màn thử; còn phải kiểm trong game ở giai đoạn 2. */
    PASSED_ON_TEST_SCREEN,

    /** Có tiêu chí trượt. */
    FAILED,

    /** Lần chạy bị gián đoạn; chạy lại. Không có nghĩa là máy không làm được. */
    INVALID,
}
