package io.github.ireinamaid150700.skiptale.core.touchtest

import com.google.common.truth.Truth.assertThat
import io.github.ireinamaid150700.skiptale.core.touch.GestureOutcome
import io.github.ireinamaid150700.skiptale.core.touch.LaneChange
import io.github.ireinamaid150700.skiptale.core.touch.PlannedChange
import org.junit.Assert.assertThrows
import org.junit.Test

class TouchTestScorerTest {
    private val t0 = 1_000_000_000_000L
    private val r0 = t0 + 1_000_000L * NS_PER_MS

    private fun tapsLog(inject: Long = 2, handle: Long = 3) = FakeLog(GENERATED_TAPS, t0, inject, handle)
    private fun randomLog() = FakeLog(SMALL_RANDOM, r0)

    private fun input(
        taps: FakeLog? = tapsLog(),
        random: FakeLog? = randomLog(),
        extraTouches: List<TouchRecord> = emptyList(),
        interruptions: List<Interruption> = emptyList(),
        supported: Boolean = true,
    ) = legacyInput(
        LANE_POINTS, GENERATED_TAPS, SMALL_RANDOM,
        (taps?.gestures.orEmpty() + random?.gestures.orEmpty()),
        (taps?.touches.orEmpty() + random?.touches.orEmpty() + extraTouches).sortedBy { it.eventNanos },
        interruptions,
        listOfNotNull(taps?.let { TouchTestPart.TAPS to t0 }, random?.let { TouchTestPart.RANDOM to r0 }).toMap(),
        random?.let { r0 + SMALL_RANDOM_END_AFTER_MS * NS_PER_MS },
        supported,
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
        assertThat(r.tapLevels.all { it.press.p50Ms == 5.0 && it.release.p50Ms == 5.0 }).isTrue()
    }

    @Test fun `percentiles are nearest rank`() {
        // 2000 mẫu: 6% chậm hơn 10 ms; p95 là mẫu thứ 1900 nên rơi vào nhóm chậm.
        val log = tapsLog()
        log.delayEvery(16, 0, 10L)
        val r = TouchTestScorer.score(input(taps = log))
        assertThat(r.tapLatency!!.p50Ms).isEqualTo(5.0)
        assertThat(r.tapLatency!!.p95Ms).isEqualTo(15.0)
        assertThat(r.tapPress!!.p95Ms).isEqualTo(15.0)
        assertThat(r.tapRelease!!.p95Ms).isEqualTo(5.0)
        assertThat(r.tapLatency!!.maxMs).isEqualTo(15.0)
        assertThat(r.measured(CriterionCode.TAPS_SLOW_COUNT)).isEqualTo(0.0)
    }

    @Test fun `p95 minus p50 above 8 ms fails`() {
        val log = tapsLog()
        log.delayEvery(16, 0, 10L)
        val r = TouchTestScorer.score(input(taps = log))
        assertThat(r.verdict).isEqualTo(Verdict.FAILED)
        assertThat(r.failedCodes()).containsExactly(CriterionCode.TAPS_PRESS_P95_MINUS_P50)
        assertThat(r.measured(CriterionCode.TAPS_PRESS_P95_MINUS_P50)).isEqualTo(10.0)
    }

    @Test fun `p99 minus p50 above 20 ms fails and slow count is reported`() {
        val log = tapsLog()
        log.delayEvery(50, 0, 60L)
        val r = TouchTestScorer.score(input(taps = log))
        assertThat(r.failedCodes()).containsExactly(CriterionCode.TAPS_PRESS_P99_MINUS_P50)
        assertThat(r.measured(CriterionCode.TAPS_SLOW_COUNT)).isEqualTo(40.0)
        assertThat(r.measured(CriterionCode.TAPS_MAX_LATENCY)).isEqualTo(65.0)
        assertThat(r.criteria.single { it.code == CriterionCode.TAPS_SLOW_COUNT }.status).isEqualTo(CriterionStatus.INFO)
    }

