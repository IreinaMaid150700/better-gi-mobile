package io.github.ireinamaid150700.skiptale.music

import com.google.common.truth.Truth.assertThat
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.time.LocalDateTime
import java.util.Properties

class MeasureFilesTest {
    @get:Rule val tmp = TemporaryFolder()

    private fun at(hour: Int, minute: Int, second: Int) = LocalDateTime.of(2026, 12, 23, hour, minute, second)

    /**
     * `frames.csv` như bộ ghi viết: dòng tiêu đề, các dòng PROBING trong [probingMs] rồi các dòng RECORDING trong
     * [recordedMs], mỗi [stepMs] một dòng, mốc khung theo đồng hồ đơn điệu như log thật.
     */
    private fun framesCsv(probingMs: Long, recordedMs: Long, stepMs: Long = 100): String = buildString {
        appendLine("frame,t_ns,received_ns,processing_ns,phase,dot0_r,dot0_g,dot0_b")
        var frame = 0
        var t = 471_837_812_155_058L
        fun row(phase: String) {
            appendLine("$frame,$t,${t + 5_000_000},3000000,$phase,249,241,237")
            frame++
            t += stepMs * 1_000_000
        }
        repeat((probingMs / stepMs).toInt()) { row("PROBING") }
        repeat((recordedMs / stepMs).toInt() + 1) { row("RECORDING") }
    }

    /** Lần đo cả bài: thấy làn, ghi [recordedMs], có ảnh cột, khung đầy đủ, hồ sơ cột và các file chữ. */
    private fun dataRun(dir: File, imageBytes: Int = 10, recordedMs: Long = 60_000, summary: Boolean = true): File {
        dir.mkdirs()
        if (summary) File(dir, "summary.properties").writeText("frames=5044\nlanes.xs=262,395,528,660,793,926\nlanes.y=871\n")
        File(dir, "lanes.properties").writeText("xs=262,395,528,660,793,926\n")
        File(dir, "events.csv").writeText("1,start\n")
        File(dir, "probes.csv").writeText("kind,probe_id\n")
        File(dir, "readings.csv").writeText("1,90.0,28.1\n")
        File(dir, "profile.txt").writeText("profile\n")
        File(dir, "frames.csv").writeText(framesCsv(probingMs = 2_500, recordedMs = recordedMs))
        File(dir, "profile.bin.gz").writeBytes(ByteArray(imageBytes))
        File(dir, "columns").mkdirs()
        File(dir, "columns/c001550-471855950.png").writeBytes(ByteArray(imageBytes))
        File(dir, "full").mkdirs()
        File(dir, "full/lanes.png").writeBytes(ByteArray(imageBytes))
        return dir
    }

