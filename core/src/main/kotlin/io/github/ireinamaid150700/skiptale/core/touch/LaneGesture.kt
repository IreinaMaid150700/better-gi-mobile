package io.github.ireinamaid150700.skiptale.core.touch

/** Số làn tối đa bộ điều khiển chạm hỗ trợ (千音雅集 có 6 làn). */
const val MAX_LANES = 6

/** Điểm chạm cố định của một làn, tọa độ pixel trên màn hình thật. */
data class LanePoint(val x: Float, val y: Float)

/**
 * Một lần đổi trạng thái của một làn: nhấn ([down] = true) hoặc nhả, ở thời điểm [atMs]
 * (ms, tính từ đầu kịch bản hoặc đầu lô, tùy nơi dùng).
 */
data class LaneChange(val atMs: Long, val lane: Int, val down: Boolean)

/**
 * Một nét trong cử chỉ gửi qua Trợ năng, mô tả không phụ thuộc Android.
 * Phần Android dịch mỗi nét sang `GestureDescription.StrokeDescription`: [continuesPrevious] = true thì gọi
 * `continueStroke` trên nét gần nhất của cùng làn, ngược lại tạo nét mới. Đường đi của nét chỉ có một điểm, [point].
 *
 * @property lane chỉ số làn, `0 ≤ lane < số làn`.
 * @property point điểm chạm của làn; nét nối tiếp luôn trùng điểm với nét trước của cùng làn.
 * @property startMs lúc nét bắt đầu, tính từ đầu cử chỉ.
 * @property durationMs thời lượng nét, lớn hơn 0.
 * @property continuesPrevious nối tiếp nét gần nhất của làn này ở cử chỉ trước (ngón đang giữ).
 * @property willContinue ngón còn giữ sau cử chỉ này; nét sẽ được nối ở cử chỉ sau.
 */
data class StrokePlan(
    val lane: Int,
    val point: LanePoint,
    val startMs: Long,
    val durationMs: Long,
    val continuesPrevious: Boolean,
    val willContinue: Boolean,
)

/**
 * Lúc một làn đổi trạng thái bên trong một cử chỉ, theo cách Android tạo sự kiện chạm:
 * nhấn ở lúc bắt đầu của nét mới, nhả ở lúc kết thúc của nét không tiếp nữa.
 *
 * @property offsetMs ms tính từ đầu cử chỉ. Độ trễ đo được phải trừ đi số này.
 */
data class PlannedChange(val lane: Int, val down: Boolean, val offsetMs: Long)

/** Một cử chỉ: các nét gửi cùng một lần `dispatchGesture`. Không rỗng. */
data class GesturePlan(val strokes: List<StrokePlan>) {
    init {
        require(strokes.isNotEmpty()) { "gesture without strokes" }
    }

    /** Làn còn giữ sau cử chỉ này. */
    val heldAfter: Set<Int> get() = strokes.filter { it.willContinue }.mapTo(sortedSetOf()) { it.lane }

    /** Có nét nối tiếp cử chỉ trước, tức Android xử lý nó như phần tiếp theo của cử chỉ đang giữ. */
    val continuing: Boolean get() = strokes.any { it.continuesPrevious }

    /** Các lần nhấn và nhả mà cử chỉ này tạo ra, kèm lúc xảy ra tính từ đầu cử chỉ. */
    fun changes(): List<PlannedChange> = strokes.flatMap { s ->
        buildList {
            if (!s.continuesPrevious) add(PlannedChange(s.lane, down = true, offsetMs = s.startMs))
            if (!s.willContinue) add(PlannedChange(s.lane, down = false, offsetMs = s.startMs + s.durationMs))
        }
    }
}

/** Kết quả của một cử chỉ đã gửi. */
enum class GestureOutcome {
    /** Hệ thống báo đã tiêm xong mọi sự kiện. */
    COMPLETED,

    /** Hệ thống báo cử chỉ bị hủy (chạm tay, cử chỉ khác chen vào, dịch vụ bị ngắt...). */
    CANCELLED,

    /** `dispatchGesture` trả `false` ngay lúc gửi, hoặc không dựng được cử chỉ. */
    REJECTED,
}

/**
 * Gửi cử chỉ thật. Phần Android cài đặt bằng `dispatchGesture`; test dùng bộ giả.
 * Mọi hàm gọi trên luồng của bộ điều khiển.
 */
fun interface GestureDispatcher {
    /**
     * Gửi [plan] với mã [id]. Trả `false` khi không gửi được (dịch vụ chưa kết nối, hệ thống từ chối ngay);
     * khi đó không có kết quả nào báo về sau. Trả `true` thì kết quả phải được báo đúng một lần qua
     * [MultiLaneTouchController.onGestureResult], trên luồng của bộ điều khiển.
     */
    fun dispatch(id: Long, plan: GesturePlan): Boolean
}

/** Sự kiện của bộ điều khiển chạm, để ghi log. Thời điểm là đồng hồ của bộ điều khiển, ns. */
sealed interface ControllerEvent {
    val atNanos: Long

    /**
     * Đã gọi gửi cử chỉ [id]. [atNanos] lấy ngay trước lúc gọi [GestureDispatcher.dispatch].
     * [accepted] là giá trị [GestureDispatcher.dispatch] trả về.
     */
    data class Sent(
        override val atNanos: Long,
        val id: Long,
        val plan: GesturePlan,
        val heldBefore: Set<Int>,
        val accepted: Boolean,
    ) : ControllerEvent

    /** Kết quả của cử chỉ [id]. [REJECTED][GestureOutcome.REJECTED] được báo ngay sau [Sent] khi gửi không được. */
    data class Result(override val atNanos: Long, val id: Long, val outcome: GestureOutcome) : ControllerEvent

    /**
     * Bộ điều khiển coi mọi làn đã nhả và đặt lại trạng thái, vì cử chỉ [causeId] bị hủy hoặc bị từ chối.
     * [lanesLost] là các làn đang giữ lúc đặt lại.
     */
    data class Reset(override val atNanos: Long, val causeId: Long, val lanesLost: Set<Int>) : ControllerEvent
}
