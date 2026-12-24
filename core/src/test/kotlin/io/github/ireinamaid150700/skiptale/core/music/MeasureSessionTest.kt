package io.github.ireinamaid150700.skiptale.core.music

import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import io.github.ireinamaid150700.skiptale.core.OpenCvTestSupport
import org.junit.Before
import org.junit.Test

/**
 * Phiên đo chạy trên khung tổng hợp cỡ nửa màn của chủ (1188x540), 60 khung mỗi giây, đồng hồ giả.
 * Ở cỡ này các vùng đọc thu nhỏ một nửa: chấm bán kính 10 px, vòng 18 và 30 px.
 */
class MeasureSessionTest {
    @Before fun loadOpenCv() = OpenCvTestSupport.ensureLoaded()

    private val xs = OWNER_LANE_XS.map { it / 2 }
    private val y = OWNER_LINE_Y / 2

    private inner class Rig(config: MeasureConfig = MeasureConfig()) {
        var now = 1_000_000_000L

        /** Các lần đọc đồng hồ kế tiếp, trước khi đồng hồ quay về [now]: để giả lập việc tốn thời gian trong một khung. */
        val reads = ArrayDeque<Long>()
        val session = MeasureSession({ reads.removeFirstOrNull() ?: now }, config).also { it.start() }
        val actions = ArrayList<MeasureAction>()

        /** [combo] = tên phần cắt vùng combo dán vào khung (mặc định "0" của lúc đếm ngược), `null` = không dán gì. */
        var varied = 0

        /**
         * [vary] = đổi một điểm ảnh ngoài vùng đọc của vành mỗi khung, để các khung không trùng nhau (khung trùng không được tính
         * khi đếm khung "không phải đếm ngược").
         */
        fun frame(f: SyntheticFrame = countdown, stepNs: Long = FRAME_NS, combo: String? = "combo-0", vary: Boolean = false): List<MeasureAction> {
            now += stepNs
            f.pasteCombo(combo)
            if (vary) {
                val v = if (varied++ % 2 == 0) 245 else 45
                f.set(xs[2], y, v, v, v)
            }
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

    /**
     * Khung đếm ngược mà các làn [lanes] có quầng sáng xanh trắng quanh chấm (tới 34 px), tâm chấm vẫn trắng. Vành trong
     * sáng thêm khoảng +75, gần mức +80 tới +87 của Lần A.
     */
    private fun lit(lanes: List<Int>): SyntheticFrame {
        val f = countdownFrame(xs, List(6) { y }, width = 1188, height = 540, radius = 10)
        lanes.forEach { f.disc(xs[it], y, 34, 200, 235, 255).disc(xs[it], y, 10) }
        return f
    }

    /** Khung đếm ngược có một bông hoa vàng ở nửa trên cột làn 0 (cột từ y 253 tới 485), đỉnh hoa ở [top]. */
    private fun withNote(top: Int = 280): SyntheticFrame {
        val f = countdownFrame(xs, List(6) { y }, width = 1188, height = 540, radius = 10)
        for (yy in top..top + 40) for (x in xs[0] - 25..xs[0] + 25) f.set(x, yy, 250, 220, 60)
        return f
    }

    /**
     * Khung đếm ngược có một mảng lửa đỏ cam đứng yên ở nửa trên cột làn 1 (y 270 tới 310) khi [on]: bật tắt qua các khung
     * là lửa nhấp nháy tại chỗ.
     */
    private fun flame(on: Boolean): SyntheticFrame {
        val f = countdownFrame(xs, List(6) { y }, width = 1188, height = 540, radius = 10)
        if (on) for (yy in 270..310) for (x in xs[1] - 30..xs[1] + 30) f.set(x, yy, 255, 90, 30)
        return f
    }

    /** Khung đếm ngược có một mảng sáng dần tại chỗ ở nửa trên cột làn 1 (y 270 tới 310), độ sáng [level] (giới hạn 255). */
    private fun glow(level: Int): SyntheticFrame {
        val f = countdownFrame(xs, List(6) { y }, width = 1188, height = 540, radius = 10)
        val v = level.coerceAtMost(255)
        for (yy in 270..310) for (x in xs[1] - 30..xs[1] + 30) f.set(x, yy, v, v, v)
        return f
    }

    /** Nốt rơi của QA: đỉnh hoa đổi 270, 290, 310 rồi quay lại, theo số thứ tự khung [i]. */
    private fun jumpingNote(i: Int) = withNote(top = 270 + 20 * (i % 3))

    /**
     * Bài đang chạy ở làn 0 (kịch bản bấm nút giữa bài của QA): nốt rơi 0,4 px/ms (0,8 px/ms trên khung cao 1080), mỗi
     * nốt cách nhau [periodMs]; ở khung 1 một nốt vừa vào đỉnh cột (y 253).
     */
    private fun song(periodMs: Int): (Int) -> SyntheticFrame = { i ->
        val top = (213 + (i * 1000.0 / 60 % periodMs) * 0.4).toInt()
        if (top in 0..500) withNote(top) else countdown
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
    fun `finding the lanes saves them and the first probe taps lanes 1 and 4 for 50 ms once the columns have been still for 400 ms`() {
        val rig = Rig()
        val first = rig.frame()
        assertThat(first).contains(MeasureAction.PhaseChanged(MeasurePhase.PROBING))
        val found = first.filterIsInstance<MeasureAction.LanesFound>().single().layout
        found.xs.zip(xs).forEach { (got, want) -> assertThat(got).isIn(want - 2..want + 2) }
        rig.frames(BASELINE_FRAMES - 2)
        assertThat(rig.taps()).isEmpty()
        rig.frame()
        assertThat(rig.taps()).containsExactly(MeasureAction.Tap(1, listOf(0, 3), 50))
        assertThat(rig.actions.filterIsInstance<MeasureAction.BaselineChecked>().single())
            .isEqualTo(MeasureAction.BaselineChecked(0f, moving = false))
    }

    @Test
    fun `a probe is timed from sending to the first frame where the ring turns blue`() {
        val rig = Rig()
        rig.frames(BASELINE_FRAMES)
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
    fun `a ring that lights up more than 150 ms after sending does not count as lit`() {
        val rig = Rig()
        rig.frames(BASELINE_FRAMES)
        val sentAt = rig.now
        while (rig.now - sentAt <= 150 * MS) rig.frame()
        rig.frame(lit(listOf(0, 3)))
        rig.frames(30)
        val done = rig.actions.filterIsInstance<MeasureAction.ProbeDone>().first().results
        assertThat(done.map { it.roundTripMs }).containsExactly(null, null)
    }

    @Test
    fun `a ring that brightens by less than 30 over the 100 ms before sending does not count as lit`() {
        val rig = Rig()
        rig.frames(BASELINE_FRAMES)
        // Quầng mờ: vành trong chỉ sáng thêm khoảng 25.
        val faint = countdownFrame(xs, List(6) { y }, width = 1188, height = 540, radius = 10)
        listOf(0, 3).forEach { faint.disc(xs[it], y, 34, 180, 175, 185).disc(xs[it], y, 10) }
        rig.frames(3)
        rig.frame(faint)
        rig.frames(30)
        val done = rig.actions.filterIsInstance<MeasureAction.ProbeDone>().first().results
        assertThat(done.map { it.roundTripMs }).containsExactly(null, null)
    }

    @Test
    fun `a probe whose lanes never light up is recorded as not measured after the timeout`() {
        val rig = Rig()
        rig.frames(BASELINE_FRAMES)
        rig.frames(30)
        val done = rig.actions.filterIsInstance<MeasureAction.ProbeDone>().first().results
        assertThat(done.map { it.roundTripMs }).containsExactly(null, null)
    }

    @Test
    fun `a probe the system rejected or cancelled is marked not accepted`() {
        val rig = Rig()
        rig.frames(BASELINE_FRAMES)
        rig.session.onTapResult(1, accepted = false)
        rig.frames(30)
        val done = rig.actions.filterIsInstance<MeasureAction.ProbeDone>().first().results
        assertThat(done.map { it.accepted }).containsExactly(false, false)
    }

    @Test
    fun `probes cover every lane at 50, 30 and 20 ms in pairs, each round trying every hold, then nothing is touched again`() {
        val rig = Rig()
        rig.frames(BASELINE_FRAMES)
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
    fun `when no lane ever lights up, every hold is still tried before probing time runs out`() {
        val rig = Rig()
        rig.frames(3 + 60 * 4)
        assertThat(rig.session.phase).isEqualTo(MeasurePhase.RECORDING)
        val byHold = rig.taps().groupBy({ it.holdMs }, { it.lanes })
        assertThat(byHold.keys).containsExactly(50L, 30L, 20L)
        assertThat(byHold.getValue(50L).distinct().size).isAtLeast(2)
        assertThat(byHold.getValue(30L).distinct().size).isAtLeast(2)
        assertThat(rig.session.probes.all { it.roundTripMs == null }).isTrue()
    }

    @Test
    fun `no probe starts when the combo stays hidden on three different frames, as in the middle of a song`() {
        val rig = Rig()
        repeat(2) { rig.frame(combo = "combo-hidden", vary = true) }
        assertThat(rig.session.phase).isEqualTo(MeasurePhase.PROBING)
        rig.frame(combo = "combo-hidden", vary = true)
        assertThat(rig.taps()).isEmpty()
        assertThat(rig.actions).contains(MeasureAction.ProbesSkipped(ProbeSkipReason.NOT_COUNTDOWN))
        assertThat(rig.session.probesSkipped).isEqualTo(ProbeSkipReason.NOT_COUNTDOWN)
        assertThat(rig.session.phase).isEqualTo(MeasurePhase.RECORDING)
        assertThat(rig.session.probingEnd?.label).isEqualTo("NOT_COUNTDOWN")
    }

    @Test
    fun `identical frames are counted once, so a frozen hidden combo does not end probing`() {
        val rig = Rig()
        repeat(10) { rig.frame(combo = "combo-hidden") }
        assertThat(rig.session.phase).isEqualTo(MeasurePhase.PROBING)
        assertThat(rig.session.probesSkipped).isNull()
    }

    @Test
    fun `a no label frame at the start of probing does not end it, and probing goes on to touch at the countdown`() {
        val rig = Rig()
        rig.frame(combo = null, vary = true)
        assertThat(rig.session.phase).isEqualTo(MeasurePhase.PROBING)
        repeat(BASELINE_FRAMES + 2) { rig.frame(vary = true) }
        assertThat(rig.session.probesSkipped).isNull()
        assertThat(rig.taps()).isNotEmpty()
    }

    @Test
    fun `no label frames never end probing, however many`() {
        val rig = Rig()
        repeat(20) { rig.frame(combo = null, vary = true) }
        assertThat(rig.session.phase).isEqualTo(MeasurePhase.PROBING)
        assertThat(rig.taps()).isEmpty()
    }

    @Test
    fun `two frames of combo 5 in a row do not end probing but three do`() {
        val two = Rig()
        repeat(2) { two.frame(combo = "combo-6", vary = true) }
        assertThat(two.session.phase).isEqualTo(MeasurePhase.PROBING)
        assertThat(two.session.probesSkipped).isNull()
        val three = Rig()
        repeat(3) { three.frame(combo = "combo-6", vary = true) }
        assertThat(three.session.probesSkipped).isEqualTo(ProbeSkipReason.NOT_COUNTDOWN)
    }

    @Test
    fun `a zero frame between non zero frames starts the count again`() {
        val rig = Rig()
        rig.frame(combo = "combo-6", vary = true)
        rig.frame(combo = "combo-6", vary = true)
        rig.frame(combo = "combo-0", vary = true)
        rig.frame(combo = "combo-6", vary = true)
        rig.frame(combo = "combo-6", vary = true)
        assertThat(rig.session.phase).isEqualTo(MeasurePhase.PROBING)
        rig.frame(combo = "combo-6", vary = true)
        assertThat(rig.session.probesSkipped).isEqualTo(ProbeSkipReason.NOT_COUNTDOWN)
    }

    @Test
    fun `once the countdown condition is lost after a first touch, no new probe starts, and probing goes on when it returns`() {
        val rig = Rig()
        rig.frames(BASELINE_FRAMES)
        val first = rig.taps().single()
        rig.frame(lit(first.lanes))
        // Combo ẩn (bài bắt đầu): không chạm lần mới dù đã quá nhịp chờ, và chạm thử chưa kết thúc.
        repeat(30) { rig.frame(combo = "combo-hidden") }
        assertThat(rig.taps()).hasSize(1)
        assertThat(rig.session.phase).isEqualTo(MeasurePhase.PROBING)
        assertThat(rig.session.probesSkipped).isNull()
        // Combo "0" trở lại: lần chạm kế tiếp được gửi.
        repeat(5) { rig.frame() }
        assertThat(rig.taps()).hasSize(2)
    }

    @Test
    fun `two probes on the same lane are sent at least 400 ms apart`() {
        // Hai cặp cùng có làn 0 và không có nhịp chờ: nếu không có luật thì lần chạm sau tới ngay khi lần trước sáng.
        val rig = Rig(MeasureConfig(probePairs = listOf(listOf(0, 3), listOf(0, 4)), probeHoldsMs = listOf(50, 30), probeGapMs = 0))
        val sentAt = ArrayList<Pair<Long, List<Int>>>()
        rig.frames(BASELINE_FRAMES - 1)
        repeat(120) {
            rig.frame().filterIsInstance<MeasureAction.Tap>().forEach { sentAt += rig.now to it.lanes }
            rig.taps().lastOrNull()?.let { rig.frame(lit(it.lanes)) }
        }
        val lane0 = sentAt.filter { 0 in it.second }.map { it.first }
        assertThat(lane0.size).isAtLeast(3)
        assertThat(lane0.zipWithNext { a, b -> b - a }.min()).isAtLeast(400 * MS)
    }

    @Test
    fun `a flame flickering in place makes the baseline start again, and the probes start after 400 ms of stillness`() {
        val rig = Rig()
        repeat(12) { rig.frame(flame(on = it % 2 == 0)) }
        val lastFlicker = rig.now
        assertThat(rig.taps()).isEmpty()
        while (rig.taps().isEmpty() && rig.session.phase == MeasurePhase.PROBING) rig.frame()
        assertThat(rig.taps()).hasSize(1)
        assertThat(rig.now - lastFlicker).isAtLeast(400 * MS)
        assertThat(rig.now - lastFlicker).isAtMost(450 * MS)
        val checks = rig.actions.filterIsInstance<MeasureAction.BaselineChecked>()
        assertThat(checks.count { it.moving }).isAtLeast(11)
        checks.filter { it.moving }.forEach { assertThat(it.maxDelta).isGreaterThan(60f) }
        assertThat(checks.last()).isEqualTo(MeasureAction.BaselineChecked(0f, moving = false))
        assertThat(rig.session.probesSkipped).isNull()
    }

    @Test
    fun `columns that keep moving until probing time runs out skip the probes without touching anything`() {
        val rig = Rig()
        var frames = 0
        val skipped = MeasureAction.ProbesSkipped(ProbeSkipReason.NEVER_STILL)
        while (skipped !in rig.actions && frames < 60 * 5) {
            rig.frame(jumpingNote(frames))
            frames++
        }
        assertThat(rig.actions).contains(skipped)
        // Làn thấy ở khung đầu; hết 3,5 s ở khung thứ 1 + 3500 / 16,7 = 211.
        assertThat(frames).isIn(211..213)
        val checks = rig.actions.filterIsInstance<MeasureAction.BaselineChecked>()
        assertThat(checks.size).isAtLeast(69)
        assertThat(checks.all { it.moving }).isTrue()
        assertThat(rig.session.phase).isEqualTo(MeasurePhase.RECORDING)
        rig.frames(300)
        assertThat(rig.taps()).isEmpty()
        assertThat(rig.session.probes).isEmpty()
        assertThat(rig.session.probesSkipped).isEqualTo(ProbeSkipReason.NEVER_STILL)
    }

    @Test
    fun `a note falling into the top of a column ends probing at once without any tap`() {
        val rig = Rig()
        var frames = 0
        while (rig.session.phase != MeasurePhase.RECORDING && frames < 30) rig.frame(withNote(top = 220 + 7 * frames++))
        assertThat(rig.actions).contains(MeasureAction.ProbesSkipped(ProbeSkipReason.NOTES_FALLING))
        assertThat(frames).isAtMost(10)
        rig.frames(300)
        assertThat(rig.taps()).isEmpty()
        assertThat(rig.session.probesSkipped).isEqualTo(ProbeSkipReason.NOTES_FALLING)
    }

    @Test
    fun `moving notes, then a still gap of 3, 6 or 18 frames, then moving notes again never tap`() {
        for (gap in listOf(3, 6, 18)) for (start in listOf(60, 61, 62)) {
            val rig = Rig()
            for (i in 1..260) rig.frame(if (i in start until start + gap) countdown else jumpingNote(i))
            assertWithMessage("gap $gap from frame $start").that(rig.taps()).isEmpty()
        }
    }

    @Test
    fun `starting in the middle of a song never taps when a lane has notes 300 to 800 ms apart`() {
        for (period in listOf(300, 400, 450, 500, 800)) {
            val rig = Rig()
            val frameAt = song(period)
            for (i in 1..260) rig.frame(frameAt(i))
            assertWithMessage("notes every $period ms").that(rig.taps()).isEmpty()
            assertWithMessage("notes every $period ms").that(rig.session.probesSkipped).isEqualTo(ProbeSkipReason.NOTES_FALLING)
        }
    }

    @Test
    fun `when the columns become still too late for a probe, probing ends with probes skipped`() {
        val rig = Rig()
        // Lửa nhấp nháy tới khoảng 3 s sau khi thấy làn; nền chỉ yên ở khoảng 3,4 s, còn dưới 400 ms.
        repeat(180) { rig.frame(flame(on = it % 2 == 0)) }
        while (rig.session.phase == MeasurePhase.PROBING) rig.frame()
        assertThat(rig.taps()).isEmpty()
        assertThat(rig.actions).contains(MeasureAction.ProbesSkipped(ProbeSkipReason.NO_TIME_LEFT))
        assertThat(rig.session.probesSkipped).isEqualTo(ProbeSkipReason.NO_TIME_LEFT)
    }

    @Test
    fun `a flower that stays still while the baseline is taken does not stop the probes`() {
        val rig = Rig()
        rig.frames(BASELINE_FRAMES, withNote())
        assertThat(rig.session.probesSkipped).isNull()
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
        // Lần đầu ở 400 ms; mỗi lần chạm không sáng tốn khoảng 417 ms chờ cộng 150 ms nghỉ: lần thứ 6 rơi vào khoảng
        // 3,23 s, chỉ còn 270 ms.
        assertThat(tapAtMs).hasSize(5)
        assertThat(tapAtMs.max()).isAtMost(3_500L - 400L)
    }

    @Test
    fun `the 3500 ms of probing count from when the lane search finished, not from when its frame arrived`() {
        val rig = Rig()
        // Tìm làn trên khung đầu tốn 140 ms, như log Lần A.
        val foundAt = rig.now + FRAME_NS + 140 * MS
        rig.reads += listOf(rig.now + FRAME_NS, foundAt)
        rig.frame(flame(on = true))
        rig.reads.clear()
        rig.now = foundAt
        // Lửa nhấp nháy mãi: nền không bao giờ yên, chạm thử chỉ kết thúc khi hết giờ.
        var i = 1
        while (rig.session.phase == MeasurePhase.PROBING) rig.frame(flame(on = i++ % 2 == 0))
        assertThat(rig.actions).contains(MeasureAction.ProbesSkipped(ProbeSkipReason.NEVER_STILL))
        assertThat(rig.now - foundAt).isGreaterThan(3_500 * MS)
        assertThat(rig.now - foundAt).isAtMost(3_500 * MS + FRAME_NS)
    }

    @Test
    fun `probing that runs out of time after a few probes says why it ended and how many probes were sent`() {
        val rig = Rig()
        rig.frames(3 + 60 * 4)
        val end = ProbingEnd(ProbeSkipReason.NO_TIME_LEFT, sent = 5, planned = 9)
        assertThat(rig.actions.filterIsInstance<MeasureAction.ProbingEnded>()).containsExactly(MeasureAction.ProbingEnded(end))
        assertThat(rig.session.probingEnd).isEqualTo(end)
        assertThat(end.label).isEqualTo("NO_TIME_LEFT")
    }

    @Test
    fun `probing that sends every planned probe ends as all done`() {
        val rig = Rig()
        rig.frames(BASELINE_FRAMES)
        while (rig.session.phase == MeasurePhase.PROBING) {
            val pending = rig.taps().lastOrNull()
            rig.frames(2)
            if (pending != null) rig.frame(lit(pending.lanes))
        }
        assertThat(rig.session.probingEnd).isEqualTo(ProbingEnd(reason = null, sent = 9, planned = 9))
        assertThat(rig.session.probingEnd?.label).isEqualTo("ALL_DONE")
    }

    @Test
    fun `a run stopped during probing records that probing ended with the stop`() {
        val rig = Rig()
        rig.frames(BASELINE_FRAMES)
        val actions = rig.session.stop(MeasureStopReason.USER)
        val end = ProbingEnd(reason = null, sent = 1, planned = 9, stoppedBy = MeasureStopReason.USER)
        assertThat(actions.filterIsInstance<MeasureAction.ProbingEnded>()).containsExactly(MeasureAction.ProbingEnded(end))
        assertThat(actions.last()).isInstanceOf(MeasureAction.Stopped::class.java)
        assertThat(end.label).isEqualTo("STOPPED_USER")
    }

    @Test
    fun `a run that never found the lanes has no probing end`() {
        val rig = Rig()
        rig.frames(130, empty)
        assertThat(rig.session.probingEnd).isNull()
        assertThat(rig.actions.filterIsInstance<MeasureAction.ProbingEnded>()).isEmpty()
    }

    @Test
    fun `notes appearing at the top of a column end the probes at once`() {
        val rig = Rig()
        rig.frames(BASELINE_FRAMES + 2)
        assertThat(rig.taps()).hasSize(1)
        rig.frame(withNote())
        assertThat(rig.session.phase).isEqualTo(MeasurePhase.RECORDING)
        rig.frames(300)
        assertThat(rig.taps()).hasSize(1)
    }

    @Test
    fun `a background that changes slowly ends the probes as columns changed, not as notes falling`() {
        val rig = Rig()
        var frames = 0
        while (rig.session.phase != MeasurePhase.RECORDING && frames < 60) rig.frame(glow(20 + 8 * frames++))
        assertThat(rig.taps()).isEmpty()
        val checks = rig.actions.filterIsInstance<MeasureAction.BaselineChecked>()
        assertThat(checks.none { it.moving }).isTrue()
        assertThat(rig.actions).contains(MeasureAction.ProbesSkipped(ProbeSkipReason.COLUMNS_CHANGED))
        assertThat(rig.session.probesSkipped).isEqualTo(ProbeSkipReason.COLUMNS_CHANGED)
    }

    @Test
    fun `a probe cut short is marked aborted with the reason, a probe that finished is not`() {
        val rig = Rig()
        rig.frames(BASELINE_FRAMES)
        val first = rig.taps().single()
        rig.frame(lit(first.lanes))
        while (rig.taps().size < 2) rig.frame()
        rig.frame(withNote())
        assertThat(rig.session.phase).isEqualTo(MeasurePhase.RECORDING)
        val probes = rig.session.probes
        assertThat(probes).hasSize(4)
        assertThat(probes.take(2).map { it.abortedBy }).containsExactly(null, null)
        assertThat(probes.take(2).all { it.roundTripMs != null }).isTrue()
        assertThat(probes.drop(2).map { it.abortedBy }).containsExactly(ProbeSkipReason.COLUMNS_CHANGED, ProbeSkipReason.COLUMNS_CHANGED)
        assertThat(rig.actions.filterIsInstance<MeasureAction.ProbeDone>().last().results).isEqualTo(probes.drop(2))
        assertThat(rig.session.probesSkipped).isNull()
    }

    @Test
    fun `probing never lasts longer than three and a half seconds`() {
        val rig = Rig(MeasureConfig(probeTimeoutMs = 3_000))
        rig.frames(3 + 60 * 4)
        assertThat(rig.session.phase).isEqualTo(MeasurePhase.RECORDING)
    }

    /** Phiên không có mức giữ nào để thử: ghi ngay từ khung thấy làn, là khung duy nhất đã gửi. */
    private fun recordingRig(): Rig {
        val rig = Rig(MeasureConfig(probeHoldsMs = emptyList()))
        rig.frame()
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

    /** Ghi 80 giây; trả mọi [MeasureAction.OfferColumns] kèm thời điểm tính từ lúc bắt đầu ghi, ms. */
    private fun offersOver80Seconds(): List<Pair<Long, MeasureAction.OfferColumns>> {
        val rig = recordingRig()
        // Lúc bắt đầu ghi là khung duy nhất của recordingRig().
        val start = rig.now
        val offers = ArrayList<Pair<Long, MeasureAction.OfferColumns>>()
        repeat(60 * 80) {
            rig.frame().filterIsInstance<MeasureAction.OfferColumns>().forEach { offers += (rig.now - start) / MS to it }
        }
        return offers
    }

    @Test
    fun `every frame of the two 15 second column windows is offered with its time in the window, and 60 frames from second 7 are the burst`() {
        val offers = offersOver80Seconds()
        for ((window, range) in listOf(0 to (15_000L until 30_000L), 1 to (60_000L until 75_000L))) {
            val inWindow = offers.filter { it.second.window == window }
            assertThat(inWindow.minOf { it.first }).isAtLeast(range.first)
            assertThat(inWindow.maxOf { it.first }).isLessThan(range.last + 1)
            inWindow.forEach { (at, offer) -> assertThat(offer.offsetMs).isEqualTo(at - range.first) }
            // 15 giây ở 60 khung mỗi giây.
            assertThat(inWindow.size).isIn(899..901)
            val burst = inWindow.filter { it.second.burst }.map { it.second.offsetMs }
            assertThat(burst).hasSize(60)
            assertThat(burst.min()).isIn(7_000L..7_017L)
            assertThat(burst.max()).isLessThan(8_000L)
        }
    }

    @Test
    fun `with the agreed budget and column images of 300 to 430 KB, each window keeps the 60 frame burst and at least 30 sparse frames over the whole window`() {
        val offers = offersOver80Seconds()
        val plan = MeasureSession({ 0L }).columnPlan
        for (size in listOf(302_012L, 382_107L, 430_000L)) {
            val budget = ImageBudget(ImageBudget.FULL_LIMIT_BYTES, ImageBudget.COLUMNS_LIMIT_BYTES, plan)
            val sparse = List(2) { ArrayList<Long>() }
            for ((_, offer) in offers) {
                val taken = budget.offerColumns(offer.window, offer.offsetMs, offer.burst, firstGuess = 720L * 464 * 3 / 2)
                if (taken !is ImageBudget.ColumnOffer.Take) continue
                budget.settle(taken.reservation, size)
                if (!offer.burst) sparse[offer.window] += offer.offsetMs
            }
            assertWithMessage("$size bytes").that(budget.burstSavedByWindow()).containsExactly(60, 60).inOrder()
            assertWithMessage("$size bytes").that(budget.sparseSavedByWindow()).isEqualTo(sparse.map { it.size })
            sparse.forEach { offsets ->
                assertWithMessage("$size bytes").that(offsets.size).isAtLeast(30)
                assertWithMessage("$size bytes").that(offsets.first()).isLessThan(500L)
                assertWithMessage("$size bytes").that(offsets.last()).isAtLeast(14_000L)
                val firstHalf = offsets.count { it < 7_500 }
                assertWithMessage("$size bytes").that(firstHalf.toDouble() / offsets.size).isWithin(0.1).of(0.5)
            }
            budget.columnsWrittenByWindow().forEach { assertThat(it).isAtMost(ImageBudget.COLUMNS_LIMIT_BYTES / 2) }
        }
    }

    @Test
    fun `at the most detailed size QA measured, the burst still keeps all 60 frames`() {
        val offers = offersOver80Seconds()
        val budget = ImageBudget(ImageBudget.FULL_LIMIT_BYTES, ImageBudget.COLUMNS_LIMIT_BYTES, MeasureSession({ 0L }).columnPlan)
        for ((_, offer) in offers) {
            val taken = budget.offerColumns(offer.window, offer.offsetMs, offer.burst, firstGuess = 720L * 464 * 3 / 2)
            if (taken is ImageBudget.ColumnOffer.Take) budget.settle(taken.reservation, 613_054)
        }
        assertThat(budget.burstSavedByWindow()).containsExactly(60, 60).inOrder()
        // 37,5 MiB chỉ đủ 64 ảnh cỡ này: 60 cho đợt, còn khoảng 4 khung thưa.
        budget.sparseSavedByWindow().forEach { assertThat(it).isIn(2..4) }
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

        /** Khung 1 (thấy làn) tới khung 25 trải đúng 400 ms: nền yên được nhận và lần chạm thử đầu gửi ở khung 25. */
        const val BASELINE_FRAMES = 25
    }
}
