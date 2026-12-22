package io.github.ireinamaid150700.skiptale.core.touch

/**
 * Giữ trạng thái tối đa [MAX_LANES] làn và biến mỗi lô thay đổi thành đúng một cử chỉ Trợ năng, theo cách nối nét
 * đã chốt ở issue 8 (xem [planGesture]). Dùng chung cho màn Thử chạm và cho 千音雅集 ở giai đoạn 2.
 *
 * Hai quy tắc của Android (`MotionEventInjector`) quyết định cách gửi:
 * - Cử chỉ có nét nối tiếp được xếp sau cử chỉ trước, kể cả khi cử chỉ trước chưa tiêm xong.
 * - Cử chỉ thường (không nối) hủy mọi sự kiện còn chờ tiêm của cử chỉ trước. Vì vậy khi không còn làn nào giữ,
 *   cử chỉ thường kế tiếp chờ tới khi các cử chỉ đang bay (sau lần đặt lại gần nhất) có kết quả rồi mới gửi.
 *   Các lô đến trong lúc chờ được xếp hàng, mỗi lô vẫn là một cử chỉ, đúng thứ tự.
 *
 * Khi một cử chỉ bị hủy hoặc bị từ chối, coi như mọi làn đã nhả: đặt lại trạng thái và báo [ControllerEvent.Reset].
 * Các cử chỉ gửi trước lần đặt lại mà bị hủy sau đó không đặt lại lần nữa.
 *
 * Không an toàn khi gọi từ nhiều luồng: mọi hàm, kể cả [onGestureResult], gọi trên cùng một luồng.
 *
 * @param lanes điểm chạm của từng làn, từ 1 đến [MAX_LANES] làn.
 * @param clockNanos đồng hồ đơn điệu cho [ControllerEvent.atNanos].
 * @param listener nhận mọi sự kiện để ghi log; gọi đồng bộ.
 */
class MultiLaneTouchController(
    lanes: List<LanePoint>,
    private val dispatcher: GestureDispatcher,
    private val clockNanos: () -> Long,
    private val listener: (ControllerEvent) -> Unit = {},
) {
    private val lanes: List<LanePoint> = lanes.toList()

    init {
        require(this.lanes.size in 1..MAX_LANES) { "lane count ${this.lanes.size} not in 1..$MAX_LANES" }
    }

    /** Làn đang giữ theo cử chỉ cuối cùng đã gửi. */
    private var sent: Set<Int> = emptySet()

    /** Các lô chưa gửi, theo thứ tự đến. */
    private val queue = ArrayDeque<Batch>()

    /** Cử chỉ đã gửi, chưa có kết quả: mã → lượt (số lần đặt lại lúc gửi). */
    private val inFlight = HashMap<Long, Int>()

    private var epoch = 0
    private var nextId = 1L

    /** Đang ở trong [GestureDispatcher.dispatch]: kết quả báo về lúc này được xử lý sau. */
    private var dispatching = false
    private val earlyResults = ArrayDeque<Pair<Long, GestureOutcome>>()

    /** Làn đang giữ theo cử chỉ cuối cùng đã gửi (chưa tính các lô đang chờ). */
    val held: Set<Int> get() = sent

    fun press(lane: Int) = apply(pressed = setOf(lane), released = emptySet())

    fun release(lane: Int) = apply(pressed = emptySet(), released = setOf(lane))

    /** Nhả mọi làn đang giữ, kể cả làn sẽ được giữ sau các lô đang chờ. */
    fun releaseAll() = apply(pressed = emptySet(), released = lanes.indices.toSet())

    /**
     * Áp một lô: nhấn các làn [pressed], nhả các làn [released], gửi đúng một cử chỉ (hoặc không gửi gì nếu
     * không có gì đổi). Nhấn làn đang giữ hay nhả làn không giữ thì bỏ qua. Một làn không được vừa nhấn vừa nhả
     * trong cùng một lô; cặp nhả rồi nhấn lại phải đi hai lô (xem [batchChanges]).
     */
    fun apply(pressed: Set<Int>, released: Set<Int>) {
        (pressed + released).forEach { require(it in lanes.indices) { "lane $it not in ${lanes.indices}" } }
        require(pressed.intersect(released).isEmpty()) { "lanes ${pressed.intersect(released)} pressed and released in one batch" }
        queue.addLast(Batch(pressed.toSet(), released.toSet()))
        pump()
    }

    /**
     * Kết quả của cử chỉ [id], do phần Android báo về. Mã không biết (đã có kết quả, hoặc không phải của bộ này)
     * thì bỏ qua.
     */
    fun onGestureResult(id: Long, outcome: GestureOutcome) {
        if (dispatching) {
            earlyResults.addLast(id to outcome)
            return
        }
        handleResult(id, outcome)
        pump()
    }

    private fun handleResult(id: Long, outcome: GestureOutcome) {
        val gestureEpoch = inFlight.remove(id) ?: return
        listener(ControllerEvent.Result(clockNanos(), id, outcome))
        if (outcome != GestureOutcome.COMPLETED && gestureEpoch == epoch) reset(id)
    }

    private fun reset(causeId: Long) {
        val lost = sent
        sent = emptySet()
        epoch++
        listener(ControllerEvent.Reset(clockNanos(), causeId, lost))
    }

    /** Gửi các lô đang chờ theo thứ tự, dừng khi lô kế tiếp là cử chỉ thường mà còn cử chỉ của lượt này đang bay. */
    private fun pump() {
        while (queue.isNotEmpty()) {
            val batch = queue.first()
            val target = (sent - batch.released) + batch.pressed
            if (target == sent) {
                queue.removeFirst()
                continue
            }
            if (sent.isEmpty() && inFlight.values.any { it == epoch }) return
            queue.removeFirst()
            send(planGesture(lanes, sent, target))
        }
    }

    private fun send(plan: GesturePlan) {
        val id = nextId++
        val before = sent
        val at = clockNanos()
        dispatching = true
        val accepted = try {
            dispatcher.dispatch(id, plan)
        } finally {
            dispatching = false
        }
        listener(ControllerEvent.Sent(at, id, plan, before, accepted))
        if (accepted) {
            sent = plan.heldAfter
            inFlight[id] = epoch
        } else {
            listener(ControllerEvent.Result(clockNanos(), id, GestureOutcome.REJECTED))
            reset(id)
        }
        while (earlyResults.isNotEmpty()) {
            val (resultId, outcome) = earlyResults.removeFirst()
            handleResult(resultId, outcome)
        }
    }

    private class Batch(val pressed: Set<Int>, val released: Set<Int>)
}

