package io.github.ireinamaid150700.skiptale.diag

import com.google.common.truth.Truth.assertThat
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.util.Properties

class ExportPlannerTest {
    @get:Rule val tmp = TemporaryFolder()

    private val exportTmp by lazy { tmp.newFolder("export-tmp") }
    private val measureRoot by lazy { tmp.newFolder("music-measure") }
    private val playRoot by lazy { tmp.newFolder("music-play") }
    private val other by lazy { tmp.newFolder("other") }

    private fun file(name: String, bytes: Int): Pair<File, String> {
        val f = File(other, name.replace('/', '_'))
        f.writeBytes(ByteArray(bytes))
        return f to name
    }

    /** `frames.csv` có dòng RECORDING trong [recordedMs], như bộ ghi viết. */
    private fun framesCsv(recordedMs: Long): String = buildString {
        appendLine("frame,t_ns,received_ns,processing_ns,phase")
        var t = 471_837_812_155_058L
        for (i in 0..(recordedMs / 100).toInt()) {
            appendLine("$i,$t,${t + 5_000_000},3000000,RECORDING")
            t += 100_000_000
        }
    }

    private fun run(name: String, recordedMs: Long, imageBytes: Int): File {
        val dir = File(measureRoot, name).apply { mkdirs() }
        File(dir, "summary.properties").writeText("frames=100\n")
        File(dir, "events.csv").writeText("1,start\n")
        File(dir, "frames.csv").writeText(framesCsv(recordedMs))
        File(dir, "columns").mkdirs()
        File(dir, "columns/c000001.png").writeBytes(ByteArray(imageBytes))
        return dir
    }

    private fun bytes(dir: File) = dir.walkTopDown().filter { it.isFile }.sumOf { it.length() }

    private fun pathsOf(dir: File) = dir.walkTopDown().filter { it.isFile }
        .map { "music-measure/${it.relativeTo(measureRoot).invariantSeparatorsPath}" }.toList()

    private fun report(plan: ExportPlanner.Plan): Properties {
        val f = plan.entries.single { it.second == ExportPlanner.REPORT_NAME }.first
        return Properties().apply { f.inputStream().use { load(it) } }
    }

    @Test fun `when everything fits nothing is dropped and the report says so`() {
        val song = run("20261223-181000", recordedMs = 60_000, imageBytes = 1_000)
        val device = file("device.properties", 100)
        val log = file("logs/skiptale.log", 500)

        val plan = ExportPlanner.plan(listOf(device), listOf(log), measureRoot, playRoot, exportTmp, limitBytes = 1_000_000)

        assertThat(plan.entries.map { it.second }).containsAtLeastElementsIn(listOf("device.properties", "logs/skiptale.log") + pathsOf(song))
        assertThat(plan.dropped).isEmpty()
        assertThat(report(plan).getProperty("dropped.count")).isEqualTo("0")
    }

    @Test fun `over the limit the main run goes in whole and lower priority files are dropped and listed`() {
        val song = run("20261223-181000", recordedMs = 60_000, imageBytes = 5_000)
        val older = run("20261223-180000", recordedMs = 12_000, imageBytes = 5_000)
        val device = file("device.properties", 100)
        val log = file("logs/skiptale.log", 300)
        val touch = file("touch-test/touch-test.csv", 300)
        val frame = file("frames/frame-0.png", 2_000)
        val sample = file("samples/sample.png", 2_000)
        val olderSmall = File(older, "summary.properties").length() + File(older, "events.csv").length()
        val limit = 100L + bytes(song) + olderSmall + 300 + 300 + 1_000

        val plan = ExportPlanner.plan(listOf(device), listOf(log, touch, frame, sample), measureRoot, playRoot, exportTmp, limit)

        val names = plan.entries.map { it.second }
        assertThat(names).containsAtLeastElementsIn(pathsOf(song) + listOf("device.properties", "logs/skiptale.log", "touch-test/touch-test.csv"))
        assertThat(names).containsNoneOf("frames/frame-0.png", "samples/sample.png", "music-measure/${older.name}/columns/c000001.png")
        assertThat(plan.dropped.map { it.first }).containsExactly("frames/frame-0.png", "samples/sample.png").inOrder()
        val files = plan.entries.filter { it.second != ExportPlanner.REPORT_NAME && !it.second.endsWith("index.properties") }
        assertThat(files.sumOf { it.first.length() }).isAtMost(limit)

        val report = report(plan)
        assertThat(report.getProperty("limit.bytes")).isEqualTo(limit.toString())
        assertThat(report.getProperty("dropped.count")).isEqualTo("2")
        assertThat(report.getProperty("dropped.1")).isEqualTo("frames/frame-0.png 2000")
        assertThat(report.getProperty("dropped.2")).isEqualTo("samples/sample.png 2000")
    }

