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

/**
 * Tham số của các luật né cử chỉ hệ thống của ColorOS trong [MultiLaneTouchController] (issue #15, thư Tech lead
 * ngày 2026-12-22).
 *
 * @property thirdFingerWindowMs luật 300 ms: không để có ngón thứ 3 đang giữ khi ngón thứ 3 tính từ mới nhất đặt xuống
 *   chưa quá số ms này. Mặc định 350 (300 cộng biên an toàn).
 * @property minShortHoldMs nốt ngắn chỉ được nhả sớm khi đã giữ ít nhất số ms này. Mặc định 30.
 * @property proactiveBreakPresses ngắt lượt chủ động khi lượt đã có từ số lần nhấn mới này trở lên mà chỉ còn một ngón
 *   giữ, và ngón đó là nốt giữ. Mặc định 6.
 * @property riskyWindowMs cửa sổ ghi nhận (Tech lead sau log Bài 3 thật, #16): khi có từ 3 ngón giữ và ngón cũ nhất trong 3
 *   ngón mới nhất đặt xuống từ [thirdFingerWindowMs] tới dưới số ms này, chỉ dùng cách không tốn gì là nhả sớm nốt ngắn đã
 *   giữ đủ [minShortHoldMs]; còn 3 ngón thì vẫn gửi và báo [ControllerEvent.Risky]. Trên log ColorOS 17.0.2: dưới 350 ms
 *   bị hủy 71%, 350–700 ms 6%, trên 700 ms 0/73. Mặc định 800.
 * @property capReleaseHoldWithinMs khi chạm trần mà đang giữ từ 2 nốt giữ, nốt giữ nào theo lịch còn chưa quá số ms này
 *   là nhả ([MultiLaneTouchController] hỏi qua `plannedRelease`) thì nhả sớm luôn trong cử chỉ ngắt lượt, thay vì bỏ lần
 *   nhấn mới ([ControllerEvent.NearEndRelease]). `null` = tắt (mặc định); số lấy từ Lần B.
 */
data class TouchRules(
    val thirdFingerWindowMs: Long = 350,
    val minShortHoldMs: Long = 30,
    val proactiveBreakPresses: Int = 6,
    val riskyWindowMs: Long = 800,
    val capReleaseHoldWithinMs: Long? = null,
) {
    init {
        require(thirdFingerWindowMs >= 0) { "thirdFingerWindowMs $thirdFingerWindowMs < 0" }
        require(riskyWindowMs >= thirdFingerWindowMs) { "riskyWindowMs $riskyWindowMs < thirdFingerWindowMs" }
        require(capReleaseHoldWithinMs == null || capReleaseHoldWithinMs >= 0) { "capReleaseHoldWithinMs $capReleaseHoldWithinMs" }
        require(minShortHoldMs >= 0) { "minShortHoldMs $minShortHoldMs < 0" }
        require(proactiveBreakPresses in 1..MAX_NEW_PRESSES_PER_RUN) { "proactiveBreakPresses $proactiveBreakPresses" }
    }
}

/**
 * Hẹn giờ của [MultiLaneTouchController], chỉ dùng khi phải đợi một nốt ngắn giữ đủ [TouchRules.minShortHoldMs]
 * (tối đa chừng ấy ms). [action] phải chạy trên luồng của bộ điều khiển, và không được chạy sớm hơn `delayNanos` theo
 * đồng hồ của bộ điều khiển; chạy muộn thì được. Màn thử dùng `Handler.postAtTime` với mốc làm tròn lên cộng 1 ms
 * (xem `TouchTestRun.timerDeadlineUptimeMs`).
 */