/** Thời lượng mỗi nét, ms. */
const val STROKE_DURATION_MS = 1L

/** Lúc bắt đầu của nét mới trong cử chỉ nối tiếp, ms. Không đặt ở 0 ms. */
const val NEW_STROKE_START_IN_CONTINUATION_MS = 1L

/**
 * Cử chỉ đưa các làn từ [held] sang [target] (khác nhau), theo cách nối nét của Tech lead (issue 8):
 * - làn giữ tiếp: nối nét, bắt đầu 0 ms, dài 1 ms, còn tiếp;
 * - làn nhả: nối nét, bắt đầu 0 ms, dài 1 ms, không tiếp nữa;
 * - làn mới nhấn: nét mới, bắt đầu 1 ms, dài 1 ms, còn tiếp;
 * - không có làn nào đang giữ ([held] rỗng): cử chỉ thường, nét mới bắt đầu ở 0 ms.
 *
 * Thứ tự nét là: làn giữ tiếp, rồi làn mới nhấn, rồi làn nhả (trong mỗi nhóm theo số làn). Android
 * (`MotionEventInjector.appendDownEvents`, Android 12–16) lấy chỉ số con trỏ của `POINTER_DOWN` bằng vị trí của nét
 * trong bước, không phải vị trí của con trỏ mới trong sự kiện; vị trí hai bên chỉ trùng khi nét mới đứng ngay sau
 * mọi nét còn giữ sau bước đó. Nét nhả bị gỡ trước khi thêm nét mới, nên phải đứng sau cùng.
 */
fun planGesture(lanes: List<LanePoint>, held: Set<Int>, target: Set<Int>): GesturePlan {
    require(held != target) { "no change" }
    val newStart = if (held.isEmpty()) 0L else NEW_STROKE_START_IN_CONTINUATION_MS
    val kept = held.intersect(target).sorted().map { lane ->
        StrokePlan(lane, lanes[lane], 0, STROKE_DURATION_MS, continuesPrevious = true, willContinue = true)
    }
    val pressed = (target - held).sorted().map { lane ->
        StrokePlan(lane, lanes[lane], newStart, STROKE_DURATION_MS, continuesPrevious = false, willContinue = true)
    }
    val released = (held - target).sorted().map { lane ->
        StrokePlan(lane, lanes[lane], 0, STROKE_DURATION_MS, continuesPrevious = true, willContinue = false)
    }
    return GesturePlan(kept + pressed + released)
}