    @Test fun `a smaller file further down still goes in when a bigger one before it did not fit`() {
        run("20261223-181000", recordedMs = 60_000, imageBytes = 1_000)
        val frame = file("frames/frame-0.png", 2_000)
        val meta = file("samples/sample.meta.properties", 50)
        val song = File(measureRoot, "20261223-181000")

        val plan = ExportPlanner.plan(emptyList(), listOf(frame, meta), measureRoot, playRoot, exportTmp, limitBytes = bytes(song) + 100)

        assertThat(plan.entries.map { it.second }).contains("samples/sample.meta.properties")
        assertThat(plan.dropped.map { it.first }).containsExactly("frames/frame-0.png")
    }

    @Test fun `a main run bigger than the limit goes in as small text files only and the optional files that still fit go in`() {
        val song = run("20261223-181000", recordedMs = 60_000, imageBytes = 10_000)
        val device = file("device.properties", 100)
        val log = file("logs/skiptale.log", 300)

        val plan = ExportPlanner.plan(listOf(device), listOf(log), measureRoot, playRoot, exportTmp, limitBytes = 5_000)

        val names = plan.entries.map { it.second }
        assertThat(names).contains("device.properties")
        assertThat(names).contains("music-measure/${song.name}/summary.properties")
        assertThat(names).doesNotContain("music-measure/${song.name}/columns/c000001.png")
        assertThat(names).contains("logs/skiptale.log")
        assertThat(plan.dropped).isEmpty()
    }

    private fun playRun(name: String, bytes: Int): File {
        val dir = File(playRoot, name).apply { mkdirs() }
        File(dir, "summary.properties").writeText("x=1\n")
        File(dir, "frames").mkdirs()
        File(dir, "frames/big.bin").writeBytes(ByteArray(bytes))
        return dir
    }

    @Test fun `play runs always go in whole and push a big main run down to small text files`() {
        val runs = (0 until 10).map { playRun("20261224-1530%02d-off+0".format(it), 10_000) }
        val song = run("20261223-181000", recordedMs = 60_000, imageBytes = 30_000)
        val playBytes = runs.sumOf { bytes(it) }
        // Chỗ đủ cho lần chơi và phần chữ của lần đo, không đủ cho lần đo chính đủ file.
        val limit = playBytes + 5_000 + 100 + 1_000
        assertThat(playBytes + bytes(song)).isGreaterThan(limit)

        val plan = ExportPlanner.plan(listOf(file("device.properties", 100)), emptyList(), measureRoot, playRoot, exportTmp, limit)

        val names = plan.entries.map { it.second }
        for (run in runs) {
            for (f in run.walkTopDown().filter { it.isFile }) {
                assertThat(names).contains("music-play/${f.relativeTo(playRoot).invariantSeparatorsPath}")
            }
        }
        assertThat(names).contains("music-play/index.properties")
        assertThat(names).contains("music-measure/${song.name}/summary.properties")
        assertThat(names).doesNotContain("music-measure/${song.name}/columns/c000001.png")
        assertThat(names).doesNotContain("music-measure/${song.name}/frames.csv")
        assertThat(plan.entries.filter { it.second != ExportPlanner.REPORT_NAME }.sumOf { it.first.length() }).isAtMost(limit)
        val measureIndex = plan.entries.single { it.second == "music-measure/index.properties" }.first
        val props = Properties().apply { measureIndex.inputStream().use { load(it) } }
        assertThat(props.getProperty("${song.name}.role")).isEqualTo("main")
        assertThat(props.getProperty("${song.name}.frames_csv")).isEqualTo("left_out")
        assertThat(report(plan).getProperty("play.runs")).isEqualTo("10")
        assertThat(report(plan).getProperty("play.bytes")).isEqualTo(playBytes.toString())
    }

