package io.github.ireinamaid150700.skiptale.core.touch.android

import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import io.github.ireinamaid150700.skiptale.core.touch.ChangeBatch
import io.github.ireinamaid150700.skiptale.core.touch.ControllerEvent
import io.github.ireinamaid150700.skiptale.core.touch.GestureOutcome
import io.github.ireinamaid150700.skiptale.core.touch.LaneChange
import io.github.ireinamaid150700.skiptale.core.touch.LanePoint
import io.github.ireinamaid150700.skiptale.core.touch.MAX_LANES
import io.github.ireinamaid150700.skiptale.core.touch.MAX_NEW_PRESSES_PER_RUN
import io.github.ireinamaid150700.skiptale.core.touch.MultiLaneTouchController
import io.github.ireinamaid150700.skiptale.core.touch.PressKind
import io.github.ireinamaid150700.skiptale.core.touch.TouchRules
import io.github.ireinamaid150700.skiptale.core.touch.batchChanges
import io.github.ireinamaid150700.skiptale.core.touchtest.ACCESSIBILITY_DEVICE_ID
import io.github.ireinamaid150700.skiptale.core.touchtest.CriterionCode
import io.github.ireinamaid150700.skiptale.core.touchtest.FLAG_IS_ACCESSIBILITY_EVENT
import io.github.ireinamaid150700.skiptale.core.touchtest.GAME_DEFAULT_SEED
import io.github.ireinamaid150700.skiptale.core.touchtest.GestureRecord
import io.github.ireinamaid150700.skiptale.core.touchtest.RANDOM_DEFAULT_SEED
import io.github.ireinamaid150700.skiptale.core.touchtest.RANDOM_DURATION_MS
import io.github.ireinamaid150700.skiptale.core.touchtest.RuleKind
import io.github.ireinamaid150700.skiptale.core.touchtest.RuleRecord
import io.github.ireinamaid150700.skiptale.core.touchtest.Scenario
import io.github.ireinamaid150700.skiptale.core.touchtest.TOOL_TYPE_UNKNOWN
import io.github.ireinamaid150700.skiptale.core.touchtest.TouchAction
import io.github.ireinamaid150700.skiptale.core.touchtest.TouchRecord
import io.github.ireinamaid150700.skiptale.core.touchtest.TouchTestInput
import io.github.ireinamaid150700.skiptale.core.touchtest.TouchTestReport
import io.github.ireinamaid150700.skiptale.core.touchtest.TouchTestScorer
import io.github.ireinamaid150700.skiptale.core.touchtest.Verdict
import io.github.ireinamaid150700.skiptale.core.touchtest.generateGameChanges
import io.github.ireinamaid150700.skiptale.core.touchtest.generateGameScenario
import io.github.ireinamaid150700.skiptale.core.touchtest.generateRandomScenario
import org.junit.Test
import kotlin.random.Random

/**
 * Dẫn chiếu `MEI14`, `AS14`, `IDP14`... theo bảng khóa ở đầu AndroidGestureSimulator.kt (tag android-14.0.0_r1).
 *
 * Cho [MultiLaneTouchController] chạy qua bộ giả quy tắc nhận cử chỉ của Android, trên đồng hồ ảo.
 * Bộ sinh kịch bản ở đây tự viết, không dùng bộ sinh của màn thử.
 */
class ControllerAgainstAndroidRulesTest {
    private val lanes = List(MAX_LANES) { LanePoint(120.25f + 170f * it, 540.2f + 3f * it) }

    private fun px(p: LanePoint) = Math.round(p.x) to Math.round(p.y)

    /** Làn của một điểm (đã làm tròn) trên màn hình. */
    private fun laneAt(p: Pair<Int, Int>): Int = lanes.indexOfFirst { px(it) == p }.also { check(it >= 0) { "điểm lạ $p" } }

    // ------------------------------------------------------------------ bộ sinh kịch bản

    /**
     * Kịch bản ngẫu nhiên theo [seed]: 6 làn, hợp âm 2-3 làn, thỉnh thoảng đủ 6 làn, giữ 50 ms-3 s và vài lần 5-10 s,
     * nhả rồi nhấn lại cùng làn cách ≥ 30 ms, đoạn dày ~30 thay đổi/giây (10 s cuối mỗi phút).
     */
    private fun generate(seed: Long, durationMs: Long, limitPressesPerRun: Boolean = true): List<LaneChange> {
        val rnd = Random(seed)
        val freeAt = LongArray(MAX_LANES) // sớm nhất có thể nhấn lại
        val downUntil = LongArray(MAX_LANES) // lúc nhả của lần nhấn gần nhất
        // Lượt chạm liên tục = từ ngón đầu tiên tới lúc nhả hết. Android chỉ cấp được 10 id con trỏ mỗi lượt
        // (MEI14:436-438, 506-516), nên mặc định mỗi lượt có ≤ 10 lần nhấn mới.
        var runPresses = 0
        val out = ArrayList<LaneChange>()
        var t = 0L
        var nextSix = 30_000L

        fun press(lane: Int, at: Long, hold: Long) {
            out += LaneChange(at, lane, down = true)
            out += LaneChange(at + hold, lane, down = false)
            freeAt[lane] = at + hold + MIN_REPRESS_MS + rnd.nextLong(0, 300)
            downUntil[lane] = at + hold
            runPresses++
        }

        while (t < durationMs) {
            val dense = (t % 60_000) >= 50_000
            if (t >= nextSix) {
                // Chờ mọi làn rảnh rồi giữ đủ 6 làn, nhả lệch nhau vài chục ms.
                t = maxOf(t, freeAt.max())
                runPresses = 0
                for (lane in 0 until MAX_LANES) press(lane, t, rnd.nextLong(400, 1500) + lane * rnd.nextLong(0, 40))
                t += 1600
                nextSix = t + 30_000
                continue
            }
            if (downUntil.all { it < t }) runPresses = 0
            val free = (0 until MAX_LANES).filter { freeAt[it] <= t }.shuffled(rnd)
            if (free.isEmpty()) {
                t += 10
                continue
            }
            fun hold(): Long = when {
                dense -> rnd.nextLong(MIN_HOLD_MS, 150)
                rnd.nextInt(100) < 3 -> rnd.nextLong(LONG_HOLD_MIN_MS, LONG_HOLD_MAX_MS)
                rnd.nextInt(100) < 70 -> rnd.nextLong(MIN_HOLD_MS, 600)
                else -> rnd.nextLong(600, 3_000)
            }
            val size = if (free.size >= 2 && rnd.nextInt(100) < 25) rnd.nextInt(2, minOf(3, free.size) + 1) else 1
            if (limitPressesPerRun && runPresses + size > MAX_PRESSES_PER_RUN) {
                // Chờ nhả hết rồi mới mở lượt mới.
                t = maxOf(t, downUntil.max()) + 5
                continue
            }
            for (lane in free.take(size)) press(lane, t, hold())
            t += if (dense) rnd.nextLong(60, 75) else rnd.nextLong(100, 600)
        }
        return out.sortedWith(compareBy({ it.atMs }, { it.down }, { it.lane }))
    }

