package io.github.ireinamaid150700.skiptale.core.touchtest

import io.github.ireinamaid150700.skiptale.core.touch.GestureOutcome
import io.github.ireinamaid150700.skiptale.core.touch.LanePoint
import io.github.ireinamaid150700.skiptale.core.touch.PressKind
import java.util.Collections
import java.util.IdentityHashMap
import kotlin.math.abs
import kotlin.math.ceil

/**
 * Đầu vào bộ chấm.
 *
 * @property lanePoints điểm của các làn; số phần tử là số làn hợp lệ.
 * @property scenarios kịch bản của các bài đã lên kế hoạch chạy trong lần này (một bài có trong đây mà không có cử chỉ
 *   nào là "chưa chạy", và làm lần chạy hợp lệ trượt); bài không có trong đây thì bỏ qua hoàn toàn.
 * @property gestures mọi cử chỉ đã gửi, mọi bài.
 * @property touches mọi sự kiện chạm màn thử nhận được.
 * @property interruptions các việc làm gián đoạn lần chạy.
 * @property partStartNanos giờ bắt đầu của từng bài đã chạy, ns, cùng gốc `System.nanoTime`; giờ dự kiến của một
 *   thay đổi trong kịch bản = giờ này + `atMs`.
 * @property partEndNanos giờ từng bài dừng (hết kịch bản hoặc bị ngắt), ns; thiếu khi bài đó chưa chạy.
 * @property accessibilityFlagSupported Android 12 trở lên (xem [isHandTouch]).
 * @property rules các lần luật né của bộ điều khiển đổi một lô (xem [RuleRecord]).
 *
 * Một bài "chưa chạy" khi [gestures] không có cử chỉ nào của bài đó.
 */
data class TouchTestInput(
    val lanePoints: List<LanePoint>,
    val scenarios: Map<TouchTestPart, Scenario>,
    val gestures: List<GestureRecord>,
    val touches: List<TouchRecord>,
    val interruptions: List<Interruption>,
    val partStartNanos: Map<TouchTestPart, Long>,
    val partEndNanos: Map<TouchTestPart, Long>,
    val accessibilityFlagSupported: Boolean,
    val rules: List<RuleRecord> = emptyList(),
) {
    /** Kịch bản của [part]; rỗng khi bài đó không được lên kế hoạch. */
    fun scenario(part: TouchTestPart): Scenario = scenarios[part] ?: Scenario(part, 0, emptyList())
}

/**
 * Một sự kiện hủy của hệ thống được coi là có báo trước nếu có dòng UNAVOIDABLE cùng bài trong khoảng này trước nó, ms.
 * Dòng UNAVOIDABLE ghi lúc gửi cử chỉ; log 20:24 cho thấy ColorOS hủy 2–14 ms sau lần nhấn làm đủ 3 ngón, nên cửa sổ
 * 50 ms đủ rộng cho độ trễ đó mà không gộp nhầm các lần hủy ở chỗ khác.
 */
const val UNAVOIDABLE_LOOKBACK_MS = 50L

/** Bài 3: `pointerId` lớn nhất cho phép của một cú chạm (Android cấp mã ngón từ 0 tới 9). */
const val MAX_POINTER_ID = 9

/** Độ lệch tối đa so với điểm của làn, px. */
const val MAX_LANE_OFFSET_PX = 20f

/** Cử chỉ bị hủy cách chạm tay không quá khoảng này thì lần chạy Không hợp lệ, ms. */
const val CANCEL_NEAR_HAND_MS = 100L

/** Từ lúc màn thử xử lý cú chạm vào nút Dừng tới lúc ghi lần dừng không quá khoảng này, ms. */
const val STOP_PRESS_WINDOW_MS = 200L

/** Ngưỡng bài 1 cho độ trễ lúc nhấn và lúc nhả (tính riêng): p95 − p50, ms. */
const val MAX_P95_MINUS_P50_MS = 8L

/** Ngưỡng bài 1 (nhấn và nhả riêng): p99 − p50, ms. */
const val MAX_P99_MINUS_P50_MS = 20L

/** Ngưỡng bài 1 (nhấn và nhả riêng): p95, ms. */
const val MAX_P95_MS = 40L

/** Độ chậm hơn p50 để tính vào số "lần chậm" tham khảo, ms. */
const val SLOW_OVER_P50_MS = 50L

/** Bài 2: sự kiện chỉ ghép với lệnh có giờ dự kiến không sớm hơn nó quá khoảng này, ms. */
const val MATCH_WINDOW_MS = 150L

/** Sự kiện được phép đến sớm hơn giờ dự kiến của lệnh tới khoảng này (đồng hồ sự kiện chia ms), ms. */
const val MATCH_AHEAD_MS = 2L

