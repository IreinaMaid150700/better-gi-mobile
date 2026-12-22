package io.github.ireinamaid150700.skiptale.core.touch.android

import io.github.ireinamaid150700.skiptale.core.touch.ControllerEvent
import io.github.ireinamaid150700.skiptale.core.touch.GestureDispatcher
import io.github.ireinamaid150700.skiptale.core.touch.GestureOutcome
import io.github.ireinamaid150700.skiptale.core.touch.GesturePlan

/** Một lần bộ điều khiển gọi gửi cử chỉ. [buildError] khác null khi Android ném lỗi lúc dựng cử chỉ. */
data class DispatchRecord(
    val timeMs: Long,
    val id: Long,
    val plan: GesturePlan,
    val accepted: Boolean,
    val buildError: String?,
    /** Số thứ tự của `dispatchGesture` (khớp [Completion.sequence]); null khi không gửi được. */
    val sequence: Int? = null,
)

/** Kết quả đã báo về bộ điều khiển. */
data class OutcomeRecord(val timeMs: Long, val id: Long, val outcome: GestureOutcome)

/**
 * [GestureDispatcher] giả: dịch [GesturePlan] sang `GestureDescription` đúng như phía Android sẽ làm
 * rồi đưa qua [AndroidGestureSimulator].
 *
 *  - nét mới: `StrokeDescription(path.moveTo(x, y), startMs, durationMs, willContinue)`;
 *  - nét nối: `last[lane].continueStroke(path, startMs, durationMs, willContinue)`;
 *  - sau khi gửi: gỡ `last` của mọi làn có nét nhả (`willContinue` = false), rồi `last[lane]` = nét còn tiếp vừa tạo.
 *    Thứ tự này cần cho cử chỉ ngắt lượt, nơi một làn có hai nét (nhả rồi nhấn lại). `last` chỉ bị xóa khi bộ điều
 *    khiển phát `ControllerEvent.Reset`,
 *    như `AccessibilityLaneDispatcher.forget()` của app. Test nối listener của bộ điều khiển với [onControllerEvent].
 *
 * Android ném lỗi lúc dựng (quá 20 nét, quá 60 s, nối nét không `willContinue`, tham số sai...) thì [dispatch]
 * trả `false` và lý do nằm trong [DispatchRecord.buildError]. Test nối [resultSink] với `controller::onGestureResult`.
 */
class FakeGestureInjector(val sim: AndroidGestureSimulator) : GestureDispatcher {
    /** Nơi nhận kết quả; gọi trong tác vụ của lịch ảo, không bao giờ bên trong [dispatch]. */
    var resultSink: (Long, GestureOutcome) -> Unit = { _, _ -> }

    val dispatches = ArrayList<DispatchRecord>()
    val outcomes = ArrayList<OutcomeRecord>()

    private val last = HashMap<Int, StrokeDescription>()

    override fun dispatch(id: Long, plan: GesturePlan): Boolean {
        val now = sim.scheduler.nowMs
        val created = ArrayList<StrokeDescription>()
        val description = try {
            val b = GestureDescription.Builder()
            for (s in plan.strokes) {
                val stroke = if (s.continuesPrevious) {
                    val prev = last[s.lane] ?: throw IllegalStateException("Làn ${s.lane} chưa có nét trước để nối")
                    prev.continueStroke(s.point.x, s.point.y, s.startMs, s.durationMs, s.willContinue)
                } else {
                    sim.stroke(s.point.x, s.point.y, s.startMs, s.durationMs, s.willContinue)
                }
                created += stroke
                b.addStroke(stroke)
            }
            b.build()
        } catch (e: IllegalStateException) {
            return reject(now, id, plan, e)
        } catch (e: IllegalArgumentException) {
            return reject(now, id, plan, e)
        }
        val sequence = sim.dispatchGesture(description) { success ->
            val outcome = if (success) GestureOutcome.COMPLETED else GestureOutcome.CANCELLED
            outcomes += OutcomeRecord(sim.scheduler.nowMs, id, outcome)
            resultSink(id, outcome)
        }
        dispatches += DispatchRecord(now, id, plan, accepted = sequence != null, buildError = null, sequence = sequence)
        if (sequence == null) return false
        // Gỡ nét nhả trước, rồi mới nhớ nét còn tiếp: cử chỉ ngắt lượt nhả và nhấn lại cùng một làn.
        plan.strokes.forEach { if (!it.willContinue) last.remove(it.lane) }
        plan.strokes.forEachIndexed { i, s -> if (s.willContinue) last[s.lane] = created[i] }
        return true
    }

    private fun reject(now: Long, id: Long, plan: GesturePlan, e: RuntimeException): Boolean {
        dispatches += DispatchRecord(now, id, plan, accepted = false, buildError = e.message ?: e.javaClass.simpleName)
        return false
    }

    /** Xóa `last`: bộ điều khiển đã đặt lại, mọi làn coi như nhả. */
    fun forget() = last.clear()

    /** Gắn vào listener của bộ điều khiển: xóa `last` đúng lúc nó đặt lại. */
    fun onControllerEvent(e: ControllerEvent) {
        if (e is ControllerEvent.Reset) forget()
    }
}