    private fun maxPressesPerRun(changes: List<LaneChange>): Int {
        val held = HashSet<Int>()
        var run = 0
        var best = 0
        for (c in changes) {
            if (c.down) {
                if (held.isEmpty()) run = 0
                held += c.lane
                run++
                best = maxOf(best, run)
            } else {
                held -= c.lane
            }
        }
        return best
    }

    /** Số thay đổi nhiều nhất trong một cửa sổ trượt 1 s. */
    private fun maxChangesPerSecond(changes: List<LaneChange>): Int {
        var best = 0
        var lo = 0
        for (hi in changes.indices) {
            while (changes[hi].atMs - changes[lo].atMs >= DENSITY_WINDOW_MS) lo++
            best = maxOf(best, hi - lo + 1)
        }
        return best
    }

    /** Ràng buộc của bộ sinh: kiểm cho mọi seed dùng trong test. */
    private fun assertGeneratorConstraints(changes: List<LaneChange>, context: String, limitedRuns: Boolean = true) {
        assertWithMessage(context).that(changes.size).isAtLeast(MIN_CHANGES)
        assertWithMessage(context).that(maxHeld(changes)).isEqualTo(MAX_LANES)
        if (limitedRuns) assertWithMessage(context).that(maxPressesPerRun(changes)).isAtMost(MAX_PRESSES_PER_RUN)
        // Đoạn dày phải tới DENSE_TARGET_CHANGES_PER_SECOND; bộ sinh vượt mức này vì hợp âm.
        assertWithMessage(context).that(maxChangesPerSecond(changes)).isAtLeast(DENSE_TARGET_CHANGES_PER_SECOND)
        assertWithMessage(context).that(maxChangesPerSecond(changes)).isAtMost(DENSE_MAX_CHANGES_PER_SECOND)
        val byLane = changes.groupBy { it.lane }
        for ((lane, cs) in byLane) {
            cs.zipWithNext().forEach { (x, y) ->
                if (x.down) {
                    assertWithMessage("$context lane $lane hold").that(y.down).isFalse()
                    assertWithMessage("$context lane $lane hold").that(y.atMs - x.atMs).isAtLeast(MIN_HOLD_MS)
                } else {
                    assertWithMessage("$context lane $lane re-press").that(y.down).isTrue()
                    assertWithMessage("$context lane $lane re-press").that(y.atMs - x.atMs).isAtLeast(MIN_REPRESS_MS)
                }
            }
        }
        val holds = byLane.values.flatMap { cs -> cs.chunked(2).map { it[1].atMs - it[0].atMs } }
        assertWithMessage(context).that(holds.any { it in LONG_HOLD_MIN_MS..LONG_HOLD_MAX_MS }).isTrue()
        assertWithMessage(context).that(holds.all { it <= LONG_HOLD_MAX_MS }).isTrue()
        assertWithMessage(context).that(changes.filter { it.down }.groupBy { it.atMs }.values.any { it.size in 2..3 }).isTrue()
    }

    private fun maxHeld(changes: List<LaneChange>): Int {
        val held = HashSet<Int>()
        var best = 0
        for (c in changes) {
            if (c.down) held += c.lane else held -= c.lane
            best = maxOf(best, held.size)
        }
        return best
    }

    // ------------------------------------------------------------------ dàn dựng

    private class Rig(
        lanes: List<LanePoint>,
        injectLatencyMs: Long = AndroidGestureSimulator.DEFAULT_LATENCY_MS,
        resultLatencyMs: Long = AndroidGestureSimulator.DEFAULT_LATENCY_MS,
    ) {
        val sim = AndroidGestureSimulator(injectLatencyMs = injectLatencyMs, resultLatencyMs = resultLatencyMs)
        val fake = FakeGestureInjector(sim)
        val events = ArrayList<ControllerEvent>()

        /** Sự kiện của bộ điều khiển xen với lúc kết quả cử chỉ được đưa về, theo thứ tự xảy ra. */
        val timeline = ArrayList<Any>()
        val controller = MultiLaneTouchController(lanes, fake, { sim.scheduler.nowNanos }, { delayNanos, action ->
            sim.scheduler.postAt(sim.scheduler.nowMs + (delayNanos + 999_999) / 1_000_000) { action() }
        }, listener = {
            events += it
            timeline += it
            fake.onControllerEvent(it) // như AccessibilityLaneDispatcher.forget() khi có Reset
        })

        init {
            fake.resultSink = { id, outcome ->
                timeline += Delivered(id, outcome)
                controller.onGestureResult(id, outcome)
            }
        }

        val resets get() = events.filterIsInstance<ControllerEvent.Reset>()
        val results get() = events.filterIsInstance<ControllerEvent.Result>()

        fun at(ms: Long, block: () -> Unit) {
            sim.scheduler.postAt(ms, block)
        }

        fun runTo(ms: Long) = sim.scheduler.runUntil(ms)
    }

