package io.github.ireinamaid150700.skiptale.core.music

import com.google.common.collect.Range
import com.google.common.truth.Truth.assertThat
import org.junit.Test
import java.io.DataInputStream
import java.io.EOFException
import java.util.Random
import java.util.zip.GZIPInputStream
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

class FallSpeedEstimatorTest {
    private val blockPx = 8.0
    private val blocks = LaneGeometry.PROFILE_BLOCKS // cột cao 464 px như Lần A
    private val frameNs = 1_000_000_000L / 60

    /** Độ sáng nền khác nhau theo từng khối, để thử nền không phẳng. */
    private fun background(lane: Int, b: Int) = 30f + ((b * 7 + lane * 3) % 11)

    /**
     * Khối `b` sáng thêm 170 theo phần diện tích bị hoa `[top, top + FLOWER_PX)` phủ, cộng nhiễu ±1,5. Mép trên của hoa
     * lúc [tMs] do [topAt] cho.
     */
    private fun frame(
        tNs: Long, laneTops: List<(Double) -> List<Double>>, rnd: Random, flicker: Float, px: Double = blockPx,
    ): ProfileFrame {
        val tMs = tNs / 1e6
        val lanes = laneTops.mapIndexed { lane, topsAt ->
            // Nền nhấp nháy: cả cột lệch cùng một lượng, ngẫu nhiên theo từng khung và từng làn.
            val shift = if (flicker > 0f) (rnd.nextFloat() * 2 - 1) * flicker else 0f
            val tops = topsAt(tMs)
            FloatArray(blocks) { b ->
                var v = background(lane, b) + shift
                for (top in tops) {
                    val cover = max(0.0, min((b + 1) * px, top + FLOWER_PX) - max(b * px, top))
                    v += (170 * cover / px).toFloat()
                }
                v + (rnd.nextFloat() - 0.5f) * 3f
            }
        }
        return ProfileFrame(tNs, lanes)
    }

    /** Mép trên lúc đầu của các hoa một làn: chuỗi hoa cách nhau không đều, hoa đầu ở trên đỉnh cột. */
    private fun startTops(lane: Int, rnd: Random, count: Int = 14): List<Double> {
        var y = -FLOWER_PX - lane * 40
        return List(count) { y -= FLOWER_PX + 20 + rnd.nextInt(140); y }
    }

    /**
     * [count] khung cách nhau [intervalNs]; mỗi làn của [noteLanes] có chuỗi hoa rơi đều với tốc độ [speeds] (theo làn,
     * px/ms), các làn khác chỉ có nền.
     */
    private fun frames(
        count: Int,
        laneCount: Int = 2,
        noteLanes: Set<Int> = (0 until laneCount).toSet(),
        flicker: Float = 0f,
        speeds: List<Double> = List(laneCount) { SPEED },
        intervalNs: Long = frameNs,
        px: Double = blockPx,
    ): List<ProfileFrame> {
        val rnd = Random(7)
        val starts = List(laneCount) { startTops(it, rnd) }
        val laneTops = List(laneCount) { lane ->
            { tMs: Double -> if (lane in noteLanes) starts[lane].map { it + speeds[lane] * tMs } else emptyList() }
        }
        return List(count) { frame(it * intervalNs, laneTops, rnd, flicker, px) }
    }

    @Test
    fun `96 px flowers falling at 0_8 px per ms at 60 fps are estimated within 3 percent`() {
        val est = estimateFallSpeed(frames(240), blockPx)!!
        assertThat(abs(est - SPEED) / SPEED).isLessThan(0.03)
    }

    @Test
    fun `a screen of height 720 gives the right speed with a fractional block size`() {
        // Khung 1584x720, vạch ở y 606: cột cao 310 px, chia 58 khối được 5,34 px mỗi khối. Chia nguyên cho 5 px, lệch 6,5%.
        val geometry = LaneGeometry(LaneLayout(List(6) { 100 + it * 166 }, 606), 1584, 720)
        val exact = geometry.columnHeight.toDouble() / LaneGeometry.PROFILE_BLOCKS
        val speed = SPEED * 720 / 1080 // cùng đường rơi, màn nhỏ hơn thì px/ms nhỏ hơn
        val est = estimateFallSpeed(frames(240, speeds = List(2) { speed }, px = exact), exact)!!
        assertThat(abs(est - speed) / speed).isLessThan(0.03)
        val truncatedPx = (geometry.columnHeight / LaneGeometry.PROFILE_BLOCKS).toDouble()
        val truncated = estimateFallSpeed(frames(240, speeds = List(2) { speed }, px = exact), truncatedPx)!!
        assertThat(abs(truncated - speed) / speed).isGreaterThan(0.05)
    }

