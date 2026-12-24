package io.github.ireinamaid150700.skiptale.diag

import io.github.ireinamaid150700.skiptale.music.MeasureFiles
import io.github.ireinamaid150700.skiptale.music.PlayFiles
import java.io.File

/**
 * Chọn file cho gói Xuất log dưới một trần tổng, để gói luôn dưới 150 MB kể cả khi log của app hay ảnh lớn hơn dự kiến.
 *
 * Thứ tự ưu tiên, cao tới thấp:
 * 1. File bắt buộc (thông tin máy) và mọi file của mọi lần Tự chơi thử còn giữ ([PlayFiles.exportEntries], kèm
 *    `music-play/index.properties`). Luôn được gửi, kể cả khi riêng phần này đã vượt trần.
 * 2. Phần tối thiểu của `music-measure/` theo [MeasureFiles.exportPlan]: lần đo chính đủ mọi file, các lần khác chỉ file
 *    chữ nhỏ. Nếu bậc 1 cộng lần đo chính đủ file vượt trần thì lần đo chính cũng chỉ gửi file chữ nhỏ (vai trò vẫn là
 *    `main` trong `music-measure/index.properties`); bậc 4 thêm `frames.csv` của nó nếu còn vừa.
 * 3. File tùy chọn, theo thứ tự đưa vào (LogExporter: log của app mới trước, log Thử chạm, khung hình, ảnh mẫu). Mỗi file
 *    được gửi nếu còn vừa trần; không vừa thì bị bỏ và ghi lại, file nhỏ hơn phía sau vẫn có thể được gửi.
 * 4. Phần còn lại của `music-measure/` (các lần đo khác gửi đủ, hoặc thêm `frames.csv`), trong chỗ còn trống và không quá
 *    [MeasureFiles.EXPORT_LIMIT_BYTES]. Lần nào bị gửi thiếu thì `music-measure/index.properties` ghi rõ.
 *
 * Những gì bị bỏ ở bậc 3 được ghi vào [REPORT_NAME] ở gốc gói.
 */
internal object ExportPlanner {

    /** Chỗ dành cho phần đầu mỗi mục trong file zip, mục lục và báo cáo; trần cho file là 150 MB trừ phần này. */
    const val ZIP_SLACK_BYTES = 1L * 1024 * 1024

    /** Trần tổng dung lượng file trong gói Xuất log. */
    const val TOTAL_LIMIT_BYTES = 150L * 1000 * 1000 - ZIP_SLACK_BYTES

    /** Tên file báo cáo trong gói: trần, tổng dung lượng file và những file đã bỏ. */
    const val REPORT_NAME = "export.properties"

    /**
     * Kết quả: [entries] là các file kèm đường dẫn trong zip (gồm cả báo cáo), [dropped] là đường dẫn và cỡ của file bị bỏ,
     * theo thứ tự đưa vào.
     */
    class Plan(val entries: List<Pair<File, String>>, val dropped: List<Pair<String, Long>>)

    /**
     * Lập gói từ [required] (luôn gửi), các lần chơi trong [playRoot] (luôn gửi), [optional] (theo thứ tự ưu tiên giảm
     * dần) và các lần đo trong [measureRoot], dưới [limitBytes] (xem [ExportPlanner]). Mục lục lần chơi, mục lục đo và
     * báo cáo được ghi vào [tmpDir].
     */
    fun plan(
        required: List<Pair<File, String>>,
        optional: List<Pair<File, String>>,
        measureRoot: File,
        playRoot: File,
        tmpDir: File,
        limitBytes: Long = TOTAL_LIMIT_BYTES,
    ): Plan {
        val play = PlayFiles.exportEntries(playRoot, tmpDir)
        val base = (required + play).sumOf { it.first.length() }
        val mainBudget = (limitBytes - base).coerceAtLeast(0)
        val measureFloor = MeasureFiles.exportPlan(measureRoot, limitBytes = 0, mainBudgetBytes = mainBudget)
            .sumOf { run -> run.files.sumOf { it.length() } }
        var used = base + measureFloor
        val kept = ArrayList<Pair<File, String>>()
        val dropped = ArrayList<Pair<String, Long>>()
        // File tùy chọn không còn trên máy (log bị xóa giữa chừng...) không vào gói và không vào danh sách bỏ với cỡ 0.
        for (entry in optional.filter { it.first.isFile }) {
            val size = entry.first.length()
            if (used + size <= limitBytes) {
                kept += entry
                used += size
            } else {
                dropped += entry.second to size
            }
        }
        val measureLimit = minOf(MeasureFiles.EXPORT_LIMIT_BYTES, measureFloor + (limitBytes - used).coerceAtLeast(0))
        val measure = MeasureFiles.exportEntries(measureRoot, tmpDir, measureLimit, mainBudget)
        val entries = required + play + kept + measure
        val report = File(tmpDir, REPORT_NAME)
        val playFiles = play.filter { it.second != PLAY_INDEX_PATH }
        writeReport(
            report, limitBytes, entries.sumOf { it.first.length() }, dropped,
            playRuns = PlayFiles.runs(playRoot).size, playBytes = playFiles.sumOf { it.first.length() },
        )
        return Plan(entries + (report to REPORT_NAME), dropped)
    }

    /**
     * Ghi [report] với `files.bytes` = tổng cỡ [entriesBytes] của các file khác cộng cỡ chính [report]. Số này phụ thuộc
     * vào số chữ số của nó, nên ghi lại cho tới khi khớp (cỡ chỉ tăng khi thêm chữ số, nên vài lần là đủ).
     */
    private fun writeReport(
        report: File,
        limitBytes: Long,
        entriesBytes: Long,
        dropped: List<Pair<String, Long>>,
        playRuns: Int,
        playBytes: Long,
    ) {
        var total = entriesBytes
        repeat(MAX_REPORT_PASSES) {
            report.bufferedWriter().use { out ->
                out.appendLine("# Export log limit and the files left out to stay under it, in priority order.")
                out.appendLine("# Measure runs sent in part are listed in music-measure/index.properties.")
                out.appendLine("# play.runs and play.bytes: self-play runs sent and the size of their files (always sent whole).")
                out.appendLine("# files.bytes is the size of every file in the export, this report included.")
                out.appendLine("limit.bytes=$limitBytes")
                out.appendLine("files.bytes=$total")
                out.appendLine("play.runs=$playRuns")
                out.appendLine("play.bytes=$playBytes")
                out.appendLine("dropped.count=${dropped.size}")
                dropped.forEachIndexed { i, (path, size) -> out.appendLine("dropped.${i + 1}=$path $size") }
            }
            val actual = entriesBytes + report.length()
            if (actual == total) return
            total = actual
        }
        error("export report size did not settle: $total")
    }

    private const val MAX_REPORT_PASSES = 6
    private const val PLAY_INDEX_PATH = "music-play/index.properties"
}