    /** Kết quả của cử chỉ [id] được đưa về bộ điều khiển. */
    private data class Delivered(val id: Long, val outcome: GestureOutcome)

    private fun failureContext(rig: Rig): String =
        "anomalies=${rig.sim.screen.anomalies.take(5)} dropped=${rig.sim.screen.dropped.take(3).map { it.reason + " @" + it.timeMs }} " +
            "results=${rig.results.filter { it.outcome != GestureOutcome.COMPLETED }.take(5)} resets=${rig.resets.take(3)} " +
            "buildErrors=${rig.fake.dispatches.filter { it.buildError != null }.take(3)}"

    private fun assertWithCtx(rig: Rig, what: String, actual: Any?, expected: Any?) {
        assertWithMessage("$what. ${failureContext(rig)}").that(actual).isEqualTo(expected)
    }

    /** Nhóm kiểm không phụ thuộc độ trễ: không từ chối, không hủy, không đặt lại, không lỗi dựng. */
    private fun assertNoFailures(rig: Rig) {
        val ctx = failureContext(rig)
        assertWithMessage(ctx).that(rig.results.filter { it.outcome != GestureOutcome.COMPLETED }).isEmpty()
        assertWithMessage(ctx).that(rig.resets).isEmpty()
        assertWithMessage(ctx).that(rig.fake.dispatches.filter { !it.accepted || it.buildError != null }).isEmpty()
    }

    private fun runScenario(
        seed: Long,
        injectLatencyMs: Long = AndroidGestureSimulator.DEFAULT_LATENCY_MS,
        resultLatencyMs: Long = AndroidGestureSimulator.DEFAULT_LATENCY_MS,
        durationMs: Long = 600_000L,
    ) {
        val label = "seed $seed, trễ $injectLatencyMs/$resultLatencyMs ms"
        val changes = generate(seed, durationMs)
        assertGeneratorConstraints(changes, label)
        runChanges(changes, label, injectLatencyMs, resultLatencyMs, requireRunBreak = false)
    }

