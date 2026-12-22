package io.github.ireinamaid150700.skiptale.core.touchtest

import com.google.common.truth.Truth.assertThat
import io.github.ireinamaid150700.skiptale.core.touch.GestureOutcome
import io.github.ireinamaid150700.skiptale.core.touch.LaneChange
import io.github.ireinamaid150700.skiptale.core.touch.PressKind
import org.junit.Test

/**
 * Bài 3 nhỏ: làn 0 giữ 0..2000 ms; làn 1 nốt ngắn 100..150; làn 2 nốt ngắn 500..550 rồi nốt giữ 1000..1300.
 */
private val SMALL_GAME = Scenario(
    TouchTestPart.GAME, 1,
    listOf(
        LaneChange(0, 0, true, PressKind.HOLD), LaneChange(100, 1, true, PressKind.SHORT), LaneChange(150, 1, false),
        LaneChange(500, 2, true, PressKind.SHORT), LaneChange(550, 2, false),
        LaneChange(1000, 2, true, PressKind.HOLD), LaneChange(1300, 2, false), LaneChange(2000, 0, false),
    ),
)

/** Như [SMALL_GAME] nhưng làn 2 giữ nốt ngắn ở 1000..1050 sau khi ngắt lượt vì lô nhấn làn 2 chạm trần. */
private val BREAK_GAME = Scenario(
    TouchTestPart.GAME, 1,
    listOf(
        LaneChange(0, 0, true, PressKind.HOLD), LaneChange(100, 1, true, PressKind.SHORT), LaneChange(150, 1, false),
        LaneChange(1000, 2, true, PressKind.SHORT), LaneChange(1050, 2, false), LaneChange(2000, 0, false),
    ),
)

class GameScoringTest {
    private val g0 = 5_000_000_000_000L
    private val endAfterMs = 2_500L

    private fun input(
        log: FakeLog,
        rules: List<RuleRecord> = emptyList(),
        scenario: Scenario = SMALL_GAME,
        extra: Map<TouchTestPart, Scenario> = emptyMap(),
    ) = TouchTestInput(
        LANE_POINTS, mapOf(TouchTestPart.GAME to scenario) + extra, log.gestures, log.touches, emptyList(),
        mapOf(TouchTestPart.GAME to g0), mapOf(TouchTestPart.GAME to g0 + endAfterMs * NS_PER_MS), true, rules,
    )

    private fun score(log: FakeLog, rules: List<RuleRecord> = emptyList(), scenario: Scenario = SMALL_GAME) =
        TouchTestScorer.score(input(log, rules, scenario))

    private fun TouchTestReport.measured(code: CriterionCode) = criteria.single { it.code == code }.measured

    /** Bỏ các lần đổi của [log] ở chỉ số [indexes] (cả cử chỉ lẫn sự kiện, FakeLog ghép 1-1). */
    private fun FakeLog.drop(vararg indexes: Int) {
        for (i in indexes.sortedDescending()) {
            gestures.removeAt(i)
            touches.removeAt(i)
        }
    }

    private fun dropped(lane: Int, atMs: Long) = RuleRecord(
        TouchTestPart.GAME, g0 + atMs * NS_PER_MS, RuleKind.DROPPED, setOf(lane), holds = setOf(0, 3),
    )

    @Test fun `part three passes when every gesture is done and the order matches`() {
        val r = score(FakeLog(SMALL_GAME, g0))
        assertThat(r.failedCriteria).isEmpty()
        assertThat(r.verdict).isEqualTo(Verdict.PASSED_ON_TEST_SCREEN)
        assertThat(r.partStatus).containsExactly(TouchTestPart.GAME, PartStatus.PASSED)
        assertThat(r.measured(CriterionCode.GAME_ORDER_MATCHES)).isEqualTo(0.0)
    }

    @Test fun `running only part three leaves parts one and two out without failing`() {
        val r = score(FakeLog(SMALL_GAME, g0))
        assertThat(r.criteria.mapNotNull { it.part }.toSet()).containsExactly(TouchTestPart.GAME)
        assertThat(r.partStatus).doesNotContainKey(TouchTestPart.TAPS)
        assertThat(r.partStatus).doesNotContainKey(TouchTestPart.RANDOM)
        assertThat(r.criteria.none { it.code == CriterionCode.PART_NOT_RUN }).isTrue()
        assertThat(r.tapLatency).isNull()
        assertThat(r.cancelsPerMinute).isNull()
    }

