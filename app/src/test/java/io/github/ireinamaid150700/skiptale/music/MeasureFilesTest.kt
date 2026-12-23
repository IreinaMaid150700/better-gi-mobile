package io.github.ireinamaid150700.skiptale.music

import com.google.common.truth.Truth.assertThat
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.time.LocalDateTime

class MeasureFilesTest {
    @get:Rule val tmp = TemporaryFolder()

    private fun at(hour: Int, minute: Int, second: Int) = LocalDateTime.of(2026, 12, 23, hour, minute, second)

    /** Lần đo đã thấy làn: có ảnh cột, khung đầy đủ, hồ sơ cột và các file chữ. */
    private fun dataRun(dir: File, imageBytes: Int = 10, framesBytes: Int = 10): File {
        dir.mkdirs()
        File(dir, "summary.properties").writeText("frames=5044\nlanes.xs=262,395,528,660,793,926\nlanes.y=871\n")
        File(dir, "lanes.properties").writeText("xs=262,395,528,660,793,926\n")
        File(dir, "events.csv").writeText("1,start\n")
        File(dir, "probes.csv").writeText("kind,probe_id\n")
        File(dir, "readings.csv").writeText("1,90.0,28.1\n")
        File(dir, "profile.txt").writeText("profile\n")
        File(dir, "frames.csv").writeBytes(ByteArray(framesBytes))
        File(dir, "profile.bin.gz").writeBytes(ByteArray(imageBytes))
        File(dir, "columns").mkdirs()
        File(dir, "columns/c001550-471855950.png").writeBytes(ByteArray(imageBytes))
        File(dir, "full").mkdirs()
        File(dir, "full/lanes.png").writeBytes(ByteArray(imageBytes))
        return dir
    }

    /** Lần đo không thấy làn, file như log thật của chủ lúc 18:16 ngày 2026-12-23 (frames=7, lanes.xs rỗng). */
    private fun emptyRun(dir: File): File {
        dir.mkdirs()
        File(dir, "summary.properties").writeText(EMPTY_SUMMARY)
        File(dir, "events.csv").writeText("1,start\n2,stop USER\n")
        File(dir, "frames.csv").writeText("frame,t_ns\n")
        File(dir, "probes.csv").writeText("kind,probe_id,lanes,hold_ms,t_ns,accepted,round_trip_ms,aborted\n")
        File(dir, "readings.csv").writeText("1,90.0,28.1\n")
        File(dir, "profile.bin.gz").writeBytes(ByteArray(20))
        return dir
    }

    private fun filesOf(run: File, root: File): List<String> = run.walkTopDown().filter { it.isFile }
        .map { "music-measure/${it.relativeTo(root).invariantSeparatorsPath}" }.toList()

    private fun exported(root: File, limitBytes: Long = MeasureFiles.EXPORT_LIMIT_BYTES) =
        MeasureFiles.exportEntries(root, limitBytes).map { it.second }

    @Test fun `starting a new run keeps the previous run and Export log carries it`() {
        val root = tmp.newFolder("music-measure")
        val previous = dataRun(File(root, "20261223-181000"))

        val next = MeasureFiles.newRunDir(root, at(18, 16, 18))
        emptyRun(next)

        assertThat(next.name).isEqualTo("20261223-181618")
        assertThat(previous.isDirectory).isTrue()
        assertThat(exported(root)).containsExactlyElementsIn(filesOf(previous, root) + filesOf(next, root))
    }

    @Test fun `a run without data does not push the previous run out of Export log`() {
        val root = tmp.newFolder("music-measure")
        val song = dataRun(File(root, "20261223-181000"), imageBytes = 5_000)
        val extraTaps = listOf(at(18, 16, 18), at(18, 16, 21)).map { emptyRun(MeasureFiles.newRunDir(root, it)) }

        assertThat(song.isDirectory).isTrue()
        val entries = exported(root, limitBytes = 4_000)
        assertThat(entries).containsAtLeastElementsIn(filesOf(song, root))
        val lastTap = extraTaps.last().name
        assertThat(entries).containsAtLeast("music-measure/$lastTap/summary.properties", "music-measure/$lastTap/events.csv")
    }