    /**
     * Chạy [changes] qua bộ điều khiển và bộ giả, rồi kiểm: không lỗi, mã ngón không trùng và không tới 10, trần số
     * lần nhấn mỗi lượt, trạng thái sau từng lô khớp kịch bản trừ đúng các làn mà luật né đã báo (bỏ lần nhấn, nhả sớm),
     * lô gửi đúng hạn (cộng thời gian đợi đã báo), thứ tự nhấn/nhả từng làn khớp kịch bản (trừ nốt bị bỏ và cặp UP+DOWN
     * cùng thời điểm của cử chỉ ngắt lượt), và trên màn không có lúc nào 3 ngón cùng đặt xuống chưa tới
     * [TouchRules.thirdFingerWindowMs] mà bộ điều khiển không báo [ControllerEvent.Unavoidable]. Trả bộ dàn dựng để
     * test kiểm thêm.
     */
    private fun runChanges(
        changes: List<LaneChange>,
        label: String,
        injectLatencyMs: Long,
        resultLatencyMs: Long,
        requireRunBreak: Boolean,
    ): Rig {
        val batches: List<ChangeBatch> = batchChanges(changes)
        val rig = Rig(lanes, injectLatencyMs, resultLatencyMs)
        val base = BASE_MS

        // Bộ điều khiển có thể hoãn lô khi còn cử chỉ chưa báo kết quả, nên `held` ngay sau apply không phải mốc kiểm;
        // trạng thái từng lô được kiểm qua màn hình ở cuối hàm, sau mỗi cử chỉ hoàn thành.
        for (b in batches) rig.at(base + b.atMs) { rig.controller.apply(b) }
        rig.runTo(base + batches.last().atMs + 5_000)

        assertNoFailures(rig)
        assertWithCtx(rig, "$label chỉ số con trỏ", rig.sim.screen.anomalies, emptyList<ScreenAnomaly>())
        assertThat(rig.sim.screen.dropped).isEmpty()
        assertThat(rig.sim.screen.touching).isEmpty()
        assertThat(rig.controller.held).isEmpty()
        assertThat(rig.sim.injectorHeldCount).isEqualTo(0)
        // Không mã ngón nào tới 10 (id 10 là mã cạn của Android, MEI14:506-516) và không sự kiện nào có mã trùng.
        val maxPointerId = rig.sim.screen.received.maxOf { (_, e) -> e.pointers.maxOf { it.id } }
        assertWithMessage("$label mã ngón lớn nhất").that(maxPointerId).isAtMost(MAX_PRESSES_PER_RUN - 1)
        // Trần số lần nhấn mới mỗi lượt, và đường ngắt lượt có được đi qua.
        val sents = rig.events.filterIsInstance<ControllerEvent.Sent>()
        val maxNew = sents.maxOf { it.newPressesInRun }
        assertWithMessage("$label newPressesInRun lớn nhất").that(maxNew).isAtMost(MAX_NEW_PRESSES_PER_RUN)
        val runBreaks = rig.fake.dispatches.count { it.plan.breaksRun }
        if (requireRunBreak) assertWithMessage("$label số cử chỉ ngắt lượt").that(runBreaks).isAtLeast(1)
        // Mỗi cử chỉ báo kết quả đúng một lần.
        assertThat(rig.fake.outcomes.map { it.id }.distinct().size).isEqualTo(rig.fake.outcomes.size)
        assertThat(rig.fake.outcomes.size).isEqualTo(rig.fake.dispatches.count { it.accepted })

        // Mỗi cử chỉ: tập ngón trên màn ngay khi cử chỉ hoàn tất (ảnh chụp, ghép theo số thứ tự) bằng heldAfter của nó.
        for (d in rig.fake.dispatches) {
            val c = rig.sim.completions.single { it.sequence == d.sequence }
            assertWithCtx(rig, "$label cử chỉ ${d.id} màn hình", c.touchedPoints.map { laneAt(it) }.sorted(), d.plan.heldAfter.toList())
        }
        assertThat(rig.sim.completions.size).isEqualTo(rig.fake.dispatches.size)

        // Ghép từng lô với các sự kiện luật và cử chỉ của nó: bộ điều khiển xử lý xong lô này mới tới lô sau. Lô không đổi
        // gì so với trạng thái thật (chỉ nhả làn đã nhả sớm hoặc bị bỏ) thì không có sự kiện nào. Với từng lô có xử lý:
        //  - heldAfter bằng trạng thái thật trước lô, áp lô, trừ các làn bị bỏ và các làn nhả sớm mà bộ điều khiển báo;
        //  - cử chỉ được gửi muộn nhất sau giờ của lô một khoảng trễ tiêm + trễ báo kết quả + SEND_SLACK_MS, cộng thời
        //    gian đợi đã báo ([ControllerEvent.Delayed]).
        val ruleEvents = rig.events.filter { it !is ControllerEvent.Result && it !is ControllerEvent.Reset }
        val dispatchById = rig.fake.dispatches.associateBy { it.id }
        val deadlineMs = injectLatencyMs + resultLatencyMs + SEND_SLACK_MS
        val droppedNotes = IntArray(MAX_LANES)
        val held = HashSet<Int>()
        var next = 0
        var sentCount = 0
        for ((k, b) in batches.withIndex()) {
            val target = (held - b.released) + b.pressed
            if (target == held) continue
            val where = "$label lô $k t=${b.atMs}"
            var delayMs = 0L
            var dropped = emptySet<Int>()
            val early = HashSet<Int>()
            var sent: ControllerEvent.Sent? = null
            while (sent == null) {
                assertWithMessage("$where hết sự kiện").that(next).isLessThan(ruleEvents.size)
                when (val e = ruleEvents[next++]) {
                    is ControllerEvent.Delayed -> delayMs += e.delayMs
                    is ControllerEvent.Dropped -> dropped = e.lanes
                    is ControllerEvent.EarlyRelease -> early += e.heldMs.keys
                    is ControllerEvent.Unavoidable, is ControllerEvent.Risky -> Unit
                    is ControllerEvent.Sent -> sent = e
                    else -> error("$where sự kiện lạ $e")
                }
                if (sent == null && dropped.isNotEmpty() && target - dropped == held) break
            }
            dropped.forEach { droppedNotes[it]++ }
            if (sent == null) continue
            sentCount++
            val expected = (target - dropped - early).sorted()
            assertWithCtx(rig, "$where heldAfter", sent.plan.heldAfter.toList(), expected)
            val d = requireNotNull(dispatchById[sent.id])
            assertWithMessage("$where gửi lúc ${d.timeMs - base} ms, hạn $deadlineMs ms + đợi $delayMs ms sau giờ của lô")
                .that(d.timeMs - (base + b.atMs)).isAtMost(deadlineMs + delayMs)
            held.clear()
            held += expected
        }
        assertWithMessage("$label sự kiện chưa ghép với lô nào").that(ruleEvents.drop(next)).isEmpty()
        assertWithMessage("số cử chỉ so với số lô có gửi").that(rig.fake.dispatches.size).isEqualTo(sentCount)

        // Thứ tự nhấn/nhả từng làn khớp kịch bản (trừ nốt bị bỏ), đúng tọa độ làn. Cặp UP rồi DOWN của làn giữ tiếp tại
        // cử chỉ ngắt lượt không có trong kịch bản: chỉ bỏ cặp mà cả hai tới và cùng thời điểm sự kiện, và số cặp phải
        // khớp kế hoạch. Nhả sớm không đổi thứ tự của làn.
        var pairs = 0
        val onScreen = rig.sim.screen.transitions.groupBy { laneAt(Math.round(it.x) to Math.round(it.y)) }
            .mapValues { (_, list) ->
                val kept = ArrayList<Boolean>()
                var i = 0
                while (i < list.size) {
                    val a = list[i]
                    val b = list.getOrNull(i + 1)
                    if (!a.down && b != null && b.down && b.timeMs == a.timeMs) {
                        pairs++
                        i += 2
                    } else {
                        kept += a.down
                        i++
                    }
                }
                kept
            }
        val scripted = changes.groupBy { it.lane }
            .mapValues { (lane, v) -> v.map { it.down }.drop(2 * droppedNotes[lane]) }
            .filterValues { it.isNotEmpty() }
        assertThat(onScreen).isEqualTo(scripted)
        val plannedPairs = rig.fake.dispatches.filter { it.plan.breaksRun }.sumOf { d ->
            val released = d.plan.strokes.filter { !it.willContinue }.map { it.lane }.toSet()
            d.plan.strokes.filter { it.willContinue && !it.continuesPrevious && it.lane in released }.size
        }
        assertWithMessage("$label số cặp UP+DOWN").that(pairs).isEqualTo(plannedPairs)
        // Ngắt lượt chỉ xảy ra khi còn 1 ngón: mỗi cử chỉ ngắt lượt nhấn lại đúng một làn đang giữ, và nốt đang giữ ở
        // làn đó (lần nhấn gần nhất của làn trong kịch bản tính tới lúc gửi) là nốt giữ.
        for (s in rig.events.filterIsInstance<ControllerEvent.Sent>().filter { it.plan.breaksRun }) {
            val rePressed = s.plan.strokes.filter { !it.continuesPrevious && it.lane in s.heldBefore }.map { it.lane }
            assertWithMessage("$label cử chỉ ngắt lượt ${s.id} nhấn lại").that(rePressed).hasSize(1)
            val sentMs = s.atNanos / NS_PER_MS - base
            val note = changes.last { it.lane == rePressed.single() && it.down && it.atMs <= sentMs }
            assertWithMessage("$label cử chỉ ngắt lượt ${s.id} nốt").that(note.kind).isEqualTo(PressKind.HOLD)
        }

        // Luật 300 ms trên màn: mỗi lần có DOWN mà từ 3 ngón đang chạm đặt xuống chưa tới cửa sổ (ngón nhấn lại khi
        // ngắt lượt tính là vừa đặt xuống) phải rơi vào một cử chỉ mà bộ điều khiển báo không né được.
        val windowMs = TouchRules().thirdFingerWindowMs
        val downAt = HashMap<Int, Long>()
        val violations = ArrayList<Long>()
        for (t in rig.sim.screen.transitions) {
            if (!t.down) {
                downAt.remove(t.pointerId)
                continue
            }
            downAt[t.pointerId] = t.timeMs
            if (downAt.values.count { t.timeMs - it < windowMs } >= 3) violations += t.timeMs
        }
        val unavoidableAtMs = rig.events.filterIsInstance<ControllerEvent.Unavoidable>().map { it.atNanos / 1_000_000 }
        val unexplained = violations.filter { v -> unavoidableAtMs.none { v - it in 0..injectLatencyMs + STROKE_SLACK_MS } }
        assertWithMessage("$label lúc có 3 ngón trong cửa sổ mà không báo").that(unexplained).isEmpty()
        return rig
    }

