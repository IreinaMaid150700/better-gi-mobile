package io.github.ireinamaid150700.skiptale.core.touch.android

import com.google.common.truth.Truth.assertThat
import io.github.ireinamaid150700.skiptale.core.touch.ChangeBatch
import io.github.ireinamaid150700.skiptale.core.touch.ControllerEvent
import io.github.ireinamaid150700.skiptale.core.touch.GestureOutcome
import io.github.ireinamaid150700.skiptale.core.touch.LaneChange
import io.github.ireinamaid150700.skiptale.core.touch.LanePoint
import io.github.ireinamaid150700.skiptale.core.touch.MultiLaneTouchController
import io.github.ireinamaid150700.skiptale.core.touch.batchChanges
import org.junit.Test
import kotlin.random.Random

/**
 * Cho [MultiLaneTouchController] chạy qua bộ giả quy tắc nhận cử chỉ của Android, trên đồng hồ ảo.
 * Bộ sinh kịch bản ở đây tự viết, không dùng bộ sinh của màn thử.
 */
class ControllerAgainstAndroidRulesTest {
    private val lanes = List(6) { LanePoint(120.25f + 170f * it, 540.2f + 3f * it) }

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
        val freeAt = LongArray(6) // sớm nhất có thể nhấn lại
        val downUntil = LongArray(6) // lúc nhả của lần nhấn gần nhất
        // Lượt chạm liên tục = từ ngón đầu tiên tới lúc nhả hết. Android chỉ cấp được 10 id con trỏ mỗi lượt
        // (MEI dòng 436-438, 506-516), nên mặc định mỗi lượt có ≤ 10 lần nhấn mới.
        var runPresses = 0
        val out = ArrayList<LaneChange>()
        var t = 0L
        var nextSix = 30_000L

        fun press(lane: Int, at: Long, hold: Long) {
            out += LaneChange(at, lane, down = true)
            out += LaneChange(at + hold, lane, down = false)
            freeAt[lane] = at + hold + 30 + rnd.nextLong(0, 300)
            downUntil[lane] = at + hold
            runPresses++
        }

