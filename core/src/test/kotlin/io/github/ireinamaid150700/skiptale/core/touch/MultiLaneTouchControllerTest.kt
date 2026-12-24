package io.github.ireinamaid150700.skiptale.core.touch

import com.google.common.truth.Truth.assertThat
import org.junit.Assert.assertThrows
import org.junit.Test

class MultiLaneTouchControllerTest {

    private val lanes = (0 until 6).map { LanePoint(100f + it * 200f, 500f) }

    /** Bộ gửi giả: nhận mọi cử chỉ, kết quả do test báo về. */
    private class RecordingDispatcher(var accept: Boolean = true) : GestureDispatcher {
        val sent = mutableListOf<Pair<Long, GesturePlan>>()
        var onDispatch: (Long) -> Unit = {}
        override fun dispatch(id: Long, plan: GesturePlan): Boolean {
            sent += id to plan
            onDispatch(id)
            return accept
        }
    }

    private val dispatcher = RecordingDispatcher()
    private val events = mutableListOf<ControllerEvent>()
    private var now = 0L
    /** Hẹn giờ giả: chỉ ghi lại (lúc tới hạn, việc cần chạy); test tự chạy. */
    private val timers = mutableListOf<Pair<Long, () -> Unit>>()
    private val timer = ControllerTimer { delayNanos, action -> timers += (now + delayNanos) to action }
    private val controller = MultiLaneTouchController(lanes, dispatcher, { now }, timer, listener = { events += it })

    private fun lastPlan() = dispatcher.sent.last().second
    private fun lastId() = dispatcher.sent.last().first
    private fun complete(id: Long = lastId()) = controller.onGestureResult(id, GestureOutcome.COMPLETED)

    private fun stroke(lane: Int, start: Long, continues: Boolean, willContinue: Boolean) =
        StrokePlan(lane, lanes[lane], start, 1, continues, willContinue)

    /** Cho đồng hồ chạy [ms] ms, rồi chạy các hẹn giờ đã tới hạn theo thứ tự. */
    private fun advanceMs(ms: Long) {
        now += ms * MS
        while (true) {
            val due = timers.filter { it.first <= now }.minByOrNull { it.first } ?: break
            timers.remove(due)
            due.second()
        }
    }

    private fun short(lane: Int) = controller.press(lane, PressKind.SHORT)

    private inline fun <reified T : ControllerEvent> eventsOf() = events.filterIsInstance<T>()

    @Test fun `first press is a plain gesture starting at 0 ms`() {
        controller.press(2)
        assertThat(lastPlan().strokes).containsExactly(stroke(2, 0, continues = false, willContinue = true))
        assertThat(controller.held).containsExactly(2)
    }

    @Test fun `chord from nothing held is one plain gesture with every stroke at 0 ms`() {
        controller.apply(pressed = setOf(0, 3, 5), released = emptySet())
        assertThat(dispatcher.sent).hasSize(1)
        assertThat(lastPlan().strokes).containsExactly(
            stroke(0, 0, continues = false, willContinue = true),
            stroke(3, 0, continues = false, willContinue = true),
            stroke(5, 0, continues = false, willContinue = true),
        )
    }

    @Test fun `new press while holding continues every held lane once and starts the new stroke at 1 ms`() {
        controller.apply(setOf(0, 1), emptySet())
        complete()
        controller.press(4)
        assertThat(lastPlan().strokes).containsExactly(
            stroke(0, 0, continues = true, willContinue = true),
            stroke(1, 0, continues = true, willContinue = true),
            stroke(4, 1, continues = false, willContinue = true),
        )
        assertThat(lastPlan().strokes.count { it.lane == 0 }).isEqualTo(1)
        assertThat(controller.held).containsExactly(0, 1, 4)
    }

    @Test fun `release is a continued stroke that does not continue`() {
        controller.apply(setOf(1, 2), emptySet())
        complete()
        controller.release(1)
        assertThat(lastPlan().strokes).containsExactly(
            stroke(1, 0, continues = true, willContinue = false),
            stroke(2, 0, continues = true, willContinue = true),
        )
        assertThat(controller.held).containsExactly(2)
    }

    @Test fun `release and press in one batch share one gesture`() {
        controller.apply(setOf(0), emptySet())
        complete()
        controller.apply(pressed = setOf(3), released = setOf(0))
        assertThat(dispatcher.sent).hasSize(2)
        assertThat(lastPlan().strokes).containsExactly(
            stroke(0, 0, continues = true, willContinue = false),
            stroke(3, 1, continues = false, willContinue = true),
        )
    }

    @Test fun `strokes go held lanes first, then new presses, then releases`() {
        controller.apply(setOf(1, 3, 5), emptySet())
        complete()
        controller.apply(pressed = setOf(0, 4), released = setOf(1))
        assertThat(lastPlan().strokes).containsExactly(
            stroke(3, 0, continues = true, willContinue = true),
            stroke(5, 0, continues = true, willContinue = true),
            stroke(0, 1, continues = false, willContinue = true),
            stroke(4, 1, continues = false, willContinue = true),
            stroke(1, 0, continues = true, willContinue = false),
        ).inOrder()
    }

    @Test fun `a new press on a lower lane than a held one still comes after it`() {
        controller.press(3)
        complete()
        controller.press(1)
        assertThat(lastPlan().strokes.map { it.lane }).containsExactly(3, 1).inOrder()
    }

