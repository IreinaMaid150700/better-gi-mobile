package io.github.ireinamaid150700.skiptale.music

import android.content.Context
import java.io.File
import java.io.RandomAccessFile
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * Thư mục log của công cụ Đo 千音雅集: `files/music-measure/<yyyyMMdd-HHmmss>/`, mỗi lần đo một thư mục.
 *
 * Một lần đo **có dữ liệu** khi đã ghi ít nhất [MIN_RECORDED_MS] ở giai đoạn RECORDING ([recordedMs], đọc từ
 * `frames.csv`). Lần chạm thừa vào nút nổi tạo lần đo không có dữ liệu: không thấy làn, hoặc thấy làn rồi dừng khi còn
 * chạm thử. Lần đo có dữ liệu ghi dài nhất (bằng nhau thì lần mới hơn) luôn được giữ trên máy ([newRunDir]) và được
 * gửi đầy đủ trong Xuất log ([exportPlan]) khi còn chỗ sau log của các lần tự chơi, nên một lần lỡ bắt đầu rồi chơi hơn 10 s không đẩy mất cả bài trước. Máy còn giữ
 * thêm lần gần nhất và lần có dữ liệu mới nhất.
 */
object MeasureFiles {

    /**
     * Trần dung lượng của phần `music-measure/` trong gói Xuất log, cũng là trần thư mục của một lần đo
     * ([MeasureRecorder]). Trần tổng của cả gói do `ExportPlanner` giữ.
     */
    const val EXPORT_LIMIT_BYTES = 140L * 1024 * 1024

    /**
     * Thời lượng ghi ở giai đoạn RECORDING (ms) để lần đo tính là có dữ liệu. Lần đo ngắn có thấy làn (dừng trong lúc
     * chạm thử, hay vài giây sau khi bắt đầu ghi) không đủ, nên không đẩy được lần đo cả bài ra khỏi máy.
     */
    const val MIN_RECORDED_MS = 10_000L

    /** Vai trò của một lần đo trong gói Xuất log, ghi trong `music-measure/index.properties`. */
    enum class ExportRole(val key: String) {
        /** Lần có dữ liệu ghi dài nhất (không có thì lần gần nhất), gửi đủ file khi còn chỗ (xem [exportPlan]). */
        MAIN("main"),

        /** Lần khác, gửi đủ file vì còn vừa trần. */
        PREVIOUS("previous"),

        /** Lần khác, chỉ gửi file chữ nhỏ, cộng `frames.csv` nếu còn vừa. */
        TEXT_ONLY("text-only"),
    }

    /** Một lần đo trong gói Xuất log: [files] là các file được gửi, [recordedMs] như [recordedMs]. */
    data class RunExport(val run: File, val role: ExportRole, val recordedMs: Long, val files: List<File>)

    private val STAMP: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss", Locale.ROOT)

    /** File chữ nhỏ (vài KB) của một lần đo; luôn được gửi, kể cả khi lần đo đó chỉ được gửi một phần. */
    private val SMALL_FILES =
        listOf("summary.properties", "lanes.properties", "events.csv", "probes.csv", "readings.csv", "profile.txt")
    private const val FRAMES_CSV = "frames.csv"

    /** Hồ sơ cột thô của từng khung (khoảng 3 MB): bản ghi điểm ảnh duy nhất còn lại khi lần chính không vừa trần. */
    private const val PROFILE_BIN = "profile.bin.gz"
    private const val INDEX_NAME = "index.properties"
    private const val TAIL_BYTES = 8 * 1024
    private const val NS_PER_MS = 1_000_000L

    fun root(context: Context): File = File(context.filesDir, "music-measure")

    /**
     * Thư mục cho lần đo mới (chưa tạo) trong [root]. Trước đó xóa các lần đo cũ, chỉ giữ lần gần nhất, lần có dữ liệu
     * mới nhất và lần có dữ liệu ghi dài nhất (ba lần này có thể trùng nhau), nên trên máy có nhiều nhất bốn thư mục kể cả
     * lần mới. Hai lần đo bắt đầu trong cùng
     * một giây thì lần sau thêm hậu tố `-2`, `-3`, ... để không ghi đè lần trước.
     */
    fun newRunDir(root: File, now: LocalDateTime = LocalDateTime.now()): File {
        val runs = runs(root).map { it to recordedMs(it) }
        val keep = setOfNotNull(
            runs.firstOrNull()?.first,
            runs.firstOrNull { it.second >= MIN_RECORDED_MS }?.first,
            longestWithData(runs)?.first,
        )
        runs.map { it.first }.filterNot { it in keep }.forEach { it.deleteRecursively() }
        val stamp = STAMP.format(now)
        var dir = File(root, stamp)
        var suffix = 2
        while (dir.exists()) dir = File(root, "$stamp-${suffix++}")
        return dir
    }