    // ------------------------------------------------------------------ test

    @Test
    fun `long scenario seed 1`() = runScenario(1)

    @Test
    fun `long scenario seed 2`() = runScenario(2)

    @Test
    fun `long scenario seed 3`() = runScenario(3)

    @Test
    fun `long scenario seed 4`() = runScenario(4)

    @Test
    fun `long scenario with 5 ms injection and 10 ms result latency`() = runScenario(5, 5, 10)

    @Test
    fun `long scenario with 10 ms injection and 30 ms result latency`() = runScenario(6, 10, 30)

    @Test
    fun `generator is deterministic per seed and meets the constraints`() {
        val a = generate(7, 600_000)
        assertThat(generate(7, 600_000)).isEqualTo(a)
        assertThat(generate(8, 600_000)).isNotEqualTo(a)
        for (seed in 1L..8L) assertGeneratorConstraints(generate(seed, 600_000), "seed $seed")
    }

    @Test
    fun `stale cancel result arriving after a reset does not wipe the stroke map`() {
        // Tái hiện lỗi: press(0); ở 10 ms press(1), releaseAll, press(2); chạm thật ở 11 ms. Hai cử chỉ bị hủy,
        // bộ điều khiển đặt lại rồi gửi cử chỉ thường cho làn 2; kết quả hủy CŨ của cử chỉ trước đến sau đó.
        // Kết quả cũ đó KHÔNG được xóa `last[2]` (chỉ Reset mới xóa, như AccessibilityLaneDispatcher.forget() của app).
        val rig = Rig(lanes)
        rig.at(0) { rig.controller.press(0) }
        rig.at(10) {
            rig.controller.press(1)
            rig.controller.releaseAll()
            rig.controller.press(2)
        }
        rig.at(11) { rig.sim.realTouch() }
        rig.runTo(100)

        // Thứ tự: Reset, rồi cử chỉ thường cho làn 2, rồi kết quả hủy của cử chỉ gửi trước nó.
        val resetAt = rig.timeline.indexOfFirst { it is ControllerEvent.Reset }
        assertWithMessage("timeline=${rig.timeline}").that(resetAt).isAtLeast(0)
        val plainAt = rig.timeline.withIndex().indexOfFirst { (i, e) ->
            i > resetAt && e is ControllerEvent.Sent && e.plan.strokes.any { it.lane == 2 && !it.continuesPrevious }
        }
        assertWithMessage("timeline=${rig.timeline}").that(plainAt).isAtLeast(0)
        val plain = rig.timeline[plainAt] as ControllerEvent.Sent
        val staleAt = rig.timeline.withIndex().indexOfFirst { (i, e) ->
            i > plainAt && e is Delivered && e.outcome == GestureOutcome.CANCELLED && e.id < plain.id
        }
        assertWithMessage("không có kết quả hủy cũ đến sau cử chỉ thường; timeline=${rig.timeline}").that(staleAt).isAtLeast(0)

        val before = rig.events.size
        rig.at(150) { rig.controller.press(3) }
        rig.at(200) { rig.controller.releaseAll() }
        rig.runTo(400)
        val after = rig.events.drop(before)
        assertWithMessage(failureContext(rig))
            .that(after.filterIsInstance<ControllerEvent.Result>().filter { it.outcome != GestureOutcome.COMPLETED }).isEmpty()
        assertThat(rig.fake.dispatches.filter { it.buildError != null }).isEmpty()
        assertThat(rig.sim.screen.touching).isEmpty()
    }

    @Test
    fun `dispatch returning false gives REJECTED then a reset and the controller carries on`() {
        val rig = Rig(lanes)
        rig.sim.connected = false // AS14:1221-1222: dispatchGesture trả false
        rig.at(0) { rig.controller.press(0) }
        rig.runTo(10)
        assertThat(rig.fake.dispatches.single().accepted).isFalse()
        assertThat(rig.results.map { it.outcome }).containsExactly(GestureOutcome.REJECTED)
        assertThat(rig.resets).hasSize(1)
        assertThat(rig.controller.held).isEmpty()
        assertThat(rig.sim.screen.received).isEmpty()

        rig.sim.connected = true
        val before = rig.events.size
        rig.at(50) { rig.controller.press(1) }
        rig.at(100) { rig.controller.press(2) }
        rig.at(150) { rig.controller.release(1) }
        rig.at(200) { rig.controller.releaseAll() }
        rig.runTo(400)
        val after = rig.events.drop(before)
        assertThat(after.filterIsInstance<ControllerEvent.Reset>()).isEmpty()
        assertThat(after.filterIsInstance<ControllerEvent.Result>()).isNotEmpty()
        assertThat(after.filterIsInstance<ControllerEvent.Result>().map { it.outcome }.toSet())
            .containsExactly(GestureOutcome.COMPLETED)
        assertThat(rig.sim.screen.anomalies).isEmpty()
        assertThat(rig.sim.screen.touching).isEmpty()
    }