    @Test fun `planned changes put presses at the stroke start and releases at the stroke end`() {
        controller.apply(setOf(0), emptySet())
        complete()
        controller.apply(pressed = setOf(3), released = setOf(0))
        assertThat(lastPlan().changes()).containsExactly(
            PlannedChange(0, down = false, offsetMs = 1),
            PlannedChange(3, down = true, offsetMs = 1),
        )
    }

    @Test fun `no change sends nothing`() {
        controller.press(1)
        complete()
        controller.press(1)
        controller.release(4)
        controller.apply(emptySet(), emptySet())
        assertThat(dispatcher.sent).hasSize(1)
    }

    @Test fun `release all releases every held lane in one gesture`() {
        controller.apply(setOf(0, 2, 5), emptySet())
        complete()
        controller.releaseAll()
        assertThat(lastPlan().strokes.map { it.willContinue }).containsExactly(false, false, false)
        assertThat(lastPlan().strokes.all { it.continuesPrevious }).isTrue()
        assertThat(controller.held).isEmpty()
    }

    @Test fun `stopping while a release is in flight and a press waits, release all still lifts the waiting press`() {
        // Màn thử dừng đúng lúc: cử chỉ nhả cuối cùng đang chạy, lô nhấn kế tiếp đang chờ nó xong.
        controller.press(0)
        complete()
        controller.release(0)
        val releaseId = lastId()
        controller.press(1)
        assertThat(dispatcher.sent).hasSize(2)
        assertThat(controller.held).isEmpty()

        controller.releaseAll()
        complete(releaseId)

        // Lô nhấn đang chờ đi ra, rồi được nhả ngay; không còn làn nào giữ sau khi màn thử dừng.
        assertThat(dispatcher.sent.drop(2).map { it.second.heldAfter }).containsExactly(setOf(1), emptySet<Int>()).inOrder()
        assertThat(controller.held).isEmpty()
    }

    @Test fun `without release all, a press waiting behind the last release stays held`() {
        // Vì sao màn thử phải gọi releaseAll() cả khi held rỗng: lô nhấn đang chờ vẫn được gửi sau đó.
        controller.press(0)
        complete()
        controller.release(0)
        val releaseId = lastId()
        controller.press(1)
        complete(releaseId)
        assertThat(controller.held).containsExactly(1)
    }

    @Test fun `continued gestures may be sent while the previous one is in flight`() {
        controller.press(0)
        controller.press(1)
        controller.release(0)
        assertThat(dispatcher.sent).hasSize(3)
    }

    @Test fun `plain gesture waits until the current gestures finish, then goes`() {
        controller.press(0)
        complete()
        controller.release(0)
        val releaseId = lastId()
        controller.press(2)
        // Gửi ngay sẽ khiến Android hủy sự kiện nhả còn chờ tiêm của cử chỉ trước.
        assertThat(dispatcher.sent).hasSize(2)
        complete(releaseId)
        assertThat(dispatcher.sent).hasSize(3)
        assertThat(lastPlan().strokes).containsExactly(stroke(2, 0, continues = false, willContinue = true))
    }

    @Test fun `batches queued behind a waiting gesture keep their order`() {
        controller.press(0)
        complete()
        controller.release(0)
        val releaseId = lastId()
        controller.press(2)
        controller.press(3)
        controller.release(2)
        complete(releaseId)
        assertThat(dispatcher.sent.drop(2).map { it.second.heldAfter }).containsExactly(
            setOf(2), setOf(2, 3), setOf(3),
        ).inOrder()
    }

    @Test fun `cancel resets every lane, reports it, and the next press is a plain gesture`() {
        controller.apply(setOf(1, 4), emptySet())
        val id = lastId()
        controller.onGestureResult(id, GestureOutcome.CANCELLED)
        assertThat(controller.held).isEmpty()
        assertThat(events.filterIsInstance<ControllerEvent.Reset>())
            .containsExactly(ControllerEvent.Reset(0, id, setOf(1, 4)))
        controller.press(4)
        assertThat(lastPlan().strokes).containsExactly(stroke(4, 0, continues = false, willContinue = true))
    }

    @Test fun `gestures sent before a reset do not reset again when they are cancelled too`() {
        controller.press(0)
        val first = lastId()
        controller.press(1)
        val second = lastId()
        controller.onGestureResult(first, GestureOutcome.CANCELLED)
        controller.press(5)
        controller.onGestureResult(second, GestureOutcome.CANCELLED)
        assertThat(controller.held).containsExactly(5)
        assertThat(events.filterIsInstance<ControllerEvent.Reset>()).hasSize(1)
    }

    @Test fun `old gestures still in flight after a reset do not hold back the next plain gesture`() {
        controller.press(0)
        val first = lastId()
        controller.press(1)
        controller.onGestureResult(first, GestureOutcome.CANCELLED)
        controller.press(5)
        assertThat(lastPlan().strokes).containsExactly(stroke(5, 0, continues = false, willContinue = true))
    }

    @Test fun `queued batches after a cancel apply to the reset state`() {
        controller.press(0)
        complete()
        controller.release(0)
        val releaseId = lastId()
        controller.press(2)
        controller.release(2)
        controller.onGestureResult(releaseId, GestureOutcome.CANCELLED)
        // Lần nhấn 2 và nhả 2 vẫn được gửi, mỗi lô một cử chỉ.
        assertThat(dispatcher.sent.drop(2).map { it.second.heldAfter }).containsExactly(setOf(2), emptySet<Int>()).inOrder()
    }

