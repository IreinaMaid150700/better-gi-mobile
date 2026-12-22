package io.github.ireinamaid150700.skiptale.touchtest

import io.github.ireinamaid150700.skiptale.log.AppLog

/**
 * Thuộc tính hệ thống ghi bản ColorOS (máy OPPO, và OnePlus, realme đời mới), ghi vào đầu log Thử chạm. Máy khác không
 * có, giá trị để rỗng.
 */
internal val COLOR_OS_PROPS = listOf(
    "ro.build.version.opporom", // ColorOS tới bản 11
    "ro.build.version.oplusrom", // ColorOS 12 trở đi
    "ro.build.version.oplusrom.display", // tên hiển thị, có ở một số bản mới
)

/** Đọc [keys] bằng lệnh `getprop` (không dùng API ẩn). Không đọc được thì mọi giá trị rỗng. */
internal fun readSystemProps(keys: List<String>): Map<String, String> {
    val output = runCatching {
        val process = ProcessBuilder("getprop").redirectErrorStream(true).start()
        val text = process.inputStream.bufferedReader().use { it.readText() }
        process.waitFor()
        text
    }.getOrElse {
        AppLog.w("getprop failed: $it")
        ""
    }
    return parseGetprop(output, keys)
}

/** Lấy giá trị của [keys] từ đầu ra của `getprop` (mỗi dòng `[khóa]: [giá trị]`); khóa không có thì rỗng. */
internal fun parseGetprop(output: String, keys: List<String>): Map<String, String> {
    val all = output.lineSequence()
        .mapNotNull { GETPROP_LINE.matchEntire(it.trim()) }
        .associate { it.groupValues[1] to it.groupValues[2] }
    return keys.associateWith { all[it].orEmpty() }
}

private val GETPROP_LINE = Regex("""\[(.+?)]: \[(.*)]""")
