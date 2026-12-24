package io.github.ireinamaid150700.skiptale.core.touchtest

import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import io.github.ireinamaid150700.skiptale.core.touch.ControllerEvent
import io.github.ireinamaid150700.skiptale.core.touch.GestureOutcome
import io.github.ireinamaid150700.skiptale.core.touch.LaneChange
import io.github.ireinamaid150700.skiptale.core.touch.MAX_NEW_PRESSES_PER_RUN
import io.github.ireinamaid150700.skiptale.core.touch.MultiLaneTouchController
import io.github.ireinamaid150700.skiptale.core.touch.PlannedChange
import io.github.ireinamaid150700.skiptale.core.touch.PressKind
import io.github.ireinamaid150700.skiptale.core.touch.batchChanges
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

/**
 * Bài 3 có cử chỉ ngắt lúc chạm trần: làn 0 giữ 0..2000; làn 2 nốt ngắn 900..950 (bị nhả sớm); làn 4 nốt ngắn 930..980,
 * nhấn lúc đang giữ làn 0 và làn 2 nên bộ điều khiển ngắt lượt ở 930.
 */
private val CEILING_GAME = Scenario(
    TouchTestPart.GAME, 1,
    listOf(
        LaneChange(0, 0, true, PressKind.HOLD), LaneChange(900, 2, true, PressKind.SHORT), LaneChange(930, 4, true, PressKind.SHORT),
        LaneChange(950, 2, false), LaneChange(980, 4, false), LaneChange(2000, 0, false),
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

    /** Sự kiện hủy của Bài 3 ở [atMs] sau đầu bài, mang cờ [flags]. */
    private fun FakeLog.cancelAt(atMs: Long, flags: Int = 0x820) {
        touches += touches[1].copy(action = TouchAction.CANCEL, flags = flags, eventNanos = g0 + atMs * NS_PER_MS)
    }

    /** Dòng UNAVOIDABLE ở [atMs] sau đầu bài với [fingers] ngón trong cửa sổ. */
    private fun unavoidableAt(atMs: Long, fingers: Int? = 3, part: TouchTestPart = TouchTestPart.GAME) =
        RuleRecord(part, g0 + atMs * NS_PER_MS, RuleKind.UNAVOIDABLE, setOf(1), laneMs = mapOf(2 to 10L), fingersInWindow = fingers)

    /** [DodgeSummary] mong đợi của Bài 3 đã chạy; [three] và [fourPlus] là (số lần không né được, số lần bị hủy). */
    private fun expectedDodge(
        status: PartStatus, cancelEvents: Int, unexplained: Int,
        three: Pair<Int, Int> = 0 to 0, fourPlus: Pair<Int, Int> = 0 to 0,
    ) = DodgeSummary(
        status, cancelEvents, unexplained,
        listOf(
            UnavoidableCancels(FingerGroup.THREE, three.first, three.second),
            UnavoidableCancels(FingerGroup.FOUR_PLUS, fourPlus.first, fourPlus.second),
        ),
    )

    /** Chỉ Bài 1 được lên kế hoạch và chạy (Bài 3 không có trong kế hoạch). */
    private fun tapsOnlyReport(): Pair<FakeLog, TouchTestReport> {
        val taps = FakeLog(GENERATED_TAPS, g0)
        val report = TouchTestScorer.score(
            TouchTestInput(
                LANE_POINTS, mapOf(TouchTestPart.TAPS to GENERATED_TAPS), taps.gestures, taps.touches, emptyList(),
                mapOf(TouchTestPart.TAPS to g0), emptyMap(), true,
            ),
        )
        return taps to report
    }

    /** Bài 3 được lên kế hoạch nhưng không có cử chỉ nào. */
    private fun gameNotRunReport() = TouchTestScorer.score(
        TouchTestInput(
            LANE_POINTS, mapOf(TouchTestPart.GAME to SMALL_GAME), emptyList(), emptyList(), emptyList(),
            emptyMap(), emptyMap(), true,
        ),
    )

    private fun TouchTestReport.status(code: CriterionCode) = criteria.single { it.code == code }.status

    @Test fun `a cancel event without an unavoidable record fails the unexplained cancel criterion and counts as system cancel`() {
        val log = FakeLog(SMALL_GAME, g0)
        log.cancelAt(600)
        val r = score(log)
        assertThat(r.failedCriteria.map { it.code }).contains(CriterionCode.GAME_UNEXPLAINED_CANCELS)
        assertThat(r.measured(CriterionCode.GAME_UNEXPLAINED_CANCELS)).isEqualTo(1.0)
        assertThat(r.measured(CriterionCode.GAME_CANCEL_EVENTS)).isEqualTo(1.0)
        assertThat(r.status(CriterionCode.GAME_CANCEL_EVENTS)).isEqualTo(CriterionStatus.INFO)
        assertThat(r.systemCanceledEvents).isEqualTo(1)
        assertThat(r.measured(CriterionCode.GAME_CANCEL_EVENTS_PER_MINUTE)).isWithin(1e-9).of(1 / (endAfterMs / 60_000.0))
    }

    /** Cử chỉ nhấn làn 1 (100 ms) của [SMALL_GAME] bị hủy, `onCancelled` tới lúc [resultMs] sau đầu bài. */
    private fun FakeLog.cancelGestureAt(resultMs: Long) {
        gestures[1] = gestures[1].copy(outcome = GestureOutcome.CANCELLED, resultNanos = g0 + resultMs * NS_PER_MS)
    }

    @Test fun `a cancelled gesture without an explanation fails part three and is still counted for reference`() {
        val log = FakeLog(SMALL_GAME, g0)
        log.gestures[1] = log.gestures[1].copy(outcome = GestureOutcome.CANCELLED)
        val r = score(log)
        assertThat(r.measured(CriterionCode.GAME_UNEXPLAINED_CANCELLED_GESTURES)).isEqualTo(1.0)
        assertThat(r.status(CriterionCode.GAME_UNEXPLAINED_CANCELLED_GESTURES)).isEqualTo(CriterionStatus.FAILED)
        assertThat(r.measured(CriterionCode.GAME_CANCELLED_GESTURES)).isEqualTo(1.0)
        assertThat(r.status(CriterionCode.GAME_CANCELLED_GESTURES)).isEqualTo(CriterionStatus.INFO)
        assertThat(r.partStatus[TouchTestPart.GAME]).isEqualTo(PartStatus.FAILED)
        assertThat(r.verdict).isEqualTo(Verdict.FAILED)
    }

    @Test fun `a cancelled gesture with an unavoidable record in the 50 ms before does not fail part three`() {
        val log = FakeLog(SMALL_GAME, g0)
        log.cancelGestureAt(140)
        val r = score(log, listOf(unavoidableAt(100)))
        assertThat(r.measured(CriterionCode.GAME_UNEXPLAINED_CANCELLED_GESTURES)).isEqualTo(0.0)
        assertThat(r.status(CriterionCode.GAME_UNEXPLAINED_CANCELLED_GESTURES)).isEqualTo(CriterionStatus.PASSED)
        assertThat(r.measured(CriterionCode.GAME_CANCELLED_GESTURES)).isEqualTo(1.0)
        assertThat(r.partStatus[TouchTestPart.GAME]).isEqualTo(PartStatus.PASSED)
    }

    @Test fun `an unavoidable record 60 ms before the cancelled gesture does not explain it`() {
        val log = FakeLog(SMALL_GAME, g0)
        log.cancelGestureAt(160)
        val r = score(log, listOf(unavoidableAt(100)))
        assertThat(r.measured(CriterionCode.GAME_UNEXPLAINED_CANCELLED_GESTURES)).isEqualTo(1.0)
        assertThat(r.partStatus[TouchTestPart.GAME]).isEqualTo(PartStatus.FAILED)
    }

    @Test fun `a cancelled gesture 45 ms after an explained cancel event is explained by it`() {
        val log = FakeLog(SMALL_GAME, g0)
        log.cancelAt(130)
        log.cancelGestureAt(175)
        // Dòng UNAVOIDABLE cách onCancelled 75 ms, quá xa; sự kiện hủy lúc 130 có nó 30 ms trước nên đã giải thích.
        val r = score(log, listOf(unavoidableAt(100)))
        assertThat(r.measured(CriterionCode.GAME_UNEXPLAINED_CANCELS)).isEqualTo(0.0)
        assertThat(r.measured(CriterionCode.GAME_UNEXPLAINED_CANCELLED_GESTURES)).isEqualTo(0.0)
        assertThat(r.partStatus[TouchTestPart.GAME]).isEqualTo(PartStatus.PASSED)
    }

    @Test fun `an unexplained cancel event does not explain the cancelled gesture after it`() {
        val log = FakeLog(SMALL_GAME, g0)
        log.cancelAt(130)
        log.cancelGestureAt(175)
        val r = score(log)
        assertThat(r.measured(CriterionCode.GAME_UNEXPLAINED_CANCELS)).isEqualTo(1.0)
        assertThat(r.measured(CriterionCode.GAME_UNEXPLAINED_CANCELLED_GESTURES)).isEqualTo(1.0)
    }

    @Test fun `a rejected gesture fails part three`() {
        val log = FakeLog(SMALL_GAME, g0)
        log.gestures[1] = log.gestures[1].copy(outcome = GestureOutcome.REJECTED)
        val r = score(log)
        assertThat(r.measured(CriterionCode.GAME_REJECTED_GESTURES)).isEqualTo(1.0)
        assertThat(r.status(CriterionCode.GAME_REJECTED_GESTURES)).isEqualTo(CriterionStatus.FAILED)
        assertThat(r.measured(CriterionCode.GAME_CANCELLED_GESTURES)).isEqualTo(0.0)
        assertThat(r.partStatus[TouchTestPart.GAME]).isEqualTo(PartStatus.FAILED)
    }

    @Test fun `a cancel event right after an unavoidable record is explained and part three passes`() {
        val log = FakeLog(SMALL_GAME, g0)
        log.cancelAt(610)
        val r = score(log, listOf(unavoidableAt(600)))
        assertThat(r.measured(CriterionCode.GAME_UNEXPLAINED_CANCELS)).isEqualTo(0.0)
        assertThat(r.status(CriterionCode.GAME_UNEXPLAINED_CANCELS)).isEqualTo(CriterionStatus.PASSED)
        assertThat(r.measured(CriterionCode.GAME_CANCEL_EVENTS)).isEqualTo(1.0)
        assertThat(r.status(CriterionCode.GAME_CANCEL_EVENTS)).isEqualTo(CriterionStatus.INFO)
        assertThat(r.partStatus[TouchTestPart.GAME]).isEqualTo(PartStatus.PASSED)
        assertThat(r.dodge).isEqualTo(expectedDodge(PartStatus.PASSED, 1, 0, three = 1 to 1))
        assertThat(r.systemCanceledEvents).isEqualTo(1)
        assertThat(r.systemCancelsWithoutUnavoidable).isEqualTo(0)
    }

    @Test fun `a cancel event 60 ms after the unavoidable record is unexplained and fails part three`() {
        val log = FakeLog(SMALL_GAME, g0)
        log.cancelAt(660)
        val r = score(log, listOf(unavoidableAt(600)))
        assertThat(r.measured(CriterionCode.GAME_UNEXPLAINED_CANCELS)).isEqualTo(1.0)
        assertThat(r.partStatus[TouchTestPart.GAME]).isEqualTo(PartStatus.FAILED)
        assertThat(r.dodge).isEqualTo(expectedDodge(PartStatus.FAILED, 1, 1, three = 1 to 0))
    }

    @Test fun `an unavoidable record of part two does not explain a part three cancel event`() {
        val log = FakeLog(SMALL_GAME, g0)
        log.cancelAt(610)
        val r = score(log, listOf(unavoidableAt(600, part = TouchTestPart.RANDOM)))
        assertThat(r.measured(CriterionCode.GAME_UNEXPLAINED_CANCELS)).isEqualTo(1.0)
        assertThat(r.partStatus[TouchTestPart.GAME]).isEqualTo(PartStatus.FAILED)
    }

    @Test fun `a cancel event without the system flag is still explained by an unavoidable record 10 ms before`() {
        val log = FakeLog(SMALL_GAME, g0)
        log.cancelAt(610, flags = 0)
        val r = score(log, listOf(unavoidableAt(600)))
        assertThat(r.measured(CriterionCode.GAME_UNEXPLAINED_CANCELS)).isEqualTo(0.0)
        assertThat(r.dodge).isEqualTo(expectedDodge(PartStatus.PASSED, 1, 0, three = 1 to 1))
    }

    @Test fun `a cancel event without the system flag and without an unavoidable record is unexplained`() {
        val log = FakeLog(SMALL_GAME, g0)
        log.cancelAt(610, flags = 0)
        assertThat(score(log).dodge).isEqualTo(expectedDodge(PartStatus.FAILED, 1, 1))
    }

    @Test fun `pointer id 10 fails part three and 9 passes`() {
        fun withPointer(id: Int): TouchTestReport {
            val log = FakeLog(SMALL_GAME, g0)
            log.touches[1] = log.touches[1].copy(pointerId = id)
            return score(log)
        }
        assertThat(withPointer(9).measured(CriterionCode.GAME_MAX_APP_POINTER_ID)).isEqualTo(9.0)
        assertThat(withPointer(9).partStatus[TouchTestPart.GAME]).isEqualTo(PartStatus.PASSED)
        assertThat(withPointer(10).measured(CriterionCode.GAME_MAX_APP_POINTER_ID)).isEqualTo(10.0)
        assertThat(withPointer(10).status(CriterionCode.GAME_MAX_APP_POINTER_ID)).isEqualTo(CriterionStatus.FAILED)
        assertThat(withPointer(10).partStatus[TouchTestPart.GAME]).isEqualTo(PartStatus.FAILED)
    }

    @Test fun `a hand touch with a high pointer id does not count toward the app pointer id`() {
        val log = FakeLog(SMALL_GAME, g0)
        log.touches += log.touches[1].copy(pointerId = 12, toolType = TOOL_TYPE_FINGER, eventNanos = g0 + 700 * NS_PER_MS)
        // Mã ngón lớn nhất của các cú chạm app gửi trong SMALL_GAME là 2; cú chạm tay mã 12 không được tính.
        assertThat(score(log).measured(CriterionCode.GAME_MAX_APP_POINTER_ID)).isEqualTo(2.0)
        assertThat(score(log).status(CriterionCode.GAME_MAX_APP_POINTER_ID)).isEqualTo(CriterionStatus.PASSED)
    }

    @Test fun `the csv has the dodge row before the verdict`() {
        val log = FakeLog(SMALL_GAME, g0)
        log.cancelAt(660)
        val rules = listOf(unavoidableAt(600))
        val sb = StringBuilder()
        writeTouchTestCsv(sb, emptyList(), emptyList(), log.gestures, log.touches, emptyList(), score(log, rules), rules)
        val rows = sb.toString().split('\n').filter { it.isNotEmpty() }
        assertThat(rows.filter { it.startsWith("dodge,") }).containsExactly("dodge,FAILED,1,1")
        assertThat(rows.indexOfFirst { it.startsWith("dodge,") }).isLessThan(rows.indexOfFirst { it.startsWith("verdict,") })
    }

    @Test fun `the csv has no dodge row when part three is not planned`() {
        val (taps, report) = tapsOnlyReport()
        val sb = StringBuilder()
        writeTouchTestCsv(sb, emptyList(), emptyList(), taps.gestures, taps.touches, emptyList(), report)
        assertThat(sb.toString()).doesNotContain("\ndodge,")
    }

    private val fingerRules = listOf(
        unavoidableAt(100, 3), unavoidableAt(300, 3), unavoidableAt(500, 4), unavoidableAt(700, 5),
        unavoidableAt(800, 2), unavoidableAt(900, null),
    )

    @Test fun `cancel rates after an unavoidable press are grouped by finger count`() {
        val log = FakeLog(SMALL_GAME, g0)
        log.cancelAt(120)
        log.cancelAt(505)
        log.cancelAt(770)
        val r = score(log, fingerRules)
        assertThat(r.dodge!!.unavoidableCancels).containsExactly(
            UnavoidableCancels(FingerGroup.THREE, 2, 1), UnavoidableCancels(FingerGroup.FOUR_PLUS, 2, 1),
        ).inOrder()
    }

    @Test fun `one cancel event inside the window of two unavoidable presses cancels both`() {
        val log = FakeLog(SMALL_GAME, g0)
        log.cancelAt(130)
        val r = score(log, listOf(unavoidableAt(100, 3), unavoidableAt(120, 3)))
        assertThat(r.dodge!!.unavoidableCancels[0]).isEqualTo(UnavoidableCancels(FingerGroup.THREE, 2, 2))
    }

    @Test fun `a cancel event before the unavoidable press does not count for it`() {
        val log = FakeLog(SMALL_GAME, g0)
        log.cancelAt(90)
        val r = score(log, listOf(unavoidableAt(100, 3)))
        assertThat(r.dodge!!.unavoidableCancels[0]).isEqualTo(UnavoidableCancels(FingerGroup.THREE, 1, 0))
    }

    @Test fun `both finger groups are listed even without records and the list is empty when part three did not run`() {
        assertThat(score(FakeLog(SMALL_GAME, g0)).dodge!!.unavoidableCancels).containsExactly(
            UnavoidableCancels(FingerGroup.THREE, 0, 0), UnavoidableCancels(FingerGroup.FOUR_PLUS, 0, 0),
        ).inOrder()
        assertThat(gameNotRunReport().dodge!!.unavoidableCancels).isEmpty()
    }

    @Test fun `the csv has unavoidable_cancels rows after the dodge row`() {
        val log = FakeLog(SMALL_GAME, g0)
        log.cancelAt(120)
        log.cancelAt(505)
        val sb = StringBuilder()
        writeTouchTestCsv(sb, emptyList(), emptyList(), log.gestures, log.touches, emptyList(), score(log, fingerRules), fingerRules)
        val rows = sb.toString().split('\n').filter { it.isNotEmpty() }
        val dodge = rows.indexOfFirst { it.startsWith("dodge,") }
        assertThat(rows.subList(dodge + 1, dodge + 3)).containsExactly(
            "unavoidable_cancels,THREE,2,1", "unavoidable_cancels,FOUR_PLUS,2,1",
        ).inOrder()
        assertThat(rows[dodge + 3]).startsWith("verdict,")
    }

    /** Bài 3 dài hơn nhưng màn thử dừng ở 1500 ms: hai nốt cuối (3000 và 3200 ms) chưa chạy tới. */
    private val LONG_GAME = Scenario(
        TouchTestPart.GAME, 1,
        listOf(
            LaneChange(100, 1, true, PressKind.SHORT), LaneChange(150, 1, false),
            LaneChange(500, 2, true, PressKind.SHORT), LaneChange(550, 2, false),
            LaneChange(1000, 2, true, PressKind.HOLD), LaneChange(1300, 2, false),
            LaneChange(3000, 3, true, PressKind.SHORT), LaneChange(3050, 3, false),
        ),
    )

    private fun stoppedScore(full: Scenario, ranMs: Long, stopMs: Long, edit: (FakeLog) -> Unit = {}): TouchTestReport {
        val ran = Scenario(full.part, full.seed, full.changes.filter { it.atMs <= ranMs })
        val log = FakeLog(ran, g0).also(edit)
        return TouchTestScorer.score(
            TouchTestInput(
                LANE_POINTS, mapOf(full.part to full), log.gestures, log.touches, emptyList(),
                mapOf(full.part to g0), mapOf(full.part to g0 + stopMs * NS_PER_MS), true,
            ),
        )
    }

    @Test fun `a part three stopped midway has no order errors when every press up to the stop was received`() {
        val r = stoppedScore(LONG_GAME, ranMs = 1300, stopMs = 1500)
        assertThat(r.measured(CriterionCode.GAME_ORDER_MATCHES)).isEqualTo(0.0)
    }

    @Test fun `a part three that ran to the end is compared as before`() {
        val whole = stoppedScore(LONG_GAME, ranMs = 3050, stopMs = 3500)
        assertThat(whole.measured(CriterionCode.GAME_ORDER_MATCHES)).isEqualTo(0.0)
        val missing = stoppedScore(LONG_GAME, ranMs = 1300, stopMs = 3500)
        assertThat(missing.measured(CriterionCode.GAME_ORDER_MATCHES)).isEqualTo(2.0)
    }

    @Test fun `a part three press missing before the stop still counts one error`() {
        val r = stoppedScore(LONG_GAME, ranMs = 1300, stopMs = 1500) { it.drop(1) }
        assertThat(r.measured(CriterionCode.GAME_ORDER_MATCHES)).isEqualTo(1.0)
    }

    /** Nốt giữ làn 0 (100..3000 ms) còn giữ lúc dừng ở 1500 ms; lần nhả theo lịch sau mốc dừng, làn 2 chưa chạy tới. */
    private val HELD_AT_STOP_GAME = Scenario(
        TouchTestPart.GAME, 1,
        listOf(
            LaneChange(100, 0, true, PressKind.HOLD), LaneChange(500, 1, true, PressKind.SHORT), LaneChange(550, 1, false),
            LaneChange(3000, 0, false), LaneChange(4000, 2, true, PressKind.SHORT), LaneChange(4050, 2, false),
        ),
    )

    /** Bộ điều khiển nhả mọi làn đang giữ ngay lúc dừng ([stopMs]): thêm UP thật của làn 0. */
    private fun FakeLog.releaseAtStop(stopMs: Long) {
        touches += touches[0].copy(action = TouchAction.UP, eventNanos = g0 + stopMs * NS_PER_MS, handledNanos = g0 + (stopMs + 3) * NS_PER_MS)
    }

    @Test fun `a part three stopped while a hold is held has no order errors when the release arrives at the stop`() {
        val r = stoppedScore(HELD_AT_STOP_GAME, ranMs = 550, stopMs = 1500) { it.releaseAtStop(1500) }
        assertThat(r.measured(CriterionCode.GAME_ORDER_MATCHES)).isEqualTo(0.0)
    }

    @Test fun `a part three stopped while a hold is held counts one error when the release at the stop is missing`() {
        val r = stoppedScore(HELD_AT_STOP_GAME, ranMs = 550, stopMs = 1500)
        assertThat(r.measured(CriterionCode.GAME_ORDER_MATCHES)).isEqualTo(1.0)
    }

    private val LONG_RANDOM = Scenario(
        TouchTestPart.RANDOM, 1,
        listOf(
            LaneChange(0, 0, true), LaneChange(100, 1, true), LaneChange(300, 1, false), LaneChange(400, 0, false),
            LaneChange(1000, 0, true), LaneChange(1200, 0, false), LaneChange(3000, 2, true), LaneChange(3200, 2, false),
        ),
    )

    @Test fun `a part two stopped midway has no order errors when every press up to the stop was received`() {
        assertThat(stoppedScore(LONG_RANDOM, ranMs = 1200, stopMs = 1500).measured(CriterionCode.RANDOM_ORDER_MATCHES)).isEqualTo(0.0)
        assertThat(stoppedScore(LONG_RANDOM, ranMs = 1200, stopMs = 3500).measured(CriterionCode.RANDOM_ORDER_MATCHES)).isEqualTo(2.0)
        assertThat(stoppedScore(LONG_RANDOM, ranMs = 1200, stopMs = 1500) { it.drop(2) }.measured(CriterionCode.RANDOM_ORDER_MATCHES))
            .isEqualTo(1.0)
    }

    @Test fun `dodge is null when part three is not planned`() {
        assertThat(tapsOnlyReport().second.dodge).isNull()
    }

    @Test fun `dodge is not run when part three is planned but has no gestures`() {
        assertThat(gameNotRunReport().dodge!!.status).isEqualTo(PartStatus.NOT_RUN)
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

    /**
     * Log của [CEILING_GAME]: ở lần nhấn làn 4 là một cử chỉ ngắt lượt `[0:U@1, 2:U@1, 0:D@1, 4:D@1]` (nhả nốt ngắn làn 2,
     * nhả rồi nhấn lại nốt giữ làn 0, nhấn làn 4); lần nhả theo lịch của làn 2 không bao giờ được gửi. [rePressLateMs] làm
     * DOWN nhấn lại làn 0 tới trễ so với UP.
     */
    private fun ceilingLog(startNanos: Long, scenario: Scenario = CEILING_GAME, rePressLateMs: Long = 0): FakeLog {
        val log = FakeLog(scenario, startNanos)
        val i = scenario.changes.indexOfFirst { it.lane == 4 && it.down }
        log.gestures[i] = log.gestures[i].copy(
            heldBefore = 2, heldAfter = 2, strokeCount = 4, runBreak = true, newPressesInRun = 3,
            changes = listOf(PlannedChange(0, false, 1), PlannedChange(2, false, 1), PlannedChange(0, true, 1), PlannedChange(4, true, 1)),
        )
        val down4 = log.touches[i]
        fun at(lane: Int, action: TouchAction, pointerCount: Int) =
            down4.copy(action = action, pointerId = lane, lane = lane, x = LANE_POINTS[lane].x, y = LANE_POINTS[lane].y, pointerCount = pointerCount)
        log.touches.removeAt(i)
        log.touches.addAll(
            i,
            listOf(
                at(2, TouchAction.UP, 2), at(0, TouchAction.UP, 1), at(0, TouchAction.DOWN, 1).shifted(rePressLateMs),
                at(4, TouchAction.DOWN, 2),
            ),
        )
        val early = scenario.changes.indexOfFirst { it.lane == 2 && !it.down }
        // Lần nhả theo lịch của làn 2 bị bỏ qua: không có cử chỉ, không có sự kiện (các chỉ số sau i đã dịch thêm 3 sự kiện).
        log.gestures.removeAt(early)
        log.touches.removeAt(early + 3)
        return log
    }

    private val earlyRelease = RuleRecord(TouchTestPart.GAME, g0 + 931 * NS_PER_MS, RuleKind.EARLY_RELEASE, setOf(2), laneMs = mapOf(2 to 31L))

    @Test fun `a ceiling break with an early release of a short note passes when every event arrives`() {
        val r = score(ceilingLog(g0), listOf(earlyRelease), CEILING_GAME)
        assertThat(r.measured(CriterionCode.GAME_ORDER_MATCHES)).isEqualTo(0.0)
        assertThat(r.failedCriteria).isEmpty()
        assertThat(r.measured(CriterionCode.GAME_RUN_BREAKS)).isEqualTo(1.0)
        assertThat(r.measured(CriterionCode.GAME_EARLY_RELEASES)).isEqualTo(1.0)
        assertThat(r.measured(CriterionCode.ANOMALY_UNEXPECTED_DOWN)).isEqualTo(0.0)
    }

    @Test fun `a ceiling break whose held note is pressed again late counts one order error`() {
        val r = score(ceilingLog(g0, rePressLateMs = 5), listOf(earlyRelease), CEILING_GAME)
        assertThat(r.measured(CriterionCode.GAME_ORDER_MATCHES)).isEqualTo(1.0)
        assertThat(r.verdict).isEqualTo(Verdict.FAILED)
    }

    private fun twoPartInput(randomLateMs: Long, gameLateMs: Long): TouchTestInput {
        val r0 = g0 + 100_000_000_000L
        val random = breakLog(r0, reDownLateMs = randomLateMs)
        val game = breakLog(g0, scenario = BREAK_GAME, reDownLateMs = gameLateMs)
        return TouchTestInput(
            LANE_POINTS, mapOf(TouchTestPart.RANDOM to BREAK_RANDOM, TouchTestPart.GAME to BREAK_GAME),
            random.gestures + game.gestures, (random.touches + game.touches).sortedBy { it.eventNanos }, emptyList(),
            mapOf(TouchTestPart.RANDOM to r0, TouchTestPart.GAME to g0),
            mapOf(TouchTestPart.RANDOM to r0 + BREAK_RANDOM_END_AFTER_MS * NS_PER_MS, TouchTestPart.GAME to g0 + endAfterMs * NS_PER_MS),
            true,
        )
    }

    @Test fun `a split break pair of part two is not counted against part three`() {
        val r = TouchTestScorer.score(twoPartInput(randomLateMs = 5, gameLateMs = 0))
        assertThat(r.measured(CriterionCode.RANDOM_ORDER_MATCHES)).isEqualTo(1.0)
        assertThat(r.measured(CriterionCode.GAME_ORDER_MATCHES)).isEqualTo(0.0)
    }

    @Test fun `a split break pair of part three is not counted against part two`() {
        val r = TouchTestScorer.score(twoPartInput(randomLateMs = 0, gameLateMs = 5))
        assertThat(r.measured(CriterionCode.RANDOM_ORDER_MATCHES)).isEqualTo(0.0)
        assertThat(r.measured(CriterionCode.GAME_ORDER_MATCHES)).isEqualTo(1.0)
    }

    @Test fun `without delayed or unavoidable records the maximum criteria have no value`() {
        val r = score(FakeLog(SMALL_GAME, g0))
        assertThat(r.measured(CriterionCode.GAME_MAX_DELAY_MS)).isNull()
        assertThat(r.measured(CriterionCode.GAME_MAX_SHORT_OF_MIN_MS)).isNull()
        assertThat(r.criteria.single { it.code == CriterionCode.GAME_MAX_DELAY_MS }.status).isEqualTo(CriterionStatus.INFO)
    }

    /**
     * Bài 3 cho bóng hủy: làn 0 giữ 0..600; làn 1 nốt ngắn 100..150; làn 2 nốt ngắn 300..350; mọi ngón nhả ở 600; làn 3
     * nốt ngắn 800..850; làn 2 nốt giữ 1000..1300; làn 0 nốt ngắn 1500..1550.
     */
    private val SHADOW_GAME = Scenario(
        TouchTestPart.GAME, 1,
        listOf(
            LaneChange(0, 0, true, PressKind.HOLD), LaneChange(100, 1, true, PressKind.SHORT), LaneChange(150, 1, false),
            LaneChange(300, 2, true, PressKind.SHORT), LaneChange(350, 2, false), LaneChange(600, 0, false),
            LaneChange(800, 3, true, PressKind.SHORT), LaneChange(850, 3, false),
            LaneChange(1000, 2, true, PressKind.HOLD), LaneChange(1300, 2, false),
            LaneChange(1500, 0, true, PressKind.SHORT), LaneChange(1550, 0, false),
        ),
    )

    /**
     * Log của [SHADOW_GAME] có sự kiện hủy của hệ thống lúc 120 ms (đã giải thích bởi [shadowRules]); như trên máy, màn thử
     * không nhận gì nữa tới khi mọi ngón nhả lúc 600 ms (mất nhả làn 1, nốt làn 2 lúc 300 và nhả làn 0).
     */
    private fun shadowLog(): FakeLog {
        val log = FakeLog(SHADOW_GAME, g0)
        val cancel = log.touches[1].copy(action = TouchAction.CANCEL, flags = 0x820, eventNanos = g0 + 120 * NS_PER_MS, handledNanos = g0 + 123 * NS_PER_MS)
        for (i in 5 downTo 2) log.touches.removeAt(i)
        log.touches.add(2, cancel)
        return log
    }

    private val shadowRules = listOf(unavoidableAt(110))

    @Test fun `a note lost in the cancel shadow does not fail part three and is counted as lost in that shadow`() {
        val r = score(shadowLog(), shadowRules, SHADOW_GAME)
        assertThat(r.measured(CriterionCode.GAME_ORDER_MATCHES)).isEqualTo(0.0)
        assertThat(r.partStatus[TouchTestPart.GAME]).isEqualTo(PartStatus.PASSED)
        assertThat(r.measured(CriterionCode.GAME_PRESSES_LOST_IN_SHADOW)).isEqualTo(1.0)
        assertThat(r.status(CriterionCode.GAME_PRESSES_LOST_IN_SHADOW)).isEqualTo(CriterionStatus.INFO)
        assertThat(r.cancelShadows).containsExactly(
            CancelShadow(TouchTestPart.GAME, g0 + 120 * NS_PER_MS, g0 + 600 * NS_PER_MS, cancels = 1, lostPresses = 1),
        )
    }

    @Test fun `a note lost after every finger is released fails part three`() {
        val log = shadowLog()
        log.touches.removeAll { it.lane == 3 } // nốt làn 3 lúc 800 ms, sau khi mọi ngón đã nhả lúc 600 ms
        val r = score(log, shadowRules, SHADOW_GAME)
        assertThat(r.measured(CriterionCode.GAME_ORDER_MATCHES)).isEqualTo(2.0)
        assertThat(r.partStatus[TouchTestPart.GAME]).isEqualTo(PartStatus.FAILED)
    }

    /**
     * Log của [SHADOW_GAME] mà cử chỉ nhấn làn 2 (giờ hẹn 300 ms) bị gửi muộn [lateMs] rồi bị hủy, có dòng UNAVOIDABLE lúc
     * gửi; màn thử mất nốt làn 2 và lần nhả làn 0 lúc 600 ms (như trên máy, tới khi mọi ngón nhả).
     */
    private fun lateCancelledLog(lateMs: Long): Pair<FakeLog, List<RuleRecord>> {
        val log = FakeLog(SHADOW_GAME, g0)
        val sentMs = 300 + lateMs
        log.gestures[3] = log.gestures[3].copy(
            sentNanos = g0 + sentMs * NS_PER_MS, dueNanos = g0 + 300 * NS_PER_MS,
            outcome = GestureOutcome.CANCELLED, resultNanos = g0 + (sentMs + 3) * NS_PER_MS,
        )
        val cancel = log.touches[1].copy(action = TouchAction.CANCEL, flags = 0x820, eventNanos = g0 + (sentMs + 2) * NS_PER_MS)
        for (i in 5 downTo 3) log.touches.removeAt(i)
        log.touches.add(3, cancel)
        return log to listOf(unavoidableAt(sentMs))
    }

    @Test fun `a cancelled gesture sent later than its due time still covers its lost press with the cancel shadow`() {
        for (lateMs in listOf(0L, 50L, 51L, 120L)) {
            val (log, rules) = lateCancelledLog(lateMs)
            val r = score(log, rules, SHADOW_GAME)
            assertWithMessage("late $lateMs ms").that(r.measured(CriterionCode.GAME_ORDER_MATCHES)).isEqualTo(0.0)
            assertWithMessage("late $lateMs ms").that(r.partStatus[TouchTestPart.GAME]).isEqualTo(PartStatus.PASSED)
            assertThat(r.cancelShadows.single().endNanos).isEqualTo(g0 + 600 * NS_PER_MS)
        }
    }

    /**
     * Bài 3 chạm trần khi nốt ngắn còn chưa giữ đủ: làn 0 giữ từ 0 ms; nốt ngắn các làn 1, 2, 3, 4, 5, 1, 2, 3, 4 mỗi
     * 100 ms (nốt trước nhả cùng lô) đưa lượt đủ [MAX_NEW_PRESSES_PER_RUN] lần nhấn ở 900 ms. Lô nhấn làn 5 lúc 910 ms
     * vượt trần khi nốt làn 4 mới giữ 10 ms nên phải đợi rồi ngắt lượt. Mọi ngón nhả lúc 1200 ms; làn 2 nhấn lại lúc 1500.
     */
    private val CAP_WAIT_GAME = Scenario(
        TouchTestPart.GAME, 1,
        buildList {
            add(LaneChange(0, 0, true, PressKind.HOLD))
            val cycle = listOf(1, 2, 3, 4, 5, 1, 2, 3, 4)
            cycle.forEachIndexed { i, lane ->
                val atMs = 100L * (i + 1)
                if (i > 0) add(LaneChange(atMs, cycle[i - 1], false))
                add(LaneChange(atMs, lane, true, PressKind.SHORT))
            }
            add(LaneChange(910, 5, true, PressKind.SHORT))
            add(LaneChange(940, 4, false))
            add(LaneChange(960, 5, false))
            add(LaneChange(1200, 0, false))
            add(LaneChange(1500, 2, true, PressKind.SHORT))
            add(LaneChange(1550, 2, false))
        },
    )

    /**
     * Chạy [scenario] qua bộ điều khiển thật như màn thử: mỗi lô áp trễ [lateMs] ms so với giờ hẹn và mang giờ hẹn theo
     * kịch bản (như TouchTestRun). Cử chỉ ngắt lượt bị hủy 3 ms sau khi gửi; cử chỉ khác hoàn tất sau 1 ms. Trả các cử
     * chỉ ghi như TouchTestRun ghi, và mọi sự kiện của bộ điều khiển.
     */
    private fun runLate(scenario: Scenario, lateMs: Long): Pair<List<GestureRecord>, List<ControllerEvent>> {
        var now = g0
        // Việc chờ chạy theo giờ: hẹn giờ của bộ điều khiển và kết quả cử chỉ báo về.
        val queue = mutableListOf<Pair<Long, () -> Unit>>()
        val events = mutableListOf<ControllerEvent>()
        lateinit var controller: MultiLaneTouchController
        controller = MultiLaneTouchController(
            LANE_POINTS,
            { id, plan ->
                val outcome = if (plan.breaksRun) GestureOutcome.CANCELLED else GestureOutcome.COMPLETED
                queue += (now + (if (plan.breaksRun) 3 else 1) * NS_PER_MS) to { controller.onGestureResult(id, outcome) }
                true
            },
            { now },
            { delayNanos, action -> queue += (now + delayNanos) to action },
            listener = { events += it },
        )
        fun advanceTo(t: Long) {
            while (true) {
                val next = queue.filter { it.first <= t }.minByOrNull { it.first } ?: break
                queue.remove(next)
                now = next.first
                next.second()
            }
            now = t
        }
        for (b in batchChanges(scenario.changes)) {
            advanceTo(g0 + (b.atMs + lateMs) * NS_PER_MS)
            controller.apply(b, dueNanos = g0 + b.atMs * NS_PER_MS)
        }
        advanceTo(now + 100 * NS_PER_MS)
        val gestures = LinkedHashMap<Long, GestureRecord>()
        for (e in events) when (e) {
            is ControllerEvent.Sent -> gestures[e.id] = GestureRecord(
                TouchTestPart.GAME, e.id, e.atNanos, e.heldBefore.size,
                if (e.accepted) e.plan.heldAfter.size else e.heldBefore.size, e.plan.strokes.size, e.plan.changes(),
                outcome = null, resultNanos = null, runBreak = e.plan.breaksRun, newPressesInRun = e.newPressesInRun,
                dueNanos = e.dueNanos,
            )
            is ControllerEvent.Result -> gestures[e.id] = gestures.getValue(e.id).copy(outcome = e.outcome, resultNanos = e.atNanos)
            else -> Unit
        }
        return gestures.values.toList() to events
    }

    @Test fun `a cancelled run break that was late and waited for a short note still covers its lost press with the cancel shadow`() {
        val lateMs = 40L
        val (gestures, events) = runLate(CAP_WAIT_GAME, lateMs)
        // Đúng ca cần ghim: lô nhấn làn 5 (hẹn 910 ms) áp trễ 40 ms, phải đợi nốt làn 4 thêm 20 ms rồi mới gửi cử chỉ ngắt lượt.
        assertThat(events.filterIsInstance<ControllerEvent.Delayed>().map { it.delayMs }).containsExactly(20L)
        val runBreak = gestures.single { it.runBreak }
        assertThat(runBreak.sentNanos).isEqualTo(g0 + 970 * NS_PER_MS)
        assertThat(runBreak.outcome).isEqualTo(GestureOutcome.CANCELLED)
        // Giờ hẹn là giờ theo kịch bản, không phải lúc hết đợi.
        assertThat(runBreak.dueNanos).isEqualTo(g0 + 910 * NS_PER_MS)

        // Màn thử nhận mọi thứ trễ 40 ms; sau sự kiện hủy không nhận gì tới khi mọi ngón nhả lúc 1200 ms (như trên máy).
        val log = FakeLog(CAP_WAIT_GAME, g0)
        log.gestures.clear()
        log.gestures += gestures
        log.touches.replaceAll { it.shifted(lateMs) }
        val k = CAP_WAIT_GAME.changes.indexOf(LaneChange(910, 5, true, PressKind.SHORT))
        for (i in k + 3 downTo k) log.touches.removeAt(i)
        val cancelAt = runBreak.sentNanos + 2 * NS_PER_MS
        val cancel = log.touches[1].copy(action = TouchAction.CANCEL, flags = 0x820, eventNanos = cancelAt, handledNanos = cancelAt + 3 * NS_PER_MS)
        log.touches.add(k, cancel)
        val r = score(log, listOf(unavoidableAt((runBreak.sentNanos - g0) / NS_PER_MS)), CAP_WAIT_GAME)
        assertThat(r.measured(CriterionCode.GAME_ORDER_MATCHES)).isEqualTo(0.0)
        assertThat(r.partStatus[TouchTestPart.GAME]).isEqualTo(PartStatus.PASSED)
        assertThat(r.cancelShadows.single().endNanos).isEqualTo(g0 + 1200 * NS_PER_MS)
    }

    @Test fun `an unavoidable record 49 or 50 ms before the cancelled gesture explains it and 51 ms does not`() {
        fun unexplained(beforeMs: Long): Double? {
            val log = FakeLog(SMALL_GAME, g0)
            log.cancelGestureAt(200)
            return score(log, listOf(unavoidableAt(200 - beforeMs))).measured(CriterionCode.GAME_UNEXPLAINED_CANCELLED_GESTURES)
        }
        assertThat(unexplained(49)).isEqualTo(0.0)
        assertThat(unexplained(50)).isEqualTo(0.0)
        assertThat(unexplained(51)).isEqualTo(1.0)
    }

    @Test fun `an unavoidable record after the cancelled gesture does not explain it`() {
        val log = FakeLog(SMALL_GAME, g0)
        log.cancelGestureAt(140)
        assertThat(score(log, listOf(unavoidableAt(145))).measured(CriterionCode.GAME_UNEXPLAINED_CANCELLED_GESTURES)).isEqualTo(1.0)
    }

    @Test fun `a second cancel inside the shadow of the first joins the same shadow`() {
        val log = shadowLog()
        log.touches += log.touches[2].copy(eventNanos = g0 + 300 * NS_PER_MS, handledNanos = g0 + 303 * NS_PER_MS)
        val r = score(log, shadowRules + unavoidableAt(290), SHADOW_GAME)
        assertThat(r.cancelShadows).containsExactly(
            CancelShadow(TouchTestPart.GAME, g0 + 120 * NS_PER_MS, g0 + 600 * NS_PER_MS, cancels = 2, lostPresses = 1),
        )
        assertThat(r.measured(CriterionCode.GAME_ORDER_MATCHES)).isEqualTo(0.0)
    }

    @Test fun `a cancel shadow of a part stopped while a hold is held ends at the stop`() {
        val r = stoppedScore(HELD_AT_STOP_GAME, ranMs = 550, stopMs = 1500) { log ->
            // Hủy lúc 520 ms: mất lần nhả làn 1 lúc 550; sau lần hủy bộ điều khiển không còn làn nào để nhả lúc dừng.
            log.touches.removeAt(2)
            log.touches += log.touches[1].copy(action = TouchAction.CANCEL, flags = 0x820, eventNanos = g0 + 520 * NS_PER_MS)
        }
        assertThat(r.cancelShadows.single().endNanos).isEqualTo(g0 + 1500 * NS_PER_MS)
        assertThat(r.measured(CriterionCode.GAME_ORDER_MATCHES)).isEqualTo(0.0)
    }

    /** Bài 2: làn 0 giữ 0..400; làn 1 giữ 100..300; làn 0 lại 1000..1200; làn 2 giữ 3000..3200. */
    private val SHADOW_RANDOM = Scenario(
        TouchTestPart.RANDOM, 1,
        listOf(
            LaneChange(0, 0, true), LaneChange(100, 1, true), LaneChange(300, 1, false), LaneChange(400, 0, false),
            LaneChange(1000, 0, true), LaneChange(1200, 0, false), LaneChange(3000, 2, true), LaneChange(3200, 2, false),
        ),
    )

    private fun randomScore(log: FakeLog) = TouchTestScorer.score(
        TouchTestInput(
            LANE_POINTS, mapOf(TouchTestPart.RANDOM to SHADOW_RANDOM), log.gestures, log.touches, emptyList(),
            mapOf(TouchTestPart.RANDOM to g0), mapOf(TouchTestPart.RANDOM to g0 + 3500 * NS_PER_MS), true,
        ),
    )

    /** Log của [SHADOW_RANDOM] có sự kiện hủy của hệ thống ở làn 1 lúc 150 ms; mất lần nhả làn 1 và làn 0 (300, 400 ms). */
    private fun shadowRandomLog(): FakeLog {
        val log = FakeLog(SHADOW_RANDOM, g0)
        val cancel = log.touches[1].copy(action = TouchAction.CANCEL, flags = 0x820, eventNanos = g0 + 150 * NS_PER_MS)
        log.touches.removeAt(3)
        log.touches.removeAt(2)
        log.touches.add(2, cancel)
        return log
    }

    @Test fun `in part two a release lost before every finger lifts after a cancel does not make the next press a wrong order`() {
        // Trước bóng hủy: sự kiện hủy chỉ ghi ở làn 1, nên làn 0 vẫn đợi UP và lần nhấn làn 0 lúc 1000 ms bị tính sai thứ tự.
        val r = randomScore(shadowRandomLog())
        assertThat(r.measured(CriterionCode.RANDOM_ORDER_MATCHES)).isEqualTo(0.0)
        assertThat(r.cancelShadows.single().endNanos).isEqualTo(g0 + 400 * NS_PER_MS)
    }

    @Test fun `in part two a press lost after every finger lifted still counts even when the part had a cancel`() {
        // Trước bóng hủy: có hủy là không so số sự kiện, nên nốt làn 2 mất hẳn lúc 3000 ms không bị đếm.
        val log = shadowRandomLog()
        log.touches.removeAll { it.lane == 2 }
        assertThat(randomScore(log).measured(CriterionCode.RANDOM_ORDER_MATCHES)).isEqualTo(2.0)
    }

    @Test fun `the csv lists each cancel shadow with its lost presses`() {
        val log = shadowLog()
        val sb = StringBuilder()
        writeTouchTestCsv(sb, emptyList(), emptyList(), log.gestures, log.touches, emptyList(), score(log, shadowRules, SHADOW_GAME), shadowRules)
        val rows = sb.toString().split('\n').filter { it.startsWith("cancel_shadow,") }
        assertThat(rows).containsExactly("cancel_shadow,GAME,${g0 + 120 * NS_PER_MS},${g0 + 600 * NS_PER_MS},1,1")
    }
}