    @Test fun `dispatch refused is reported as rejected and resets`() {
        controller.press(0)
        complete()
        dispatcher.accept = false
        controller.press(3)
        val id = lastId()
        assertThat(events.filterIsInstance<ControllerEvent.Result>().last())
            .isEqualTo(ControllerEvent.Result(0, id, GestureOutcome.REJECTED))
        assertThat(events.last()).isEqualTo(ControllerEvent.Reset(0, id, setOf(0)))
        assertThat(controller.held).isEmpty()
    }

    @Test fun `sent event carries the time read just before dispatch and the lanes held before`() {
        controller.press(0)
        complete()
        now = 5_000_000
        dispatcher.onDispatch = { now = 9_000_000 }
        controller.press(1)
        assertThat(events.filterIsInstance<ControllerEvent.Sent>().last())
            .isEqualTo(ControllerEvent.Sent(5_000_000, lastId(), lastPlan(), setOf(0), accepted = true, newPressesInRun = 2))
    }

    private fun sentEvents() = events.filterIsInstance<ControllerEvent.Sent>()

    @Test fun `a batch applied with its due time reports that time on the sent event`() {
        now = 5_000_000
        controller.apply(ChangeBatch(0, setOf(0), emptySet()), dueNanos = 4_000_000)
        assertThat(sentEvents().single().dueNanos).isEqualTo(4_000_000)
    }

    @Test fun `a batch held back behind the last release keeps its own due time`() {
        controller.press(0)
        complete()
        controller.release(0)
        val releaseId = lastId()
        controller.apply(ChangeBatch(0, setOf(2), emptySet()), dueNanos = 7_000_000)
        now = 12_000_000
        complete(releaseId)
        assertThat(sentEvents().last().atNanos).isEqualTo(12_000_000)
        assertThat(sentEvents().last().dueNanos).isEqualTo(7_000_000)
    }

    @Test fun `a late batch that waits for a short note keeps the due time it was applied with`() {
        fillRun()
        advanceMs(10)
        // Lô tới trễ 40 ms so với giờ hẹn, rồi còn phải đợi nốt ngắn thêm 20 ms.
        val due = now - 40 * MS
        controller.apply(ChangeBatch(0, setOf(2), emptySet(), short = setOf(2)), dueNanos = due)
        assertThat(eventsOf<ControllerEvent.Delayed>().single().delayMs).isEqualTo(20)
        advanceMs(20)
        assertThat(sentEvents().last().plan.breaksRun).isTrue()
        assertThat(sentEvents().last().dueNanos).isEqualTo(due)
    }

    @Test fun `gestures not applied from a batch with a due time have none`() {
        controller.press(0)
        complete()
        controller.stop()
        assertThat(sentEvents().map { it.dueNanos }).containsExactly(null, null)
    }

    @Test fun `the count starts again once the last finger lifts`() {
        controller.press(0)
        complete()
        controller.press(1)
        controller.releaseAll()
        complete(); complete(lastId() - 1)
        controller.press(2)
        assertThat(sentEvents().map { it.newPressesInRun }).containsExactly(1, 2, 0, 1).inOrder()
    }

    @Test fun `when the last finger lifts in the same gesture as a new press, only that press counts`() {
        controller.press(0)
        complete()
        controller.press(1)
        controller.apply(pressed = setOf(4), released = setOf(0, 1))
        assertThat(sentEvents().map { it.newPressesInRun }).containsExactly(1, 2, 1).inOrder()
    }

    /**
     * Nhấn các nốt giữ [held], rồi cứ mỗi [stepMs] ms nhấn một nốt ngắn ở làn kế tiếp của [cycle] và nhả nốt ngắn trước
     * đó trong cùng lô, cho tới khi lượt có đủ [MAX_NEW_PRESSES_PER_RUN] lần nhấn mới. Lúc nào cũng còn hơn một ngón,
     * nên không có ngắt chủ động. Trả về làn của nốt ngắn còn giữ, vừa nhấn ở lô cuối.
     */
    private fun fillRun(held: Set<Int> = setOf(0), cycle: List<Int> = listOf(1, 2, 3, 4, 5), stepMs: Long = 100): Int {
        controller.apply(held, emptySet())
        complete()
        var i = 0
        var previous: Int? = null
        while (sentEvents().last().newPressesInRun < MAX_NEW_PRESSES_PER_RUN) {
            advanceMs(stepMs)
            val lane = cycle[i++ % cycle.size]
            controller.apply(pressed = setOf(lane), released = setOfNotNull(previous), short = setOf(lane))
            previous = lane
        }
        return requireNotNull(previous)
    }

    @Test fun `after a cancel the run starts again from the next plain gesture`() {
        fillRun()
        advanceMs(100)
        controller.press(2)
        controller.onGestureResult(lastId(), GestureOutcome.CANCELLED)
        controller.apply(setOf(1, 2), emptySet())
        assertThat(lastPlan().breaksRun).isFalse()
        assertThat(sentEvents().last().newPressesInRun).isEqualTo(2)
    }

    // ---- Ngắt lượt chủ động (luật a)

    @Test fun `when the last short note lifts after six new presses, the one hold left is broken in that same gesture`() {
        controller.press(0)
        complete()
        for (lane in 1..5) {
            advanceMs(100)
            short(lane)
            advanceMs(50)
            controller.release(lane)
        }
        val plan = lastPlan()
        assertThat(plan.breaksRun).isTrue()
        assertThat(plan.strokes).containsExactly(
            stroke(0, 1, continues = false, willContinue = true),
            stroke(0, 0, continues = true, willContinue = false),
            stroke(5, 0, continues = true, willContinue = false),
        ).inOrder()
        assertThat(plan.changes()).containsExactly(
            PlannedChange(0, down = false, offsetMs = 1),
            PlannedChange(5, down = false, offsetMs = 1),
            PlannedChange(0, down = true, offsetMs = 1),
        ).inOrder()
        assertThat(sentEvents().count { it.plan.breaksRun }).isEqualTo(1)
        assertThat(sentEvents().last().newPressesInRun).isEqualTo(1)
        assertThat(controller.held).containsExactly(0)
    }

