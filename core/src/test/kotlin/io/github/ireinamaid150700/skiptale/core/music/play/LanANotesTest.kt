package io.github.ireinamaid150700.skiptale.core.music.play

import com.google.common.collect.Range
import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import org.junit.Test

/**
 * Engine trên các lần chụp thật của Lần A (bài Fitness Lesson / Huyền Thoại, 58,7 s, 5044 lần chụp). Tech lead dò được
 * 259 nốt, trong đó 30 nốt giữ dài 0,4–0,8 s, hợp âm tối đa 2 làn, tốc độ rơi 0,64 px/ms (#16, #13).
 */
class LanANotesTest {

    private val frames: List<NoteFrame> by lazy {
        val engine = NoteEngine(LAN_A_GEOMETRY)
        lanACaptures().map { engine.onFrame(it, offsetMs = 0) }
    }
    private val notes by lazy { frames.flatMap { it.notes } }

    @Test fun `half the captures are repeats of the previous game frame and are dropped`() {
        assertThat(frames).hasSize(5044)
        assertThat(frames.count { it.duplicate }).isEqualTo(2412)
    }

    @Test fun `the song has 259 notes with 30 holds and each note is seen at least 8 times at p05`() {
        assertThat(notes).hasSize(259)
        assertThat(notes.count { it.kind == NoteKind.HOLD_HEAD }).isEqualTo(30)
        assertThat(notes.count { it.kind == NoteKind.HOLD_TAIL }).isEqualTo(30)
        val sightings = notes.map { it.sightings }.sorted()
        assertThat(sightings[sightings.size * 5 / 100]).isAtLeast(8)
        assertThat(sightings.first()).isAtLeast(4)
    }

    @Test fun `every head is followed by its tail in the same lane 0 4 to 0 8 s later`() {
        for (lane in 0 until 6) {
            val inLane = notes.filter { it.lane == lane }.sortedBy { it.arrivalNanos }
            var head: SeenNote? = null
            for (note in inLane) {
                when (note.kind) {
                    NoteKind.HOLD_HEAD -> {
                        assertWithMessage("lane $lane head ${note.id} while another is open").that(head).isNull()
                        head = note
                    }
                    NoteKind.HOLD_TAIL -> {
                        val open = requireNotNull(head) { "tail ${note.id} without head" }
                        val ms = (note.arrivalNanos - open.arrivalNanos) / 1e6
                        assertWithMessage("hold ${open.id} lane $lane").that(ms).isIn(Range.closed(380.0, 850.0))
                        head = null
                    }
                    NoteKind.TAP -> assertWithMessage("tap ${note.id} inside a hold").that(head).isNull()
                }
            }
            assertWithMessage("lane $lane").that(head).isNull()
        }
        assertThat(frames.flatMap { it.anomalies }).isEmpty()
    }

    @Test fun `chords have at most two lanes and two notes in one lane are never closer than 150 ms`() {
        val byTime = notes.sortedBy { it.arrivalNanos }
        for (note in byTime) {
            val together = byTime.count { kotlin.math.abs(it.arrivalNanos - note.arrivalNanos) <= 20_000_000L }
            assertWithMessage("note ${note.id}").that(together).isAtMost(2)
        }
        for (lane in 0 until 6) {
            val times = notes.filter { it.lane == lane }.map { it.arrivalNanos }.sorted()
            times.zipWithNext { a, b -> assertWithMessage("lane $lane").that(b - a).isAtLeast(150_000_000L) }
        }
    }

    @Test fun `the speed estimated during the song stays near 0 64 px per ms without a warning`() {
        val speeds = frames.mapNotNull { it.speed }
        val estimated = speeds.filter { it.source == SpeedSource.ESTIMATED }
        assertThat(estimated.size).isGreaterThan(speeds.size / 2)
        // Trung vị 20 nốt gần nhất dao động 0,619–0,651 theo đoạn bài (cả khi đo mép trên, mép dưới hay tâm hoa).
        for (speed in estimated) assertThat(speed.value).isIn(Range.closed(0.61, 0.66))
        val values = estimated.map { it.value }.sorted()
        assertThat(values[values.size / 2]).isIn(Range.closed(0.635, 0.648))
        assertThat(estimated.none { it.warn }).isTrue()
        // Tech lead (#16): giá trị cuối bài nằm trong 0,63–0,655.
        assertThat(estimated.last().value).isIn(Range.closed(0.63, 0.655))
    }

    @Test fun `arrival times use the fixed default speed and not the estimate`() {
        // Bộ ước chỉ để cảnh báo và ghi log: tắt hẳn bộ ước (không bao giờ đủ nốt) không được đổi nốt nào hay giờ nào.
        val noEstimate = NoteEngine(LAN_A_GEOMETRY, PlayConfig(speedMinNotes = 1_000, speedMaxNotes = 1_000))
        val fixed = lanACaptures().map { noEstimate.onFrame(it, offsetMs = 0) }
        assertThat(fixed.flatMap { it.notes }).isEqualTo(notes)
        assertThat(fixed.flatMap { it.touches }).isEqualTo(frames.flatMap { it.touches })
        assertThat(fixed.mapNotNull { it.speed }.map { it.source }.toSet()).containsExactly(SpeedSource.DEFAULT)
    }

    @Test fun `every note gets its touches and each lane alternates press and release`() {
        val touches = frames.flatMap { it.touches }
        val cancelled = frames.flatMap { it.cancel }.toSet()
        val live = touches.filter { it.id !in cancelled }
        assertThat(live.count { it.action == TouchAction.PRESS_SHORT }).isEqualTo(199)
        assertThat(live.count { it.action == TouchAction.PRESS_HOLD }).isEqualTo(30)
        assertThat(live.count { it.action == TouchAction.RELEASE }).isEqualTo(229)
        for (lane in 0 until 6) {
            val actions = live.filter { it.lane == lane }.sortedBy { it.atNanos }.map { it.action == TouchAction.RELEASE }
            actions.forEachIndexed { i, release -> assertWithMessage("lane $lane touch $i").that(release).isEqualTo(i % 2 == 1) }
        }
        // Lệnh nào cũng được đặt trước giờ gửi.
        val decidedAt = notes.associate { it.id to it.decidedNanos }
        for (t in live) assertThat(t.atNanos).isGreaterThan(decidedAt.getValue(t.noteId))
    }

    @Test fun `the break test cuts about half of the long holds only when no other lane is held`() {
        val engine = NoteEngine(LAN_A_GEOMETRY, breakTest = true)
        val breaks = lanACaptures().flatMap { engine.onFrame(it, 0).breaks }
        val outcomes = breaks.groupingBy { it.outcome }.eachCount()
        println("Lan A break outcomes $outcomes")
        // 30 nốt giữ, khoảng 15 lượt ngắt. Nhiều nốt giữ thứ chẵn luôn có nốt nhấn ở làn khác chen giữa (NO_GAP); lượt ngắt
        // của chúng chuyển sang nốt đủ dài kế tiếp, vài lượt cuối bài không còn nốt nào nhận.
        assertThat(outcomes[BreakOutcome.SCHEDULED]).isIn(Range.closed(11, 16))
        assertThat(outcomes[BreakOutcome.TOO_LATE]).isNull()
    }
}
