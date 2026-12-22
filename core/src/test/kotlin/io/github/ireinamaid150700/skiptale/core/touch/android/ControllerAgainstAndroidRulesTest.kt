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
import io.github.ireinamaid150700.skiptale.core.touch.batchChanges
import io.github.ireinamaid150700.skiptale.core.touchtest.RANDOM_DEFAULT_SEED
import io.github.ireinamaid150700.skiptale.core.touchtest.RANDOM_DURATION_MS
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
        val controller = MultiLaneTouchController(lanes, fake, { sim.scheduler.nowNanos }, {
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

    /** Số cử chỉ ngắt lượt và `newPressesInRun` lớn nhất của một lần chạy. */
    private data class RunStats(val runBreaks: Int, val maxNewPresses: Int)

    /**
     * Chạy [changes] qua bộ điều khiển và bộ giả, rồi kiểm: không lỗi, mã ngón không trùng và không tới 10, trần số
     * lần nhấn mỗi lượt, trạng thái sau từng lô khớp kịch bản, lô gửi đúng hạn, thứ tự nhấn/nhả từng làn khớp kịch bản
     * (trừ cặp UP+DOWN cùng thời điểm của cử chỉ ngắt lượt).
     */
    private fun runChanges(
        changes: List<LaneChange>,
        label: String,
        injectLatencyMs: Long,
        resultLatencyMs: Long,
        requireRunBreak: Boolean,
    ): RunStats {
        val batches: List<ChangeBatch> = batchChanges(changes)
        val rig = Rig(lanes, injectLatencyMs, resultLatencyMs)
        val base = 100L

        // Bộ điều khiển có thể hoãn lô khi còn cử chỉ chưa báo kết quả, nên `held` ngay sau apply không phải mốc kiểm;
        // trạng thái từng lô được kiểm qua màn hình ở cuối hàm, sau mỗi cử chỉ hoàn thành.
        for (b in batches) rig.at(base + b.atMs) { rig.controller.apply(b.pressed, b.released) }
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

        // Mỗi lô ra đúng một cử chỉ. Với từng lô:
        //  - tập ngón trên màn ngay khi cử chỉ hoàn tất (ảnh chụp, ghép theo số thứ tự) bằng tập làn giữ theo
        //    KỊCH BẢN sau lô đó, và bằng heldAfter của cử chỉ;
        //  - cử chỉ được gửi muộn nhất sau giờ của lô một khoảng trễ tiêm + trễ báo kết quả + SEND_SLACK_MS.
        assertWithMessage("số cử chỉ so với số lô").that(rig.fake.dispatches.size).isEqualTo(batches.size)
        val scriptHeld = HashSet<Int>()
        val deadlineMs = injectLatencyMs + resultLatencyMs + SEND_SLACK_MS
        for ((k, b) in batches.withIndex()) {
            scriptHeld.addAll(b.pressed)
            scriptHeld.removeAll(b.released)
            val expected = scriptHeld.toList().sorted()
            val d = rig.fake.dispatches[k]
            val c = rig.sim.completions.single { it.sequence == d.sequence }
            val where = "$label lô $k t=${b.atMs}"
            assertWithCtx(rig, "$where màn hình theo kịch bản", c.touchedPoints.map { laneAt(it) }.sorted(), expected)
            assertWithCtx(rig, "$where heldAfter theo kịch bản", d.plan.heldAfter.toList().sorted(), expected)
            assertWithMessage("$where gửi lúc ${d.timeMs - base} ms, hạn $deadlineMs ms sau giờ của lô")
                .that(d.timeMs - (base + b.atMs)).isAtMost(deadlineMs)
        }
        assertThat(rig.sim.completions.size).isEqualTo(rig.fake.dispatches.size)

        // Thứ tự nhấn/nhả từng làn khớp kịch bản, đúng tọa độ làn. Cặp UP rồi DOWN của làn giữ tiếp tại cử chỉ ngắt
        // lượt không có trong kịch bản: chỉ bỏ cặp mà cả hai tới và cùng thời điểm sự kiện, và số cặp phải khớp kế hoạch.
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
        val scripted = changes.groupBy { it.lane }.mapValues { (_, v) -> v.map { it.down } }
        assertThat(onScreen).isEqualTo(scripted)
        val plannedPairs = rig.fake.dispatches.filter { it.plan.breaksRun }.sumOf { d ->
            val released = d.plan.strokes.filter { !it.willContinue }.map { it.lane }.toSet()
            d.plan.strokes.filter { it.willContinue && !it.continuesPrevious && it.lane in released }.size
        }
        assertWithMessage("$label số cặp UP+DOWN").that(pairs).isEqualTo(plannedPairs)
        println("STATS $label: cử chỉ ngắt lượt=$runBreaks, newPressesInRun lớn nhất=$maxNew, cử chỉ=${rig.fake.dispatches.size}")
        return RunStats(runBreaks, maxNew)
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
        runChanges(
            scenario.changes, "bài 2 của app, seed $RANDOM_DEFAULT_SEED",
            AndroidGestureSimulator.DEFAULT_LATENCY_MS, AndroidGestureSimulator.DEFAULT_LATENCY_MS,
            requireRunBreak = true,
        )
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

        /** Dung sai (ms) giữa lúc bộ điều khiển gửi lô và hạn trễ tiêm + trễ báo kết quả. */
        const val SEND_SLACK_MS = 2L
    }
}
