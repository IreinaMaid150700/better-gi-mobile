package io.github.ireinamaid150700.skiptale.music

import com.google.common.truth.Truth.assertThat
import io.github.ireinamaid150700.skiptale.core.music.ComboReading
import io.github.ireinamaid150700.skiptale.core.music.MissSignal
import io.github.ireinamaid150700.skiptale.core.music.play.AttributedMiss
import io.github.ireinamaid150700.skiptale.core.music.play.BreakCheck
import io.github.ireinamaid150700.skiptale.core.music.play.BreakDecision
import io.github.ireinamaid150700.skiptale.core.music.play.BreakOutcome
import io.github.ireinamaid150700.skiptale.core.music.play.MissCause
import io.github.ireinamaid150700.skiptale.core.music.play.NoteKind
import io.github.ireinamaid150700.skiptale.core.music.play.NoteRow
import io.github.ireinamaid150700.skiptale.core.music.play.RiskKind
import io.github.ireinamaid150700.skiptale.core.music.play.SeenNote
import io.github.ireinamaid150700.skiptale.core.music.play.TimedTouch
import io.github.ireinamaid150700.skiptale.core.music.play.TouchAction
import io.github.ireinamaid150700.skiptale.core.music.play.TouchFate
import io.github.ireinamaid150700.skiptale.core.music.play.TouchRecord
import io.github.ireinamaid150700.skiptale.core.touch.ControllerEvent
import io.github.ireinamaid150700.skiptale.core.touch.GesturePlan
import io.github.ireinamaid150700.skiptale.core.touch.LanePoint
import io.github.ireinamaid150700.skiptale.core.touch.StrokePlan
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.util.Properties

class PlayRecorderTest {
    @get:Rule val tmp = TemporaryFolder()

    private val ms = 1_000_000L

    private fun lines(dir: File, name: String) = File(dir, name).readLines()

    private fun tap(id: Int, lane: Int) = SeenNote(id, lane, NoteKind.TAP, 1_000 * ms, 9, 0.64, false, 700 * ms, 800 * ms)

    @Test
    fun `a note row has the note, its press and release with planned and actual times`() {
        val press = TouchRecord(TimedTouch(1, 950 * ms, 2, TouchAction.PRESS_SHORT, 7), 949 * ms, 951 * ms, TouchFate.SENT)
        val release = TouchRecord(TimedTouch(2, 980 * ms, 2, TouchAction.RELEASE, 7), 979 * ms, 981 * ms, TouchFate.SENT)
        val line = PlayRecorder.noteLine(1, NoteRow(tap(7, 2), press, release))
        val cols = line.split(',')
        val header = PlayRecorder.NOTES_HEADER.split(',')
        assertThat(cols).hasSize(header.size)
        val row = header.zip(cols).toMap()
        assertThat(row["lane"]).isEqualTo("2")
        assertThat(row["kind"]).isEqualTo("TAP")
        assertThat(row["sightings"]).isEqualTo("9")
        assertThat(row["arrival_ns"]).isEqualTo("${1_000 * ms}")
        assertThat(row["slope"]).isEqualTo("0.6400")
        assertThat(row["press_at_ns"]).isEqualTo("${950 * ms}")
        assertThat(row["press_actual_ns"]).isEqualTo("${951 * ms}")
        assertThat(row["release_actual_ns"]).isEqualTo("${981 * ms}")
        assertThat(row["release_fate"]).isEqualTo("SENT")
        assertThat(row["early_release_ns"]).isEmpty()
    }

    @Test
    fun `a note never pressed leaves the touch columns empty`() {
        val cols = PlayRecorder.noteLine(2, NoteRow(tap(3, 0), null, null)).split(',')
        assertThat(cols).hasSize(PlayRecorder.NOTES_HEADER.split(',').size)
        assertThat(cols[0]).isEqualTo("2")
        assertThat(cols.drop(10).all { it.isEmpty() }).isTrue()
    }

    @Test
    fun `controller events are written without commas in the detail`() {
        val plan = GesturePlan(
            listOf(
                StrokePlan(1, LanePoint(0f, 0f), 0, 1, continuesPrevious = false, willContinue = true),
                StrokePlan(4, LanePoint(0f, 0f), 0, 1, continuesPrevious = true, willContinue = false),
            ),
        )
        val events = listOf(
            ControllerEvent.Sent(5, 12, plan, setOf(4), accepted = true, newPressesInRun = 3, dueNanos = 4),
            ControllerEvent.Risky(6, setOf(1, 2), 612, mapOf(3 to 10L)),
            ControllerEvent.Unavoidable(7, setOf(5), 3, emptyMap()),
            ControllerEvent.Dropped(8, setOf(0), setOf(1, 2)),
        )
        for (e in events) {
            val (kind, _, detail) = PlayRecorder.describe(e)
            assertThat(kind).doesNotContain(",")
            assertThat(detail).doesNotContain(",")
        }
        assertThat(PlayRecorder.describe(events[0]).third).contains("changes=+1@0|-4@1")
        assertThat(PlayRecorder.describe(events[1]).third).contains("oldest_age_ms=612")
    }