    @Test fun `a planned part with no gestures still fails a valid run`() {
        val r = TouchTestScorer.score(input(FakeLog(SMALL_GAME, g0), extra = mapOf(TouchTestPart.TAPS to GENERATED_TAPS)))
        assertThat(r.failedCriteria.map { it.code to it.part }).containsExactly(CriterionCode.PART_NOT_RUN to TouchTestPart.TAPS)
        assertThat(r.partStatus[TouchTestPart.TAPS]).isEqualTo(PartStatus.NOT_RUN)
    }

    @Test fun `a dropped press with its record keeps the order and counts and the holds aligned`() {
        val log = FakeLog(SMALL_GAME, g0)
        log.drop(3, 4) // nốt ngắn đầu của làn 2: nhấn và nhả theo lịch không bao giờ được gửi
        val r = score(log, listOf(dropped(2, 500)))
        assertThat(r.measured(CriterionCode.GAME_ORDER_MATCHES)).isEqualTo(0.0)
        assertThat(r.failedCriteria).isEmpty()
        assertThat(r.measured(CriterionCode.GAME_DROPPED)).isEqualTo(1.0)
        // Nốt giữ 300 ms của làn 2 ghép với nốt giữ trong kịch bản, không lệch sang nốt ngắn 50 ms bị bỏ.
        assertThat(r.gameHoldDeviation!!.maxMs).isAtMost(5.0)
    }

    @Test fun `the same missing press without a drop record fails the order`() {
        val log = FakeLog(SMALL_GAME, g0)
        log.drop(3, 4)
        val r = score(log)
        assertThat(r.verdict).isEqualTo(Verdict.FAILED)
        assertThat(r.failedCriteria.map { it.code }).contains(CriterionCode.GAME_ORDER_MATCHES)
    }

    @Test fun `an active run break pair of release then press at the same moment is accepted`() {
        val log = breakLog(g0, scenario = BREAK_GAME)
        val r = score(log, scenario = BREAK_GAME)
        assertThat(r.failedCriteria).isEmpty()
        assertThat(r.measured(CriterionCode.GAME_ORDER_MATCHES)).isEqualTo(0.0)
        assertThat(r.measured(CriterionCode.GAME_RUN_BREAKS)).isEqualTo(1.0)
    }

    @Test fun `an early release is not an order error and the short note is left out of the hold deviation`() {
        val early = Scenario(
            TouchTestPart.GAME, 1,
            SMALL_GAME.changes.map { if (it.lane == 2 && it.atMs == 550L) it.copy(atMs = 530) else it },
        )
        val log = FakeLog(early, g0)
        val rule = RuleRecord(TouchTestPart.GAME, g0 + 530 * NS_PER_MS, RuleKind.EARLY_RELEASE, setOf(2), laneMs = mapOf(2 to 30L))
        val r = score(log, listOf(rule))
        assertThat(r.failedCriteria).isEmpty()
        assertThat(r.measured(CriterionCode.GAME_EARLY_RELEASES)).isEqualTo(1.0)
        // Chỉ hai nốt giữ (làn 0 và làn 2 lúc 1000) có độ lệch; nốt ngắn bị nhả sớm 20 ms thì không.
        assertThat(r.gameHoldDeviation!!.count).isEqualTo(2)
        assertThat(r.gameHoldDeviation!!.maxMs).isAtMost(5.0)
    }

    @Test fun `a cancelled gesture fails the part three cancel criterion`() {
        val log = FakeLog(SMALL_GAME, g0)
        log.gestures[1] = log.gestures[1].copy(outcome = GestureOutcome.CANCELLED)
        val r = score(log)
        assertThat(r.verdict).isEqualTo(Verdict.FAILED)
        assertThat(r.failedCriteria.map { it.code }).contains(CriterionCode.GAME_NO_CANCELLED_GESTURES)
        assertThat(r.partStatus[TouchTestPart.GAME]).isEqualTo(PartStatus.FAILED)
    }

