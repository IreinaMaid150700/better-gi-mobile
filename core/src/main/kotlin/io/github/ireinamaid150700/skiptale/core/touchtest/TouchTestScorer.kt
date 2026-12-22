package io.github.ireinamaid150700.skiptale.core.touchtest

import io.github.ireinamaid150700.skiptale.core.touch.GestureOutcome
import io.github.ireinamaid150700.skiptale.core.touch.LanePoint
import kotlin.math.abs

/**
 * Đầu vào bộ chấm.
 *
 * @property lanePoints điểm của các làn; số phần tử là số làn hợp lệ.
 * @property accessibilityFlagSupported Android 12 trở lên (xem [isHandTouch]).
 *
 * Một bài "chưa chạy" khi [gestures] không có cử chỉ nào của bài đó.
 */
data class TouchTestInput(
    val lanePoints: List<LanePoint>,
    val tapsScenario: Scenario,
    val randomScenario: Scenario,
    val gestures: List<GestureRecord>,
    val touches: List<TouchRecord>,
    val interruptions: List<Interruption>,
    val accessibilityFlagSupported: Boolean,
)

/** Độ lệch tối đa so với điểm của làn, px. */
const val MAX_LANE_OFFSET_PX = 20f

/** Cử chỉ bị hủy cách chạm tay không quá khoảng này thì lần chạy Không hợp lệ, ms. */
const val CANCEL_NEAR_HAND_MS = 100L

const val MAX_P95_MINUS_P50_MS = 8L
const val MAX_P99_MINUS_P50_MS = 20L
const val MAX_P95_MS = 40L

/** Độ chậm hơn p50 để tính vào số "lần chậm", ms. */
const val SLOW_OVER_P50_MS = 50L

/**
 * Bộ chấm màn Thử chạm.
 *
 * **Ghép sự kiện với lệnh.** Mỗi lệnh nhấn/nhả lấy từ [GestureRecord.changes] của các cử chỉ theo thứ tự gửi
 * (bỏ cử chỉ REJECTED vì chưa hề gửi; cử chỉ CANCELLED vẫn tính). Với mỗi làn và mỗi loại (nhấn, nhả), lệnh thứ k
 * ghép với sự kiện DOWN (hoặc UP) thứ k của làn đó theo `eventNanos`, chỉ xét sự kiện không phải chạm tay.
 * Lệnh và sự kiện chỉ ghép trong cùng một bài (`part`). Sự kiện DOWN không còn lệnh để ghép (kể cả sự kiện không
 * thuộc bài nào) là "làn nhận chạm khi không có lệnh". Giờ của lệnh = `sentNanos + offsetMs·10⁶`.
 * Lệnh nào không có sự kiện thì là lần nhấn/nhả không nhận được; mất một sự kiện làm các lần ghép sau của làn đó
 * lệch một nấc cho tới hết bài.
 *
 * **Phân vị** theo nearest-rank: với n mẫu sắp tăng, phân vị p là phần tử thứ ⌈p·n/100⌉ (đếm từ 1).
 *
 * **Số liệu và tiêu chí đạt của bài 1** tính trên mẫu gộp mọi mức giữ (nhấn và nhả); số liệu từng mức giữ chỉ để đọc.
 *
 * **Số con trỏ.** Số làn đang giữ theo lệnh tính ở giờ của lệnh đã ghép với sự kiện (làn nhả cùng lúc vẫn tính là
 * đang giữ, làn của chính sự kiện luôn tính). Sự kiện không có lệnh (MOVE, DOWN thừa) tính các làn giữ trong 50 ms
 * trước đó. Khi cử chỉ bị hủy hoặc bị từ chối, mọi làn coi như nhả từ lúc có kết quả.
 *
 * **Bài 2, thứ tự.** Theo từng làn, sự kiện nhận được phải xen kẽ DOWN, UP bắt đầu bằng DOWN; khi không có hủy nào,
 * số sự kiện phải bằng số trong kịch bản. Làn đang giữ lúc cử chỉ bị hủy hoặc bị từ chối được bỏ qua việc so cho tới
 * DOWN kế tiếp của nó.
 */