    @Test fun `there is no proactive break before six new presses`() {
        controller.press(0)
        complete()
        for (lane in 1..4) {
            advanceMs(100)
            short(lane)
            advanceMs(50)
            controller.release(lane)
        }
        assertThat(sentEvents().none { it.plan.breaksRun }).isTrue()
        assertThat(sentEvents().last().newPressesInRun).isEqualTo(5)
    }

    @Test fun `a short note left as the only finger is never broken`() {
        controller.press(0)
        complete()
        for (lane in 1..4) {
            advanceMs(100)
            short(lane)
            advanceMs(50)
            controller.release(lane)
        }
        advanceMs(100)
        short(5)
        advanceMs(10)
        controller.release(0)
        assertThat(sentEvents().none { it.plan.breaksRun }).isTrue()
        assertThat(controller.held).containsExactly(5)
    }

    // ---- Luật 300 ms (luật b)

    @Test fun `a short note held long enough is released early so a third finger never lands within the window`() {
        controller.press(0)
        complete()
        advanceMs(100)
        short(1)
        advanceMs(40)
        short(2)
        assertThat(lastPlan().changes()).containsExactly(
            PlannedChange(1, down = false, offsetMs = 1),
            PlannedChange(2, down = true, offsetMs = 1),
        ).inOrder()
        assertThat(controller.held).containsExactly(0, 2)
        assertThat(eventsOf<ControllerEvent.EarlyRelease>()).containsExactly(ControllerEvent.EarlyRelease(now, mapOf(1 to 40L)))
        assertThat(eventsOf<ControllerEvent.Unavoidable>()).isEmpty()
        val sent = dispatcher.sent.size
        advanceMs(10)
        controller.release(1)
        assertThat(dispatcher.sent).hasSize(sent)
    }

    @Test fun `only as many short notes as needed are released early, the oldest first`() {
        controller.press(0)
        complete()
        advanceMs(900)
        short(1)
        advanceMs(40)
        short(2)
        assertThat(controller.held).containsExactly(0, 1, 2)
        advanceMs(40)
        short(3)
        assertThat(controller.held).containsExactly(0, 2, 3)
        assertThat(eventsOf<ControllerEvent.EarlyRelease>()).containsExactly(ControllerEvent.EarlyRelease(now, mapOf(1 to 80L)))
    }

    @Test fun `a third finger is fine once the third newest went down at least the window ago`() {
        controller.apply(setOf(0, 1), emptySet())
        complete()
        advanceMs(350)
        short(2)
        assertThat(controller.held).containsExactly(0, 1, 2)
        assertThat(eventsOf<ControllerEvent.Unavoidable>()).isEmpty()
        assertThat(eventsOf<ControllerEvent.EarlyRelease>()).isEmpty()
    }

    @Test fun `two holds and a new short note within the window cannot be avoided, so it is pressed and logged`() {
        controller.apply(setOf(0, 1), emptySet())
        complete()
        advanceMs(200)
        short(2)
        assertThat(controller.held).containsExactly(0, 1, 2)
        assertThat(eventsOf<ControllerEvent.Unavoidable>())
            .containsExactly(ControllerEvent.Unavoidable(now, setOf(2), fingersInWindow = 3, shortOfMinMs = emptyMap()))
    }

    @Test fun `a short note held less than the minimum is not released early and the log says how much it lacked`() {
        controller.press(0)
        complete()
        advanceMs(100)
        short(1)
        advanceMs(20)
        short(2)
        assertThat(controller.held).containsExactly(0, 1, 2)
        assertThat(eventsOf<ControllerEvent.EarlyRelease>()).isEmpty()
        assertThat(eventsOf<ControllerEvent.Unavoidable>())
            .containsExactly(ControllerEvent.Unavoidable(now, setOf(2), fingersInWindow = 3, shortOfMinMs = mapOf(1 to 10L)))
    }

    @Test fun `when the third finger cannot be avoided, short notes held long enough are still released early`() {
        short(2)
        advanceMs(40)
        controller.press(0)
        advanceMs(10)

        controller.apply(pressed = setOf(1, 3), released = emptySet())

        assertThat(eventsOf<ControllerEvent.EarlyRelease>()).containsExactly(ControllerEvent.EarlyRelease(now, mapOf(2 to 50L)))
        assertThat(eventsOf<ControllerEvent.Unavoidable>())
            .containsExactly(ControllerEvent.Unavoidable(now, setOf(1, 3), fingersInWindow = 3, shortOfMinMs = emptyMap()))
        assertThat(lastPlan().heldAfter).containsExactly(0, 1, 3)
        assertThat(lastPlan().changes()).contains(PlannedChange(2, down = false, offsetMs = 1))
    }

    @Test fun `a three lane chord is pressed in full and logged`() {
        controller.apply(setOf(0, 2, 4), emptySet(), short = setOf(0, 2, 4))
        assertThat(controller.held).containsExactly(0, 2, 4)
        assertThat(eventsOf<ControllerEvent.Unavoidable>())
            .containsExactly(ControllerEvent.Unavoidable(now, setOf(0, 2, 4), fingersInWindow = 3, shortOfMinMs = emptyMap()))
    }