/**
 * Bộ chấm màn Thử chạm.
 *
 * **Ghép sự kiện với lệnh.** Mỗi lệnh nhấn/nhả lấy từ [GestureRecord.changes] (bỏ cử chỉ REJECTED vì chưa hề gửi;
 * cử chỉ CANCELLED vẫn tính), giờ dự kiến = `sentNanos + offsetMs·10⁶`. Xét các sự kiện DOWN (hoặc UP) không phải chạm
 * tay theo `eventNanos` tăng dần, riêng từng (bài, làn, loại):
 * - Bài 1: sự kiện ghép với lệnh gửi gần nhất trước nó (cho phép sớm tới [MATCH_AHEAD_MS]), nếu lệnh đó chưa ghép;
 *   không giới hạn độ trễ, nên một lần tới chậm vẫn là một độ trễ lớn chứ không phải lần mất.
 * - Bài 2: sự kiện ghép với lệnh chưa ghép có giờ dự kiến gần giờ sự kiện nhất trong khoảng từ [MATCH_WINDOW_MS] trước
 *   tới [MATCH_AHEAD_MS] sau.
 *
 * Sự kiện DOWN không ghép được (kể cả sự kiện không thuộc bài nào) là "làn nhận chạm khi không có lệnh". Lệnh không
 * có sự kiện là lần nhấn/nhả không nhận được và không làm lệch các lần ghép sau.
 *
 * **Bài 1: nhận đủ.** Mỗi lần nhấn trong kịch bản là một mục cần nhận, mức giữ lấy từ kịch bản. Lệnh nhấn (và lệnh nhả)
 * được gắn với lần nhấn có giờ dự kiến (`partStartNanos + atMs`) gần nhất cùng làn. Một lần nhấn là "nhận đủ" khi lệnh
 * nhấn ghép được DOWN và lệnh nhả ghép được UP; lần nhấn không có lệnh nào được gửi là thiếu.
 *
 * **Phân vị** nearest-rank: với n mẫu sắp tăng, phân vị p là phần tử thứ ⌈p·n/100⌉ (đếm từ 1). Ba ngưỡng độ trễ của
 * bài 1 tính riêng cho nhấn và cho nhả; số gộp chỉ để tham khảo.
 *
 * **Số con trỏ.** Số làn đang giữ theo lệnh tính ở giờ của lệnh đã ghép với sự kiện (làn nhả cùng lúc vẫn tính là
 * đang giữ, làn của chính sự kiện luôn tính). Sự kiện không có lệnh (MOVE, DOWN thừa) tính các làn giữ từ 50 ms
 * trước tới 1 ms sau giờ sự kiện. Khi cử chỉ bị hủy hoặc bị từ chối, mọi làn coi như nhả từ lúc có kết quả.
 *
 * **Cử chỉ ngắt lượt** ([GestureRecord.runBreak]): cặp nhả rồi nhấn lại cùng làn, cùng mốc là lệnh thật, được ghép
 * với sự kiện như mọi lệnh. Khi so thứ tự bài 2, cặp UP+DOWN đã nhận đủ bị bỏ qua (lần giữ vẫn tính là một, từ lần
 * nhấn gốc tới lần nhả thật). Cặp có hai sự kiện lệch giờ (nốt giữ bị gián đoạn thật) tính một chỗ sai thứ tự, kể cả
 * khi bài 2 có hủy; thiếu một trong hai thì sự kiện còn lại làm sai thứ tự như thường. Cử chỉ ngắt lượt bị REJECTED
 * không tính vào số lần ngắt.
 *
 * **Bài 2, thứ tự.** Theo từng làn, sự kiện nhận được phải xen kẽ DOWN, UP bắt đầu bằng DOWN; khi không có hủy nào,
 * số sự kiện phải bằng số trong kịch bản. Làn đang giữ lúc cử chỉ bị hủy hoặc bị từ chối được bỏ qua việc so cho tới
 * DOWN kế tiếp của nó. Cách này không phụ thuộc cách ghép lệnh ở trên.
 *
 * **Bài 3** so thứ tự y như bài 2, với các chỉnh sau cho luật né của bộ điều khiển ([RuleRecord], cũng áp cho bài 2):
 * lần nhấn bị bỏ ([RuleKind.DROPPED]) không còn trong kịch bản mong đợi (số lần nhấn, nhả của làn giảm đi, và độ lệch thời
 * gian giữ ghép đúng các nốt còn lại); nốt ngắn bị nhả sớm vẫn xen kẽ đúng nên không sai; độ lệch thời gian giữ ở bài 3
 * chỉ tính nốt giữ. Cử chỉ ngắt lượt chủ động hay ngắt lúc chạm trần là cử chỉ ngắt lượt như thường.
 *
 * **Bài đã lên kế hoạch.** Chỉ các bài có trong [TouchTestInput.scenarios] được chấm; một bài trong đó mà không có cử chỉ
 * nào là "chưa chạy" và làm lần chạy hợp lệ trượt, bài ngoài đó thì không có tiêu chí nào.
 */
object TouchTestScorer {
    private const val NS_PER_MS = 1_000_000L
    private const val SLACK_NS = NS_PER_MS
    private const val LATE_NS = 50 * NS_PER_MS
    internal const val MS_PER_MINUTE = 60_000L

    private class Cmd(val part: TouchTestPart, val lane: Int, val down: Boolean, val atNanos: Long) {
        var event: TouchRecord? = null
        var level: Long? = null

        /** Với lệnh của cặp ngắt lượt: lệnh kia của cặp (nhả ↔ nhấn lại cùng làn, cùng mốc). */
        var breakPartner: Cmd? = null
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

    private class OrderResult(val mismatches: Int, val holdDeviationsNanos: List<Long>)

    /** Kết quả của một bài so thứ tự (bài 2 hoặc bài 3). */
    private class OrderedPartResult(
        val lost: Int,
        val rejected: Int,
        val cancelled: Int,
        val cancelEvents: Int,
        val cancelEventNanos: List<Long>,
        val unexplainedCancels: Int,
        val maxPointerId: Int,
        val order: OrderResult,
        val rules: RuleStats,
        val cancelsByMinute: List<MinuteCancels>,
        val cancelsPerMinute: Double?,
        val breaksByMinute: List<MinuteBreaks>,
        val breaksPerMinute: Double?,
        val cancelEventsByMinute: List<MinuteCancelEvents>,
        val cancelEventsPerMinute: Double?,
    )