        while (t < durationMs) {
            val dense = (t % 60_000) >= 50_000
            if (t >= nextSix) {
                // Chờ mọi làn rảnh rồi giữ đủ 6 làn, nhả lệch nhau vài chục ms.
                t = maxOf(t, freeAt.max())
                runPresses = 0
                for (lane in 0 until 6) press(lane, t, rnd.nextLong(400, 1500) + lane * rnd.nextLong(0, 40))
                t += 1600
                nextSix = t + 30_000
                continue
            }
            if (downUntil.all { it < t }) runPresses = 0
            val free = (0 until 6).filter { freeAt[it] <= t }.shuffled(rnd)
            if (free.isEmpty()) {
                t += 10
                continue
            }
            fun hold(): Long = when {
                dense -> rnd.nextLong(50, 150)
                rnd.nextInt(100) < 3 -> rnd.nextLong(5_000, 10_000)
                rnd.nextInt(100) < 70 -> rnd.nextLong(50, 600)
                else -> rnd.nextLong(600, 3_000)
            }
            val size = if (free.size >= 2 && rnd.nextInt(100) < 25) rnd.nextInt(2, minOf(3, free.size) + 1) else 1
            if (limitPressesPerRun && runPresses + size > 10) {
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

    private class Rig(lanes: List<LanePoint>) {
        val sim = AndroidGestureSimulator()
        val fake = FakeGestureInjector(sim)
        val events = ArrayList<ControllerEvent>()
        val controller = MultiLaneTouchController(lanes, fake, { sim.scheduler.nowNanos }, { events += it })

        init {
            fake.resultSink = controller::onGestureResult
        }

        val resets get() = events.filterIsInstance<ControllerEvent.Reset>()
        val results get() = events.filterIsInstance<ControllerEvent.Result>()

        fun at(ms: Long, block: () -> Unit) {
            sim.scheduler.postAt(ms, block)
        }

        fun run(ms: Long) = sim.scheduler.runFor(ms)

        fun runTo(ms: Long) = sim.scheduler.runUntil(ms)
    }

    private fun failureContext(rig: Rig): String =
        "anomalies=${rig.sim.screen.anomalies.take(5)} dropped=${rig.sim.screen.dropped.take(3).map { it.reason + " @" + it.timeMs }} " +
            "results=${rig.results.filter { it.outcome != GestureOutcome.COMPLETED }.take(5)} resets=${rig.resets.take(3)} " +
            "buildErrors=${rig.fake.dispatches.filter { it.buildError != null }.take(3)}"

    private fun runScenario(seed: Long, durationMs: Long = 600_000L) {
        val changes = generate(seed, durationMs)
        // Bộ sinh giữ đúng giới hạn: mỗi lượt chạm liên tục ≤ 10 lần nhấn mới.
        assertThat(maxPressesPerRun(changes)).isAtMost(10)
        // Kịch bản đúng các ràng buộc đã nêu.
        assertThat(changes.size).isAtLeast(3_000)
        assertThat(maxHeld(changes)).isEqualTo(6)

        val batches: List<ChangeBatch> = batchChanges(changes)
        val rig = Rig(lanes)
        val base = 100L

        // Giữ thứ tự: kiểm tra trạng thái ngay trước lô kế tiếp hoặc 8 ms sau lô.
        val held = HashSet<Int>()
        for ((k, b) in batches.withIndex()) {
            val next = batches.getOrNull(k + 1)
            held.addAll(b.pressed)
            held.removeAll(b.released)
            val expected = held.toSortedSet().toList()
            rig.at(base + b.atMs) { rig.controller.apply(b.pressed, b.released) }
            if (next == null || next.atMs - b.atMs >= 10) {
                rig.at(base + b.atMs + 8) {
                    val onScreen = rig.sim.screen.touchedPoints.map { laneAt(it) }.sorted()
                    assertWithCtx(rig, "lô $k t=${b.atMs} màn hình", onScreen, expected)
                    assertWithCtx(rig, "lô $k t=${b.atMs} bộ điều khiển", rig.controller.held.toList().sorted(), expected)
                }
            }
        }
        rig.runTo(base + (batches.last().atMs) + 5_000)

        val ctx = failureContext(rig)
        assertThat(rig.results.filter { it.outcome != GestureOutcome.COMPLETED }).isEmpty()
        assertThat(rig.resets).isEmpty()
        assertThat(rig.fake.dispatches.filter { !it.accepted || it.buildError != null }).isEmpty()
        assertThat(rig.sim.screen.dropped).isEmpty()
        assertWithCtx(rig, "chỉ số con trỏ", rig.sim.screen.anomalies, emptyList<String>())
        assertThat(rig.sim.screen.touching).isEmpty()
        assertThat(rig.controller.held).isEmpty()
        assertThat(rig.sim.injectorHeldCount).isEqualTo(0)
        // Mỗi cử chỉ báo kết quả đúng một lần.
        assertThat(rig.fake.outcomes.map { it.id }.distinct().size).isEqualTo(rig.fake.outcomes.size)
        assertThat(rig.fake.outcomes.size).isEqualTo(rig.fake.dispatches.count { it.accepted })

        // Thứ tự nhấn/nhả từng làn khớp kịch bản, đúng tọa độ làn.
        val onScreen = rig.sim.screen.transitions.groupBy { laneAt(Math.round(it.x) to Math.round(it.y)) }
            .mapValues { (_, v) -> v.map { it.down } }
        val scripted = changes.groupBy { it.lane }.mapValues { (_, v) -> v.map { it.down } }
        assertThat(onScreen).isEqualTo(scripted)
        assertThat(ctx).isNotNull()
    }

    private fun <T> assertWithCtx(rig: Rig, what: String, actual: T, expected: T) {
        if (actual != expected) {
            throw AssertionError("$what: có $actual, kịch bản $expected. ${failureContext(rig)}")
        }
    }

    // ------------------------------------------------------------------ test

    @Test
    fun `kịch bản dài seed 1`() = runScenario(1)

    @Test
    fun `kịch bản dài seed 2`() = runScenario(2)

    @Test
    fun `kịch bản dài seed 3`() = runScenario(3)

    @Test
    fun `kịch bản dài seed 4`() = runScenario(4)

    @Test
    fun `bộ sinh cùng seed ra cùng kịch bản và đúng ràng buộc`() {
        val a = generate(7, 600_000)
        assertThat(generate(7, 600_000)).isEqualTo(a)
        assertThat(generate(8, 600_000)).isNotEqualTo(a)
        // Khoảng nhấn lại cùng làn ≥ 30 ms; giữ ≥ 50 ms.
        for ((_, cs) in a.groupBy { it.lane }) {
            cs.zipWithNext().forEachIndexed { i, (x, y) ->
                if (x.down) {
                    assertThat(y.down).isFalse()
                    assertThat(y.atMs - x.atMs).isAtLeast(50)
                } else {
                    assertThat(y.down).isTrue()
                    assertThat(y.atMs - x.atMs).isAtLeast(30)
                }
            }
        }
        // Có lần giữ 5-10 s và có hợp âm.
        val holds = a.groupBy { it.lane }.values.flatMap { cs -> cs.chunked(2).map { it[1].atMs - it[0].atMs } }
        assertThat(holds.any { it in 5_000..10_000 }).isTrue()
        assertThat(a.filter { it.down }.groupBy { it.atMs }.values.any { it.size >= 2 }).isTrue()
    }

    @Test
    fun `cử chỉ bị hủy giữa chừng thì bộ điều khiển đặt lại và chạy tiếp được`() {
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
        val cancelled = rig.results.count { it.outcome == GestureOutcome.CANCELLED }
        assertThat(cancelled).isEqualTo(1)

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
    fun `chạm tay khi đang giữ ngón rồi nhấn tiếp thì bị hủy một lần, đặt lại, rồi chạy được`() {
        val rig = Rig(lanes)
        rig.at(0) { rig.controller.press(0) }
        rig.at(40) { rig.controller.press(1) }
        rig.runTo(100)
        // Không còn sự kiện chờ: Android hủy lặng lẽ, bộ điều khiển chưa biết (MEI dòng 341-344).
        rig.sim.realTouch()
        rig.runTo(120)
        assertThat(rig.sim.screen.touching).isEmpty()
        assertThat(rig.resets).isEmpty()

        // Cử chỉ nối kế tiếp bị Android hủy (MEI dòng 259), bộ điều khiển đặt lại đúng một lần.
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
    fun `nhấn lane 3 rồi lane 1 không còn sai chỉ số POINTER_DOWN`() {
        // Tái hiện tối thiểu: nét mới của làn 1 không được đứng trước nét nối của làn 3
        // (MEI dòng 456: chỉ số hành động = vị trí trong bước).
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
    fun `kịch bản không giới hạn id chỉ lỗi vì trùng id 10 sau khi lượt chạm dùng đủ 10 id`() {
        for (seed in 11L..13L) {
            val changes = generate(seed, 600_000, limitPressesPerRun = false)
            assertThat(maxPressesPerRun(changes)).isGreaterThan(10)
            val rig = Rig(lanes)
            for (b in batchChanges(changes)) rig.at(100 + b.atMs) { rig.controller.apply(b.pressed, b.released) }
            rig.runTo(100 + changes.last().atMs + 5_000)

            val screen = rig.sim.screen
            // Không cử chỉ nào bị từ chối hay hủy; bộ điều khiển không đặt lại.
            assertThat(rig.results.filter { it.outcome != GestureOutcome.COMPLETED }).isEmpty()
            assertThat(rig.resets).isEmpty()
            assertThat(rig.fake.dispatches.filter { !it.accepted || it.buildError != null }).isEmpty()
            // Sự kiện bị bỏ chỉ vì trùng id 10 (IDP dòng 219-221).
            assertThat(screen.dropped).isNotEmpty()
            assertThat(screen.dropped.map { it.reason }.toSet()).containsExactly("Motion event has duplicate pointer id 10")
            // Lần trùng đầu tiên: lượt chạm đó đã nhấn ≥ 10 lần, và trước đó mọi thứ khớp (không sai chỉ số, đúng tọa độ).
            val firstDrop = screen.dropped.first().timeMs
            assertThat(screen.anomalies.filter { it.substringAfter("t=").substringBefore(' ').toLong() < firstDrop }).isEmpty()
            var touching = 0
            var downsInRun = 0
            for (tr in screen.transitions.filter { it.timeMs < firstDrop }) {
                if (tr.down) {
                    if (touching == 0) downsInRun = 0
                    touching++
                    downsInRun++
                    laneAt(Math.round(tr.x) to Math.round(tr.y)) // tọa độ phải đúng một làn
                } else {
                    touching--
                }
            }
            assertThat(downsInRun).isAtLeast(10)
        }
    }
}