    @Test
    fun `finish writes every file with the level in the summary`() {
        val dir = File(tmp.root, "20261224-153000-off-30")
        val recorder = PlayRecorder(dir)
        recorder.event(1, "start level=-30")
        recorder.frame(1, 0, 10, 12, 3_000, duplicate = false, inZone = true, ComboReading.Value(12), 0.64, "DEFAULT")
        recorder.frame(1, 1, 20, 22, 2_000, duplicate = true, inZone = false, null, null, null)
        recorder.controller(1, ControllerEvent.Unavoidable(30, setOf(0), 3, emptyMap()))
        recorder.miss(
            1, MissSignal.RedRing(40, 3), 45, AttributedMiss(40, MissCause.MAYBE_SYSTEM_CANCEL, RiskKind.UNAVOIDABLE, 30),
        )
        val ok = recorder.finish(
            rows = listOf(1 to NoteRow(tap(1, 0), null, null)),
            breakChecks = listOf(
                1 to BreakCheck(TouchRecord(TimedTouch(9, 50, 2, TouchAction.BREAK_RUN, 4), 49, 51, TouchFate.SENT), 51, 600, 800, 1, 0),
            ),
            breakDecisions = listOf(1 to BreakDecision(4, 2, 600, 2, BreakOutcome.SCHEDULED, 50)),
            summary = mapOf("level.ms" to "-30", "level.label" to "-30"),
        )
        assertThat(ok).isTrue()
        assertThat(lines(dir, PlayRecorder.EVENTS)).containsExactly("1 start level=-30")
        assertThat(lines(dir, PlayRecorder.FRAMES)).hasSize(3)
        assertThat(lines(dir, PlayRecorder.FRAMES)[1]).isEqualTo("1,0,10,12,3000,0,1,12,0.6400,DEFAULT")
        assertThat(lines(dir, PlayRecorder.TOUCHES)[1]).startsWith("1,30,unavoidable,,")
        assertThat(lines(dir, PlayRecorder.MISSES)[0]).isEqualTo(PlayRecorder.MISSES_HEADER)
        assertThat(lines(dir, PlayRecorder.MISSES)[1]).isEqualTo("1,40,red_ring,3,,,,45,MAYBE_SYSTEM_CANCEL,UNAVOIDABLE,30")
        assertThat(lines(dir, PlayRecorder.NOTES)).hasSize(2)
        assertThat(lines(dir, PlayRecorder.BREAKS)).containsExactly(
            PlayRecorder.BREAKS_HEADER,
            "decision,1,4,2,600,2,SCHEDULED,50,,,,,,,,",
            "handed,1,4,2,,,,50,9,49,51,SENT,600,800,1,0",
        ).inOrder()
        val header = PlayRecorder.BREAKS_HEADER.split(',').size
        lines(dir, PlayRecorder.BREAKS).forEach { assertThat(it.split(',')).hasSize(header) }
        val summary = Properties().apply { File(dir, PlayRecorder.SUMMARY).inputStream().use { load(it) } }
        assertThat(summary.getProperty("level.ms")).isEqualTo("-30")
        assertThat(summary.getProperty("log.write_errors")).isEqualTo("0")
    }

    @Test
    fun `a combo drop to zero carries the frame where the combo was first seen at zero`() {
        val toZero = PlayRecorder.missLine(
            2, MissSignal.ComboDropped(100, 48, 0), 117, AttributedMiss(100, MissCause.TIMING_OR_READING, null, null),
        )
        assertThat(toZero).isEqualTo("2,100,combo_drop,,48,0,100,117,TIMING_OR_READING,,")
        val lower = PlayRecorder.missLine(
            2, MissSignal.ComboDropped(200, 48, 12), 217, AttributedMiss(200, MissCause.TIMING_OR_READING, null, null),
        )
        assertThat(lower.split(',')[6]).isEmpty()
        assertThat(toZero.split(',')).hasSize(PlayRecorder.MISSES_HEADER.split(',').size)
    }

    @Test
    fun `writes after finish are ignored`() {
        val dir = File(tmp.root, "run")
        val recorder = PlayRecorder(dir)
        assertThat(recorder.finish(emptyList(), emptyList(), emptyList(), emptyMap())).isTrue()
        recorder.event(1, "late")
        assertThat(lines(dir, PlayRecorder.EVENTS)).isEmpty()
    }

    @Test
    fun `combo readings have short names`() {
        assertThat(PlayRecorder.comboText(null)).isEmpty()
        assertThat(PlayRecorder.comboText(ComboReading.NoLabel)).isEqualTo("no_label")
        assertThat(PlayRecorder.comboText(ComboReading.Hidden)).isEqualTo("hidden")
        assertThat(PlayRecorder.comboText(ComboReading.Value(48))).isEqualTo("48")
        assertThat(PlayRecorder.comboText(ComboReading.Unreadable(2))).isEqualTo("unreadable2")
    }
}
