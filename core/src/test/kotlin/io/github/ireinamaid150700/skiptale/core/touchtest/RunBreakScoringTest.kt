package io.github.ireinamaid150700.skiptale.core.touchtest

import com.google.common.truth.Truth.assertThat
import io.github.ireinamaid150700.skiptale.core.touch.GestureOutcome
import org.junit.Test

class RunBreakScoringTest {
    private val t0 = 1_000_000_000_000L
    private val r0 = t0 + 1_000_000L * NS_PER_MS

    private fun score(
        random: FakeLog,
        endAfterMs: Long = BREAK_RANDOM_END_AFTER_MS,
        scenario: Scenario = BREAK_RANDOM,
    ): TouchTestReport {
        val taps = FakeLog(GENERATED_TAPS, t0)
        return TouchTestScorer.score(
            TouchTestInput(
                LANE_POINTS, GENERATED_TAPS, scenario, taps.gestures + random.gestures,
                (taps.touches + random.touches).sortedBy { it.eventNanos }, emptyList(),
                mapOf(TouchTestPart.TAPS to t0, TouchTestPart.RANDOM to r0), r0 + endAfterMs * NS_PER_MS, true,
            ),
        )
    }

    private fun TouchTestReport.failedCodes() = failedCriteria.map { it.code }
    private fun TouchTestReport.criterion(code: CriterionCode) = criteria.single { it.code == code }
    private fun TouchTestReport.measured(code: CriterionCode) = criterion(code).measured

    @Test fun `a run break with its UP and DOWN received passes part two`() {
        val r = score(breakLog(r0))
        assertThat(r.failedCriteria).isEmpty()
        assertThat(r.verdict).isEqualTo(Verdict.PASSED_ON_TEST_SCREEN)
        assertThat(r.measured(CriterionCode.ANOMALY_UNEXPECTED_DOWN)).isEqualTo(0.0)
        assertThat(r.measured(CriterionCode.ANOMALY_EXTRA_POINTERS)).isEqualTo(0.0)
        assertThat(r.measured(CriterionCode.RANDOM_ORDER_MATCHES)).isEqualTo(0.0)
    }

    @Test fun `a hold cut in two by the break counts as one hold of the original length`() {
        val r = score(breakLog(r0))
        // Ba lần giữ: làn 0 (2000 ms, từ lần nhấn gốc), làn 1, làn 2.
        val d = r.holdDeviation!!
        assertThat(d.count).isEqualTo(3)
        assertThat(d.maxMs).isAtMost(1.0)
    }

    @Test fun `a lost re-press at the break fails part two`() {
        val r = score(breakLog(r0, dropReDown = true))
        assertThat(r.verdict).isEqualTo(Verdict.FAILED)
        assertThat(r.failedCodes()).contains(CriterionCode.RANDOM_ORDER_MATCHES)
    }

    @Test fun `a lost release at the break fails part two`() {
        val r = score(breakLog(r0, dropReUp = true))
        assertThat(r.verdict).isEqualTo(Verdict.FAILED)
        assertThat(r.failedCodes()).contains(CriterionCode.RANDOM_ORDER_MATCHES)
    }

    @Test fun `breaks per minute is listed for every minute run`() {
        val r = score(breakLog(r0), endAfterMs = 130_000L)
        assertThat(r.runBreaksByMinute).containsExactly(MinuteBreaks(1, 1), MinuteBreaks(2, 0), MinuteBreaks(3, 0)).inOrder()
        assertThat(r.runBreaksPerMinute).isWithin(1e-9).of(1 / (130.0 / 60.0))
        val c = r.criterion(CriterionCode.RANDOM_RUN_BREAKS_PER_MINUTE)
        assertThat(c.status).isEqualTo(CriterionStatus.INFO)
        assertThat(c.unit).isEqualTo(CriterionUnit.PER_MINUTE)
        assertThat(c.part).isEqualTo(TouchTestPart.RANDOM)
    }

    @Test fun `no break gives zero per minute`() {
        val plain = FakeLog(BREAK_RANDOM, r0)
        assertThat(score(plain).runBreaksPerMinute).isEqualTo(0.0)
    }

    @Test fun `max new presses in a run is the largest over all gestures`() {
        val r = score(breakLog(r0, newPresses = 10))
        val c = r.criterion(CriterionCode.RUN_MAX_NEW_PRESSES)
        assertThat(c.measured).isEqualTo(10.0)
        assertThat(c.status).isEqualTo(CriterionStatus.INFO)
        assertThat(c.part).isNull()
        assertThat(score(FakeLog(BREAK_RANDOM, r0)).measured(CriterionCode.RUN_MAX_NEW_PRESSES)).isEqualTo(0.0)
    }

    @Test fun `a re-press arriving 5 ms after the release is a real interruption`() {
        val r = score(breakLog(r0, reDownLateMs = 5))
        assertThat(r.verdict).isEqualTo(Verdict.FAILED)
        assertThat(r.failedCodes()).contains(CriterionCode.RANDOM_ORDER_MATCHES)
    }

    @Test fun `a break with two continuing lanes and Android pointer counts passes`() {
        val r = score(twoLaneBreakLog(r0), scenario = TWO_LANE_BREAK_RANDOM)
        assertThat(r.measured(CriterionCode.ANOMALY_EXTRA_POINTERS)).isEqualTo(0.0)
        assertThat(r.measured(CriterionCode.ANOMALY_UNEXPECTED_DOWN)).isEqualTo(0.0)
        assertThat(r.measured(CriterionCode.RANDOM_ORDER_MATCHES)).isEqualTo(0.0)
        assertThat(r.failedCriteria).isEmpty()
        assertThat(r.verdict).isEqualTo(Verdict.PASSED_ON_TEST_SCREEN)
    }

    @Test fun `a rejected break gesture is not counted`() {
        val log = breakLog(r0)
        val i = log.gestures.indexOfFirst { it.runBreak }
        log.gestures[i] = log.gestures[i].copy(outcome = GestureOutcome.REJECTED)
        val r = score(log)
        assertThat(r.runBreaksByMinute).containsExactly(MinuteBreaks(1, 0))
        assertThat(r.runBreaksPerMinute).isEqualTo(0.0)
    }

    /** Cử chỉ nhả làn 1 (300 ms) bị hủy: bài 2 có hủy, nên bộ chấm không so số sự kiện với kịch bản nữa. */
    private fun withCancel(log: FakeLog): FakeLog {
        val i = BREAK_RANDOM.changes.indexOfFirst { it.lane == 1 && !it.down }
        log.gestures[i] = log.gestures[i].copy(outcome = GestureOutcome.CANCELLED)
        return log
    }

    @Test fun `with a cancel in part two, a re-press arriving after the release is still out of order`() {
        val r = score(withCancel(breakLog(r0, reDownLateMs = 5)))
        assertThat(r.measured(CriterionCode.RANDOM_ORDER_MATCHES)).isEqualTo(1.0)
    }

    @Test fun `with a cancel in part two, a break pair arriving together is still accepted`() {
        val r = score(withCancel(breakLog(r0)))
        assertThat(r.measured(CriterionCode.RANDOM_ORDER_MATCHES)).isEqualTo(0.0)
    }
}
