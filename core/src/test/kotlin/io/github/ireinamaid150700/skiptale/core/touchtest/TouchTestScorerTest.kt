package io.github.ireinamaid150700.skiptale.core.touchtest

import com.google.common.truth.Truth.assertThat
import io.github.ireinamaid150700.skiptale.core.touch.GestureOutcome
import org.junit.Test

class TouchTestScorerTest {
    private val t0 = 1_000_000_000_000L
    private val r0 = t0 + 1_000_000L * MS

    private fun tapsLog(inject: Long = 2, handle: Long = 3) = FakeLog(TAPS, t0, inject, handle)
    private fun randomLog() = FakeLog(SMALL_RANDOM, r0)

    private fun input(
        taps: FakeLog? = tapsLog(),
        random: FakeLog? = randomLog(),
        extraTouches: List<TouchRecord> = emptyList(),
        interruptions: List<Interruption> = emptyList(),
        supported: Boolean = true,
    ) = TouchTestInput(
        LANE_POINTS, TAPS, SMALL_RANDOM,
        (taps?.gestures.orEmpty() + random?.gestures.orEmpty()),
        (taps?.touches.orEmpty() + random?.touches.orEmpty() + extraTouches).sortedBy { it.eventNanos },
        interruptions, supported,
    )

    private fun TouchTestReport.failedCodes() = failedCriteria.map { it.code }
    private fun TouchTestReport.measured(code: CriterionCode) = criteria.single { it.code == code }.measured

    @Test fun `clean log with steady latency passes`() {
        val r = TouchTestScorer.score(input())
        assertThat(r.verdict).isEqualTo(Verdict.PASSED_ON_TEST_SCREEN)
        assertThat(r.failedCriteria).isEmpty()
        assertThat(r.invalidReason).isNull()
        assertThat(r.partStatus.values).containsExactly(PartStatus.PASSED, PartStatus.PASSED)
        assertThat(r.tapLevels.map { it.holdMs to it.received }).containsExactly(30L to 334, 50L to 333, 80L to 333)
        assertThat(r.cancelsPerMinute).isEqualTo(0.0)
    }

    @Test fun `latency subtracts the offset and splits into two segments`() {
        val r = TouchTestScorer.score(input())
        assertThat(r.tapLatency!!.p50Ms).isEqualTo(5.0)
        assertThat(r.tapLatency!!.count).isEqualTo(2000)
        assertThat(r.sendToInject!!.p50Ms).isEqualTo(2.0)
        assertThat(r.injectToHandled!!.p50Ms).isEqualTo(3.0)
        assertThat(r.tapLevels.all { it.latency.p50Ms == 5.0 }).isTrue()
    }

    @Test fun `percentiles are nearest rank`() {
        // 2000 mẫu: 6% chậm hơn 10 ms; p95 là mẫu thứ 1900 nên rơi vào nhóm chậm.
        val log = tapsLog()
        for (i in log.touches.indices) if (i % 16 == 0) log.touches[i] = log.touches[i].let { it.copy(handledNanos = it.handledNanos + 10 * MS) }
        val r = TouchTestScorer.score(input(taps = log))
        assertThat(r.tapLatency!!.p50Ms).isEqualTo(5.0)
        assertThat(r.tapLatency!!.p95Ms).isEqualTo(15.0)
        assertThat(r.tapLatency!!.maxMs).isEqualTo(15.0)
        assertThat(r.measured(CriterionCode.TAPS_SLOW_COUNT)).isEqualTo(0.0)
    }

    @Test fun `p95 minus p50 above 8 ms fails`() {
        val log = tapsLog()
        for (i in log.touches.indices) if (i % 16 == 0) log.touches[i] = log.touches[i].let { it.copy(handledNanos = it.handledNanos + 10 * MS) }
        val r = TouchTestScorer.score(input(taps = log))
        assertThat(r.verdict).isEqualTo(Verdict.FAILED)
        assertThat(r.failedCodes()).containsExactly(CriterionCode.TAPS_P95_MINUS_P50)
        assertThat(r.measured(CriterionCode.TAPS_P95_MINUS_P50)).isEqualTo(10.0)
    }

    @Test fun `p99 minus p50 above 20 ms fails and slow count is reported`() {
        val log = tapsLog()
        for (i in log.touches.indices) if (i % 50 == 0) log.touches[i] = log.touches[i].let { it.copy(handledNanos = it.handledNanos + 60 * MS) }
        val r = TouchTestScorer.score(input(taps = log))
        assertThat(r.failedCodes()).containsExactly(CriterionCode.TAPS_P99_MINUS_P50)
        assertThat(r.measured(CriterionCode.TAPS_SLOW_COUNT)).isEqualTo(40.0)
        assertThat(r.measured(CriterionCode.TAPS_MAX_LATENCY)).isEqualTo(65.0)
        assertThat(r.criteria.single { it.code == CriterionCode.TAPS_SLOW_COUNT }.status).isEqualTo(CriterionStatus.INFO)
    }

