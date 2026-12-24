package io.github.ireinamaid150700.skiptale.core.music.play

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class PlayCriteriaTest {

    private val ms = 1_000_000L

    private fun note(id: Int, sightings: Int) =
        SeenNote(id, 0, NoteKind.TAP, 0L, sightings, null, false, 0L, 0L)

    @Test
    fun `sightings p05 uses nearest rank over every note`() {
        val stats = PlayStats()
        (1..20).forEach { stats.onNote(note(it, if (it == 1) 4 else 10 + it)) }
        // 20 nốt: rank ceil(5 * 20 / 100) = 1, tức số nhỏ nhất.
        assertThat(stats.criteria().sightingsP05).isEqualTo(4)
        assertThat(stats.criteria().sightingsPass).isFalse()
        stats.onNote(note(21, 30))
        // 21 nốt: rank 2.
        assertThat(stats.criteria().sightingsP05).isEqualTo(12)
        assertThat(stats.criteria().sightingsPass).isTrue()
    }

    @Test
    fun `distinct frame gaps count only after a distinct frame with a note in the zone and skip duplicates`() {
        val stats = PlayStats()
        stats.onCapture(0, 1 * ms, duplicate = false, notesInZone = false)
        stats.onCapture(11 * ms, 1 * ms, duplicate = true, notesInZone = false)
        stats.onCapture(22 * ms, 1 * ms, duplicate = false, notesInZone = true) // khung trước không có nốt: không tính
        stats.onCapture(33 * ms, 1 * ms, duplicate = true, notesInZone = true)
        stats.onCapture(44 * ms, 1 * ms, duplicate = false, notesInZone = true) // 22 ms
        stats.onCapture(80 * ms, 1 * ms, duplicate = false, notesInZone = false) // 36 ms
        stats.onCapture(200 * ms, 1 * ms, duplicate = false, notesInZone = true) // khung trước không có nốt
        val c = stats.criteria()
        assertThat(c.distinctIntervals).isEqualTo(2)
        assertThat(c.distinctIntervalP50Ms).isEqualTo(22.0)
        assertThat(c.distinctIntervalP99Ms).isEqualTo(36.0)
        assertThat(c.distinctIntervalMaxMs).isEqualTo(36.0)
        assertThat(c.distinctPass).isTrue()
    }

    @Test
    fun `a pause does not count as a gap between game frames`() {
        val stats = PlayStats()
        stats.onCapture(0, 1 * ms, duplicate = false, notesInZone = true)
        stats.onGap()
        stats.onCapture(5_000 * ms, 1 * ms, duplicate = false, notesInZone = true)
        stats.onCapture(5_017 * ms, 1 * ms, duplicate = false, notesInZone = true)
        assertThat(stats.criteria().distinctIntervalMaxMs).isEqualTo(17.0)
    }

    @Test
    fun `processing p95 and p99 cover every capture and fail above 5 and 10 ms`() {
        val stats = PlayStats()
        repeat(98) { stats.onCapture(it * 11 * ms, 2 * ms, duplicate = false, notesInZone = false) }
        stats.onCapture(98 * 11 * ms, 6 * ms, duplicate = false, notesInZone = false)
        stats.onCapture(99 * 11 * ms, 12 * ms, duplicate = false, notesInZone = false)
        val c = stats.criteria()
        assertThat(c.processingP95Ms).isEqualTo(2.0)
        assertThat(c.processingP99Ms).isEqualTo(6.0)
        assertThat(c.processingPass).isTrue()
        assertThat(c.capture!!.frames).isEqualTo(100)
        stats.onCapture(100 * 11 * ms, 12 * ms, duplicate = false, notesInZone = false)
        assertThat(stats.criteria().processingP99Ms).isEqualTo(12.0)
        assertThat(stats.criteria().processingPass).isFalse()
    }

    @Test
    fun `nothing measured gives empty criteria`() {
        val c = PlayStats().criteria()
        assertThat(c.notes).isEqualTo(0)
        assertThat(c.sightingsP05).isNull()
        assertThat(c.sightingsPass).isNull()
        assertThat(c.distinctPass).isNull()
        assertThat(c.processingPass).isNull()
        assertThat(c.capture).isNull()
    }

    @Test
    fun `Lan A meets the sightings and distinct frame criteria`() {
        val engine = NoteEngine(LAN_A_GEOMETRY)
        val stats = PlayStats()
        for (sample in lanACaptures()) {
            val frame = engine.onFrame(sample, offsetMs = 0)
            frame.notes.forEach(stats::onNote)
            stats.onCapture(sample.timestampNanos, 1 * ms, frame.duplicate, frame.notesInZone)
        }
        val c = stats.criteria()
        assertThat(c.notes).isEqualTo(259)
        assertThat(c.sightingsPass).isTrue()
        // Kế hoạch: Lần A 36,0 ms (p50 22,1 ms, lớn nhất 44,8 ms).
        assertThat(c.distinctIntervalP99Ms!!).isWithin(2.0).of(36.0)
        assertThat(c.distinctPass).isTrue()
    }

    @Test
    fun `the song ends once lanes stay gone for 1500 ms after enough notes`() {
        val end = SongEndTracker(minNotes = 20, goneMs = 1_500)
        end.onFrame(0, lanesVisible = false, notes = 5) // chưa đủ nốt: đếm ngược hay màn khác
        end.onFrame(2_000 * ms, lanesVisible = false, notes = 5)
        assertThat(end.complete).isFalse()
        end.onFrame(3_000 * ms, lanesVisible = false, notes = 20)
        end.onFrame(4_000 * ms, lanesVisible = true, notes = 20) // làn hiện lại: đếm lại
        end.onFrame(4_100 * ms, lanesVisible = false, notes = 20)
        end.onFrame(5_599 * ms, lanesVisible = false, notes = 20)
        assertThat(end.complete).isFalse()
        end.onFrame(5_600 * ms, lanesVisible = false, notes = 20)
        assertThat(end.complete).isTrue()
        end.onFrame(6_000 * ms, lanesVisible = true, notes = 20)
        assertThat(end.complete).isTrue()
        // Mốc làn biến mất và mốc xác nhận, để summary cho thấy hết bài nằm sau đuôi nốt cuối.
        assertThat(end.lanesGoneAtNanos).isEqualTo(4_100 * ms)
        assertThat(end.completedAtNanos).isEqualTo(5_600 * ms)
    }

    @Test
    fun `a pause restarts the lanes gone count`() {
        val end = SongEndTracker(minNotes = 1, goneMs = 1_500)
        end.onFrame(0, lanesVisible = false, notes = 1)
        end.onGap()
        end.onFrame(1_000 * ms, lanesVisible = false, notes = 1)
        end.onFrame(2_000 * ms, lanesVisible = false, notes = 1)
        assertThat(end.complete).isFalse()
        end.onFrame(2_500 * ms, lanesVisible = false, notes = 1)
        assertThat(end.complete).isTrue()
    }

    @Test
    fun `a miss after an unavoidable or risky line in the same touch run may be a system cancel`() {
        val a = MissAttribution(lagMs = 100)
        a.onRunStart(1_000 * ms)
        a.onRule(1_200 * ms, RiskKind.RISKY)
        assertThat(a.attribute(1_500 * ms)).isEqualTo(
            AttributedMiss(1_500 * ms, MissCause.MAYBE_SYSTEM_CANCEL, RiskKind.RISKY, 1_200 * ms),
        )
    }

    @Test
    fun `a miss with no line before it or only lines of an earlier touch run is timing or reading`() {
        val a = MissAttribution(lagMs = 100)
        assertThat(a.attribute(500 * ms).cause).isEqualTo(MissCause.TIMING_OR_READING)
        a.onRunStart(1_000 * ms)
        a.onRule(1_200 * ms, RiskKind.UNAVOIDABLE)
        a.onRunStart(2_000 * ms)
        val miss = a.attribute(2_500 * ms)
        assertThat(miss.cause).isEqualTo(MissCause.TIMING_OR_READING)
        assertThat(miss.rule).isNull()
    }

    @Test
    fun `a touch run that starts after the press time of the miss does not hide the line`() {
        val a = MissAttribution(lagMs = 100)
        a.onRunStart(1_000 * ms)
        a.onRule(1_200 * ms, RiskKind.UNAVOIDABLE)
        a.onRunStart(1_450 * ms) // lượt mới sau lúc nhấn của lần trượt (1 500 - 100 = 1 400)
        assertThat(a.attribute(1_500 * ms).cause).isEqualTo(MissCause.MAYBE_SYSTEM_CANCEL)
        // Dòng tới sau tín hiệu trượt thì không tính.
        val b = MissAttribution()
        b.onRule(2_000 * ms, RiskKind.RISKY)
        assertThat(b.attribute(1_900 * ms).cause).isEqualTo(MissCause.TIMING_OR_READING)
    }
}