    @Test
    fun `static background without notes gives null`() {
        assertThat(estimateFallSpeed(frames(240, noteLanes = emptySet()), blockPx)).isNull()
    }

    @Test
    fun `flickering background without notes gives null`() {
        assertThat(estimateFallSpeed(frames(240, laneCount = 6, noteLanes = emptySet(), flicker = 8f), blockPx)).isNull()
    }

    @Test
    fun `flicker of 15 with notes on one of six lanes is estimated within 3 percent`() {
        val est = estimateFallSpeed(frames(240, laneCount = 6, noteLanes = setOf(2), flicker = 15f), blockPx)!!
        assertThat(abs(est - SPEED) / SPEED).isLessThan(0.03)
    }

    @Test
    fun `fewer notes than the minimum gives null`() {
        assertThat(estimateFallSpeed(frames(240).take(6), blockPx)).isNull()
        assertThat(estimateFallSpeed(frames(240), blockPx, minNotes = 100_000)).isNull()
    }

    @Test
    fun `a flower is not measured once it reaches the bottom of the read zone`() {
        // Hoa rơi 0,8 px/ms trong vùng đọc, nhưng từ lúc mép dưới qua y 790 (cột 280 px) thì như bị ghim: chỉ còn
        // 0,2 px/ms. Bộ ước chỉ được dùng những lần nhìn hoa nằm trọn vùng đọc.
        val zoneBottomPx = LaneGeometry.READ_ZONE_BLOCKS * blockPx.toDouble()
        val rnd = Random(7)
        val starts = List(2) { startTops(it, rnd) }
        val laneTops = List(2) { lane ->
            { tMs: Double ->
                starts[lane].map { start ->
                    val free = start + SPEED * tMs
                    val pinFrom = zoneBottomPx - FLOWER_PX
                    if (free <= pinFrom) free else pinFrom + (free - pinFrom) / 4
                }
            }
        }
        val pinned = List(240) { frame(it * frameNs, laneTops, rnd, 0f) }
        val est = estimateFallSpeed(pinned, blockPx)!!
        assertThat(abs(est - SPEED) / SPEED).isLessThan(0.03)
    }

    @Test
    fun `a note seen fewer than 8 times is not used`() {
        // 1,6 px/ms ở 30 khung mỗi giây: mỗi khung dời 53 px, hoa chỉ nằm trọn vùng đọc 3 tới 4 lần.
        assertThat(estimateFallSpeed(frames(120, speeds = listOf(1.6, 1.6), intervalNs = 1_000_000_000L / 30), blockPx, minNotes = 1))
            .isNull()
    }

    @Test
    fun `the speed is the median of the slopes of the notes`() {
        val rnd = Random(7)
        val speeds = listOf(0.60, 0.64, 0.90)
        // Mỗi làn một hoa, bắt đầu ngay trên đỉnh cột.
        val laneTops = List(3) { lane -> { tMs: Double -> listOf(-FLOWER_PX + speeds[lane] * tMs) } }
        val one = List(60) { frame(it * frameNs, laneTops, rnd, 0f) }
        val est = estimateFallSpeed(one, blockPx, minNotes = 3)!!
        assertThat(est).isWithin(0.64 * 0.02).of(0.64)
    }

    @Test
    fun `Lan A captures give a fall speed between 0_63 and 0_655 px per ms`() {
        // Tech lead đo 0,642 ở khối 8 px sau khi bỏ hoa bị cắt; worker của QA đo 0,638 tới 0,644 ở độ phân giải 1 px.
        val est = estimateFallSpeed(lanA().captures, LAN_A_BLOCK_PX)!!
        assertThat(est).isIn(Range.closed(0.63, 0.655))
    }

    @Test
    fun `duplicate captures do not change the fall speed`() {
        val lanA = lanA()
        assertThat(lanA.distinct.size).isLessThan(lanA.captures.size)
        assertThat(estimateFallSpeed(lanA.captures, LAN_A_BLOCK_PX)).isEqualTo(estimateFallSpeed(lanA.distinct, LAN_A_BLOCK_PX))

        // Mỗi khung game được chụp hai lần, lần sau cách nửa khung và giống hệt từng byte.
        val game = frames(240)
        val doubled = game.flatMap { listOf(it, ProfileFrame(it.timestampNanos + frameNs / 2, it.lanes.map(FloatArray::copyOf))) }
        assertThat(estimateFallSpeed(doubled, blockPx)).isEqualTo(estimateFallSpeed(game, blockPx))
    }

