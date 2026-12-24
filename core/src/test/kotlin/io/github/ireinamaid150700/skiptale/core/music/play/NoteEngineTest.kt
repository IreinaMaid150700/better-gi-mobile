package io.github.ireinamaid150700.skiptale.core.music.play

import com.google.common.collect.Range
import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import io.github.ireinamaid150700.skiptale.core.music.FrameSample
import org.junit.Test

class NoteEngineTest {

    private class Run(val frames: List<NoteFrame>) {
        val notes get() = frames.flatMap { it.notes }
        val touches get() = frames.flatMap { it.touches }
        val cancelled get() = frames.flatMap { it.cancel }.toSet()
        val live get() = touches.filter { it.id !in cancelled }
        val breaks get() = frames.flatMap { it.breaks }
        val anomalies get() = frames.flatMap { it.anomalies }

        fun ms(touch: TimedTouch) = touch.atNanos / 1e6
    }

    private fun run(
        samples: List<FrameSample>,
        breakTest: Boolean = false,
        config: PlayConfig = PlayConfig(),
        offset: (Long) -> Int = { 0 },
    ): Run {
        val engine = NoteEngine(LAN_A_GEOMETRY, config, breakTest)
        return Run(samples.map { engine.onFrame(it, offset(it.timestampNanos / 1_000_000)) })
    }

    @Test fun `a falling yellow flower is one tap pressed 50 ms before it reaches the line and released 30 ms later`() {
        val r = run(SynthSong(listOf(SynthNote(lane = 1, arrivalMs = 2000.0))).frames(1000.0, 2500.0))
        val note = r.notes.single()
        assertThat(note.kind).isEqualTo(NoteKind.TAP)
        assertThat(note.lane).isEqualTo(1)
        assertThat(note.sightings).isAtLeast(12)
        assertThat(note.arrivalNanos / 1e6).isIn(Range.closed(1996.0, 2004.0))
        val (press, release) = r.touches
        assertThat(press.action).isEqualTo(TouchAction.PRESS_SHORT)
        assertThat(r.ms(press)).isIn(Range.closed(1946.0, 1954.0))
        assertThat(release.action).isEqualTo(TouchAction.RELEASE)
        assertThat(release.atNanos - press.atNanos).isEqualTo(30_000_000L)
        // Chốt lịch khi hoa rời vùng đọc, còn hơn 150 ms trước lúc nhấn.
        assertThat(press.atNanos - note.decidedNanos).isAtLeast(150_000_000L)
    }

    @Test fun `the offset moves presses and releases and a change mid song applies from the next note`() {
        val song = SynthSong(listOf(SynthNote(0, 2000.0), SynthNote(3, 3000.0), SynthNote(4, 3600.0, tailMs = 4200.0)))
        val r = run(song.frames(1000.0, 4500.0)) { tMs -> if (tMs < 2300) 30 else -40 }
        val presses = r.live.filter { it.action != TouchAction.RELEASE }
        assertThat(r.ms(presses[0])).isIn(Range.closed(1976.0, 1984.0))
        assertThat(r.ms(presses[1])).isIn(Range.closed(2906.0, 2914.0))
        assertThat(r.ms(presses[2])).isIn(Range.closed(3506.0, 3514.0))
        val tailRelease = r.live.last { it.action == TouchAction.RELEASE && it.lane == 4 }
        assertThat(r.ms(tailRelease)).isIn(Range.closed(4126.0, 4134.0))
    }

    @Test fun `a hold presses at the head and releases 20 ms after the tail time and its safety release is cancelled`() {
        val r = run(SynthSong(listOf(SynthNote(lane = 2, arrivalMs = 2000.0, tailMs = 2600.0))).frames(1000.0, 3000.0))
        assertThat(r.notes.map { it.kind }).containsExactly(NoteKind.HOLD_HEAD, NoteKind.HOLD_TAIL).inOrder()
        assertThat(r.notes.first().barSeen).isTrue()
        val press = r.touches.first()
        assertThat(press.action).isEqualTo(TouchAction.PRESS_HOLD)
        assertThat(r.ms(press)).isIn(Range.closed(1946.0, 1954.0))
        val safety = r.touches.single { it.action == TouchAction.RELEASE && it.atNanos == press.atNanos + 4_000_000_000L }
        assertThat(r.cancelled).containsExactly(safety.id)
        val release = r.live.single { it.action == TouchAction.RELEASE }
        assertThat(r.ms(release)).isIn(Range.closed(2566.0, 2574.0))
        assertThat(r.anomalies).isEmpty()
    }