    /** Số liệu các luật né của một bài, xem [CriterionCode.GAME_EARLY_RELEASES] và các mã kế tiếp. */
    private class RuleStats(
        val earlyReleases: Int,
        val unavoidable: Int,
        val dropped: Int,
        val delayed: Int,
        val maxDelayMs: Long?,
        val maxShortOfMinMs: Long?,
        val breaks: Int,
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

        val planned = input.scenarios.keys
        val tapsRun = input.gestures.any { it.part == TouchTestPart.TAPS }
        val randomRun = input.gestures.any { it.part == TouchTestPart.RANDOM }
        val gameRun = input.gestures.any { it.part == TouchTestPart.GAME }
        val taps = scoreTaps(input, matching, laneCount)
        val random = scoreOrdered(input, TouchTestPart.RANDOM, touches, held, matching, laneCount)
        val game = scoreOrdered(input, TouchTestPart.GAME, touches, held, matching, laneCount)

        val maxNewPresses = input.gestures.maxOfOrNull { it.newPressesInRun } ?: 0
        val ran = mapOf(TouchTestPart.TAPS to tapsRun, TouchTestPart.RANDOM to randomRun, TouchTestPart.GAME to gameRun)
        val systemCancels = systemCancelRecords(input.touches)
        val cancelsWithoutUnavoidable =
            if (ran.values.any { it }) countSystemCancelsWithoutUnavoidable(systemCancels, input.rules) else null
        val criteria = buildCriteria(
            taps, random, game, anomalies, maxNewPresses, cancelsWithoutUnavoidable, planned, ran, firstInvalid == null,
        )
        val partStatus = TouchTestPart.entries.filter { it in planned }.associateWith { partStatus(it, ran.getValue(it), criteria) }
        val anomalyFailed = criteria.any { it.part == null && it.status == CriterionStatus.FAILED }
        val verdict = when {
            firstInvalid != null -> Verdict.INVALID
            partStatus.isNotEmpty() && partStatus.values.all { it == PartStatus.PASSED } && !anomalyFailed -> Verdict.PASSED_ON_TEST_SCREEN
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
            runBreaksPerMinute = if (randomRun) random.breaksPerMinute else null,
            runBreaksByMinute = if (randomRun) random.breaksByMinute else emptyList(),
            holdDeviation = if (randomRun) stats(random.order.holdDeviationsNanos) else null,
            gameHoldDeviation = if (gameRun) stats(game.order.holdDeviationsNanos) else null,
            cancelEventsPerMinute = if (randomRun) random.cancelEventsPerMinute else null,
            cancelEventsByMinute = if (randomRun) random.cancelEventsByMinute else emptyList(),
            systemCanceledEvents = systemCancels.size,
            dodge = if (TouchTestPart.GAME in planned) {
                DodgeSummary(
                    partStatus.getValue(TouchTestPart.GAME), game.cancelEvents, game.unexplainedCancels,
                    if (gameRun) unavoidableCancels(input.rules, game.cancelEventNanos) else emptyList(),
                )
            } else null,
            systemCancelsWithoutUnavoidable = cancelsWithoutUnavoidable,
        )
    }

    // ---- Không hợp lệ

