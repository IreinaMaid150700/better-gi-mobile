package io.github.ireinamaid150700.skiptale.core.music

import com.google.common.truth.Truth.assertThat
import org.junit.Test

/**
 * Phiên đo chạy trên khung tổng hợp cỡ nửa màn của chủ (1188x540), 60 khung mỗi giây, đồng hồ giả.
 * Ở cỡ này các vùng đọc thu nhỏ một nửa: chấm bán kính 10 px, vòng 18 và 30 px.
 */
class MeasureSessionTest {

    private val xs = OWNER_LANE_XS.map { it / 2 }
    private val y = OWNER_LINE_Y / 2

    private inner class Rig(config: MeasureConfig = MeasureConfig()) {
        var now = 1_000_000_000L
        val session = MeasureSession({ now }, config).also { it.start() }
        val actions = ArrayList<MeasureAction>()

        fun frame(f: SyntheticFrame = countdown, stepNs: Long = FRAME_NS): List<MeasureAction> {
            now += stepNs
            return session.onFrame(f.frame(now)).also { actions += it }
        }

        fun frames(count: Int, f: SyntheticFrame = countdown): List<MeasureAction> =
            (1..count).flatMap { frame(f) }

        fun tick(advanceNs: Long): List<MeasureAction> {
            now += advanceNs
            return session.onTick().also { actions += it }
        }

        fun taps() = actions.filterIsInstance<MeasureAction.Tap>()
    }

    private val countdown = countdownFrame(xs, List(6) { y }, width = 1188, height = 540, radius = 10)
    private val empty = SyntheticFrame(1188, 540).fill(207, 132, 103)

    /** Khung đếm ngược mà các làn [lanes] có ánh xanh quanh chấm (vòng từ 14 đến 34 px), tâm chấm vẫn trắng. */
    private fun lit(lanes: List<Int>): SyntheticFrame {
        val f = countdownFrame(xs, List(6) { y }, width = 1188, height = 540, radius = 10)
        lanes.forEach { f.disc(xs[it], y, 34, 70, 170, 255).disc(xs[it], y, 10) }
        return f
    }

    /** Khung đếm ngược có một bông hoa vàng ở nửa trên cột làn 0 (cột từ y 253 tới 485), đỉnh hoa ở [top]. */
    private fun withNote(top: Int = 280): SyntheticFrame {
        val f = countdownFrame(xs, List(6) { y }, width = 1188, height = 540, radius = 10)
        for (yy in top..top + 40) for (x in xs[0] - 25..xs[0] + 25) f.set(x, yy, 250, 220, 60)
        return f
    }

    @Test
    fun `stops with no lanes when six dots never show up within two seconds, without touching`() {
        val rig = Rig()
        rig.frames(130, empty)
        assertThat(rig.session.stopped).isEqualTo(MeasureAction.Stopped(MeasureStopReason.NO_LANES, LaneMiss.NOT_ENOUGH_DOTS))
        assertThat(rig.taps()).isEmpty()
    }

    @Test
    fun `stops with no lanes on the clock alone when the screen sends no frames`() {
        val rig = Rig()
        rig.tick(2_100 * MS)
        assertThat(rig.session.stopped?.reason).isEqualTo(MeasureStopReason.NO_LANES)
    }

    @Test
    fun `finding the lanes saves them and the first probe taps lanes 1 and 4 for 50 ms after the baseline frames`() {
        val rig = Rig()
        val first = rig.frame()
        assertThat(first).contains(MeasureAction.PhaseChanged(MeasurePhase.PROBING))
        val found = first.filterIsInstance<MeasureAction.LanesFound>().single().layout
        found.xs.zip(xs).forEach { (got, want) -> assertThat(got).isIn(want - 2..want + 2) }
        assertThat(rig.taps()).isEmpty()
        rig.frames(2)
        assertThat(rig.taps()).containsExactly(MeasureAction.Tap(1, listOf(0, 3), 50))
    }

    @Test
    fun `a probe is timed from sending to the first frame where the ring turns blue`() {
        val rig = Rig()
        rig.frames(3)
        val sentAt = rig.now
        rig.frames(4)
        rig.frame(lit(listOf(0, 3)))
        val done = rig.actions.filterIsInstance<MeasureAction.ProbeDone>().single().results
        val expectedMs = (rig.now - sentAt) / MS.toDouble()
        assertThat(done.map { it.lane }).containsExactly(0, 3)
        done.forEach {
            assertThat(it.holdMs).isEqualTo(50)
            assertThat(it.accepted).isTrue()
            assertThat(it.roundTripMs).isWithin(0.001).of(expectedMs)
        }
    }

    @Test
    fun `a probe whose lanes never light up is recorded as not measured after the timeout`() {
        val rig = Rig()
        rig.frames(3)
        rig.frames(30)
        val done = rig.actions.filterIsInstance<MeasureAction.ProbeDone>().first().results
        assertThat(done.map { it.roundTripMs }).containsExactly(null, null)
    }