    @Test fun `a finger pressed back by a break counts as just put down`() {
        controller.press(0)
        complete()
        for (lane in 1..5) {
            advanceMs(100)
            short(lane)
            advanceMs(50)
            controller.release(lane)
        }
        assertThat(lastPlan().breaksRun).isTrue()
        advanceMs(100)
        short(1)
        advanceMs(40)
        short(2)
        assertThat(eventsOf<ControllerEvent.EarlyRelease>()).containsExactly(ControllerEvent.EarlyRelease(now, mapOf(1 to 40L)))
    }

    // ---- Cửa sổ ghi nhận 800 ms (Tech lead sau log Bài 3 thật, #16)

    @Test fun `a third finger 350 to 800 ms after the oldest of the three releases a short note held long enough at no cost`() {
        controller.press(0)
        complete()
        advanceMs(400)
        short(1)
        advanceMs(40)
        short(2)
        assertThat(controller.held).containsExactly(0, 2)
        assertThat(eventsOf<ControllerEvent.EarlyRelease>()).containsExactly(ControllerEvent.EarlyRelease(now, mapOf(1 to 40L)))
        assertThat(eventsOf<ControllerEvent.Risky>()).isEmpty()
        assertThat(eventsOf<ControllerEvent.Unavoidable>()).isEmpty()
    }

    @Test fun `in the 350 to 800 ms window nothing waits and nothing is dropped, the press goes out and RISKY is logged`() {
        controller.apply(setOf(0, 1), emptySet())
        complete()
        advanceMs(500)
        short(2)
        assertThat(dispatcher.sent).hasSize(2)
        assertThat(controller.held).containsExactly(0, 1, 2)
        assertThat(timers).isEmpty()
        assertThat(eventsOf<ControllerEvent.Risky>())
            .containsExactly(ControllerEvent.Risky(now, setOf(2), oldestAgeMs = 500, shortOfMinMs = emptyMap()))
        assertThat(eventsOf<ControllerEvent.Unavoidable>()).isEmpty()
        assertThat(eventsOf<ControllerEvent.Dropped>()).isEmpty()
    }

    @Test fun `a short note held too briefly is kept in the 800 ms window and the RISKY line says how much it lacked`() {
        controller.press(0)
        complete()
        advanceMs(600)
        short(1)
        advanceMs(20)
        short(2)
        assertThat(controller.held).containsExactly(0, 1, 2)
        assertThat(eventsOf<ControllerEvent.EarlyRelease>()).isEmpty()
        assertThat(eventsOf<ControllerEvent.Risky>())
            .containsExactly(ControllerEvent.Risky(now, setOf(2), oldestAgeMs = 620, shortOfMinMs = mapOf(1 to 10L)))
    }

    @Test fun `from 800 ms after the oldest of the three nothing is released and nothing is logged`() {
        controller.apply(setOf(0, 1), emptySet())
        complete()
        advanceMs(800)
        short(2)
        assertThat(controller.held).containsExactly(0, 1, 2)
        assertThat(eventsOf<ControllerEvent.Risky>()).isEmpty()
        assertThat(eventsOf<ControllerEvent.EarlyRelease>()).isEmpty()
    }

    @Test fun `below 350 ms the costly window still logs UNAVOIDABLE and not RISKY`() {
        controller.apply(setOf(0, 1), emptySet())
        complete()
        advanceMs(349)
        short(2)
        assertThat(eventsOf<ControllerEvent.Unavoidable>()).hasSize(1)
        assertThat(eventsOf<ControllerEvent.Risky>()).isEmpty()
    }

    @Test fun `the oldest of the three newest fingers decides, an older fourth finger does not`() {
        controller.press(0)
        complete()
        advanceMs(1000)
        controller.press(1)
        complete()
        advanceMs(300)
        controller.press(2)
        complete()
        advanceMs(300)
        short(3)
        // Ba ngón mới nhất: 1 (600 ms), 2 (300 ms), 3 (0 ms). Ngón 0 giữ từ 1600 ms trước không tính.
        assertThat(eventsOf<ControllerEvent.Risky>().single().oldestAgeMs).isEqualTo(600)
    }

    // ---- Ngắt thử theo yêu cầu (#13 mục 2, PR C1)

    @Test fun `a requested break on the only held finger is one run break gesture that keeps holding it`() {
        controller.press(2)
        complete()
        advanceMs(200)
        controller.breakRun(2, dueNanos = now)
        assertThat(lastPlan().breaksRun).isTrue()
        assertThat(lastPlan().changes()).containsExactly(
            PlannedChange(2, down = false, offsetMs = 1),
            PlannedChange(2, down = true, offsetMs = 1),
        ).inOrder()
        assertThat(controller.held).containsExactly(2)
        val sent = eventsOf<ControllerEvent.Sent>().last()
        assertThat(sent.newPressesInRun).isEqualTo(1)
        assertThat(sent.dueNanos).isEqualTo(now)
    }

    @Test fun `a requested break is skipped and logged when another finger is held or the lane is not held`() {
        controller.apply(setOf(1, 4), emptySet())
        complete()
        controller.breakRun(1)
        controller.release(4)
        complete()
        controller.breakRun(3)
        assertThat(dispatcher.sent).hasSize(2)
        assertThat(eventsOf<ControllerEvent.BreakSkipped>()).containsExactly(
            ControllerEvent.BreakSkipped(now, lane = 1, held = setOf(1, 4)),
            ControllerEvent.BreakSkipped(now, lane = 3, held = setOf(1)),
        ).inOrder()
    }

