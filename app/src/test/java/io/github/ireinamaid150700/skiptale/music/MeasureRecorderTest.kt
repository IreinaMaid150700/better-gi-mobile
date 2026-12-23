package io.github.ireinamaid150700.skiptale.music

import com.google.common.truth.Truth.assertThat
import io.github.ireinamaid150700.skiptale.core.music.ColumnPlan
import io.github.ireinamaid150700.skiptale.core.music.MeasureStopReason
import io.github.ireinamaid150700.skiptale.core.music.MeasureSummary
import io.github.ireinamaid150700.skiptale.core.music.ProbeResult
import io.github.ireinamaid150700.skiptale.core.music.ProbeSkipReason
import io.github.ireinamaid150700.skiptale.core.music.ProbingEnd
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.util.Properties

class MeasureRecorderTest {
    @get:Rule val tmp = TemporaryFolder()

    private val plan = ColumnPlan(windowsMs = listOf(15_000L, 15_000L), burstFrames = 60, sparseMinGapMs = 125)

    private fun finish(recorder: MeasureRecorder, probingEnd: ProbingEnd? = null) = recorder.finish(
        MeasureSummary(0L, MeasureStopReason.USER, null, null, emptyList(), emptyList(), null, emptyList(), null, probingEnd),
        emptyMap(),
    )

    private fun summaryOf(dir: File) = Properties().apply { File(dir, "summary.properties").inputStream().use { load(it) } }

    @Test fun `probes csv marks a probe cut short with its reason and leaves finished probes blank`() {
        val dir = tmp.newFolder("measure")
        val recorder = MeasureRecorder(dir, 1188, 540, plan)
        recorder.tap(1, listOf(0, 3), 50, atNanos = 100, dispatched = true)
        recorder.probeDone(1, listOf(ProbeResult(0, 50, true, 12.5), ProbeResult(3, 50, true, 13.0)))
        recorder.probeDone(2, listOf(ProbeResult(1, 30, true, null, abortedBy = ProbeSkipReason.COLUMNS_CHANGED)))
        finish(recorder)

        val lines = File(dir, "probes.csv").readLines()
        assertThat(lines).containsExactly(
            "kind,probe_id,lanes,hold_ms,t_ns,accepted,round_trip_ms,aborted",
            "sent,1,0 3,50,100,true,,",
            "lane,1,0,50,,true,12.500,",
            "lane,1,3,50,,true,13.000,",
            "lane,2,1,30,,true,,COLUMNS_CHANGED",
        ).inOrder()
        assertThat(lines.map { it.split(',').size }.toSet()).containsExactly(8)
    }

    @Test fun `the summary says whether every window that ran got the minimum of sparse frames, and how many windows ran`() {
        val dir = tmp.newFolder("measure")
        finish(MeasureRecorder(dir, 1188, 540, plan))
        val summary = summaryOf(dir)
        assertThat(summary.getProperty("columns.sparse.min_met")).isEqualTo("false")
        assertThat(summary.getProperty("columns.windows.run")).isEqualTo("0")
    }

    @Test fun `the summary says how probing ended and how many probes were sent`() {
        val ranOut = tmp.newFolder("ran-out")
        finish(MeasureRecorder(ranOut, 1188, 540, plan), ProbingEnd(ProbeSkipReason.NO_TIME_LEFT, sent = 5, planned = 9))
        assertThat(summaryOf(ranOut).getProperty("probes.end.reason")).isEqualTo("NO_TIME_LEFT")
        assertThat(summaryOf(ranOut).getProperty("probes.sent")).isEqualTo("5/9")

        val noLanes = tmp.newFolder("no-lanes")
        finish(MeasureRecorder(noLanes, 1188, 540, plan))
        assertThat(summaryOf(noLanes).getProperty("probes.end.reason")).isEmpty()
        assertThat(summaryOf(noLanes).getProperty("probes.sent")).isEmpty()
    }
}
