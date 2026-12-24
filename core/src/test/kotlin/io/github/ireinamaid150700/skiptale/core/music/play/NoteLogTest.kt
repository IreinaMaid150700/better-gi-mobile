package io.github.ireinamaid150700.skiptale.core.music.play

import com.google.common.truth.Truth.assertThat
import io.github.ireinamaid150700.skiptale.core.touch.ControllerEvent
import io.github.ireinamaid150700.skiptale.core.touch.ControllerTimer
import io.github.ireinamaid150700.skiptale.core.touch.GestureDispatcher
import io.github.ireinamaid150700.skiptale.core.touch.GestureOutcome
import io.github.ireinamaid150700.skiptale.core.touch.GesturePlan
import io.github.ireinamaid150700.skiptale.core.touch.LanePoint
import io.github.ireinamaid150700.skiptale.core.touch.MultiLaneTouchController
import org.junit.Test

class NoteLogTest {

    private val ms = 1_000_000L

    /** Bộ điều khiển thật với bộ gửi giả hoàn tất mọi cử chỉ ngay sau khi lô được áp, như máy không bị hủy chạm. */
    private inner class Rig {
        var now = 0L
        val log = NoteLog()
        val events = ArrayList<ControllerEvent>()
        private val pending = ArrayList<Long>()
        private val timers = ArrayList<Pair<Long, () -> Unit>>()
        private val dispatcher = object : GestureDispatcher {
            override fun dispatch(id: Long, plan: GesturePlan): Boolean {
                pending += id
                return true
            }
        }
        val controller = MultiLaneTouchController(
            (0 until 6).map { LanePoint(100f + it * 200f, 900f) }, dispatcher, { now },
            ControllerTimer { delay, action -> timers += (now + delay) to action },
            listener = { events += it; log.onControllerEvent(it) },
        )
        val line = TouchTimeline()

        fun runTo(t: Long) {
            for (due in line.takeDue(t)) {
                now = maxOf(now, when (due) {
                    is DueTouch.Batch -> due.dueNanos
                    is DueTouch.Break -> due.dueNanos
                    is DueTouch.Blocked -> due.touch.atNanos
                })
                when (due) {
                    is DueTouch.Batch -> {
                        log.onHanded(due.touches, now)
                        controller.apply(due.pressed, due.released, due.short, due.dueNanos)
                    }
                    is DueTouch.Break -> {
                        log.onHanded(listOf(due.touch), now)
                        controller.breakRun(due.touch.lane, due.dueNanos)
                    }
                    is DueTouch.Blocked -> log.onBlocked(due.touch)
                }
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
                controller.onGestureResult(id, GestureOutcome.COMPLETED)
            }
        }
    }

    private fun playLanA(breakTest: Boolean = false): Rig {
        val rig = Rig()
        val engine = NoteEngine(LAN_A_GEOMETRY, breakTest = breakTest)
        for (sample in lanACaptures()) {
            val frame = engine.onFrame(sample, offsetMs = 0)
            frame.notes.forEach(rig.log::onNote)
            rig.log.onCancelled(rig.line.cancel(frame.cancel))
            rig.log.onScheduled(frame.touches)
            rig.line.add(frame.touches)
            rig.runTo(sample.timestampNanos)
        }
        rig.runTo(Long.MAX_VALUE / 2)
        return rig
    }

    @Test
    fun `every press and release of Lan A is matched to a sent gesture`() {
        val rig = playLanA()
        val rows = rig.log.rows()
        assertThat(rows).hasSize(259)
        assertThat(rig.log.pressesSent).isEqualTo(229)
        val presses = rows.mapNotNull { it.press }
        assertThat(presses).hasSize(229)
        assertThat(presses.map { it.fate }.toSet()).containsExactly(TouchFate.SENT)
        // Chạm trong cùng lô có thể đi sớm hơn giờ của nó tới 4 ms (gom lô như Thử chạm).
        presses.forEach { assertThat(it.actualNanos!!).isAtLeast(it.touch.atNanos - 4 * ms) }
        // Mỗi nốt nhấn và mỗi đuôi có lần nhả gửi thật; đầu nốt giữ chỉ còn lần nhả an toàn đã bị hủy.
        for (row in rows) {
            when (row.note.kind) {
                NoteKind.TAP, NoteKind.HOLD_TAIL -> assertThat(row.release!!.fate).isEqualTo(TouchFate.SENT)
                NoteKind.HOLD_HEAD -> assertThat(row.release!!.fate).isEqualTo(TouchFate.CANCELLED)
            }
            assertThat(row.earlyReleaseNanos).isNull()
        }
        val tail = rows.first { it.note.kind == NoteKind.HOLD_TAIL }
        assertThat(tail.press).isNull()
        assertThat(tail.release!!.actualNanos).isNotNull()
    }

    @Test
    fun `run breaks of the break test are matched and do not steal the tail release`() {
        val rig = playLanA(breakTest = true)
        val breaks = rig.log.breakRecords()
        assertThat(breaks.size).isIn(11..16)
        assertThat(breaks.map { it.fate }.toSet()).containsExactly(TouchFate.SENT)
        assertThat(rig.events.filterIsInstance<ControllerEvent.BreakSkipped>()).isEmpty()
        val tails = rig.log.rows().filter { it.note.kind == NoteKind.HOLD_TAIL }
        assertThat(tails.map { it.release!!.fate }.toSet()).containsExactly(TouchFate.SENT)
    }

    @Test
    fun `a release after an early release is ignored and the early release is on the note`() {
        val log = NoteLog()
        val tap = SeenNote(1, 0, NoteKind.TAP, 200 * ms, 10, null, false, 0, 0)
        log.onNote(tap)
        val press = TimedTouch(1, 150 * ms, 0, TouchAction.PRESS_SHORT, 1)
        val release = TimedTouch(2, 180 * ms, 0, TouchAction.RELEASE, 1)
        log.onScheduled(listOf(press, release))
        log.onHanded(listOf(press), 150 * ms)
        val plan = { held: Boolean ->
            GesturePlan(
                listOf(
                    io.github.ireinamaid150700.skiptale.core.touch.StrokePlan(
                        0, LanePoint(0f, 0f), 0, 1, continuesPrevious = !held, willContinue = held,
                    ),
                ),
            )
        }
        log.onControllerEvent(ControllerEvent.Sent(150 * ms, 1, plan(true), emptySet(), true, 1))
        log.onControllerEvent(ControllerEvent.EarlyRelease(170 * ms, mapOf(0 to 20L)))
        log.onControllerEvent(ControllerEvent.Sent(170 * ms, 2, plan(false), setOf(0), true, 1))
        log.onHanded(listOf(release), 180 * ms)
        val row = log.rows().single()
        assertThat(row.press!!.fate).isEqualTo(TouchFate.SENT)
        assertThat(row.release!!.fate).isEqualTo(TouchFate.IGNORED)
        assertThat(row.earlyReleaseNanos).isEqualTo(170 * ms)
    }
}