    @Test fun `p95 above 40 ms fails`() {
        val r = TouchTestScorer.score(input(taps = tapsLog(inject = 20, handle = 25)))
        assertThat(r.failedCodes()).containsExactly(CriterionCode.TAPS_P95)
        assertThat(r.measured(CriterionCode.TAPS_P95)).isEqualTo(45.0)
    }

    @Test fun `a 30 ms tap that never arrives fails`() {
        val log = tapsLog()
        // Lần nhấn cuối của một làn có mức giữ 30 ms: bỏ cả DOWN và UP của nó để các lần ghép khác không lệch.
        val i = (0 until 6).map { lane -> log.scenario.changes.indexOfLast { it.lane == lane && it.down } }
            .first { idx -> laneEnd(log, idx) == 30L }
        val gone = setOf(log.touches[i], log.touches[i + laneNext(log, i)])
        log.touches.removeAll { it in gone }
        val r = TouchTestScorer.score(input(taps = log))
        assertThat(r.verdict).isEqualTo(Verdict.FAILED)
        assertThat(r.failedCodes()).contains(CriterionCode.TAPS_ALL_RECEIVED)
        assertThat(r.measured(CriterionCode.TAPS_ALL_RECEIVED)).isEqualTo(1.0)
        assertThat(r.tapLevels.single { it.holdMs == 30L }.let { it.expected - it.received }).isEqualTo(1)
    }

    private fun laneNext(log: FakeLog, i: Int): Int {
        val lane = log.scenario.changes[i].lane
        return (1 until log.scenario.changes.size - i).first { log.scenario.changes[i + it].lane == lane }
    }

    private fun laneEnd(log: FakeLog, i: Int): Long = log.scenario.changes[i + laneNext(log, i)].atMs - log.scenario.changes[i].atMs

    // ---- Không hợp lệ

    private fun hand(base: TouchRecord) = base

    private val someEvent get() = tapsLog().touches[100]

    @Test fun `finger tool type makes the run invalid`() {
        val e = someEvent
        val r = TouchTestScorer.score(input(extraTouches = listOf(e.copy(toolType = TOOL_TYPE_FINGER, eventNanos = e.eventNanos + 1))))
        assertThat(r.verdict).isEqualTo(Verdict.INVALID)
        assertThat(r.invalidReason).isEqualTo(InvalidReason.HAND_TOUCH)
        assertThat(r.invalidAtNanos).isEqualTo(e.eventNanos + 1)
    }

    @Test fun `other device id makes the run invalid`() {
        val e = someEvent
        val r = TouchTestScorer.score(input(extraTouches = listOf(e.copy(deviceId = 3))))
        assertThat(r.verdict).isEqualTo(Verdict.INVALID)
        assertThat(r.invalidReason).isEqualTo(InvalidReason.HAND_TOUCH)
    }

    @Test fun `missing accessibility flag is invalid on Android 12 and not before`() {
        val e = someEvent.copy(flags = 0)
        assertThat(TouchTestScorer.score(input(extraTouches = listOf(e))).verdict).isEqualTo(Verdict.INVALID)
        val old = input(
            taps = tapsLog().also { l -> l.touches.replaceAll { it.copy(flags = 0) } },
            random = randomLog().also { l -> l.touches.replaceAll { it.copy(flags = 0) } },
            supported = false,
        )
        assertThat(TouchTestScorer.score(old).verdict).isEqualTo(Verdict.PASSED_ON_TEST_SCREEN)
    }

    @Test fun `gesture cancelled within 100 ms of a hand touch is invalid`() {
        val taps = tapsLog()
        val g = taps.gestures[10]
        taps.gestures[10] = g.copy(outcome = GestureOutcome.CANCELLED, resultNanos = g.sentNanos + 5 * MS)
        val handEvent = taps.touches[10].copy(toolType = TOOL_TYPE_FINGER, eventNanos = g.sentNanos + 100 * MS)
        val r = TouchTestScorer.score(input(taps = taps, extraTouches = listOf(handEvent)))
        assertThat(r.verdict).isEqualTo(Verdict.INVALID)
        assertThat(r.invalidReason).isEqualTo(InvalidReason.HAND_TOUCH)
        // Cử chỉ bị hủy sớm hơn chạm tay nên lý do đầu tiên theo thời gian là lúc bị hủy.
        assertThat(r.invalidAtNanos).isEqualTo(g.sentNanos + 5 * MS)
    }