    @Test fun `a requested break waits its turn behind queued batches`() {
        controller.press(0)
        controller.release(0)
        controller.press(5)
        controller.breakRun(5)
        // Lô nhấn 5 là cử chỉ thường, phải chờ cử chỉ trước có kết quả; lần ngắt xếp sau nó.
        assertThat(dispatcher.sent).hasSize(2)
        complete(2)
        complete(1)
        assertThat(dispatcher.sent).hasSize(4)
        assertThat(dispatcher.sent[3].second.breaksRun).isTrue()
    }

    // ---- Nhả sớm nốt giữ sắp hết khi chạm trần (Tech lead, tùy chọn, mặc định tắt)

    private fun capWithTwoHolds(controller: MultiLaneTouchController) {
        controller.apply(setOf(0, 1), emptySet())
        complete()
        for (lane in 2..5) {
            advanceMs(400)
            controller.press(lane, PressKind.SHORT)
            complete()
            advanceMs(40)
            controller.release(lane)
            complete()
        }
        for (lane in 2..5) {
            advanceMs(400)
            controller.press(lane, PressKind.SHORT)
            complete()
            advanceMs(40)
            controller.release(lane)
            complete()
        }
    }

    @Test fun `by default a press at the cap with two holds is dropped even when one hold is about to end`() {
        val ends = mutableMapOf<Int, Long>()
        val c = MultiLaneTouchController(lanes, dispatcher, { now }, timer, listener = { events += it }, plannedRelease = { ends[it] })
        capWithTwoHolds(c)
        ends[0] = now + 20 * MS
        advanceMs(400)
        c.press(2, PressKind.SHORT)
        assertThat(eventsOf<ControllerEvent.Dropped>()).hasSize(1)
        assertThat(c.held).containsExactly(0, 1)
    }

    @Test fun `with the option a hold ending within X ms is released early so the press breaks the run instead of being dropped`() {
        val ends = mutableMapOf<Int, Long>()
        val rules = TouchRules(capReleaseHoldWithinMs = 30)
        val c = MultiLaneTouchController(lanes, dispatcher, { now }, timer, rules, listener = { events += it }, plannedRelease = { ends[it] })
        capWithTwoHolds(c)
        advanceMs(400)
        ends[0] = now + 20 * MS
        ends[1] = now + 300 * MS
        c.press(2, PressKind.SHORT)
        assertThat(eventsOf<ControllerEvent.Dropped>()).isEmpty()
        assertThat(eventsOf<ControllerEvent.NearEndRelease>())
            .containsExactly(ControllerEvent.NearEndRelease(now, mapOf(0 to 20L)))
        assertThat(lastPlan().breaksRun).isTrue()
        assertThat(c.held).containsExactly(1, 2)
        assertThat(eventsOf<ControllerEvent.Sent>().last().newPressesInRun).isEqualTo(2)
    }

    @Test fun `with the option a hold ending later than X ms is not released and the press is dropped`() {
        val ends = mutableMapOf<Int, Long>()
        val rules = TouchRules(capReleaseHoldWithinMs = 30)
        val c = MultiLaneTouchController(lanes, dispatcher, { now }, timer, rules, listener = { events += it }, plannedRelease = { ends[it] })
        capWithTwoHolds(c)
        advanceMs(400)
        ends[0] = now + 31 * MS
        c.press(2, PressKind.SHORT)
        assertThat(eventsOf<ControllerEvent.Dropped>()).hasSize(1)
        assertThat(eventsOf<ControllerEvent.NearEndRelease>()).isEmpty()
    }

    // ---- Chạm trần

    @Test fun `at the cap with one hold and a short note held long enough, one gesture lifts the short, breaks the hold and presses the new lane`() {
        val held = fillRun()
        advanceMs(100)
        short(2)
        val plan = lastPlan()
        assertThat(plan.breaksRun).isTrue()
        assertThat(plan.strokes).containsExactly(
            stroke(0, 1, continues = false, willContinue = true),
            stroke(2, 1, continues = false, willContinue = true),
            stroke(0, 0, continues = true, willContinue = false),
            stroke(held, 0, continues = true, willContinue = false),
        ).inOrder()
        assertThat(plan.changes()).containsExactly(
            PlannedChange(0, down = false, offsetMs = 1),
            PlannedChange(held, down = false, offsetMs = 1),
            PlannedChange(0, down = true, offsetMs = 1),
            PlannedChange(2, down = true, offsetMs = 1),
        ).inOrder()
        assertThat(sentEvents().last().newPressesInRun).isEqualTo(2)
        assertThat(eventsOf<ControllerEvent.EarlyRelease>().last()).isEqualTo(ControllerEvent.EarlyRelease(now, mapOf(held to 100L)))
        assertThat(controller.held).containsExactly(0, 2)
    }

    @Test fun `at the cap, a break also lifts the short note released in that batch`() {
        val held = fillRun()
        advanceMs(50)
        controller.apply(pressed = setOf(2), released = setOf(held), short = setOf(2))
        assertThat(lastPlan().breaksRun).isTrue()
        assertThat(lastPlan().heldAfter).containsExactly(0, 2)
        assertThat(eventsOf<ControllerEvent.Delayed>()).isEmpty()
    }