    /**
     * File của các lần đo theo [exportPlan], kèm đường dẫn trong file zip (`music-measure/<lần đo>/...`), để Xuất log gói
     * vào. Thêm `music-measure/index.properties` (ghi vào [tmpDir]) nói vai trò, thời lượng ghi của từng lần và `frames.csv`
     * của lần đó có được gửi không. Chưa đo lần nào thì trả danh sách rỗng.
     */
    fun exportEntries(
        root: File,
        tmpDir: File,
        limitBytes: Long = EXPORT_LIMIT_BYTES,
        mainBudgetBytes: Long = Long.MAX_VALUE,
    ): List<Pair<File, String>> {
        val plan = exportPlan(root, limitBytes, mainBudgetBytes)
        if (plan.isEmpty()) return emptyList()
        val index = File(tmpDir, "music-measure-$INDEX_NAME")
        index.bufferedWriter().use { out ->
            out.appendLine("# Runs in this export, main run first.")
            out.appendLine("# role: main = longest run with data (newest run if none has data), all files unless it did not fit,")
            out.appendLine("#       then small text files, profile.bin.gz and frames.csv if it fitted;")
            out.appendLine("#       previous = another run, all files;")
            out.appendLine("#       text-only = another run, small text files and frames.csv if it fitted.")
            out.appendLine("# recorded_ms: time recorded in the RECORDING phase; a run has data from $MIN_RECORDED_MS ms.")
            out.appendLine("# frames_csv: sent; left_out = the run has one but it did not fit; absent = the run has none.")
            for (export in plan) {
                out.appendLine("${export.run.name}.role=${export.role.key}")
                out.appendLine("${export.run.name}.recorded_ms=${export.recordedMs}")
                out.appendLine("${export.run.name}.frames_csv=${framesCsvState(export)}")
            }
        }
        val entries = plan.flatMap { export ->
            export.files.map { it to "music-measure/${it.relativeTo(root).invariantSeparatorsPath}" }
        }
        return entries + (index to "music-measure/$INDEX_NAME")
    }

    /**
     * Chọn file của các lần đo còn trên máy cho Xuất log. Lần chính là lần có dữ liệu ghi dài nhất (bằng nhau thì lần mới
     * hơn; không lần nào có dữ liệu thì là lần gần nhất), được gửi đầy đủ kể cả khi vượt [limitBytes] (trừ khi vượt [mainBudgetBytes], xem dưới). Mỗi lần khác, từ mới tới cũ, được gửi đầy đủ nếu tổng vẫn trong [limitBytes]; không thì
     * chỉ gửi [SMALL_FILES], cộng `frames.csv` nếu còn vừa.
     *
     * Khi [mainBudgetBytes] nhỏ hơn cỡ đủ của lần chính (phần log khác đã chiếm chỗ), lần chính gửi [SMALL_FILES] và
     * `profile.bin.gz` (Tech lead, #16), cộng `frames.csv` nếu còn vừa [limitBytes]; `columns/` và `full/` bị bỏ. Vai trò của
     * nó vẫn là [ExportRole.MAIN]. Mặc định không giới hạn.
     */
    fun exportPlan(root: File, limitBytes: Long = EXPORT_LIMIT_BYTES, mainBudgetBytes: Long = Long.MAX_VALUE): List<RunExport> {
        val runs = runs(root).map { it to recordedMs(it) }
        val (mainRun, mainRecorded) = longestWithData(runs) ?: runs.firstOrNull() ?: return emptyList()
        val mainAll = filesOf(mainRun)
        val mainFiles = if (mainAll.sumOf { it.length() } <= mainBudgetBytes) mainAll else null
        val plan = mutableListOf<RunExport>()
        var used = 0L
        if (mainFiles != null) {
            plan += RunExport(mainRun, ExportRole.MAIN, mainRecorded, mainFiles)
            used = mainFiles.sumOf { it.length() }
        } else {
            val text = textFiles(mainRun) + listOf(File(mainRun, PROFILE_BIN)).filter { it.isFile }
            used = text.sumOf { it.length() }
            plan += RunExport(mainRun, ExportRole.MAIN, mainRecorded, withFramesIfFits(mainRun, text, used, limitBytes))
            used = plan.single().files.sumOf { it.length() }
        }
        for ((run, recorded) in runs) {
            if (run == mainRun) continue
            val all = filesOf(run)
            val allBytes = all.sumOf { it.length() }
            if (used + allBytes <= limitBytes) {
                plan += RunExport(run, ExportRole.PREVIOUS, recorded, all)
                used += allBytes
                continue
            }
            val text = textFiles(run)
            used += text.sumOf { it.length() }
            val withFrames = withFramesIfFits(run, text, used, limitBytes)
            used += withFrames.sumOf { it.length() } - text.sumOf { it.length() }
            plan += RunExport(run, ExportRole.TEXT_ONLY, recorded, withFrames)
        }
        return plan
    }

