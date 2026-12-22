package io.github.ireinamaid150700.skiptale.touchtest

import io.github.ireinamaid150700.skiptale.log.AppLog
import java.util.concurrent.CompletableFuture
import java.util.concurrent.Future
import java.util.concurrent.TimeUnit

/**
 * Thuộc tính hệ thống ghi bản ColorOS (máy OPPO, và OnePlus, realme đời mới), ghi vào đầu log Thử chạm. Máy khác không
 * có, giá trị để rỗng.
 */
internal val COLOR_OS_PROPS = listOf(
    "ro.build.version.opporom", // ColorOS tới bản 11
    "ro.build.version.oplusrom", // ColorOS 12 trở đi
    "ro.build.version.oplusrom.display", // tên hiển thị, có ở một số bản mới
)

/**
 * Đọc [keys] bằng lệnh `getprop` (không dùng API ẩn), chờ tối đa [timeoutMs] ms. Quá thời gian thì hủy tiến trình, ghi
 * log và trả giá trị rỗng cho mọi khóa; lỗi khác cũng vậy. Chạy chặn luồng gọi, nên không gọi trên luồng chính.
 */
internal fun readSystemProps(keys: List<String>, timeoutMs: Long = 2_000): Map<String, String> = runCatching {
    val deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(timeoutMs)
    val process = ProcessBuilder("getprop").redirectErrorStream(true).start()
    val output = CompletableFuture.supplyAsync { process.inputStream.bufferedReader().use { it.readText() } }
    if (!process.waitFor(timeoutMs, TimeUnit.MILLISECONDS)) {
        process.destroyForcibly()
        AppLog.w("getprop timed out after $timeoutMs ms")
        return keys.associateWith { "" }
    }
    // Tổng thời gian chờ chỉ tối đa timeoutMs: phần còn lại tới mốc hết hạn.
    parseGetprop(output.get((deadline - System.nanoTime()).coerceAtLeast(0), TimeUnit.NANOSECONDS), keys)
}.getOrElse {
    AppLog.w("getprop failed: $it")
    keys.associateWith { "" }
}

/** Khóa đầu log cho biết các thuộc tính ColorOS đã đọc xong lúc ghi log chưa (`true`/`false`). */
internal const val COLOR_OS_PROPS_READ_KEY = "coloros.props.read"

/**
 * Các dòng ColorOS cho đầu log, từ lần đọc [props] bắt đầu lúc mở màn. Gọi lúc ghi log (sau khi chạy xong), nên lần đọc
 * thường đã xong dù bấm Bắt đầu ngay khi mở màn; chờ thêm tối đa [timeoutMs] ms. Chưa xong hay lỗi thì mọi khóa rỗng và
 * [COLOR_OS_PROPS_READ_KEY] là `false`. Chặn luồng gọi, nên không gọi trên luồng chính.
 */
internal fun colorOsHeader(props: Future<Map<String, String>>, timeoutMs: Long): List<Pair<String, String>> {
    // Lỗi hay quá giờ của chính lệnh getprop đã được readSystemProps ghi log.
    val read = runCatching { props.get(timeoutMs, TimeUnit.MILLISECONDS) }.getOrNull()
    val values = COLOR_OS_PROPS.map { it to read?.get(it).orEmpty() }
    return values + (COLOR_OS_PROPS_READ_KEY to (read != null).toString())
}

/** Lấy giá trị của [keys] từ đầu ra của `getprop` (mỗi dòng `[khóa]: [giá trị]`); khóa không có thì rỗng. */
internal fun parseGetprop(output: String, keys: List<String>): Map<String, String> {
    val all = output.lineSequence()
        .mapNotNull { GETPROP_LINE.matchEntire(it.trim()) }
        .associate { it.groupValues[1] to it.groupValues[2] }
    return keys.associateWith { all[it].orEmpty() }
}

private val GETPROP_LINE = Regex("""\[(.+?)]: \[(.*)]""")
