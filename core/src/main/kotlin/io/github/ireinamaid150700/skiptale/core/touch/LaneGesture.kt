package io.github.ireinamaid150700.skiptale.core.touch

/** Số làn tối đa bộ điều khiển chạm hỗ trợ (千音雅集 có 6 làn). */
const val MAX_LANES = 6

/**
 * Số lần nhấn mới tối đa trong một lượt chạm liên tục, tức khoảng thời gian luôn còn ít nhất một ngón đang giữ.
 *
 * Android cấp cho mỗi nét mới mã ngón nhỏ nhất chưa có trong bảng nét → mã; hết 0..9 thì luôn cấp 10
 * (MotionEventInjector.java android-14.0.0_r1, `getUnusedPointerId`, dòng 506-516). Nét đã nhả vẫn nằm trong bảng.
 * Bảng chỉ được xóa khi không còn ngón nào chạm (dòng 436-438), khi gửi cử chỉ không nối tiếp hoặc khi cử chỉ bị hủy
 * (`cancelAnyPendingInjectedEvents`, dòng 332-347). Hai ngón cùng mang mã 10 thì InputDispatcher bỏ sự kiện
 * ("Motion event has duplicate pointer id"), và trên Android 17 trạng thái chạm bị kẹt tới khi khởi động lại máy.
 * Giữ trần 10 thì không bao giờ dùng tới mã 10.
 */
const val MAX_NEW_PRESSES_PER_RUN = 10

/** Điểm chạm cố định của một làn, tọa độ pixel trên màn hình thật. */
data class LanePoint(val x: Float, val y: Float)

/**
 * Kiểu nốt của một lần nhấn, cho các luật né cử chỉ ColorOS (issue #15):
 * - [SHORT]: nốt ngắn (nốt chạm). Bộ điều khiển được nhả sớm khi nó đã giữ đủ thời gian tối thiểu.
 * - [HOLD]: nốt giữ. Không bao giờ bị nhả sớm; chỉ nốt giữ mới được ngắt lượt chủ động.
 */
enum class PressKind { SHORT, HOLD }

/**
 * Một lần đổi trạng thái của một làn: nhấn ([down] = true) hoặc nhả, ở thời điểm [atMs]
 * (ms, tính từ đầu kịch bản hoặc đầu lô, tùy nơi dùng). [kind] chỉ có nghĩa với lần nhấn; bài 1 và bài 2 để mặc định
 * [PressKind.HOLD], tức không bị nhả sớm.
 */
data class LaneChange(val atMs: Long, val lane: Int, val down: Boolean, val kind: PressKind = PressKind.HOLD)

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

/**
 * Một cử chỉ: các nét gửi cùng một lần `dispatchGesture`. Không rỗng.
 *
 * @property breaksRun cử chỉ ngắt lượt chạm: nhả mọi ngón đang giữ, rồi nhấn lại các làn giữ tiếp cùng các lần nhấn
 *   mới, tất cả ở cùng một mốc. Android tạo mọi sự kiện nhả trước các sự kiện nhấn của cùng mốc, nên khi ngón cuối nhả
 *   thì bảng mã ngón được xóa và các ngón nhấn lại nhận mã mới từ 0; nốt đang giữ bị gián đoạn 0 ms. Trong [changes],
 *   mỗi làn giữ tiếp có một cặp nhả rồi nhấn cùng `offsetMs`.
 */
data class GesturePlan(val strokes: List<StrokePlan>, val breaksRun: Boolean = false) {
    init {
        require(strokes.isNotEmpty()) { "gesture without strokes" }
    }

    /** Làn còn giữ sau cử chỉ này. */
    val heldAfter: Set<Int> get() = strokes.filter { it.willContinue }.mapTo(sortedSetOf()) { it.lane }

    /** Có nét nối tiếp cử chỉ trước, tức Android xử lý nó như phần tiếp theo của cử chỉ đang giữ. */
    val continuing: Boolean get() = strokes.any { it.continuesPrevious }

    /**
     * Các lần nhấn và nhả mà cử chỉ này tạo ra, kèm lúc xảy ra tính từ đầu cử chỉ, theo thứ tự Android tạo sự kiện:
     * theo mốc, cùng mốc thì nhả trước nhấn, rồi theo thứ tự nét.
     */
    fun changes(): List<PlannedChange> = strokes.flatMap { s ->
        buildList {
            if (!s.continuesPrevious) add(PlannedChange(s.lane, down = true, offsetMs = s.startMs))
            if (!s.willContinue) add(PlannedChange(s.lane, down = false, offsetMs = s.startMs + s.durationMs))
        }
    }.sortedWith(compareBy({ it.offsetMs }, { it.down }))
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
     * [newPressesInRun] là số lần nhấn mới của lượt chạm hiện tại tính cả cử chỉ này, tức số mã ngón Android đã cấp
     * kể từ lần xóa bảng gần nhất; luôn ≤ [MAX_NEW_PRESSES_PER_RUN]. Cử chỉ ngắt lượt có `plan.breaksRun` = true.
     */
    data class Sent(
        override val atNanos: Long,
        val id: Long,
        val plan: GesturePlan,
        val heldBefore: Set<Int>,
        val accepted: Boolean,
        val newPressesInRun: Int,
    ) : ControllerEvent

    /** Kết quả của cử chỉ [id]. [REJECTED][GestureOutcome.REJECTED] được báo ngay sau [Sent] khi gửi không được. */
    data class Result(override val atNanos: Long, val id: Long, val outcome: GestureOutcome) : ControllerEvent

    /**
     * Bộ điều khiển coi mọi làn đã nhả và đặt lại trạng thái, vì cử chỉ [causeId] bị hủy hoặc bị từ chối.
     * [lanesLost] là các làn đang giữ lúc đặt lại.
     */
    data class Reset(override val atNanos: Long, val causeId: Long, val lanesLost: Set<Int>) : ControllerEvent
}