    @Test fun `interruption is invalid with its reason, first in time wins`() {
        val e = someEvent
        val r = TouchTestScorer.score(
            input(
                extraTouches = listOf(e.copy(toolType = TOOL_TYPE_FINGER)),
                interruptions = listOf(Interruption(InvalidReason.ACCESSIBILITY_OFF, e.eventNanos - 5 * MS)),
            ),
        )
        assertThat(r.verdict).isEqualTo(Verdict.INVALID)
        assertThat(r.invalidReason).isEqualTo(InvalidReason.ACCESSIBILITY_OFF)
        assertThat(r.invalidAtNanos).isEqualTo(e.eventNanos - 5 * MS)
    }

    // ---- Bất thường trên sự kiện Trợ năng

    @Test fun `event more than 20 px off the lane fails`() {
        val taps = tapsLog()
        taps.touches[7] = taps.touches[7].copy(distancePx = 20.5f)
        taps.touches[8] = taps.touches[8].copy(distancePx = 20f)
        val r = TouchTestScorer.score(input(taps = taps))
        assertThat(r.verdict).isEqualTo(Verdict.FAILED)
        assertThat(r.failedCodes()).containsExactly(CriterionCode.ANOMALY_OFF_LANE)
        assertThat(r.measured(CriterionCode.ANOMALY_OFF_LANE)).isEqualTo(1.0)
    }

    @Test fun `more pointers than lanes held by command fails`() {
        val taps = tapsLog()
        taps.touches[6] = taps.touches[6].copy(pointerCount = 2)
        val r = TouchTestScorer.score(input(taps = taps))
        assertThat(r.verdict).isEqualTo(Verdict.FAILED)
        assertThat(r.failedCodes()).containsExactly(CriterionCode.ANOMALY_EXTRA_POINTERS)
    }

    @Test fun `up event counts the lane being released`() {
        // Mọi UP của bài 1 mang pointerCount 1 dù lệnh nhả đã đến hạn; không được tính là thừa.
        assertThat(TouchTestScorer.score(input()).failedCodes()).isEmpty()
    }

    @Test fun `lane touched with no pending press command fails`() {
        val taps = tapsLog()
        val last = taps.touches.last()
        val extra = last.copy(action = TouchAction.DOWN, eventNanos = last.eventNanos + 500 * MS, handledNanos = last.handledNanos + 500 * MS, pointerCount = 1)
        val r = TouchTestScorer.score(input(taps = taps, extraTouches = listOf(extra)))
        assertThat(r.verdict).isEqualTo(Verdict.FAILED)
        assertThat(r.failedCodes()).contains(CriterionCode.ANOMALY_UNEXPECTED_DOWN)
        assertThat(r.measured(CriterionCode.ANOMALY_UNEXPECTED_DOWN)).isEqualTo(1.0)
    }

    // ---- Bài 2

    @Test fun `random cancelled gesture fails and counts per minute`() {
        val random = randomLog()
        random.gestures[5] = random.gestures[5].copy(outcome = GestureOutcome.CANCELLED)
        val r = TouchTestScorer.score(input(random = random))
        assertThat(r.verdict).isEqualTo(Verdict.FAILED)
        assertThat(r.failedCodes()).containsExactly(CriterionCode.RANDOM_NO_CANCELLED_GESTURES)
        // Kịch bản nhỏ dài 1,2 s: 1 lần hủy = 50 lần mỗi phút.
        assertThat(r.cancelsPerMinute).isWithin(1e-9).of(50.0)
    }

    @Test fun `random rejected gesture fails`() {
        val random = randomLog()
        random.gestures[4] = random.gestures[4].copy(outcome = GestureOutcome.REJECTED)
        assertThat(TouchTestScorer.score(input(random = random)).failedCodes())
            .contains(CriterionCode.RANDOM_NO_CANCELLED_GESTURES)
    }

    @Test fun `random CANCEL event fails`() {
        val random = randomLog()
        val e = random.touches[1]
        val cancel = e.copy(action = TouchAction.CANCEL, eventNanos = e.eventNanos + 50 * MS, handledNanos = e.handledNanos + 50 * MS)
        val r = TouchTestScorer.score(input(random = random, extraTouches = listOf(cancel)))
        assertThat(r.failedCodes()).contains(CriterionCode.RANDOM_NO_CANCEL_EVENTS)
        assertThat(r.measured(CriterionCode.RANDOM_NO_CANCEL_EVENTS)).isEqualTo(1.0)
    }

    @Test fun `random missing release fails the order`() {
        val random = randomLog()
        random.touches.removeAt(2) // UP của làn 1
        val r = TouchTestScorer.score(input(random = random))
        assertThat(r.verdict).isEqualTo(Verdict.FAILED)
        assertThat(r.failedCodes()).contains(CriterionCode.RANDOM_ORDER_MATCHES)
    }