object TouchTestScorer {
    private const val NS_PER_MS = 1_000_000L
    private const val SLACK_NS = NS_PER_MS
    private const val LATE_NS = 50 * NS_PER_MS

    private class Cmd(val part: TouchTestPart, val lane: Int, val down: Boolean, val atNanos: Long)
    private class Sample(val level: Long?, val total: Long, val sendToInject: Long, val injectToHandled: Long)
    private class Interval(val start: Long, var end: Long = Long.MAX_VALUE)

    fun score(input: TouchTestInput): TouchTestReport {
        val laneCount = input.lanePoints.size
        val supported = input.accessibilityFlagSupported
        val hand = input.touches.filter { isHandTouch(it, supported) }
        val touches = input.touches.filterNot { isHandTouch(it, supported) }

        // ---- Không hợp lệ
        val candidates = ArrayList<Pair<Long, InvalidReason>>()
        input.interruptions.forEach { candidates += it.atNanos to it.reason }
        hand.forEach { candidates += it.eventNanos to InvalidReason.HAND_TOUCH }
        input.gestures.filter { it.outcome == GestureOutcome.CANCELLED }.forEach { g ->
            val r = g.resultNanos ?: return@forEach
            if (hand.any { abs(it.eventNanos - r) <= CANCEL_NEAR_HAND_MS * NS_PER_MS }) {
                candidates += r to InvalidReason.HAND_TOUCH
            }
        }
        val firstInvalid = candidates.minByOrNull { it.first }

        // ---- Lệnh và ghép
        val sent = input.gestures.filter { it.outcome != GestureOutcome.REJECTED }.sortedBy { it.sentNanos }
        val cmdsByKey = HashMap<Int, MutableList<Cmd>>()
        for (g in sent) for (c in g.changes.sortedBy { it.offsetMs }) {
            cmdsByKey.getOrPut(key(g.part, c.lane, c.down)) { ArrayList() } +=
                Cmd(g.part, c.lane, c.down, g.sentNanos + c.offsetMs * NS_PER_MS)
        }
        val eventsByKey = HashMap<Int, MutableList<TouchRecord>>()
        var unexpectedDown = 0
        val edges = touches.filter { it.action == TouchAction.DOWN || it.action == TouchAction.UP }
            .sortedBy { it.eventNanos }
        for (e in edges) {
            val lane = e.lane
            val part = e.part
            if (part == null || lane == null || lane !in 0 until laneCount) {
                if (e.action == TouchAction.DOWN) unexpectedDown++
                continue
            }
            eventsByKey.getOrPut(key(part, lane, e.action == TouchAction.DOWN)) { ArrayList() } += e
        }
        // Mức giữ của từng lần nhấn của bài 1, theo làn.
        val tapHolds = holdsByLane(input.tapsScenario, laneCount)
        val tapSamples = ArrayList<Sample>()
        val receivedByLevel = HashMap<Long, Int>()
        val cmdTimeOf = java.util.IdentityHashMap<TouchRecord, Long>()
        for (part in TouchTestPart.entries) for (lane in 0 until laneCount) for (down in booleanArrayOf(true, false)) {
            val cmds = cmdsByKey[key(part, lane, down)].orEmpty()
            val evs = eventsByKey[key(part, lane, down)].orEmpty()
            // Sự kiện DOWN không còn lệnh nhấn nào để ghép.
            if (down && evs.size > cmds.size) unexpectedDown += evs.size - cmds.size
            for (i in cmds.indices) {
                val e = evs.getOrNull(i) ?: continue
                val c = cmds[i]
                cmdTimeOf[e] = c.atNanos
                if (part != TouchTestPart.TAPS) continue
                val level = tapHolds[lane].getOrNull(i)
                tapSamples += Sample(
                    level,
                    e.handledNanos - c.atNanos,
                    e.eventNanos - c.atNanos,
                    e.handledNanos - e.eventNanos,
                )
                if (down && level != null) receivedByLevel.merge(level, 1, Int::plus)
            }
        }

        // ---- Điểm bất thường trên sự kiện Trợ năng
        val held = heldIntervals(sent, input.gestures, laneCount)
        var offLane = 0
        var extraPointers = 0
        for (e in touches) {
            if (e.distancePx > MAX_LANE_OFFSET_PX) offLane++
            if (e.action == TouchAction.CANCEL) continue
            // Sự kiện đã ghép với lệnh: đếm làn giữ ở giờ của lệnh (cả làn nhả cùng lúc, vì thứ tự tiêm không biết).
            // Sự kiện còn lại (MOVE, sự kiện không có lệnh): đếm làn giữ trong LATE_NS trước đó, vì sự kiện đến trễ.
            val cmdAt = cmdTimeOf[e]
            val from = cmdAt ?: (e.eventNanos - LATE_NS)
            val to = cmdAt ?: (e.eventNanos + SLACK_NS)
            val set = BooleanArray(laneCount)
            var n = 0
            for (l in 0 until laneCount) if (heldDuring(held[l], from, to)) { set[l] = true; n++ }
            val own = e.lane
            if (own != null && own in 0 until laneCount && !set[own]) n++
            if (e.pointerCount > n) extraPointers++
        }

        // ---- Bài 1
        val tapsRun = input.gestures.any { it.part == TouchTestPart.TAPS }
        val expectedByLevel = HashMap<Long, Int>()
        tapHolds.forEach { l -> l.forEach { expectedByLevel.merge(it, 1, Int::plus) } }
        val levels = expectedByLevel.keys.sorted().map { h ->
            HoldLevelStats(
                h, expectedByLevel.getValue(h), receivedByLevel[h] ?: 0,
                stats(tapSamples.filter { it.level == h }.map { it.total }),
            )
        }
        val missing = levels.sumOf { maxOf(0, it.expected - it.received) }
        val tapAll = stats(tapSamples.map { it.total })
        val tapSorted = tapSamples.map { it.total }.sorted()
        val s2i = stats(tapSamples.map { it.sendToInject })
        val i2h = stats(tapSamples.map { it.injectToHandled })
        val p50 = percentile(tapSorted, 50)
        val p95 = percentile(tapSorted, 95)
        val p99 = percentile(tapSorted, 99)
        val slow = if (p50 == null) 0 else tapSorted.count { it - p50 > SLOW_OVER_P50_MS * NS_PER_MS }

        // ---- Bài 2
        val randomRun = input.gestures.any { it.part == TouchTestPart.RANDOM }
        val randomGestures = input.gestures.filter { it.part == TouchTestPart.RANDOM }
        val cancelledRandom = randomGestures.count { it.outcome == GestureOutcome.CANCELLED }
        val lostRandom = randomGestures.count {
            it.outcome == GestureOutcome.CANCELLED || it.outcome == GestureOutcome.REJECTED
        }
        val cancelEvents = touches.filter { it.part == TouchTestPart.RANDOM && it.action == TouchAction.CANCEL }
            .map { it.eventNanos }.distinct().size
        val minutes = (input.randomScenario.changes.lastOrNull()?.atMs ?: RANDOM_DURATION_MS)
            .coerceAtLeast(1).toDouble() / 60_000.0
        val order = checkRandomOrder(input, touches, randomGestures, held, laneCount)

        // ---- Tiêu chí
        val criteria = ArrayList<Criterion>()
        fun add(code: CriterionCode, part: TouchTestPart?, status: CriterionStatus, m: Double?, t: Double?, u: CriterionUnit) {
            criteria += Criterion(code, part, status, m, t, u)
        }
        fun ms(ns: Long?) = ns?.let { it.toDouble() / NS_PER_MS }
        fun limit(code: CriterionCode, part: TouchTestPart, run: Boolean, m: Double?, t: Double, u: CriterionUnit) {
            val st = when {
                !run -> CriterionStatus.NOT_RUN
                m != null && m <= t -> CriterionStatus.PASSED
                else -> CriterionStatus.FAILED
            }
            add(code, part, st, if (run) m else null, t, u)
        }
        fun info(code: CriterionCode, part: TouchTestPart, run: Boolean, m: Double?, u: CriterionUnit) =
            add(code, part, if (run) CriterionStatus.INFO else CriterionStatus.NOT_RUN, if (run) m else null, null, u)

        val tp = TouchTestPart.TAPS
        limit(CriterionCode.TAPS_ALL_RECEIVED, tp, tapsRun, missing.toDouble(), 0.0, CriterionUnit.COUNT)
        limit(
            CriterionCode.TAPS_P95_MINUS_P50, tp, tapsRun,
            if (p50 != null && p95 != null) ms(p95 - p50) else null, MAX_P95_MINUS_P50_MS.toDouble(), CriterionUnit.MS,
        )
        limit(
            CriterionCode.TAPS_P99_MINUS_P50, tp, tapsRun,
            if (p50 != null && p99 != null) ms(p99 - p50) else null, MAX_P99_MINUS_P50_MS.toDouble(), CriterionUnit.MS,
        )
        limit(CriterionCode.TAPS_P95, tp, tapsRun, ms(p95), MAX_P95_MS.toDouble(), CriterionUnit.MS)
        info(CriterionCode.TAPS_MAX_LATENCY, tp, tapsRun, tapAll.maxMs, CriterionUnit.MS)
        info(CriterionCode.TAPS_SLOW_COUNT, tp, tapsRun, slow.toDouble(), CriterionUnit.COUNT)

        val rp = TouchTestPart.RANDOM
        limit(CriterionCode.RANDOM_NO_CANCELLED_GESTURES, rp, randomRun, lostRandom.toDouble(), 0.0, CriterionUnit.COUNT)
        limit(CriterionCode.RANDOM_NO_CANCEL_EVENTS, rp, randomRun, cancelEvents.toDouble(), 0.0, CriterionUnit.COUNT)
        limit(CriterionCode.RANDOM_ORDER_MATCHES, rp, randomRun, order.mismatches.toDouble(), 0.0, CriterionUnit.COUNT)
        val perMinute = if (randomRun) cancelledRandom / minutes else null
        info(CriterionCode.RANDOM_CANCELS_PER_MINUTE, rp, randomRun, perMinute, CriterionUnit.PER_MINUTE)
        val dev = stats(order.holdDeviationNanos)
        info(CriterionCode.RANDOM_HOLD_DEVIATION_P50, rp, randomRun, dev.p50Ms, CriterionUnit.MS)
        info(CriterionCode.RANDOM_HOLD_DEVIATION_P95, rp, randomRun, dev.p95Ms, CriterionUnit.MS)
        info(CriterionCode.RANDOM_HOLD_DEVIATION_MAX, rp, randomRun, dev.maxMs, CriterionUnit.MS)

        for ((code, n) in listOf(
            CriterionCode.ANOMALY_OFF_LANE to offLane,
            CriterionCode.ANOMALY_EXTRA_POINTERS to extraPointers,
            CriterionCode.ANOMALY_UNEXPECTED_DOWN to unexpectedDown,
        )) {
            add(code, null, if (n == 0) CriterionStatus.PASSED else CriterionStatus.FAILED, n.toDouble(), 0.0, CriterionUnit.COUNT)
        }

        fun partStatus(part: TouchTestPart, run: Boolean) = when {
            !run -> PartStatus.NOT_RUN
            criteria.any { it.part == part && it.status == CriterionStatus.FAILED } -> PartStatus.FAILED
            else -> PartStatus.PASSED
        }
        val parts = mapOf(tp to partStatus(tp, tapsRun), rp to partStatus(rp, randomRun))
        val anomalyFailed = criteria.any { it.part == null && it.status == CriterionStatus.FAILED }
        val verdict = when {
            firstInvalid != null -> Verdict.INVALID
            parts.values.all { it == PartStatus.PASSED } && !anomalyFailed -> Verdict.PASSED_ON_TEST_SCREEN
            else -> Verdict.FAILED
        }
        return TouchTestReport(
            verdict = verdict,
            invalidReason = firstInvalid?.second,
            invalidAtNanos = firstInvalid?.first,
            criteria = criteria,
            partStatus = parts,
            tapLatency = if (tapsRun) tapAll else null,
            tapLevels = if (tapsRun) levels else emptyList(),
            sendToInject = if (tapsRun) s2i else null,
            injectToHandled = if (tapsRun) i2h else null,
            cancelsPerMinute = perMinute,
            holdDeviation = if (randomRun) dev else null,
        )
    }

