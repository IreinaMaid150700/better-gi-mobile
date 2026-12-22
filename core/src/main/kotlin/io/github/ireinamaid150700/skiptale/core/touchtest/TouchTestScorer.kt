package io.github.ireinamaid150700.skiptale.core.touchtest

import io.github.ireinamaid150700.skiptale.core.touch.GestureOutcome
import io.github.ireinamaid150700.skiptale.core.touch.LanePoint
import java.util.IdentityHashMap
import kotlin.math.abs
import kotlin.math.ceil

/**
 * Đầu vào bộ chấm.
 *
 * @property lanePoints điểm của các làn; số phần tử là số làn hợp lệ.
 * @property tapsScenario kịch bản bài 1; [randomScenario] kịch bản bài 2.
 * @property gestures mọi cử chỉ đã gửi, cả hai bài.
 * @property touches mọi sự kiện chạm màn thử nhận được.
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

/** Ngưỡng bài 1 cho độ trễ lúc nhấn và lúc nhả (tính riêng): p95 − p50, p99 − p50, p95, ms. */
const val MAX_P95_MINUS_P50_MS = 8L
const val MAX_P99_MINUS_P50_MS = 20L
const val MAX_P95_MS = 40L

/** Độ chậm hơn p50 để tính vào số "lần chậm" tham khảo, ms. */
const val SLOW_OVER_P50_MS = 50L

/** Sự kiện được ghép với lệnh có giờ dự kiến trong khoảng từ [MATCH_WINDOW_MS] trước tới [MATCH_AHEAD_MS] sau nó, ms. */
const val MATCH_WINDOW_MS = 150L
const val MATCH_AHEAD_MS = 2L

/**
 * Bộ chấm màn Thử chạm.
 *
 * **Ghép sự kiện với lệnh.** Mỗi lệnh nhấn/nhả lấy từ [GestureRecord.changes] (bỏ cử chỉ REJECTED vì chưa hề gửi;
 * cử chỉ CANCELLED vẫn tính), giờ dự kiến = `sentNanos + offsetMs·10⁶`. Với mỗi (bài, làn, loại), xét các sự kiện
 * DOWN (hoặc UP) không phải chạm tay theo `eventNanos` tăng dần; mỗi sự kiện ghép với lệnh chưa ghép, sớm nhất, có giờ
 * dự kiến trong [[MATCH_WINDOW_MS] trước, [MATCH_AHEAD_MS] sau] giờ sự kiện. Lệnh không ghép được là lần nhấn/nhả không
 * nhận được và không làm lệch các lần ghép sau. Sự kiện DOWN không ghép được (kể cả sự kiện không thuộc bài nào) là "làn
 * nhận chạm khi không có lệnh".
 *
 * **Mức giữ bài 1** lấy theo chính lệnh: khoảng giữa lệnh nhấn và lệnh nhả kế tiếp của làn, chọn mức gần nhất trong các
 * mức của kịch bản. Một lần nhấn là "nhận đủ" khi có cả DOWN lẫn UP.
 *
 * **Phân vị** nearest-rank: với n mẫu sắp tăng, phân vị p là phần tử thứ ⌈p·n/100⌉ (đếm từ 1). Ba ngưỡng độ trễ của
 * bài 1 tính riêng cho nhấn và cho nhả; số gộp chỉ để tham khảo.
 *
 * **Số con trỏ.** Số làn đang giữ theo lệnh tính ở giờ của lệnh đã ghép với sự kiện (làn nhả cùng lúc vẫn tính là
 * đang giữ, làn của chính sự kiện luôn tính). Sự kiện không có lệnh (MOVE, DOWN thừa) tính các làn giữ trong 50 ms
 * trước đó. Khi cử chỉ bị hủy hoặc bị từ chối, mọi làn coi như nhả từ lúc có kết quả.
 *
 * **Bài 2, thứ tự.** Theo từng làn, sự kiện nhận được phải xen kẽ DOWN, UP bắt đầu bằng DOWN; khi không có hủy nào,
 * số sự kiện phải bằng số trong kịch bản. Làn đang giữ lúc cử chỉ bị hủy hoặc bị từ chối được bỏ qua việc so cho tới
 * DOWN kế tiếp của nó. Cách này không phụ thuộc cách ghép lệnh ở trên.
 */
