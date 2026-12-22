package io.github.ireinamaid150700.skiptale.music

import android.content.Context
import java.io.File

/**
 * Thư mục log của công cụ Đo 千音雅集: `files/music-measure/<yyyyMMdd-HHmmss>/`. Chỉ giữ lần đo gần nhất, giống log
 * của màn Thử chạm.
 */
object MeasureFiles {

    fun root(context: Context): File = File(context.filesDir, "music-measure")

    /**
     * Mọi file của lần đo gần nhất, kèm đường dẫn trong file zip (`music-measure/<lần đo>/...`), để Xuất log gói vào.
     * Chưa đo lần nào thì trả danh sách rỗng.
     */
    fun exportEntries(context: Context): List<Pair<File, String>> {
        val root = root(context)
        val latest = root.listFiles { f -> f.isDirectory }?.maxByOrNull { it.name } ?: return emptyList()
        return latest.walkTopDown()
            .filter { it.isFile }
            .sortedBy { it.path }
            .map { it to "music-measure/${it.relativeTo(root).invariantSeparatorsPath}" }
            .toList()
    }
}
