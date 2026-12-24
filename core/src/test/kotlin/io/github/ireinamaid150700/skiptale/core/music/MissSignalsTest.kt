package io.github.ireinamaid150700.skiptale.core.music

import com.google.common.truth.Truth.assertThat
import io.github.ireinamaid150700.skiptale.core.OpenCvTestSupport
import org.junit.Before
import org.junit.Test

class MissSignalsTest {
    @Before fun setUp() = OpenCvTestSupport.ensureLoaded()

    private val calm = IntArray(18) { if (it % 3 == 0) 190 else if (it % 3 == 1) 127 else 89 }
    private var t = 0L

    private fun MissSignals.combo(c: ComboReading): List<MissSignal> {
        t += 16_000_000L
        return onFrame(t, c, calm, calm)
    }

    private fun v(n: Int) = ComboReading.Value(n)

    @Test
    fun `twelve then hidden reports a drop to zero`() {
        val s = MissSignals()
        assertThat(s.combo(v(12))).isEmpty()
        val out = s.combo(ComboReading.Hidden)
        assertThat(out).containsExactly(MissSignal.ComboDropped(t, 12, 0))
        assertThat(s.combo(ComboReading.Hidden)).isEmpty()
    }

    @Test
    fun `forty eight then forty three reports a drop`() {
        val s = MissSignals()
        s.combo(v(48))
        assertThat(s.combo(v(43))).containsExactly(MissSignal.ComboDropped(t, 48, 43))
    }

    @Test
    fun `rising combo reports nothing`() {
        val s = MissSignals()
        for (n in listOf(0, 1, 2, 9, 10, 11, 99, 100)) assertThat(s.combo(v(n))).isEmpty()
        assertThat(s.combo(ComboReading.Hidden).size).isEqualTo(1)
        for (n in listOf(1, 2, 3)) assertThat(s.combo(v(n))).isEmpty()
    }

    @Test
    fun `dropping to one still reports because a chord miss can leave combo one`() {
        val s = MissSignals()
        s.combo(v(12))
        assertThat(s.combo(v(1))).containsExactly(MissSignal.ComboDropped(t, 12, 1))
    }

    @Test
    fun `no label neither reports nor forgets the previous value`() {
        val s = MissSignals()
        s.combo(v(12))
        assertThat(s.combo(ComboReading.NoLabel)).isEmpty()
        assertThat(s.combo(v(5))).containsExactly(MissSignal.ComboDropped(t, 12, 5))
    }

    @Test
    fun `zero at the countdown then hidden is not a drop`() {
        val s = MissSignals()
        s.combo(v(0))
        assertThat(s.combo(ComboReading.Hidden)).isEmpty()
        assertThat(s.failures).isEqualTo(0)
    }

    @Test
    fun `unreadable counts as digits and a fall in digit count reports with unknown from`() {
        val s = MissSignals()
        s.combo(ComboReading.Unreadable(2))
        assertThat(s.combo(ComboReading.Unreadable(2))).isEmpty()
        // Hai chữ số xuống một chữ số đọc được: giảm, chưa biết giá trị cũ.
        assertThat(s.combo(v(7))).containsExactly(MissSignal.ComboDropped(t, null, 7))
        // Từ giá trị đọc được xuống ít chữ số hơn mà chưa đọc được: to là cận trên.
        s.combo(v(12))
        assertThat(s.combo(ComboReading.Unreadable(1))).containsExactly(MissSignal.ComboDropped(t, 12, 9))
        // Không đọc được rồi ẩn: giảm với from chưa biết.
        assertThat(s.combo(ComboReading.Hidden)).containsExactly(MissSignal.ComboDropped(t, null, 0))
    }

    @Test
    fun `unreadable with the same digit count reports nothing`() {
        val s = MissSignals()
        s.combo(v(48))
        assertThat(s.combo(ComboReading.Unreadable(2))).isEmpty()
        assertThat(s.combo(v(3))).containsExactly(MissSignal.ComboDropped(t, null, 3))
    }