object TouchTestScorer {
    private const val NS_PER_MS = 1_000_000L
    private const val SLACK_NS = NS_PER_MS
    private const val LATE_NS = 50 * NS_PER_MS
    private const val MS_PER_MINUTE = 60_000L

    /** Hai lệnh nhấn-nhả của một lần nhấn bài 1 cách nhau không quá mức giữ lớn nhất cộng khoảng này, ms. */
    private const val TAP_PAIR_SLACK_MS = 50L

    private class Cmd(val part: TouchTestPart, val lane: Int, val down: Boolean, val atNanos: Long) {
        var event: TouchRecord? = null
        var level: Long? = null
    }

    private data class MatchKey(val part: TouchTestPart, val lane: Int, val down: Boolean)

    private class Matching(
        val cmds: Map<MatchKey, List<Cmd>>,
        val cmdTimeOf: IdentityHashMap<TouchRecord, Long>,
        val unexpectedDown: Int,
    )

    private class Sample(val down: Boolean, val level: Long?, val total: Long, val sendToInject: Long, val injectToHandled: Long)

    private class TapsResult(val levels: List<HoldLevelStats>, val missing: Int, val samples: List<Sample>)

    private class Anomalies(val offLane: Int, val extraPointers: Int, val unexpectedDown: Int)

    private class RandomResult(
        val lost: Int,
        val cancelEvents: Int,
        val mismatches: Int,
        val deviationsNanos: List<Long>,
        val cancelsByMinute: List<MinuteCancels>,
        val cancelsPerMinute: Double,
    )

    private class Interval(val start: Long, var end: Long = Long.MAX_VALUE)

    private enum class Step { RESET, RELEASE, PRESS }

    /** [lane] là `null` với bước [Step.RESET] (áp cho mọi làn). */
    private class Item(val at: Long, val step: Step, val lane: Int?)

    private fun GestureRecord.isLost() = outcome == GestureOutcome.CANCELLED || outcome == GestureOutcome.REJECTED

    private fun ms(ns: Long?): Double? = ns?.let { it.toDouble() / NS_PER_MS }

    /** Chấm một lần chạy, xem mô tả ở [TouchTestScorer]. */
    fun score(input: TouchTestInput): TouchTestReport {
        val laneCount = input.lanePoints.size
        val supported = input.accessibilityFlagSupported
        val hand = input.touches.filter { isHandTouch(it, supported) }
        val touches = input.touches.filterNot { isHandTouch(it, supported) }
        val firstInvalid = firstInvalid(input, hand)

        val sent = input.gestures.filter { it.outcome != GestureOutcome.REJECTED }.sortedBy { it.sentNanos }
        val matching = matchEvents(commands(sent), touches, laneCount)
        val held = heldIntervals(sent, input.gestures, laneCount)
        val anomalies = countAnomalies(touches, matching, held, laneCount)

        val tapsRun = input.gestures.any { it.part == TouchTestPart.TAPS }
        val randomRun = input.gestures.any { it.part == TouchTestPart.RANDOM }
        val taps = scoreTaps(input.tapsScenario, matching, laneCount)
        val random = scoreRandom(input, touches, held, laneCount)

        val criteria = buildCriteria(taps, random, anomalies, tapsRun, randomRun, firstInvalid == null)
        val partStatus = mapOf(
            TouchTestPart.TAPS to partStatus(TouchTestPart.TAPS, tapsRun, criteria),
            TouchTestPart.RANDOM to partStatus(TouchTestPart.RANDOM, randomRun, criteria),
        )
        val anomalyFailed = criteria.any { it.part == null && it.status == CriterionStatus.FAILED }
        val verdict = when {
            firstInvalid != null -> Verdict.INVALID
            partStatus.values.all { it == PartStatus.PASSED } && !anomalyFailed -> Verdict.PASSED_ON_TEST_SCREEN
            else -> Verdict.FAILED
        }
        val press = taps.samples.filter { it.down }
        val release = taps.samples.filterNot { it.down }
        return TouchTestReport(
            verdict = verdict,
            invalidReason = firstInvalid?.second,
            invalidAtNanos = firstInvalid?.first,
            criteria = criteria,
            partStatus = partStatus,
            tapLatency = if (tapsRun) stats(taps.samples.map { it.total }) else null,
            tapPress = if (tapsRun) stats(press.map { it.total }) else null,
            tapRelease = if (tapsRun) stats(release.map { it.total }) else null,
            tapLevels = if (tapsRun) taps.levels else emptyList(),
            sendToInject = if (tapsRun) stats(taps.samples.map { it.sendToInject }) else null,
            injectToHandled = if (tapsRun) stats(taps.samples.map { it.injectToHandled }) else null,
            cancelsPerMinute = if (randomRun) random.cancelsPerMinute else null,
            cancelsByMinute = if (randomRun) random.cancelsByMinute else emptyList(),
            holdDeviation = if (randomRun) stats(random.deviationsNanos) else null,
        )
    }