fun interface ControllerTimer {
    fun schedule(delayNanos: Long, action: () -> Unit)
}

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
     * [dueNanos] là lúc định gửi lô của cử chỉ này theo kịch bản, tức giờ truyền vào [MultiLaneTouchController.apply];
     * `null` khi lô không có giờ định gửi (ví dụ cử chỉ nhả lúc dừng). Lô xếp hàng chờ cử chỉ trước có kết quả, hay phải
     * đợi nốt ngắn ([Delayed]), vẫn giữ giờ định gửi của nó, nên `atNanos − dueNanos` gồm cả lúc chờ hay lúc đợi đó.
     */
    data class Sent(
        override val atNanos: Long,
        val id: Long,
        val plan: GesturePlan,
        val heldBefore: Set<Int>,
        val accepted: Boolean,
        val newPressesInRun: Int,
        val dueNanos: Long? = null,
    ) : ControllerEvent

    /** Kết quả của cử chỉ [id]. [REJECTED][GestureOutcome.REJECTED] được báo ngay sau [Sent] khi gửi không được. */
    data class Result(override val atNanos: Long, val id: Long, val outcome: GestureOutcome) : ControllerEvent

    /**
     * Bộ điều khiển coi mọi làn đã nhả và đặt lại trạng thái, vì cử chỉ [causeId] bị hủy hoặc bị từ chối.
     * [lanesLost] là các làn đang giữ lúc đặt lại.
     */
    data class Reset(override val atNanos: Long, val causeId: Long, val lanesLost: Set<Int>) : ControllerEvent

    // Các sự kiện dưới đây báo một luật né (xem [TouchRules]) đã đổi lô đang xử lý. Mỗi sự kiện đến ngay trước [Sent]
    // của cử chỉ mà nó đổi, trừ [Delayed] (đến lúc bắt đầu đợi) và [Dropped] khi lô không còn gì để gửi.

    /** Cử chỉ kế tiếp nhả sớm các nốt ngắn trong [heldMs] (làn → số ms đã giữ). Lần nhả theo lịch sau đó bị bỏ qua. */
    data class EarlyRelease(override val atNanos: Long, val heldMs: Map<Int, Long>) : ControllerEvent

    /**
     * Không né được luật 300 ms: cử chỉ kế tiếp vẫn nhấn [pressed], khi đó có [fingersInWindow] ngón (tính cả các lần
     * nhấn này) đặt xuống chưa quá [TouchRules.thirdFingerWindowMs]. [shortOfMinMs]: các nốt ngắn đang giữ mà chưa đủ
     * [TouchRules.minShortHoldMs] nên không nhả sớm được, kèm số ms còn thiếu.
     */
    data class Unavoidable(
        override val atNanos: Long,
        val pressed: Set<Int>,
        val fingersInWindow: Int,
        val shortOfMinMs: Map<Int, Long>,
    ) : ControllerEvent

    /**
     * Cửa sổ ghi nhận ([TouchRules.riskyWindowMs]): cử chỉ kế tiếp nhấn [pressed] mà sau đó vẫn có 3 ngón giữ, ngón cũ nhất
     * trong 3 ngón mới nhất đặt xuống [oldestAgeMs] trước (từ [TouchRules.thirdFingerWindowMs] tới dưới
     * [TouchRules.riskyWindowMs]). Không đợi và không bỏ lần nhấn nào. [shortOfMinMs] như ở [Unavoidable].
     */
    data class Risky(
        override val atNanos: Long,
        val pressed: Set<Int>,
        val oldestAgeMs: Long,
        val shortOfMinMs: Map<Int, Long>,
    ) : ControllerEvent

    /**
     * Chạm trần khi đang giữ từ 2 nốt giữ, nhưng các nốt giữ trong [msLeft] (làn → số ms còn tới lúc nhả theo lịch) sắp
     * hết ([TouchRules.capReleaseHoldWithinMs]): cử chỉ kế tiếp nhả sớm chúng và ngắt lượt cho phần còn lại, thay vì bỏ lần
     * nhấn mới. Lần nhả theo lịch sau đó của các làn này bị bỏ qua.
     */
    data class NearEndRelease(override val atNanos: Long, val msLeft: Map<Int, Long>) : ControllerEvent

    /**
     * Lần ngắt thử theo yêu cầu ([MultiLaneTouchController.breakRun]) cho làn [lane] không gửi được, vì lúc tới lượt các
     * làn đang giữ là [held], không phải chỉ một mình [lane].
     */
    data class BreakSkipped(override val atNanos: Long, val lane: Int, val held: Set<Int>) : ControllerEvent

    /**
     * Chạm trần [MAX_NEW_PRESSES_PER_RUN] khi đang giữ từ 2 nốt giữ ([holds]): bỏ lần nhấn [lanes], không ngắt lượt.
     * Lần nhả theo lịch sau đó của các làn này bị bỏ qua.
     */
    data class Dropped(override val atNanos: Long, val lanes: Set<Int>, val holds: Set<Int>) : ControllerEvent

    /**
     * Chạm trần khi còn nốt ngắn chưa giữ đủ [TouchRules.minShortHoldMs]: lô đang xử lý đợi [delayMs] ms rồi mới gửi
     * (một cử chỉ nhả các nốt ngắn, ngắt lượt nốt giữ và nhấn làn mới). [shortOfMinMs]: làn → số ms còn thiếu. Các lô
     * đến sau xếp hàng sau lô này.
     */
    data class Delayed(override val atNanos: Long, val delayMs: Long, val shortOfMinMs: Map<Int, Long>) : ControllerEvent
}