    /** Lý do Không hợp lệ đầu tiên theo thời gian (giờ, lý do), hoặc `null`. */
    private fun firstInvalid(input: TouchTestInput, hand: List<TouchRecord>): Pair<Long, InvalidReason>? {
        val candidates = ArrayList<Pair<Long, InvalidReason>>()
        input.interruptions.forEach { candidates += it.atNanos to it.reason }
        val stopPress = stopButtonPress(input.interruptions, hand)
        // Cú bấm Dừng không tính là chạm tay ở cả hai luật dưới đây (kể cả cử chỉ bị nó làm hủy).
        val hand = hand.filter { it !in stopPress }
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

    /**
     * Các bản ghi chạm tay của chính lần bấm nút Dừng. Cú chạm vào nút Dừng cũng là chạm tay và có giờ sự kiện sớm hơn
     * giờ ghi lần dừng [InvalidReason.USER_STOPPED] (ghi ngay khi màn thử xử lý cú chạm đó), nên không loại ra thì lý do
     * sớm nhất sẽ là chạm tay. Đó là các bản ghi cùng con trỏ, từ lần `DOWN` chạm tay mới nhất mà màn thử đã xử lý
     * không quá [STOP_PRESS_WINDOW_MS] trước lần dừng đầu tiên, tới lúc ghi lần dừng. Chạm tay ở chỗ khác không bị loại.
     */
    private fun stopButtonPress(interruptions: List<Interruption>, hand: List<TouchRecord>): Set<TouchRecord> {
        val stop = interruptions.filter { it.reason == InvalidReason.USER_STOPPED }.minByOrNull { it.atNanos }
            ?: return emptySet()
        val down = hand.filter {
            it.action == TouchAction.DOWN && it.handledNanos <= stop.atNanos &&
                stop.atNanos - it.handledNanos <= STOP_PRESS_WINDOW_MS * NS_PER_MS
        }.maxByOrNull { it.eventNanos } ?: return emptySet()
        return hand.filter {
            it.pointerId == down.pointerId && it.eventNanos >= down.eventNanos && it.eventNanos <= stop.atNanos
        }.toSet()
    }

    // ---- Lệnh và ghép

    private fun commands(sent: List<GestureRecord>): Map<MatchKey, List<Cmd>> {
        val out = HashMap<MatchKey, MutableList<Cmd>>()
        for (g in sent) {
            val made = g.changes.map { Cmd(g.part, it.lane, it.down, g.sentNanos + it.offsetMs * NS_PER_MS) }
            g.changes.forEachIndexed { i, c -> out.getOrPut(MatchKey(g.part, c.lane, c.down)) { ArrayList() } += made[i] }
            if (g.runBreak) pairBreakCommands(g, made)
        }
        out.values.forEach { list -> list.sortBy { it.atNanos } }
        return out
    }

    /** Cử chỉ ngắt lượt: ghép lệnh nhả với lệnh nhấn lại của cùng làn, cùng mốc. */
    private fun pairBreakCommands(g: GestureRecord, made: List<Cmd>) {
        for (i in g.changes.indices) {
            val up = g.changes[i]
            if (up.down) continue
            val j = g.changes.indices.firstOrNull {
                val c = g.changes[it]
                c.down && c.lane == up.lane && c.offsetMs == up.offsetMs
            } ?: continue
            made[i].breakPartner = made[j]
            made[j].breakPartner = made[i]
        }
    }

    /**
     * Cặp ngắt lượt mà UP lẫn DOWN đều đã nhận được. [events] là sự kiện của các cặp đó, bộ chấm bỏ qua khi so thứ
     * tự. [split] là số cặp của từng bài (bài 2 và bài 3) có hai sự kiện lệch giờ: Android tạo cả hai trong một bước,
     * nên lệch giờ nghĩa là nốt giữ bị gián đoạn thật.
     */
    private class BreakPairs(val events: Set<TouchRecord>, val split: Map<TouchTestPart, Int>)

    private fun receivedBreakPairs(matching: Matching): BreakPairs {
        val events = Collections.newSetFromMap(IdentityHashMap<TouchRecord, Boolean>())
        val split = HashMap<TouchTestPart, Int>()
        for (list in matching.cmds.values) for (c in list) {
            if (c.down) continue // mỗi cặp xét một lần, từ lệnh nhả
            val up = c.event ?: continue
            val down = c.breakPartner?.event ?: continue
            events += up
            events += down
            if (c.part != TouchTestPart.TAPS && up.eventNanos != down.eventNanos) split.merge(c.part, 1, Int::plus)
        }
        return BreakPairs(events, split)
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
            unexpected += if (key.part == TouchTestPart.TAPS) matchLatest(list, events, cmdTimeOf, key.down)
            else matchClosest(list, events, cmdTimeOf, key.down)
        }
        return Matching(cmds, cmdTimeOf, unexpected)
    }

    private fun bind(c: Cmd, e: TouchRecord, cmdTimeOf: IdentityHashMap<TouchRecord, Long>) {
        c.event = e
        cmdTimeOf[e] = c.atNanos
    }

    /** Bài 1: ghép với lệnh gửi gần nhất trước sự kiện. Trả số DOWN không ghép được. */
    private fun matchLatest(list: List<Cmd>, events: List<TouchRecord>, cmdTimeOf: IdentityHashMap<TouchRecord, Long>, down: Boolean): Int {
        var unexpected = 0
        var latest = -1
        for (e in events) {
            val limit = e.eventNanos + MATCH_AHEAD_MS * NS_PER_MS
            while (latest + 1 < list.size && list[latest + 1].atNanos <= limit) latest++
            val c = list.getOrNull(latest)
            if (c != null && c.event == null) bind(c, e, cmdTimeOf) else if (down) unexpected++
        }
        return unexpected
    }