    // ---- Không hợp lệ

    /** Lý do Không hợp lệ đầu tiên theo thời gian (giờ, lý do), hoặc `null`. */
    private fun firstInvalid(input: TouchTestInput, hand: List<TouchRecord>): Pair<Long, InvalidReason>? {
        val candidates = ArrayList<Pair<Long, InvalidReason>>()
        input.interruptions.forEach { candidates += it.atNanos to it.reason }
        hand.forEach { candidates += it.eventNanos to InvalidReason.HAND_TOUCH }
        for (g in input.gestures) {
            val r = g.resultNanos ?: continue
            if (g.outcome == GestureOutcome.CANCELLED &&
                hand.any { abs(it.eventNanos - r) <= CANCEL_NEAR_HAND_MS * NS_PER_MS }
            ) {
                candidates += r to InvalidReason.HAND_TOUCH
            }
        }
        return candidates.minByOrNull { it.first }
    }

    // ---- Lệnh và ghép

    private fun commands(sent: List<GestureRecord>): Map<MatchKey, List<Cmd>> {
        val out = HashMap<MatchKey, MutableList<Cmd>>()
        for (g in sent) for (c in g.changes) {
            out.getOrPut(MatchKey(g.part, c.lane, c.down)) { ArrayList() } +=
                Cmd(g.part, c.lane, c.down, g.sentNanos + c.offsetMs * NS_PER_MS)
        }
        out.values.forEach { list -> list.sortBy { it.atNanos } }
        return out
    }

    private fun matchEvents(cmds: Map<MatchKey, List<Cmd>>, touches: List<TouchRecord>, laneCount: Int): Matching {
        val byKey = HashMap<MatchKey, MutableList<TouchRecord>>()
        var unexpected = 0
        val edges = touches.filter { it.action == TouchAction.DOWN || it.action == TouchAction.UP }
            .sortedBy { it.eventNanos }
        for (e in edges) {
            val lane = e.lane
            val part = e.part
            if (part == null || lane == null || lane !in 0 until laneCount) {
                if (e.action == TouchAction.DOWN) unexpected++
                continue
            }
            byKey.getOrPut(MatchKey(part, lane, e.action == TouchAction.DOWN)) { ArrayList() } += e
        }
        val cmdTimeOf = IdentityHashMap<TouchRecord, Long>()
        for ((key, events) in byKey) {
            val list = cmds[key].orEmpty()
            var next = 0
            for (e in events) {
                while (next < list.size && list[next].atNanos < e.eventNanos - MATCH_WINDOW_MS * NS_PER_MS) next++
                val c = list.getOrNull(next)
                if (c != null && c.atNanos <= e.eventNanos + MATCH_AHEAD_MS * NS_PER_MS) {
                    c.event = e
                    cmdTimeOf[e] = c.atNanos
                    next++
                } else if (key.down) {
                    unexpected++
                }
            }
        }
        return Matching(cmds, cmdTimeOf, unexpected)
    }

    // ---- Bất thường trên sự kiện Trợ năng

