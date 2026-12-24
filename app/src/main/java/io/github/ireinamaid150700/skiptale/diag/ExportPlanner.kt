package io.github.ireinamaid150700.skiptale.diag

import io.github.ireinamaid150700.skiptale.music.MeasureFiles
import java.io.File

/**
 * Chọn file cho gói Xuất log dưới một trần tổng, để gói luôn dưới 150 MB kể cả khi log của app hay ảnh lớn hơn dự kiến.
 *
 * Thứ tự ưu tiên, cao tới thấp:
 * 1. File bắt buộc (thông tin máy) và phần tối thiểu của `music-measure/` theo [MeasureFiles.exportPlan]: lần đo chính đủ
 *    mọi file, các lần khác chỉ file chữ nhỏ. Luôn được gửi, kể cả khi riêng phần này đã vượt trần.
 * 2. File tùy chọn, theo thứ tự đưa vào (LogExporter: log của app mới trước, log Thử chạm, khung hình, ảnh mẫu). Mỗi file
 *    được gửi nếu còn vừa trần; không vừa thì bị bỏ và ghi lại, file nhỏ hơn phía sau vẫn có thể được gửi.
 * 3. Phần còn lại của `music-measure/` (các lần đo khác gửi đủ, hoặc thêm `frames.csv`), trong chỗ còn trống và không quá
 *    [MeasureFiles.EXPORT_LIMIT_BYTES]. Lần nào bị gửi thiếu thì `music-measure/index.properties` ghi rõ.
 *
 * Những gì bị bỏ ở bước 2 được ghi vào [REPORT_NAME] ở gốc gói.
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
     * Lập gói từ [required] (luôn gửi), [optional] (theo thứ tự ưu tiên giảm dần) và các lần đo trong [measureRoot], dưới
     * [limitBytes] (xem [ExportPlanner]). Mục lục đo và báo cáo được ghi vào [tmpDir].
     */
    fun plan(
        required: List<Pair<File, String>>,
        optional: List<Pair<File, String>>,
        measureRoot: File,
        tmpDir: File,
        limitBytes: Long = TOTAL_LIMIT_BYTES,
    ): Plan {
        val measureFloor = MeasureFiles.exportPlan(measureRoot, limitBytes = 0).sumOf { run -> run.files.sumOf { it.length() } }
        var used = required.sumOf { it.first.length() } + measureFloor
        val kept = ArrayList<Pair<File, String>>()
        val dropped = ArrayList<Pair<String, Long>>()
        for (entry in optional) {
            val size = entry.first.length()
            if (used + size <= limitBytes) {
                kept += entry
                used += size
            } else {
                dropped += entry.second to size
            }
        }
        val measureLimit = minOf(MeasureFiles.EXPORT_LIMIT_BYTES, measureFloor + (limitBytes - used).coerceAtLeast(0))
        val measure = MeasureFiles.exportEntries(measureRoot, tmpDir, measureLimit)
        val entries = required + kept + measure
        val report = File(tmpDir, REPORT_NAME)
        report.bufferedWriter().use { out ->
            out.appendLine("# Export log limit and the files left out to stay under it, in priority order.")
            out.appendLine("# Measure runs sent in part are listed in music-measure/index.properties.")
            out.appendLine("limit.bytes=$limitBytes")
            out.appendLine("files.bytes=${entries.sumOf { it.first.length() }}")
            out.appendLine("dropped.count=${dropped.size}")
            dropped.forEachIndexed { i, (path, size) -> out.appendLine("dropped.${i + 1}=$path $size") }
        }
        return Plan(entries + (report to REPORT_NAME), dropped)
    }
}