    /** Bài 2: ghép với lệnh chưa ghép có giờ gần sự kiện nhất trong cửa sổ. Trả số DOWN không ghép được. */
    private fun matchClosest(list: List<Cmd>, events: List<TouchRecord>, cmdTimeOf: IdentityHashMap<TouchRecord, Long>, down: Boolean): Int {
        var unexpected = 0
        var start = 0
        for (e in events) {
            while (start < list.size && list[start].atNanos < e.eventNanos - MATCH_WINDOW_MS * NS_PER_MS) start++
            var best: Cmd? = null
            var i = start
            while (i < list.size && list[i].atNanos <= e.eventNanos + MATCH_AHEAD_MS * NS_PER_MS) {
                val c = list[i]
                if (c.event == null && (best == null || abs(c.atNanos - e.eventNanos) < abs(best.atNanos - e.eventNanos))) best = c
                i++
            }
            if (best != null) bind(best, e, cmdTimeOf) else if (down) unexpected++
        }
        return unexpected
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
            // Sự kiện đã ghép: đếm làn giữ ở giờ của lệnh. Sự kiện còn lại: đếm làn giữ từ LATE_NS trước tới SLACK_NS sau giờ sự kiện.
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

    /** Một lần nhấn của kịch bản bài 1 và các lệnh đã gửi gắn với nó. */
    private class TapSlot(val lane: Int, val level: Long, val downNanos: Long, val upNanos: Long) {
        var down: Cmd? = null
        var up: Cmd? = null
    }

    private fun tapSlots(scenario: Scenario, startNanos: Long, laneCount: Int): List<TapSlot> {
        val downAt = LongArray(laneCount) { -1L }
        val out = ArrayList<TapSlot>()
        for (c in scenario.changes) {
            if (c.lane !in 0 until laneCount) continue
            if (c.down) downAt[c.lane] = c.atMs
            else if (downAt[c.lane] >= 0) {
                out += TapSlot(c.lane, c.atMs - downAt[c.lane], startNanos + downAt[c.lane] * NS_PER_MS, startNanos + c.atMs * NS_PER_MS)
                downAt[c.lane] = -1
            }
        }
        return out
    }

    /** Gắn mỗi lệnh bài 1 với lần nhấn cùng làn có giờ dự kiến gần nhất; lệnh gần hơn thắng nếu hai lệnh cùng một lần nhấn. */
    private fun bindCommands(slots: List<TapSlot>, matching: Matching, laneCount: Int) {
        for (lane in 0 until laneCount) {
            val laneSlots = slots.filter { it.lane == lane }
            if (laneSlots.isEmpty()) continue
            for (down in booleanArrayOf(true, false)) {
                fun target(t: TapSlot) = if (down) t.downNanos else t.upNanos
                for (c in matching.cmds[MatchKey(TouchTestPart.TAPS, lane, down)].orEmpty()) {
                    val slot = laneSlots.minBy { abs(target(it) - c.atNanos) }
                    val old = if (down) slot.down else slot.up
                    if (old != null && abs(target(slot) - old.atNanos) <= abs(target(slot) - c.atNanos)) continue
                    old?.level = null
                    c.level = slot.level
                    if (down) slot.down = c else slot.up = c
                }
            }
        }
    }

    private fun scoreTaps(input: TouchTestInput, matching: Matching, laneCount: Int): TapsResult {
        val start = input.partStartNanos[TouchTestPart.TAPS]
        require(start != null || input.gestures.none { it.part == TouchTestPart.TAPS }) {
            "partStartNanos thiếu giờ bắt đầu của bài 1 dù bài 1 đã có cử chỉ"
        }
        val slots = tapSlots(input.scenario(TouchTestPart.TAPS), start ?: 0L, laneCount)
        if (start != null) bindCommands(slots, matching, laneCount)
        val samples = ArrayList<Sample>()
        for ((key, list) in matching.cmds) {
            if (key.part != TouchTestPart.TAPS) continue
            for (c in list) {
                val e = c.event ?: continue
                samples += Sample(c.down, c.level, e.handledNanos - c.atNanos, e.eventNanos - c.atNanos, e.handledNanos - e.eventNanos)
            }
        }
        val levels = slots.map { it.level }.distinct().sorted().map { h ->
            val of = samples.filter { it.level == h }
            val mine = slots.filter { it.level == h }
            HoldLevelStats(
                h, mine.size, mine.count { it.down?.event != null && it.up?.event != null },
                stats(of.filter { it.down }.map { it.total }), stats(of.filterNot { it.down }.map { it.total }),
            )
        }
        return TapsResult(levels, levels.sumOf { it.expected - it.received }, samples)
    }

    // ---- Bài 2 và bài 3

    /** Chấm một bài so thứ tự: [part] là bài 2 hoặc bài 3. Bài chưa chạy cho kết quả rỗng. */
    private fun scoreOrdered(
        input: TouchTestInput,
        part: TouchTestPart,
        touches: List<TouchRecord>,
        held: List<List<Interval>>,
        matching: Matching,
        laneCount: Int,
    ): OrderedPartResult {
        val gestures = input.gestures.filter { it.part == part }
        val cancelEventRecords = cancelEvents(touches) { it.part == part }
        val cancelEventTimes = cancelEventRecords.map { it.eventNanos }
        val start = input.partStartNanos[part]
        val rules = input.rules.filter { it.part == part }
        val end = input.partEndNanos[part]
        val order = checkOrder(
            part, input.scenario(part), start, end, rules, touches, gestures, held, receivedBreakPairs(matching), laneCount,
        )
        var cancels = emptyList<Int>()
        var breaks = emptyList<Int>()
        var cancelEventCounts = emptyList<Int>()
        var elapsedMinutes = 0.0
        if (start != null && end != null) {
            elapsedMinutes = (end - start).toDouble() / (MS_PER_MINUTE * NS_PER_MS)
            cancels = countByMinute(gestures, start, end) { it.outcome == GestureOutcome.CANCELLED }
            breaks = countByMinute(gestures, start, end) { it.runBreak && it.outcome != GestureOutcome.REJECTED }
            cancelEventCounts = countTimesByMinute(cancelEventTimes, start, end)
        }
        return OrderedPartResult(
            gestures.count { it.isLost() },
            gestures.count { it.outcome == GestureOutcome.REJECTED },
            gestures.count { it.outcome == GestureOutcome.CANCELLED },
            cancelEventRecords.size,
            cancelEventTimes,
            cancelEventRecords.count { !isExplained(it, rules) },
            touches.filter { it.part == part }.maxOfOrNull { it.pointerId } ?: 0,
            order, ruleStats(rules, gestures),
            cancels.mapIndexed { i, n -> MinuteCancels(i + 1, n) },
            if (elapsedMinutes > 0) cancels.sum() / elapsedMinutes else null,
            breaks.mapIndexed { i, n -> MinuteBreaks(i + 1, n) },
            if (elapsedMinutes > 0) breaks.sum() / elapsedMinutes else null,
            cancelEventCounts.mapIndexed { i, n -> MinuteCancelEvents(i + 1, n) },
            if (elapsedMinutes > 0) cancelEventCounts.sum() / elapsedMinutes else null,
        )
    }

    private fun ruleStats(rules: List<RuleRecord>, gestures: List<GestureRecord>) = RuleStats(
        earlyReleases = rules.filter { it.kind == RuleKind.EARLY_RELEASE }.sumOf { it.lanes.size },
        unavoidable = rules.count { it.kind == RuleKind.UNAVOIDABLE },
        dropped = rules.filter { it.kind == RuleKind.DROPPED }.sumOf { it.lanes.size },
        delayed = rules.count { it.kind == RuleKind.DELAYED },
        maxDelayMs = rules.filter { it.kind == RuleKind.DELAYED }.mapNotNull { it.delayMs }.maxOrNull(),
        maxShortOfMinMs = rules.filter { it.kind == RuleKind.UNAVOIDABLE }.flatMap { it.laneMs.values }.maxOrNull(),
        breaks = gestures.count { it.runBreak && it.outcome != GestureOutcome.REJECTED },
    )

    /** Các sự kiện [TouchAction.CANCEL] thỏa [match], mỗi sự kiện một lần dù có nhiều con trỏ (theo `eventNanos` khác nhau). */
    private fun cancelEvents(touches: List<TouchRecord>, match: (TouchRecord) -> Boolean): List<TouchRecord> =
        touches.filter { it.action == TouchAction.CANCEL && match(it) }.distinctBy { it.eventNanos }

    /** Các sự kiện hủy mang cờ [FLAG_CANCELED] và thuộc một bài: hệ thống Android đã giành chạm. */
    private fun systemCancelRecords(touches: List<TouchRecord>): List<TouchRecord> =
        cancelEvents(touches) { it.part != null && it.flags and FLAG_CANCELED != 0 }

    /**
     * Sự kiện hủy [e] đã được báo trước: có dòng UNAVOIDABLE cùng bài trong [rules] với giờ nằm trong
     * `[eventNanos − UNAVOIDABLE_LOOKBACK_MS, eventNanos]`.
     */
    private fun isExplained(e: TouchRecord, rules: List<RuleRecord>): Boolean =
        rules.any { it.coversCancel(e.part, e.eventNanos) }

    /**
     * Dòng UNAVOIDABLE cùng bài [part] có giờ trong `[cancelNanos − UNAVOIDABLE_LOOKBACK_MS, cancelNanos]`, tức sự kiện hủy
     * ở [cancelNanos] nằm trong `[atNanos, atNanos + UNAVOIDABLE_LOOKBACK_MS]` của dòng này.
     */
    private fun RuleRecord.coversCancel(part: TouchTestPart?, cancelNanos: Long): Boolean =
        kind == RuleKind.UNAVOIDABLE && this.part == part && cancelNanos - atNanos in 0..UNAVOIDABLE_LOOKBACK_MS * NS_PER_MS

    /** Số sự kiện hủy của hệ thống mà ngay trước đó (trong [UNAVOIDABLE_LOOKBACK_MS]) không có dòng UNAVOIDABLE cùng bài. */
    private fun countSystemCancelsWithoutUnavoidable(systemCancels: List<TouchRecord>, rules: List<RuleRecord>): Int =
        systemCancels.count { !isExplained(it, rules) }

    /**
     * Tỉ lệ hủy sau lần không né được của Bài 3, theo số ngón ([RuleRecord.fingersInWindow]): 3 ngón là
     * [FingerGroup.THREE], từ 4 là [FingerGroup.FOUR_PLUS], bỏ lần có `null` hoặc dưới 3. Một lần không né được "bị hủy"
     * khi có ít nhất một sự kiện hủy ([cancelNanos]) trong `[atNanos, atNanos + UNAVOIDABLE_LOOKBACK_MS]`; một sự kiện hủy
     * có thể làm bị hủy nhiều lần không né được.
     */
    private fun unavoidableCancels(rules: List<RuleRecord>, cancelNanos: List<Long>): List<UnavoidableCancels> {
        val cases = rules.filter { it.kind == RuleKind.UNAVOIDABLE && it.part == TouchTestPart.GAME }
        return FingerGroup.entries.map { group ->
            val inGroup = cases.filter { c ->
                val fingers = c.fingersInWindow ?: return@filter false
                if (group == FingerGroup.THREE) fingers == 3 else fingers >= 4
            }
            UnavoidableCancels(
                group, inGroup.size,
                inGroup.count { c -> cancelNanos.any { c.coversCancel(TouchTestPart.GAME, it) } },
            )
        }
    }

    /** Số cử chỉ thỏa [match] của từng phút đã chạy, từ [startNanos] tới [endNanos]. */
    private fun countByMinute(gestures: List<GestureRecord>, startNanos: Long, endNanos: Long, match: (GestureRecord) -> Boolean): List<Int> =
        countTimesByMinute(gestures.filter(match).map { it.sentNanos }, startNanos, endNanos)

    /** Số mốc giờ [times] rơi vào từng phút đã chạy, từ [startNanos] tới [endNanos]; mốc ngoài khoảng dồn vào phút đầu hoặc cuối. */
    private fun countTimesByMinute(times: List<Long>, startNanos: Long, endNanos: Long): List<Int> {
        val minuteNanos = MS_PER_MINUTE * NS_PER_MS
        val minutes = ceil((endNanos - startNanos).toDouble() / minuteNanos).toInt().coerceAtLeast(1)
        val counts = IntArray(minutes)
        for (t in times) counts[((t - startNanos) / minuteNanos).toInt().coerceIn(0, minutes - 1)]++
        return counts.toList()
    }

    /**
     * Các lần nhấn của [scenario] theo từng làn (theo thứ tự), mỗi lần kèm thời gian giữ (ms), kiểu nốt và giờ nhấn
     * theo lịch, trừ các lần nhấn bị bỏ ([RuleKind.DROPPED] trong [rules], tính từ giờ bắt đầu [startNanos]): mỗi làn bị
     * bỏ loại lần nhấn chưa bị loại có `atMs` gần nhất với giờ của bản ghi.
     */
    private fun expectedNotes(scenario: Scenario, startNanos: Long?, rules: List<RuleRecord>, laneCount: Int): List<List<ExpectedNote>> {
        val downAt = LongArray(laneCount) { -1L }
        val downKind = arrayOfNulls<PressKind>(laneCount)
        val out = List(laneCount) { ArrayList<ExpectedNote>() }
        for (c in scenario.changes) {
            if (c.lane !in 0 until laneCount) continue
            if (c.down) { downAt[c.lane] = c.atMs; downKind[c.lane] = c.kind }
            else if (downAt[c.lane] >= 0) {
                out[c.lane] += ExpectedNote(downAt[c.lane], c.atMs - downAt[c.lane], downKind[c.lane]!!)
                downAt[c.lane] = -1
            }
        }
        if (startNanos != null) {
            for (r in rules.filter { it.kind == RuleKind.DROPPED }) {
                val at = (r.atNanos - startNanos).toDouble() / NS_PER_MS
                for (lane in r.lanes) {
                    if (lane !in 0 until laneCount) continue
                    val victim = out[lane].minByOrNull { abs(it.atMs - at) } ?: continue
                    out[lane].remove(victim)
                }
            }
        }
        return out
    }

    private class ExpectedNote(val atMs: Long, val holdMs: Long, val kind: PressKind)

    /**
     * So thứ tự nhấn/nhả của bài 2 hoặc bài 3 ([part]) theo từng làn (xem [TouchTestScorer]). Sự kiện của [breaks] (cặp
     * ngắt lượt đã nhận đủ UP và DOWN) không tham gia việc so này; mỗi cặp lệch giờ tính một chỗ sai, dù có hủy hay không.
     * Lần nhấn bị bỏ ([rules]) không còn trong số lần nhấn và nhả mong đợi. Độ lệch thời gian giữ chỉ tính các cặp trước
     * lần hủy đầu tiên, và ở bài 3 chỉ với nốt giữ (nốt ngắn có thể bị nhả sớm có chủ ý). Khi bài dừng giữa chừng
     * ([endNanos] có giá trị), chỉ các lần nhấn có giờ theo lịch (`startNanos + atMs`) không muộn hơn [endNanos] được đòi;
     * phần kịch bản chưa chạy tới không tính là thiếu.
     */
    private fun checkOrder(
        part: TouchTestPart,
        scenario: Scenario,
        startNanos: Long?,
        endNanos: Long?,
        rules: List<RuleRecord>,
        touches: List<TouchRecord>,
        gestures: List<GestureRecord>,
        held: List<List<Interval>>,
        breaks: BreakPairs,
        laneCount: Int,
    ): OrderResult {
        if (gestures.isEmpty()) return OrderResult(0, emptyList())
        val markers = gestures.filter { it.isLost() }.map { it.resultNanos ?: it.sentNanos }.sorted()
        val rec = touches.filter { it.part == part && it.lane != null && it !in breaks.events }
        val firstCancel = (markers + rec.filter { it.action == TouchAction.CANCEL }.map { it.eventNanos }).minOrNull()
        val expected = expectedNotes(scenario, startNanos, rules, laneCount)
        // Bài dừng giữa chừng: chỉ đòi các lần nhấn có giờ theo lịch không muộn hơn lúc dừng.
        val dueMs = if (startNanos != null && endNanos != null) (endNanos - startNanos).toDouble() / NS_PER_MS else null
        val scenarioCount = IntArray(laneCount) { lane -> expected[lane].count { dueMs == null || it.atMs <= dueMs } * 2 }
        var mismatches = breaks.split[part] ?: 0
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
                            val note = expected[lane].getOrNull(downs - 1)
                            val counted = part != TouchTestPart.GAME || note?.kind == PressKind.HOLD
                            if (note != null && counted) deviations += abs((e.eventNanos - lastDown) - note.holdMs * NS_PER_MS)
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
        random: OrderedPartResult,
        game: OrderedPartResult,
        anomalies: Anomalies,
        maxNewPresses: Int,
        systemCancelsWithoutUnavoidable: Int?,
        planned: Set<TouchTestPart>,
        ran: Map<TouchTestPart, Boolean>,
        valid: Boolean,
    ): List<Criterion> {
        val b = CriteriaBuilder()
        val tapsRun = ran.getValue(TouchTestPart.TAPS)
        val randomRun = ran.getValue(TouchTestPart.RANDOM)
        val gameRun = ran.getValue(TouchTestPart.GAME)
        if (TouchTestPart.TAPS in planned) {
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
        }

        if (TouchTestPart.RANDOM in planned) {
            val rp = TouchTestPart.RANDOM
            b.limit(CriterionCode.RANDOM_NO_CANCELLED_GESTURES, rp, randomRun, random.lost.toDouble(), 0.0, CriterionUnit.COUNT)
            b.limit(CriterionCode.RANDOM_NO_CANCEL_EVENTS, rp, randomRun, random.cancelEvents.toDouble(), 0.0, CriterionUnit.COUNT)
            b.limit(CriterionCode.RANDOM_ORDER_MATCHES, rp, randomRun, random.order.mismatches.toDouble(), 0.0, CriterionUnit.COUNT)
            b.info(CriterionCode.RANDOM_CANCELS_PER_MINUTE, rp, randomRun, random.cancelsPerMinute, CriterionUnit.PER_MINUTE)
            b.info(CriterionCode.RANDOM_CANCEL_EVENTS_PER_MINUTE, rp, randomRun, random.cancelEventsPerMinute, CriterionUnit.PER_MINUTE)
            b.info(CriterionCode.RANDOM_RUN_BREAKS_PER_MINUTE, rp, randomRun, random.breaksPerMinute, CriterionUnit.PER_MINUTE)
            b.info(CriterionCode.RANDOM_DROPPED, rp, randomRun, random.rules.dropped.toDouble(), CriterionUnit.COUNT)
            val dev = stats(random.order.holdDeviationsNanos)
            b.info(CriterionCode.RANDOM_HOLD_DEVIATION_P50, rp, randomRun, dev.p50Ms, CriterionUnit.MS)
            b.info(CriterionCode.RANDOM_HOLD_DEVIATION_P95, rp, randomRun, dev.p95Ms, CriterionUnit.MS)
            b.info(CriterionCode.RANDOM_HOLD_DEVIATION_MAX, rp, randomRun, dev.maxMs, CriterionUnit.MS)
        }

        if (TouchTestPart.GAME in planned) {
            val gp = TouchTestPart.GAME
            val r = game.rules
            b.limit(CriterionCode.GAME_UNEXPLAINED_CANCELS, gp, gameRun, game.unexplainedCancels.toDouble(), 0.0, CriterionUnit.COUNT)
            b.limit(CriterionCode.GAME_REJECTED_GESTURES, gp, gameRun, game.rejected.toDouble(), 0.0, CriterionUnit.COUNT)
            b.limit(CriterionCode.GAME_ORDER_MATCHES, gp, gameRun, game.order.mismatches.toDouble(), 0.0, CriterionUnit.COUNT)
            b.limit(CriterionCode.GAME_MAX_POINTER_ID, gp, gameRun, game.maxPointerId.toDouble(), MAX_POINTER_ID.toDouble(), CriterionUnit.COUNT)
            b.info(CriterionCode.GAME_NO_CANCELLED_GESTURES, gp, gameRun, game.cancelled.toDouble(), CriterionUnit.COUNT)
            b.info(CriterionCode.GAME_NO_CANCEL_EVENTS, gp, gameRun, game.cancelEvents.toDouble(), CriterionUnit.COUNT)
            b.info(CriterionCode.GAME_EARLY_RELEASES, gp, gameRun, r.earlyReleases.toDouble(), CriterionUnit.COUNT)
            b.info(CriterionCode.GAME_UNAVOIDABLE, gp, gameRun, r.unavoidable.toDouble(), CriterionUnit.COUNT)
            b.info(CriterionCode.GAME_DROPPED, gp, gameRun, r.dropped.toDouble(), CriterionUnit.COUNT)
            b.info(CriterionCode.GAME_DELAYED, gp, gameRun, r.delayed.toDouble(), CriterionUnit.COUNT)
            b.info(CriterionCode.GAME_MAX_DELAY_MS, gp, gameRun, r.maxDelayMs?.toDouble(), CriterionUnit.MS)
            b.info(CriterionCode.GAME_MAX_SHORT_OF_MIN_MS, gp, gameRun, r.maxShortOfMinMs?.toDouble(), CriterionUnit.MS)
            b.info(CriterionCode.GAME_RUN_BREAKS, gp, gameRun, r.breaks.toDouble(), CriterionUnit.COUNT)
            b.info(CriterionCode.GAME_CANCEL_EVENTS_PER_MINUTE, gp, gameRun, game.cancelEventsPerMinute, CriterionUnit.PER_MINUTE)
        }

        b.limit(CriterionCode.ANOMALY_OFF_LANE, null, true, anomalies.offLane.toDouble(), 0.0, CriterionUnit.COUNT)
        b.limit(CriterionCode.ANOMALY_EXTRA_POINTERS, null, true, anomalies.extraPointers.toDouble(), 0.0, CriterionUnit.COUNT)
        b.limit(CriterionCode.ANOMALY_UNEXPECTED_DOWN, null, true, anomalies.unexpectedDown.toDouble(), 0.0, CriterionUnit.COUNT)
        b.add(CriterionCode.RUN_MAX_NEW_PRESSES, null, CriterionStatus.INFO, maxNewPresses.toDouble(), null, CriterionUnit.COUNT)
        b.add(
            CriterionCode.SYSTEM_CANCELS_WITHOUT_UNAVOIDABLE, null, CriterionStatus.INFO,
            systemCancelsWithoutUnavoidable?.toDouble(), null, CriterionUnit.COUNT,
        )

        if (valid) {
            for (part in TouchTestPart.entries) {
                if (part in planned && !ran.getValue(part)) {
                    b.add(CriterionCode.PART_NOT_RUN, part, CriterionStatus.FAILED, null, null, CriterionUnit.COUNT)
                }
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