    @Test
    fun `a probe the system rejected or cancelled is marked not accepted`() {
        val rig = Rig()
        rig.frames(3)
        rig.session.onTapResult(1, accepted = false)
        rig.frames(30)
        val done = rig.actions.filterIsInstance<MeasureAction.ProbeDone>().first().results
        assertThat(done.map { it.accepted }).containsExactly(false, false)
    }

    @Test
    fun `probes cover every lane at 50, 30 and 20 ms in pairs, each round trying every hold, then nothing is touched again`() {
        val rig = Rig()
        rig.frames(3)
        while (rig.session.phase == MeasurePhase.PROBING) {
            val pending = rig.taps().lastOrNull()
            rig.frames(2)
            if (pending != null) rig.frame(lit(pending.lanes))
        }
        assertThat(rig.taps().map { it.lanes to it.holdMs }).containsExactly(
            listOf(0, 3) to 50L, listOf(1, 4) to 30L, listOf(2, 5) to 20L,
            listOf(1, 4) to 50L, listOf(2, 5) to 30L, listOf(0, 3) to 20L,
            listOf(2, 5) to 50L, listOf(0, 3) to 30L, listOf(1, 4) to 20L,
        ).inOrder()
        assertThat(rig.session.probes).hasSize(18)
        assertThat(rig.session.probes.all { it.roundTripMs != null }).isTrue()
        val tapsBefore = rig.taps().size
        rig.frames(600)
        assertThat(rig.taps()).hasSize(tapsBefore)
        assertThat(rig.session.stopped).isNull()
    }

    @Test
    fun `when no lane ever lights up, every hold is still tried on at least two pairs before probing time runs out`() {
        val rig = Rig()
        rig.frames(3 + 60 * 4)
        assertThat(rig.session.phase).isEqualTo(MeasurePhase.RECORDING)
        val byHold = rig.taps().groupBy({ it.holdMs }, { it.lanes })
        assertThat(byHold.keys).containsExactly(50L, 30L, 20L)
        byHold.values.forEach { pairs -> assertThat(pairs.distinct().size).isAtLeast(2) }
        assertThat(rig.session.probes.all { it.roundTripMs == null }).isTrue()
    }

    @Test
    fun `columns that move in the baseline make it be taken again, and the probes start once they are still`() {
        val rig = Rig()
        rig.frame(withNote(top = 270))
        rig.frame(withNote(top = 290))
        rig.frame(withNote(top = 310))
        assertThat(rig.taps()).isEmpty()
        assertThat(rig.session.phase).isEqualTo(MeasurePhase.PROBING)
        rig.frames(3)
        val checks = rig.actions.filterIsInstance<MeasureAction.BaselineChecked>()
        assertThat(checks.map { it.moving }).containsExactly(true, false).inOrder()
        assertThat(checks[0].maxDelta).isGreaterThan(60f)
        assertThat(checks[1].maxDelta).isEqualTo(0f)
        assertThat(rig.actions).doesNotContain(MeasureAction.ProbesSkipped)
        assertThat(rig.taps()).hasSize(1)
    }

    @Test
    fun `columns that keep moving until probing time runs out skip the probes without touching anything`() {
        val rig = Rig()
        var frames = 0
        while (MeasureAction.ProbesSkipped !in rig.actions && frames < 60 * 5) {
            rig.frame(withNote(top = 270 + 20 * (frames % 3)))
            frames++
        }
        assertThat(rig.actions).contains(MeasureAction.ProbesSkipped)
        // Làn thấy ở khung đầu; hết 3,5 s ở khung thứ 1 + 3500 / 16,7 = 211.
        assertThat(frames).isIn(211..213)
        val checks = rig.actions.filterIsInstance<MeasureAction.BaselineChecked>()
        assertThat(checks.size).isAtLeast(69)
        assertThat(checks.all { it.moving }).isTrue()
        assertThat(rig.session.phase).isEqualTo(MeasurePhase.RECORDING)
        rig.frames(300)
        assertThat(rig.taps()).isEmpty()
        assertThat(rig.session.probes).isEmpty()
        assertThat(rig.session.probesSkipped).isTrue()
    }

    @Test
    fun `a flower that stays still while the baseline is taken does not stop the probes`() {
        val rig = Rig()
        rig.frames(3, withNote())
        assertThat(rig.actions).doesNotContain(MeasureAction.ProbesSkipped)
        assertThat(rig.actions.filterIsInstance<MeasureAction.BaselineChecked>().single())
            .isEqualTo(MeasureAction.BaselineChecked(0f, moving = false))
        assertThat(rig.taps()).hasSize(1)
    }

    @Test
    fun `no probe starts when less than one probe timeout is left before probing time runs out`() {
        val rig = Rig()
        val lanesFoundAt = rig.now + FRAME_NS
        val tapAtMs = ArrayList<Long>()
        repeat(3 + 60 * 4) {
            rig.frame().filterIsInstance<MeasureAction.Tap>().forEach { tapAtMs += (rig.now - lanesFoundAt) / MS }
        }
        assertThat(rig.session.phase).isEqualTo(MeasurePhase.RECORDING)
        // Mỗi lần chạm không sáng tốn 400 ms chờ cộng 150 ms nghỉ: lần thứ 7 rơi vào khoảng 3,43 s, chỉ còn 70 ms.
        assertThat(tapAtMs).hasSize(6)
        assertThat(tapAtMs.max()).isAtMost(3_500L - 400L)
    }