    @Test fun `a cancel event fails the part three cancel event criterion and counts as system cancel`() {
        val log = FakeLog(SMALL_GAME, g0)
        log.touches += log.touches[1].copy(action = TouchAction.CANCEL, flags = 0x820, eventNanos = g0 + 600 * NS_PER_MS)
        val r = score(log)
        assertThat(r.failedCriteria.map { it.code }).contains(CriterionCode.GAME_NO_CANCEL_EVENTS)
        assertThat(r.measured(CriterionCode.GAME_NO_CANCEL_EVENTS)).isEqualTo(1.0)
        assertThat(r.systemCanceledEvents).isEqualTo(1)
        assertThat(r.measured(CriterionCode.GAME_CANCEL_EVENTS_PER_MINUTE)).isWithin(1e-9).of(1 / (endAfterMs / 60_000.0))
    }

    @Test fun `unavoidable and delayed records fill the reference criteria`() {
        val rules = listOf(
            RuleRecord(TouchTestPart.GAME, g0 + 100 * NS_PER_MS, RuleKind.UNAVOIDABLE, setOf(1), laneMs = mapOf(2 to 12L), fingersInWindow = 3),
            RuleRecord(TouchTestPart.GAME, g0 + 200 * NS_PER_MS, RuleKind.UNAVOIDABLE, setOf(1), laneMs = mapOf(2 to 20L, 3 to 7L), fingersInWindow = 3),
            RuleRecord(TouchTestPart.GAME, g0 + 300 * NS_PER_MS, RuleKind.DELAYED, setOf(2), laneMs = mapOf(2 to 18L), delayMs = 18),
            RuleRecord(TouchTestPart.GAME, g0 + 400 * NS_PER_MS, RuleKind.DELAYED, setOf(2), laneMs = mapOf(2 to 25L), delayMs = 25),
        )
        val r = score(FakeLog(SMALL_GAME, g0), rules)
        assertThat(r.measured(CriterionCode.GAME_UNAVOIDABLE)).isEqualTo(2.0)
        assertThat(r.measured(CriterionCode.GAME_DELAYED)).isEqualTo(2.0)
        assertThat(r.measured(CriterionCode.GAME_MAX_DELAY_MS)).isEqualTo(25.0)
        assertThat(r.measured(CriterionCode.GAME_MAX_SHORT_OF_MIN_MS)).isEqualTo(20.0)
        assertThat(r.criteria.single { it.code == CriterionCode.GAME_UNAVOIDABLE }.status).isEqualTo(CriterionStatus.INFO)
        assertThat(r.failedCriteria).isEmpty()
    }

    @Test fun `part two also counts dropped presses and keeps its order`() {
        val r0 = g0
        val log = FakeLog(SMALL_RANDOM, r0)
        log.drop(4, 5) // lần nhấn thứ hai của làn 0 (1000..1200)
        val rule = RuleRecord(TouchTestPart.RANDOM, r0 + 1000 * NS_PER_MS, RuleKind.DROPPED, setOf(0), holds = setOf(1, 2))
        val withRule = TouchTestScorer.score(
            legacyInput(
                LANE_POINTS, GENERATED_TAPS, SMALL_RANDOM, FakeLog(GENERATED_TAPS, g0 - 1_000_000_000_000L).gestures + log.gestures,
                FakeLog(GENERATED_TAPS, g0 - 1_000_000_000_000L).touches + log.touches, emptyList(),
                mapOf(TouchTestPart.TAPS to g0 - 1_000_000_000_000L, TouchTestPart.RANDOM to r0), r0 + SMALL_RANDOM_END_AFTER_MS * NS_PER_MS,
                true, listOf(rule),
            ),
        )
        assertThat(withRule.measured(CriterionCode.RANDOM_ORDER_MATCHES)).isEqualTo(0.0)
        assertThat(withRule.measured(CriterionCode.RANDOM_DROPPED)).isEqualTo(1.0)
        assertThat(withRule.verdict).isEqualTo(Verdict.PASSED_ON_TEST_SCREEN)
    }
}