    // Phần cắt cột của Lần A: ảnh 720x464 gồm 6 cột 120 px, dán vào khung 2376x1080 ở đúng chỗ rồi lấy số đo vành bằng FrameSampler.
    private fun rings(name: String): FrameSample {
        val crop = SyntheticFrame.fromPng(javaClass.classLoader.getResourceAsStream("music/columns/$name.png")!!)
        val xs = listOf(564, 814, 1063, 1313, 1562, 1812)
        val left = listOf(504, 754, 1003, 1253, 1502, 1752)
        val full = SyntheticFrame(2376, 1080).fill(190, 127, 89)
        for (lane in 0 until 6) for (y in 0 until 464) for (x in 0 until 121) {
            val sx = 120 * lane + minOf(x, 119)
            val i = y * crop.rowStride + sx * 4
            full.set(left[lane] + x, 509 + y, crop.bytes[i].toInt() and 255, crop.bytes[i + 1].toInt() and 255, crop.bytes[i + 2].toInt() and 255)
        }
        return FrameSampler(LaneGeometry(LaneLayout(xs, 909), 2376, 1080)).sample(full.frame())
    }

    private fun MissSignals.ring(f: FrameSample, at: Long = 1_000_000_000L) =
        onFrame(at, ComboReading.NoLabel, f.ringOuter, f.ringInner)

    @Test
    fun `red ring on lane four is reported once for that lane only`() {
        val s = MissSignals()
        // Số đo thật của Lần A, khung 2724 (31,67 s) làn 4: ngoài 215,106,74, trong 184,104,73. Hoa đỏ đã hiện ở khung 2722
        // (ảnh cột `miss-red-ring-lane4`) nhưng vành ngoài mới 187,105,74: luật báo trễ khoảng 2 khung (20 ms).
        val o = calm.copyOf()
        intArrayOf(215, 106, 74).copyInto(o, 12)
        val i = calm.copyOf()
        intArrayOf(184, 104, 73).copyInto(i, 12)
        assertThat(s.onFrame(1_000_000_000L, ComboReading.NoLabel, o, i)).containsExactly(MissSignal.RedRing(1_000_000_000L, 4))
        assertThat(s.onFrame(1_016_000_000L, ComboReading.NoLabel, o, i)).isEmpty()
        assertThat(s.failures).isEqualTo(1)
    }

    @Test
    fun `red flower at the very first frame is not yet reported`() {
        // Ảnh cột khung 2722: chấm làn 4 đã đỏ nhưng vành ngoài chưa tới ngưỡng; ghi lại để biết độ trễ của luật.
        val s = MissSignals()
        assertThat(s.ring(rings("miss-red-ring-lane4"))).isEmpty()
    }

    @Test
    fun `pink hold head, golden glow and blue hit light are not red rings`() {
        val s = MissSignals()
        // Khung 2616: lane 1 hoa hồng ở chấm, lane 2 ánh vàng, lane 3 ánh xanh khi chạm, các lane còn lại nền lửa cam.
        assertThat(s.ring(rings("hold-head-pink-lane1"))).isEmpty()
        assertThat(s.failures).isEqualTo(0)
    }

    private fun ringsWith(lane: Int, outer: IntArray, inner: IntArray = calm.copyOf()): Pair<IntArray, IntArray> {
        val o = calm.copyOf()
        outer.copyInto(o, lane * 3)
        return o to inner
    }

    @Test
    fun `strong red ring from the real data is reported on both lanes of a chord`() {
        val s = MissSignals()
        // Khung 4202 của Lần A: làn 1 ngoài 215,97,67 và làn 3 ngoài 218,100,69, vành trong sáng (G 145).
        val o = calm.copyOf()
        intArrayOf(215, 97, 67).copyInto(o, 3)
        intArrayOf(218, 100, 69).copyInto(o, 9)
        val i = calm.copyOf()
        intArrayOf(253, 145, 120).copyInto(i, 3)
        intArrayOf(253, 145, 120).copyInto(i, 9)
        val out = s.onFrame(5_000_000_000L, ComboReading.NoLabel, o, i)
        assertThat(out).containsExactly(MissSignal.RedRing(5_000_000_000L, 1), MissSignal.RedRing(5_000_000_000L, 3))
        assertThat(s.failures).isEqualTo(2)
    }

