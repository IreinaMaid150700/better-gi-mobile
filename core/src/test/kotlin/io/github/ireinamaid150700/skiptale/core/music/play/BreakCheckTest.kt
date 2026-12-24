package io.github.ireinamaid150700.skiptale.core.music.play

import com.google.common.truth.Truth.assertThat
import io.github.ireinamaid150700.skiptale.core.music.MissSignal
import org.junit.Test

class BreakCheckTest {

    private val ms = 1_000_000L

    private fun note(id: Int, lane: Int, kind: NoteKind, arrivalMs: Long) =
        NoteRow(SeenNote(id, lane, kind, arrivalMs * ms, 10, 0.64, kind != NoteKind.TAP, 0, 0), null, null)

    private val rows = listOf(
        note(1, 2, NoteKind.HOLD_HEAD, 1_000),
        note(2, 2, NoteKind.HOLD_TAIL, 1_600),
        note(3, 2, NoteKind.HOLD_HEAD, 2_500),
        note(4, 2, NoteKind.HOLD_TAIL, 3_000),
    )

    private fun breakOf(noteId: Int, atMs: Long, actualMs: Long?) =
        TouchRecord(TimedTouch(9, atMs * ms, 2, TouchAction.BREAK_RUN, noteId), atMs * ms, actualMs?.let { it * ms },
            if (actualMs != null) TouchFate.SENT else TouchFate.HANDED)

    @Test
    fun `misses on the same lane from the break to 200 ms after the tail are counted`() {
        val signals = listOf(
            MissSignal.RedRing(1_250 * ms, 2), // trước lúc ngắt: không tính
            MissSignal.ComboDropped(1_400 * ms, 30, 0),
            MissSignal.RedRing(1_500 * ms, 3), // làn khác
            MissSignal.RedRing(1_700 * ms, 2),
            MissSignal.RedRing(1_900 * ms, 2), // sau đuôi + 200 ms
        )
        val check = checkBreaks(listOf(breakOf(1, 1_290, 1_300)), rows, signals).single()
        assertThat(check.breakAtNanos).isEqualTo(1_300 * ms)
        assertThat(check.tailArrivalNanos).isEqualTo(1_600 * ms)
        assertThat(check.windowEndNanos).isEqualTo(1_800 * ms)
        assertThat(check.redRingsSameLane).isEqualTo(1)
        assertThat(check.comboDrops).isEqualTo(1)
    }

    @Test
    fun `the tail is the next tail on the lane and a break never sent counts from its planned time`() {
        val check = checkBreaks(listOf(breakOf(3, 2_750, null)), rows, listOf(MissSignal.RedRing(2_760 * ms, 2))).single()
        assertThat(check.breakAtNanos).isNull()
        assertThat(check.tailArrivalNanos).isEqualTo(3_000 * ms)
        assertThat(check.redRingsSameLane).isEqualTo(1)
    }

    @Test
    fun `a hold without a tail has no window`() {
        val check = checkBreaks(listOf(breakOf(3, 2_750, 2_750)), rows.take(3), listOf(MissSignal.RedRing(2_800 * ms, 2))).single()
        assertThat(check.tailArrivalNanos).isNull()
        assertThat(check.windowEndNanos).isNull()
        assertThat(check.redRingsSameLane).isEqualTo(0)
    }
}