    @Test
    fun `gesture cancelled mid way makes the controller reset and carry on`() {
        val rig = Rig(lanes)
        rig.at(0) { rig.controller.press(0) }
        rig.at(40) { rig.controller.press(1) }
        rig.runTo(100)
        assertThat(rig.sim.screen.touching.keys).hasSize(2)
        assertThat(rig.controller.held).containsExactly(0, 1)

        // Cử chỉ nối tiếp bắt đầu, rồi có chạm tay khi sự kiện còn chờ tiêm.
        rig.at(150) { rig.controller.press(2) }
        rig.runTo(151) // injector đã xếp lịch DOWN của làn 2 (nét mới ở 1 ms) cho lúc 152
        assertThat(rig.sim.pendingEventCount).isGreaterThan(0)
        rig.sim.realTouch()
        rig.runTo(200)

        assertThat(rig.resets).hasSize(1)
        assertThat(rig.resets.single().lanesLost).containsAtLeast(0, 1)
        assertThat(rig.controller.held).isEmpty()
        assertThat(rig.sim.screen.touching).isEmpty()
        assertThat(rig.results.count { it.outcome == GestureOutcome.CANCELLED }).isEqualTo(1)

        // Chạy tiếp: nhấn, nhấn thêm, nhả dần, mọi cử chỉ sau đó được nhận.
        val before = rig.events.size
        rig.at(300) { rig.controller.press(3) }
        rig.at(340) { rig.controller.press(4) }
        rig.at(500) { rig.controller.release(3) }
        rig.at(560) { rig.controller.releaseAll() }
        rig.runTo(700)
        val after = rig.events.drop(before)
        assertThat(after.filterIsInstance<ControllerEvent.Reset>()).isEmpty()
        assertThat(after.filterIsInstance<ControllerEvent.Result>().filter { it.outcome != GestureOutcome.COMPLETED }).isEmpty()
        assertThat(after.filterIsInstance<ControllerEvent.Result>()).isNotEmpty()
        assertThat(rig.controller.held).isEmpty()
        assertThat(rig.sim.screen.touching).isEmpty()
        assertThat(rig.sim.screen.anomalies).isEmpty()
    }

    @Test
    fun `real touch while holding then a press is cancelled once, reset, then works`() {
        val rig = Rig(lanes)
        rig.at(0) { rig.controller.press(0) }
        rig.at(40) { rig.controller.press(1) }
        rig.runTo(100)
        // Không còn sự kiện chờ: Android hủy lặng lẽ, bộ điều khiển chưa biết (MEI14:341-344).
        rig.sim.realTouch()
        rig.runTo(120)
        assertThat(rig.sim.screen.touching).isEmpty()
        assertThat(rig.resets).isEmpty()

        // Cử chỉ nối kế tiếp bị Android hủy (MEI14:259), bộ điều khiển đặt lại đúng một lần.
        rig.at(200) { rig.controller.press(2) }
        rig.runTo(260)
        assertThat(rig.resets).hasSize(1)
        assertThat(rig.controller.held).isEmpty()
        assertThat(rig.results.count { it.outcome == GestureOutcome.CANCELLED }).isEqualTo(1)
        assertThat(rig.results.count { it.outcome == GestureOutcome.REJECTED }).isEqualTo(0)

        val before = rig.events.size
        rig.at(300) { rig.controller.press(3) }
        rig.at(360) { rig.controller.press(5) }
        rig.at(600) { rig.controller.releaseAll() }
        rig.runTo(800)
        val after = rig.events.drop(before)
        assertThat(after.filterIsInstance<ControllerEvent.Reset>()).isEmpty()
        assertThat(after.filterIsInstance<ControllerEvent.Result>().filter { it.outcome != GestureOutcome.COMPLETED }).isEmpty()
        assertThat(rig.sim.screen.touching).isEmpty()
        assertThat(rig.sim.screen.anomalies).isEmpty()
    }

    @Test
    fun `pressing lane 3 then lane 1 no longer gives a wrong POINTER_DOWN index`() {
        // Tái hiện tối thiểu: nét mới của làn 1 không được đứng trước nét nối của làn 3
        // (MEI14:456: chỉ số hành động = vị trí trong bước).
        val rig = Rig(lanes)
        rig.at(0) { rig.controller.press(3) }
        rig.at(50) { rig.controller.press(1) }
        rig.at(100) { rig.controller.apply(setOf(0), setOf(3)) } // vừa nhấn vừa nhả trong một cử chỉ
        rig.runTo(300)
        assertThat(rig.sim.screen.anomalies).isEmpty()
        assertThat(rig.sim.screen.dropped).isEmpty()
        assertThat(rig.sim.screen.touchedPoints.map { laneAt(it) }.sorted()).containsExactly(0, 1).inOrder()
        assertThat(rig.results.filter { it.outcome != GestureOutcome.COMPLETED }).isEmpty()
    }

    @Test
    fun `unlimited scenarios produce no duplicate pointer ids and break runs`() {
        for (seed in 11L..13L) {
            val changes = generate(seed, 600_000, limitPressesPerRun = false)
            assertGeneratorConstraints(changes, "seed $seed không giới hạn", limitedRuns = false)
            // Kịch bản cố ý vượt trần 10 lần nhấn mỗi lượt để buộc bộ điều khiển ngắt lượt.
            assertThat(maxPressesPerRun(changes)).isGreaterThan(MAX_PRESSES_PER_RUN)
            runChanges(
                changes, "seed $seed không giới hạn",
                AndroidGestureSimulator.DEFAULT_LATENCY_MS, AndroidGestureSimulator.DEFAULT_LATENCY_MS,
                requireRunBreak = true,
            )
        }
    }

