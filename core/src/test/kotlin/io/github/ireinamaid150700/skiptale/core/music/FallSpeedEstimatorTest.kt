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
    private val blockPx = 8
    private val blocks = 50 // cột cao 400 px
    private val frameNs = 1_000_000_000L / 60

    /** Độ sáng nền khác nhau theo từng khối, để thử việc trừ nền. */
    private fun background(lane: Int, b: Int) = 30f + ((b * 7 + lane * 3) % 11)

    /** Khối `b` sáng 200 theo phần diện tích bị nốt `[top, top+30)` phủ, cộng nhiễu ±1,5. */
    private fun frame(i: Int, notesTop: List<List<Double>>, rnd: Random, noteLanes: Set<Int>, flicker: Float): ProfileFrame {
        val tMs = i * frameNs / 1e6
        val lanes = notesTop.mapIndexed { lane, tops ->
            // Nền nhấp nháy: cả cột lệch cùng một lượng, ngẫu nhiên theo từng khung và từng làn.
            val shift = if (flicker > 0f) (rnd.nextFloat() * 2 - 1) * flicker else 0f
            FloatArray(blocks) { b ->
                var v = background(lane, b) + shift
                if (lane in noteLanes) {
                    for (t in tops) {
                        val top = t + SPEED * tMs
                        val cover = max(0.0, min((b + 1) * blockPx.toDouble(), top + 30) - max(b * blockPx.toDouble(), top))
                        v += (170 * cover / blockPx).toFloat()
                    }
                }
                v + (rnd.nextFloat() - 0.5f) * 3f
            }
        }
        return ProfileFrame(i * frameNs, lanes)
    }

    private fun frames(
        count: Int,
        laneCount: Int = 2,
        noteLanes: Set<Int> = (0 until laneCount).toSet(),
        flicker: Float = 0f,
    ): List<ProfileFrame> {
        val rnd = Random(7)
        // Mỗi làn có chuỗi nốt cách nhau không đều, nốt đầu ở trên đỉnh cột.
        val notes = List(laneCount) { lane ->
            var y = -30.0 - lane * 40
            List(14) { y -= 60 + rnd.nextInt(140); y }
        }
        return List(count) { frame(it, notes, rnd, noteLanes, flicker) }
    }

    @Test
    fun `30 px note falling at 0_8 px per ms at 60 fps is estimated within 5 percent`() {
        // 120 khung × 2 làn; khối 8 px, mỗi cặp dời 0,8 × 16,67 ≈ 13,3 px ≈ 1,67 khối.
        val est = estimateFallSpeed(frames(120), blockPx)!!
        assertThat(abs(est - SPEED) / SPEED).isLessThan(0.05)
    }

    @Test
    fun `static background without notes gives null`() {
        assertThat(estimateFallSpeed(frames(120, noteLanes = emptySet()), blockPx)).isNull()
    }

    @Test
    fun `flickering background without notes gives null`() {
        // Cả cột sáng tối ±8 theo từng khung, không có nốt: phần dư phẳng, không có đỉnh tương quan thật.
        assertThat(estimateFallSpeed(frames(120, laneCount = 6, noteLanes = emptySet(), flicker = 8f), blockPx)).isNull()
    }

    @Test
    fun `flicker of 15 with a note on one of six lanes is estimated within 10 percent`() {
        val est = estimateFallSpeed(frames(120, laneCount = 6, noteLanes = setOf(2), flicker = 15f), blockPx)!!
        assertThat(abs(est - SPEED) / SPEED).isLessThan(0.10)
    }

    @Test
    fun `fewer pairs than the minimum gives null`() {
        assertThat(estimateFallSpeed(frames(120).take(6), blockPx)).isNull()
        assertThat(estimateFallSpeed(frames(120), blockPx, minPairs = 100_000)).isNull()
    }

    @Test
    fun `Lan A captures give a fall speed between 0_61 and 0_67 px per ms`() {
        // Tech lead theo bông hoa vàng ở làn 1 qua ảnh cột c002158 tới c002171: 0,61 tới 0,67 px/ms.
        val est = estimateFallSpeed(lanA().captures, LAN_A_BLOCK_PX)!!
        assertThat(est).isIn(Range.closed(0.61, 0.67))
    }

    @Test
    fun `duplicate captures do not change the fall speed`() {
        val lanA = lanA()
        assertThat(lanA.distinct.size).isLessThan(lanA.captures.size)
        assertThat(estimateFallSpeed(lanA.captures, LAN_A_BLOCK_PX)).isEqualTo(estimateFallSpeed(lanA.distinct, LAN_A_BLOCK_PX))

        // Mỗi khung game được chụp hai lần, lần sau cách nửa khung và giống hệt từng byte.
        val game = frames(120)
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
        const val LAN_A_LANES = 6

        /** Cột Lần A cao 973 − 509 = 464 px, chia 58 khối. */
        const val LAN_A_BLOCK_PX = 464 / LaneGeometry.PROFILE_BLOCKS
    }
}
