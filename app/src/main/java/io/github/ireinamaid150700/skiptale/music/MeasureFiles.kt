package io.github.ireinamaid150700.skiptale.music

import android.content.Context
import java.io.File
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.Properties

/**
 * Thư mục log của công cụ Đo 千音雅集: `files/music-measure/<yyyyMMdd-HHmmss>/`, mỗi lần đo một thư mục.
 *
 * Một lần đo **có dữ liệu** khi đã thấy làn: chỉ từ lúc đó mới có dòng khung, hồ sơ cột, ảnh và chạm thử; lần đo không
 * thấy làn chỉ có vài KB chữ. Một lần chạm thừa vào nút nổi bắt đầu một lần đo không có dữ liệu, nên lần đo có dữ liệu
 * gần nhất luôn được giữ trên máy ([newRunDir]) và luôn được gửi đầy đủ trong Xuất log ([exportEntries]).
 */
object MeasureFiles {

    /**
     * Trần dung lượng của phần `music-measure/` trong gói Xuất log, cũng là trần thư mục của một lần đo
     * ([MeasureRecorder]). Cộng log của app và thông tin máy, gói Xuất log vẫn dưới 150 MB.
     */
    const val EXPORT_LIMIT_BYTES = 140L * 1024 * 1024

    private val STAMP: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss", Locale.ROOT)

    /** File chữ nhỏ (vài KB) của một lần đo; luôn được gửi, kể cả khi lần đo đó chỉ được gửi một phần. */
    private val SMALL_FILES =
        listOf("summary.properties", "lanes.properties", "events.csv", "probes.csv", "readings.csv", "profile.txt")
    private const val FRAMES_CSV = "frames.csv"

    fun root(context: Context): File = File(context.filesDir, "music-measure")

    /**
     * Thư mục cho lần đo mới (chưa tạo) trong [root]. Trước đó xóa các lần đo cũ, chỉ giữ lần gần nhất và lần có dữ liệu
     * gần nhất (có thể là một), nên trên máy có nhiều nhất ba thư mục kể cả lần mới. Hai lần đo bắt đầu trong cùng một
     * giây thì lần sau thêm hậu tố `-2`, `-3`, ... để không ghi đè lần trước.
     */
    fun newRunDir(root: File, now: LocalDateTime = LocalDateTime.now()): File {
        val runs = runs(root)
        val keep = setOfNotNull(runs.firstOrNull(), runs.firstOrNull(::hasData))
        runs.filterNot { it in keep }.forEach { it.deleteRecursively() }
        val stamp = STAMP.format(now)
        var dir = File(root, stamp)
        var suffix = 2
        while (dir.exists()) dir = File(root, "$stamp-${suffix++}")
        return dir
    }

    fun exportEntries(context: Context): List<Pair<File, String>> = exportEntries(root(context))

    /**
     * File của các lần đo còn trên máy, kèm đường dẫn trong file zip (`music-measure/<lần đo>/...`), để Xuất log gói vào.
     * Chưa đo lần nào thì trả danh sách rỗng.
     *
     * Lần chính là lần có dữ liệu gần nhất (không có thì là lần gần nhất), luôn được gửi đầy đủ. Mỗi lần khác, từ mới tới
     * cũ, được gửi đầy đủ nếu tổng vẫn trong [limitBytes]; không thì chỉ gửi [SMALL_FILES], cộng `frames.csv` nếu còn vừa.
     */
    fun exportEntries(root: File, limitBytes: Long = EXPORT_LIMIT_BYTES): List<Pair<File, String>> {
        val runs = runs(root)
        val main = runs.firstOrNull(::hasData) ?: runs.firstOrNull() ?: return emptyList()
        val picked = filesOf(main).toMutableList()
        var used = picked.sumOf { it.length() }
        for (run in runs) {
            if (run == main) continue
            val all = filesOf(run)
            val allBytes = all.sumOf { it.length() }
            if (used + allBytes <= limitBytes) {
                picked += all
                used += allBytes
                continue
            }
            val small = SMALL_FILES.map { File(run, it) }.filter { it.isFile }
            picked += small
            used += small.sumOf { it.length() }
            val frames = File(run, FRAMES_CSV)
            if (frames.isFile && used + frames.length() <= limitBytes) {
                picked += frames
                used += frames.length()
            }
        }
        return picked.map { it to "music-measure/${it.relativeTo(root).invariantSeparatorsPath}" }
    }

    /**
     * Lần đo đã thấy làn: có `lanes.properties` (ghi ngay lúc thấy làn, nên đúng cả khi app bị tắt giữa chừng), hoặc
     * `lanes.xs` trong `summary.properties` không rỗng.
     */
    private fun hasData(run: File): Boolean {
        if (File(run, "lanes.properties").isFile) return true
        val summary = File(run, "summary.properties")
        if (!summary.isFile) return false
        val props = Properties()
        summary.inputStream().use { props.load(it) }
        return !props.getProperty("lanes.xs").isNullOrBlank()
    }

    /** Các lần đo trong [root], mới nhất trước (tên thư mục là mốc giờ bắt đầu). */
    private fun runs(root: File): List<File> =
        root.listFiles { f -> f.isDirectory }.orEmpty().sortedByDescending { it.name }

    private fun filesOf(run: File): List<File> = run.walkTopDown().filter { it.isFile }.sortedBy { it.path }.toList()
}