    @Test
    fun `game frames captured twice count once at the game frame interval`() {
        val game = frames(120)
        val doubled = game.flatMap { listOf(it, ProfileFrame(it.timestampNanos + frameNs / 2, it.lanes.map(FloatArray::copyOf))) }
        val timing = distinctFrameTiming(doubled)!!
        assertThat(timing.fps).isWithin(0.01).of(60.0)
        assertThat(timing.intervalP50Ms).isWithin(0.001).of(frameNs / 1e6)
        assertThat(timing.intervalP99Ms).isWithin(0.001).of(frameNs / 1e6)
    }

    @Test
    fun `intervals that start on a frame without notes are not counted`() {
        // 60 khung có nốt ở 60 fps, rồi nốt hết; nền chỉ đổi mỗi 100 ms (nhấp nháy cả cột, không có nốt).
        val notes = frames(60)
        val quietStart = notes.last().timestampNanos + frameNs
        val quiet = frames(10, noteLanes = emptySet(), flicker = 8f).mapIndexed { k, f ->
            ProfileFrame(quietStart + k * 100_000_000L, f.lanes)
        }
        val timing = distinctFrameTiming(notes + quiet)!!
        assertThat(timing.intervalP99Ms).isWithin(0.001).of(frameNs / 1e6)
        assertThat(timing.fps).isWithin(0.01).of(60.0)
        // 9 khoảng bắt đầu ở khung yên lặng bị loại; mọi khoảng đều được tính hoặc bị loại.
        assertThat(timing.excludedIntervals).isAtLeast(9)
        assertThat(timing.intervals + timing.excludedIntervals).isEqualTo(69)
    }

    @Test
    fun `no interval with a note gives null timing`() {
        assertThat(distinctFrameTiming(frames(120, noteLanes = emptySet(), flicker = 8f))).isNull()
        assertThat(distinctFrameTiming(frames(1))).isNull()
    }

    @Test
    fun `Lan A shows about 45 distinct game frames per second`() {
        // 863 lần chụp trong 10 s, 451 hình khác nhau: máy chụp khoảng 86 lần mỗi giây, game vẽ khoảng 45 khung.
        val lanA = lanA()
        val timing = distinctFrameTiming(lanA.captures)!!
        assertThat(timing.fps).isIn(Range.closed(44.0, 46.0))
        assertThat(timing.intervalP50Ms).isIn(Range.closed(21.0, 23.0))
        assertThat(timing.intervalP99Ms).isAtLeast(timing.intervalP50Ms)
        assertThat(timing.intervals + timing.excludedIntervals).isEqualTo(lanA.distinct.size - 1)
        assertThat(distinctFrameTiming(lanA.distinct)).isEqualTo(timing)
    }

    /** Các lần chụp của Lần A và riêng những lần chụp có hình khác lần trước, theo cờ ghi trong tệp. */
    private class Captures(val captures: List<ProfileFrame>, val distinct: List<ProfileFrame>)

    /**
     * 10 giây hồ sơ cột của Lần A (log 20261223-182009, khung 1726 tới 2588, gồm cả các khung tech lead dùng để đo).
     * Chỉ có độ sáng dải giữa của cột làn, không có ảnh hay UID.
     *
     * Định dạng, lặp lại cho từng lần chụp: mốc ns (8 byte big-endian), một byte cờ (1 = dải giữa giống hệt lần chụp
     * trước, 0 = mới). Cờ 0 thì theo sau là 6 × 58 số 2 byte big-endian: tổng R+G+B của dải giữa ở từng khối, theo làn
     * rồi theo khối. Chia 3 cho ra đúng giá trị `FrameSample.coreLuma`.
     */
    private fun lanA(): Captures {
        val captures = ArrayList<ProfileFrame>()
        val distinct = ArrayList<ProfileFrame>()
        val stream = requireNotNull(javaClass.getResourceAsStream("/music/lan-a-profile.bin.gz"))
        DataInputStream(GZIPInputStream(stream).buffered()).use { input ->
            var last: List<FloatArray>? = null
            while (true) {
                val ts = try { input.readLong() } catch (_: EOFException) { break }
                val lanes = if (input.readByte().toInt() == 1) {
                    requireNotNull(last).map(FloatArray::copyOf)
                } else {
                    List(LAN_A_LANES) { FloatArray(LaneGeometry.PROFILE_BLOCKS) { input.readUnsignedShort() / 3f } }.also {
                        distinct += ProfileFrame(ts, it)
                    }
                }
                captures += ProfileFrame(ts, lanes)
                last = lanes
            }
        }
        return Captures(captures, distinct)
    }

    private companion object {
        const val SPEED = 0.8

        /** Hoa thật dài 11–12 khối, khoảng 100 px. */
        const val FLOWER_PX = 96.0
        const val LAN_A_LANES = 6

        /** Cột Lần A cao 973 − 509 = 464 px, chia 58 khối. */
        const val LAN_A_BLOCK_PX = 464.0 / LaneGeometry.PROFILE_BLOCKS
    }
}
