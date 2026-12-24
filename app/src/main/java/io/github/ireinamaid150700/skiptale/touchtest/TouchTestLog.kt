package io.github.ireinamaid150700.skiptale.touchtest

import android.content.Context
import io.github.ireinamaid150700.skiptale.core.touchtest.RefreshRateSample
import io.github.ireinamaid150700.skiptale.core.touchtest.TouchTestReport
import io.github.ireinamaid150700.skiptale.core.touchtest.writeTouchTestCsv
import java.io.File
import java.io.IOException
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

/** File log CSV của màn Thử chạm, trong `files/touch-test/`. Chỉ giữ lần thử gần nhất. */
object TouchTestLog {

    private val STAMP: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss", Locale.ROOT)

    fun dir(context: Context): File = File(context.filesDir, "touch-test")

    /** Các file log hiện có (nhiều nhất một file), để Xuất log gói vào. */
    fun files(context: Context): List<File> =
        dir(context).listFiles { f -> f.isFile && f.name.endsWith(".csv") }?.sortedBy { it.name }.orEmpty()

    /** Xóa log cũ rồi ghi log của lần chạy này. Ném [IOException] khi không ghi được. */
    @Synchronized
    fun write(
        context: Context,
        header: List<Pair<String, String>>,
        refresh: List<RefreshRateSample>,
        result: TouchTestRun.Result,
        report: TouchTestReport,
    ): File {
        val dir = dir(context)
        if (!dir.isDirectory && !dir.mkdirs()) throw IOException("cannot create $dir")
        files(context).forEach { it.delete() }
        val file = File(dir, "touch-test-${STAMP.format(LocalDateTime.now())}.csv")
        file.bufferedWriter().use { out ->
            writeTouchTestCsv(out, header, refresh, result.gestures, result.touches, result.interruptions, report, result.rules)
        }
        return file
    }
}