    @Test fun `a head whose tail is never seen is released by the safety limit`() {
        val song = SynthSong(listOf(SynthNote(lane = 5, arrivalMs = 2000.0, tailMs = 20_000.0)))
        val r = run(song.frames(1000.0, 6500.0))
        assertThat(r.notes.map { it.kind }).containsExactly(NoteKind.HOLD_HEAD)
        val press = r.touches.first()
        assertThat(r.live.map { it.action }).containsExactly(TouchAction.PRESS_HOLD, TouchAction.RELEASE).inOrder()
        assertThat(r.live.last().atNanos - press.atNanos).isEqualTo(4_000_000_000L)
        assertThat(r.anomalies).containsExactly(NoteAnomaly.HoldTimedOut(r.notes.single().id, 5))
    }

    @Test fun `repeated captures of one game frame are dropped and do not count as sightings`() {
        val song = SynthSong(listOf(SynthNote(lane = 0, arrivalMs = 2000.0)))
        // Game vẽ 60 khung mỗi giây, máy chụp mỗi khung hai lần.
        val game = song.frames(1000.0, 2500.0)
        val captures = game.flatMap { listOf(it, zoneLike(it, it.timestampNanos + 8_000_000L)) }
        val r = run(captures)
        val once = run(game)
        assertThat(r.frames.count { it.duplicate } - once.frames.count { it.duplicate }).isEqualTo(game.size)
        assertThat(r.notes.single().sightings).isEqualTo(once.notes.single().sightings)
        assertThat(r.notes.single().arrivalNanos).isEqualTo(once.notes.single().arrivalNanos)
    }

    @Test fun `nothing falling means no touch and the Hoan My text and the cream connector are never notes`() {
        val song = SynthSong(emptyList()) { tMs, paint ->
            // Chữ phán định đứng yên, cao 4 khối, ở làn 2 và 3.
            for (lane in 2..3) for (block in 24..27) paint(lane, block, SynthColor.YELLOW)
            // Đường nối ngang màu kem, dày 2 khối, rơi qua mọi làn.
            val block = ((tMs - 1000) * 0.64 / 8).toInt() % 34
            for (lane in 0 until 6) for (b in block..block + 1) paint(lane, b, SynthColor.CREAM)
        }
        val r = run(song.frames(1000.0, 4000.0))
        assertThat(r.notes).isEmpty()
        assertThat(r.touches).isEmpty()
    }

    @Test fun `a red miss ring colour falling through the read zone is not a note`() {
        val red = intArrayOf(235, 100, 80)
        val song = SynthSong(emptyList()) { tMs, paint ->
            val bottom = 959 - 0.64 * (2000 - tMs)
            for (block in 0 until 35) {
                val center = 509 + block * 8 + 4
                if (center >= bottom - 96 && center < bottom) paint(3, block, red)
            }
        }
        assertThat(run(song.frames(1000.0, 2500.0)).notes).isEmpty()
    }

    @Test fun `a two lane chord gives two presses at the same time`() {
        val r = run(SynthSong(listOf(SynthNote(1, 2000.0), SynthNote(4, 2000.0))).frames(1000.0, 2500.0))
        val presses = r.touches.filter { it.action == TouchAction.PRESS_SHORT }
        assertThat(presses.map { it.lane }.toSet()).containsExactly(1, 4)
        assertThat(kotlin.math.abs(presses[0].atNanos - presses[1].atNanos)).isAtMost(2_000_000L)
    }

    @Test fun `the speed is estimated from notes seen at least 8 times only to warn and never moves the presses`() {
        val notes = (0 until 14).map { SynthNote(it % 6, 2000.0 + it * 400) }
        val song = SynthSong(notes, speed = 0.8).frames(1000.0, 8000.0)
        val r = run(song)
        val speeds = r.frames.mapNotNull { it.speed }
        assertThat(speeds.first()).isEqualTo(FallSpeed(0.64, SpeedSource.DEFAULT, warn = false))
        val last = speeds.last()
        assertThat(last.source).isEqualTo(SpeedSource.ESTIMATED)
        assertThat(last.value).isIn(Range.closed(0.78, 0.82))
        assertThat(last.warn).isTrue()
        // Lúc nhấn vẫn tính bằng 0,64 (Tech lead, #16): giống hệt khi tắt hẳn bộ ước.
        val noEstimate = run(song, config = PlayConfig(speedMinNotes = 1_000, speedMaxNotes = 1_000))
        assertThat(r.touches).isEqualTo(noEstimate.touches)
    }