    @Test fun `at the cap with a short note held too briefly, the press waits until it reaches the minimum`() {
        val held = fillRun()
        advanceMs(10)
        val sent = dispatcher.sent.size
        short(2)
        assertThat(dispatcher.sent).hasSize(sent)
        assertThat(eventsOf<ControllerEvent.Delayed>())
            .containsExactly(ControllerEvent.Delayed(now, delayMs = 20, shortOfMinMs = mapOf(held to 20L)))
        advanceMs(19)
        assertThat(dispatcher.sent).hasSize(sent)
        advanceMs(1)
        assertThat(lastPlan().breaksRun).isTrue()
        assertThat(lastPlan().heldAfter).containsExactly(0, 2)
        assertThat(eventsOf<ControllerEvent.EarlyRelease>().last()).isEqualTo(ControllerEvent.EarlyRelease(now, mapOf(held to 30L)))
    }

    @Test fun `stopping during a delay releases every lane and the delayed press never goes out`() {
        val held = fillRun()
        advanceMs(10)
        short(2)
        assertThat(eventsOf<ControllerEvent.Delayed>()).hasSize(1)
        val sent = dispatcher.sent.size

        // Như màn thử lúc kết thúc: hẹn giờ của lần đợi bị xóa trước khi gọi stop().
        timers.clear()
        controller.stop()

        assertThat(dispatcher.sent).hasSize(sent + 1)
        assertThat(lastPlan().strokes).containsExactly(
            stroke(0, 0, continues = true, willContinue = false),
            stroke(held, 0, continues = true, willContinue = false),
        )
        assertThat(controller.held).isEmpty()
        advanceMs(1000)
        assertThat(dispatcher.sent).hasSize(sent + 1)
        assertThat(controller.held).isEmpty()
    }

    @Test fun `stopping drops batches that have not been sent`() {
        controller.press(0)
        complete()
        controller.release(0)
        controller.press(1)
        val sent = dispatcher.sent.size

        controller.stop()
        dispatcher.sent.map { it.first }.forEach { complete(it) }

        assertThat(dispatcher.sent).hasSize(sent)
        assertThat(controller.held).isEmpty()
    }

    @Test fun `a wait ended by stop does not cut short the next wait`() {
        fillRun()
        advanceMs(10)
        short(2)
        controller.stop()
        dispatcher.sent.map { it.first }.forEach { complete(it) }
        fillRun(stepMs = 1)
        advanceMs(1)
        val sent = dispatcher.sent.size
        short(2)
        val delayMs = eventsOf<ControllerEvent.Delayed>().last().delayMs
        assertThat(delayMs).isGreaterThan(15L)

        advanceMs(delayMs - 1)
        assertThat(dispatcher.sent).hasSize(sent)
        assertThat(eventsOf<ControllerEvent.Delayed>()).hasSize(2)
        advanceMs(1)
        assertThat(dispatcher.sent).hasSize(sent + 1)
        assertThat(lastPlan().breaksRun).isTrue()
    }

    @Test fun `batches that arrive during the wait follow it in order`() {
        fillRun()
        advanceMs(10)
        short(2)
        advanceMs(5)
        controller.release(0)
        val sent = dispatcher.sent.size
        advanceMs(15)
        assertThat(dispatcher.sent).hasSize(sent + 2)
        assertThat(dispatcher.sent[sent].second.breaksRun).isTrue()
        assertThat(lastPlan().heldAfter).containsExactly(2)
    }

    @Test fun `at the cap with two holds the new press is dropped and its release is ignored`() {
        val held = fillRun(held = setOf(0, 4), cycle = listOf(1, 2, 3))
        advanceMs(100)
        val sent = dispatcher.sent.size
        short(5)
        assertThat(dispatcher.sent).hasSize(sent)
        assertThat(eventsOf<ControllerEvent.Dropped>()).containsExactly(ControllerEvent.Dropped(now, setOf(5), holds = setOf(0, 4)))
        advanceMs(50)
        controller.release(5)
        assertThat(dispatcher.sent).hasSize(sent)
        assertThat(controller.held).containsExactly(0, 4, held)
    }

    @Test fun `at the cap with two holds, a chord keeps the presses that still fit and drops the rest`() {
        // Hai nốt giữ rồi 7 nốt ngắn nối nhau: lượt có 9 lần nhấn, còn chỗ cho đúng một lần.
        controller.apply(setOf(0, 4), emptySet())
        complete()
        var previous: Int? = null
        for (lane in listOf(1, 2, 1, 2, 1, 2, 1)) {
            advanceMs(100)
            controller.apply(pressed = setOf(lane), released = setOfNotNull(previous), short = setOf(lane))
            previous = lane
        }
        assertThat(sentEvents().last().newPressesInRun).isEqualTo(9)
        advanceMs(100)
        val sent = dispatcher.sent.size

        controller.apply(pressed = setOf(2, 5), released = setOf(1), short = setOf(2, 5))

        assertThat(dispatcher.sent).hasSize(sent + 1)
        assertThat(eventsOf<ControllerEvent.Dropped>()).containsExactly(ControllerEvent.Dropped(now, setOf(5), holds = setOf(0, 4)))
        assertThat(lastPlan().breaksRun).isFalse()
        assertThat(lastPlan().heldAfter).containsExactly(0, 2, 4)
        assertThat(lastPlan().changes()).containsExactly(
            PlannedChange(1, down = false, offsetMs = 1),
            PlannedChange(2, down = true, offsetMs = 1),
        )
        assertThat(sentEvents().last().newPressesInRun).isEqualTo(10)
        advanceMs(50)
        controller.release(5)
        assertThat(dispatcher.sent).hasSize(sent + 1)
        controller.release(2)
        assertThat(lastPlan().heldAfter).containsExactly(0, 4)
    }

