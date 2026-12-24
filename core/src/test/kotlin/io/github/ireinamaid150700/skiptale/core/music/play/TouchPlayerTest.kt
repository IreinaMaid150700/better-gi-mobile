package io.github.ireinamaid150700.skiptale.core.music.play

import com.google.common.truth.Truth.assertThat
import io.github.ireinamaid150700.skiptale.core.touch.ControllerEvent
import io.github.ireinamaid150700.skiptale.core.touch.ControllerTimer
import io.github.ireinamaid150700.skiptale.core.touch.GestureDispatcher
import io.github.ireinamaid150700.skiptale.core.touch.GestureOutcome
import io.github.ireinamaid150700.skiptale.core.touch.GesturePlan
import io.github.ireinamaid150700.skiptale.core.touch.LanePoint
import org.junit.Test

class TouchPlayerTest {

    private val ms = 1_000_000L

    /** Đồng hồ giả, bộ hẹn giờ giả và bộ gửi giả hoàn tất mọi cử chỉ ngay, như máy không bị hủy chạm. */
    private inner class Rig(val misses: MissAttribution = MissAttribution()) {
        var now = 0L
        val events = ArrayList<ControllerEvent>()
        val plans = ArrayList<GesturePlan>()
        private val pending = ArrayList<Long>()
        private val timers = ArrayList<Pair<Long, () -> Unit>>()
        val player = TouchPlayer(
            (0 until 6).map { LanePoint(100f + it * 200f, 900f) },
            GestureDispatcher { id, plan ->
                pending += id
                plans += plan
                true
            },
            { now },
            ControllerTimer { delay, action -> timers += (now + delay) to action },
            misses,
            listener = { events += it },
        )
        private var nextDue: Long? = null

        fun frame(frame: NoteFrame) {
            player.onFrame(frame)
            nextDue = player.runDue(now)
            settle()
        }

        /** Chạy tới [t] như luồng chạm: gọi [TouchPlayer.runDue] đúng giờ nó hẹn. */
        fun runTo(t: Long) {
            while (true) {
                val due = nextDue ?: break
                if (due > t) break
                now = maxOf(now, due)
                nextDue = player.runDue(now)
                settle()
            }
            now = maxOf(now, t)
            settle()
        }

        private fun settle() {
            while (true) {
                val timer = timers.filter { it.first <= now }.minByOrNull { it.first }
                if (timer != null) {
                    timers.remove(timer)
                    timer.second()
                    continue
                }
                val id = pending.removeFirstOrNull() ?: break
                player.gestures.onGestureResult(id, GestureOutcome.COMPLETED)
            }
        }
    }

    private fun playLanA(rig: Rig, until: Long = Long.MAX_VALUE / 2, breakTest: Boolean = false) {
        val engine = NoteEngine(LAN_A_GEOMETRY, breakTest = breakTest)
        for (sample in lanACaptures()) {
            if (sample.timestampNanos > until) break
            rig.runTo(sample.timestampNanos)
            rig.frame(engine.onFrame(sample, offsetMs = 0))
        }
        rig.runTo(minOf(until, Long.MAX_VALUE / 2))
    }

    private fun touch(id: Long, atMs: Long, lane: Int, action: TouchAction, note: Int = id.toInt()) =
        TimedTouch(id, atMs * ms, lane, action, note)

    @Test
    fun `Lan A played through the player presses every press once`() {
        val rig = Rig()
        playLanA(rig)
        assertThat(rig.player.pressesSent).isEqualTo(229)
        val rows = rig.player.rows()
        assertThat(rows).hasSize(259)
        assertThat(rows.mapNotNull { it.press }.map { it.fate }.toSet()).containsExactly(TouchFate.SENT)
        assertThat(rig.player.gestures.held).isEmpty()
    }

