package io.github.ireinamaid150700.skiptale.core.music.play

import com.google.common.truth.Truth.assertThat
import io.github.ireinamaid150700.skiptale.core.music.play.TouchAction.BREAK_RUN
import io.github.ireinamaid150700.skiptale.core.music.play.TouchAction.PRESS_HOLD
import io.github.ireinamaid150700.skiptale.core.music.play.TouchAction.PRESS_SHORT
import io.github.ireinamaid150700.skiptale.core.music.play.TouchAction.RELEASE
import org.junit.Test

class TouchTimelineTest {

    private val ms = 1_000_000L
    private var nextId = 1L

    private fun t(atMs: Long, lane: Int, action: TouchAction, note: Int = 0) = TimedTouch(nextId++, atMs * ms, lane, action, note)

    private fun batch(d: DueTouch) = d as DueTouch.Batch

    @Test
    fun `nothing comes out before its time and the next time is the earliest touch`() {
        val line = TouchTimeline()
        line.add(listOf(t(200, 1, PRESS_SHORT), t(100, 0, PRESS_SHORT)))
        assertThat(line.nextDueNanos()).isEqualTo(100 * ms)
        assertThat(line.takeDue(99 * ms)).isEmpty()
        val due = line.takeDue(100 * ms)
        assertThat(due).hasSize(1)
        assertThat(batch(due[0]).pressed).containsExactly(0)
        assertThat(line.nextDueNanos()).isEqualTo(200 * ms)
    }

    @Test
    fun `touches less than 4 ms apart on different lanes share one batch even if the later one is not due yet`() {
        val line = TouchTimeline()
        line.add(listOf(t(100, 0, PRESS_SHORT), t(103, 2, PRESS_HOLD), t(104, 3, PRESS_SHORT)))
        val due = line.takeDue(100 * ms)
        assertThat(due).hasSize(1)
        val b = batch(due[0])
        assertThat(b.dueNanos).isEqualTo(100 * ms)
        assertThat(b.pressed).containsExactly(0, 2).inOrder()
        assertThat(b.short).containsExactly(0)
        assertThat(line.nextDueNanos()).isEqualTo(104 * ms)
    }

    @Test
    fun `a release and a press of the same lane never share a batch`() {
        val line = TouchTimeline()
        line.add(listOf(t(100, 1, RELEASE), t(101, 1, PRESS_SHORT), t(101, 2, RELEASE)))
        val due = line.takeDue(101 * ms)
        assertThat(due).hasSize(2)
        assertThat(batch(due[0]).released).containsExactly(1, 2).inOrder()
        assertThat(batch(due[0]).pressed).isEmpty()
        assertThat(batch(due[1]).pressed).containsExactly(1)
        assertThat(batch(due[1]).short).containsExactly(1)
    }

    @Test
    fun `a cancelled touch is never sent`() {
        val line = TouchTimeline()
        val press = t(100, 0, PRESS_HOLD)
        val safety = t(4_100, 0, RELEASE)
        val tail = t(700, 0, RELEASE)
        line.add(listOf(press, safety))
        assertThat(line.plannedRelease(0)).isEqualTo(4_100 * ms)
        assertThat(line.cancel(listOf(safety.id))).containsExactly(safety)
        line.add(listOf(tail))
        assertThat(line.plannedRelease(0)).isEqualTo(700 * ms)
        val due = line.takeDue(10_000 * ms)
        assertThat(due.map { batch(it).touches.single() }).containsExactly(press, tail).inOrder()
    }

    @Test
    fun `a run break stands alone`() {
        val line = TouchTimeline()
        val brk = t(101, 0, BREAK_RUN)
        line.add(listOf(t(100, 2, PRESS_SHORT), brk, t(102, 3, PRESS_SHORT)))
        val due = line.takeDue(102 * ms)
        assertThat(due).hasSize(2)
        assertThat(batch(due[0]).pressed).containsExactly(2, 3).inOrder()
        assertThat(due[1]).isEqualTo(DueTouch.Break(101 * ms, brk))
    }

    @Test
    fun `touches on a lane under the bubble are reported and not sent`() {
        val line = TouchTimeline()
        line.blockedLanes = setOf(5)
        val blockedPress = t(100, 5, PRESS_SHORT)
        val blockedRelease = t(130, 5, RELEASE)
        line.add(listOf(t(100, 0, PRESS_SHORT), blockedPress, blockedRelease))
        val due = line.takeDue(200 * ms)
        assertThat(due.filterIsInstance<DueTouch.Blocked>().map { it.touch }).containsExactly(blockedPress, blockedRelease)
        assertThat(due.filterIsInstance<DueTouch.Batch>().single().pressed).containsExactly(0)
    }

    @Test
    fun `clear drops every touch not yet taken`() {
        val line = TouchTimeline()
        line.add(listOf(t(100, 0, PRESS_SHORT), t(130, 0, RELEASE)))
        assertThat(line.clear()).hasSize(2)
        assertThat(line.size).isEqualTo(0)
        assertThat(line.nextDueNanos()).isNull()
        assertThat(line.takeDue(Long.MAX_VALUE)).isEmpty()
    }

    @Test
    fun `the engine schedule for Lan A turns into batches that keep every press and release`() {
        val engine = NoteEngine(LAN_A_GEOMETRY)
        val line = TouchTimeline()
        val batches = ArrayList<DueTouch.Batch>()
        for (sample in lanACaptures()) {
            val frame = engine.onFrame(sample, offsetMs = 0)
            line.cancel(frame.cancel)
            line.add(frame.touches)
            batches += line.takeDue(sample.timestampNanos).filterIsInstance<DueTouch.Batch>()
        }
        batches += line.takeDue(Long.MAX_VALUE).filterIsInstance<DueTouch.Batch>()
        assertThat(batches.sumOf { it.pressed.size }).isEqualTo(229)
        assertThat(batches.sumOf { it.released.size }).isEqualTo(229)
        assertThat(batches.sumOf { it.short.size }).isEqualTo(199)
        // Mỗi làn luân phiên nhấn rồi nhả.
        val held = HashSet<Int>()
        for (b in batches) {
            for (lane in b.released) assertThat(held.remove(lane)).isTrue()
            for (lane in b.pressed) assertThat(held.add(lane)).isTrue()
        }
        assertThat(held).isEmpty()
    }
}