    @Test fun `at the cap with two holds, the releases of the same batch are still sent`() {
        val held = fillRun(held = setOf(0, 4), cycle = listOf(1, 2, 3))
        advanceMs(100)
        controller.apply(pressed = setOf(5), released = setOf(held), short = setOf(5))
        assertThat(eventsOf<ControllerEvent.Dropped>().single().lanes).containsExactly(5)
        assertThat(lastPlan().breaksRun).isFalse()
        assertThat(controller.held).containsExactly(0, 4)
    }

    @Test fun `at the cap with only short notes held, they are lifted and the press starts a new run`() {
        // Hai nốt ngắn luôn chồng nhau: mỗi lô nhấn một làn và nhả làn nhấn hai lô trước, nên lượt không bao giờ ngắt.
        short(0)
        complete()
        val order = mutableListOf(0)
        while (sentEvents().last().newPressesInRun < MAX_NEW_PRESSES_PER_RUN) {
            advanceMs(100)
            val lane = (order.last() + 1) % 6
            controller.apply(pressed = setOf(lane), released = setOfNotNull(order.getOrNull(order.size - 2)), short = setOf(lane))
            order += lane
        }
        assertThat(controller.held).containsExactly(order[order.size - 2], order.last())
        advanceMs(100)
        val next = (order.last() + 1) % 6
        short(next)
        assertThat(lastPlan().breaksRun).isFalse()
        assertThat(lastPlan().heldAfter).containsExactly(next)
        // Một cử chỉ: nhả hai nốt ngắn rồi nhấn làn mới, cùng mốc 1 ms. Android tạo sự kiện nhả trước, nên khi ngón cuối
        // nhả thì bảng mã ngón được xóa và làn mới nhận mã 0: lượt mới bắt đầu ngay trong cử chỉ này.
        assertThat(lastPlan().changes()).containsExactly(
            PlannedChange(order[order.size - 2], down = false, offsetMs = 1),
            PlannedChange(order.last(), down = false, offsetMs = 1),
            PlannedChange(next, down = true, offsetMs = 1),
        ).inOrder()
        assertThat(sentEvents().last().newPressesInRun).isEqualTo(1)
        assertThat(eventsOf<ControllerEvent.EarlyRelease>().last())
            .isEqualTo(ControllerEvent.EarlyRelease(now, mapOf(order[order.size - 2] to 200L, order.last() to 100L)))
    }

    @Test fun `after a cap break the run counts on from the two fingers it pressed`() {
        var held = fillRun()
        advanceMs(100)
        short(2)
        assertThat(sentEvents().last().newPressesInRun).isEqualTo(2)
        held = 2
        val afterBreak = sentEvents().size
        var lane = 3
        while (sentEvents().last().newPressesInRun < MAX_NEW_PRESSES_PER_RUN) {
            advanceMs(100)
            controller.apply(pressed = setOf(lane), released = setOf(held), short = setOf(lane))
            held = lane
            lane = if (lane == 5) 1 else lane + 1
        }
        assertThat(sentEvents().drop(afterBreak).none { it.plan.breaksRun }).isTrue()
        assertThat(sentEvents().size - afterBreak).isEqualTo(MAX_NEW_PRESSES_PER_RUN - 2)
    }

    @Test fun `at the cap, a press in the same gesture as the last finger lifting needs no break`() {
        val held = fillRun()
        advanceMs(100)
        controller.apply(pressed = setOf(2), released = setOf(0, held))
        assertThat(lastPlan().breaksRun).isFalse()
        assertThat(sentEvents().last().newPressesInRun).isEqualTo(1)
    }

    @Test fun `new presses are counted while some lane stays held, releases do not lower the count`() {
        controller.press(0)
        complete()
        controller.press(1)
        controller.release(1)
        controller.apply(setOf(2, 3), emptySet())
        assertThat(sentEvents().map { it.newPressesInRun }).containsExactly(1, 2, 2, 4).inOrder()
    }

    @Test fun `a result reported from inside dispatch is handled after dispatch returns`() {
        dispatcher.onDispatch = { id -> controller.onGestureResult(id, GestureOutcome.CANCELLED) }
        controller.press(0)
        assertThat(controller.held).isEmpty()
        assertThat(events.map { it::class }).containsExactly(
            ControllerEvent.Sent::class, ControllerEvent.Result::class, ControllerEvent.Reset::class,
        ).inOrder()
    }

    @Test fun `unknown gesture ids are ignored`() {
        controller.press(0)
        controller.onGestureResult(999, GestureOutcome.CANCELLED)
        assertThat(controller.held).containsExactly(0)
    }

    @Test fun `ids increase by one per gesture`() {
        controller.press(0)
        controller.press(1)
        controller.press(2)
        assertThat(dispatcher.sent.map { it.first }).containsExactly(1L, 2L, 3L).inOrder()
    }

    @Test fun `lane indexes and lane counts are checked`() {
        assertThrows(IllegalArgumentException::class.java) { controller.press(6) }
        assertThrows(IllegalArgumentException::class.java) { controller.release(-1) }
        assertThrows(IllegalArgumentException::class.java) {
            MultiLaneTouchController((0..6).map { LanePoint(0f, 0f) }, dispatcher, { 0 }, timer)
        }
        assertThrows(IllegalArgumentException::class.java) {
            MultiLaneTouchController(emptyList(), dispatcher, { 0 }, timer)
        }
    }

    @Test fun `pressing and releasing the same lane in one batch is refused`() {
        assertThrows(IllegalArgumentException::class.java) { controller.apply(setOf(1), setOf(1)) }
    }
}

private const val MS = 1_000_000L