    @Test
    fun `yellow flower, orange background and hit light are not red`() {
        val s = MissSignals()
        // Hoa vàng ở vành ngoài (khung 2198 lane 1), nền cam, ánh xanh khi chạm.
        val (o, i) = ringsWith(1, intArrayOf(255, 176, 74))
        assertThat(s.onFrame(1L, ComboReading.NoLabel, o, i)).isEmpty()
        val (o2, i2) = ringsWith(2, intArrayOf(148, 178, 217))
        assertThat(s.onFrame(2L, ComboReading.NoLabel, o2, i2)).isEmpty()
        assertThat(s.onFrame(3L, ComboReading.NoLabel, calm, calm)).isEmpty()
    }

    @Test
    fun `a red ring that flickers inside the refractory window reports once and again after it`() {
        val s = MissSignals()
        val red = ringsWith(0, intArrayOf(233, 105, 64))
        val calmPair = calm to calm
        fun feed(at: Long, p: Pair<IntArray, IntArray>) = s.onFrame(at, ComboReading.NoLabel, p.first, p.second)
        assertThat(feed(0L, red)).hasSize(1)
        assertThat(feed(16_000_000L, calmPair)).isEmpty()
        assertThat(feed(32_000_000L, red)).isEmpty()
        assertThat(feed(48_000_000L, calmPair)).isEmpty()
        assertThat(feed(400_000_000L, red)).hasSize(1)
        assertThat(s.redRings).isEqualTo(2)
    }

    @Test
    fun `a red ring and the combo drop that follow each other count as one failure`() {
        val s = MissSignals()
        s.onFrame(0L, v(12), calm, calm)
        val red = ringsWith(4, intArrayOf(233, 105, 64))
        s.onFrame(100_000_000L, v(12), red.first, red.second)
        s.onFrame(300_000_000L, ComboReading.Hidden, calm, calm)
        assertThat(s.failures).isEqualTo(1)
        assertThat(s.redRings).isEqualTo(1)
        assertThat(s.comboDrops).isEqualTo(1)
    }

    @Test
    fun `a combo drop with no red ring nearby counts as one failure and a red ring alone counts too`() {
        val s = MissSignals()
        s.onFrame(0L, v(12), calm, calm)
        s.onFrame(100_000_000L, ComboReading.Hidden, calm, calm)
        assertThat(s.failures).isEqualTo(1)
        val red = ringsWith(0, intArrayOf(233, 105, 64))
        s.onFrame(5_000_000_000L, ComboReading.Hidden, red.first, red.second)
        assertThat(s.failures).isEqualTo(2)
    }

    @Test
    fun `a drop long after a red ring does not pair with it`() {
        val s = MissSignals()
        s.onFrame(0L, v(12), calm, calm)
        val red = ringsWith(0, intArrayOf(233, 105, 64))
        s.onFrame(100_000_000L, v(12), red.first, red.second)
        s.onFrame(3_000_000_000L, ComboReading.Hidden, calm, calm)
        assertThat(s.failures).isEqualTo(2)
    }

    @Test
    fun `two red rings of a chord with one combo drop count as two failures`() {
        val s = MissSignals()
        s.onFrame(0L, v(9), calm, calm)
        val o = calm.copyOf()
        intArrayOf(233, 105, 64).copyInto(o, 0)
        intArrayOf(228, 104, 59).copyInto(o, 15)
        s.onFrame(100_000_000L, v(9), o, calm)
        s.onFrame(200_000_000L, v(1), calm, calm)
        assertThat(s.failures).isEqualTo(2)
    }
}