    @Test fun `a main run cut down to text files still sends its raw column profile`() {
        playRun("20261224-153000-off+0", 10_000)
        val song = run("20261223-181000", recordedMs = 60_000, imageBytes = 30_000)
        File(song, "profile.bin.gz").writeBytes(ByteArray(3_000))
        val limit = 10_000L + 5_000 + 3_000 + 1_000

        val plan = ExportPlanner.plan(emptyList(), emptyList(), measureRoot, playRoot, exportTmp, limit)

        val names = plan.entries.map { it.second }
        assertThat(names).contains("music-measure/${song.name}/profile.bin.gz")
        assertThat(names).contains("music-measure/${song.name}/summary.properties")
        assertThat(names).doesNotContain("music-measure/${song.name}/columns/c000001.png")
    }

    @Test fun `with room for both the main run still goes in whole next to the play runs`() {
        val play = playRun("20261224-153000-off+0", 1_000)
        val song = run("20261223-181000", recordedMs = 60_000, imageBytes = 5_000)

        val plan = ExportPlanner.plan(emptyList(), emptyList(), measureRoot, playRoot, exportTmp, limitBytes = 1_000_000)

        assertThat(plan.entries.map { it.second }).containsAtLeastElementsIn(pathsOf(song) + "music-play/${play.name}/frames/big.bin")
    }

    @Test fun `files bytes in the report equals the size of every entry including the report itself`() {
        run("20261223-181000", recordedMs = 60_000, imageBytes = 1_234)
        val device = file("device.properties", 100)
        val log = file("logs/skiptale.log", 500)
        val frame = file("frames/frame-0.png", 4_000)

        // Một lần trần vừa đủ, một lần ép bỏ file, để cả số chữ số của files.bytes và danh sách bỏ đều đổi.
        for (limit in listOf(1_000_000L, 3_000L)) {
            val plan = ExportPlanner.plan(listOf(device), listOf(log, frame), measureRoot, playRoot, exportTmp, limit)
            val total = plan.entries.sumOf { it.first.length() }
            assertThat(report(plan).getProperty("files.bytes")).isEqualTo(total.toString())
        }
    }

    @Test fun `report size settles when files bytes gains a digit by counting the report`() {
        // Chọn cỡ file để tổng các file khác ngay dưới 10000: cộng báo cáo (hơn 100 byte) thì số có 5 chữ số.
        val log = file("logs/skiptale.log", 9_950)

        val plan = ExportPlanner.plan(listOf(log), emptyList(), measureRoot, playRoot, exportTmp, limitBytes = 1_000_000)

        val total = plan.entries.sumOf { it.first.length() }
        assertThat(total).isGreaterThan(10_000L)
        assertThat(report(plan).getProperty("files.bytes")).isEqualTo(total.toString())
    }

    @Test fun `an optional file that no longer exists is neither packed nor listed as dropped`() {
        run("20261223-181000", recordedMs = 60_000, imageBytes = 1_000)
        val gone = File(other, "gone.log") to "logs/gone.log"
        val log = file("logs/skiptale.log", 100)

        val plan = ExportPlanner.plan(emptyList(), listOf(gone, log), measureRoot, playRoot, exportTmp, limitBytes = 1_000_000)

        assertThat(plan.entries.map { it.second }).doesNotContain("logs/gone.log")
        assertThat(plan.dropped).isEmpty()
        // Cũng không liệt kê khi trần chật đến mức mọi file tùy chọn bị bỏ.
        val tight = ExportPlanner.plan(emptyList(), listOf(gone, log), measureRoot, playRoot, exportTmp, limitBytes = 0)
        assertThat(tight.dropped.map { it.first }).containsExactly("logs/skiptale.log")
    }
}