    @Test fun `a new run keeps only the newest run and the newest run with data`() {
        val root = tmp.newFolder("music-measure")
        val oldSong = dataRun(File(root, "20261223-170000"))
        val song = dataRun(File(root, "20261223-181000"))
        val firstTap = emptyRun(File(root, "20261223-181618"))
        val secondTap = emptyRun(File(root, "20261223-181621"))

        val next = MeasureFiles.newRunDir(root, at(18, 30, 0))

        assertThat(root.list()!!.toList()).containsExactly(song.name, secondTap.name)
        assertThat(oldSong.exists()).isFalse()
        assertThat(firstTap.exists()).isFalse()
        assertThat(next.exists()).isFalse()
    }

    @Test fun `a run started in the same second as the previous one gets its own directory`() {
        val root = tmp.newFolder("music-measure")
        val previous = dataRun(MeasureFiles.newRunDir(root, at(18, 16, 18)))

        val next = MeasureFiles.newRunDir(root, at(18, 16, 18))

        assertThat(next.name).isEqualTo("20261223-181618-2")
        assertThat(File(previous, "frames.csv").isFile).isTrue()
    }

    @Test fun `when the newest run has data the older run sends its csv and summary but no images`() {
        val root = tmp.newFolder("music-measure")
        val older = dataRun(File(root, "20261223-181000"), imageBytes = 1_000, framesBytes = 100)
        val newest = dataRun(MeasureFiles.newRunDir(root, at(18, 20, 9)), imageBytes = 1_000)

        val small = listOf("summary.properties", "lanes.properties", "events.csv", "probes.csv", "readings.csv", "profile.txt")
        val olderText = (small + "frames.csv").map { "music-measure/${older.name}/$it" }
        assertThat(exported(root, limitBytes = 4_000)).containsExactlyElementsIn(filesOf(newest, root) + olderText)
    }

    @Test fun `the older run drops its frames csv when it would push Export log over the limit`() {
        val root = tmp.newFolder("music-measure")
        val older = dataRun(File(root, "20261223-181000"), imageBytes = 1_000, framesBytes = 2_000)
        dataRun(MeasureFiles.newRunDir(root, at(18, 20, 9)), imageBytes = 1_000)

        val entries = exported(root, limitBytes = 4_000)
        assertThat(entries).contains("music-measure/${older.name}/summary.properties")
        assertThat(entries).doesNotContain("music-measure/${older.name}/frames.csv")
    }

    private companion object {
        val EMPTY_SUMMARY = """
            #Wed Dec 23 18:16:19 GMT+07:00 2026
            duration.ms=786.141
            budget.columns_limit_bytes=78643200
            processing.p95.ms=141.942
            full.saved=0
            lanes.spacing=
            probes.lit=0
            probes.hold30.lit=0/0
            columns.dropped=0
            temperature.c.start_end=28.1,28.1
            full.over_budget=0
            images.bytes=0
            probes.hold50.lit=0/0
            write.errors=0
            frame.size=2376x1080
            app.versionName=0.1.0-spike
            probes.accepted=0
            probes.hold20.lit=0/0
            columns.over_budget.by_window=0,0
            budget.total_limit_bytes=146800640
            profile.frames.for.speed=0
            interval.p99.ms=143.704
            stop.miss=
            columns.burst.by_window=0,0
            budget.full_limit_bytes=26214400
            columns.sparse.by_window=0,0
            frames=7
            probes.skipped=false
            columns.saved=0
            stop.reason=USER
            fps=7.632
            columns.sparse.min_met=false
            fall.speed.px_per_ms=
            probes.total=0
            refresh.hz.start_middle_end=90.0,90.0,90.0
            started.millis=1798024578745
            interval.p50.ms=132.342
            columns.over_budget=0
            frames.rows_over_budget=0
            dir.bytes=754
            probes.skipped.reason=
            lanes.xs=
            lanes.y=
            columns.bytes.by_window=0,0
        """.trimIndent() + "\n"
    }
}