    private fun key(part: TouchTestPart, lane: Int, down: Boolean) =
        (part.ordinal * 16 + lane) * 2 + if (down) 1 else 0

    /** Với mỗi làn, thời gian giữ (ms) của các lần nhấn theo thứ tự trong [scenario]. */
    private fun holdsByLane(scenario: Scenario, laneCount: Int): List<List<Long>> {
        val downAt = LongArray(maxOf(laneCount, 0)) { -1L }
        val out = List(laneCount) { ArrayList<Long>() }
        for (c in scenario.changes) {
            if (c.lane !in 0 until laneCount) continue
            if (c.down) downAt[c.lane] = c.atMs
            else if (downAt[c.lane] >= 0) { out[c.lane] += c.atMs - downAt[c.lane]; downAt[c.lane] = -1 }
        }
        return out
    }

    /**
     * Khoảng thời gian từng làn được giữ theo lệnh, tính từ giờ lệnh nhấn tới giờ lệnh nhả (cộng 1 ms đệm), hoặc tới
     * lúc cử chỉ bị hủy/từ chối (bộ điều khiển coi mọi làn đã nhả).
     */
    private fun heldIntervals(sent: List<GestureRecord>, all: List<GestureRecord>, laneCount: Int): List<List<Interval>> {
        class Item(val at: Long, val order: Int, val lane: Int)
        val items = ArrayList<Item>()
        for (g in sent) for (c in g.changes) {
            if (c.lane !in 0 until laneCount) continue
            items += Item(g.sentNanos + c.offsetMs * NS_PER_MS, if (c.down) 2 else 1, c.lane)
        }
        for (g in all) if (g.outcome == GestureOutcome.CANCELLED || g.outcome == GestureOutcome.REJECTED) {
            items += Item(g.resultNanos ?: g.sentNanos, 0, -1)
        }
        items.sortWith(compareBy<Item>({ it.at }, { it.order }))
        val result = List(laneCount) { ArrayList<Interval>() }
        val open = arrayOfNulls<Interval>(laneCount)
        for (it in items) when (it.order) {
            0 -> for (l in 0 until laneCount) { open[l]?.end = it.at; open[l] = null }
            1 -> { open[it.lane]?.end = it.at; open[it.lane] = null }
            else -> {
                open[it.lane]?.end = it.at
                open[it.lane] = Interval(it.at).also { iv -> result[it.lane] += iv }
            }
        }
        return result
    }