    @Test
    fun `the break test of Lan A goes through breakRun of the play and sends at least 10 run breaks`() {
        val rig = Rig()
        playLanA(rig, breakTest = true)
        val sent = rig.player.breakRecords().filter { it.fate == TouchFate.SENT }
        assertThat(sent.size).isAtLeast(10)
        assertThat(rig.events.filterIsInstance<ControllerEvent.BreakSkipped>()).isEmpty()
        // Mỗi lần ngắt là một cử chỉ ngắt lượt của bộ điều khiển: nhả rồi nhấn lại đúng làn đó, không làn nào khác.
        val breakGestures = rig.events.filterIsInstance<ControllerEvent.Sent>()
            .filter { it.plan.breaksRun && it.heldBefore.size == 1 && it.plan.heldAfter == it.heldBefore }
        assertThat(breakGestures.size).isAtLeast(sent.size)
    }

    @Test
    fun `touches on a lane under the bubble are not sent and are logged as blocked`() {
        val rig = Rig()
        rig.player.blockedLanes = setOf(2)
        playLanA(rig)
        val lanesTouched = rig.plans.flatMap { plan -> plan.strokes.map { it.lane } }.toSet()
        assertThat(lanesTouched).doesNotContain(2)
        val laneTwo = rig.player.rows().filter { it.note.lane == 2 }.mapNotNull { it.press }
        assertThat(laneTwo).isNotEmpty()
        assertThat(laneTwo.map { it.fate }.toSet()).containsExactly(TouchFate.BLOCKED)
        val others = rig.player.rows().filter { it.note.lane != 2 }.mapNotNull { it.press }
        assertThat(others.map { it.fate }.toSet()).containsExactly(TouchFate.SENT)
    }

    @Test
    fun `stop drops what is not sent yet and lifts every finger`() {
        val rig = Rig()
        rig.frame(NoteFrame(duplicate = false, touches = listOf(
            touch(1, 0, 0, TouchAction.PRESS_HOLD),
            touch(2, 2_000, 0, TouchAction.RELEASE, note = 1),
            touch(3, 1_000, 3, TouchAction.PRESS_SHORT),
            touch(4, 1_030, 3, TouchAction.RELEASE, note = 3),
        )))
        rig.runTo(500 * ms)
        assertThat(rig.player.gestures.held).containsExactly(0)
        val sentBefore = rig.plans.size
        rig.player.stop()
        rig.runTo(5_000 * ms)
        assertThat(rig.player.gestures.held).isEmpty()
        // Chỉ thêm đúng cử chỉ nhả lúc dừng, không gửi lệnh nào của làn 3.
        assertThat(rig.plans.size).isEqualTo(sentBefore + 1)
        assertThat(rig.plans.flatMap { p -> p.strokes.map { it.lane } }).doesNotContain(3)
    }

    @Test
    fun `a miss right after a third finger rule is put on the rule and a later run clears it`() {
        val misses = MissAttribution()
        val rig = Rig(misses)
        rig.frame(NoteFrame(duplicate = false, touches = listOf(
            touch(1, 0, 0, TouchAction.PRESS_HOLD),
            touch(2, 100, 1, TouchAction.PRESS_HOLD),
            touch(3, 200, 2, TouchAction.PRESS_HOLD),
            touch(4, 600, 0, TouchAction.RELEASE, note = 1),
            touch(5, 600, 1, TouchAction.RELEASE, note = 2),
            touch(6, 600, 2, TouchAction.RELEASE, note = 3),
            touch(7, 1_000, 4, TouchAction.PRESS_SHORT),
            touch(8, 1_030, 4, TouchAction.RELEASE, note = 7),
        )))
        rig.runTo(2_000 * ms)
        val rule = rig.events.filterIsInstance<ControllerEvent.Unavoidable>().single()
        val near = misses.attribute(rule.atNanos + 150 * ms)
        assertThat(near.cause).isEqualTo(MissCause.MAYBE_SYSTEM_CANCEL)
        assertThat(near.rule).isEqualTo(RiskKind.UNAVOIDABLE)
        // Lần nhấn ở 1000 ms bắt đầu lượt mới sau khi cả ba ngón đã nhả.
        assertThat(misses.attribute(1_200 * ms).cause).isEqualTo(MissCause.TIMING_OR_READING)
    }
}