    @Test fun `an estimate outside 0 3 to 2 px per ms is never used`() {
        val config = PlayConfig(maxSpeed = 0.7)
        val notes = (0 until 10).map { SynthNote(it % 6, 2000.0 + it * 400) }
        val speeds = run(SynthSong(notes, speed = 0.8).frames(1000.0, 7000.0), config = config).frames.mapNotNull { it.speed }
        assertThat(speeds.map { it.value }.toSet()).containsExactly(0.64)
        assertThat(speeds.map { it.source }.toSet()).containsExactly(SpeedSource.DEFAULT)
    }

    @Test fun `the break test cuts every second hold of at least 400 ms once in the middle at least 150 ms from both ends`() {
        val holds = listOf(
            SynthNote(0, 2000.0, 2600.0), // 600 ms, đủ dài thứ 1: không ngắt
            SynthNote(1, 3000.0, 3300.0), // 300 ms: không tính
            SynthNote(2, 4000.0, 4500.0), // thứ 2: ngắt
            SynthNote(3, 5000.0, 5800.0), // thứ 3: không ngắt
            SynthNote(4, 6200.0, 6900.0), // thứ 4: ngắt
            SynthNote(5, 7400.0, 7800.0), // thứ 5: không ngắt
            SynthNote(0, 8400.0, 9600.0), // thứ 6, dài 1,2 s: ngắt sớm nhất có thể
        )
        val r = run(SynthSong(holds).frames(1000.0, 10_000.0), breakTest = true)
        assertThat(r.breaks.map { it.ordinal to it.outcome }).containsExactly(
            1 to BreakOutcome.ODD, 2 to BreakOutcome.SCHEDULED, 3 to BreakOutcome.ODD,
            4 to BreakOutcome.SCHEDULED, 5 to BreakOutcome.ODD, 6 to BreakOutcome.SCHEDULED,
        ).inOrder()
        val cuts = r.live.filter { it.action == TouchAction.BREAK_RUN }
        assertThat(cuts.map { it.lane }).containsExactly(2, 4, 0).inOrder()
        for (cut in cuts) {
            val press = r.live.last { it.lane == cut.lane && it.action == TouchAction.PRESS_HOLD && it.atNanos < cut.atNanos }
            val release = r.live.first { it.lane == cut.lane && it.action == TouchAction.RELEASE && it.atNanos > cut.atNanos }
            assertWithMessage("lane ${cut.lane}").that(cut.atNanos - press.atNanos).isAtLeast(150_000_000L)
            assertWithMessage("lane ${cut.lane}").that(release.atNanos - cut.atNanos).isAtLeast(150_000_000L)
        }
        // Hai nốt dưới 0,85 s được ngắt đúng giữa lúc nhấn và lúc nhả.
        for (cut in cuts.take(2)) {
            val press = r.live.last { it.lane == cut.lane && it.action == TouchAction.PRESS_HOLD && it.atNanos < cut.atNanos }
            val release = r.live.first { it.lane == cut.lane && it.action == TouchAction.RELEASE && it.atNanos > cut.atNanos }
            assertThat((cut.atNanos - (press.atNanos + release.atNanos) / 2) / 1e6).isIn(Range.closed(-6.0, 6.0))
        }
    }

    @Test fun `without the break test no break is ever sent`() {
        val r = run(SynthSong(listOf(SynthNote(0, 2000.0, 2600.0), SynthNote(2, 4000.0, 4500.0))).frames(1000.0, 5000.0))
        assertThat(r.touches.none { it.action == TouchAction.BREAK_RUN }).isTrue()
        assertThat(r.breaks).isEmpty()
    }

    private fun zoneLike(sample: FrameSample, timestampNanos: Long) =
        FrameSample(timestampNanos, sample.dot, sample.ringInner, sample.ringOuter, sample.profile)
}