    /** [SMALL_FILES] có mặt trong [run]. */
    private fun textFiles(run: File): List<File> = SMALL_FILES.map { File(run, it) }.filter { it.isFile }

    /** [text] cộng `frames.csv` của [run] nếu [used] (đã gồm [text]) cộng cỡ nó còn trong [limitBytes]. */
    private fun withFramesIfFits(run: File, text: List<File>, used: Long, limitBytes: Long): List<File> {
        val frames = File(run, FRAMES_CSV)
        return if (frames.isFile && used + frames.length() <= limitBytes) text + frames else text
    }

    /**
     * Thời lượng (ms) lần đo [run] đã ghi ở giai đoạn RECORDING: từ mốc của dòng RECORDING đầu tiên tới mốc của dòng cuối
     * trong `frames.csv`. Không có dòng RECORDING nào thì 0. Chỉ đọc phần đầu file (tới hết chạm thử, vài trăm dòng) và vài
     * KB cuối, nên đúng cả khi app bị tắt trước khi ghi `summary.properties`.
     */
    internal fun recordedMs(run: File): Long {
        val frames = File(run, FRAMES_CSV)
        if (!frames.isFile) return 0
        val first = frames.bufferedReader().useLines { lines ->
            lines.drop(1).firstNotNullOfOrNull { row -> frameTimestamp(row).takeIf { phaseOf(row) == "RECORDING" } }
        } ?: return 0
        val last = lastTimestamp(frames) ?: return 0
        return ((last - first) / NS_PER_MS).coerceAtLeast(0)
    }

    /** Trong [runs] (mới nhất trước, kèm [recordedMs]), lần có dữ liệu ghi dài nhất; bằng nhau thì lần mới hơn. */
    private fun longestWithData(runs: List<Pair<File, Long>>): Pair<File, Long>? =
        runs.filter { it.second >= MIN_RECORDED_MS }.maxByOrNull { it.second }

    /** `frames.csv` của lần đo trong [export]: `sent`, `left_out` (có nhưng không vừa trần) hoặc `absent`. */
    private fun framesCsvState(export: RunExport): String {
        val frames = File(export.run, FRAMES_CSV)
        return when {
            frames in export.files -> "sent"
            frames.isFile -> "left_out"
            else -> "absent"
        }
    }

    /** Cột `phase` (thứ 5) của một dòng `frames.csv`. */
    private fun phaseOf(row: String): String? = row.split(',', limit = 6).getOrNull(4)

    /** Cột `t_ns` (thứ 2) của một dòng `frames.csv`. */
    private fun frameTimestamp(row: String): Long? = row.split(',', limit = 3).getOrNull(1)?.toLongOrNull()

    /** Mốc của dòng cuối đọc được trong vài KB cuối file; dòng cuối ghi dở (app bị tắt giữa chừng) thì lấy dòng trước. */
    private fun lastTimestamp(file: File): Long? = RandomAccessFile(file, "r").use { raf ->
        val from = (raf.length() - TAIL_BYTES).coerceAtLeast(0)
        val bytes = ByteArray((raf.length() - from).toInt())
        raf.seek(from)
        raf.readFully(bytes)
        String(bytes, Charsets.US_ASCII).lines().asReversed().drop(1).firstNotNullOfOrNull { row ->
            frameTimestamp(row).takeIf { phaseOf(row) != null }
        }
    }

    /** Các lần đo trong [root], mới nhất trước (tên thư mục là mốc giờ bắt đầu). */
    private fun runs(root: File): List<File> =
        root.listFiles { f -> f.isDirectory }.orEmpty().sortedByDescending { it.name }

    private fun filesOf(run: File): List<File> = run.walkTopDown().filter { it.isFile }.sortedBy { it.path }.toList()
}