    @Test
    fun `notes appearing at the top of a column end the probes at once`() {
        val rig = Rig()
        rig.frames(5)
        assertThat(rig.taps()).hasSize(1)
        rig.frame(withNote())
        assertThat(rig.session.phase).isEqualTo(MeasurePhase.RECORDING)
        rig.frames(300)
        assertThat(rig.taps()).hasSize(1)
    }

    @Test
    fun `probing never lasts longer than three and a half seconds`() {
        val rig = Rig(MeasureConfig(probeTimeoutMs = 3_000))
        rig.frames(3 + 60 * 4)
        assertThat(rig.session.phase).isEqualTo(MeasurePhase.RECORDING)
    }

    private fun recordingRig(): Rig {
        val rig = Rig(MeasureConfig(probeHoldsMs = emptyList()))
        rig.frames(4)
        assertThat(rig.session.phase).isEqualTo(MeasurePhase.RECORDING)
        rig.actions.clear()
        return rig
    }

    @Test
    fun `stops when the lanes have been gone for more than five seconds`() {
        val rig = recordingRig()
        rig.frames(60 * 5 + 10, empty)
        assertThat(rig.session.stopped?.reason).isEqualTo(MeasureStopReason.LANES_GONE)
    }

    @Test
    fun `losing the lanes for three seconds does not stop the measurement`() {
        val rig = recordingRig()
        rig.frames(60 * 3, empty)
        rig.frames(60)
        rig.frames(60 * 3, empty)
        assertThat(rig.session.stopped).isNull()
    }

    @Test
    fun `stops as lanes gone on the clock when the screen stops sending frames`() {
        val rig = recordingRig()
        rig.tick(4_000 * MS)
        assertThat(rig.session.stopped).isNull()
        rig.tick(1_100 * MS)
        assertThat(rig.session.stopped?.reason).isEqualTo(MeasureStopReason.LANES_GONE)
    }

    @Test
    fun `stops after ten minutes`() {
        val rig = recordingRig()
        repeat(9) { rig.frame(stepNs = 60_000 * MS) }
        assertThat(rig.session.stopped).isNull()
        rig.frame(stepNs = 60_000 * MS)
        assertThat(rig.session.stopped?.reason).isEqualTo(MeasureStopReason.TIME_LIMIT)
    }

    @Test
    fun `stopping by the user ends the session once and later frames do nothing`() {
        val rig = recordingRig()
        assertThat(rig.session.stop(MeasureStopReason.USER)).containsExactly(MeasureAction.Stopped(MeasureStopReason.USER, null))
        assertThat(rig.session.stop(MeasureStopReason.USER)).isEmpty()
        assertThat(rig.frame()).isEmpty()
    }

    @Test
    fun `raw columns are saved in two 15 second windows, one frame in eight plus a one second burst of every frame`() {
        val rig = recordingRig()
        val savedAtMs = ArrayList<Pair<Long, Boolean>>()
        val windows = ArrayList<Int>()
        // Lúc bắt đầu ghi là khung trước khung cuối của recordingRig().
        val start = rig.now - FRAME_NS
        repeat(60 * 80) {
            rig.frame().filterIsInstance<MeasureAction.SaveColumns>().forEach {
                savedAtMs += (rig.now - start) / MS to it.burst
                windows += it.window
            }
        }
        val first = savedAtMs.filter { it.first < 40_000 }
        val second = savedAtMs.filter { it.first >= 40_000 }
        assertThat(windows.take(first.size).toSet()).containsExactly(0)
        assertThat(windows.drop(first.size).toSet()).containsExactly(1)
        assertThat(first.minOf { it.first }).isAtLeast(15_000L)
        assertThat(first.maxOf { it.first }).isLessThan(30_000L)
        assertThat(second.minOf { it.first }).isAtLeast(60_000L)
        assertThat(second.maxOf { it.first }).isLessThan(75_000L)
        // 15 s × 60 khung / 8 ≈ 113, cộng phần đợt 1 giây (60 khung) chưa trùng nhịp 1/8 ≈ 52.
        assertThat(first.size).isIn(160..170)
        val burst = first.filter { it.second }.map { it.first }
        assertThat(burst.size).isIn(59..61)
        assertThat(burst.min()).isAtLeast(22_000L)
        assertThat(burst.max()).isLessThan(23_000L)
    }

    @Test
    fun `a full frame is saved every ten seconds while recording`() {
        val rig = recordingRig()
        rig.frames(60 * 35)
        assertThat(rig.actions.filterIsInstance<MeasureAction.SaveFullFrame>().map { it.tag })
            .containsExactly("t10s", "t20s", "t30s").inOrder()
    }

    @Test
    fun `every frame after the lanes are found gives one sample`() {
        val rig = Rig()
        rig.frames(10)
        assertThat(rig.actions.filterIsInstance<MeasureAction.Sample>()).hasSize(10)
    }

    private companion object {
        const val MS = 1_000_000L
        const val FRAME_NS = 16_666_667L
    }
}
