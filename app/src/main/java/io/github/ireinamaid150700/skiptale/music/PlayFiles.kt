package io.github.ireinamaid150700.skiptale.music

import android.content.Context
import io.github.ireinamaid150700.skiptale.core.music.play.levelLabel
import java.io.File
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * Thư mục log của công cụ Tự chơi thử 千音雅集: `files/music-play/<yyyyMMdd-HHmmss>-off<mức>[-break][-n]/`, mỗi lần
 * chơi một thư mục. Máy giữ [KEEP_RUNS] lần gần nhất và Xuất log gửi đủ mọi file của các lần đó ([exportEntries]). Object
 * này chỉ lo tên, việc giữ và việc gửi; nội dung file trong thư mục lần chơi do bộ ghi của lần chơi viết.
 */
object PlayFiles {

    /** Số lần chơi giữ trên máy, kể cả lần mới tạo bằng [newRunDir]. */
    const val KEEP_RUNS = 10

    private val STAMP: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss", Locale.ROOT)

    /** Tên thư mục lần chơi: mốc giờ, mức, `-break` (nếu có), hậu tố `-n` (nếu có, từ 2). */
    private val RUN_NAME = Regex("""(\d{8}-\d{6})-off([+-]\d+)(-break)?(?:-(\d+))?""")

    private const val INDEX_NAME = "index.properties"

    fun root(context: Context): File = File(context.filesDir, "music-play")

    /**
     * Thư mục (chưa tạo) cho lần chơi mới ở mức [offsetMs], có hậu tố `-break` khi [breakTest]. Trước đó xóa các lần cũ
     * nhất để sau khi tạo lần mới máy còn đúng [KEEP_RUNS] lần. Chỉ tính và chỉ xóa thư mục có tên đúng mẫu; file hay
     * thư mục lạ trong [root] để nguyên. Hai lần bắt đầu trong cùng một giây, cùng mức thì lần sau thêm `-2`, `-3`, ... ở
     * cuối tên để không ghi đè lần trước.
     */
    fun newRunDir(root: File, offsetMs: Int, breakTest: Boolean, now: LocalDateTime = LocalDateTime.now()): File {
        runs(root).drop(KEEP_RUNS - 1).forEach { it.deleteRecursively() }
        val base = "${STAMP.format(now)}-off${levelLabel(offsetMs)}" + if (breakTest) "-break" else ""
        var dir = File(root, base)
        var suffix = 2
        while (dir.exists()) dir = File(root, "$base-${suffix++}")
        return dir
    }

    /** Tên file khung màn kết quả của lần chơi ở mức [offsetMs], như `result-off+30.png`. */
    fun resultFrameName(offsetMs: Int): String = "result-off${levelLabel(offsetMs)}.png"

    /**
     * Các lần chơi trong [root], mới nhất trước: theo mốc giờ ở đầu tên, cùng giây thì lần có hậu tố lớn hơn (không hậu
     * tố tính là 1) mới hơn.
     */
    fun runs(root: File): List<File> {
        val parsed = root.listFiles { f -> f.isDirectory }.orEmpty().mapNotNull { dir ->
            val m = RUN_NAME.matchEntire(dir.name) ?: return@mapNotNull null
            Triple(dir, m.groupValues[1], m.groupValues[4].toIntOrNull() ?: 1)
        }
        return parsed.sortedWith(compareByDescending<Triple<File, String, Int>> { it.second }.thenByDescending { it.third }.thenByDescending { it.first.name })
            .map { it.first }
    }

    /**
     * Mọi file của mọi lần chơi trong [root], mới nhất trước, kèm đường dẫn trong file zip `music-play/<lần>/<file>`,
     * cộng `music-play/index.properties` (ghi vào [tmpDir]) nói số file và tổng cỡ của từng lần. Chưa chơi lần nào thì
     * trả danh sách rỗng.
     */
    fun exportEntries(root: File, tmpDir: File): List<Pair<File, String>> {
        val runs = runs(root)
        if (runs.isEmpty()) return emptyList()
        val entries = ArrayList<Pair<File, String>>()
        val index = File(tmpDir, "music-play-$INDEX_NAME")
        index.bufferedWriter().use { out ->
            out.appendLine("# Self-play runs in this export, newest first; every file of every run is included.")
            out.appendLine("# <run>.files = number of files in the run, subfolders included.")
            out.appendLine("# <run>.bytes = total size of those files.")
            for (run in runs) {
                val files = run.walkTopDown().filter { it.isFile }.sortedBy { it.path }.toList()
                out.appendLine("${run.name}.files=${files.size}")
                out.appendLine("${run.name}.bytes=${files.sumOf { it.length() }}")
                files.mapTo(entries) { it to "music-play/${it.relativeTo(root).invariantSeparatorsPath}" }
            }
        }
        return entries + (index to "music-play/$INDEX_NAME")
    }
}