    /** Có khoảng giữ nào của làn giao với [from]..[to] (cả hai đầu tính) không. */
    private fun heldDuring(list: List<Interval>, from: Long, to: Long): Boolean {
        var lo = 0
        var hi = list.size - 1
        var found = -1
        while (lo <= hi) {
            val mid = (lo + hi) ushr 1
            if (list[mid].start <= to) { found = mid; lo = mid + 1 } else hi = mid - 1
        }
        return found >= 0 && list[found].end >= from
    }

    private fun isHeld(list: List<Interval>, t: Long) = heldDuring(list, t, t)

    private class OrderResult(val mismatches: Int, val holdDeviationNanos: List<Long>)

    /**
     * So thứ tự nhấn/nhả của bài 2, từng làn: sự kiện nhận được phải xen kẽ DOWN, UP, DOWN... bắt đầu bằng DOWN,
     * và (khi không có hủy nào) đúng số sự kiện của kịch bản. Sau một lần cử chỉ bị hủy hoặc bị từ chối, làn đang
     * giữ lúc đó được bỏ qua việc so thứ tự cho tới DOWN kế tiếp của nó. Sự kiện CANCEL của màn thử cũng đặt làn về
     * trạng thái nhả. Độ lệch thời gian giữ chỉ tính các cặp trước lần hủy đầu tiên.
     */
    private fun checkRandomOrder(
        input: TouchTestInput,
        touches: List<TouchRecord>,
        randomGestures: List<GestureRecord>,
        held: List<List<Interval>>,
        laneCount: Int,
    ): OrderResult {
        if (randomGestures.isEmpty()) return OrderResult(0, emptyList())
        val markers = randomGestures
            .filter { it.outcome == GestureOutcome.CANCELLED || it.outcome == GestureOutcome.REJECTED }
            .map { it.resultNanos ?: it.sentNanos }.sorted()
        val rec = touches.filter { it.part == TouchTestPart.RANDOM && it.lane != null }
        val firstCancel = (markers + rec.filter { it.action == TouchAction.CANCEL }.map { it.eventNanos }).minOrNull()
        val scenarioHolds = holdsByLane(input.randomScenario, laneCount)
        val scenarioCount = IntArray(laneCount)
        input.randomScenario.changes.forEach { if (it.lane in 0 until laneCount) scenarioCount[it.lane]++ }
        var mismatches = 0
        val deviations = ArrayList<Long>()
        for (lane in 0 until laneCount) {
            val evs = rec.filter { it.lane == lane }.sortedBy { it.eventNanos }
            var expectDown = true
            var forgiven = false
            var mi = 0
            var received = 0
            var downs = 0
            var lastDown = 0L
            fun markersUpTo(t: Long) {
                while (mi < markers.size && markers[mi] <= t) {
                    if (!expectDown || isHeld(held[lane], markers[mi] - 1)) forgiven = true
                    mi++
                }
            }
            for (e in evs) {
                markersUpTo(e.eventNanos - 1)
                when (e.action) {
                    TouchAction.DOWN -> {
                        received++
                        if (!forgiven && !expectDown) mismatches++
                        forgiven = false; expectDown = false
                        lastDown = e.eventNanos
                        downs++
                    }
                    TouchAction.UP -> {
                        received++
                        if (expectDown) { if (!forgiven) mismatches++ }
                        else if (firstCancel == null || e.eventNanos < firstCancel) {
                            val h = scenarioHolds[lane].getOrNull(downs - 1)
                            if (h != null) deviations += abs((e.eventNanos - lastDown) - h * NS_PER_MS)
                        }
                        expectDown = true
                    }
                    TouchAction.CANCEL -> { expectDown = true; forgiven = false }
                    TouchAction.MOVE -> {}
                }
                markersUpTo(e.eventNanos)
            }
            markersUpTo(Long.MAX_VALUE)
            if (firstCancel == null) mismatches += abs(received - scenarioCount[lane])
        }
        return OrderResult(mismatches, deviations)
    }

    /** Phân vị nearest-rank của [sorted] (đã sắp tăng); `null` khi rỗng. */
    private fun percentile(sorted: List<Long>, p: Int): Long? {
        if (sorted.isEmpty()) return null
        val rank = ((p.toLong() * sorted.size + 99) / 100).toInt().coerceIn(1, sorted.size)
        return sorted[rank - 1]
    }

    private fun stats(valuesNs: List<Long>): LatencyStats {
        val s = valuesNs.sorted()
        fun ms(v: Long?) = v?.let { it.toDouble() / NS_PER_MS }
        return LatencyStats(s.size, ms(percentile(s, 50)), ms(percentile(s, 95)), ms(percentile(s, 99)), ms(s.lastOrNull()))
    }
}