    /**
     * Lần đo ngắn có thấy làn (kịch bản của QA): chạm bắt đầu ở màn bài, làn được tìm trong 140 ms, dừng sau 1,5 s khi
     * còn đang chạm thử. Có `lanes.properties`, `lanes.xs`, ảnh lúc tìm làn, nhưng chưa ghi khung nào ở RECORDING.
     */
    private fun shortRunWithLanes(dir: File): File {
        dir.mkdirs()
        File(dir, "summary.properties").writeText("frames=90\nlanes.xs=262,395,528,660,793,926\nlanes.y=871\nstop.reason=USER\n")
        File(dir, "lanes.properties").writeText("xs=262,395,528,660,793,926\n")
        File(dir, "events.csv").writeText("1,start\n2,phase PROBING\n3,probes ended STOPPED_USER sent 1/9\n")
        File(dir, "frames.csv").writeText(framesCsv(probingMs = 1_400, recordedMs = 0).lines().filter { "RECORDING" !in it }.joinToString("\n"))
        File(dir, "probes.csv").writeText("kind,probe_id\n")
        File(dir, "full").mkdirs()
        File(dir, "full/lanes.png").writeBytes(ByteArray(10))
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

    private fun bytesOf(run: File, names: List<String>? = null): Long =
        if (names == null) run.walkTopDown().filter { it.isFile }.sumOf { it.length() } else names.sumOf { File(run, it).length() }

    private val small = listOf("summary.properties", "lanes.properties", "events.csv", "probes.csv", "readings.csv", "profile.txt")

    private val exportTmp by lazy { tmp.newFolder("export-tmp") }

    private fun entries(root: File, limitBytes: Long = MeasureFiles.EXPORT_LIMIT_BYTES) =
        MeasureFiles.exportEntries(root, exportTmp, limitBytes)

    private fun exported(root: File, limitBytes: Long = MeasureFiles.EXPORT_LIMIT_BYTES) = entries(root, limitBytes).map { it.second }

    private fun index(root: File, limitBytes: Long = MeasureFiles.EXPORT_LIMIT_BYTES): Properties {
        val file = entries(root, limitBytes).single { it.second == "music-measure/index.properties" }.first
        return Properties().apply { file.inputStream().use { load(it) } }
    }

    @Test fun `starting a new run keeps the previous run and Export log carries it`() {
        val root = tmp.newFolder("music-measure")
        val previous = dataRun(File(root, "20261223-181000"))

        val next = MeasureFiles.newRunDir(root, at(18, 16, 18))
        emptyRun(next)

        assertThat(next.name).isEqualTo("20261223-181618")
        assertThat(previous.isDirectory).isTrue()
        assertThat(exported(root)).containsAtLeastElementsIn(filesOf(previous, root) + filesOf(next, root))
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

    @Test fun `a short run that found the lanes cannot push a full run out, however many runs follow`() {
        val root = tmp.newFolder("music-measure")
        val song = dataRun(File(root, "20261223-181000"), imageBytes = 5_000)
        shortRunWithLanes(MeasureFiles.newRunDir(root, at(18, 16, 18)))
        emptyRun(MeasureFiles.newRunDir(root, at(18, 16, 21)))
        emptyRun(MeasureFiles.newRunDir(root, at(18, 16, 24)))

        assertThat(song.isDirectory).isTrue()
        assertThat(exported(root, limitBytes = 4_000)).containsAtLeastElementsIn(filesOf(song, root))
    }

    @Test fun `a run cut off before its summary was written, mid row, still counts by the frames it recorded`() {
        val root = tmp.newFolder("music-measure")
        val song = dataRun(File(root, "20261223-181000"), summary = false)
        File(song, "frames.csv").appendText("626,4718384") // dòng cuối ghi dở khi app bị tắt
        shortRunWithLanes(MeasureFiles.newRunDir(root, at(18, 16, 18)))
        emptyRun(MeasureFiles.newRunDir(root, at(18, 16, 21)))

        assertThat(song.isDirectory).isTrue()
    }

    @Test fun `Export log has an index giving the role and recorded time of every run`() {
        val root = tmp.newFolder("music-measure")
        val song = dataRun(File(root, "20261223-181000"), imageBytes = 5_000)
        val shortTap = shortRunWithLanes(MeasureFiles.newRunDir(root, at(18, 16, 18)))
        val emptyTap = emptyRun(MeasureFiles.newRunDir(root, at(18, 16, 21)))

        val roomy = index(root)
        assertThat(roomy.getProperty("${song.name}.role")).isEqualTo("main")
        assertThat(roomy.getProperty("${song.name}.recorded_ms")).isEqualTo("60000")
        assertThat(roomy.getProperty("${shortTap.name}.role")).isEqualTo("previous")
        assertThat(roomy.getProperty("${shortTap.name}.recorded_ms")).isEqualTo("0")
        assertThat(roomy.getProperty("${emptyTap.name}.role")).isEqualTo("previous")

        val tight = index(root, limitBytes = 4_000)
        assertThat(tight.getProperty("${song.name}.role")).isEqualTo("main")
        assertThat(tight.getProperty("${shortTap.name}.role")).isEqualTo("text-only")
        assertThat(tight.getProperty("${emptyTap.name}.role")).isEqualTo("text-only")
    }

    @Test fun `with no run long enough to count, the newest run is the main one`() {
        val root = tmp.newFolder("music-measure")
        val shortTap = shortRunWithLanes(File(root, "20261223-181618"))
        val emptyTap = emptyRun(File(root, "20261223-181621"))

        val index = index(root)
        assertThat(index.getProperty("${emptyTap.name}.role")).isEqualTo("main")
        assertThat(index.getProperty("${shortTap.name}.role")).isEqualTo("previous")
    }

    @Test fun `a new run keeps only the newest run and the longest run with data, the newer one when two are as long`() {
        val root = tmp.newFolder("music-measure")
        val oldSong = dataRun(File(root, "20261223-170000"))
        val song = dataRun(File(root, "20261223-181000"))
        val shortTap = shortRunWithLanes(File(root, "20261223-181618"))
        val secondTap = emptyRun(File(root, "20261223-181621"))

        val next = MeasureFiles.newRunDir(root, at(18, 30, 0))

        assertThat(root.list()!!.toList()).containsExactly(song.name, secondTap.name)
        assertThat(oldSong.exists()).isFalse()
        assertThat(shortTap.exists()).isFalse()
        assertThat(next.exists()).isFalse()
    }

    @Test fun `a short run with data after a full song does not push the song out, and the song stays the main run`() {
        // Chuỗi QA: A ghi 60 s, rồi B ghi 12 s (lỡ bắt đầu, chơi hơn 10 s), rồi C không thấy làn.
        val root = tmp.newFolder("music-measure")
        val a = dataRun(MeasureFiles.newRunDir(root, at(18, 10, 0)), recordedMs = 60_000)
        val b = dataRun(MeasureFiles.newRunDir(root, at(18, 12, 0)), recordedMs = 12_000)
        val c = emptyRun(MeasureFiles.newRunDir(root, at(18, 13, 0)))

        assertThat(a.isDirectory).isTrue()
        val index = index(root)
        assertThat(index.getProperty("${a.name}.role")).isEqualTo("main")
        assertThat(index.getProperty("${a.name}.recorded_ms")).isEqualTo("60000")
        assertThat(index.getProperty("${b.name}.role")).isEqualTo("previous")
        assertThat(index.getProperty("${c.name}.role")).isEqualTo("previous")
    }

    @Test fun `the next run after that keeps the newest run, the newest run with data and the song`() {
        val root = tmp.newFolder("music-measure")
        val a = dataRun(MeasureFiles.newRunDir(root, at(18, 10, 0)), recordedMs = 60_000)
        val b = dataRun(MeasureFiles.newRunDir(root, at(18, 12, 0)), recordedMs = 12_000)
        val c = emptyRun(MeasureFiles.newRunDir(root, at(18, 13, 0)))

        MeasureFiles.newRunDir(root, at(18, 14, 0))

        assertThat(root.list()!!.toList()).containsExactly(a.name, b.name, c.name)
    }

    @Test fun `the run after that drops the short run with data once a newer run has data`() {
        val root = tmp.newFolder("music-measure")
        val a = dataRun(MeasureFiles.newRunDir(root, at(18, 10, 0)), recordedMs = 60_000)
        val b = dataRun(MeasureFiles.newRunDir(root, at(18, 12, 0)), recordedMs = 12_000)
        val c = dataRun(MeasureFiles.newRunDir(root, at(18, 13, 0)), recordedMs = 15_000)
        val d = emptyRun(MeasureFiles.newRunDir(root, at(18, 14, 0)))

        MeasureFiles.newRunDir(root, at(18, 15, 0))

        assertThat(root.list()!!.toList()).containsExactly(a.name, c.name, d.name)
        assertThat(b.exists()).isFalse()
    }

    @Test fun `a run shorter than the data threshold is not the newest run with data`() {
        val root = tmp.newFolder("music-measure")
        val song = dataRun(File(root, "20261223-170000"), recordedMs = 40_000)
        val dataTap = dataRun(File(root, "20261223-171000"), recordedMs = 20_000)
        val shortTap = shortRunWithLanes(File(root, "20261223-172000"))
        val emptyTap = emptyRun(File(root, "20261223-173000"))

        MeasureFiles.newRunDir(root, at(18, 20, 0))

        assertThat(root.list()!!.toList()).containsExactly(song.name, dataTap.name, emptyTap.name)
        assertThat(shortTap.exists()).isFalse()
    }

    @Test fun `two runs with data of the same length keep only the newer one when it is also the newest`() {
        val root = tmp.newFolder("music-measure")
        val older = dataRun(File(root, "20261223-170000"), recordedMs = 30_000)
        val newer = dataRun(File(root, "20261223-180000"), recordedMs = 30_000)
        val tap = emptyRun(File(root, "20261223-181000"))

        MeasureFiles.newRunDir(root, at(18, 20, 0))

        assertThat(root.list()!!.toList()).containsExactly(newer.name, tap.name)
        assertThat(older.exists()).isFalse()
    }

    @Test fun `the index says whether each run sent its frames csv`() {
        val root = tmp.newFolder("music-measure")
        val older = dataRun(File(root, "20261223-181000"), imageBytes = 1_000)
        val tap = emptyRun(File(root, "20261223-181500"))
        File(tap, "frames.csv").delete()
        val newest = dataRun(MeasureFiles.newRunDir(root, at(18, 20, 9)), imageBytes = 1_000)
        val textOnly = bytesOf(newest) + bytesOf(older, small) + bytesOf(tap)

        val withFrames = index(root, limitBytes = textOnly + File(older, "frames.csv").length())
        assertThat(withFrames.getProperty("${newest.name}.frames_csv")).isEqualTo("sent")
        assertThat(withFrames.getProperty("${older.name}.role")).isEqualTo("text-only")
        assertThat(withFrames.getProperty("${older.name}.frames_csv")).isEqualTo("sent")
        assertThat(withFrames.getProperty("${tap.name}.frames_csv")).isEqualTo("absent")

        val withoutFrames = index(root, limitBytes = textOnly + File(older, "frames.csv").length() - 1)
        assertThat(withoutFrames.getProperty("${older.name}.role")).isEqualTo("text-only")
        assertThat(withoutFrames.getProperty("${older.name}.frames_csv")).isEqualTo("left_out")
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
        val older = dataRun(File(root, "20261223-181000"), imageBytes = 1_000)
        val newest = dataRun(MeasureFiles.newRunDir(root, at(18, 20, 9)), imageBytes = 1_000)
        val olderText = small + "frames.csv"

        val entries = exported(root, limitBytes = bytesOf(newest) + bytesOf(older, olderText))

        assertThat(entries).containsAtLeastElementsIn(filesOf(newest, root) + olderText.map { "music-measure/${older.name}/$it" })
        assertThat(entries.filter { it.startsWith("music-measure/${older.name}/") }).hasSize(olderText.size)
    }

    @Test fun `the older run drops its frames csv when it would push Export log over the limit`() {
        val root = tmp.newFolder("music-measure")
        val older = dataRun(File(root, "20261223-181000"), imageBytes = 1_000)
        val newest = dataRun(MeasureFiles.newRunDir(root, at(18, 20, 9)), imageBytes = 1_000)

        val limit = bytesOf(newest) + bytesOf(older, small + "frames.csv") - 1
        val entries = exported(root, limitBytes = limit)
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