    private fun countAnomalies(
        touches: List<TouchRecord>,
        matching: Matching,
        held: List<List<Interval>>,
        laneCount: Int,
    ): Anomalies {
        var offLane = 0
        var extra = 0
        for (e in touches) {
            if (e.distancePx > MAX_LANE_OFFSET_PX) offLane++
            if (e.action == TouchAction.CANCEL) continue
            // Sự kiện đã ghép: đếm làn giữ ở giờ của lệnh. Sự kiện còn lại: đếm làn giữ trong LATE_NS trước đó.
            val cmdAt = matching.cmdTimeOf[e]
            val from = cmdAt ?: (e.eventNanos - LATE_NS)
            val to = cmdAt ?: (e.eventNanos + SLACK_NS)
            var n = (0 until laneCount).count { heldDuring(held[it], from, to) }
            val own = e.lane
            if (own != null && own in 0 until laneCount && !heldDuring(held[own], from, to)) n++
            if (e.pointerCount > n) extra++
        }
        return Anomalies(offLane, extra, matching.unexpectedDown)
    }

    /**
     * Khoảng thời gian từng làn được giữ theo lệnh, từ giờ lệnh nhấn tới giờ lệnh nhả (không đệm), hoặc tới lúc cử chỉ
     * bị hủy hoặc bị từ chối (bộ điều khiển coi mọi làn đã nhả).
     */
    private fun heldIntervals(sent: List<GestureRecord>, all: List<GestureRecord>, laneCount: Int): List<List<Interval>> {
        val items = ArrayList<Item>()
        for (g in sent) for (c in g.changes) {
            if (c.lane !in 0 until laneCount) continue
            items += Item(g.sentNanos + c.offsetMs * NS_PER_MS, if (c.down) Step.PRESS else Step.RELEASE, c.lane)
        }
        for (g in all) if (g.isLost()) items += Item(g.resultNanos ?: g.sentNanos, Step.RESET, null)
        items.sortWith(compareBy<Item>({ it.at }, { it.step }))
        val result = List(laneCount) { ArrayList<Interval>() }
        val open = arrayOfNulls<Interval>(laneCount)
        for (item in items) {
            val lane = item.lane
            when (item.step) {
                Step.RESET -> for (l in 0 until laneCount) { open[l]?.end = item.at; open[l] = null }
                Step.RELEASE -> { open[lane!!]?.end = item.at; open[lane] = null }
                Step.PRESS -> {
                    open[lane!!]?.end = item.at
                    open[lane] = Interval(item.at).also { result[lane] += it }
                }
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

    // ---- Bài 1

    /** Với mỗi làn, thời gian giữ (ms) của các lần nhấn theo thứ tự trong [scenario]. */
    private fun holdsByLane(scenario: Scenario, laneCount: Int): List<List<Long>> {
        val downAt = LongArray(laneCount) { -1L }
        val out = List(laneCount) { ArrayList<Long>() }
        for (c in scenario.changes) {
            if (c.lane !in 0 until laneCount) continue
            if (c.down) downAt[c.lane] = c.atMs
            else if (downAt[c.lane] >= 0) { out[c.lane] += c.atMs - downAt[c.lane]; downAt[c.lane] = -1 }
        }
        return out
    }

    private fun scoreTaps(scenario: Scenario, matching: Matching, laneCount: Int): TapsResult {
        val expectedByLevel = HashMap<Long, Int>()
        holdsByLane(scenario, laneCount).forEach { l -> l.forEach { expectedByLevel.merge(it, 1, Int::plus) } }
        val levelList = expectedByLevel.keys.sorted()
        val taps = pairTaps(matching, laneCount, levelList)
        val received = HashMap<Long, Int>()
        for ((d, u) in taps) {
            val level = d.level ?: continue
            if (d.event != null && u?.event != null) received.merge(level, 1, Int::plus)
        }
        val samples = ArrayList<Sample>()
        for ((key, list) in matching.cmds) {
            if (key.part != TouchTestPart.TAPS) continue
            for (c in list) {
                val e = c.event ?: continue
                samples += Sample(c.down, c.level, e.handledNanos - c.atNanos, e.eventNanos - c.atNanos, e.handledNanos - e.eventNanos)
            }
        }
        val levels = levelList.map { h ->
            val of = samples.filter { it.level == h }
            HoldLevelStats(
                h, expectedByLevel.getValue(h), received[h] ?: 0,
                stats(of.filter { it.down }.map { it.total }), stats(of.filterNot { it.down }.map { it.total }),
            )
        }
        return TapsResult(levels, levels.sumOf { maxOf(0, it.expected - it.received) }, samples)
    }

    /**
     * Ghép lệnh nhấn với lệnh nhả kế tiếp cùng làn của bài 1 và gán mức giữ (mức gần nhất trong [levels]) cho cả hai.
     * Lệnh nhấn không có lệnh nhả tương ứng thì không có mức.
     */
    private fun pairTaps(matching: Matching, laneCount: Int, levels: List<Long>): List<Pair<Cmd, Cmd?>> {
        val maxHold = (levels.lastOrNull() ?: return emptyList()) + TAP_PAIR_SLACK_MS
        val out = ArrayList<Pair<Cmd, Cmd?>>()
        for (lane in 0 until laneCount) {
            val downs = matching.cmds[MatchKey(TouchTestPart.TAPS, lane, true)].orEmpty()
            val ups = matching.cmds[MatchKey(TouchTestPart.TAPS, lane, false)].orEmpty()
            var ui = 0
            for (d in downs) {
                while (ui < ups.size && ups[ui].atNanos <= d.atNanos) ui++
                val u = ups.getOrNull(ui)?.takeIf { it.atNanos - d.atNanos <= maxHold * NS_PER_MS }
                if (u != null) {
                    val holdMs = (u.atNanos - d.atNanos).toDouble() / NS_PER_MS
                    val level = levels.minBy { abs(it - holdMs) }
                    d.level = level
                    u.level = level
                    ui++
                }
                out += d to u
            }
        }
        return out
    }

    // ---- Bài 2

    private fun scoreRandom(
        input: TouchTestInput,
        touches: List<TouchRecord>,
        held: List<List<Interval>>,
        laneCount: Int,
    ): RandomResult {
        val gestures = input.gestures.filter { it.part == TouchTestPart.RANDOM }
        val cancelEvents = touches.filter { it.part == TouchTestPart.RANDOM && it.action == TouchAction.CANCEL }
            .map { it.eventNanos }.distinct().size
        val order = checkRandomOrder(input.randomScenario, touches, gestures, held, laneCount)
        val perMinute = cancelsByMinute(gestures, input.randomScenario)
        val durationMinutes = (input.randomScenario.changes.lastOrNull()?.atMs ?: RANDOM_DURATION_MS)
            .coerceAtLeast(1).toDouble() / MS_PER_MINUTE
        return RandomResult(
            gestures.count { it.isLost() }, cancelEvents, order.first, order.second,
            perMinute, perMinute.sumOf { it.count } / durationMinutes,
        )
    }

    /** Số cử chỉ CANCELLED của từng phút, tính từ lúc bài 2 bắt đầu (suy ra từ cử chỉ đầu tiên). */
    private fun cancelsByMinute(gestures: List<GestureRecord>, scenario: Scenario): List<MinuteCancels> {
        val first = gestures.minByOrNull { it.sentNanos } ?: return emptyList()
        val startNanos = first.sentNanos - (scenario.changes.firstOrNull()?.atMs ?: 0L) * NS_PER_MS
        val durationMs = scenario.changes.lastOrNull()?.atMs ?: RANDOM_DURATION_MS
        val minutes = ceil(durationMs.toDouble() / MS_PER_MINUTE).toInt().coerceAtLeast(1)
        val counts = IntArray(minutes)
        for (g in gestures) if (g.outcome == GestureOutcome.CANCELLED) {
            val minute = ((g.sentNanos - startNanos) / (MS_PER_MINUTE * NS_PER_MS)).toInt().coerceIn(0, minutes - 1)
            counts[minute]++
        }
        return counts.mapIndexed { i, n -> MinuteCancels(i + 1, n) }
    }

    /**
     * So thứ tự nhấn/nhả của bài 2 theo từng làn (xem [TouchTestScorer]). Trả (số chỗ lệch, độ lệch thời gian giữ ns).
     * Độ lệch thời gian giữ chỉ tính các cặp trước lần hủy đầu tiên.
     */
    private fun checkRandomOrder(
        scenario: Scenario,
        touches: List<TouchRecord>,
        gestures: List<GestureRecord>,
        held: List<List<Interval>>,
        laneCount: Int,
    ): Pair<Int, List<Long>> {
        if (gestures.isEmpty()) return 0 to emptyList()
        val markers = gestures.filter { it.isLost() }.map { it.resultNanos ?: it.sentNanos }.sorted()
        val rec = touches.filter { it.part == TouchTestPart.RANDOM && it.lane != null }
        val firstCancel = (markers + rec.filter { it.action == TouchAction.CANCEL }.map { it.eventNanos }).minOrNull()
        val scenarioHolds = holdsByLane(scenario, laneCount)
        val scenarioCount = IntArray(laneCount)
        scenario.changes.forEach { if (it.lane in 0 until laneCount) scenarioCount[it.lane]++ }
        var mismatches = 0
        val deviations = ArrayList<Long>()
        for (lane in 0 until laneCount) {
            val events = rec.filter { it.lane == lane }.sortedBy { it.eventNanos }
            var expectDown = true
            var forgiven = false
            var mi = 0
            var received = 0
            var downs = 0
            var lastDown = 0L
            fun markersUpTo(t: Long) {
                while (mi < markers.size && markers[mi] <= t) {
                    if (!expectDown || heldDuring(held[lane], markers[mi] - 1, markers[mi] - 1)) forgiven = true
                    mi++
                }
            }
            for (e in events) {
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
                        if (expectDown) {
                            if (!forgiven) mismatches++
                        } else if (firstCancel == null || e.eventNanos < firstCancel) {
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
        return mismatches to deviations
    }

    // ---- Tiêu chí

    private fun partStatus(part: TouchTestPart, run: Boolean, criteria: List<Criterion>) = when {
        !run -> PartStatus.NOT_RUN
        criteria.any { it.part == part && it.status == CriterionStatus.FAILED } -> PartStatus.FAILED
        else -> PartStatus.PASSED
    }

    private class CriteriaBuilder {
        val list = ArrayList<Criterion>()

        fun add(code: CriterionCode, part: TouchTestPart?, status: CriterionStatus, m: Double?, t: Double?, u: CriterionUnit) {
            list += Criterion(code, part, status, m, t, u)
        }

        /** Tiêu chí đạt khi đo được và `m ≤ t`. Bài chưa chạy thì NOT_RUN. */
        fun limit(code: CriterionCode, part: TouchTestPart?, run: Boolean, m: Double?, t: Double, u: CriterionUnit) {
            val status = when {
                !run -> CriterionStatus.NOT_RUN
                m != null && m <= t -> CriterionStatus.PASSED
                else -> CriterionStatus.FAILED
            }
            add(code, part, status, if (run) m else null, t, u)
        }

        fun info(code: CriterionCode, part: TouchTestPart, run: Boolean, m: Double?, u: CriterionUnit) =
            add(code, part, if (run) CriterionStatus.INFO else CriterionStatus.NOT_RUN, if (run) m else null, null, u)
    }

    private fun buildCriteria(
        taps: TapsResult,
        random: RandomResult,
        anomalies: Anomalies,
        tapsRun: Boolean,
        randomRun: Boolean,
        valid: Boolean,
    ): List<Criterion> {
        val b = CriteriaBuilder()
        val tp = TouchTestPart.TAPS
        b.limit(CriterionCode.TAPS_ALL_RECEIVED, tp, tapsRun, taps.missing.toDouble(), 0.0, CriterionUnit.COUNT)
        val press = taps.samples.filter { it.down }.map { it.total }.sorted()
        val release = taps.samples.filterNot { it.down }.map { it.total }.sorted()
        latencyLimits(
            b, tapsRun, press,
            CriterionCode.TAPS_PRESS_P95_MINUS_P50, CriterionCode.TAPS_PRESS_P99_MINUS_P50, CriterionCode.TAPS_PRESS_P95,
        )
        latencyLimits(
            b, tapsRun, release,
            CriterionCode.TAPS_RELEASE_P95_MINUS_P50, CriterionCode.TAPS_RELEASE_P99_MINUS_P50, CriterionCode.TAPS_RELEASE_P95,
        )
        val slow = listOf(press, release).sumOf { sorted ->
            val p50 = percentile(sorted, 50) ?: return@sumOf 0
            sorted.count { it - p50 > SLOW_OVER_P50_MS * NS_PER_MS }
        }
        b.info(CriterionCode.TAPS_MAX_LATENCY, tp, tapsRun, ms(taps.samples.maxOfOrNull { it.total }), CriterionUnit.MS)
        b.info(CriterionCode.TAPS_SLOW_COUNT, tp, tapsRun, slow.toDouble(), CriterionUnit.COUNT)

        val rp = TouchTestPart.RANDOM
        b.limit(CriterionCode.RANDOM_NO_CANCELLED_GESTURES, rp, randomRun, random.lost.toDouble(), 0.0, CriterionUnit.COUNT)
        b.limit(CriterionCode.RANDOM_NO_CANCEL_EVENTS, rp, randomRun, random.cancelEvents.toDouble(), 0.0, CriterionUnit.COUNT)
        b.limit(CriterionCode.RANDOM_ORDER_MATCHES, rp, randomRun, random.mismatches.toDouble(), 0.0, CriterionUnit.COUNT)
        b.info(CriterionCode.RANDOM_CANCELS_PER_MINUTE, rp, randomRun, random.cancelsPerMinute, CriterionUnit.PER_MINUTE)
        val dev = stats(random.deviationsNanos)
        b.info(CriterionCode.RANDOM_HOLD_DEVIATION_P50, rp, randomRun, dev.p50Ms, CriterionUnit.MS)
        b.info(CriterionCode.RANDOM_HOLD_DEVIATION_P95, rp, randomRun, dev.p95Ms, CriterionUnit.MS)
        b.info(CriterionCode.RANDOM_HOLD_DEVIATION_MAX, rp, randomRun, dev.maxMs, CriterionUnit.MS)

        b.limit(CriterionCode.ANOMALY_OFF_LANE, null, true, anomalies.offLane.toDouble(), 0.0, CriterionUnit.COUNT)
        b.limit(CriterionCode.ANOMALY_EXTRA_POINTERS, null, true, anomalies.extraPointers.toDouble(), 0.0, CriterionUnit.COUNT)
        b.limit(CriterionCode.ANOMALY_UNEXPECTED_DOWN, null, true, anomalies.unexpectedDown.toDouble(), 0.0, CriterionUnit.COUNT)

        if (valid) {
            for ((part, run) in listOf(tp to tapsRun, rp to randomRun)) {
                if (!run) b.add(CriterionCode.PART_NOT_RUN, part, CriterionStatus.FAILED, null, null, CriterionUnit.COUNT)
            }
        }
        return b.list
    }

    /** Ba ngưỡng độ trễ của một loại (nhấn hoặc nhả) từ mẫu [sorted] (ns, đã sắp tăng). */
    private fun latencyLimits(
        b: CriteriaBuilder,
        run: Boolean,
        sorted: List<Long>,
        spread95: CriterionCode,
        spread99: CriterionCode,
        p95Code: CriterionCode,
    ) {
        val p50 = percentile(sorted, 50)
        val p95 = percentile(sorted, 95)
        val p99 = percentile(sorted, 99)
        val tp = TouchTestPart.TAPS
        b.limit(spread95, tp, run, if (p50 != null && p95 != null) ms(p95 - p50) else null, MAX_P95_MINUS_P50_MS.toDouble(), CriterionUnit.MS)
        b.limit(spread99, tp, run, if (p50 != null && p99 != null) ms(p99 - p50) else null, MAX_P99_MINUS_P50_MS.toDouble(), CriterionUnit.MS)
        b.limit(p95Code, tp, run, ms(p95), MAX_P95_MS.toDouble(), CriterionUnit.MS)
    }

    // ---- Thống kê

    /** Phân vị nearest-rank của [sorted] (đã sắp tăng); `null` khi rỗng. */
    private fun percentile(sorted: List<Long>, p: Int): Long? {
        if (sorted.isEmpty()) return null
        val rank = ((p.toLong() * sorted.size + 99) / 100).toInt().coerceIn(1, sorted.size)
        return sorted[rank - 1]
    }

    private fun stats(valuesNs: List<Long>): LatencyStats {
        val s = valuesNs.sorted()
        return LatencyStats(s.size, ms(percentile(s, 50)), ms(percentile(s, 95)), ms(percentile(s, 99)), ms(s.lastOrNull()))
    }
}