    @Test fun `random double press fails the order`() {
        val random = randomLog()
        val e = random.touches[0]
        val dup = e.copy(eventNanos = e.eventNanos + 10 * MS, handledNanos = e.handledNanos + 10 * MS)
        val r = TouchTestScorer.score(input(random = random, extraTouches = listOf(dup)))
        assertThat(r.failedCodes()).contains(CriterionCode.RANDOM_ORDER_MATCHES)
    }

    /** Cử chỉ nhấn làn 1 bị hủy ở 200 ms: hai làn đang giữ mất, lệnh nhả của chúng không bao giờ gửi. */
    private fun cancelledMidway(): FakeLog {
        val random = randomLog()
        random.gestures[1] = random.gestures[1].copy(outcome = GestureOutcome.CANCELLED, resultNanos = r0 + 200 * MS)
        random.gestures.removeAt(3); random.gestures.removeAt(2) // nhả làn 1 rồi làn 0
        random.touches.removeAt(3); random.touches.removeAt(2)
        return random
    }

    @Test fun `after a cancel the held lanes are skipped until their next press`() {
        val r = TouchTestScorer.score(input(random = cancelledMidway()))
        assertThat(r.verdict).isEqualTo(Verdict.FAILED)
        assertThat(r.failedCodes()).containsExactly(CriterionCode.RANDOM_NO_CANCELLED_GESTURES)
    }

    @Test fun `after the skip the lane is compared normally again`() {
        val random = cancelledMidway()
        val last = random.touches.last()
        val dup = last.copy(action = TouchAction.UP, eventNanos = last.eventNanos + 10 * MS, handledNanos = last.handledNanos + 10 * MS, pointerCount = 1)
        val r = TouchTestScorer.score(input(random = random, extraTouches = listOf(dup)))
        assertThat(r.failedCodes()).contains(CriterionCode.RANDOM_ORDER_MATCHES)
    }

    @Test fun `without a cancel a missing release is not skipped`() {
        val random = cancelledMidway()
        random.gestures[1] = random.gestures[1].copy(outcome = GestureOutcome.COMPLETED)
        assertThat(TouchTestScorer.score(input(random = random)).failedCodes()).contains(CriterionCode.RANDOM_ORDER_MATCHES)
    }

    @Test fun `hold deviation is reported from received down to up`() {
        val random = randomLog()
        // UP của làn 0 (lần giữ 400 ms) đến muộn 7 ms.
        random.touches[3] = random.touches[3].let { it.copy(eventNanos = it.eventNanos + 7 * MS, handledNanos = it.handledNanos + 7 * MS) }
        val r = TouchTestScorer.score(input(random = random))
        assertThat(r.verdict).isEqualTo(Verdict.PASSED_ON_TEST_SCREEN)
        assertThat(r.holdDeviation!!.maxMs).isEqualTo(7.0)
        assertThat(r.holdDeviation!!.count).isEqualTo(3)
        assertThat(r.holdDeviation!!.p50Ms).isEqualTo(0.0)
    }

    // ---- Chỉ có bài 1

    @Test fun `only part one run leaves part two not run and cannot pass`() {
        val r = TouchTestScorer.score(input(random = null))
        assertThat(r.partStatus[TouchTestPart.TAPS]).isEqualTo(PartStatus.PASSED)
        assertThat(r.partStatus[TouchTestPart.RANDOM]).isEqualTo(PartStatus.NOT_RUN)
        assertThat(r.verdict).isEqualTo(Verdict.FAILED)
        assertThat(r.failedCriteria).isEmpty()
        assertThat(r.cancelsPerMinute).isNull()
        val rc = r.criteria.filter { it.part == TouchTestPart.RANDOM }
        assertThat(rc.map { it.status }.toSet()).containsExactly(CriterionStatus.NOT_RUN)
    }

    @Test fun `interrupted stop with only part one is invalid`() {
        val r = TouchTestScorer.score(input(random = null, interruptions = listOf(Interruption(InvalidReason.USER_STOPPED, t0 + 5L * MS))))
        assertThat(r.verdict).isEqualTo(Verdict.INVALID)
        assertThat(r.invalidReason).isEqualTo(InvalidReason.USER_STOPPED)
    }

    @Test fun `clean full ten minute random scenario passes`() {
        val scenario = generateRandomScenario()
        val random = FakeLog(scenario, r0)
        val taps = tapsLog()
        val r = TouchTestScorer.score(
            TouchTestInput(LANE_POINTS, TAPS, scenario, taps.gestures + random.gestures,
                (taps.touches + random.touches).sortedBy { it.eventNanos }, emptyList(), true),
        )
        assertThat(r.failedCriteria).isEmpty()
        assertThat(r.verdict).isEqualTo(Verdict.PASSED_ON_TEST_SCREEN)
        assertThat(r.holdDeviation!!.maxMs).isEqualTo(0.0)
    }
}