    @Test
    fun `app random scenario with the default seed runs 10 virtual minutes without duplicate pointer ids`() {
        val scenario = generateRandomScenario(RANDOM_DEFAULT_SEED)
        assertThat(scenario.changes.last().atMs).isAtLeast(RANDOM_DURATION_MS - 60_000L)
        val rig = runChanges(
            scenario.changes, "bài 2 của app, seed $RANDOM_DEFAULT_SEED",
            AndroidGestureSimulator.DEFAULT_LATENCY_MS, AndroidGestureSimulator.DEFAULT_LATENCY_MS,
            requireRunBreak = true,
        )
        // Lần nhấn bị bỏ vì chạm trần chỉ là thông tin: bộ chấm vẫn cho Bài 2 đạt.
        val dropped = rig.events.filterIsInstance<ControllerEvent.Dropped>().sumOf { it.lanes.size }
        assertThat(dropped).isGreaterThan(0)
        val report = scoreRun(rig, scenario)
        assertWithMessage("${report.failedCriteria}").that(report.failedCriteria).isEmpty()
        assertThat(report.verdict).isEqualTo(Verdict.PASSED_ON_TEST_SCREEN)
        assertThat(report.measured(CriterionCode.RANDOM_ORDER_MATCHES)).isEqualTo(0.0)
        assertThat(report.measured(CriterionCode.RANDOM_DROPPED)).isEqualTo(dropped.toDouble())
    }

    /**
     * Bài 3 đi qua cả hai đường chạm trần (nhả sớm rồi ngắt lượt, và đợi nốt ngắn): có cử chỉ ngắt lúc chạm trần và có
     * lần đợi. Mỗi cử chỉ ngắt lượt chỉ đặt xuống 2 ngón khi chạm trần (nốt giữ nhấn lại và làn mới) và 1 ngón khi ngắt
     * chủ động. Đúng 4 lần ngắt lúc chạm trần mỗi kịch bản, ít nhất 2 lần đợi, lần đợi dài nhất ít nhất 15 ms, và không có
     * dòng Unavoidable nào trong 100 ms sau một cử chỉ ngắt lúc chạm trần.
     */
    private fun assertCapPaths(rig: Rig, label: String) {
        val breaks = rig.events.filterIsInstance<ControllerEvent.Sent>().filter { it.plan.breaksRun }
        val (capBreaks, proactive) = breaks.partition { s -> s.plan.strokes.any { !it.continuesPrevious && it.lane !in s.heldBefore } }
        for (s in capBreaks) assertWithMessage("$label cử chỉ ${s.id}").that(s.plan.changes().count { it.down }).isEqualTo(2)
        assertWithMessage("$label số lần ngắt lúc chạm trần").that(capBreaks.size).isEqualTo(CAP_BREAKS)
        val delays = rig.events.filterIsInstance<ControllerEvent.Delayed>()
        assertWithMessage("$label số lần đợi").that(delays.size).isAtLeast(CAP_MIN_DELAYS)
        assertWithMessage("$label lần đợi dài nhất").that(delays.maxOf { it.delayMs }).isAtLeast(CAP_LONGEST_DELAY_MS)
        for (s in capBreaks) {
            val after = rig.events.filter { it.atNanos >= s.atNanos && it.atNanos <= s.atNanos + CAP_AFTER_WINDOW_MS * NS_PER_MS }
            assertWithMessage("$label không Unavoidable sau cử chỉ ${s.id}").that(after.filterIsInstance<ControllerEvent.Unavoidable>()).isEmpty()
        }
        for (s in proactive) assertWithMessage("$label cử chỉ ${s.id}").that(s.plan.changes().count { it.down }).isEqualTo(1)
    }

    @Test
    fun `app game scenario with the default seed keeps to the Android rules and the ColorOS avoidance rules`() {
        val changes = generateGameChanges(GAME_DEFAULT_SEED)
        assertThat(changes.any { it.kind == PressKind.SHORT }).isTrue()
        val rig = runChanges(
            changes, "bài 3 của app, seed $GAME_DEFAULT_SEED",
            AndroidGestureSimulator.DEFAULT_LATENCY_MS, AndroidGestureSimulator.DEFAULT_LATENCY_MS,
            requireRunBreak = true,
        )
        // Bài 3 có đủ các đường của luật: nhả sớm, ngắt lượt chủ động, đợi nốt ngắn lúc chạm trần.
        assertThat(rig.events.filterIsInstance<ControllerEvent.EarlyRelease>()).isNotEmpty()
        val proactive = rig.events.filterIsInstance<ControllerEvent.Sent>().count { s ->
            s.plan.breaksRun && s.plan.heldAfter.size == 1 && s.heldBefore.size > 1 &&
                s.plan.strokes.none { !it.continuesPrevious && it.lane !in s.heldBefore }
        }
        assertThat(proactive).isAtLeast(1)
        assertCapPaths(rig, "bài 3 seed $GAME_DEFAULT_SEED")
    }