    @Test fun `p95 above 40 ms fails`() {
        val r = TouchTestScorer.score(input(taps = tapsLog(inject = 20, handle = 25)))
        assertThat(r.failedCodes()).containsExactly(CriterionCode.TAPS_PRESS_P95, CriterionCode.TAPS_RELEASE_P95)
        assertThat(r.measured(CriterionCode.TAPS_PRESS_P95)).isEqualTo(45.0)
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

    // ---- Số sự kiện hủy mỗi phút

    @Test fun `cancel events per minute count each event once and split by minute`() {
        val e = randomLog().touches[3].copy(action = TouchAction.CANCEL)
        fun cancelAt(sec: Long, pointer: Int) = e.copy(pointerId = pointer, eventNanos = r0 + sec * 1000 * NS_PER_MS)
        val base = input(extraTouches = listOf(cancelAt(10, 0), cancelAt(10, 1), cancelAt(70, 0), cancelAt(140, 0)))
        val r = TouchTestScorer.score(base.copy(partEndNanos = mapOf(TouchTestPart.RANDOM to r0 + 150_000 * NS_PER_MS)))
        assertThat(r.cancelEventsByMinute.map { it.count }).containsExactly(1, 1, 1).inOrder()
        assertThat(r.cancelEventsByMinute.map { it.minute }).containsExactly(1, 2, 3).inOrder()
        assertThat(r.cancelEventsPerMinute).isWithin(1e-9).of(3 / 2.5)
        assertThat(r.measured(CriterionCode.RANDOM_CANCEL_EVENTS_PER_MINUTE)).isWithin(1e-9).of(3 / 2.5)
        assertThat(r.criteria.single { it.code == CriterionCode.RANDOM_CANCEL_EVENTS_PER_MINUTE }.status).isEqualTo(CriterionStatus.INFO)
    }

    @Test fun `cancel events per minute are empty when part two did not run`() {
        val r = TouchTestScorer.score(input(random = null))
        assertThat(r.cancelEventsPerMinute).isNull()
        assertThat(r.cancelEventsByMinute).isEmpty()
    }

    // ---- Hệ thống giành chạm

    @Test fun `system canceled events count flagged cancels of both parts, once per event`() {
        val tap = tapsLog().touches[3].copy(action = TouchAction.CANCEL, flags = 0x820)
        val rnd = randomLog().touches[3].copy(action = TouchAction.CANCEL, flags = 0x820)
        val plain = rnd.copy(flags = FLAG_IS_ACCESSIBILITY_EVENT, eventNanos = rnd.eventNanos + 5 * NS_PER_MS)
        val r = TouchTestScorer.score(
            input(extraTouches = listOf(tap, tap.copy(pointerId = 1), rnd, rnd.copy(pointerId = 1), rnd.copy(pointerId = 2), plain)),
        )
        assertThat(r.systemCanceledEvents).isEqualTo(2)
    }

    @Test fun `system canceled events outside both parts are not counted`() {
        val e = randomLog().touches[3].copy(action = TouchAction.CANCEL, flags = 0x820, part = null)
        assertThat(TouchTestScorer.score(input(extraTouches = listOf(e))).systemCanceledEvents).isEqualTo(0)
    }

    @Test fun `no system canceled events in a clean run`() {
        assertThat(TouchTestScorer.score(input()).systemCanceledEvents).isEqualTo(0)
    }

    // ---- Không hợp lệ

    private val someEvent get() = tapsLog().touches[100]

    @Test fun `finger tool type makes the run invalid`() {
        val e = someEvent
        val r = TouchTestScorer.score(input(extraTouches = listOf(e.copy(toolType = TOOL_TYPE_FINGER, eventNanos = e.eventNanos + 1))))
        assertThat(r.verdict).isEqualTo(Verdict.INVALID)
        assertThat(r.invalidReason).isEqualTo(InvalidReason.HAND_TOUCH)
        assertThat(r.invalidAtNanos).isEqualTo(e.eventNanos + 1)
    }

    @Test fun `pressing the stop button is user stopped, not hand touch`() {
        val e = someEvent
        val press = e.copy(toolType = TOOL_TYPE_FINGER, action = TouchAction.DOWN, eventNanos = e.eventNanos + 1, handledNanos = e.eventNanos + 2 * NS_PER_MS)
        val move = press.copy(action = TouchAction.MOVE, eventNanos = press.eventNanos + 8 * NS_PER_MS, handledNanos = press.handledNanos + 8 * NS_PER_MS)
        val stopAt = press.handledNanos + NS_PER_MS
        val r = TouchTestScorer.score(
            input(extraTouches = listOf(press, move), interruptions = listOf(Interruption(InvalidReason.USER_STOPPED, stopAt))),
        )
        assertThat(r.verdict).isEqualTo(Verdict.INVALID)
        assertThat(r.invalidReason).isEqualTo(InvalidReason.USER_STOPPED)
        assertThat(r.invalidAtNanos).isEqualTo(stopAt)
    }

    @Test fun `pressing the stop button with only its release recorded is user stopped`() {
        val e = someEvent
        val up = e.copy(toolType = TOOL_TYPE_FINGER, action = TouchAction.UP, pointerId = 0, pointerCount = 1, eventNanos = e.eventNanos + 1, handledNanos = e.eventNanos + 2 * NS_PER_MS)
        val stopAt = up.handledNanos + NS_PER_MS
        val r = TouchTestScorer.score(input(extraTouches = listOf(up), interruptions = listOf(Interruption(InvalidReason.USER_STOPPED, stopAt))))
        assertThat(r.verdict).isEqualTo(Verdict.INVALID)
        assertThat(r.invalidReason).isEqualTo(InvalidReason.USER_STOPPED)
        assertThat(r.invalidAtNanos).isEqualTo(stopAt)
    }

    @Test fun `a long press on the stop button whose down is outside the window is still user stopped`() {
        val e = someEvent
        val down = e.copy(toolType = TOOL_TYPE_FINGER, action = TouchAction.DOWN, pointerId = 0, pointerCount = 1, eventNanos = e.eventNanos + 1, handledNanos = e.eventNanos + 2 * NS_PER_MS)
        val up = down.copy(action = TouchAction.UP, eventNanos = e.eventNanos + 500 * NS_PER_MS, handledNanos = e.eventNanos + 501 * NS_PER_MS)
        val stopAt = up.handledNanos + NS_PER_MS
        val r = TouchTestScorer.score(input(extraTouches = listOf(down, up), interruptions = listOf(Interruption(InvalidReason.USER_STOPPED, stopAt))))
        assertThat(r.invalidReason).isEqualTo(InvalidReason.USER_STOPPED)
        assertThat(r.invalidAtNanos).isEqualTo(stopAt)
    }

    @Test fun `a lone release 199 or 200 ms before the stop is the stop press and 201 ms is a hand touch`() {
        fun reason(beforeMs: Long): InvalidReason? {
            val e = someEvent
            val up = e.copy(toolType = TOOL_TYPE_FINGER, action = TouchAction.UP, pointerId = 0, pointerCount = 1, eventNanos = e.eventNanos + 1, handledNanos = e.eventNanos + 2 * NS_PER_MS)
            val stopAt = up.handledNanos + beforeMs * NS_PER_MS
            return TouchTestScorer.score(input(extraTouches = listOf(up), interruptions = listOf(Interruption(InvalidReason.USER_STOPPED, stopAt)))).invalidReason
        }
        assertThat(reason(199)).isEqualTo(InvalidReason.USER_STOPPED)
        assertThat(reason(200)).isEqualTo(InvalidReason.USER_STOPPED)
        assertThat(reason(201)).isEqualTo(InvalidReason.HAND_TOUCH)
    }

    @Test fun `a lone release at the stop does not hide an earlier hand touch of the same finger`() {
        val e = someEvent
        val down = e.copy(toolType = TOOL_TYPE_FINGER, action = TouchAction.DOWN, pointerId = 0, pointerCount = 1, eventNanos = e.eventNanos + 1, handledNanos = e.eventNanos + 2 * NS_PER_MS)
        val up = down.copy(action = TouchAction.UP, eventNanos = e.eventNanos + 50 * NS_PER_MS, handledNanos = e.eventNanos + 51 * NS_PER_MS)
        val stopUp = up.copy(eventNanos = e.eventNanos + 900 * NS_PER_MS, handledNanos = e.eventNanos + 901 * NS_PER_MS)
        val r = TouchTestScorer.score(
            input(extraTouches = listOf(down, up, stopUp), interruptions = listOf(Interruption(InvalidReason.USER_STOPPED, stopUp.handledNanos + NS_PER_MS))),
        )
        assertThat(r.invalidReason).isEqualTo(InvalidReason.HAND_TOUCH)
        assertThat(r.invalidAtNanos).isEqualTo(down.eventNanos)
    }

    @Test fun `hand touch elsewhere stays hand touch when the stop button is pressed later`() {
        val e = someEvent
        val elsewhere = e.copy(toolType = TOOL_TYPE_FINGER, action = TouchAction.DOWN, pointerId = 7, eventNanos = e.eventNanos + 1, handledNanos = e.eventNanos + 2 * NS_PER_MS)
        val press = elsewhere.copy(pointerId = 8, eventNanos = e.eventNanos + 500 * NS_PER_MS, handledNanos = e.eventNanos + 501 * NS_PER_MS)
        val r = TouchTestScorer.score(
            input(extraTouches = listOf(elsewhere, press), interruptions = listOf(Interruption(InvalidReason.USER_STOPPED, press.handledNanos + NS_PER_MS))),
        )
        assertThat(r.invalidReason).isEqualTo(InvalidReason.HAND_TOUCH)
        assertThat(r.invalidAtNanos).isEqualTo(elsewhere.eventNanos)
    }

    @Test fun `stop button press that cancels a gesture is still user stopped`() {
        val taps = tapsLog()
        val g = taps.gestures[10]
        val press = taps.touches[10].copy(toolType = TOOL_TYPE_FINGER, action = TouchAction.DOWN, pointerId = 9, eventNanos = g.sentNanos + 20 * NS_PER_MS, handledNanos = g.sentNanos + 21 * NS_PER_MS)
        val stopAt = press.handledNanos + NS_PER_MS
        // Cử chỉ bị hủy lúc 5 ms sau cú bấm, sớm hơn lần dừng.
        taps.gestures[10] = g.copy(outcome = GestureOutcome.CANCELLED, resultNanos = press.eventNanos + 5 * NS_PER_MS)
        val r = TouchTestScorer.score(
            input(taps = taps, extraTouches = listOf(press), interruptions = listOf(Interruption(InvalidReason.USER_STOPPED, stopAt))),
        )
        assertThat(r.invalidReason).isEqualTo(InvalidReason.USER_STOPPED)
        assertThat(r.invalidAtNanos).isEqualTo(stopAt)
    }

    @Test fun `real hand touch elsewhere that cancels a gesture is hand touch even when stop is pressed later`() {
        val taps = tapsLog()
        val g = taps.gestures[10]
        val elsewhere = taps.touches[10].copy(toolType = TOOL_TYPE_FINGER, action = TouchAction.DOWN, pointerId = 7, eventNanos = g.sentNanos + 20 * NS_PER_MS, handledNanos = g.sentNanos + 21 * NS_PER_MS)
        val press = elsewhere.copy(pointerId = 9, eventNanos = g.sentNanos + 900 * NS_PER_MS, handledNanos = g.sentNanos + 901 * NS_PER_MS)
        taps.gestures[10] = g.copy(outcome = GestureOutcome.CANCELLED, resultNanos = elsewhere.eventNanos + 5 * NS_PER_MS)
        val r = TouchTestScorer.score(
            input(taps = taps, extraTouches = listOf(elsewhere, press), interruptions = listOf(Interruption(InvalidReason.USER_STOPPED, press.handledNanos + NS_PER_MS))),
        )
        assertThat(r.invalidReason).isEqualTo(InvalidReason.HAND_TOUCH)
        assertThat(r.invalidAtNanos).isEqualTo(elsewhere.eventNanos)
    }

    @Test fun `hand touch elsewhere without a stop is hand touch`() {
        val e = someEvent
        val elsewhere = e.copy(toolType = TOOL_TYPE_FINGER, action = TouchAction.DOWN, eventNanos = e.eventNanos + 1, handledNanos = e.eventNanos + 2 * NS_PER_MS)
        val r = TouchTestScorer.score(input(extraTouches = listOf(elsewhere)))
        assertThat(r.invalidReason).isEqualTo(InvalidReason.HAND_TOUCH)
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
        taps.gestures[10] = g.copy(outcome = GestureOutcome.CANCELLED, resultNanos = g.sentNanos + 5 * NS_PER_MS)
        val handEvent = taps.touches[10].copy(toolType = TOOL_TYPE_FINGER, eventNanos = g.sentNanos + 100 * NS_PER_MS)
        val r = TouchTestScorer.score(input(taps = taps, extraTouches = listOf(handEvent)))
        assertThat(r.verdict).isEqualTo(Verdict.INVALID)
        assertThat(r.invalidReason).isEqualTo(InvalidReason.HAND_TOUCH)
        // Cử chỉ bị hủy sớm hơn chạm tay nên lý do đầu tiên theo thời gian là lúc bị hủy.
        assertThat(r.invalidAtNanos).isEqualTo(g.sentNanos + 5 * NS_PER_MS)
    }

    @Test fun `interruption is invalid with its reason, first in time wins`() {
        val e = someEvent
        val r = TouchTestScorer.score(
            input(
                extraTouches = listOf(e.copy(toolType = TOOL_TYPE_FINGER)),
                interruptions = listOf(Interruption(InvalidReason.ACCESSIBILITY_OFF, e.eventNanos - 5 * NS_PER_MS)),
            ),
        )
        assertThat(r.verdict).isEqualTo(Verdict.INVALID)
        assertThat(r.invalidReason).isEqualTo(InvalidReason.ACCESSIBILITY_OFF)
        assertThat(r.invalidAtNanos).isEqualTo(e.eventNanos - 5 * NS_PER_MS)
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
        val extra = last.copy(action = TouchAction.DOWN, pointerCount = 1).shifted(500)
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
        // Bài 2 chạy 1,3 s: 1 lần hủy = 60 / 1,3 lần mỗi phút.
        assertThat(r.cancelsPerMinute).isWithin(1e-9).of(60.0 / 1.3)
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
        val cancel = e.copy(action = TouchAction.CANCEL).shifted(50)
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
        val dup = e.shifted(10)
        val r = TouchTestScorer.score(input(random = random, extraTouches = listOf(dup)))
        assertThat(r.failedCodes()).contains(CriterionCode.RANDOM_ORDER_MATCHES)
    }

    /** Cử chỉ nhấn làn 1 bị hủy ở 200 ms: hai làn đang giữ mất, lệnh nhả của chúng không bao giờ gửi. */
    private fun cancelledMidway(): FakeLog {
        val random = randomLog()
        random.gestures[1] = random.gestures[1].copy(outcome = GestureOutcome.CANCELLED, resultNanos = r0 + 200 * NS_PER_MS)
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
        val dup = last.copy(action = TouchAction.UP, pointerCount = 1).shifted(10)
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
        random.touches[3] = random.touches[3].shifted(7)
        val r = TouchTestScorer.score(input(random = random))
        assertThat(r.verdict).isEqualTo(Verdict.PASSED_ON_TEST_SCREEN)
        assertThat(r.holdDeviation!!.maxMs).isEqualTo(8.0)
        assertThat(r.holdDeviation!!.count).isEqualTo(3)
        assertThat(r.holdDeviation!!.p50Ms).isAtMost(1.0)
    }

    // ---- Chỉ có bài 1

    @Test fun `only part one run leaves part two not run and cannot pass`() {
        val r = TouchTestScorer.score(input(random = null))
        assertThat(r.partStatus[TouchTestPart.TAPS]).isEqualTo(PartStatus.PASSED)
        assertThat(r.partStatus[TouchTestPart.RANDOM]).isEqualTo(PartStatus.NOT_RUN)
        assertThat(r.verdict).isEqualTo(Verdict.FAILED)
        assertThat(r.cancelsPerMinute).isNull()
        assertThat(r.cancelsByMinute).isEmpty()
        val rc = r.criteria.filter { it.part == TouchTestPart.RANDOM }
        assertThat(rc.filter { it.code != CriterionCode.PART_NOT_RUN }.map { it.status }.toSet())
            .containsExactly(CriterionStatus.NOT_RUN)
    }

    @Test fun `interrupted stop with only part one is invalid`() {
        val r = TouchTestScorer.score(input(random = null, interruptions = listOf(Interruption(InvalidReason.USER_STOPPED, t0 + 5L * NS_PER_MS))))
        assertThat(r.verdict).isEqualTo(Verdict.INVALID)
        assertThat(r.invalidReason).isEqualTo(InvalidReason.USER_STOPPED)
    }

    @Test fun `clean full ten minute random scenario passes`() {
        val scenario = generateRandomScenario()
        val random = FakeLog(scenario, r0)
        val taps = tapsLog()
        val r = TouchTestScorer.score(
            legacyInput(LANE_POINTS, GENERATED_TAPS, scenario, taps.gestures + random.gestures,
                (taps.touches + random.touches).sortedBy { it.eventNanos }, emptyList(),
                mapOf(TouchTestPart.TAPS to t0, TouchTestPart.RANDOM to r0), r0 + RANDOM_DURATION_MS * NS_PER_MS, true),
        )
        assertThat(r.failedCriteria).isEmpty()
        assertThat(r.verdict).isEqualTo(Verdict.PASSED_ON_TEST_SCREEN)
        // Nhấn đầu (offset 0) sớm hơn 1 ms so với nhả (offset 1), nên lệch tối đa 1 ms.
        assertThat(r.holdDeviation!!.maxMs).isAtMost(1.0)
    }

    // ---- Ghép theo thời gian, mức giữ theo lệnh, nhấn/nhả tách riêng

    /** Chỉ số (trong kịch bản bài 1) của lần nhấn thứ [nth] của [lane] có mức giữ [hold], và chỉ số lần nhả của nó. */
    private fun tapOf(log: FakeLog, hold: Long, nth: Int, lane: Int? = null): Pair<Int, Int> {
        val ch = log.scenario.changes
        val downs = ch.indices.filter { ch[it].down && (lane == null || ch[it].lane == lane) }
            .filter { i -> val u = (i + 1 until ch.size).first { ch[it].lane == ch[i].lane }; ch[u].atMs - ch[i].atMs == hold }
        val d = downs[nth]
        return d to (d + 1 until ch.size).first { ch[it].lane == ch[d].lane }
    }

    @Test fun `mixed offsets zero and one still give exact latency`() {
        val log = tapsLog()
        assertThat(log.gestures.map { it.changes.single().offsetMs }.toSet()).containsExactly(0L, 1L)
        val r = TouchTestScorer.score(input(taps = log))
        assertThat(r.tapPress!!.p50Ms).isEqualTo(5.0)
        assertThat(r.tapPress!!.maxMs).isEqualTo(5.0)
        assertThat(r.tapRelease!!.maxMs).isEqualTo(5.0)
        assertThat(r.verdict).isEqualTo(Verdict.PASSED_ON_TEST_SCREEN)
    }

    @Test fun `steady 5 ms press and 14 ms release passes`() {
        val r = TouchTestScorer.score(input(taps = FakeLog(GENERATED_TAPS, t0, injectMs = 2, handleMs = 3, releaseInjectMs = 11)))
        assertThat(r.tapPress!!.p50Ms).isEqualTo(5.0)
        assertThat(r.tapRelease!!.p50Ms).isEqualTo(14.0)
        assertThat(r.tapLatency!!.p95Ms).isEqualTo(14.0)
        assertThat(r.verdict).isEqualTo(Verdict.PASSED_ON_TEST_SCREEN)
    }

    @Test fun `release spread alone fails the release criteria`() {
        val log = tapsLog()
        log.delayEvery(16, 1, 10L)
        val r = TouchTestScorer.score(input(taps = log))
        assertThat(r.failedCodes()).containsExactly(CriterionCode.TAPS_RELEASE_P95_MINUS_P50)
    }

    @Test fun `a cancelled release in part one does not shift later matches`() {
        val log = tapsLog()
        val (_, up) = tapOf(log, 50, 3)
        val cancelled = log.touches[up]
        log.gestures[up] = log.gestures[up].copy(outcome = GestureOutcome.CANCELLED)
        log.touches[up] = cancelled.copy(action = TouchAction.CANCEL)
        val r = TouchTestScorer.score(input(taps = log))
        assertThat(r.verdict).isEqualTo(Verdict.FAILED)
        assertThat(r.failedCodes()).containsExactly(CriterionCode.TAPS_ALL_RECEIVED)
        assertThat(r.measured(CriterionCode.TAPS_ALL_RECEIVED)).isEqualTo(1.0)
        assertThat(r.tapRelease!!.maxMs).isEqualTo(5.0)
        assertThat(r.tapPress!!.maxMs).isEqualTo(5.0)
        assertThat(r.tapLevels.single { it.holdMs == 50L }.let { it.expected - it.received }).isEqualTo(1)
    }

    @Test fun `a lost press in the middle of a lane fails only its level`() {
        val log = tapsLog()
        val (down, up) = tapOf(log, 30, 2, lane = 0)
        val gone = setOf(log.touches[down], log.touches[up])
        log.touches.removeAll { it in gone }
        val r = TouchTestScorer.score(input(taps = log))
        assertThat(r.failedCodes()).containsExactly(CriterionCode.TAPS_ALL_RECEIVED)
        assertThat(r.tapLevels.map { it.expected - it.received }).containsExactly(1, 0, 0).inOrder()
        assertThat(r.tapPress!!.maxMs).isEqualTo(5.0)
    }

    @Test fun `a lost release alone counts the tap as missing at its level`() {
        val log = tapsLog()
        val (_, up) = tapOf(log, 80, 5)
        val gone = log.touches[up]
        log.touches.remove(gone)
        val r = TouchTestScorer.score(input(taps = log))
        assertThat(r.failedCodes()).contains(CriterionCode.TAPS_ALL_RECEIVED)
        assertThat(r.measured(CriterionCode.TAPS_ALL_RECEIVED)).isEqualTo(1.0)
        assertThat(r.tapLevels.map { it.expected - it.received }).containsExactly(0, 0, 1).inOrder()
    }

    @Test fun `a rejected press does not shift the levels of later taps`() {
        val log = tapsLog()
        val (down, up) = tapOf(log, 50, 4, lane = 1)
        log.gestures[down] = log.gestures[down].copy(outcome = GestureOutcome.REJECTED)
        val gone = setOf(log.touches[down], log.touches[up])
        val goneGestures = setOf(log.gestures[up])
        log.touches.removeAll { it in gone }
        log.gestures.removeAll { it in goneGestures }
        val r = TouchTestScorer.score(input(taps = log))
        assertThat(r.measured(CriterionCode.TAPS_ALL_RECEIVED)).isEqualTo(1.0)
        assertThat(r.tapLevels.map { it.expected - it.received }).containsExactly(0, 1, 0).inOrder()
        assertThat(r.tapPress!!.maxMs).isEqualTo(5.0)
        assertThat(r.tapRelease!!.maxMs).isEqualTo(5.0)
        assertThat(r.failedCodes()).doesNotContain(CriterionCode.ANOMALY_UNEXPECTED_DOWN)
    }

    @Test fun `cancels are counted for every minute of part two`() {
        val scenario = Scenario(
            TouchTestPart.RANDOM, 1,
            listOf(
                LaneChange(0, 0, true),
                LaneChange(100, 0, false),
                LaneChange(150_000, 0, true),
                LaneChange(150_100, 0, false),
            ),
        )
        val log = FakeLog(scenario, r0)
        log.gestures[1] = log.gestures[1].copy(outcome = GestureOutcome.CANCELLED)
        log.gestures[3] = log.gestures[3].copy(outcome = GestureOutcome.CANCELLED)
        val r = TouchTestScorer.score(
            legacyInput(
                LANE_POINTS, GENERATED_TAPS, scenario, tapsLog().gestures + log.gestures, emptyList(), emptyList(),
                mapOf(TouchTestPart.TAPS to t0, TouchTestPart.RANDOM to r0), r0 + 150_200L * NS_PER_MS, true,
            ),
        )
        assertThat(r.cancelsByMinute).containsExactly(MinuteCancels(1, 1), MinuteCancels(2, 0), MinuteCancels(3, 1)).inOrder()
        assertThat(r.cancelsPerMinute).isWithin(1e-9).of(2 / (150_200 / 60_000.0))
    }

    @Test fun `a part that did not run is a failed criterion unless the run is invalid`() {
        val r = TouchTestScorer.score(input(random = null))
        assertThat(r.failedCriteria.map { it.code to it.part }).containsExactly(CriterionCode.PART_NOT_RUN to TouchTestPart.RANDOM)
        val invalid = TouchTestScorer.score(input(random = null, interruptions = listOf(Interruption(InvalidReason.USER_STOPPED, 1))))
        assertThat(invalid.failedCriteria).isEmpty()
    }

    @Test fun `system CANCEL event with a foreign device id is not a hand touch`() {
        val random = randomLog()
        val e = random.touches[1]
        val cancel = e.copy(action = TouchAction.CANCEL, deviceId = 4, flags = 0).shifted(50)
        val r = TouchTestScorer.score(input(random = random, extraTouches = listOf(cancel)))
        assertThat(r.verdict).isEqualTo(Verdict.FAILED)
        assertThat(r.failedCodes()).contains(CriterionCode.RANDOM_NO_CANCEL_EVENTS)
    }

    // ---- Ghép theo lệnh gần nhất, mức giữ theo kịch bản, giờ bắt đầu từng bài

    /** Cử chỉ thứ [index] gửi trễ [ms] ms, sự kiện của nó đến trễ theo. */
    private fun FakeLog.sendLater(index: Int, ms: Long) {
        gestures[index] = gestures[index].let { it.copy(sentNanos = it.sentNanos + ms * NS_PER_MS) }
        touches[index] = touches[index].shifted(ms)
    }

    /** Gắn [log] vào một đầu vào bài 1 và chấm. */
    private fun scoreTaps(log: FakeLog) = TouchTestScorer.score(input(taps = log, random = null))

    @Test fun `one very late DOWN in part one is a latency, not a loss`() {
        val log = tapsLog()
        log.touches[100] = log.touches[100].shifted(180)
        val r = scoreTaps(log).also { assertThat(it.verdict).isEqualTo(Verdict.FAILED) } // chỉ vì bài 2 chưa chạy
        assertThat(r.failedCodes()).containsExactly(CriterionCode.PART_NOT_RUN)
        assertThat(r.measured(CriterionCode.TAPS_ALL_RECEIVED)).isEqualTo(0.0)
        assertThat(r.measured(CriterionCode.ANOMALY_UNEXPECTED_DOWN)).isEqualTo(0.0)
        assertThat(r.measured(CriterionCode.TAPS_MAX_LATENCY)).isWithin(1e-6).of(185.0)
        assertThat(r.measured(CriterionCode.TAPS_SLOW_COUNT)).isEqualTo(1.0)
        val both = TouchTestScorer.score(input(taps = log))
        assertThat(both.verdict).isEqualTo(Verdict.PASSED_ON_TEST_SCREEN)
    }

    @Test fun `a press sent 15 ms late still belongs to its scenario level`() {
        val log = tapsLog()
        val (down, _) = tapOf(log, 50, 7)
        log.sendLater(down, 15)
        val r = TouchTestScorer.score(input(taps = log))
        assertThat(r.tapLevels.map { it.expected - it.received }).containsExactly(0, 0, 0)
        assertThat(r.verdict).isEqualTo(Verdict.PASSED_ON_TEST_SCREEN)
    }

    @Test fun `a release sent 60 ms late still pairs with its press`() {
        val log = tapsLog()
        val (_, up) = tapOf(log, 30, 9)
        log.sendLater(up, 60)
        val r = TouchTestScorer.score(input(taps = log))
        assertThat(r.tapLevels.map { it.expected - it.received }).containsExactly(0, 0, 0)
        assertThat(r.verdict).isEqualTo(Verdict.PASSED_ON_TEST_SCREEN)
    }

    @Test fun `a tap with no gesture sent is missing at its own level`() {
        val log = tapsLog()
        val (down, up) = tapOf(log, 80, 11)
        val gone = setOf(log.touches[down], log.touches[up])
        val goneGestures = setOf(log.gestures[down], log.gestures[up])
        log.touches.removeAll { it in gone }
        log.gestures.removeAll { it in goneGestures }
        val r = TouchTestScorer.score(input(taps = log))
        assertThat(r.tapLevels.map { it.expected - it.received }).containsExactly(0, 0, 1).inOrder()
        assertThat(r.measured(CriterionCode.TAPS_ALL_RECEIVED)).isEqualTo(1.0)
        assertThat(r.measured(CriterionCode.ANOMALY_UNEXPECTED_DOWN)).isEqualTo(0.0)
    }

    @Test fun `part two stopped in the third minute lists three minutes`() {
        val log = FakeLog(
            Scenario(TouchTestPart.RANDOM, 1, listOf(LaneChange(0, 0, true), LaneChange(100, 0, false), LaneChange(130_000, 0, true), LaneChange(130_100, 0, false))),
            r0,
        )
        log.gestures[3] = log.gestures[3].copy(outcome = GestureOutcome.CANCELLED)
        val r = TouchTestScorer.score(
            legacyInput(
                LANE_POINTS, GENERATED_TAPS, generateRandomScenario(), log.gestures, emptyList(), emptyList(),
                mapOf(TouchTestPart.RANDOM to r0), r0 + 170_000L * NS_PER_MS, true,
            ),
        )
        assertThat(r.cancelsByMinute).containsExactly(MinuteCancels(1, 0), MinuteCancels(2, 0), MinuteCancels(3, 1)).inOrder()
        assertThat(r.cancelsPerMinute).isWithin(1e-9).of(1 / (170.0 / 60.0))
    }

    @Test fun `a lost command does not steal the event of the same lane 90 ms later`() {
        val lost = GestureRecord(TouchTestPart.RANDOM, 1, r0, 0, 1, 1, listOf(PlannedChange(0, true, 0)), null, null)
        val other = GestureRecord(TouchTestPart.RANDOM, 2, r0 + 80 * NS_PER_MS, 0, 1, 1, listOf(PlannedChange(1, true, 0)), null, null)
        val again = GestureRecord(TouchTestPart.RANDOM, 3, r0 + 90 * NS_PER_MS, 1, 2, 1, listOf(PlannedChange(0, true, 1)), null, null)
        val e1 = touch(TouchTestPart.RANDOM, r0 + 85 * NS_PER_MS, r0 + 88 * NS_PER_MS, TouchAction.DOWN, 1, 1)
        val e0 = touch(TouchTestPart.RANDOM, r0 + 95 * NS_PER_MS, r0 + 98 * NS_PER_MS, TouchAction.DOWN, 0, 2)
        val r = TouchTestScorer.score(
            legacyInput(
                LANE_POINTS, GENERATED_TAPS, SMALL_RANDOM, listOf(lost, other, again), listOf(e1, e0), emptyList(),
                mapOf(TouchTestPart.RANDOM to r0), r0 + 200 * NS_PER_MS, true,
            ),
        )
        assertThat(r.failedCodes()).doesNotContain(CriterionCode.ANOMALY_EXTRA_POINTERS)
        assertThat(r.failedCodes()).doesNotContain(CriterionCode.ANOMALY_UNEXPECTED_DOWN)
    }

    @Test fun `part one run without its start time is a programming error`() {
        val log = tapsLog()
        val bad = input(taps = log, random = null).copy(partStartNanos = emptyMap())
        val e = assertThrows(IllegalArgumentException::class.java) { TouchTestScorer.score(bad) }
        assertThat(e).hasMessageThat().contains("bài 1")
    }
}