    /**
     * Đưa log của [rig], đã chạy [scenario] từ [BASE_MS], vào bộ chấm của màn Thử chạm, ghi như phần app
     * (TouchTestRun, TouchTestActivity): cử chỉ kèm kết quả, sự kiện chạm trên màn mang dấu của Trợ năng, các luật né.
     */
    private fun scoreRun(rig: Rig, scenario: Scenario): TouchTestReport {
        val part = scenario.part
        val results = rig.results.associateBy { it.id }
        val gestures = rig.events.filterIsInstance<ControllerEvent.Sent>().map { s ->
            val r = results[s.id]
            GestureRecord(
                part, s.id, s.atNanos, s.heldBefore.size, if (s.accepted) s.plan.heldAfter.size else s.heldBefore.size,
                s.plan.strokes.size, s.plan.changes(), r?.outcome, r?.atNanos, s.plan.breaksRun, s.newPressesInRun,
            )
        }
        val touches = rig.sim.screen.received.map { (_, e) ->
            val p = e.pointers[e.actionIndex]
            val action = when (e.action) {
                SimAction.DOWN, SimAction.POINTER_DOWN -> TouchAction.DOWN
                SimAction.UP, SimAction.POINTER_UP -> TouchAction.UP
                SimAction.MOVE -> TouchAction.MOVE
                SimAction.CANCEL -> TouchAction.CANCEL
            }
            val nanos = e.eventTime * NS_PER_MS
            TouchRecord(
                part, nanos, nanos + HANDLE_MS * NS_PER_MS, action, p.id, e.pointers.size, p.x, p.y,
                laneAt(Math.round(p.x) to Math.round(p.y)), 0f, ACCESSIBILITY_DEVICE_ID, TOOL_TYPE_UNKNOWN,
                FLAG_IS_ACCESSIBILITY_EVENT, 1f,
            )
        }
        val rules = rig.events.mapNotNull { e ->
            when (e) {
                is ControllerEvent.EarlyRelease -> RuleRecord(part, e.atNanos, RuleKind.EARLY_RELEASE, e.heldMs.keys, laneMs = e.heldMs)
                is ControllerEvent.Unavoidable -> RuleRecord(
                    part, e.atNanos, RuleKind.UNAVOIDABLE, e.pressed, laneMs = e.shortOfMinMs, fingersInWindow = e.fingersInWindow,
                )
                is ControllerEvent.Risky -> RuleRecord(
                    part, e.atNanos, RuleKind.RISKY, e.pressed, laneMs = e.shortOfMinMs, oldestAgeMs = e.oldestAgeMs,
                )
                is ControllerEvent.Dropped -> RuleRecord(part, e.atNanos, RuleKind.DROPPED, e.lanes, holds = e.holds)
                is ControllerEvent.Delayed -> RuleRecord(
                    part, e.atNanos, RuleKind.DELAYED, e.shortOfMinMs.keys, laneMs = e.shortOfMinMs, delayMs = e.delayMs,
                )
                else -> null
            }
        }
        val start = BASE_MS * NS_PER_MS
        val end = (BASE_MS + scenario.changes.last().atMs + 500) * NS_PER_MS
        return TouchTestScorer.score(
            TouchTestInput(
                lanes, mapOf(part to scenario), gestures, touches, emptyList(), mapOf(part to start), mapOf(part to end),
                accessibilityFlagSupported = true, rules = rules,
            ),
        )
    }

    private fun TouchTestReport.measured(code: CriterionCode) = criteria.single { it.code == code }.measured

    @Test
    fun `the touch test scorer passes part three as played by the controller on Android`() {
        val scenario = generateGameScenario(GAME_DEFAULT_SEED)
        val rig = runChanges(
            scenario.changes, "bài 3 chấm điểm", AndroidGestureSimulator.DEFAULT_LATENCY_MS,
            AndroidGestureSimulator.DEFAULT_LATENCY_MS, requireRunBreak = true,
        )
        val report = scoreRun(rig, scenario)
        assertWithMessage("${report.failedCriteria}").that(report.failedCriteria).isEmpty()
        assertThat(report.verdict).isEqualTo(Verdict.PASSED_ON_TEST_SCREEN)
        assertThat(report.measured(CriterionCode.GAME_ORDER_MATCHES)).isEqualTo(0.0)
        assertThat(report.measured(CriterionCode.GAME_EARLY_RELEASES))
            .isEqualTo(rig.events.filterIsInstance<ControllerEvent.EarlyRelease>().sumOf { it.heldMs.size }.toDouble())
        assertThat(report.measured(CriterionCode.GAME_DROPPED))
            .isEqualTo(rig.events.filterIsInstance<ControllerEvent.Dropped>().sumOf { it.lanes.size }.toDouble())
        assertThat(report.measured(CriterionCode.GAME_RUN_BREAKS)).isEqualTo(rig.fake.dispatches.count { it.plan.breaksRun }.toDouble())
    }

    @Test
    fun `app game scenarios with other seeds and latencies keep to the rules`() {
        for ((seed, latency) in listOf(7L to 5L, 123L to 10L)) {
            val label = "bài 3 của app, seed $seed, trễ $latency ms"
            assertCapPaths(runChanges(generateGameChanges(seed), label, latency, latency * 2, requireRunBreak = true), label)
        }
    }

    private companion object {
        // Ràng buộc của bài 2, dùng chung giữa bộ sinh và phần kiểm.
        const val MIN_CHANGES = 3_000
        const val MIN_HOLD_MS = 50L
        const val MIN_REPRESS_MS = 30L
        const val LONG_HOLD_MIN_MS = 5_000L
        const val LONG_HOLD_MAX_MS = 10_000L
        const val MAX_PRESSES_PER_RUN = MAX_NEW_PRESSES_PER_RUN // Android chỉ cấp 10 id con trỏ mỗi lượt chạm (MEI14:436-438, 506-516)
        const val DENSITY_WINDOW_MS = 1_000L
        const val DENSE_TARGET_CHANGES_PER_SECOND = 30

        // Trần mật độ: bộ sinh vượt 30 vì hợp âm trong đoạn dày (đỉnh thực tế 41-47), nên cho trần 50.
        const val DENSE_MAX_CHANGES_PER_SECOND = 50

        /** Giờ bắt đầu kịch bản trên đồng hồ ảo, ms. */
        const val BASE_MS = 100L
        const val NS_PER_MS = 1_000_000L

        /** Số lần ngắt lượt khi chạm trần của mỗi kịch bản Bài 3 (4 đoạn chạm trần). */
        const val CAP_BREAKS = 4

        /** Số lần đợi nốt ngắn tối thiểu (hai đoạn nhanh), và lần đợi dài nhất tối thiểu, ms. */
        const val CAP_MIN_DELAYS = 2
        const val CAP_LONGEST_DELAY_MS = 15L

        /** Khoảng sau cử chỉ ngắt lúc chạm trần không được có dòng Unavoidable, ms. */
        const val CAP_AFTER_WINDOW_MS = 100L

        /** Màn thử xử lý sự kiện sau giờ sự kiện bấy nhiêu ms. */
        const val HANDLE_MS = 3L

        /** Dung sai (ms) giữa lúc bộ điều khiển gửi lô và hạn trễ tiêm + trễ báo kết quả. */
        const val SEND_SLACK_MS = 2L

        /** Độ lệch (ms) giữa lúc gửi cử chỉ cộng trễ tiêm và lúc sự kiện tới màn: nét mới bắt đầu ở 1 ms. */
        const val STROKE_SLACK_MS = 2L
    }
}
